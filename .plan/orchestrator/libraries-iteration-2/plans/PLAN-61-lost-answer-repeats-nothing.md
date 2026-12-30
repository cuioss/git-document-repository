# PLAN-61: A repeat after a lost answer repeats nothing

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

When the remote takes a push and its answer is lost, the caller gets `UNREACHABLE`, `FAILED` or `INCOMPLETE` and does what the guides say: it calls again. Today that second call can write a second, identical version that no one may delete (STORE-A-1), create a numbered entry twice (NEW-STORE-A-1) and report a conflict with the
caller's own commit (STORE-A-5). The three are open in `doc/quality-report/git-store-save.adoc`; read them there first. After this plan the second call finds what the first one published and answers with it. The plan also adds the verification of a signature by commit id, which binds a verification to the commit a finalize takes.

## Deliverables

1. **A finalize after a lost answer completes its version** (STORE-A-1, STORE-A-9). `DocumentFinalization.pushReference` asks the remote only after a refusal, not after `UNREACHABLE` or `FAILED`; the next call then finds the version tag, takes the next number and writes the same content again. Ask the remote after these two as well; since that read can fail in the same
   outage, a repeat has to recognise the version it already made.
   **Question to the owner, before the code:** a finalize of a state that is already the newest version of the document returns that version with `OK` and writes none (recommended; a save without a change does the same), or only a repeat after a lost answer does, and two calls for one state go on writing two versions, documented. For a numbered entry, whose version commit names no
   source commit, the spec takes the files of the entry as the state.
   A version is recognised by the version commit on `main`, never by a tag alone (GDR-STORE-6); a state that was finalized, changed and changed back is a new version.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A save after a lost answer finds its commit.** Each push of a draft records the draft commit under the id of the save commit before it goes out (`refs/applying/`), and the next save knows from it what was published (`AppliedDrafts.newest`). Without a further change the draft is `Saved`; `SaveAttempt.onlyTheStep` runs the step again, because the second call can be another
   call of the caller, which has a test of its own (`AppliedDraftTest.lostAcknowledgment`). Make the earlier save commit known to the step through its view, so a step can tell a repeat from another call. An expected blob id is compared with what the caller loaded *or* what their own unseen save wrote (STORE-A-5), so nobody is told of a conflict with themselves;
   a change of somebody else in the same file stays a conflict.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **A numbered entry is created once** (NEW-STORE-A-1). `TransitionStep.allocate` gives a repeated first save the next number, so the collection holds the entry twice. With deliverable 2 the step sees that the draft of this key was published and as which entry: the call answers `Performed` with that commit and that key, allocates nothing and settles the draft. Edits the caller made since the
   lost answer go into the entry that exists. PLAN-59 rewrites `TransitionStep`: do this deliverable last, on a `main` that has it when it has landed.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A signature is verified by commit id** (owner, 2026-12-29). `SignatureVerification.verify` takes a reference and does not tell which commit it walked from, so a verification before a finalize is no proof for the commit the finalize takes. Add the call for a full commit id beside it, with the same walk, findings and limits; a commit the clone does not hold is the passed-on
   `NOT_FOUND`, a text that is no full commit id `MALFORMED`. `doc/duties.adoc` shows the order that proves something: read the tip, verify that commit, finalize pinned to it. No setting refuses a finalize over an unverified commit (owner).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **Documents.** GDR-STORE-3, GDR-STORE-5 and GDR-STORE-6 and the requirement on signatures with their design, `doc/concepts/storage-engine.adoc:100-101`, the outcome tables of the usage guides of `git-store` and `git-forms` (`UNREACHABLE`, `FAILED`, `INCOMPLETE`: may be published, call again), the Javadoc of `StoreWriter.save` and `finalizeVersion`, the sections of `doc/module-reference.adoc`.
   They state the limit that is left: the record lives in the clone, so a repeat through another clone, or after the clone was made anew, knows nothing of the first call. `*Fixed:*` lines for STORE-A-1, NEW-STORE-A-1, STORE-A-5 and STORE-A-9.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- What the save guarantees stays: no change of a draft is applied twice, no push without a lease, no version is moved or deleted.
- A repeat is recognised from what the repository holds and never from a time or from equal content of two callers. The commit of another person is never answered as one's own.
- What the push may have published is asked, never assumed: a commit that is not on the fetched branch counts as not published.
- PLAN-60 works in `StoreWriter`, `ExplicitSave` and the events of `git-store`, PLAN-59 (running) in `git-forms`: whoever lands later takes `main` in. No other finding of the save (STORE-A-2, STORE-A-3, STORE-A-4) is fixed here.
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix. The lost answer comes from the existing doubles (`loseNextAcknowledgment`, `loseAcknowledgment`): the push arrives, the answer does not.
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
- The push of a version reference arrives and its answer is lost: with a remote that answers afterwards the first call is `OK`; with one that does not, the repeat is `OK` with the same version `v1` and `main` holds one version commit. Both for a per-document and a numbered collection. They fail at `de07bbb9`.
- A finalize after a change, and after a change that was taken back, writes the next version.
- The transition `submit` of a new numbered entry is called twice with the same key and edits, the first answer lost: one entry, one number, and the second call names it. With an edit in between the entry holds the edit. A control without the lost answer gives two calls for two drafts two entries.
- A save with the blob ids the caller loaded, repeated after a lost answer, is `Saved`; with a commit of somebody else on the same file in between it is `Conflicting`.
- `AppliedDraftTest` and the tests of `StageOperationsTest` on an unacknowledged push pass unchanged: another call of the caller still runs its step.
- The verification by commit id finds what the one by reference finds at the same commit, and does not follow the branch when it moves.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `pushReference` reads the remote reference after `LEASE_REFUSED` and `REJECTED` only, at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentFinalization.java:548-575
- OBSERVED: a save without a change of its draft whose former save was published runs its step again (`SaveAttempt.onlyTheStep`), at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read SaveAttempt.java run, onlyTheStep, publish
- OBSERVED: `TransitionStep.allocate` takes the counter of the tip and advances it, and knows nothing of an earlier save of the draft, at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read TransitionStep.java:325-375
- OBSERVED: `SignatureVerification.verify` takes the full name of a reference and returns no commit id (`:244`), at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read SignatureVerification.java:240-260
- HYPOTHESIS: a plain repeat with expected blob ids and an unchanged draft is `Saved` already, since the applied record leaves no change to compare (#229), and STORE-A-5 is left only for a draft edited since. Confirm with a test before deliverable 2 and say so in the report if nothing is left.
  - verdict: unverifiable | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 2
- HYPOTHESIS: the draft of a new numbered entry and its record outlive the lost answer in `git-forms`, whose staging may restore the draft. Confirm in `DraftStaging` and `TransitionSave` before deliverable 3.
  - verdict: unverifiable | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 3

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DocumentFinalization.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveAttempt.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AppliedDrafts.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveStep.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ExplicitSave.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionSave.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionOutcomes.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DraftStaging.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/concepts/storage-engine.adoc`
- OBSERVED: `doc/quality-report/git-store-save.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-56
- After PLAN-56 (#297 `5fb18937`, landed), which changed `SaveAttempt` and `DocumentFinalization`. Beside PLAN-60 it shares `StoreWriter.java`, `ExplicitSave.java` and documents of `git-store`, beside PLAN-59 `TransitionStep.java`, `TransitionSave.java` and documents of `git-forms`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-61-lost-answer-repeats-nothing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
