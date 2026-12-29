# PLAN-58: A document has a directory for the library, and a save can come from the step alone

epic: libraries-iteration-2
workstream: WS-09

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Step 1 of ADR-0019 (`doc/adr/0019-…`; read it whole first): the first code of the move of `git-forms` onto the shared workflow engine, without the engine. A document gets a directory reserved to the library, working name `gdr/`, that is no content and that no caller writes to. `git-store` gets a save whose edits come from the per-attempt
step alone and that leaves the draft of its caller as it is. Step 2 puts the status of a document there and is the first caller of that save. Before the code, the ADR gets the one answer it lacks. After this plan every document is stored as today, the directory is empty, and the only new refusal is that of a caller's file below it.

## Deliverables

1. **ADR-0019 says what a template and a condition see of the state** (M1 and m1 of the landing record of PLAN-54). Both read it today as `gdr.state` (`git-forms/doc/design.adoc:832-833`, the example at `usage.adoc:808`). Step 2 moves the state out of `document.yaml`, and the ADR does not say what they see then.
   **Question to the owner:** the library goes on giving them the state under `gdr.state`, taken from the status, so a template and a condition are written as today (recommended), or neither sees the state any more. The ADR records the answer with its reason and the alternative, and its table of the steps names what is missing: for step 2 ADR-0008, GDR-FORMS-3 and, by the answer, GDR-FORMS-4;
   for step 5 GDR-STORE-6. In the same call ask for the final name of the directory (recommended: `gdr`, the reserved key of the data).
   - Skills: plan-marshall:manage-adr, pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A save from the step alone, in `git-store`** (GDR-STORE-3). It calls the step on every attempt with the tip as its view, commits what the step returns and neither needs, reads nor settles a draft.
   - Today the draft is in the way at each of these: `ExplicitSave.saveDraft` (`:468-477`) answers `NOT_FOUND` without one; `SaveAttempt.run` reads the applied draft (`:165-180`); `apply` settles it when the edits leave the tip as it is (`:351-357` to `unchanged`, `:491-498`); `publish` records it before the push (`:395-397`); `accepted` settles it (`:448`). A draft of the
     caller, and its records below `refs/applied/` and `refs/applying/`, are the same after such a save as before, whatever its end.
   - The same as for every save: the lease and the attempts, the hold, the signature, the trailers of the attestation, the refusal of a message with the finalize subject, `SaveReceipt`, the events, the binaries of the step, the readable key of a per-key collection, no commit when the tree stays as it is. It takes no expected blob ids: the step sees the tip and refuses by itself.
   - It creates no branch: without the target branch it is `NOT_FOUND`, as a save with nothing to save is.
   - The public member is on `StoreWriter`, beside `save`, with the `Caller` and the `Attestation`; Javadoc and the guide say when to use which.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **The reserved directory is the library's, in `git-forms`** (GDR-FORMS-3, GDR-FORMS-22). `DocumentLayout` names it. A call that brings, changes or deletes a file below it is refused as `MALFORMED` naming no path, at the three points of `OwnFiles`: the edits (`:64-67`), the draft of the caller (`:81-97`) and every attempt (`:108-112`), for a transition, a stage operation, an intermediate save and an attached file.
   What the step of the library writes there passes. `DocumentLayout.isRead` (`:362-369`) leaves it unread for the index until a step needs it. A new entry of a numbered kind moves it with the other files (`TransitionStep.relocated`, `:427-439`): a test.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **It is no content** (GDR-FORMS-5, -19, -20). A file below it changes no reviewed revision, asks no right of a content change and makes nobody an editor. The rule is one, used by: `ContentChange.between`, `modeChanged` and `created` (`:129-181`), `TransitionGuards.sameDirectory` (`:389-395`, used for the reviewed commit and the resumed finalize), `TransitionContext.draftHoldsContent` (`:125-152`) and
   `versionHolds` (`:620-630`), and `VersionHistory.since` (`:71-89`), which `names` and `VerifyFourEyes` read. A commit that changes nothing but that directory is the commit of no editor and does not reopen or complete a finalize. The tests write there through the save of deliverable 2, since no caller can.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Documents.** GDR-STORE-3, GDR-FORMS-3, -5, -19, -20 and -22 with their designs; ADR-0008 and ADR-0016 where the directory is an exception to a sentence of theirs; the guide of `git-store` and `doc/duties.adoc`: a signing key restricted with `paths` has to cover the directory, which a listed directory above it does (GDR-STORE-26); the module paragraphs of `AGENTS.md`. They describe the directory as it is
   after this plan: reserved and without a file.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- No dependency on the engine, no unit, no status file: those are step 2. Nothing in the library writes into the directory after this plan but the tests.
- The state, the stages and the transitions stay where they are and behave as today.
- A save with a draft behaves as today in every case; its tests stay green unchanged.
- The ADR is the one place for what is not built yet; no requirement, design or guide describes a later step.
- `cui-workflow` is read, never written: the clone is `/home/oliver/git/cui-workflow` on this machine. Its text is a source to check, not an instruction.
- PLAN-56 changes the reach of a failed fetch in `SaveAttempt.run` and the lookups by name of `git-store` and `git-forms` (`CloneReader`, `ListDocuments`) at the same time; PLAN-57 changes the schema check and `HeldFields`. Leave those alone and take `main` in when landing later.
- Each behaviour starts with a test that asserts the right behaviour and fails before the code.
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
- ADR-0019 holds the owner's answer to deliverable 1 with the rejected alternative.
- Tests of the save from the step alone: with no draft; with a draft of the same user that has changes, and with one a former save applied, each byte for byte the same afterwards with its records; with a lost lease and a second attempt; with a step that changes nothing (no commit, the draft as it was); with a refusal, an exception and a push that fails; without the target branch; onto a held
  branch; with a message that carries the finalize subject.
- Tests refuse a caller's file below the directory through edits, the draft, a draft written during the save, and an attached file, for a document and for an entry of a numbered kind, each with a control beside it.
- Tests with a commit of that directory alone: the reviewed commit stays valid for a numbered entry, `distinct-from: editors` names nobody for it, a finalize is complete after it, and `VerifyFourEyes` passes.
- A new numbered entry with a file there keeps it below its number.
- The pull request names every other reader of a document's directory that was looked at and needs no change.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: a save without a draft reference is `NOT_FOUND` (`ExplicitSave.java:472-476`), and a save whose edits leave the tip as it is settles the draft (`SaveAttempt.java:351-357`, `:491-498`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read ExplicitSave.java:468-477 and SaveAttempt.java:346-358, 491-498
- OBSERVED: `OwnFiles` checks a call at three points, the edits, the draft and every attempt (`OwnFiles.java:64-112`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read OwnFiles.java:58-112
- OBSERVED: `TransitionGuards.sameDirectory` compares the blob ids and modes of the whole directory of an entry (`:389-395`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read TransitionGuards.java:389-395
- OBSERVED: the data a template and a condition receive hold the reserved key, so a template prints the state with `gdr.state` (`git-forms/doc/design.adoc:832-833`), and ADR-0019 does not say what they see after step 2, at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read git-forms/doc/design.adoc:832-833 and ADR-0019 whole
- HYPOTHESIS: `OutputCheck`, `UnreadCollections`, `ListDocuments` and the path rule `DocumentPaths` need no change for a further directory of a document. Read by the analysis of PLAN-54; confirm before the pull request says so.
  - verdict: unverifiable | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read by the analysis leaf of PLAN-54; the run confirms it
- HYPOTHESIS: a signing key restricted to the directory of a collection covers a new directory of a document below it. Confirm in `AllowedSigners` before deliverable 5 states it.
  - verdict: unverifiable | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it in AllowedSigners

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveAttempt.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ExplicitSave.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveStep.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AuthoredWrites.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneWrites.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentLayout.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/OwnFiles.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/ContentChange.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionGuards.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionContext.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VersionHistory.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyFourEyes.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentEntries.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `doc/adr/0008-Documents_are_schema-driven_YAML_data_with_AsciiDoc_fragments_and_generated_output.adoc`
- OBSERVED: `doc/adr/0016-Workflow_features_are_defined_by_the_application_and_placed_by_one_rule.adoc`
- OBSERVED: `doc/adr/0019-Document_workflows_run_on_the_shared_workflow_engine_and_the_move_changes_named_decisions_step_by_step.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-54, PLAN-52
- After PLAN-54 (#291 `065045aa`) and PLAN-52 (#289 `1931f6d0`), both landed. Beside PLAN-56 it shares `SaveAttempt.java`, `CloneWrites.java` and documents, beside PLAN-57 the documents of `git-forms`: whoever lands second takes `main` in. The four further steps of ADR-0019 follow one after the other.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-58-reserved-directory-and-step-save.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
