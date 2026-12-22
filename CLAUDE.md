## Workflow outcomes and events

Before polling GitHub, read what the repo already records.

- **Where to look:** `.github/workflows/README.md` lists outcomes by original workflow (Execution: Central or Local). Append `&view=json` to a badge URL for the exact `execution_repository`, `run_id`, `attempt`, `run_url` and, when available, `logs_url`. Append `&view=run` for the stored outcome/log directory or native execution. After cloning a template, verify the badge URL uses the new repository ID and confirm it in JSON when an outcome exists.
- **Logs:** central outcomes and logs live on the original repository's `workflow-outcomes` branch under `runs/<run-id>/<attempt>/` (primary) or `runs/1504479950/<run-id>/<attempt>/` (secondary). Use the JSON or terminal Check Run rather than guessing the path. Concatenate numbered ZIP parts if needed. Local CI logs remain in native Actions. A green hand-off tracker is not a green execution; a pending archive is not missing or failed.
- **Live reporting:** subscribe to the PR (`subscribe_pr_activity`) where available and use [the Worker progress stream](https://github.com/HereLiesAz/workflows/blob/main/docs/WORKFLOW_OUTCOMES.md#live-progress-subscriptions) for run/job lifecycle and archive updates. Reconnect with the last sequence; identify runs by execution repository, run ID and attempt. Never put bearer credentials in URLs. Do not poll, sleep, add a reporting workflow, or dispatch a duplicate run just to get results.
- **Execution:** ordinary CI stays in the target repository; the Worker directly dispatches eligible registered central workflows without a runner-bound gateway. The secondary account is CodeQL-only overflow, not another controller; do not copy central secrets or choose an executor in target workflow requests.
- **How automation works here:** workflows are centralized in `HereLiesAz/workflows` (public; you need no access to it and should not ask for it, everything you need is in this section). The files in `.github/workflows/` are trackers that only hand off. The real source lives in the controller's `registry/<repository-id>/`. A Worker (`workflows.hereliesaz.workers.dev`) receives this repo's webhooks, matches them to the registered triggers and dispatches the shared implementation. Results return as commit statuses and Check Runs on the commit. This repo's own CI (one workflow, the only one allowed to stay local; it reports with the `ci-report` action) runs in this repo, and its progress is on the controller's `ci-status` branch under `repositories/<repository-id>.json`.
- **Rules:** you MUST use the generalized workflows. Do not add a new workflow file here to get new automation: sync rejects an unregistered workflow file, and editing a tracker changes nothing that runs. Do not hard-code a repository name, copy a central secret, or choose an executor. At most one local CI per repository.
- **Setting up or changing a workflow:** submit the capability to `HereLiesAz/workflows` (use its "Generalized workflow submission" issue form, or a PR built from `templates/generalized-workflow.yml`). The workflow must declare `# workflow-policy: generalized-v1` and a generic `# workflow-purpose:`, take a required `target_repository` input, parameterize every repository-specific path, branch, package ID and artifact, declare each secret as `# required-secret: NAME | purpose` (reuse names from `policy/workflow-policy.json#secret_catalog`) and start with a `policy_secret_preflight` job. Scripts and composite actions that belong to this project stay here; the central run checks this repo out at the triggering SHA. After it merges, run "Sync repository workflows" (`sync-repository.yml`) for this repo. Full rules: https://github.com/HereLiesAz/workflows/blob/main/docs/WORKFLOW_POLICY.md and https://github.com/HereLiesAz/workflows/blob/main/docs/REPOSITORY_ONBOARDING.md.
- **Where a failure is:** a central run executes in the controller's Actions (or the overflow `Azcamehere/workflows-overflow`), never here. Read its archived log on `workflow-outcomes` (above) before opening the controller. A failed sync is a `sync-repository` run in the controller.
- **Bots:** summaries and "review unavailable" notices are information, not tasks. Act only on a finding you have verified.
- **Honesty:** if you could not run a check, say so. A pending check is not a passing one.

# Claude Code Instructions for Graffux

## version.properties and versionCode

Releases are versioned by HereLiesAz/workflows (`android-play-release.yml` and
`android-github-release.yml`, both through `.github/actions/android-version`), the same single rule
every HereLiesAz Android app uses:

- `versionCode` = the highest of the code recorded in `version.properties` and every code Google
  Play has ever accepted for the package (every track and status, drafts and uploaded bundles
  included), **+ 1**. Nothing else: no offsets, multipliers, run numbers, timestamps or commit
  counts. If Play can't be queried the release fails rather than guess. The GitHub APK uses the same
  rule, so sideloads and Play builds share one sequence.
- `versionName` = `versionMajor.versionMinor.versionPatch.versionBuild` from `version.properties`
  (edit the first three by hand when you mean to; the central version contract moves the rest).

Gradle receives them as `-PversionCode`/`-PversionCodeOverride` and `-PversionName`. Only the default
branch publishes or records anything, and it records in two steps, each a `[skip ci]` commit by the
workflow:

1. Before the build, the central version contract writes `versionMajor`/`versionMinor`/`versionPatch`/
   `versionBuild` **and `versionName`** together, so the file never says one version in its fields
   and another in its name.
2. After a successful Google Play publish, the workflow writes `versionCode` (never lowered). If Play
   refuses the save (its daily save quota), nothing is published, no `versionCode` is recorded and no
   GitHub release is cut; the run succeeds with a warning and an open `play-publish-deferred` issue
   gives the retry time. A newer commit on the default branch that is not `[skip ci]` supersedes an
   older one, so only the newest commit publishes.

The build never increments anything itself, so a local or CI compile leaves `version.properties`
untouched.

## CI rules a compiler does not enforce

- Native builds use the one NDK pinned as `graffux.ndkVersion` in `gradle.properties`; native
  libraries must be 16 KB page aligned (`scripts/ci/check-elf-alignment.sh` checks the built APK).
- Every disabled test (`@Ignore`/`@Disabled`) carries an issue reference on its own line
  (`scripts/ci/check-ignored-tests.sh`).
- JNI classes need R8 keep rules that R8 actually reads (`scripts/ci/check_r8_keep_rules.py`).
- Jobs that run pull-request code are read-only and keep nothing sensitive on disk; only the
  `release`, `submit-dependency-graph` and `report-failure` jobs write, and they run none of it.

Read .entire/agent-guide.md for this repository's workflow, source inspection, and verification guidance.
@.entire/agent-guide.md
