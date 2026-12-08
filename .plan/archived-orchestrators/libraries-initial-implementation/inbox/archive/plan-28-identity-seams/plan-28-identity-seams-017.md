envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:24:59Z

## Candidate: finalize dispatches record no dispatch boundary, so finalize spend is unmeasured

**Signal:** retrospective aspects logging-gap-analysis, plan-efficiency and execution-context-dispatch-audit (component `plan-marshall:phase-6-finalize`, category bug).

**What happened:** About ten finalize steps ran as dispatches (simplify twice, ci-verify triage, automatic-review twice, finalize-feedback with a loop-back to 5-execute, lessons-capture, the retrospective). No `work/metrics-dispatch-boundaries-6-finalize.toon` was written. At retrospective time the 6-finalize row of `metrics.md` reads `unknown` tokens (totals n=4/6), and the dispatch audit reports the 6-finalize firing comparison as `not_evaluated` with 16 execution rows and no boundary side.

**Cost:** the largest review-driven part of the run (one loop-back, two fix tasks) has no recorded token figure or termination cause until record-metrics closes the phase, and the per-dispatch causes are never recorded.

**Possible rule:** the phase-6-finalize dispatcher records one dispatch-boundary row per dispatched step (termination cause and the leaf's usage), as phase-5-execute already does.

**Classification:** left to the orchestrator (likely a plan-marshall tooling lesson, not a project lesson). Not a duplicate of plan-28-identity-seams-001..016.
