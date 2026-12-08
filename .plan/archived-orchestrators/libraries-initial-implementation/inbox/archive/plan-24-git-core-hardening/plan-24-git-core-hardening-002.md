envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:14:28Z

# A head move in finalize re-runs every head-dependent step, so late small fixes cost a full cycle

Source: dispatcher observation (2), 6-finalize, plan-24-git-core-hardening (PR #94).

## What happened

In finalize, every commit that moves the branch head runs all head-dependent steps again: simplify, functional review, code review, the pre-push quality gate, CI and the review bots. Small late fixes, such as an annotation or one Javadoc line, each cost a full review-and-CI cycle. Other plans of the epic merged to `main` while this plan was in finalize, which forced two rebases. Each rebase moved the head and started the cycle again. The operator rejected one CodeRabbit nitpick (ded149) only to avoid another cycle.

## Candidate lesson

Batch late fixes before the head moves. Collect every review and bot request of a round and land them in one commit, not one commit per comment. Where the epic allows it, sequence merges of sibling plans so a plan in finalize is not rebased several times. Track this as a cost: the number of finalize head moves per plan and what triggered each one.
