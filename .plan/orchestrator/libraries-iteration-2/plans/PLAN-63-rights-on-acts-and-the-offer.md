# PLAN-63: A right stands on an act, and the offer says why not (ADR-0019, step 3)

epic: libraries-iteration-2
workstream: WS-09

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Step 3 of ADR-0019 (`doc/adr/0019-Document_workflows_run_on_the_shared_workflow_engine_and_the_move_changes_named_decisions_step_by_step.adoc`, read it first, with _The right of a state goes, and an attached file asks the right of the act `save`_ and _A right on a state beside the rights of the acts_). Today a unit can guard the content of a state in two places: the clause `right` of the state and the right of each transition. And the
answer about what a user may do (`DocumentTransitions.possible`) says that an act is not granted but not why, and fails as a whole when the access check cannot decide. After this plan a right stands on an act and on a stage operation only, changing the content of a state is its act `save`, and the offer names each act of the current state with what
it needs, whether the user may perform it and the reason when not.

## Deliverables

1. **The act `save`, and two answers of the owner before the code.** ADR-0019 gives a state an act `save`; today the id of a transition is unique in the unit (`DocumentRules.java:311`, GDR-FORMS-5), so no two states can have one, and the default unit has none (`edit` is an `intermediate-save`).
   - **Question 1 to the owner: how does a unit say which act of a state is its `save`?** (a) The id `save`, reserved for a self-loop on the mechanism `save`, may stand once in each state, and every other id stays unique (recommended: it is what the ADR and the client pages of `cui-workflow` write). (b) Ids are unique per state only. (c) A clause marks the act and its id is free.
   - **Question 2 to the owner: what does another act ask that carries changed content**, such as a submit with edits? (a) Its own right and that of the act `save` of the state, and it is refused where the state offers no `save` (recommended: a person who may only approve then changes no content, as today with the right of the state). (b) Its own right alone, so whoever writes the unit decides by the right of the act.
   Put both in one call of the question tool, with a unit of a few lines for each option. The default unit gets its `save` acts by the answers; the pull request names what a caller of the default unit sees change.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The right of a state goes.** The clause `right` is refused on a state, with the place and the rule; `DocumentUnits.right(state)`, `TransitionContext.stateRight` and the second right of `AccessGate.refusal` go or follow the answer to question 2. What GDR-FORMS-5 promises stays: content is judged by what the call saves, a draft of the caller included, and content written into a draft after the check is not saved under it (`StateRightOnDraftContentTest` holds the cases). A call that saves no changed content asks its own right alone.
   The transition `gdr-reopen` of `reopen-on-save` took the right of its finalized state (`DocumentUnits.reopening`). It stays until step 4 and asks the right of the act `save` of the state it reopens to.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **An attached file asks the right of the act `save`.** `Attachments.attach` and `detach` ask the right of the act `save` of the state the document is in and are refused where that state offers none, with the outcome transition refused and before anything is written. A frozen document and a state the unit does not have keep their answers of today. The constructor of `Attachments` still refuses a unit that declares a right its access check is missing for, now by the right of the acts `save`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **The offer.** `PossibleTransitions` becomes the offer of ADR-0019: per act `id`, `to`, `right`, `stepUp`, `finalizes`, `granted` as yes, no or unknown, and the reason when it is not yes. The reasons are a closed set without a name of a person or a right: the right is denied, the access check could not decide, the rule on the performer excludes the user. A check that cannot decide makes the acts with that right unknown and no longer fails the whole answer; a read failure still does.
   Whether the user may change the content follows from the act `save` in the same three values. The offer comes from `Runtime.offer` of the engine joined with the access check, one question per distinct right, and it writes and fetches nothing. What the offer says yes to is not refused by the call for the same reason while nothing moved.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Documents.** GDR-FORMS-5, GDR-FORMS-7 and GDR-FORMS-18 where they name the right of a state, with their design; ADR-0016, _Rights are declared and asked, never decided_, and the status of step 3 in ADR-0019; the usage guide, `extending.adoc` and the README of `git-forms`, `doc/duties.adoc` where the access check stands, and the section of `doc/module-reference.adoc`. The table of the clauses in the design loses `right` at the state.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- Step 4 of ADR-0019 is not built here: `distinct-from`, `editors`, the reviewed commit, `reopen-on-save` and the frozen state keep their behaviour.
- PLAN-60 (#308, running) changes how `TransitionRunner` and `TransitionSave` fetch: do deliverable 2 on a `main` that has it when it has landed.
- PLAN-62 runs beside this plan in `git-forms`: leave `ListDocuments`, `VerifyOutput`, `VerifyFourEyes`, `VersionHistory`, `CloneReader` and `PathOption` to it. Both change documents of `git-forms`: whoever lands later takes `main` in.
- The access check is asked before the verifier and before any write, and an undecided check is no denial. The library never interprets a right.
- No outcome, detail or reason names a right, a pseudonym or a key (GDR-NFR-3).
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
- The two answers of the owner stand in the pull request, and a test holds each.
- A unit with `right` on a state is refused with the place and the rule; the same right on the act `save` guards a save with edits, one that takes changed content from the draft, and content written into the draft after the check.
- `attach` and `detach` are refused in a state without the act `save`, ask its right in a state that has one, and are `ACCESS_DENIED` when it is denied, each with nothing written.
- A test of the offer has one act for each reason, and one access check that cannot decide for one of two rights: the answer is `OK`, the acts of that right are unknown and the others decided. For each act of a unit the offer and the call agree.
- `gdr-reopen` asks the right of the act `save` of the state it reopens to.
- No main class or document but ADR-0019, its table of what is replaced included, and the quality report speaks of the right of a state.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the id of a transition is unique in the unit and the default unit has no act `save`, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentRules.java:295-315 and DocumentUnits.java:125-161
- OBSERVED: `TransitionRunner.stateRight` asks the right of the state for every transition and stage operation that saves changed content, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read TransitionRunner.java:360-410 and :430-468
- OBSERVED: `Attachments.denied` asks the right of the current state and allows a state without one, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read Attachments.java:275-308
- OBSERVED: `possible` ends with the outcome of the access check when it cannot decide, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read TransitionRunner.java:293-340
- OBSERVED: `gdr-reopen` carries the right of its finalized state, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentUnits.java:506-515
- HYPOTHESIS: the engine admits one act id in several states of a unit, so the uniqueness is a rule of `git-forms` alone. Confirm in `workflow-core` before question 1.
  - verdict: unverifiable | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before question 1
- HYPOTHESIS: `Runtime.offer` lists the same acts as `DocumentUnits.transitions(state)` for every state, the added `gdr-reopen` included. Confirm before deliverable 4.
  - verdict: unverifiable | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 4

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentDialect.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentRules.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentUnits.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Transition.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/AccessGate.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/AccessCheck.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/AccessRequest.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/PossibleTransitions.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentTransitions.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionRunner.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionContext.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionGuards.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionCall.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/FormsOutcome.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-forms/README.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/adr/0016-Workflow_features_are_defined_by_the_application_and_placed_by_one_rule.adoc`
- OBSERVED: `doc/adr/0019-Document_workflows_run_on_the_shared_workflow_engine_and_the_move_changes_named_decisions_step_by_step.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-59
- After PLAN-59 (#302 `6267af63`, landed), step 2. Beside PLAN-60 it shares `TransitionRunner.java` and documents, beside PLAN-62 `TransitionGuards.java` and documents of `git-forms`. Steps 4 and 5 follow it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-63-rights-on-acts-and-the-offer.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
