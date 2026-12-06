package com.hereliesaz.graffitixr.data.repository

import android.content.Context
import com.hereliesaz.graffitixr.common.model.GraffitiProject
import com.hereliesaz.graffitixr.data.ProjectManager
import com.hereliesaz.graffitixr.domain.repository.ProjectRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import com.hereliesaz.graffitixr.domain.repository.ProjectNotSavedException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.hereliesaz.graffitixr.common.util.AtomicFiles
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProjectRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val projectManager: ProjectManager
) : ProjectRepository {

    private val _currentProject = MutableStateFlow<GraffitiProject?>(null)
    override val currentProject: StateFlow<GraffitiProject?> = _currentProject.asStateFlow()

    // Serializes every project write and every swap of [_currentProject] (create, load, import,
    // delete, and the transform overload of [updateProject]). A transform is applied and saved under
    // this lock, so it always persists the project it edited -- a concurrent project switch can't
    // redirect the save to a different project -- and two concurrent transforms (the editor's layer
    // save and AR's wall-feature-map save) persist the latest merged state in order.
    private val saveMutex = Mutex()

    // Ids deleted this session. A late saveArtifact (debounced layer write, thumbnail job) for one of
    // them must not recreate its directory. Cleared when the id is created/loaded/imported again.
    // Guarded by [saveMutex].
    private val deletedIds = mutableSetOf<String>()

    // Whether this process has swept `cache/readonly_artifacts/` yet. Scratch from an earlier process
    // belongs to no live session (nothing on disk points at it), so the first locked operation clears
    // it all, before this process can have written any. Guarded by [saveMutex].
    private var scratchSwept = false

    private fun scratchRoot() = File(context.cacheDir, "readonly_artifacts")

    /** Startup sweep; call with [saveMutex] held. */
    private fun sweepScratchOnce() {
        if (scratchSwept) return
        scratchSwept = true
        // Best-effort: cleaning the cache must never fail the project operation it rides on.
        runCatching { scratchRoot().deleteRecursively() }
    }

    /** Drops [id]'s read-only scratch (its session edits); call with [saveMutex] held. */
    private fun discardScratch(id: String?) {
        if (id == null || !projectManager.isSafeProjectId(id)) return
        runCatching { File(scratchRoot(), id).deleteRecursively() }
    }

    /** Makes [project] current, discarding the scratch of the project it replaces (that one is closed). */
    private fun switchTo(project: GraffitiProject?) {
        sweepScratchOnce()
        val previous = _currentProject.value?.id
        if (previous != project?.id) discardScratch(previous)
        _currentProject.value = project
    }

    // Backing state for the project list so observers see creates/deletes/imports,
    // as the ProjectRepository contract promises. A plain cold flow emitted once.
    private val _projects = MutableStateFlow<List<GraffitiProject>>(emptyList())
    override val projects: Flow<List<GraffitiProject>> = _projects.onStart {
        saveMutex.withLock { _projects.value = getProjects() }
    }

    /**
     * Re-reads just [id] from disk and patches the published list, instead of re-parsing every
     * project.json on every edit. Callers hold [saveMutex], so publishes are ordered.
     */
    private suspend fun refreshProject(id: String) {
        val fresh = getProject(id)
        _projects.update { list ->
            val index = list.indexOfFirst { it.id == id }
            when {
                fresh == null -> list.filterNot { it.id == id }
                index >= 0 -> list.toMutableList().also { it[index] = fresh }
                else -> list + fresh
            }
        }
    }

    override suspend fun createProject(name: String): GraffitiProject {
        val newProject = GraffitiProject(name = name)
        saveMutex.withLock {
            if (!projectManager.saveProject(context, newProject)) throw ProjectNotSavedException(newProject.id)
            deletedIds.remove(newProject.id)
            switchTo(newProject)
            refreshProject(newProject.id)
        }
        return newProject
    }

    override suspend fun createProject(project: GraffitiProject) {
        require(projectManager.isSafeProjectId(project.id)) { "Unsafe project id: ${project.id}" }
        saveMutex.withLock {
            if (!projectManager.saveProject(context, project)) throw ProjectNotSavedException(project.id)
            deletedIds.remove(project.id)
            switchTo(project)
            refreshProject(project.id)
        }
    }

    override suspend fun getProject(id: String): GraffitiProject? {
        return projectManager.loadProjectMetadata(context, id)
    }

    override suspend fun getProjects(): List<GraffitiProject> {
        val projectIds = projectManager.getProjectList(context)
        return projectIds.mapNotNull { id ->
            projectManager.loadProjectMetadata(context, id)
        }
    }

    override suspend fun loadProject(id: String): Result<Unit> = saveMutex.withLock {
        val project = getProject(id)
        if (project != null) {
            deletedIds.remove(id)
            switchTo(project)
            Result.success(Unit)
        } else {
            Result.failure(Exception("Project not found"))
        }
    }

    override suspend fun updateProject(project: GraffitiProject) {
        saveMutex.withLock {
            // Deleted while this save was queued: writing would recreate the directory as an orphan (as
            // saveArtifact refuses for the same reason). Opening or creating the project again lifts this.
            if (project.id in deletedIds) return@withLock
            // A refused write must not look like a save: memory stays as it was and the caller hears.
            if (!projectManager.saveProject(context, project)) throw ProjectNotSavedException(project.id)
            if (_currentProject.value?.id == project.id) {
                _currentProject.value = project
            }
            refreshProject(project.id)
        }
    }

    override suspend fun updateProject(transform: (GraffitiProject) -> GraffitiProject) {
        // Transform and save under one lock: the project saved is exactly the one the transform
        // edited, a project switch (which takes the same lock) can't land in between, and a
        // concurrent deleteProject can't be followed by a save that resurrects its directory
        // (after a delete `_currentProject` is null, so there is nothing to transform or save).
        saveMutex.withLock {
            val updated = _currentProject.value?.let(transform) ?: return@withLock
            // Publish only what reached disk (every writer holds saveMutex, so nothing moved meanwhile).
            if (!projectManager.saveProject(context, updated)) throw ProjectNotSavedException(updated.id)
            _currentProject.value = updated
            refreshProject(updated.id)
        }
    }

    override suspend fun deleteProject(id: String) {
        saveMutex.withLock {
            projectManager.deleteProject(context, id)
            deletedIds.add(id)
            sweepScratchOnce()
            discardScratch(id)
            if (_currentProject.value?.id == id) {
                _currentProject.value = null
            }
            refreshProject(id)
        }
    }

    override suspend fun saveArtifact(projectId: String, filename: String, data: ByteArray): String = withContext(Dispatchers.IO) {
        require(projectManager.isSafeProjectId(projectId)) { "Unsafe project id: $projectId" }
        val root = File(context.filesDir, "projects/$projectId")
        val file = requireNotNull(projectManager.resolveInside(root, filename)) {
            "Unsafe artifact filename: $filename"
        }
        // Under the same lock as deleteProject, so a delete can't interleave with the write.
        saveMutex.withLock {
            sweepScratchOnce()
            if (projectId in deletedIds) {
                // Deleted while this write was in flight: writing would recreate the directory as an
                // invisible, never-reclaimed orphan.
                return@withLock file.absolutePath
            }
            // A read-only (newer-format) project keeps every file the newer build wrote: the check
            // and the write share ProjectManager's per-project lock, like saveProject's. Its session
            // edits still need somewhere to live, so they go to a scratch copy outside the project.
            projectManager.writeIfWritable(context, projectId) { writeAtomically(file, data) }
                ?: writeAtomically(readOnlyScratchFile(projectId, filename), data)
        }
    }

    override suspend fun deleteArtifact(projectId: String, filename: String): Boolean = withContext(Dispatchers.IO) {
        require(projectManager.isSafeProjectId(projectId)) { "Unsafe project id: $projectId" }
        val root = File(context.filesDir, "projects/$projectId")
        val file = requireNotNull(projectManager.resolveInside(root, filename)) {
            "Unsafe artifact filename: $filename"
        }
        saveMutex.withLock {
            if (projectId in deletedIds) return@withLock true
            // A read-only project keeps every file the newer build wrote; its session copy lives in the cache.
            projectManager.writeIfWritable(context, projectId) { AtomicFiles.deleteDurably(file) }
                ?: readOnlyScratchFile(projectId, filename).let { AtomicFiles.deleteDurably(it) }
        }
    }

    /** Where a read-only project's session artifacts go: the cache, never `projects/<id>/`. */
    private fun readOnlyScratchFile(projectId: String, filename: String): File {
        val root = File(context.cacheDir, "readonly_artifacts/$projectId")
        return requireNotNull(projectManager.resolveInside(root, filename)) { "Unsafe artifact filename: $filename" }
    }

    // Atomic and durable: written to a unique temp file, fsynced, then atomically renamed over the target
    // (AtomicFiles). A failure leaves the old file untouched; there is no non-atomic fallback copy.
    private fun writeAtomically(file: File, data: ByteArray): String {
        AtomicFiles.write(file, data)
        return file.absolutePath
    }

    override suspend fun importProject(uri: android.net.Uri): Result<GraffitiProject> {
        val project = projectManager.importProjectFromUri(context, uri)
            ?: return Result.failure(Exception("Failed to import project from $uri"))
        saveMutex.withLock {
            deletedIds.remove(project.id)
            switchTo(project)
            refreshProject(project.id)
        }
        return Result.success(project)
    }
}
