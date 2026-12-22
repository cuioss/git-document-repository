envelope_version=1
sender_type=plan
sender_id=rb-11-layout-revision
epic=libraries-iteration-2
kind=landing
created=2026-12-22T19:18:42Z

```landing-facts
schema=landing-facts/1
plan_id=rb-11-layout-revision
epic=libraries-iteration-2
pr=#204
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

# Landing of PLAN-11, layout revision

Pull request #204, merged through the merge queue as `e85c9a77` on 2026-12-22. One pull request, 81 files, no split.
Run by `/land-spec`; the call named no effort (the spec's hand-off line says `effort=high`), so the block says
`not-named`.

## Deliverables

All six are met as written; each "Done when" is listed with its evidence in the body of #204.

1. **Attached files.** `Attachments` (`attach`, `detach`, `open`, `path`) and `Attachment` in `git-forms`. Path
   `files/<ulid>.<ext>`, entry `gdr.files.<ulid>`, bytes through `Binaries.upload`, read as `BinaryContent`, limit
   `store.binaries.max-size` lowered by `attachments.max-size` of the kind. Erasure statement in
   `doc/concepts/data-protection.adoc`.
2. **Split parts** under `parts/<property>.yaml`; the refusal of a split property named `document` is gone.
3. **Reserved key `gdr`** (`state`, `files`, in a part `completion`); a schema that declares it is `MALFORMED` at load.
4. **A numbered entry is a directory**; the first save moves `<collection>/<ulid>/` to `<collection>/<number>/` in
   the commit that allocates the number. `SaveStep.Edits` gains `moves`.
5. **Decision and documentation**: ADR-0008, GDR-FORMS-3 requirement and design, README with a new diagram, usage and
   extending guides, the ULID sentence, `AGENTS.md` (the paragraphs of `git-forms` and `git-store`).
6. **Retry of a failed document** when its source moves, and WARN `GIT_STORE-117` for the skip.

Evidence that tests fail on the old code: `DocumentDirectoryTest` on `git-forms/src` of `origin/main` ran 5 with 4
failures and 1 error; `StoreIndexTest` on `StoreIndex.java` of `origin/main` failed 5 of 54.

Gates at the merged head `2ca3b319`: `verify -Ppre-commit` success with nothing rewritten, `verify` success, CI green
on Java 25 and 27, Sonar 0 open issues and 0 hotspots at that revision, quality gate OK, coverage of new code 95.5 %,
review gate `merge_allowed: true`.

## Hypotheses

- "No caller outside the numbered entry needs the file form `<collection>/<id>.<suffix>`": refuted, as the rescoped
  spec already says. `DocumentPaths.key` of `git-store` keeps the file form, and the person directory uses it. Left
  untouched.
- Expected surface: confirmed. Beyond it the pull request touches `doc/concepts/` (schema-driven documents) and
  `doc/resources/diagrams/` for the new diagram. No other module is touched.

## Findings

1. **The lock-order lead of PLAN-17 is a real deadlock.** A test ran a listener that fetches against a contributor
   that fetches a move of the listener's branch: both threads were parked after 41 s. Fixed in this pull request: a
   thread that holds the lock of the indexes never waits for the lock of a subscription
   (`StoreIndexTest.listenerAndContributorThatFetchDoNotDeadlock`).
2. **The first version of deliverable 6 lost accepted retries** (found by CodeRabbit, both confirmed against the code
   with a test that failed first). A retry that completed dropped its record at once. A refresh that another document
   then ended, or that left the source unread, published no entry for it, and the next refresh did not call it again.
   The record is now dropped only when the entry is published.
3. **`attach` and `detach` could replace a concurrent draft write** (CodeRabbit, major). Fixed with a new public
   method of `git-store`, see the decisions.
4. **Consequence of deliverable 6 as specified**: a contributor that throws for a document for good costs one
   operation per commit of its source, where it cost one in all before. Javadoc and design say so.
5. **Deliverable 6 does not cover the note of PLAN-21**: a file above the bound of a blob is no contributor failure.
   It writes no record and leaves its whole source unread (`GIT_STORE-113`), as before.
6. **The save of the store merges no file by content.** "A concurrent change of the same file is a conflict" holds
   under the blob id the caller expects; the documents say it this way.
7. **Sonar found 12 code smells the local sweep did not predict** (10 at the first head, 2 after the review fixes):
   repeated literals, a constant that differs from a method only by case, a wildcard return type, method complexity,
   a test with too many assertions, an unused `throws`, a Javadoc separated from its field. All fixed.
8. **`Rfc3161ObtainTest.shouldNeverRenderToken` of `git-timestamp` is flaky**: one local run failed with a
   `ConcurrentModificationException` in `logTexts`, which iterates the live record list of the test log handler while
   a mock-server thread logs. `AGENTS.md` asks for `List.copyOf` there. Not touched here.

## Decisions taken without asking

- The deadlock fix is part of this pull request (the spec forbids a locking change only "without a shown cycle").
- **New public API in `git-store`**: `Binaries.draft(caller, key, edits, binaries, expectedBlobIds, message)` with the
  constants `CHANGED_SINCE_READ` and `INVALID_EXPECTED_PATH`. It compares the expected blob ids inside the
  compare-and-swap of the draft reference. Chosen over write-then-repair in `Attachments`, which could not keep the
  concurrent write.
- `IndexContributor.reads(path)` (default `true`), so the index opens no attached file.
- The records of a source are kept in the order of recording (`LinkedHashMap`), which defines the order of retries.
- A file below `files/` that is no regular or executable file is refused at the save; a `gdr.files` that is no mapping
  reaches the check instead of being normalised away; the data model is checked before the reserved block is left out;
  `gdr` is refused in every in-place applicator of a schema.
- The limit of a kind is applied by `attach` only; a save measures no file.
- GDR-FORMS-3 gains four statements, each restating an owner's decision of 2026-12-08 the spec records.
- The README keeps its transition diagram and gains the directory diagram.
- **Commits no reviewer saw in a full review**: CodeRabbit reviewed `66fe9218` in full. `8bc6c81a`, `9336d3b7`,
  `800f1437`, `624e0abd`, `e4b32f7e`, `24010bfb` and `2ca3b319` were read by it only through its thread follow-ups
  (it confirmed the index fix of `2ca3b319` in its thread). Sourcery refused the pull request for its size.
- The finding of CodeRabbit's review body was answered as out of scope and documented as a limit (see residue).

## Questions asked

None.

## Residue

- **First save of a new numbered entry**: a draft write under the ULID key that lands while that save runs stays the
  draft of the ULID key and does not follow the entry to its number. This is the draft settlement of the store for
  every late draft write. Stated as a limit in the design of GDR-FORMS-9 and the usage guide; a handoff to the key of
  the number needs a follow-up plan in `git-store`.
- `DraftStaging` of `git-forms` still detects an overtaken draft and restores it best effort (usage guide, known
  gaps). It could use the new conditional draft write.
- The flaky `Rfc3161ObtainTest.shouldNeverRenderToken` (finding 8).
- No test asserts the freeze with more than two newly failing documents.
- The review gate reported `review_body_findings_total: 0`; the review body held one finding (my count is 1).
- Runbook: `verify -Ppre-commit` needs an explicit `--timeout 1200` here. Without one it ended as `timeout` under the
  learned bound of 510 s, although the runbook says to pass none. `-Dtest=A+B` selects no test; the comma form does.
- Runbook: its Sonar note names the unused-variable rules only. The rules of finding 7 are as cheap to check before
  the first push.
