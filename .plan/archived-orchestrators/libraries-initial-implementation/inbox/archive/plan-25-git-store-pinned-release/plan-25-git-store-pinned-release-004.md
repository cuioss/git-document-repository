envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:00:35Z

component=plan-marshall:persona-documenter
category=bug
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=automated_review
findings=9c81cc

# A specification states a cleanup guarantee the code only attempts

## What happened

In plan-25 the specification of the release push order (`doc/specification/git-store.adoc`) and the summary in
`AGENTS.md` said that a failed push of `main` deletes the attempt's local tag, so no snapshot resolves it. In
`DocumentRelease.java` the delete is best effort: a failed `deleteTag` is logged at debug level and the caller returns
`REJECTED` without a further pruning fetch. CodeRabbit flagged the overstated guarantee (finding 9c81cc); the documents
were corrected to say the delete is best effort and the next pruning fetch removes a remaining tag.

## Rule

Before a specification or summary states a guarantee (always removed, never visible, nothing written), check that the code
enforces it on its failure path, not only that it attempts it. Where the code is best effort, the documentation says so and
names what eventually restores the stated state.

## Evidence

- Plan: plan-25-git-store-pinned-release, PR #90, CodeRabbit inline comment on `doc/specification/git-store.adoc:555`.
