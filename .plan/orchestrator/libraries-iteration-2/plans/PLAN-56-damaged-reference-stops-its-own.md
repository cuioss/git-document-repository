# PLAN-56: A damaged reference or commit stops what it names and nothing else

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

#293 made every list of references fail when a reference file is damaged. That is right for whoever decides something from the whole list, and wrong for whoever asks about one name: since then one damaged file ends
every save of every user of the clone (major M1 of the landing record of PLAN-55). The open finding NEW-STORE-D-1 (`doc/quality-report/git-store-signatures.adoc`; read it there first) has the same shape for a commit JGit cannot
parse: one on any branch stops every open and fetch, and with them every save. After this plan the fault stays with the branch or the draft that has it, a question about one name is answered for that name with the same care as the
listing, and the documents say what still stops.

## Deliverables

1. **A checked lookup of one reference, and no list for a commit id** (M1). `GitIdentity.lookup` (`GitIdentity.java:244-265`, `:340-346`) lists every reference to find those named like its argument. The push of a save passes a full commit id
   (`JGitRepositoryOperations.java:1129`), and `resolveRevision` (`:1818`) does so for `snapshot`, `history`, `changes`, `mergeBase` and `blame`, so a damaged file of one user's draft ends them all as `FAILED`; a save takes the `FAILED` push for one that may
   be published unseen.
   - `RepositoryReader` gets the lookup of one reference by its full name: it answers the reference or none, and ends as `ReferenceListingException` when the file of that name is there and is no reference (unreadable, empty, cut off, no id), also above an entry of `packed-refs`.
   - `GitIdentity` asks for the names its argument can have (as given, and below the prefixes `Repository.shortenRefName` takes away) instead of listing. The answers, the ambiguity of a commit id with a reference named like it included, stay the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A damaged branch reference and an unparsable commit hold their own branch** (M1, NEW-STORE-D-1). `BranchHold` (`:470-477`, `open`) lists before it holds and ends at the first damaged file below `refs/heads/` or `refs/fetched/heads/`; the fetch asks for all
   branches in one call, which one commit JGit cannot parse ends. An attempt of a save ends when its fetch is not `OK` (`SaveAttempt.java:150-152`).
   **Question to the owner, before the code:** a fault of one branch refuses that branch alone: the other branches are fetched, held and moved, a save and a finalize onto an intact branch go on, the fetch ends as `FAILED` naming the branch, and after a
   failed fetch of all branches a second one goes branch by branch (recommended), or every write stays refused while any branch has a fault, and the documents say so for the save and tell the operator to let the remote check pushed objects
   (`receive.fsckObjects`).
   Whatever the answer: a branch that was not checked is never passed on as checked, no key restriction is lost, and `main` with a fault refuses every finalize. A fetch that ends as a failure logs `GIT_STORE-120` for the anchoring references it had moved.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
3. **A question about one name does not take a damaged file for a missing reference** (M3, m1). `ListDocuments.add` (`ListDocuments.java:412`) lists nothing for a damaged `main` and exits `0`: it exits `2`. `DraftReferences` (`:309`, `:536`) lets the next write
   lay a new draft over a damaged one, whose commits the next expiry collects: the write is refused, the operator repairs the file or `discardDraft` gives the draft up. `AppliedDrafts` (`:283`) reads a damaged record as none, so a save could apply again what was published. Go through the other calls of
   `exactRef` in the main sources of all modules, about 50 lines; each that decides something from "not there" uses the lookup of deliverable 1, or the pull request says why the difference does no harm there.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **`packed-refs` and foreign files** (m2, m3). An emptied or cut-off `packed-refs` takes its references out of the listing without an error, and the expiry then takes those drafts for deleted and destroys their commits: the listing ends as a failure. A repository that never had one, and one
   whose references were all deleted, are healthy; read in the source of JGit 8.0.0 what it writes and when. A file whose name can be no reference name, such as `.DS_Store`, is no fault.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Documents, and the sentences PLAN-55 left** (M2, m4 to m6). `git-store/doc/usage.adoc:698` ("naming it, after every other branch was moved"), the limits at `:1307-1321`, `doc/duties.adoc:308-313` and `AGENTS.md` ("no branch stops another") say what a damaged file stops, the save and `snapshot` included.
   `ExpiryReport.java:34` and `GitStoreLogMessages.java:378` name `discardDraft` beside the operator. The log line and the detail beside a failed collection (`DraftExpiry.java:554-560`) say that a draft may be the cause and not that it is. The requirement and the design of the lookup (GDR-CORE-23), of the hold
   (GDR-STORE-26) and the exit codes of `ListDocuments`; a `*Fixed:*` line for NEW-STORE-D-1 and for STORE-C-6, which #293 closed, and the corrected line of SEC-B-7.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- The care of #293 stays: whoever decides from the whole list, the expiry before all, still ends at any damaged file. Only the reach of the fault changes.
- One lookup and one listing, both in `git-core`; no copy in another module.
- A compare-and-swap and a compare-and-delete stay what they are; no force push, and no reference is repaired or deleted by the library without a person asking for it.
- PLAN-58 changes the save of `git-store` at the same time (`SaveAttempt`, `ExplicitSave`, `StoreWriter`) and PLAN-57 the schema check of `git-forms`: change in `SaveAttempt` only what the reach of a fetch needs, and take `main` in when landing later.
- A claim about JGit is checked in the source of JGit 8.0.0 and names the file and line.
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix. A test that takes rights away gives them back; the damaged files need no rights, so those tests run everywhere.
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
- A test empties the reference file of one user's draft: another user saves and finalizes, and an index answers `snapshot`. It fails at `232b777d`.
- A test empties the file of one branch below `refs/heads/`, and one below `refs/fetched/heads/`: a save onto another branch, a fetch and an open read as the owner's answer to deliverable 2 says; the damaged branch takes no write, and a branch with a commit of a restricted key outside its paths stays held.
- The test of NEW-STORE-D-1 (a commit with the line `pfoo bar` after its tree line, pushed to one branch) reads the owner's answer for open, fetch and save, with a control.
- A test of `ListDocuments` with an emptied `refs/heads/main` exits `2`; a draft write over an emptied draft file is refused, and after the id is written back the draft opens with its content; `discardDraft` gives it up.
- A test empties `packed-refs` with packed drafts, runs the expiry and writes the file back: `FAILED`, and every draft opens. A clone without `packed-refs`, one whose packed references were all deleted and one with a `.DS_Store` below `refs/` list without a fault.
- The tests of `GitIdentity` for ambiguous names pass unchanged.
- The pull request lists every call of `exactRef` left in the main sources with its reason.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `JGitRepositoryOperations.push` calls `GitIdentity.lookup` with the local reference of the input (`:1129`), a save passes its commit id there (`SaveAttempt.java:399`), and `GitIdentity.matchingRefs` lists every reference (`:340-346`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read JGitRepositoryOperations.java:1129, SaveAttempt.java:399, GitIdentity.java:340-346
- OBSERVED: an attempt of a save ends when the fetch of the hold is not `OK` (`SaveAttempt.java:150-152`), and `BranchHold` lists both prefixes before it holds a branch (`:470-477`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read SaveAttempt.java:150-152 and BranchHold.java:470-477
- OBSERVED: `ListDocuments.add` answers without a document when `exactRef` gives `null` (`ListDocuments.java:412-414`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read ListDocuments.java:408-425
- OBSERVED: the fetch of the hold is one call over every branch and passes a failure on before the hold runs (`BranchHold.fetch`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read BranchHold.fetch
- HYPOTHESIS: `Repository.shortenRefName` of JGit 8.0.0 takes away `refs/heads/`, `refs/tags/` and `refs/remotes/` and nothing else. Confirm in its source before deliverable 1 is built on it.
  - verdict: unverifiable | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it in the source of JGit 8.0.0
- HYPOTHESIS: an emptied `packed-refs` can be told from a healthy one, since JGit and Git write a header line or remove the file. Confirm in the source of JGit 8.0.0 and with stock Git before deliverable 4.
  - verdict: unverifiable | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 4

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/BranchHold.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveAttempt.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DraftReferences.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AppliedDrafts.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DraftExpiry.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ExpiryReport.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/FetchedAnchoring.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneOpening.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/VersionTags.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Checkpoints.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorNotes.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorVerification.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneWrites.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DocumentFinalization.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Uploads.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ListenerDispatch.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/UnreadCollections.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/ListDocuments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/CloneReader.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ListDocumentsTest.java`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/MainTip.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/OpenMessages.java`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/quality-report/git-store-signatures.adoc`
- OBSERVED: `doc/quality-report/git-store-index.adoc`
- OBSERVED: `doc/quality-report/security-integrity.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-55
- After PLAN-55 (#293 `232b777d`, landed), whose listing it narrows. Beside PLAN-57 and PLAN-58 it shares documents of `git-store` and `git-forms`, `AGENTS.md` and, with PLAN-58, `SaveAttempt.java`: whoever lands second takes `main` in.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-56-damaged-reference-stops-its-own.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
