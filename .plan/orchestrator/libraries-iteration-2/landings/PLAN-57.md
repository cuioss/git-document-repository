# Landing analysis: PLAN-57, the bound of a schema check holds whatever the data carry

epic: libraries-iteration-2
workstream: WS-08
pr: #298

- Pull request: #298, merged through the merge queue as `ef119372` on 2026-12-30 00:43 UTC (head `e8e7a5ce`, 25 files, +1943 / −202, one PR).
- Run: `/land-spec`, runbook lane `rb-57-schema-budget-holds`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-57-schema-budget-holds-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard); `review-gate` reads 0 open threads and 0 body findings. The lane's Sonar `0`, coverage 95.3 % and measured memory are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | No data lifts the bound | shipped by the owner's answer "Count repeats only": the first evaluation of a keyword on a value is free, 131,072 repeats | `MatchBudget`, `EvaluatedValues` |
| 2 | Every subschema counts; a long choice list passes | shipped-as-specified | the mark `gdr-applied`, `labelledChoiceOnManyRowsStaysValid` |
| 3 | What a stored document holds may stay beyond a bound | shipped by the owner's answer "Every string counts" | `HeldFields.held`, `StoredBeyondTheBoundTest` |
| 4 | The limit reaches the writer, shown by a test | shipped-as-specified | `WrittenWithinTheLimitTest` |
| 5 | Documents | shipped-as-specified, in `doc/module-reference.adoc` instead of `AGENTS.md` (#296) | GDR-FORMS-2, guides, duties, FORMS-B-3 |

## Three-Layer Analysis

Read by the orchestrator alone: the whole change of the main sources and of the documents, and `RepeatedEvaluationsTest`. No second reader, and nothing was run. Verdict: **no blocker, no major**.

### Layer 1 — Specified

- The premise "ordinary rows cost a fixed share" is refuted by the run: plain rows take 5 evaluations each, all first ones.

### Layer 2 — Implemented

- The four majors of landings/PLAN-52.md are closed: the padding, the uncounted subschemas, the held values and the sentence of the guide. Each has a test the run saw failing before, but one (m2).

### Layer 3 — Correct

- The work of a check is bounded by schema times data plus the repeats; no pair of keyword and value is free twice. `EvaluatedLocations.imply` settles only what `allOf` and `$ref` imply, and nothing in a file with `$dynamicRef`.
- A document beyond a bound is never passed: the data of the attempt are checked, and a finalize that resumes stays refused.

## Minors

- m1 No test pins the numbers 300,004 and 504,004 the documents name.
- m2 `requiredCountsWhatEachLevelValidatesAgain` was not seen failing in its final form; its predecessor was.
- Info: rows whose alternatives each include a common base are refused early (2,000 pass, 20,000 do not); the owner chose to document the rewrite.

## Metrics and Anomalies

- `total_tokens`: unknown. The run took about a day, mostly waiting 30 to 60 minutes for each build. Two reviews before the pull request found six majors in its own code, CodeRabbit three findings after it, all fixed.

## Routing and Merge Behavior

- One pull request through the merge queue, held until #295 was merged. `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-57: `shipped`, `pr` = `#298`, `landing` = `landings/PLAN-57.md`; message archived; row and spec archived.

## Follow-Ups

- The allowance of 2,097,152 evaluations across the validations of `required` is the run's number, the owner may change it: handle-open.
