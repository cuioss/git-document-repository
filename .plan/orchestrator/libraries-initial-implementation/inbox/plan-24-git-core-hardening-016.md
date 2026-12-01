envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:16:17Z

# Q-Gate (outline + plan): ownership of git-store.adoc hits split across deliverables

Source: Q-Gate findings f88cdf (3-outline, deliverable 7, warning) and 155935 (4-plan, deliverable 1, warning), both taken into account, plan-24-git-core-hardening.

## Record

- f88cdf: open point OP2 decided that the two lost-lease wording hits in `doc/specification/git-store.adoc` are corrected together with deliverable 7. Deliverable 7 did not list the file. The operator confirmed that the specification document is in scope although the git-store module is not.
- 155935: deliverable 1 said its three "without regard to case" hits in git-store.adoc are corrected in the same commit, but deliverable 1 did not list the file, while TASK-001 only listed the hits and TASK-009 (deliverable 7) corrected them. The fix made deliverable 7 the only owner of git-store.adoc.

## Candidate lesson

When a request excludes a module ("no change to git-store") but its specification document needs corrections, state in the outline that the module's specification document is in scope, and give each shared document one owning deliverable. Two deliverables that each claim part of one file make outline text, tasks and Q-Gate disagree.
