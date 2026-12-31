# PLAN-66: Proofs are read once, and the refusals that protect them are tested

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

`VerifyAnchors` lists every note of every notes commit again, so its time grows with the square of the number of proofs (`git-store/doc/design.adoc`, _Cost of the notes_; the owner decided on 2026-12-29 that it gets cheaper). Beside it, two findings on tests are open: most refusals of the signature decoder (STORE-D-3 in `doc/quality-report/git-store-signatures.adoc`) and a table of refusals that protect data or proofs
(TEST-2 in `tests.adoc`) are asserted by no test. And four small gaps are left from PLAN-59 and PLAN-60. After this plan the verification reads what each notes commit changed, and a wrong condition in one of these refusals fails the build.

## Deliverables

1. **The verification reads each note once.** `AnchorVerification.storedProofs` (`:571-592`) reads the whole map of the notes for every commit on the first-parent chain and compares two maps. Compare the tree of each notes commit with that of the one before and read only what differs.
   The proofs found, their order and every finding stay those of today: a note that is added, changed, removed and written again; a notes tree whose fan-out was rearranged, where a note moves to another path and proves nothing new; a first commit with many notes; two paths that give the same subject; a tree that is malformed or above the bound, which ends the run as today. Memory stays bounded by the ids of the stored proofs.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **No reader misses that `main` was out.** A reader of the person directory or the catalogs that is stopped for a whole cycle of taking `main` out, repair and fetch marks nothing and may answer once from the state before (`GitPersonDirectory.unavailable`, `Catalogs.unavailable`). The store counts how often a branch was taken out, kept in `RepositoryGuard` for every writer of the clone, and the two readers compare the count with the one their state was read at. The marks that this makes needless go.
   `StoreWriter.subscribe` inside a `SaveStep` or an anchor provider can call the listener under the transport lock: it is refused like a save and a fetch there (`RepositoryGuard.insideCallback`), in the form its signature allows, and the lock order the design states then holds without an exception.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **An index tells a file it cannot hand over.** A contributor is given regular files only, so a status file that is a symbolic link reads as absent, and the document shows in the index and the inbox in its initial state, while the transition and `ListDocuments` refuse it. And a file above 16 MiB ends the read as `FAILED`. The contributor is told both per document, without the content, and `DocumentIndex` answers such a document as one whose status cannot be read, as `ListDocuments` does; every other document of the index is answered as today.
   `StoreIndex.takeFile` counts and passes over what is no regular file; the paths of a document that are neither read nor told are part of the comparison that drops a changed document, so a repair is seen.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **The refusals have tests (STORE-D-3, TEST-2).** One parameterised test over hand-built blobs for `SshSignatures.decode` and `verify`, with the expected reason per case: another version, bytes after the blob and after the signature, a wrong preamble, an unknown hash name, a wrong signature type and length, and `sha256` accepted. `SshSignaturesTest.malformed` asserts the reason too.
   One negative test for each row of the table of TEST-2 that has none at the head: `AnchorNotes` (the note written onto another tip), `TimeStampTokens` (the most certificate paths), `DocumentFinalization` (an entry saved again after the version a repair completes), `JGitWorktreeOperations` (somebody else wrote into the target), and the three smaller ones below the table. The rows on `TransitionStep` are PLAN-64's, and the row on the shallow clone has its test already (`AnchorVerificationTest.shallowRepository`).
   Show for each test that it fails without the condition it holds; the changed main code is not committed.
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: module-tester
5. **Documents.** GDR-STORE-9, -10, -17 and -26 where the behaviour changes, with their design (_Cost of the notes_ and the lock order included), the usage guides of `git-store` and `git-directory`, and the sections of `doc/module-reference.adoc`. A `*Fixed:*` line for STORE-D-3, and one for TEST-2 that names the rows closed here; the plan of PLAN-64 and this one that lands later completes it.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- Reading a notes commit against the one before must find the same proofs: a proof that is passed over is worse than a slow run.
- Whether a later repository of an alias may anchor the subjects of an earlier one is an ADR of its own and not built here.
- A test that a refusal has none yet changes no main code. A finding on the way that needs one is fixed when it is small and reported otherwise.
- PLAN-65 runs beside this plan in `git-store`: leave `ExplicitSave`, `SaveTrees`, `DocumentFinalization`, `IdentityTrailers`, `StoreConfiguration` and `InCoreWriter` to it, tests of them excepted. PLAN-64 works in `git-forms` on `DocumentStatus` and the transitions: of `git-forms` change `DocumentIndex` only. All three share documents: whoever lands later takes `main` in.
- Each behaviour starts with a test that asserts the right behaviour and fails before the change.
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
- A test counts the trees or entries read for n and for 2n proofs: they grow with n within the depth of the notes tree. The time for 1,000 and 3,000 proofs before and after stands in the pull request.
- For a history of notes with an added, a changed, a removed and a rewritten note and one rearranged fan-out, a test compares the proofs and findings with those of a full comparison of every commit.
- A test stops a reader of the directory between its question and its answer for a whole cycle of taking `main` out, repair and fetch: it answers `UNAVAILABLE` or the state of the returned `main`, never the one before.
- `subscribe` from a step is refused and calls no listener.
- A document whose status is a symbolic link, and one whose status is above 16 MiB, is answered by the index as one whose status cannot be read; after the repair it is answered with its state.
- Each negative test names in the pull request the condition whose removal makes it fail.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `storedProofs` reads `AnchorNotes.notes` for every commit of the first-parent chain, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read AnchorVerification.java:571-615
- OBSERVED: the mark of the directory and the catalogs is decided by a count of their own reads and not of the branch, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read GitPersonDirectory.unavailable and markStaleUnlessRead, Catalogs the same, in the diff of #308
- OBSERVED: `StoreIndex.takeFile` keeps regular and executable files and drops every other entry, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read the change of StoreIndex.java in #308
- OBSERVED: `SshSignaturesTest.malformed` asserts the type of the result and no reason, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read SshSignaturesTest.java:219-224
- HYPOTHESIS: comparing two notes trees path by path gives every changed note, and a moved one is told by its subject and blob. Confirm before deliverable 1.
  - verdict: unverifiable | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 1
- HYPOTHESIS: the rows of TEST-2 named in deliverable 4 are still executed by no test; the lines of the report have moved. Confirm before deliverable 4.
  - verdict: unverifiable | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 4

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorVerification.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorNotes.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/RepositoryGuard.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ListenerDispatch.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/IndexContributor.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/Catalogs.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/quality-report/`

## Dependencies and Sequencing

- Depends on: PLAN-59, PLAN-60
- After PLAN-59 (#302, #307) and PLAN-60 (#308), both landed, whose small gaps it closes. Beside PLAN-65 it shares the test package and documents of `git-store`, beside PLAN-64 the test package of `git-forms` and documents.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-66-proofs-read-once-and-refusals-tested.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
