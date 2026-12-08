envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:25:42Z

# Candidate lesson: after the pre-merge rebase, the HEAD binding blocked the merge because six steps were gated at the pre-rebase head

Source: decision log of plan-27-forms-stages, phase 6-finalize, branch-cleanup (entries c5b8d4, 0a79c5, ad230f, c6e5e5; 2026-12-01T17:48Z to 18:11Z).

## Observation

- The branch-cleanup classifier found 2 upstream commits (overlap, no content conflict, decision needs_user); the operator chose "Rebase and force-push onto the base", and the branch was rebased from 6e0d6bf to bc87be6. The pre-push quality gate re-ran on bc87be6.
- The pre-merge HEAD binding then refused: merge_candidate_not_gated, candidate bc87be6, ungated steps automatic-review, ci-verify, code-review, finalize-step-simplify, functional-review, sonar-roundtrip (recorded head 6e0d6bf). Merge blocked.
- The gate passed only with six waivers at bc87be6 (entry c6e5e5).

## Candidate rule (for the workflow, to be classified by the orchestrator)

A rebase that the pipeline itself performs under branch-cleanup should either re-run (or re-bind) the head-dependent steps on the rebased head as part of the same step, or the binding should recognise a content-preserving rebase, so landing does not need six manual waivers. Until then, expect the waiver prompt whenever the operator picks the rebase route.
