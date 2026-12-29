envelope_version=1
sender_type=plan
sender_id=rb-52-schema-limits-and-personal-data
epic=libraries-iteration-2
kind=landing
created=2026-12-29T00:23:50Z

```landing-facts
schema=landing-facts/1
plan_id=rb-52-schema-limits-and-personal-data
epic=libraries-iteration-2
pr=#289
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=4
review_body_findings_handled=4
sonar_open_new_issues=0
```

# Landing: PLAN-52, a schema check is bounded, and the search for personal data misses no key

Pull request #289, merged into `main` as `1931f6d0` (2026-12-28). Worktree and branch removed.

## Deliverables

1. **Evaluation budget, `MandatoryFields` once per value.** `MatchBudget` holds 131,072 evaluations plus 32 per value of
   the data; `CountedEvaluations` counts every keyword the validator evaluates; `MandatoryFields` applies a schema to a
   value once and counts each application; beyond the budget the check is `INVALID` with one finding at the document.
   `RecursiveSchemaCostTest`.
2. **Own `uniqueItems`.** `DistinctItems` reads each item once and collects a compact key per item in a hash set;
   `UniqueItemsTest`, `DistinctItemsTest`.
3. **`$schema` at every schema object.** `SchemaChecks` refuses another dialect at every schema object and at an object
   that encloses a referenced one (`MALFORMED`); `NestedDialectTest`.
4. **`YamlWriter` stops at the reader's limit.** It counts code points as it writes, escapes included; the five callers
   in the package return the passed-on `MALFORMED` naming the file; the public `encode` throws. `YamlWriterTest`,
   `EncodedLengthTest`.
5. **An undeclared key below a mark counts as held personal data.** `SchemaFields.holdsValue`; a finding names the
   object, never the key. `PersonalDataTest`, `DocumentSearchTest`.
6. **Documents.** GDR-FORMS-2, 3 and 21, the design and usage documents, ADR 0017, Javadoc, `AGENTS.md`, two rows in
   `doc/duties.adoc`, and a `*Fixed:* #289` line for FORMS-B-3, B-4, B-5, B-6, B-18, SEC-D-3 and SEC-C-3.

## Hypotheses

- json-schema 1.9.1 asks a custom `EvaluatorFactory` before the dialect's for every keyword: confirmed by reading its
  source and by the tests.
- `UniqueItemsEvaluator` compares pairwise for node classes that are not the library's own: confirmed in the source.
- The library keeps annotations and errors per evaluation, so memory grows with the evaluations: confirmed by a run. A
  budget of 2^20 ended the test JVM with `OutOfMemoryError`; the budget is therefore 2^17 plus 32 per value, set from
  measured counts of ordinary schemas.

## Findings

- A `$schema` of another dialect at an object that encloses a referenced schema passed the first version of the check
  (found by the local review, fixed in `eec07611`).
- Data built in memory can hold one container, one long text or one object with a long key in many places. Each was a
  way to exhaust memory in the new `uniqueItems` walk; the reviewer found them one after the other. The last one lay
  in the existing `DataNode`, which kept an encoded copy of a key per place.
- A tip whose check is beyond the budget got the exemption of held values as an invalid tip does; it now holds nothing.

## Decisions taken without asking

- Budget of 2^17 evaluations plus 32 per value, not 2^20 (memory, see above).
- Two architecture findings of the second review are kept as behaviour and documented: an unfinished finalize whose
  stored tip is beyond the budget cannot finish, and a save onto an undecided tip checks every person, link and tag
  field as newly entered. Both follow from the rule that a bound refuses and never passes unchecked.
- `DataNode` was changed (it keeps the raw key and encodes it for a pointer), although the spec does not name it: it is
  in `git-forms`, and the reviewer's finding could not be met otherwise.
- CodeRabbit's last full review is of `2dee9998`. Commits after it that no full review saw: `8469e6ed`, `80b6c492`
  (document only), `eb035c96`, `0a2fd0c0` and the merge of `main` `7131c8d1`. The reviewer verified `eb035c96` and
  `0a2fd0c0` in their threads. `resolve` marks it `review_complete_after_handling`.
- The merge of `main` (`9de2bd03`, the `git-store` fix of the draft expiry) was pushed before its local gate run ended, to
  let CI run beside it; the gate was green at that head (6,278 tests) before the enqueue.

## Questions asked

- Deliverable 1: evaluation budget or another bound. Answer: evaluation budget.
- Deliverable 5: whether a key alone counts as a value. Answer: a key counts as a value.

## Residue

- No test shows that the validator is wired with `DistinctItems` rather than the library's evaluator: `DataNode` caches
  its children, so the reads cannot be counted through the validator. `UniqueItemsTest` passes with either.
- `required` may refuse under nested `unevaluatedProperties` what `validate` accepts (seen by the local review, not
  followed up; outside the deliverables).
- A shared container counts once in the budget (`MatchBudget.forData` counts by identity) and once per place in a
  `uniqueItems` key, so a list built in memory with much sharing can be refused although it is small. YAML input has no
  sharing.
- Sourcery did not review (monthly limit); it is optional.
- Executor 0.1.2351, lane 0.1.2358: a skew of 7 in the last number, continued as the runbook allows.
- The predicted pull request number in the `*Fixed:*` lines was 286 and was corrected to 289 in a later push.
- The run took four rounds of review. Three of them came from one class of finding the runbook does not name: data
  built in memory that holds one object in many places.
- The build queue of the machine was the largest cost: several builds waited 30 to 60 minutes behind builds of other
  sessions that run alone.
