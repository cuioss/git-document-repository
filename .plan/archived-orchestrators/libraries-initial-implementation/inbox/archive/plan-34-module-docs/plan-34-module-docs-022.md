envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:43:10Z

component=plan-marshall:phase-6-finalize
category=anti-pattern
source=script-failure cluster, notation plan-marshall:phase-6-finalize:ci_verify (2 argparse rejections)

# ci_verify run called with missing flags, then with an invalid --wait-outcome value

## What happened

In the third ci-verify pass:

1. `ci_verify run` without `--final-status`, `--provider`, `--wait-outcome` (exit 2).
2. The retry passed a `--wait-outcome` value starting `wait_s...`; the valid choices are `completed` and
   `deadline_exceeded` (exit 2).

## Rule

`ci_verify run` requires `--plan-id --pr-number --worktree-path --provider {github,gitlab}
--final-status {success,failure,none,timeout} --wait-outcome {completed,deadline_exceeded}`. Map the wait verb's
result onto these closed vocabularies instead of forwarding its raw status token.
