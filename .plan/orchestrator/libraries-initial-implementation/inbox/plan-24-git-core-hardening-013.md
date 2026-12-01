envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:15:53Z

# Q-Gate: weakened_test false positive on a test that became parameterized

Source: Q-Gate functional-review finding bfb7d8 (6-finalize, error, accepted by operator as false positive), plan-24-git-core-hardening.

## Record

The weakened-test detector counted 7 assertions present at 0f52e81 as gone from `JGitRepositoryOperationsTest` (`otherRefusalOfLeasedPush`, `staleOldValueOnRemote`). In fact `staleOldValueOnRemote` became the parameterized `lostRaceWordingOnRemote`, with the same 4 assertions over six wordings, and `otherRefusalOfLeasedPush` only gained rows. The review author and a separate verifier found no weakening in two rounds. The finding still blocked until an operator accepted it.

## Candidate lesson

This is a tooling signal for the functional-review weakened_test check: per-method assertion counting reports a false positive when a test method is renamed into a parameterized test. The check could match renamed or parameterized successors before it reports, or count assertions times parameter rows. Until then, expect an operator accept whenever a plan parameterizes an existing test.
