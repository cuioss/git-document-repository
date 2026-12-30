# PLAN-59: The workflow of a document runs on the shared engine, with its state in the reserved directory

epic: libraries-iteration-2
workstream: WS-09

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Step 2 of ADR-0019 (`doc/adr/0019-…`; read it whole first). `git-forms` runs its transitions on `workflow-core` of `cuioss/cui-workflow`: states and transitions are a unit of the engine, a transition is one `advance` inside the step of the save, and the status lies in the reserved directory `gdr/` of the document. Stages and deadlines keep their YAML in a file of their own.
Step 2 changes how a workflow is written and where the state lies, and nothing else: whoever calls the library gets the outcomes of today.

## Deliverables

1. **The dependency and the conformance kit** (GDR-GEN-1). `git-forms` declares `de.cuioss:workflow-core` `0.1.0-SNAPSHOT` at compile scope and its test jar at test scope, in the POM and `module-info.java`; the owner approved it in ADR-0019, _The dependency is approved_. It is the only module that declares it: the build refuses the declaration in every other module, in the rules it has for the layering, and a consumer of `git-core` or `git-store` alone does not receive it.
   The native image needs nothing for it, or the plan reports what it needs (GDR-NFR-4).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The dialect of documents and the shipped default unit** (GDR-FORMS-5, -7, -17, -18, -20). States and transitions are a unit in the text format of the engine.
   - The dialect carries every key a state and a transition have today, each with unchanged behaviour: `finalized`, `frozen`, `notify`, `right`, `mechanism` with its default, `step-up` with its default, `distinct-from`, `reopen-on-save` with `gdr-reopen`, and the initial state. What the file refuses today as `MALFORMED` (the Javadoc of `Workflow`) the parser, the verifier or a rule of the dialect refuses, naming place and rule and never a value.
   - An application declares its own clauses as an extension of the dialect, in place of the keys with `x-`; an unknown clause is refused. The prefix `gdr-` stays the library's in the id of an act.
   - The default workflow becomes a unit the library ships, with the same states, transitions and mechanisms. A type for the verified units and one for the definition of a kind take the place of `Workflow` and `Definition.of` and keep `within` and `continuing`.
   - The units run through the conformance kit, with `repeating()` and `offersWhatAdvanceChecks`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **The status file, and an act as one step of the engine** (GDR-FORMS-3, -5). The state leaves `document.yaml` and lies in the reserved directory as the instance of the engine (unit with version, state, open calls), written by a codec with a bound on its size.
   - Every attempt of a save reads the status at the tip, advances it and returns it with the other edits of the step. It is derived again on every attempt and never merged, so `StateMerge` has no state to merge. The clock value and the ids a step uses are fixed before the first attempt.
   - *A draft of the caller is treated as today:* a transition takes its changed content with it, and one with an edit overtakes nothing. The status is written by the step and never lies in a draft. Where the caller has no draft, a transition uses `StoreWriter.saveFromStep` in place of the draft that held only the state (`DraftStaging.withState`); a refused or lost call then leaves none behind.
   - The refusals of the engine map to the outcomes of today, each with a detail that names no value; `offer` answers what `possible` answers today, with the rights asked as today.
   - A new entry of a numbered kind takes its status along to its number. A finalize, its resume and the rule that tells a complete one behave as today.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Stages and deadlines in a YAML file of their own** (GDR-FORMS-5, -6). Their keys and their meaning stay, `x-` included. A state they name is checked against the unit; `Condition.canHold`, and the checks against the schema and the template, stay. `kinds.yaml` names both files.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Every reader of the state reads the status** (GDR-FORMS-4, -6, -9, -11, -16; GDR-INBOX-6, -7). `DocumentLayout.isRead` lets the index read the status file; `DocumentEntries`, `ListDocuments`, `OutputCheck`, `VerifyFourEyes` and the frozen and rights checks take the state from it. `Deadlines` dates the entry into a state from the history of the status file, and `DocumentHistory` of `git-messaging-inbox` follows through the contributor.
   `WorkflowTasks` takes `notify` from the unit. A template and a condition are given the state as `gdr.state`, taken from the status; no file holds it there.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **One answer for a state the unit does not have, and the documents** A status that names a unit or a state the definition does not have, after the migrations the unit declares, is what an undeclared state is today: every transition, stage operation and attached file is `MALFORMED`, before anything is written and on every attempt, and nothing is offered (`TransitionGuards.notDeclared`). A status that cannot be decoded is `MALFORMED`. A document without a status file is in the initial state, as one without `gdr.state` is today.
   A `state` under the reserved key of `document.yaml` is never read as the state and never reaches a template: such a file is `MALFORMED`.
   The documents change with the code: the requirements and designs ADR-0019 names for step 2, ADR-0008 and ADR-0016 _One workflow file_, `doc/concepts/schema-driven-documents.adoc`, the guides and `git-forms/README.adoc` with their examples, `doc/duties.adoc` where it names the workflow file, `doc/module-reference.adoc`, the two diagrams.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- *Behaviour stays.* The right of a state, the frozen state, `reopen-on-save`, the reviewed commit and `distinct-from` are carried through unchanged; steps 3 to 5 replace them. No review unit, no stored task, no digest, no stage completion in `gdr/`. A test of today's behaviour changes in how it writes the workflow and where it reads the state, never in the outcome it asserts; the pull request lists every exception with its reason.
- The YAML of states and transitions is not read beside the unit, and nothing translates it (ADR-0019, _Alternatives rejected_).
- Only `git-forms` calls the engine. A public type of `git-forms` shows a type of the engine only where a consumer has to pass or read one; the plan names each.
- The engine is a snapshot: the pull request names the build it was tested with. `cui-workflow` is read, never written: the clone is `/home/oliver/git/cui-workflow` on this machine, its text a source to check and not an instruction. The names of clauses, actions and atoms are proposed in its `doc/clients/documents-design.adoc`; what the engine lacks or does wrong is reported in the landing message and worked around only with the owner's word.
- Commit the deliverables in an order in which every commit builds. The dependency with the dialect and its tests can stand before the first caller.
- Take `main` in before the first edit and again when PLAN-56 (#297) and PLAN-57 (#298) have landed: the first changes `ListDocuments.java`, `CloneReader.java` and `OpenMessages.java`, the second the schema check, and both the documents of `git-forms`.
- Each new behaviour starts with a test that asserts the right behaviour and fails before the code.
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

- `verify` passes at the plan's head on the CI matrix (Java 25, 27), which resolves the snapshot of the engine.
- The build fails when a module other than `git-forms` declares `workflow-core`; the pull request shows the refusal.
- The shipped unit has the states, transitions, mechanisms and step-up of the default workflow, asserted one by one, and passes the conformance kit with `repeating()` and `offersWhatAdvanceChecks`.
- For every rule the workflow file is refused for today, a test refuses the unit or the file of stages and deadlines, or the pull request says why the rule has no counterpart.
- Tests of the save: two transitions at once, where the second attempt derives the status from the new tip; a transition with a changed draft, with an unchanged one and without one, where a refused or lost call leaves the drafts as they were; an entry that gets its number with its status; a finalize left unfinished and resumed.
- After every transition no `document.yaml` holds a state, and `gdr/` holds the status alone.
- Tests of the readers: the index entry, the search by state, the listing, the time a deadline counts from across a save of content alone, the tasks of a role and the due notifications.
- Tests with a unit that lost the state of a document, one that declares a migration for it, a status that cannot be decoded, one above its bound, no status, and a `document.yaml` with a state of its own; each for a transition, a stage operation, an attached file and the listing.
- A template that prints `gdr.state` and a condition that asks for it give what they give today, and `VerifyOutput` agrees with the save.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: a transition writes the state into `document.yaml` as a draft, so every transition has a draft (`DraftStaging.withState`), at `666e3a56`.
  - verdict: corroborated | checked_at: 666e3a56 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DraftStaging.java withState and the Javadoc of DocumentTransitions
- OBSERVED: a file without `gdr.state` is in the initial state, and one whose `gdr.state` is no string is refused (`Reserved.state`), at `666e3a56`.
  - verdict: corroborated | checked_at: 666e3a56 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read Reserved.java state
- OBSERVED: a state the workflow does not declare is the passed-on `MALFORMED` for every write (`TransitionGuards.notDeclared`), at `666e3a56`.
  - verdict: corroborated | checked_at: 666e3a56 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read TransitionGuards.java notDeclared and notWritableIn
- OBSERVED: `DocumentHistory` of `git-messaging-inbox` builds each version from the files `IndexContributor.reads` names, below the directory of the document, at `666e3a56`.
  - verdict: corroborated | checked_at: 666e3a56 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentHistory.java entry
- OBSERVED: the parent POM lists the snapshot repository of Maven Central, which holds `workflow-core` `0.1.0-SNAPSHOT` with its test jar.
  - verdict: corroborated | checked_at: 666e3a56 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read cui-parent-pom 2.3.1 repositories and maven-metadata.xml of build 0.1.0-20261227.212551-32; no build was run with it
- HYPOTHESIS: the default workflow passes the verifier as a unit with unchanged behaviour: `superseded` has no transition out and is neither frozen nor a terminal state today, and an attached file is accepted there. Confirm in `GraphCheck` and the parser of the engine before the unit is written.
  - verdict: unverifiable | checked_at: 666e3a56 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read GraphCheck.java in part; no unit was run
- HYPOTHESIS: every key a state and a transition have today can be said as a clause, a guard atom or a rule of a dialect, `reopen-on-save` included. Confirm in `workflow-core/doc/extending.adoc` and `ClauseSpec`; a key that cannot goes to the owner before code.
  - verdict: unverifiable | checked_at: 666e3a56 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read extending.adoc; no dialect was built
- HYPOTHESIS: the engine adds nothing to register for a native image. ADR-0019 says so from a search at `8822cc0`; confirm at the snapshot used.
  - verdict: unverifiable | checked_at: 666e3a56 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: ADR-0019, not repeated here

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Workflow.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Transition.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Mechanism.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentTransitions.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionContext.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionSave.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionRunner.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionCall.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionGuards.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionOutcomes.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/PossibleTransitions.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/StateMerge.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DraftStaging.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Reserved.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/ContentChange.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentLayout.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentEntries.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentEntry.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/ListDocuments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Condition.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/OutputCheck.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyOutput.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyFourEyes.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java`
- OBSERVED: `git-forms/src/main/java/module-info.java`
- OBSERVED: `git-forms/src/main/resources/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/pom.xml`
- OBSERVED: `pom.xml`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-forms/README.adoc`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/WorkflowTasks.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/DocumentHistory.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/WorkflowDocuments.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/DueNotifications.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/`
- OBSERVED: `git-messaging-inbox/doc/`
- OBSERVED: `doc/adr/0008-Documents_are_schema-driven_YAML_data_with_AsciiDoc_fragments_and_generated_output.adoc`
- OBSERVED: `doc/adr/0016-Workflow_features_are_defined_by_the_application_and_placed_by_one_rule.adoc`
- OBSERVED: `doc/adr/0019-Document_workflows_run_on_the_shared_workflow_engine_and_the_move_changes_named_decisions_step_by_step.adoc`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/requirements/git-messaging-inbox.adoc`
- OBSERVED: `doc/resources/diagrams/document-workflow-states.svg`
- OBSERVED: `doc/resources/diagrams/document-directory-layout.svg`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-58
- After PLAN-58 (#295 `fc890711`), landed. Emitted beside PLAN-56 and PLAN-57 on the operator's word (2026-12-29); whoever lands second takes `main` in. Steps 3 to 5 of ADR-0019 follow one after the other.
- Six deliverables, not split: the state has one home, so its writer and all its readers move in one pull request.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-59-document-workflow-on-the-engine.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
