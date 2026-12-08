envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:25:07Z

## Candidate: maven builds leave no duration row in the change-ledger, so build time is unavailable

**Signal:** retrospective aspects log-analysis, plan-efficiency and logging-gap-analysis (component `plan-marshall:build-maven`, category bug).

**What happened:** The script log holds 28 `plan-marshall:build-maven:maven` calls (58.9% of all script time, max 394s). The change-ledger was present and readable with 16 rows for this plan, but none was a build row with a duration (`summed_rows: 0`), so `build_time.total_build_seconds` reads `unavailable` and the log-vs-ledger build-count reconciliation renders no verdict.

**Cost:** the build-time oracle is blind for a plan whose dominant cost was builds; cross-plan build-time roll-ups miss it entirely.

**Possible rule:** every maven run through the build wrapper appends a build row (command, status, duration) to the change-ledger, as the ledger contract expects for every build system and phase. Check whether the Maven wrapper writes it at all or whether the mid-run install update (0.1.2210) broke the write.

**Classification:** left to the orchestrator (likely a plan-marshall tooling lesson, not a project lesson). Not a duplicate of plan-28-identity-seams-001..016.
