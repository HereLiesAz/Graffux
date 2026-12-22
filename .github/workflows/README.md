# Repository automation

<!-- central-workflow-outcomes:begin -->
## Workflow outcomes

Latest completed execution across refs. Append `&view=json` to a badge URL for the exact executor, run/attempt and links; `&view=run` opens the archive when available, otherwise native Actions.
Central outcomes and logs live on this repository's `workflow-outcomes` branch: `runs/<run-id>/<attempt>/` (primary) or `runs/1504479950/<run-id>/<attempt>/` (secondary). Local CI logs stay in native Actions.
After cloning a starter, verify the badge URL uses the new repository ID and confirm it in JSON when an outcome exists; sync refreshes inherited badge IDs. [Live progress and log delivery](https://github.com/HereLiesAz/workflows/blob/main/docs/WORKFLOW_OUTCOMES.md#live-progress-subscriptions) are relayed by the Worker without a reporting Actions run.
Central hand-off tracker runs do not count as execution. Reusable workflows are reported by their callers.
A grey unknown badge means no recorded outcome. No logs are stored in this README.

| Workflow | Execution | Outcome |
| --- | --- | --- |
| Graffux Android GitHub Release | Central | [![Latest outcome](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fandroid-github-release.yml)](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fandroid-github-release.yml&view=run) |
| Graffux Android Play Release | Central | [![Latest outcome](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fandroid-play-release.yml)](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fandroid-play-release.yml&view=run) |
| Labeler | Local | [![Latest outcome](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Flabel.yml)](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Flabel.yml&view=run) |
| Merged Build &amp; Release | Local | [![Latest outcome](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fmerged-build.yml)](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fmerged-build.yml&view=run) |
| Deploy docs to GitHub Pages | Local | [![Latest outcome](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fstatic.yml)](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fstatic.yml&view=run) |
| Stroke data → Kaggle | Central | [![Latest outcome](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fstroke-data-kaggle.yml)](https://workflows.hereliesaz.workers.dev/outcome/1305186158?workflow=.github%2Fworkflows%2Fstroke-data-kaggle.yml&view=run) |

<!-- central-workflow-outcomes:end -->
