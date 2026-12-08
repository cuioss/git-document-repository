envelope_version=1
sender_type=plan
sender_id=plan-15-directory-catalogs-persons
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T12:44:12Z

## Candidate lesson: skip review re-fires when a head move carries no plan-content change

component=plan-marshall:phase-6-finalize category=improvement confidence=high

**Observation.** In plan-15-directory-catalogs-persons, finalize-step-simplify fired 10 times, functional-review 8 times and code-review 7 times (status.metadata.phase_steps firing_count). Every head move re-ran all three, including moves that changed no plan content. The rebase onto origin/main at 11:35Z (head 0cf31f3 -> 1f12d7a) brought in one upstream commit that touched only `.github/workflows`, and it still re-fired simplify, functional-review and code-review. The 6-finalize phase holds 73% of the plan's tokens (9.03M recorded, about 8.51M after removing the invented values of candidate -003). A multi_module feature plan is anchored at a 2.5M-token error threshold, and this plan recorded 12.37M in total.

**Why it matters.** A functional or code review round costs 200K to 430K tokens per dispatch here. Re-running both on a tree whose plan-attributable diff is unchanged buys no new detection.

**Corrective action (for the orchestrator to weigh).** Before re-firing, classify the head delta: (a) a rebase whose plan diff (`origin/main...HEAD` restricted to the plan footprint) is byte-identical, (b) a docs-only change, (c) a code change. Re-fire nothing for (a), only a review of the changed documentation for (b), and the full set for (c). A small verb that returns the step set for a given delta would keep this deterministic.

**Evidence.** work.log 297-316, 391-397, 483-509, 597-614 (re-fire lines with head transitions); metrics.md 6-finalize row; decision log 716f94 (the 11:35Z rebase classified no_overlap, .github/workflows only).
