# PLAN-55: A reference that cannot be read is never taken for one that is not there

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

JGit 8.0.0 lists loose references without an error for what it cannot use: a directory it cannot list is an empty one (`RefDirectory.scanTree`), and a
reference file it cannot read, an empty one, one of fewer than 40 bytes and one that holds no object id is no reference (`LooseScanner.scanOne` catches every
`IOException` of `scanRef`, which returns `null` for the short ones). Two medium findings of the quality report describe the effect: SEC-B-7
(`doc/quality-report/security-integrity.adoc`) and STORE-C-2 (`doc/quality-report/git-store-index.adoc`); read them there first. PLAN-51 (#286) closed the case of the
draft expiry for a directory and a file that cannot be read, and left two majors (`landings/PLAN-51.md` of this epic): M1, a damaged reference file that can be read still
counts as no reference, and M2, a draft whose commit cannot be parsed ends the garbage collection of every run while the documents say it goes on. After this plan one checked
listing in `RepositoryReader` of `git-core` serves every caller that decides something from a list of references.

## Deliverables

1. **One checked listing of references in `RepositoryReader`** (SEC-B-7, STORE-C-2). It answers the references below a prefix, and all of them, as `getRefsByPrefix` and
   `getRefs` of JGit do, and ends with an `IOException` when a directory below `refs/` cannot be listed, or a loose reference file is there that JGit does not answer:
   unreadable, empty, cut off or without an object id. The exception names no reference (GDR-NFR-3). It must hold beside a running fetch, save and background collection
   of the same clone: a reference deleted, created or packed between the two reads is no fault, and a lock file (`.lock`) is none. A repository in the `reftable` format, which the
   main classes may be given, keeps its present answer. State the cost for a clone with 10,000 loose references: the index asks at every refresh.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The expiry destroys no draft behind a damaged reference file** (M1). `DraftExpiry.readLooseReferences` (`DraftExpiry.java:359-385`) reads the start of every file and
   does not look at it, so an empty or cut-off file, as a crash or a full disk leaves it, passes; the draft is then in no list, its record of an applied commit is
   deleted as orphaned, and the collection with the expiry `now` destroys its commit while the run may answer `OK`. A file above an older entry of `packed-refs` loses the newer
   commits the same way. The expiry uses the check of deliverable 1 before its first delete: `FAILED`, nothing deleted, nothing collected. The usage guide says how an operator
   finds the damaged file and what can be recovered before it is removed.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **An unreadable draft and the collection** (M2). A reference below `refs/drafts/` is a root of the collection, so a draft whose commit JGit cannot parse ends it as `FAILED`
   at every run, and what the drafts and uploads of all users left is never collected. `unreadableDraftStopsNobody` uses a commit the collection can read, and
   `unreadableDraftNamingALaterDraftHidesNothing` does not assert `undone()`, so no test shows it. The user cannot remove the draft either: `discardDraft` ends as `FAILED`, since JGit parses
   the old tip (`RefUpdate.safeParseOld`), while `git-store/doc/usage.adoc:570` offers it.
   **Question to the owner, before the code:** the collection stays `FAILED` until the draft is removed, every document says so, the answer and the log tell the operator that a draft
   is the cause, and `discardDraft` can remove such a draft (recommended: nothing is destroyed without a person deciding it), or the expiry takes such a draft out of the
   references by itself, which loses it, and the collection goes on.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
4. **Index, hold, draft search and inbox** (STORE-C-2, SEC-B-7). `StoreIndex` (`:806`, and `:423` for the fetched tips) marks the source unread, so it is stale and its
   finders are `UNAVAILABLE`; the draft search (`DraftReferences.java:490`) is `UNAVAILABLE`; `BranchHold` (`:224`, `:472`, `:475`) ends as `FAILED` and records new signers only after a complete listing;
   `OpenMessages.carried` of `git-messaging-inbox` (`:130`) and `UnreadCollections` (`:100`) refuse. Go through the other calls of `getRefsByPrefix` and `getRefs` in the main sources of all
   modules, 25 lines at `9de2bd03`; each uses the checked listing, or the pull request says why a missing reference does no harm there.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Checkpoint, versions and the CI checks** (SEC-B-7). `anchor()` writes no checkpoint from an incomplete list (`Checkpoints.java:203`, `:234`); `VersionTags` (`:190`) and
   `AnchorVerification` (`:453`) end with the failure, so `VerifyAnchors`, `VerifyFourEyes` and `ListDocuments` (`:399`) exit `2`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents, and the false sentences PLAN-51 left.** The requirement and the design of the checked listing (`git-core`), what each caller answers; the claims M1 and M2 name:
   `StoreWriter.expireDrafts`, `DraftExpiry.java:135-139`, GDR-STORE-7 with its design, the table of endings in the usage guide, the `*Fixed:*` lines of STORE-B-6 and SEC-B-6. With them, from the
   landing record: "the first step it left undone" is not true for a locked upload with a failed collection (`DraftExpiry.java:523-537`); "every run must log the number" holds
   for the runs that reached the deletes only (GDR-STORE-7); the lists of lock holders name `Binaries.open` (`CloneWrites.java:224`). Two older minors in the same documents: `GIT_STORE-120` in `git-store/doc/LogMessages.adoc` names
   a process that died before its push as a cause for a checkpoint tag and not for the notes; the reason _The Deadline of a Transfer_ in `git-core/doc/design.adoc` gives ("stores the whole pack
   or throws") does not cover a cancellation during the negotiation, where the refused reference update protects the branch (`BatchRefUpdate.execute:468-471`, `RefUpdate.updateImpl:736-740`). `doc/duties.adoc`, `AGENTS.md`, `LogMessages.adoc`, Javadoc,
   a `*Fixed:*` line for SEC-B-7 and STORE-C-2.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- One checked listing, in `git-core`; no copy in another module and no second one in the expiry.
- `expireDrafts` never waits for another operation, every delete stays a compare-and-delete, and the expiry of the collection stays `now` (owner, 2026-12-28).
- Left out on purpose: a lookup of one reference by its name (`exactRef`), unless a deliverable cannot hold without it; then say so and ask. `ObjectId.isId` in `git-core` and `git-forms`.
- PLAN-52 changes `git-forms` (its schema classes) at the same time: here only `ListDocuments`, its test and the test of `VerifyFourEyes` are touched there, and
  whoever lands second takes `main` in.
- A claim about JGit is checked in the source of JGit 8.0.0 and names the file and line.
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix. A test that takes the rights from a directory gives them back, and is skipped where
  the file system or the account ignores them; the damaged files of deliverables 1 and 2 need no rights, so those tests run everywhere.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value; the name of a draft or an inbox reference holds a pseudonym.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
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
- Tests of the checked listing: an unlistable directory, an unreadable file, an empty one, one of 10 bytes and one of 41 bytes that are no id each end with an `IOException` whose message names no
  reference; a lock file, a packed reference and a reference deleted between the reads do not. The first group fails when the listing is JGit's own.
- A test empties the reference file of a fresh draft that has a record of an applied commit, runs the expiry and writes the id back: `FAILED`, the record is there, and the draft opens with its content. It
  fails at `9de2bd03`.
- A test with a draft on a commit that ends after its tree line and a stale draft of another user reads the owner's answer to deliverable 3 over two runs, `undone()` included; a second one removes the draft
  by the documented way, and the next run is complete.
- The two tests of STORE-C-2 (a new and a moved branch) and the ones of SEC-B-7 for `VerifyAnchors`, `VerifyFourEyes`, the checkpoint, the draft search and the hold pass, each with a control; the
  main classes exit `2`. They fail at `9de2bd03`.
- `git grep` for `getRefsByPrefix` and `getRefs()` in the main sources lists `RepositoryReader` and the calls the pull request names with their reason.
- The pull request gives the measured time of a refresh of the index with 10,000 loose references before and after.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `ReadableFiles.visitFile` counts the bytes of a file and does not look at them (`DraftExpiry.java:370-385`), at `9de2bd03`.
  - verdict: corroborated | checked_at: 9de2bd03 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DraftExpiry.java ReadableFiles at 9de2bd03
- OBSERVED: JGit 8.0.0 `LooseScanner.scanOne` catches every `IOException` of `scanRef`, and `scanRef` answers `null` for an empty file and for one of fewer than 40 bytes; read in the bytecode of `8.0.0.202612020050-r`.
  - verdict: corroborated | checked_at: 9de2bd03 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: javap of RefDirectory and LooseScanner in org.eclipse.jgit-8.0.0.202612020050-r.jar
- OBSERVED: the main sources call `getRefsByPrefix` or `getRefs` of the reference database on 25 lines, one of them in `git-forms`, one in `git-messaging-inbox`, one in `git-core` and the others in `git-store`, at `9de2bd03`.
  - verdict: corroborated | checked_at: 9de2bd03 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: git grep over the main sources at 9de2bd03: 25 lines
- OBSERVED: `unreadableDraftStopsNobody` builds its draft with `committerOutOfRangeCommit` (`DraftExpiryFaultsTest.java:347`), and the usage guide says of a run with an unreadable draft "the garbage is collected" (`usage.adoc:527-528`), at `9de2bd03`.
  - verdict: corroborated | checked_at: 9de2bd03 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DraftExpiryFaultsTest.java:326-350 and git-store/doc/usage.adoc:527-528
- HYPOTHESIS: a draft whose commit is missing ends the collection as an unparsable one does. The test of deliverable 3 shows it.
  - verdict: unverifiable | checked_at: 9de2bd03 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the test of deliverable 3 shows it
- HYPOTHESIS: `discardDraft` of a draft whose commit cannot be parsed ends as `FAILED`, as the evidence of STORE-B-6 says. Confirm by a test before the code.
  - verdict: unverifiable | checked_at: 9de2bd03 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: evidence of STORE-B-6 in the report; the run confirms it by a test

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/ListDocuments.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ListDocumentsTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/VerifyFourEyesTest.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/OpenMessages.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/quality-report/security-integrity.adoc`
- OBSERVED: `doc/quality-report/git-store-index.adoc`
- OBSERVED: `doc/quality-report/git-store-drafts.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-51
- After PLAN-51 (#286 `9de2bd03`, landed), whose check in the expiry it replaces. Beside PLAN-52 it shares `AGENTS.md` and `doc/duties.adoc`, beside PLAN-54 `doc/duties.adoc`: whoever lands second
  takes `main` in.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-55-checked-reference-listing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
