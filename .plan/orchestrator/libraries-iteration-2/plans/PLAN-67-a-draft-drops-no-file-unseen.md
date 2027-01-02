# PLAN-67: A draft drops no file unseen, and the review is tested with a lost push

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

A draft that puts a file at the path of a directory, without deleting the files of the directory, removes them all, and the save and the finalize publish that. GDR-STORE-3 asks for a conflict ("A put at a directory that keeps a file nobody deleted must be a conflict"), and two tests hold the opposite. Beside it, the test for two approvals at the same time runs them one after the other, so nothing tests a verdict whose push is lost; and a unit without the review can change the content of a finalized document without reopening it, against GDR-FORMS-18. After this plan the store refuses the put, the review is tested with a lost push, and content of a finalized document changes only through its `save`.

## Deliverables

1. **A draft refuses a file at a directory it does not empty.** `DraftReferences` refuses a write that puts a file at a path below which the tree it is written onto holds a file the same write does not delete: as a conflict, nothing written, with a detail that names the class of the problem and no path. It holds for the first commit of a draft (`create`, onto the tree of its parent), for a later one (inside the compare-and-swap, onto the draft's tree) and for `restore`, with or without expected blob ids, for a `Put` and a `PutBlob`, and for every caller above the store.
   A put whose directory the same write or an earlier write of the draft emptied is taken as today, in one save and over two saves. The save keeps its own check: a file another user put below the directory meanwhile is a conflict.
   `ReplacedDirectoryTest.inOneDraftAndFinalized` and `directoryEmptiedByAnother` put a file without the deletes; they change to the deletes and the put. New tests hold the refusal for the first and for a later commit of a draft, and that the draft and its files stay as they were.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A verdict and a reviewed finalize survive a lost push.** `ReviewTest.simultaneousApprovals` lets the other approval land before the first attempt of the save, so no push is lost. Let it land between the fetch and the push of the first attempt (`ScriptedOperations.beforePush`), show that the push was lost, and assert that both approvals are recorded and count. Add the same for a request for changes that lands before the push of a finalize, which then creates no version, and for a `save` of another person that lands before the push of an approval, which then is refused as given on another revision.
   When one of them fails, the main code is wrong: fix it when it is small, report it otherwise.
   - Skills: pm-dev-java:junit-core
   - Persona: module-tester
3. **Only `save` changes the content of a finalized document.** In a unit without `document.review`, a finalized state that has the reopening `save` may have a second transition on the mechanism `finalize` into a finalized state (`DocumentRules.reopening` forbids only the mechanism `save`). Called with changed content, it puts that content into the next version without a reopening. Refuse changed content there, from edits, moved binaries and the caller's draft alike, on every attempt of the save, as `TRANSITION_REFUSED`. The same transition without changed content stays valid, as GDR-FORMS-18 asks.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documents say what holds.** The design of `git-store` on GDR-STORE-3 and -5 and its usage guide (_To put a file in the place of a directory_) say where the put is refused; the sentence of `git-core/doc/design.adoc` on a put of `a` without any edit below it names that place. `git-forms/doc/design.adoc` cites the test of deliverable 2. And these sentences become true:
   `git-store/doc/design.adoc`, _Message_ rules: a reserved key is refused at the start of a line, and a line that starts with a space or a tab is taken; `git-forms/doc/usage.adoc`, the act `save` in review: approvals count for the revision they were given on, and those of a person who saved do not count; `StoreWriter.timesTakenOut` and the recipe in `git-store/doc/usage.adoc`: a state read while the branch is out is not current; `git-store/doc/design.adoc`, _Cost of the notes_: the table states the cost of the reader that exists, without the columns of a full read. The sections of `doc/module-reference.adoc` follow.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- Leave `InCoreWriter` unchanged: a put without any edit below it replaces a directory there, which is documented, and PLAN-01 of the epic `quality-report` works on that file. Of `StoreWriter.java` change Javadoc only.
- Plans of the epic `quality-report` may run beside this one and share documents: whoever lands later takes `main` in. The quality report itself is not in this repository's `doc/` any more once the ledger has landed; do not write into it.
- Each behaviour starts with a test that asserts the right behaviour and fails before the change. For deliverable 2, show in the pull request that the first push is lost.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history.
- Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the
  very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A draft write with a put at a directory that holds a file the write does not delete is a conflict, for the first and for a later commit of a draft; the draft reference and its tree are unchanged. The test fails at `7dded25e`.
- Deletes and a put in one draft write, in two draft writes and over two saves are saved and finalized, and `main` holds the file alone.
- A test counts at least two attempts of the save for an approval and for a finalize whose first push is lost, and asserts the outcome of each case of deliverable 2.
- In a unit without the review, a finalize out of a finalized state with changed content is `TRANSITION_REFUSED` and creates no version; without changed content it creates the next version.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `DraftReferences` checks a put at a directory only when the call expects a blob id at that path, and `InCoreWriter.replacedDirectories` only a put with a delete below it, at `7dded25e`.
  - verdict: corroborated | checked_at: 7dded25e | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DraftReferences.java (write, attempt, holds, create) and InCoreWriter.java:411-463
- OBSERVED: the save counts the files the draft dropped as changed by the draft, at `7dded25e`.
  - verdict: corroborated | checked_at: 7dded25e | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read SaveTrees.conflicts, overlaps and holdsUnchangedBelow; ReplacedDirectoryTest.inOneDraftAndFinalized expects Saved for a single put
- OBSERVED: the scripted lookup of `simultaneousApprovals` fires before the first attempt of the save, at `7dded25e`.
  - verdict: corroborated | checked_at: 7dded25e | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read ReviewTest.java:299-319 and AuthoredWrites.saveFromStep, which resolves the author before it saves
- OBSERVED: `DocumentRules.reopening` forbids another mechanism `save` into a finalized state and no mechanism `finalize`, at `7dded25e`.
  - verdict: corroborated | checked_at: 7dded25e | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentRules.java:384-407
- HYPOTHESIS: a unit as deliverable 3 describes it loads, and the finalize with edits creates a version with the changed content (`TransitionStep`, `TransitionGuards`). Confirm with the failing test before deliverable 3.
  - verdict: unverifiable | checked_at: 7dded25e | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: by reading only; the run confirms it with a test before deliverable 3

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DraftReferences.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/ReplacedDirectoryTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/ExpectedDraftTest.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionGuards.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionRunner.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentTransitions.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ReviewTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ReopeningTest.java`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-store/doc/design.adoc`
- OBSERVED: `git-store/doc/usage.adoc`
- OBSERVED: `git-forms/doc/design.adoc`
- OBSERVED: `git-forms/doc/usage.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/module-reference.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-64, PLAN-65
- After PLAN-64 (#317) and PLAN-65 (#314), both landed, whose majors it closes.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-67-a-draft-drops-no-file-unseen.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
