# Landing analysis: PLAN-52, a schema check is bounded, and the search for personal data misses no key

epic: libraries-iteration-2
workstream: WS-08
pr: #289

- Pull request: #289, merged through the merge queue as `1931f6d0` on 2026-12-29 00:11 UTC (head `7131c8d1`, 35 files, +2449 / −167, one PR).
- Run: `/land-spec`, runbook lane `rb-52-schema-limits-and-personal-data`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-52-schema-limits-and-personal-data-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard). `review-gate` reads 0 open threads and 4 body findings, none as handled, the known
  reading after a merge. The lane's Sonar `0` and its test count (6,278) are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The work of one check is bounded (FORMS-B-3) | shipped by the owner's answer (a budget of evaluations); the bound does not hold (M1), refuses ordinary data (M2) | `MatchBudget`, `CountedEvaluations`, `MandatoryFields` |
| 2 | `uniqueItems` costs one look per item (FORMS-B-18) | shipped-as-specified | `DistinctItems` |
| 3 | A nested schema of another dialect is refused (FORMS-B-4) | shipped-as-specified | `SchemaChecks`, `SchemaResources.enclosing` |
| 4 | A YAML text that would be too long is a result (SEC-D-3, FORMS-B-5) | shipped-as-specified; one wiring without a test (m2) | `YamlWriter`, `YamlDocumentCodec` |
| 5 | A key below a mark counts as a value (SEC-C-3) | shipped by the owner's answer | `SchemaFields.holdsValue` |
| 6 | Documents (FORMS-B-6) | shipped, with the false sentences of M2, M3 and M4 | requirements, design, usage, ADR-0017 |

Outside the expected surface: `doc/duties.adoc` (two rows, named by the run). `DataNode.java` lies inside it and is named as a further change.

## Three-Layer Analysis

Read by one leaf (level-3, read-only) on the merge commit; the orchestrator read `MatchBudget`, `CountedEvaluations` and `HeldFields` and re-read M1 to M4 at their places, M1 also in the
source of `dev.harrel:json-schema` 1.9.1. Nothing was run. The leaf rated M1 a blocker; the orchestrator rates it major: it needs a schema that is recursive under two branches, and the
finding it leaves partly open is a medium one. Verdict: **no blocker, four majors (layer 3)**.

### Layer 1 — Specified

- The spec asks for a bound and does not say that the bound must not grow with data no schema looks at.

### Layer 2 — Implemented

- Every deliverable traces to code and to a test that can fail. No test pads the data, uses a boolean subschema or a long choice list.

### Layer 3 — Correct

- **M1** `MatchBudget.java:138-139`, `:142-165`: each value of the data adds 32 evaluations, also a value no schema looks at. A list of 28,672 zeros under an undeclared key lifts the budget to 2^20, the number
  at which the run's own test process ended with an `OutOfMemoryError`; a data file of 3 MiB holds many times that. Beside it, `JsonParser.parseBoolean` and the case of a schema without a keyword make their evaluator
  without the factory, so `additionalProperties: false` and `items: false` record one error per key or item and count nothing (`CountedEvaluations.java:36-38` says so and calls it harmless). FORMS-B-3 is
  reduced and not closed; the Javadoc "the bound also limits what one check holds in memory" and the `*Fixed:*` line say more than holds. By reading; the memory itself was not measured by the analysis.
- **M2** `git-forms/doc/usage.adoc:692`: "An ordinary schema … never comes near it". A field with a labelled choice (`oneOf` of 250 `const` with `title`) takes about 500 evaluations per row, and a row adds 64: some 300 rows
  are refused.
- **M3** `HeldFields.java:95-96`: a stored document whose check was not decided holds nothing, so a person who left, a retired tag or a retired link target in it is refused at the next save. GDR-FORMS-10, -12
  and -13 say it must stay saveable, `design.adoc` says "there every string of the tip counts", and the Javadoc of the class says it too. The usage guide describes the new behaviour (`_limits_`).
- **M4** `git-forms/doc/usage.adoc:1444-1447`: "every transition is refused … written again only under a schema whose check of it stays within the limit". Only the data of the attempt are checked
  (`TransitionStep.java:563`), so an edit that brings the document within the limit is saved.

## Minors

- m1 `EvaluatedLocations.java:213`: for `unevaluatedProperties`, `required` evaluates each subschema against the whole value again at every level, so it can be refused where `validate` passes. By reading, not shown.
- m2 `YamlDocumentCodec.java:145-155`: no test fails when the codec stops passing the limit to the writer.
- m3 The landing message says `UniqueItemsTest` passes with either evaluator; `sharedContainersTakeTheBudget` would fail with that of the library. Record only.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Four rounds of review; the last full one of CodeRabbit is of `2dee9998`.
- Builds waited 30 to 60 minutes behind those of other sessions.

## Routing and Merge Behavior

- One pull request, after `main` with #286 was taken in. `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-52: `shipped`, `pr` = `#289`, `landing` = `landings/PLAN-52.md`; message archived; row and spec archived.

## Follow-Ups

- M1 to M4 with m1 and m2: PLAN-57 (staged; operator, 2026-12-29).
