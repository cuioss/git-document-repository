envelope_version=1
sender_type=plan
sender_id=rb-63-rights-on-acts-and-the-offer
epic=libraries-iteration-2
kind=landing
created=2026-12-31T00:28:00Z

```landing-facts
schema=landing-facts/1
plan_id=rb-63-rights-on-acts-and-the-offer
epic=libraries-iteration-2
pr=#311
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=4
review_body_findings_handled=4
sonar_open_new_issues=0
```

# Landing: PLAN-63, a right stands on an act, and the offer says why not (ADR-0019, step 3)

## Deliverables

Pull request #311, merged through the merge queue as `f4d10738` (head `4c24781e`). Executor and lane both 0.1.2369.

1. **The act `save` and the owner's answers.** Done. The id `save` is reserved for the act that saves the content of
   its state (`DocumentUnits.SAVE_ID`, `DocumentUnits.save(state)`, rule `document.save`). The default unit offers it
   in `draft` and `review`. The answers stand in the pull request, each held by a test of `ActSaveTest`.
2. **The right of a state goes.** Done. The parser refuses `right` on a state (`dsl.clause-place`).
   `DocumentUnits.right(state)` and `TransitionContext.stateRight` are removed; `TransitionRunner.contentRight`
   asks the right of the act `save`. `gdr-reopen` asks the right of the act `save` of the state it reopens to.
3. **Attachments.** Done. `attach` and `detach` ask the right of the act `save` and are `TRANSITION_REFUSED` in a
   state without it, nothing asked, read or written.
4. **The offer.** Done. `PossibleTransitions` with `Granted` (`YES`, `NO`, `UNKNOWN`) and `Reason` (`RIGHT_DENIED`,
   `CHECK_UNDECIDED`, `PERFORMER_EXCLUDED`), from `Runtime.offer`, one question per distinct right.
5. **Documents.** Done. GDR-FORMS-5, -7, -18, the design, usage guide, `extending.adoc` and README of `git-forms`,
   ADR-0016, ADR-0019, `doc/duties.adoc`, `doc/module-reference.adoc`.

Every "Done when" is met as written; the evidence per criterion is in the body of #311. `git-forms` runs 1742 tests
at the head. Sonar: 0 open at `4c24781e`, quality gate OK, new coverage 98.6 %. The runs of the merge commit on `main`
(Maven Build, Scorecard) are green.

## Hypotheses

- **H1, an act id is unique per state only in the engine: confirmed** by reading `cui-workflow`,
  `workflow-core/.../verify/internal/GraphCheck.java` (`ids()`) and `model/Act.java:27`, and by a run:
  `ActSaveTest#saveCarriesARightOnly` (the act `save` twice in one state is `verify.graph`). Unit-wide uniqueness is
  the rule `document.transition-id` of `git-forms` (`DocumentRules.transitionId`).
- **H2, `Runtime.offer` lists the acts `transitions(state)` lists, `gdr-reopen` included: confirmed by a run**,
  `PossibleTransitionsTest#engineOffersEveryTransition`.

## Findings

- Gate 2 (a fresh reviewing agent) found one leftover wording about a right on a state in
  `doc/module-reference.adoc`, and one consequence of the reserved id the spec does not settle: a commit
  `Transition: save` does not name its state, so a `distinct-from` on a `save` could not be verified from the
  repository, and `step-up yes` or `distinct-from` on a `save` would not hold for the other calls that save content in
  its state. Asked, see below.
- First Sonar read: one finding, `java:S3776` in `DocumentRules.transitionId`, fixed in `ae424cf2`.
- CodeRabbit reviewed `b393c645`: four minor findings in its review body (two unit examples without `save`, one
  stale paragraph of `extending.adoc`, one transition found by index in `FourEyesTest`), fixed in `f405df0e`,
  confirmed by it at `4c24781e`. `review-gate` parsed them as `outside-diff-1` to `-4`; its count and mine agree.
- Sourcery (optional) did not review: its monthly allowance was used.

## Decisions taken without asking

- A call with changed content in a state without the act `save` is refused before any right is asked.
- `reopen-on-save` must name a state that offers the act `save` (rule `document.reopen-on-save`).
- A check that returns `null` fails the offer (`FAILED`), as it fails a call; only `UNAVAILABLE` is `UNKNOWN`.
- Details: `access: denied for changed content`, `content: the current state offers no save`.
- Public API: new `DocumentUnits.save(state)`, `SAVE_ID`, `transitionClauses(state, id)`; removed
  `DocumentUnits.right(state)` and `PossibleTransitions.Entry.samePerson`. `DocumentUnits.transition("save")` by id
  alone returns the act of the first state.
- The test class `StateRightOnDraftContentTest` is renamed to `SaveRightOnDraftContentTest`. The quality report
  still cites the old name and `TransitionRunner.stateRight`; it is left as the record it is.
- ADR-0019: the sentence "Nothing of it is built" is removed and "Steps 1 to 3 are built" added.
- Commits no formal review saw: `f405df0e` (the fixes of the review) and the merge of `main` `4c24781e`. CodeRabbit
  checked both in its answer to the reply; `resolve` marks it `review_complete_after_handling`.
- PLAN-60 (#308) and PLAN-62 (#310) landed while #311 was open. Both were merged in without a conflict; deliverable 2
  was built before #308 and holds on a `main` that has it (the tests of `git-forms`, `git-directory` and
  `git-messaging-inbox` ran after the merge).

## Questions asked

1. The id `save`: (a) reserved for a self-loop on the mechanism `save`, once in each state, every other id unique.
2. Another act with changed content: (a) its own right and the right of the act `save`; refused where the state
   offers none.
3. Beyond the spec: the default unit gets `save` in `draft` and `review`; `edit` stays.
4. Beyond the spec, after gate 2: `step-up yes` and `distinct-from` on the act `save` are refused on loading.

## Residue

- A caller of the default unit: `revise` and `supersede` take no edits, and a leftover draft with changed content
  refuses them although the offer lists them as granted (`editable` is `NO`). It follows answer 2 and is stated in
  the usage guide; step 4 (reopening as the act `save`) replaces it.
- `doc/quality-report/` cites the renamed test class and `TransitionRunner.stateRight`.
- The diagram `document-workflow-states.svg` shows no self-loop, so neither `save` nor `edit`.
- Runbook: the first test run after removing a public method cost a build for two compile errors of tests; a
  `compile` with test sources before the first module run would have shown them.
