envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:25:15Z

## Candidate: change-ledger append rejects --changed-paths-file, so dispatches hand-build comma lists

**Signal:** retrospective aspects llm-to-script-opportunities and chat-history-analysis (component `plan-marshall:manage-change-ledger`, category improvement).

**What happened:** Three execute dispatches (TASK-1, TASK-3/4, TASK-6) reported that the installed `manage-change-ledger append` verb rejects `--changed-paths-file`. Two fell back to a comma-separated `--changed-paths` list built by hand; the TASK-6 dispatch staged a NUL-separated paths file for a later re-run after its append failed on the broken install.

**Cost:** each dispatch spends turns discovering the rejection and composing a long argument by hand; a deliverable with many paths (TASK-3 changed 34 files) pushes a long list through the shell, against the no-multi-line-content rule.

**Possible rule:** `append` accepts `--changed-paths-file` (one path per line, or NUL-separated), and the execute-task workflow documents it as the default form.

**Classification:** left to the orchestrator (likely a plan-marshall tooling lesson, not a project lesson). Not a duplicate of plan-28-identity-seams-001..016.
