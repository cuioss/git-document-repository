envelope_version=1
sender_type=plan
sender_id=rb-14-document-inspection
epic=libraries-iteration-2
kind=landing
created=2026-12-22T23:00:53Z

```landing-facts
schema=landing-facts/1
plan_id=rb-14-document-inspection
epic=libraries-iteration-2
pr=#206
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# Landing of PLAN-14, document inspection

Pull request #206, merged through the merge queue as `22b0a23c` on 2026-12-22. One pull request, 33 files, no split.
The worktree is removed, the branch `feature/14-document-inspection` is pruned locally and on the remote, and `main`
is at `22b0a23c`. Executor and lane were both at 0.1.2312. The call named no effort; the Hand-Off Command of the spec
names `high`.

## Deliverables

1. **Name field of a kind: met.** The schema keyword `gdr-title` on one top-level string property. A second mark, a
   mark elsewhere and a non-boolean value are `MALFORMED` at parse, also in a schema only a reference selects
   (`SchemaChecks.checkMark`, `SECOND_TITLE`). `FormSchema.titleProperty()` exposes the property; the index entry of
   `Stages` keeps the name as the plain component `Stages.Entry.name()`, left out of `toString`. Test that fails
   without the change: `NameFieldTest.secondTitleRefused`.
2. **Kind in the document: met.** Every save writes `gdr.kind` (`StateMerge.merge`, `DraftStaging`). A read whose
   recorded kind differs is `MALFORMED` with `<path>: gdr.kind: not the kind of the collection`, naming neither kind
   (`TransitionStep.stateOf`; the contributors of `Stages` and `Deadlines` keep such a file as unreadable;
   `Attachments` refuses it). Test: `RecordedKindTest.mismatchedRecordedKindRefused`.
3. **Listing tool: met.** `ListDocuments [--names] <git-dir> <configuration-dir> <alias>`, one tab-separated line per
   document and numbered entry: key, creation time in UTC, kind, state, name. It writes nothing, keeps no index, reads
   every blob bounded, prints a name only with `--names` and to standard output only. Test:
   `ListDocumentsTest.listsBothKinds`, a fixture repository with a per-document and a numbered kind.
4. **Decision and documentation: met.** ADR-0008 (`#identity-and-name`, and the rejected alternative "A directory
   named after the document" with the four reasons), requirements GDR-FORMS-14 to 16, their design sections, the usage
   section `#inspecting` with the `git grep` view and the tool, the layout diagram, the `git-forms` paragraph of
   `AGENTS.md`.

Done when: `verify` green at the final head `59932393` locally (4664 tests) and on the CI matrix (Java 25, 27);
`verify -Ppre-commit` as the last build at that head rewrote nothing, its earlier runs rewrote five files of the
change (formatting, commits `cfb7bc5a` and `ea94b246`) and none outside the footprint; Sonar at the head, analysis
revision equal to the head: 0 open findings, quality gate `OK`, 97.4 % coverage on new code.

## Hypotheses

- **"PLAN-11 has landed the reserved block in the decided form `gdr: {state, completion}`": confirmed with a
  correction.** At the base `caadb7c8`, `git-forms/src/main/java/de/cuioss/git/document/forms/Reserved.java:38-47`:
  the block of `document.yaml` holds `state` and `files`; `completion` lies in the block of a split part, not beside
  `state`. `kind` was added beside `state` in `document.yaml`. The codec writes undeclared keys in lexicographic
  order, so the stored block reads `files`, `kind`, `state`, not the order of the spec's example.
- **Expected surface: confirmed, with four paths outside it.**
  `git-store/src/main/java/de/cuioss/git/document/store/Ulid.java` (`time` made public, for the creation time),
  `doc/resources/diagrams/document-directory-layout.svg` (the layout diagram shows `gdr.kind`),
  `doc/concepts/schema-driven-documents.adoc` and `doc/adr/0010-…adoc` (both called `gdr-title` "a design of
  PLAN-14"; now a link to GDR-FORMS-14). `doc/adr/` and `doc/requirements/git-forms.adoc` were touched as expected.

## Findings

- **The id of a kind is now a lasting constraint.** Reads of the history check the recorded kind too
  (`Deadlines.holdsState`, `TransitionContext.enteredFrom`). A kind whose `id` changes in `kinds.yaml` therefore
  cannot be repaired by rewriting the current files: the deadlines of a state run and a resumed finalize still reach
  revisions with the earlier id and end `MALFORMED`. CodeRabbit raised it as two architecture findings. The design
  (GDR-FORMS-15) and the usage limits now say that the id is fixed once a document is saved under it.
- **`RepositoryReader.history` of `git-core` walks by commit time.** In a merged history a commit with an earlier
  commit time than its parent is listed after that parent. `ListDocuments` had this defect in its own walk (found by
  CodeRabbit, fixed with `RevSort.TOPO`, regression test `firstCommitOfAMergedHistoryWithSkewedClocks`).
  `Deadlines` and `TransitionContext.enteredFrom` read `history` and assume newest first. Not changed: `RevSort.TOPO`
  consumes the whole history before the first commit (JGit 8.0.0 `TopoSortGenerator`), which would end the paging of
  `history`, and `git-core` is outside this plan.
- **The first version of the listing was quadratic** (one scan of the references per document branch, one history
  walk per entry). The review agent of gate 2 found it; it now reads each branch tip at the path of its file and
  takes the first commit of every entry of a collection from one walk.
- **An unknown `gdr-*` keyword is still ignored silently**, so a misspelt `gdr-titel` gives a kind without a name
  field and no refusal. That is the inbound point "reserve the prefix", left out (see Decisions).
- **A successful run can write a log record to standard error**: `KindConfiguration` logs `GIT_FORMS-1` at INFO, and
  the default handler of `java.util.logging` writes there. It carries the number of kinds and the directory, no
  document data. The design says so.
- **`review-gate` reported 0 review-body findings; the body held 3** (two architecture findings and one comment
  outside the diff). The landing figures are my count.
- **Sourcery did not review**: its monthly allowance of lines is used up until 2027-01-01. It is optional.

## Decisions taken without asking

- A file without `gdr.kind` is accepted and its next save records the kind; no migration of stored files.
- The kind a draft or a tip names is never taken: the save always writes the id of the definition's kind.
- `VerifyOutput` and `OutputCheck` do not check the recorded kind.
- The id of a kind is fixed once used (documented); no mechanism for a former id.
- Format of the listing: key `<collection>/<id>`, time as `2026-03-04T05:06:07Z`, tabulator as separator, exit codes
  0, 1 (a document left out as unreadable) and 2; an id that is no ULID prints `-` as its time. The sketch in the
  spec's objective shows two spaces and `yyyy-MM-dd HH:mm`.
- A requirement of its own for the tool, GDR-FORMS-16. The spec names requirements for the name field and the kind.
- `LocalFiles` extracted from `VerifyOutput` and shared; `KindConfiguration.fromDirectory(Path)` (package-private)
  reads `kinds.yaml` without a registry, any `repository` of the form `[a-z0-9-]+` counting as an alias.
- No new `LogRecord`.
- The inbound points D2 to D4 (reserve the prefix `gdr-`, `VerifyConfiguration`, `--validate`) are not implemented:
  the spec leaves them to the owner.
- `main` moved during the run (#207, `cui-java-parent` 2.2.0). It was merged into the branch and gates 1 and 3 to 5
  ran again at `59932393`.
- Builds after a terminal `timeout` ran with an explicit `--timeout` (see Residue).
- **Commits without a formal review entry:** the review of CodeRabbit on record is of `ea94b246`. `a8a685f2` (the
  fixes of that review) was assessed by CodeRabbit in its thread reply and in its summary comment, which reads "up to
  59932 … No defect remains identified", and its check ended `SUCCESS` on `59932393`; no new review entry was posted.
  `59932393` is the merge of `main` and brings `pom.xml` of #207 only. No trigger comment was posted: CodeRabbit
  started on its own when the pull request opened, and `resolve` marks it `review_complete_after_handling`.

## Questions asked

None.

## Residue

- **For the owner:** whether a kind may ever change its id (a "former id" in `kinds.yaml`, or a rule that it never
  does); the three inbound points D2 to D4; whether `RepositoryReader.history` should give a topological order.
- **Not changed, unreachable today:** `LocalFiles.holdsSymbolicLink` checks `base/<elements>` while the read resolves
  an absolute `file` against `base` to the file itself. `KindConfiguration.relativePath` refuses an absolute
  reference before it gets there.
- **Tests:** the expectations of `ListDocumentsTest` hold `\n` and `/` literally, as `VerifyOutputTest` does.
- **Runbook:**
  - `test -pl git-forms -am` is a command the project has not measured: its first run ended `timeout` at the 300 s
    floor with 3284 tests passed and none failed.
  - `verify -Ppre-commit` ended `timeout` at its learned bound of 765 s once, with 4000 tests passed and none failed,
    while the machine had a load average of 10 to 12 from other work. The re-run with `--timeout 1500` took 554 s.
  - The harness told this session not to `cd` to the main checkout; the runbook requires every script call from
    there. The runbook was followed.
  - The call carried no `effort=`.
