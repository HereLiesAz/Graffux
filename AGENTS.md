## Workflow outcomes and events

Before polling GitHub, read what the repo already records.

- **Where to look:** `.github/workflows/README.md` has a table with one outcome badge per workflow (Execution: Central or Local). Each badge URL on `workflows.hereliesaz.workers.dev` returns the latest outcome. Append `&view=run` for the run itself.
- **Logs:** per-run `outcome.json` and `logs.zip` live on the `workflow-outcomes` branch under `runs/<run-id>/<attempt>/`. Fetch the branch and read them before guessing why a run failed. Central hand-off runs are trackers, not execution.
- **Hooking in:** do not poll or sleep. Subscribe to the PR (`subscribe_pr_activity`). CI results, reviews and comments arrive as events. When nothing is left to do, end your turn. An event wakes you.
- **Bots:** summaries and "review unavailable" notices are information, not tasks. Act only on a finding you have verified.
- **Honesty:** if you could not run a check, say so. A pending check is not a passing one.

# Codex Instructions for Graffux

## version.properties and versionCode

Releases are versioned by `HereLiesAz/workflows` (`android-play-release.yml` and
`android-github-release.yml`; the files of the same names here are hand-off stubs that call them),
the same single rule every HereLiesAz Android app uses. `CLAUDE.md` is the canonical description;
in short:

- `versionCode` = the highest of the code recorded in `version.properties` and every code Google
  Play has ever accepted for the package (drafts included), **+ 1**. No offsets, multipliers, run
  numbers, timestamps or commit counts. Play and GitHub builds share it.
- `versionName` = `versionMajor.versionMinor.versionPatch.versionBuild` from `version.properties`.
- Only the default branch publishes or writes version state back; the build never increments
  anything.

<!-- entire-agent:begin -->
Read .entire/agent-guide.md for this repository's workflow, source inspection, and verification guidance.
@.entire/agent-guide.md
<!-- entire-agent:end -->
