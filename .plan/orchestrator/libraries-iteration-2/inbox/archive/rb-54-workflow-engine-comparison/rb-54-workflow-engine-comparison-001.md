envelope_version=1
sender_type=plan
sender_id=rb-54-workflow-engine-comparison
epic=libraries-iteration-2
kind=landing
created=2026-12-29T01:13:17Z

```landing-facts
schema=landing-facts/1
plan_id=rb-54-workflow-engine-comparison
epic=libraries-iteration-2
pr=#291
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=unknown
```

## Deliverables

Pull request #291, merged as `065045aa`; the runs of the merge commit on `main` (Maven Build, Scorecard) are green. Six files, all below `doc/`.

1. Comparison: in the body of #291. 16 + 4 + 18 rows for the three tables of the rollout page, 13 added rows, the two points of the message; every row with a verdict and `file:line`. Read at `cui-workflow` `8822cc0` and this repository `15ad3d29`.
2. Owner decisions: eleven, through the question tool in four rounds on 2026-12-28 (see _Questions asked_).
3. `doc/adr/0019-Document_workflows_run_on_the_shared_workflow_engine_and_the_move_changes_named_decisions_step_by_step.adoc`, pointers in ADR-0014 and ADR-0016, the row in `doc/README.adoc`. It names for every requirement and earlier decision that changes its id and its step; no requirement, design document or guide is changed for the move.
4. Proposed plans and corrections for `cui-workflow`: below.
5. `doc/duties.adoc` (_Signatures at Run Time_: the exception of a pinned finalize with the link to the guide of `git-store`; the tag of a version read before and after its verification; the row on another person's entry) and GDR-INBOX-6.

Two "Done when" are **not met as written**, accepted by the owner (question tool, 2026-12-28, "Merge as it ran"):

- "`verify` passes on the CI matrix": `build / check-changes` found documents only and skipped `build` (Java 25, 27), `sonar-build` and `quarkus-alignment`; `build / conclusion` is green. Local `verify -Ppre-commit` was green with no rewritten file at every head, last at `8b47ed9a`.
- "The Sonar open-finding read at the head is `0`": `read_open_issues --pr 291` answers `undecidable` (`analysis_revision_unavailable`), since no analysis ran; reported as `unknown`.

## Hypotheses

- The engine offers what the page builds on (`advance` inside a per-attempt step, an offer per act, no `resume` for this client): confirmed by reading `workflow-core/doc/usage.adoc:38-40` and `workflow-core/doc/design.adoc:203-213`. Nothing of the engine was run, and no dependency was added.
- The two points of the message of `cui-workflow`: confirmed by reading. `Step.Held` holds an instance and effects too (`workflow-core/doc/design.adoc:221-232`, against `usage.adoc:68-69`), and a terminal state of a called unit ends its unit and rests nowhere (`design.adoc:239-241`, against `documents-types.adoc:548-550`). Corrections 27 and 28 below.
- False premises of the page, corrected in the comparison: the rights, the frozen state, reopening, the reviewed commit, `distinct-from`, the index entry and `git-messaging-inbox` are built, not staged (corrections 1, 4, 9, 11, 19).

## Findings

- `workflow-core` exists as `0.1.0-SNAPSHOT` only; the library is not released while it depends on a snapshot (ADR-0019, _The dependency is approved_).
- The resume of an unfinished finalize finalizes the branch tip (`git-store` `DocumentFinalization.java:591-620`), so a task write after a failed finalize would reach the version: named in the ADR as a requirement of step 5 and in plan P-E.
- A digest by blob id alone would count a stage completion as a content change between steps 4 and 5; the ADR takes the part without its completion until step 5.
- #286 (PLAN-51) and #289 (PLAN-52) landed during the run and are merged in. They change no behaviour a row of the comparison describes; the line numbers of the comparison and of the plans below are those of `15ad3d29`.

## Decisions taken without asking

- The comparison is in the pull request body, not a comment.
- Review findings on the ADR were fixed, not answered: the revision names paths and modes; a named commit must also hold the named revision; the other rules of GDR-FORMS-19 stay; a caller's file below the reserved directory is refused; the binding ends at the pinned tip. Each tightens or states what the owner's answer implies; none reverses an answer.
- "Frozen" is defined as a document whose unit has ended; stage operations stay refused there although their file lies in the reserved directory (the owner's answer 9 names them).
- No commit trailer of `resolve`; the attribution lines of the session were used.
- Executor `0.1.2351` against lane `0.1.2358`: continued under the rule for a difference in the last number.
- The merge was held for about 25 minutes at the request of the session landing #289, which then went first; #291 merged `main` again and passed its gates again.
- Commits no reviewer saw in a full review: `8b47ed9a` (CodeRabbit's review of it met the rate limit; it verified the commit in its thread) and the two merges of `main`.

## Questions asked

Four rounds of the question tool for deliverable 2, eleven decisions: the format (a unit of the engine), the tasks (stored and computed; asked twice, the first wording was not understandable), the state (a reserved directory), the dependency (approved, snapshot on `main`), the reviewed revision (digest, commit optional), the right of a state (goes), reopening (the act `save`), separation of duties (the atom of the review unit), the frozen document (content frozen, task writes allowed), the role of a state (a clause `notify`), the request to finalize (a stored task, `holders` stays). One further question: the two "Done when" above ("Merge as it ran").

The owner added during the run: nothing is released, so no document argues with migration, compatibility or what a consumer loses.

## Residue

- Review: CodeRabbit eight inline findings and one body finding, all fixed and verified; `review-gate` counted the body finding (disposition `additional additional-1`). Sourcery approved.
- The runbook fits a documents-only plan badly: CI skips the build and Sonar for it, so two standard "Done when" cannot be met, and every push or merge of `main` still costs a full local `verify -Ppre-commit` behind the builds of other sessions (five runs, each 12 to 16 minutes plus up to an hour in the queue).
- CodeRabbit reviews every push of an ADR and finds a further point of plan detail each time (four rounds). 
- The corrections below are not sent to `cui-workflow` by this run; nothing was written there.

## Proposed plans (deliverable 4)

The five steps of ADR-0019, in order. Each is one plan; each leaves `git-forms` and the modules above it working and rewrites the requirements, design documents, guides and concept pages it changes. All come after PLAN-52. `F/` = `git-forms/src/main/java/de/cuioss/git/document/forms/`, `S/` = `git-store/src/main/java/de/cuioss/git/document/store/`, `I/` = `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/`.

### P-A: The reserved directory, and a save from the step alone (page step 2)

- Objective: a document has a directory reserved to the library that is no content, and `git-store` can save edits that come from the per-attempt step alone and leave the draft of the caller as it is.
- Deliverables:
  1. `git-store`: a save that calls the step without a draft change and settles no draft (`S/SaveAttempt.java:178-179`, `:324-328`, `:448`; `S/ExplicitSave.java:471-475`; `S/SaveStep.java` Javadoc). GDR-STORE-3 amended.
  2. `git-forms`: the reserved directory `gdr/` in `DocumentLayout`; a call that brings a file below it is refused (`F/OwnFiles.java:64-66`); it is no content for `ContentChange` (`F/ContentChange.java:142-151`), is not offered to the schema, and is not opened by the index contributor until a step reads it (`F/DocumentEntries.java:140`).
  3. `OwnFiles`, `OutputCheck`, the move of a new numbered entry (`F/TransitionStep.java:431-436`) and the path rule of the store (`S/DocumentPaths.java:68-97`) with the directory: tests that it belongs to its document and moves with it.
  4. The guide of `git-store` and `doc/duties.adoc`: a signing key restricted with `paths` covers the directory (GDR-STORE-26).
- Files: `S/SaveAttempt.java`, `S/ExplicitSave.java`, `S/SaveStep.java`, `F/DocumentLayout.java`, `F/ContentChange.java`, `F/DocumentEntries.java`, their tests; `doc/requirements/git-store.adoc`, `doc/requirements/git-forms.adoc` (GDR-FORMS-3, -22), both design documents and guides.
- Depends on: PLAN-52 landed. No dependency on the engine.
- `git-forms` works after it: yes. Behaviour stays the same; the directory is empty and the new save has no caller yet.

### P-B: The engine, the document dialect and the status file (page step 3)

- Objective: a transition is one `advance` of the engine inside the per-attempt step, on a unit, with the status in the reserved directory; the shipped default unit behaves as the default workflow does.
- Deliverables:
  1. The dependency `de.cuioss:workflow-core` in `git-forms/pom.xml` and `module-info.java`, the conformance kit at test scope; GDR-GEN-1 and the design of `git-forms` declare it; `AGENTS.md` (build checks, native image row).
  2. The document dialect: scope, the clauses `right`, `step-up`, `finalize` on an act and `notify` on a state, the actions `doc.save`, `doc.submit`, `doc.finalize`, `doc.withdraw`, the atoms `doc.mandatory-complete` and `doc.stages-complete`; the shipped default unit; `DocumentUnits` and `DocumentDefinition` in place of `Workflow` and `Definition.of`, keeping `within` and `continuing`.
  3. The status file and its codec; `advance` in `TransitionStep`; the clock value and ids fixed before the first attempt; every act run twice in a test (the kit's `repeating()`).
  4. Stages and deadlines in a YAML file of their own, their state names checked against the unit, `Condition.canHold` kept.
  5. Every reader of the state reads the status: `DocumentEntries`, `ListDocuments`, `Deadlines` (time in a state from the history of the status file), `I/DocumentHistory.java`, `I/WorkflowTasks.java` (`notify` from the unit).
  6. A status that names a state the unit lacks: one answer for the engine's `NO_MIGRATION` and today's undeclared state (`F/TransitionGuards.java:194-197`).
- Files: most of `F/Workflow.java`, `F/Transition.java`, `F/Mechanism.java`, `F/DocumentTransitions.java`, `F/TransitionStep.java`, `F/TransitionContext.java`, `F/StateMerge.java`, `F/DraftStaging.java`, `F/Reserved.java`, `F/DocumentEntries.java`, `F/ListDocuments.java`, `F/Deadlines.java`, `I/WorkflowTasks.java`, `I/DocumentHistory.java`, `I/WorkflowDocuments.java`, `I/DueNotifications.java`; GDR-FORMS-2, -5, -6, -9, -11, -16, GDR-INBOX-6 and -7; ADR-0016 _One workflow file_; `doc/concepts/schema-driven-documents.adoc`.
- Depends on: P-A; a snapshot of `workflow-core`.
- `git-forms` works after it: yes, on units; a workflow file of states and transitions is no longer read. The right of a state, the frozen state, `reopen-on-save`, the reviewed commit and `distinct-from` are carried through this step with unchanged behaviour, as clauses of the dialect or as the checks they are today, until P-C, P-D and P-E replace them (ADR-0019, _The steps_). GDR-FORMS-7, -17, -18 and -20 change in how they are declared only.

### P-C: The attributes of an act, the access check and the offer (page step 4)

- Objective: an act carries its right, step-up and finalize; the offer says for each act whether it is granted and why not.
- Deliverables:
  1. The access check with the right of the act before the verifier and the write, as today (`F/AccessGate.java`).
  2. The right of a state goes; `Attachments.attach` and `detach` ask the right of the act `save` of the current state and are refused where none is offered (`F/Attachments.java:287-306`).
  3. The offer: `{id, to, right, stepUp, finalize, granted (yes, no, unknown), reason}` in place of `PossibleTransitions` (`F/PossibleTransitions.java:42`, `:85`), from `Runtime.offer` joined with the access check.
- Files: `F/AccessGate.java`, `F/Attachments.java`, `F/PossibleTransitions.java`, `F/TransitionRunner.java`; GDR-FORMS-5, -7; ADR-0016 _Rights are declared and asked, never decided_.
- Depends on: P-B.
- `git-forms` works after it: yes. Changes: no right on a state; the shape of the offer.

### P-D: The review (page step 5)

- Objective: the shipped unit `document.review` with counted approvals of one revision, and a finalize of exactly what was approved.
- Deliverables:
  1. The revision: a digest over the content paths, each with its mode and its blob id (as `F/TransitionGuards.java:389-394` compares today); `CHANGED_SINCE_REVIEW` compares it; a call may name a commit in addition, refused unless it is in the history of the tip; the commits between it and the tip are not verified before the version, the limit `doc/duties.adoc` states. The named commit must also hold the revision the call names, and a call that names a revision saves no content of its own (GDR-FORMS-19 keeps its other rules). A part of a stage enters the digest without its completion until P-E moves the completion.
  2. Review records in the reserved directory, the acts `approve` and `changes`, the atoms `review.independent` and `review.enough`, a finder of the records.
  3. The persons who saved, as a list in the status written by `doc.save`; `distinct-from`, `editors` and `NOTHING_RECORDED` go.
  4. Reopening as the act `save` of a finalized state with `doc.reopen`; `reopen-on-save` and `gdr-reopen` go.
  5. The finalize after the save with the pin, and its resume: complete when a version holds the entering commit, passing over commits of the reserved directory alone (`F/TransitionContext.java:542`, `:611-630`); the check of `git-store/doc/usage.adoc`, _A pinned finalize can complete an earlier finalize instead_.
  6. `VerifyFourEyes` compares the list and the records with the `Actor` trailers; its arguments and exit codes stay.
- Files: `F/TransitionGuards.java`, `F/VersionHistory.java`, `F/TransitionContext.java`, `F/TransitionSave.java`, `F/VerifyFourEyes.java`, `F/FormsOutcome.java`, new types for the revision and the records; GDR-FORMS-5, -18, -19, -20; ADR-0016 _Rules that hold for every writer_; `doc/duties.adoc` (the binding of a finalize), `doc/concepts/storage-engine.adoc:155-159`.
- Depends on: P-C.
- `git-forms` works after it: yes. Changes: the reviewed revision, the four-eyes rule, reopening.

### P-E: Stored tasks, stage verification and the frozen document (page step 6)

- Objective: a task can be stored and assigned; a stage can ask for a verification; a frozen document takes task writes.
- Deliverables:
  1. The task record, its writers (create, done, cancel) as saves from the step alone, and `find(TaskQuery)`; the open tasks in the index entry, within GDR-NFR-1.
  2. The computed task stays: `WorkflowTasks` and `holders(kind, state)` over the clause `notify`; a holder and an assignee of a team and a role is a person who has logged in.
  3. The completion of a stage as a file of the reserved directory (`F/Stages.java:52`, `F/StageChecks.java:158-163`), and `verify` on a stage with its task.
  4. The request to finalize as a task of the type `finalize-request`, closed by the finalize; open review tasks cancelled by it.
  5. The frozen rule: a frozen document is one whose unit has ended; content, attached files and stage operations are refused, a task write (create, close, cancel) is accepted; the index and the listing say which source they read. A finalize left unfinished is completed without a task write made after it: the resume finalizes the branch tip today (`S/DocumentFinalization.java:591-620`), so this needs a design.
  6. Free text and assignee pseudonyms: what an erasure leaves, in `doc/concepts/data-protection.adoc` and `doc/duties.adoc`; no detail, log line or commit message carries them.
- Files: new task types in `git-forms`, `F/Stages.java`, `F/StageChecks.java`, `F/TransitionGuards.java`, `F/DocumentEntry.java`, `F/DocumentIndex.java`, `I/WorkflowTasks.java`; GDR-FORMS-3, -5, -11, -17, GDR-NFR-1, GDR-INBOX-6; ADR-0014 D13, D15, D16; `doc/concepts/messaging.adoc:213`, `:249`.
- Depends on: P-D.
- `git-forms` works after it: yes. Changes: the completion of a stage is no content any more; a frozen document's branch can move.

## Corrections for `cui-workflow` (deliverable 4)

Read at `cui-workflow` `8822cc0` against `git-document-repository` `15ad3d29`. Nothing was written there.

| # | Page, section | It says | What is right |
|---|---|---|---|
| 1 | `doc/clients/rollout-git-document-repository.adoc`, _Modules_ | "planned: git-messaging-inbox"; only `git-directory` receives the engine | The module is built (#226) and receives `workflow-core` through `git-forms` too |
| 2 | same, _What changes in `git-forms`_, the definition | `Workflow.java` (698), keys `states`, `transitions`, `stages`, `deadlines` | 1139 lines; also `initial`, `reopen-on-save`, and per state `finalized`, `frozen`, `notify`, `right` (`Workflow.java:180-189`) |
| 3 | same | `verify-identity` | The key is `step-up` (GDR-FORMS-7) |
| 4 | same | "no rights"; `AccessCheck` proposed by PLAN-15 | Built (#212): `AccessCheck`, a right on a transition, a stage operation and a state |
| 5 | same | the state-level right "which the act `save` replaces" | Decided so, with one addition the page lacks: `Attachments.attach` and `detach` ask the right of the act `save` of the current state and are refused where none is offered |
| 6 | same, the act | `DocumentTransitions` (871), `TransitionStep` (795) | 1366 and 906; the step also checks own files, the undeclared state, tags, attached files |
| 7 | same | "— the offer" | Built as `DocumentTransitions.possible`; the page's offer adds `reason` and a three-valued `granted` to it |
| 8 | same | the resume "found by name" | Found by the trailer `Transition` of the entering commit; complete when a version holds that commit |
| 9 | same | frozen, reopen, the reviewed revision, `distinct-from` "all staged, PLAN-16" | All built (#220) |
| 10 | same, and `doc/clients/documents-design.adoc`, _The runtime_, "The revision the actor saw" | the digest replaces the commit id | Decided: the digest for `CHANGED_SINCE_REVIEW`, over the content paths with mode and blob id, and a call may name a commit in addition, refused unless it is in the history of the tip. The reason given ("for a numbered entry, with every save of another entry") is overtaken: the built check compares the directory of the entry |
| 11 | same, the instance | `Stages.contributor()`, `Deadlines.contributor()`; the index "to be built by PLAN-20" | Neither exists; built (#224) as `DocumentIndex.contributor(definition)` with one `DocumentEntry` |
| 12 | same, the public API | "`git-directory` uses none of it" | True, but `git-messaging-inbox` uses `Workflow`, `Definition`, `DocumentIndex`, `DocumentEntry`, `DocumentQuery`, `Deadline` |
| 13 | same, _What changes in `git-store`_ | the trailers `Transition` and `Stage` to be reserved; GDR-STORE-13 changes | Built (#212); nothing changes. `SaveStep.java:45-46` is `:45-48` |
| 14 | same, "What needs no change" | the pin is used as it is | A pinned finalize completes an earlier finalize whose version is missing without comparing the pin; the caller checks the version as `git-store/doc/usage.adoc` says |
| 15 | same, _Requirements, decisions and plans in the library_ | "its list of seven modules" | Eight |
| 16 | same | GDR-INBOX-6: five rules, "the planned module"; `notify:` is dropped; D13 superseded | Six rules; the module is built. Decided: tasks are stored **and** computed. `notify` stays, as a clause on a state of the unit; D13 is narrowed, not superseded |
| 17 | same | D15 superseded by a task | Decided: the request is a stored task, and `holders(kind, state)` stays for the message to the role |
| 18 | same | `storage-engine.adoc:144-145` "the library enforces no four-eyes rule" | The sentence is gone (`:155-159` now says where it does) |
| 19 | same | PLAN-15, -16, -10, -20 "re-scoped. Staged" | All shipped (#212, #220, #226, #224); they are changed by new work, as PLAN-09, -11, -14, -19 |
| 20 | same | PLAN-24: the link grammar "must know the reserved directory's name" | Shipped (#236, #242). A part of a link is never interpreted and no name is reserved: nothing has to know it |
| 21 | same, _Steps_ | step 0 re-scopes five plans | Step 0 is ADR-0019 of the library, which records the decisions and the five steps |
| 22 | `doc/clients/documents-design.adoc`, _Tasks_, and `doc/adr/clients/0015-Tasks_for_someone.adoc` | tasks are stored; the computed task of a role goes | Stored and computed (rows 16, 17). An assignee of a team and a role needs the rule the library has: a holder is a person who has logged in |
| 23 | `doc/clients/documents-design.adoc`, _The runtime_ and _Review semantics_ | the step "sees files, not history", so the editors are in the status | The built step reads the `Actor` and `Transition` trailers since the last version on every attempt (`TransitionGuards.java:411`, `VersionHistory.java:71`). The list in the status is decided all the same |
| 24 | same, _The instance in Git_ | the frozen rule exempts the instance directory | Decided narrower: a task write is accepted, nothing else. Completing or reopening a stage, an instance write by then, stays refused on a frozen document; the page does not say which |
| 25 | same, _The instance in Git_ | `DocumentPaths.java:63-90` | `:68-97`; the rule is as quoted |
| 26 | `doc/clients/documents-types.adoc`, _The definition a client hands over_ | `DocumentDefinition.of(kind, schema, units, stages, template)` | The built definition also has `within` and `continuing` for a numbered kind across a rollover (GDR-FORMS-24) |
| 27 | `doc/clients/documents-types.adoc`, _Audit Notary_, "The start-up check", and `doc/clients/documents-design.adoc`, _Changing a definition_ | reports an instance whose state "neither waits for an actor nor ends its unit" | "…nor ends the outermost unit": a terminal state of a called unit ends its unit and rests nowhere (`workflow-core/doc/design.adoc:239-241`), so it has to be reported |
| 28 | `workflow-core/doc/usage.adoc`, _The calls_ | "A `Step.Resting` and a `Step.Ended` hold the instance to store and the effects to perform" | `Step.Held` does too (`workflow-core/doc/design.adoc:221-232`). The document dialect has no part that holds a step, so it never gets one |
| 29 | `doc/clients/documents-design.adoc`, _Tasks_ | free text never reaches logs | Add: a task file is described by no schema, so the mark for personal data of the library (GDR-FORMS-21) does not reach its text or its assignee |
