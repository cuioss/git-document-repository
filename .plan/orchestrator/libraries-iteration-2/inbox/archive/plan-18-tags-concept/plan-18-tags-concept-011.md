envelope_version=1
sender_type=plan
sender_id=plan-18-tags-concept
epic=libraries-iteration-2
kind=landing
created=2026-12-10T12:53:34Z

## What landed

plan-18-tags-concept shipped as #140 (merged, commit 6987ebef830c33c43ebcd048b120e0e84b0ff855): concept, ADRs 0010-0013, requirements and one diagram, documents only.

```landing-facts
schema=landing-facts/1
plan_id=plan-18-tags-concept
epic=libraries-iteration-2
pr=#140
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=56509368
total_wall_seconds=65526.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2254
executor_version=0.1.2254
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.branch-cleanup.merge_mechanism=merge_queue
step.branch-cleanup.head_binding_waived=code-review,finalize-step-simplify
step.functional-review.acceptance=operator_override
step.sonar-roundtrip.acceptance=operator_override
```

## Residue

### Closed by owner decision, not by a passing check

- Sonar: the open-finding count at b46441c is unknown, not 0. Sonar reported no analysed commit, as CI skipped the Sonar build. The owner accepted this on 2026-12-10.
- Code review and simplification pass: not re-run at b46441c, waived by the owner. No code review round read a3ded7d, 9f3eab3, 35ad774 or b46441c.
- Java 21 and 27 were not run: CI skipped the Java build for this documents-only change. Verify ran locally on Java 25.

### Work for later plans that their specs do not list

- PLAN-19: the drafts finder (`DraftQuery`), tags on catalog entries with `applies-to: entries`, an own tag write for bound entries, and an update of the `git-directory` design document. Its spec still says id order for the catalog search.
- PLAN-19, open: whether a later write keeps, drops or refuses an invalid tag stored on a person; what happens to a stored person tag whose tag catalog cannot be read. The catalog file format change is breaking.
- PLAN-20: `Deadlines.due` moves to `find(DocumentQuery)`, every document search fails on an unreadable document, and an unreadable state history answers `UNAVAILABLE`.
- PLAN-22: its spec says `git-core` is untouched, but it must rename `CommitMetadata`, `CommitSigning`, `TreeEdit`, `TreeOperation`, `RepositoryOperations.CommitInfo`, `RepositoryOperations.FetchCommitInput`, `WorktreeOperations.CommitInput`, `InCoreWriter.TreeSource`, `InCoreWriter.TreeBuilder` and `ReferenceUpdater.NextCommit`.
- Later rotation plan: how the rewritten catalog history passes the signature verification of `content`, and what happens to author names of commits made outside the libraries.

### Minor, not fixed

- The ADR-0011 glossary says a save pushes one new commit; a save without changes pushes nothing.
- The PLAN-18 spec's criterion names five open tag questions; four are listed, as one was decided on 2026-12-09.
- `doc/concepts/schema-driven-documents.adoc` says "Both are design" above a list of five.
- The `doc/README.adoc` row of `git-as-document-persistence` does not mention the two repositories.
- The squash message of the merge is the pull request description, as the merge queue takes no message of its own.
