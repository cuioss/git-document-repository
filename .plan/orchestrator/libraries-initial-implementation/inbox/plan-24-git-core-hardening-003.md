envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:14:37Z

# A review-bot fix to a file no deliverable declares is graded an unrequested change and blocks

Source: Q-Gate functional-review finding 8f205c (6-finalize, accepted by operator override); review-bot finding 2f338d (CodeRabbit, fixed by TASK-016); dispatcher observation (3); plan-24-git-core-hardening.

## What happened

CodeRabbit found that `@LocalRepository` constructor fixtures read the host Git configuration before `beforeEach` installed the hermetic reader. The fix (TASK-016) turned `HermeticGitConfigurationExtension`, an exported `git-testing` type, into a `TestInstancePreConstructCallback`. No deliverable declared that file as a behaviour change. The functional review then graded it `unrequested_change`, which is blocking under review-rubric section 2. The run passed only through an operator override. The change stayed inside the subject of deliverable 6 and its module, and specification GDR-TEST-4 and the tests were updated with it.

## Candidate lesson

When verification feedback turns a review-bot comment into a fix task that touches a file outside every deliverable's affected files, the plan has to choose before execution. It amends the outline so a deliverable declares the file and the behaviour change. Or it records the operator override at triage time. Without either, the next functional review blocks, and an override only after the review costs one more round.
