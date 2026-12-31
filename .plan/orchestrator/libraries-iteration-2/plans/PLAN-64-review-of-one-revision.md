# PLAN-64: A review counts approvals of one revision (ADR-0019, step 4)

epic: libraries-iteration-2
workstream: WS-09

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Step 4 of ADR-0019 (`doc/adr/0019-...`; read it first, with _A review compares the content, and a call may name a commit_, _Reopening is the act `save`_ and _Separation of duties is the atom of the shipped review unit_). Today a review is a commit id the caller names and a rule between two transitions (`distinct-from`), so "two approvals of this content" cannot be said. After this plan
the library ships a unit for the review that a workflow calls with the number of approvals it asks, each verdict is a record given for a digest of the content, a finalize takes exactly the content that was approved, and the check for CI proves it from the repository alone.

## Deliverables

1. **The revision.** A digest over the content paths of the document or entry, each with its mode and its blob id, without the reserved directory and the generated output. A part of a stage enters with its data and without its completion, as `TransitionGuards.sameDirectory` compares it today, so a completion changes no revision.
   A verdict and a finalize name the revision their actor saw and are `CHANGED_SINCE_REVIEW` when the tip holds another, on every attempt. A call may name a commit in addition: it is refused unless that commit lies in the history of the tip and holds the named revision. A call that names a revision saves no content, of its edits or of a draft. A caller can read the revision of a document, so a user interface can show and send it.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The review unit and its records.** The library ships the unit `document.review`, called with `approvals` 0, 1 or 2, with verdicts for an approval and for changes, the finalize and the way back to editing. Today the dialect makes no call and `DocumentStatus` refuses an open one (`DocumentStatus.java:156`): both follow, and the state a template, a search, the inbox and a listing read stays the state of the document, also while its review is open.
   A verdict is a record in the reserved directory: who, when, the verdict, an optional note, the revision. The atom `review.independent` refuses a verdict of a person who saved content since the last version or has given a verdict on this revision; `review.enough` asks for the approvals of that many other persons for the current revision, none of whom has saved since, and no request for changes on it. A finder answers the records of a document. The note reaches no log line, detail or commit message (GDR-NFR-3).
   The offer of `possible` says why an act of the review is not granted, with a reason for each refusal of the two atoms.
   - **Question to the owner, before the code: what does the default unit do?** (a) It calls the review with no approvals asked, so a document is finalized as today and one number turns the review on (recommended). (b) It asks one approval. (c) It stays without the review unit, which only a unit of the application calls. Name in the question what a caller of the default unit sees change, `revise` and `supersede` included (deliverable 4).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
3. **The persons who saved are in the status.** Each save that changes content adds its actor to a list in the status file; the first content save after a version starts it anew. The atoms read this list and not the history. `distinct-from` with `editors`, `Transition.Distinct` and the outcome `NOTHING_RECORDED` go, and a unit with the clause is refused with the place and the rule. A save that changes only the reserved directory names nobody. The list grows with persons, so `DocumentStatus.MAX_BYTES` (4,096 bytes) gets a bound that fits it, and a list above the bound refuses the save and never drops a name.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Reopening is the act `save`, and a finalize completes what was approved.** A finalized document that may have several versions is reopened by the act `save` of its finalized state, routed to the state editing starts in, with the action `doc.reopen`: the list of persons starts anew and the records of the former version leave the branch. `reopen-on-save` and `gdr-reopen` go. The rule that `save` leads back to its own state (`document.save`) gets this one exception.
   The finalize is pinned to the commit its save wrote. An unfinished one is completed only for the reviewed revision and is complete when a version holds the entering commit, passing over commits of the reserved directory alone; the check of `git-store/doc/usage.adoc`, _A pinned finalize can complete an earlier finalize instead_, is made here. The frozen state keeps its behaviour until step 5.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **The check for CI.** `VerifyFourEyes` compares, for each version of a kind whose unit calls the review with at least one approval, the list of persons and the records with the `Actor` trailers of the commits of the version, and the revision of each counted approval with the content of the version. Its arguments, its first line, `UNVERIFIED` and its exit codes stay. A kind with the rule and no version is named on standard error, beside the count of the run, and does not change the exit code (decided 2026-12-31).
   The five refusals of `TransitionStep` that TEST-2 of `doc/quality-report/tests.adoc` names (the document in another state at an attempt; the counter unreadable, exhausted or behind its entries) each get a test, since this plan rewrites that class.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** GDR-FORMS-5, -18, -19 and -20 with their design; ADR-0016, _Rules that hold for every writer_, and the status of step 4 in ADR-0019; the usage guide, `extending.adoc` and the README of `git-forms`; `doc/duties.adoc` (the binding of a finalize, the check for CI), `doc/concepts/storage-engine.adoc` where it names the four-eyes rule, the section of `doc/module-reference.adoc`, and the diagram `document-workflow-states.svg`, which shows no act that stays in its state today.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- The placement stays that of ADR-0016 and ADR-0019: the library ships the review and interprets no right. The acts of the review carry the rights the calling unit or the shipped one names; a question about them goes to the owner.
- Step 5 of ADR-0019 is not built here: no stored task, no verification of a stage, no task write to a frozen document. The completion of a stage stays where it is.
- The binding of a commit leaves out the generated output and the reserved directory, so a commit between the named one and the tip can change `report.adoc` or a review record. The finalize generates the output anew, and the check of deliverable 5 reads the records against the trailers: show in the pull request that neither gap lets a version pass that was not approved.
- The records and the list are files of a pushed branch: whoever may push can forge them. The rule for writers trusts them, the check for CI does not.
- `cui-workflow` holds the client pages of this step (`doc/clients/documents-design.adoc` there, _Review semantics_). Read them as a proposal: where they differ, ADR-0019 decides. Write nothing there.
- `workflow-core` is a snapshot that moves with every push there; a call the engine lacks is reported, not worked around.
- PLAN-65 and PLAN-66 run beside this plan in `git-store`: change nothing in `DocumentFinalization`, `SaveTrees`, `ExplicitSave` and `StoreIndex`. They share documents: whoever lands later takes `main` in.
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
- The answer of the owner stands in the pull request, and a test holds it.
- With `approvals` 2, two approvals of one revision by persons who did not save allow the finalize; an approval of an editor, a second one of the same person, one of an earlier revision and an open request for changes do not, each with an outcome and a reason of its own.
- Two approvals at the same time both count, or the later is refused with a reason; no approval is lost. A save after an approval voids it, and so does a renamed file or a changed mode; a completed stage does not.
- A person who approved and then saves is an editor, and that approval no longer counts, also when a later save restores the content.
- A finalize that names a revision or a commit is refused when the tip holds another content, on every attempt and on its resume; one that was not completed becomes a version of the approved revision only.
- A finalized document is reopened by `save`, and its next version needs approvals of its own. No main class knows `distinct-from`, `reopen-on-save` or `gdr-reopen`.
- `VerifyFourEyes` ends with `1` for a version whose list leaves out an actor of its commits, for one whose record names a person no commit names, and for one whose counted approval is of another revision; with `0` for a sound one.
- The state a template, a search, the inbox and a listing show for a document in review is the state of the document.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the dialect makes no call and the status file refuses an open one, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentStatus.java:45-46, :83 and :156-157
- OBSERVED: a reviewed commit is compared by `TransitionGuards.unchangedSince`, and for a per-document kind only the very tip is accepted, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read TransitionGuards.java:397-436
- OBSERVED: the rule on performers is `Transition.Distinct`, read from the trailers on every attempt, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read Transition.java:115-140 and TransitionGuards.java:514-597
- OBSERVED: the default unit has `save` in `draft` and `review`, and `approved` has `revise` and `supersede` and no `save`, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentUnits.java:128-175
- HYPOTHESIS: the engine runs a call of a unit that a library ships, with an argument, and gives the state of the caller while the call is open. Confirm before deliverable 2.
  - verdict: unverifiable | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 2
- HYPOTHESIS: a guard atom of the engine can read the status and the records at the tip of the attempt without a read of the history. Confirm before deliverable 2.
  - verdict: unverifiable | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 2

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentDialect.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentRules.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentUnits.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentStatus.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Transition.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionGuards.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionContext.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionRunner.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionSave.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionCall.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionOutcomes.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VersionHistory.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyFourEyes.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentTransitions.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/PossibleTransitions.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/FormsOutcome.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Reserved.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/WorkflowTasks.java`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-forms/README.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/adr/0016-Workflow_features_are_defined_by_the_application_and_placed_by_one_rule.adoc`
- OBSERVED: `doc/adr/0019-Document_workflows_run_on_the_shared_workflow_engine_and_the_move_changes_named_decisions_step_by_step.adoc`
- OBSERVED: `doc/concepts/storage-engine.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/quality-report/tests.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-63
- After PLAN-63 (#311 `f4d10738`, landed), step 3. Beside PLAN-65 and PLAN-66 it shares documents only. Step 5 follows it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-64-review-of-one-revision.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
