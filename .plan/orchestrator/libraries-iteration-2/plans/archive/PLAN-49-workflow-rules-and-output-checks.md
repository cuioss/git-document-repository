# PLAN-49: Workflow rules hold as declared, and a check says what it checked

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The medium findings of the quality report on `git-forms`: FORMS-A-2, A-3, A-4, A-7, A-8 and NEW-forms-a-1
(`doc/quality-report/git-forms-workflow.adoc`), FORMS-C-1 to C-5 (`git-forms-output.adoc`), SEC-C-1 (`security-identity.adoc`) and DOCS-1
(`documentation.adoc`, the documentation side of C-4). Each finding holds its evidence and its recommendation; read it there first. After
this plan a rule in a workflow file does what its reader expects or is refused on loading, no input of a user is dropped with a success, and a
check that saw nothing, or not everything, does not answer that all is well.

## Deliverables

1. **`distinct-from` around a version** (FORMS-A-2, FORMS-A-4). On a transition out of a finalized state the rule counts the commits since the
   last version, which that state has just made, so the author of ADR 0016's own example can publish. And `VerifyFourEyes` reads only the
   transitions a version commit names, so a rule declared on a `save` that was broken gives no line.
   **Question to the owner, before the code:** for a transition that leaves a finalized state the rule counts from the version before the
   current one (recommended: it makes the example of ADR 0016 and the concept true), or such a declaration is refused on loading. The check
   follows the same answer, and reads every commit between two versions that names a transition with `distinct-from`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **A document in a state the workflow does not declare is not written** (FORMS-A-3). After a rename or a removal of a state, `isFrozen`,
   `isFinalized` and `right` answer "no" for the old name (`Workflow.java:914-975`), so stage operations and attached files change a released
   document and no right is asked. Every write of such a document is refused before anything is written and on every attempt, with a detail
   that names no value; `possible` offers nothing for it. Reading, listing and searching stay as they are.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
3. **No edit of a caller is lost with a success** (NEW-forms-a-1, FORMS-A-7, FORMS-A-8). `complete` and `reopen` drop an edit of the stage's own
   part (`DraftStaging.java:423`) and record the caller for the old content.
   **Question to the owner, before the code:** the edit becomes the content of the part the operation completes, validated as such
   (recommended: one button "Save and complete" is one call), or it is refused as the put by blob id is.
   The refusals of an unusable counter in `TransitionStep` (unreadable, exhausted, too many digits, behind the entries) get one
   parameterised test. The documents say what a save without expected blob ids costs, with an example that passes them as the normal way to
   save a file a user has loaded; the sentence of the design that denies it is corrected (`git-forms/doc/design.adoc:1393`).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **An answer that is not complete is no success** (FORMS-C-1, FORMS-C-2, FORMS-C-3).
   - `Deadlines.statuses` asks whether the index is current, by the same rule and in the same order as the search
     (`DocumentIndex.current` with `isStale`), and answers `UNAVAILABLE` otherwise.
   - `VerifyOutput` tells how many reports it checked. **Question to the owner, before the code:** a run that checked nothing exits `2`
     (recommended: a mistyped collection is then no green check), or `0` with a message.
   - `OutputCheck` finds every directory that holds a report, also when `document.yaml` is missing or no regular file, and a part that is no
     regular file is reported and not read as absent.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **A stage whose `when` can never hold is refused on loading** (FORMS-C-5). `Definition.of` checks the part and the narrative of a stage
   against the schema and not the pointers of its `when`; one wrong letter leaves the stage `NOT_APPLICABLE`, and a finalize goes through
   without it. A pointer the structure of the schema cannot reach is `MALFORMED`, naming the stage. A schema that permits further
   properties can hold any name: such a pointer stays accepted and the usage guide names the gap for stages as it does for deadlines.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** The requirements and the design of the changed rules, ADR 0016 (example and text on `distinct-from`) and
   `doc/concepts/schema-driven-documents.adoc:139`; the usage guide of `git-forms`: a renamed or removed state, distinct performers, the
   exit codes of the two main classes, and in _Write a template_ and _Limits_ that a value and a fragment are inserted as they are and can
   add headings and directives, with the advice of a `pattern` for a field of one line and a renderer without includes and passthroughs
   (FORMS-C-4, DOCS-1). SEC-C-1: `git-forms/doc/extending.adoc:79` advises deciding a right "from the memberships of the person", which a
   user enters alone at the first login and since #275 changes alone at any time: the example becomes the application's own login and
   groups, and the Javadoc of `AccessCheck` and of `WorkflowTasks.holders` and the duties in `git-directory/doc/usage.adoc` say that no right
   derives from a membership of the provider `git`. Javadoc, `AGENTS.md`, a `*Fixed:*` line for each of the thirteen findings.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- The guarantees of the workflow get stricter, never weaker: `frozen`, `reopen-on-save`, `reviewed`, `distinct-from` and `OwnFiles` stay checked
  on every attempt of a save.
- Whether a template refuses a line feed in a value is not decided here: FORMS-C-4 is closed by the documents.
- Left out on purpose, no work here: SEC-B-4 and SEC-B-8 (`VerifyFourEyes` reads no signature, and passes on a shallow clone and on one
  without tags) and SEC-B-7 (a failed listing of references).
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix.
- Outside `git-forms/`, only the Javadoc of `WorkflowTasks` in `git-messaging-inbox` and `git-directory/doc/usage.adoc` are changed.
  PLAN-48 and PLAN-50 work in `git-store`, `git-timestamp` and `git-core`; a need for a change there is a question to the owner.
- Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value.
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
- A test runs the workflow of ADR 0016: the author's `publish` after another person's approval ends by the owner's answer, and
  `VerifyFourEyes` reports a version of a history that broke the rule, also when the rule stands on a `save`.
- A test renames a frozen state with a right: `reopen`, `complete` and `attach` are refused, nothing is written, and `possible` offers nothing.
- A test completes a stage with an edit of its part: the edit is saved or refused by the owner's answer, never dropped.
- The four counters are refused as `MALFORMED` with their detail, the branch unchanged; the test fails without the last check.
- Tests read `Deadlines.statuses` from a stale and from a closed index (`UNAVAILABLE`), run `VerifyOutput` on a mistyped collection, and check a
  forged report whose `document.yaml` is deleted, one where it is a link, and a part that is a link.
- A test loads a workflow whose stage pointer has one wrong letter over a closed schema: `MALFORMED`; over an open schema it loads.
- Each of these tests of a behaviour fails at `12ca8979`, except the one of the counters.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `Workflow.isFrozen`, `isFinalized` and `right` answer `false` or empty for a state the workflow does not have (`Workflow.java:914-975`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: Workflow.java:914-975
- OBSERVED: `DraftStaging` removes the caller's edit of the part of the stage (`DraftStaging.java:423`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: DraftStaging.java:423
- OBSERVED: `Deadlines.statuses` reads `index.view()` and never asks `isStale()` (`Deadlines.java:128-145`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: Deadlines.java:128-145
- OBSERVED: `VerifyFourEyes` returns without a line when no transition the version commit names declares the rule (`VerifyFourEyes.java:392-395`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: VerifyFourEyes.java:392-395
- OBSERVED: `git-forms/doc/extending.adoc:79` names the memberships of the person as the example of a rights model, at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: extending.adoc:79
- HYPOTHESIS: the structure of a schema tells whether a pointer can be reached without a validation, as `SchemaFields` does for marked fields; confirm for `$ref`, `patternProperties` and schemas applied in place before deliverable 5 refuses anything.
  - verdict: unverifiable | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: the run confirms it before deliverable 5

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/WorkflowTasks.java`
- OBSERVED: `git-directory/doc/usage.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/adr/0016-Workflow_features_are_defined_by_the_application_and_placed_by_one_rule.adoc`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc`
- OBSERVED: `doc/quality-report/git-forms-workflow.adoc`
- OBSERVED: `doc/quality-report/git-forms-output.adoc`
- OBSERVED: `doc/quality-report/security-identity.adoc`
- OBSERVED: `doc/quality-report/documentation.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-46, PLAN-47
- After PLAN-46 (the same package of `git-forms`), which landed with #276 `12ca8979`, and PLAN-47 (#275 `342a1c10`), whose write makes SEC-C-1
  weightier. Beside PLAN-48 and PLAN-50 it shares `AGENTS.md` alone: whoever lands second takes `main` in.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-49-workflow-rules-and-output-checks.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
