envelope_version=1
sender_type=plan
sender_id=plan-15-directory-catalogs-persons
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T12:44:21Z

## Candidate lesson: report and restore -Ppre-commit rewrites outside the plan footprint

component=plan-marshall:pre-push-quality-gate category=improvement confidence=high

**Observation.** In plan-15-directory-catalogs-persons, every whole-tree `verify -Ppre-commit` run rewrote 4 test files in `git-forms` and 5 in `git-store`. Those modules were consumed and not changed by the plan; the cause is formatter drift already on `main`. Each time, the leaf restored them by hand with `git restore` and told the orchestrator so: the pre-push quality gate (decision log 7f823d) and execute envelopes 4 and 5 did this. Nothing in the tooling detects or reports the drift. A leaf that forgot the restore would have put unrelated files into the PR.

**Project follow-up (git-document-repository).** The drift itself should be fixed once on `main` (run `-Ppre-commit` and commit the 9 rewrites in a chore PR), so that later plans of this epic stop hitting it.

**Corrective action (for the orchestrator to weigh).** After a pre-commit run, the quality gate lists rewritten paths outside the plan footprint, restores them and reports them as baseline drift, with a pointer to a chore fix. That replaces the hand-run `git restore` in each leaf.

**Evidence.** decision log 7f823d; execute envelope 4 hand-back ("rewrite test files in git-forms (4) and git-store (5), which is the known formatter drift; I restored them with git restore"); execute envelope 5 hand-back (same).
