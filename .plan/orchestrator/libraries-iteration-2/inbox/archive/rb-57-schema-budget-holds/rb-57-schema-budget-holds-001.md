envelope_version=1
sender_type=plan
sender_id=rb-57-schema-budget-holds
epic=libraries-iteration-2
kind=landing
created=2026-12-30T00:44:18Z

```landing-facts
schema=landing-facts/1
plan_id=rb-57-schema-budget-holds
epic=libraries-iteration-2
pr=#298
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
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
```

# Landing PLAN-57: the bound of a schema check holds whatever the data carry

Pull request #298, merge commit `ef119372`, head `e8e7a5ce`. Executor 0.1.2351, lane 0.1.2358 (difference in the last number only, continued).

## Deliverables

- **D1** No data lifts the bound: one check makes at most 131,072 evaluations of a keyword on a value the keyword was evaluated on before; the first evaluation is free and no value adds a share (`MatchBudget`, `CountedEvaluations`, new record `EvaluatedValues`). The document, a scalar root and the name of a property are values too.
- **D2** Every subschema counts (mark `gdr-applied` for a boolean schema and a schema without a keyword). A labelled choice of 250 on 1,000 rows is valid. `required` under nested `unevaluatedProperties`: shown by test; `required` passes where `validate` passes for a schema that includes its content through a reference (`EvaluatedLocations.imply`), and a schema that asks at every level is bounded by a second count (below).
- **D3** `HeldFields`: on a stored document beyond a bound every string counts as held.
- **D4** `WrittenWithinTheLimitTest` fails when `YamlDocumentCodec` stops passing the reader's limit to `YamlWriter`.
- **D5** Documents: `git-forms/doc/usage.adoc`, `design.adoc`, GDR-FORMS-2, `doc/duties.adoc`, the `*Fixed:*` line of FORMS-B-3 (`#289 and #298`), Javadoc. The text the spec placed in `AGENTS.md` is in `doc/module-reference.adoc`: #296 moved the module paragraphs there while this run was open.

## Hypotheses

- Refuted: "ordinary rows cost a fixed share". Plain rows take 5 evaluations per row, 60,000 rows of two fields 300,004, all first evaluations.
- Confirmed by reading `dev.harrel:json-schema` 1.9.1: `EvaluationContext.validateAgainstSchema` evaluates every evaluator without short circuit; `Evaluator.Result.isValid` is package-private; `PropertyNamesEvaluator` makes one node per name in key order; `JsonParser.parseEvaluators` numbers the evaluators depth-first.

## Findings

- Linear schema × data work has no fixed number (owner's choice): memory of a check within the bound grows with schema times data. Measured at `f19cf1c7`, heap 1 GiB, kept at the end without the nodes of the data: 150 MB for 1,500,000 titled integers (1,158 MB allocated), 18 MB without annotations, 20 MB for the largest two-branch check that passes (80 MB below 90 levels), 65 MB for a closed bag of 300,000 keys, 73 MB for a labelled choice of 250 on 100,000 rows.
- Rows whose `oneOf` alternatives each include a common base are refused early (base of three fields, three alternatives: 2,000 rows pass, 20,000 do not); the guide names the rewrite.
- Two fresh reviews before the pull request found six major points in my own code (record growing with the keyword number, then with the distance between numbers; validations apart uncounted; root scalar and names uncounted; member and target of a reference validated twice; shared count documented as per validation). All fixed.
- CodeRabbit (review of `1725e9bc`): three findings, all held and fixed in `e1d50d09`: empty values of a mapping held at many places uncounted in `MandatoryFields`; a boolean schema below 128 nested mappings made the schema unreadable; the guide's sentence on attached files.
- Sonar: three findings on earlier heads fixed (`java:S1845`, `java:S3824`, `java:S8491`); 0 open at the head, coverage of new code 95.3 %.

## Decisions taken without asking

- The allowance across the validations of `required`: 2,097,152 = 16 × 131,072 (`MatchBudget.EVALUATIONS_ACROSS`). The library hides the answer of a schema from an evaluator, so an outer validation's answer cannot be kept for the values below. With 16 the refusal of 40 levels above 40,000 rows takes 2.3 s; with 128 it took 47.8 s. The owner may change the number.
- `RecursiveSchemaCostTest.requiredOfManyBranchesTakesTheBudget` (#289) replaced by `requiredPassesWhereValidatePasses` and `requiredCountsWhatEachLevelValidatesAgain`.
- `RefusedMatchLocationTest.STAGED`: its chain of `allOf` became `anyOf`, because the answer of a schema now settles the members of its `allOf`.
- CodeRabbit's proposal to key empty values by parent and slot was answered by another fix (`Call.again`): a call made from a schema applied again is itself made again.
- Commits no reviewer saw: `e1d50d09` (the fixes of the review; CodeRabbit confirmed the `MandatoryFields` fix in its thread and resolved the three threads) and `e8e7a5ce` (one Javadoc comment). `review_complete_after_handling` applied.
- A merge hold agreed with the PLAN-58 session until #295 was merged; `main` then merged into the branch (conflict in `AGENTS.md` resolved to main's text).

## Questions asked

1. Budget: "Count repeats only" (first evaluation free, no share per value).
2. Held values: "Every string counts".
3. Union rows: "Keep 1 free, document".

## Residue

- No test pins the numbers 300,004 and 504,004 the documents name.
- `requiredCountsWhatEachLevelValidatesAgain` in its final form was not seen failing before its fix (its constant did not exist); its predecessor was.
- Sourcery did not review (monthly allowance used); optional.
- Left out on purpose by the spec: SEC-B-4, SEC-B-8, low findings.
- Runbook: the build queue cost 30 to 60 minutes of waiting for nearly every build in this run (other sessions); the run took about a day of wall time mostly for that. The runbook's rule "do not edit while a build is queued" then idles the session for the whole wait.
- Runbook: the next free pull request number was taken twice while this run waited (#296, #297), so the `*Fixed:*` line was corrected twice; taking the number only at the push before the pull request opens would save that.
- Runbook: a library that hides evaluator results cost one design and two build rounds; reading the visibility of the API (not only its behaviour) before designing on it would have shown it.
