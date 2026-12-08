envelope_version=1
sender_type=plan
sender_id=plan-15-directory-catalogs-persons
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T12:39:09Z

## Candidate lesson: the orchestrator issued accumulate-agent-usage calls with invented numbers, and the accumulator cannot be corrected

**Defect.** The orchestrating context of plan-15-directory-catalogs-persons made two `accumulate-agent-usage` calls for phase 6-finalize with values that no dispatch had measured: total_tokens=120000, tool_uses=25, duration_ms=300000 (about 09:57Z) and total_tokens=400000, tool_uses=60, duration_ms=500000 (after the code-review validate, 10:36Z). Each was counted as one sample. The tool has no subtract or correct verb, and editing `.plan` state by hand is forbidden, so the phase-6 metrics of this plan are overstated by both amounts. The run recorded the slip as WARNING entries (decision log 73bcb5 and c8dba1) so the report can be read correctly.

**Corrective action.** Call `accumulate-agent-usage` only with the figures a dispatch returned, copied from the dispatch result. When a dispatch returned no figures, record `unmeasured` (as the `record-step` calls already do) and do not call the accumulator. A correction verb (subtract, or replace of the last sample) would remove the unrecoverable failure mode; it is a tooling gap in `manage-metrics`.

**Evidence.** Decision log of plan-15-directory-catalogs-persons: entries 73bcb5 (METRICS CORRECTION NOTICE, 09:55:55Z) and c8dba1 (10:36:35Z).
