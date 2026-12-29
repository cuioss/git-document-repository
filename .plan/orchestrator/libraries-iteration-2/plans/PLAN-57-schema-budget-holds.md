# PLAN-57: The bound of a schema check holds whatever the data carry, and ordinary data stay within it

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

#289 gave one schema check a budget of evaluations. Its landing record has four majors. The budget grows with every value of the data, also one no schema looks at, so padding lifts it to where the memory ran out, and two kinds of subschema are
not counted: FORMS-B-3 (`doc/quality-report/git-forms-schema.adoc`; read it there first) is reduced and not closed. A field with a long labelled choice, on the other hand, is refused after a few hundred rows. A stored document beyond the budget loses the rule that what it holds may stay, against three
requirements, and the guide says of such a document that nothing can be written to it, which is not so. After this plan the bound holds against any data file, common schemas stay within it, and the documents say what the code does.

## Deliverables

1. **No data lifts the bound to where the memory ends** (M1). `MatchBudget.forData` (`:138-139`, `:142-165`) adds 32 evaluations for each value: 28,672 zeros under an undeclared key raise the budget from 2^17 to 2^20, at which the run of #289 saw an `OutOfMemoryError`.
   Measure first what fills the memory of `dev.harrel:json-schema` 1.9.1: the annotations and errors it keeps until the schema around them is decided, not the count alone.
   **Question to the owner, before the code, with the measured numbers:** beside the share per value there is a fixed most, whatever the data hold (recommended, when the common schemas of deliverable 2 stay below it), or the budget counts what a check evaluates again for the same value and lets the first evaluation of each keyword on each value
   pass, which costs a record of what was seen.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **Every subschema counts, and a long choice list does not end an ordinary document** (M1, M2). The evaluator of a boolean schema and of one without a keyword is made by the library past the factory (`CountedEvaluations.java:36-38`), so `additionalProperties: false` and `items: false` record one error for each key or item at the cost of one evaluation, and
   under two branches at every visit. The work and the errors of such a schema are bounded as those of every other. A field with a labelled choice (`oneOf` of `const` with `title`, 250 entries) on 1,000 rows stays valid, or the owner decides on the measured number with deliverable 1.
   `required` counts for `unevaluatedProperties` each subschema at every level again (`EvaluatedLocations.java:213`): show by a test whether it is refused where `validate` passes, and mend it when it is.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
3. **What a stored document holds may stay, also beyond a bound** (M3). `HeldFields.held` (`:95-96`) answers nothing for a tip whose check was not decided, by the budget of evaluations or by that of the matches. A person who left, a retired tag or a retired link target in it is then refused, although GDR-FORMS-10, -12 and -13 let it stay.
   **Question to the owner, before the code:** every string of such a tip counts as held, as for a tip the schema no longer accepts, which needs no evaluation (recommended: no save makes such a document, since a save beyond the bound is `INVALID`, so it is one from before the bound or from another schema), or the three requirements get the exception the guide describes.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **The limit reaches the writer, shown by a test** (m2 of the record). `YamlDocumentCodec` (`:145-155`) passes the limit of the reader to `YamlWriter`; no test fails when it stops doing so and measures the whole text afterwards. A test counts what was written.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Documents** (M2, M4). `git-forms/doc/usage.adoc`: "An ordinary schema … never comes near it" (`:692`) gets the numbers that hold; "every transition is refused … written again only under a schema whose check of it stays within the limit" (`:1444-1447`) says that the data of the attempt are checked, so an edit that brings the document within the limit
   is saved, and what holds for an unfinished finalize; the paragraph on a save onto such a document follows deliverable 3. The design (_Limit of the Evaluations_, GDR-FORMS-10, -12, -13), GDR-FORMS-2, the Javadoc of `MatchBudget`, `CountedEvaluations` and `HeldFields`, `doc/duties.adoc`, `AGENTS.md`, and the `*Fixed:*` line of FORMS-B-3.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- A bound refuses a document or a schema; it never lets one pass unchecked, and a check that was not decided is never read as passed.
- A bound does not depend on time or on the heap of the machine: the same document and schema give the same answer everywhere. Tests of the cost count work and measure no time; the memory is measured in the run and reported in the pull request, not asserted.
- An `OutOfMemoryError` or a `StackOverflowError` is not caught.
- Left out on purpose: SEC-B-4 and SEC-B-8 (`VerifyFourEyes`), and the low findings of the report.
- PLAN-58 changes the content rules of `git-forms` at the same time (`DocumentLayout`, `OwnFiles`, `ContentChange`, `TransitionGuards`, `TransitionContext`) and PLAN-56 `ListDocuments` and `CloneReader`: leave them alone.
- Verify a claim about `dev.harrel:json-schema` against its source and name the version checked (1.9.1).
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix.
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
- A test checks a condition nested 20 levels and more under two branches beside a list of 100,000 values no schema looks at: `INVALID` at the document. It fails at `232b777d`, where the list raises the budget.
- A test with `additionalProperties: false` and one with `items: false` under two branches, each with many keys or items, ends by the bound; it fails at `232b777d`.
- A document of 1,000 rows with a labelled choice of 250 entries reads as the owner's answer says; the tests of #289 for ordinary trees, 60,000 plain rows and one branch at any depth stay green.
- The pull request gives the measured memory of the largest check the bound allows, for the largest data file the reader takes.
- A test saves onto a stored document beyond each of the two bounds, with a former member, a retired tag and a retired link target that stay: it reads the owner's answer to deliverable 3; a newly entered one is refused. `HeldFieldsTest` follows.
- A test brings a stored document beyond the bound within it by one edit, and the save succeeds.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `MatchBudget.forData` adds 32 evaluations for each value of the data, whatever schema applies to it (`MatchBudget.java:138-139`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read MatchBudget.java:138-165
- OBSERVED: `JsonParser` of `dev.harrel:json-schema` 1.9.1 makes the evaluator of a boolean schema and of a schema object without a keyword itself, without the factory of the caller, and `EvaluationContext.validateAgainstSchema` adds an error for each evaluator that fails.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read JsonParser and EvaluationContext in json-schema-1.9.1-sources.jar
- OBSERVED: `HeldFields.held` answers an empty list for a tip whose evaluation was not decided (`HeldFields.java:95-96`), while GDR-FORMS-10, -12 and -13 say that what a document already holds stays, at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read HeldFields.java:93-99 and doc/requirements/git-forms.adoc:258-323
- OBSERVED: a transition evaluates the data of its attempt (`TransitionStep.java:563`), and the tip is evaluated by `HeldFields` alone (`HeldFields.java:81`), at `232b777d`.
  - verdict: corroborated | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read TransitionStep.java:545-580 and git grep of evaluate over the main sources
- HYPOTHESIS: the memory of a check goes to the annotations and errors kept for undecided schemas and grows with the evaluations below them. Confirm by a measurement before deliverable 1 is built on it.
  - verdict: unverifiable | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run measures it before deliverable 1
- HYPOTHESIS: `required` can be refused by the budget where `validate` passes on the same data under nested `unevaluatedProperties`. Show it by a test, deliverable 2.
  - verdict: unverifiable | checked_at: 232b777d | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the test of deliverable 2 shows it

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/MatchBudget.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/CountedEvaluations.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DistinctItems.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/BoundedPatterns.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/EvaluatedLocations.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/MandatoryFields.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaValidator.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaFields.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/HeldFields.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/LinkFields.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/YamlDocumentCodec.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/YamlWriter.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/quality-report/git-forms-schema.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-52
- After PLAN-52 (#289 `1931f6d0`, landed). Beside PLAN-56 and PLAN-58 it shares the documents of `git-forms`, `doc/duties.adoc`, `AGENTS.md` and the test package: whoever lands second takes `main` in.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-57-schema-budget-holds.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
