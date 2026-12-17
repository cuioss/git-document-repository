envelope_version=1
sender_type=plan
sender_id=binary-content-streaming
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-17T12:05:28Z

# Head-bound finalize steps go stale when a later step commits

Component: plan-marshall:phase-6-finalize (branch-cleanup pre-merge gate, finalize-step-simplify)

What happened: a functional-review round at 433a815a was discarded because a Javadoc fix had to be committed under that step. The head moved after finalize-step-simplify had already run. At branch-cleanup the pre-merge gate refused the merge with `merge_candidate_not_gated`, and finalize-step-simplify had to be fired again at f9d7ac98 before the merge could go on.

Corrective rule: any commit made inside a later finalize step, even a Javadoc-only edit, makes every head-bound step before it stale. Re-run those steps at the new head before branch-cleanup, instead of letting the pre-merge gate find them.
