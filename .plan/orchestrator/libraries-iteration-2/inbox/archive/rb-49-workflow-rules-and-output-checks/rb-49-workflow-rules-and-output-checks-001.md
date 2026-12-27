envelope_version=1
sender_type=plan
sender_id=rb-49-workflow-rules-and-output-checks
epic=libraries-iteration-2
kind=landing
created=2026-12-27T22:52:11Z

```landing-facts
schema=landing-facts/1
plan_id=rb-49-workflow-rules-and-output-checks
epic=libraries-iteration-2
pr=#280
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
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
```

# Landing: PLAN-49 Workflow rules hold as declared, and a check says what it checked

## Deliverables

Pull request: #280, merged as `e2351dfe` on 2026-12-27. Head at the merge: `84a9d0a5`.

1. `distinct-from` around a version (FORMS-A-2, FORMS-A-4): done. A transition that leaves a finalized state counts
   from the version before the one that state made. `VerifyFourEyes` applies the rule to every commit between two
   versions that names a transition with the rule, on `save` too.
2. Undeclared state (FORMS-A-3): done. `perform`, `complete`, `reopen`, `attach` and `detach` are the passed-on
   `MALFORMED` (`state: not declared by the workflow`); `possible` offers nothing and asks no right.
3. No edit lost with a success (NEW-forms-a-1, FORMS-A-7, FORMS-A-8): done. An edit of the stage's own part is the
   content of the part; `UnusableCounterTest`; design and usage guide on a file sent without an expected blob id.
4. An incomplete answer is no success (FORMS-C-1, C-2, C-3): done. `Deadlines.statuses` is `UNAVAILABLE` from an index
   not known to be current; `VerifyOutput` prints `checked: <n>` and exits `2` for none; `OutputCheck` reports a
   missing data file and a data file, part or fragment that is a link.
5. Unreachable `when` (FORMS-C-5): done. `Definition.of` refuses a `when` that can never hold.
6. Documents (FORMS-C-4, DOCS-1, SEC-C-1): done. Thirteen `*Fixed:* #280` lines.

Every "Done when" is met as written; the evidence is in the body of #280. Sonar at the head: `0` open findings
(confirmed read), quality gate OK, coverage of new code 94.2 %.

## Hypotheses

- The claim of the spec that `SchemaFields` knows which schemas apply in place and for certain: confirmed by reading
  `SchemaFields.java` (the list of in-place keywords, `certain()`), before `reaches` was built on it.
- Asciidoctor safe modes: read at docs.asciidoctor.org on 2026-12-27. `secure` disables includes; no safe mode limits
  a passthrough or sanitises output. The guide therefore advises a sanitiser, not "a renderer without passthroughs".

## Findings

- The numbers 278 and 279 were taken between the first count and the opening of the pull request; the `*Fixed:*`
  lines were corrected to 280 before it opened.
- The review before the pull request found that `distinct-from` reaches one version back only: behind a chain of
  finalized states the rule on a later transition does not see the people behind the first version, and where a
  finalized state is entered on `save` the rule refuses more people than needed. Both are documented under _Limits_.
- CodeRabbit found a `StringIndexOutOfBoundsException` in the new `OutputCheck.units` for a file named
  `document.yaml` or `report.adoc` directly in the collection directory (major). Fixed with a test.
- CodeRabbit found that the new check refused a kind whose `when` has a working alternative in an `any`. Fixed: only
  a `when` that can never hold is refused (`Condition.canHold`), which is also what the spec words.
- Sonar listed five findings on heads whose local builds were clean (S1845, S3358, S7475 twice, S1192); all fixed.

## Decisions taken without asking

- With `[editors]` on a transition out of a finalized state the approver is excluded too (existing meaning of
  `editors`, documented in ADR 0016 and the usage guide).
- `VerifyFourEyes` prints one line per version and transition; saves after the highest version are checked with the
  version that will hold them.
- An undeclared state is the passed-on `MALFORMED`; `perform` there changes from `TRANSITION_REFUSED`.
- Stage part: the last put of the part counts; a delete gives a part without fields.
- `checked: <n>` goes to standard error; the detail of an empty run is `NOT_FOUND collection: ...`.
- A `when` is checked for deadlines as for stages.
- `OutputCheck` also reports a linked narrative fragment (same class as the linked part of the spec).
- Not changed after review, each answered in the pull request: `Attachments` checks the state once before the draft
  (CodeRabbit withdrew the finding); the repeated history reads of `VerifyFourEyes`; the binding of a stage
  operation's save to one draft commit.
- Commit no reviewer saw: `84a9d0a5` (the fix CodeRabbit suggested for `SchemaFields.reaches`, one sentence of the
  usage guide). CodeRabbit reviewed `8eee8a8e` and `ac0c7273`; Sourcery reviewed nothing (monthly limit).
- Process: the fixes of deliverables 1 to 5 were written before their tests were seen failing. The proof is a run of
  the new tests on a worktree at `12ca8979`: 69 run, 26 failed on their assertions, `UnusableCounterTest` 4 of 4
  passed there as the spec expects. Two cases added after the first review were not seen failing
  (`OutputCheckForgedReportTest#fragmentIsALink`, a member below a text in `WhenReachabilityTest`).
- Executor 0.1.2351 at the start equal to the lane; at the end the lane is 0.1.2355 (skew of 4 in the last number).

## Questions asked

Three, before the implementation, each answered with the recommended option: count `distinct-from` from the version
before; save an edit of the stage's own part as the part; exit `2` for a `VerifyOutput` run that checked nothing.

## Residue

- `VerifyFourEyes` reads the history again for every commit between two versions that names a ruled transition:
  quadratic in such saves within one version. Follow-up.
- A save of a stage operation is not bound to the draft commit the operation staged; a later draft write of the same
  author before the save is what is saved. Binding it is a change of `StoreWriter.save` in `git-store`.
- `distinct-from` behind a chain of finalized states, and for a finalized state entered on `save` (see Findings).
- A mistyped `when` pointer still loads over a schema that permits further properties, from the position of a list
  item on, and as a dead alternative of an `any`.
- FORMS-C-4 is closed by documents only; whether a template refuses or escapes a value is not decided.
