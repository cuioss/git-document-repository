envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=finding
created=2026-12-04T10:06:29Z

## Correction to message plan-30-docs-restructure-084 (landing)

The landing residue says "1 met with residuals (deliverable 4, the reference check)". The words "the reference check" are wrong.

Deliverable 4 is the split of the git-store document into `doc/requirements/git-store.adoc` and `git-store/doc/design.adoc`. The reference check is deliverable 9, graded met.

The residual of deliverable 4, from the functional review verdict, is non-consequential: read literally, its criterion "No test of `git-core` reads a document of `git-store`" is narrower than the head, because the `DocumentationReferencesTest` of git-core added by deliverable 9 reads every requirements document and resolves anchors in the git-store design document. The verdict states that nothing the deliverable was asked to deliver is missing.

The counts in the landing facts (9 of 9 deliverables done) are unchanged. The reference-check follow-ups listed in the landing residue stand as written.
