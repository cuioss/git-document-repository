envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:29:33Z

# Candidate lesson: every -Ppre-commit quality gate rewrote about 18 files outside the task, and each leaf restored them by hand

Source: plan-retrospective of plan-27-forms-stages (chat-history and llm-to-script aspects), hand-back notes of the execute dispatches for TASK-011 and TASK-013 (and later fix rounds).

## Observation

- The quality gate `verify -Ppre-commit -pl git-forms -am` runs the OpenRewrite recipes and the formatter. On a tree that was clean before the run, it rewrote about 18 files the task did not touch, in git-core and git-store tests and in git-forms main and tests.
- Some rewrites are regressions, not formatting: inserted `/*~~(TODO: Use CuiLogger...)~~>*/` markers in test code, changed exception signatures, and removed the continuation indent of record parameters (Stage.java, VerificationRequest.java).
- Each leaf noticed it, restored the files to HEAD, and reverted formatter-only hunks in its own test file, so nothing was committed. The work was repeated in every fix round that ran the gate.
- The 15 earlier candidate-lessons of this plan do not cover it.

## Candidate rule

Treat this as a project configuration debt, not a per-plan step: either make the `pre-commit` profile converge (run it once across the tree on its own branch and fix or exclude the recipes that insert TODO markers or change signatures), or restrict the gate's rewrite to the task's footprint. Until then, a leaf that runs `-Ppre-commit` must expect out-of-footprint churn and restore it before committing.
