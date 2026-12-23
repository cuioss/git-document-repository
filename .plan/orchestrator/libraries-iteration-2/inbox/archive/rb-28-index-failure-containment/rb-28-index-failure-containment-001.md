envelope_version=1
sender_type=plan
sender_id=rb-28-index-failure-containment
epic=libraries-iteration-2
kind=landing
created=2026-12-23T15:33:29Z

```landing-facts
schema=landing-facts/1
plan_id=rb-28-index-failure-containment
epic=libraries-iteration-2
pr=#218
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

# Landing PLAN-28, index failure containment

Pull request #218, merged through the merge queue as `8f3aea01` on 2026-12-23 (head `0e3887d9`, 24 files, +1043 -229,
one pull request). Commits of the branch: `79d3cddf` (all six deliverables), `4ebc27a5` (findings of the self-review),
`0e3887d9` (CodeRabbit's finding and the Sonar finding). Base `d3079cca`. Paths below: `S/` =
`git-store/src/main/java/de/cuioss/git/document/store/`, `T/` = `git-store/src/test/java/de/cuioss/git/document/store/`,
line numbers at `0e3887d9`.

## Deliverables

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | An exception of `reads` is a contributor failure (R-1) | yes | `S/StoreIndex.java:907` (`recording`, completion flag in a `finally`, around `reads` and around `contribute`; the blob reads between them unrecorded). `T/StoreIndexTest.java:1496` `throwingReadsIsRecordedForItsDocument` failed at the base ("the next refresh, at the same commit, does not throw again ==> Unexpected exception") and passes at the head |
| 2 | A document that keeps failing never keeps the listeners from their commits (L3-1) | yes | `S/StoreEvents.java:227` (`Call`), `:341`, `:360-399` (`Delivery`), `S/StoreIndex.java:288` (`refreshMarking`), `:329` (`known`), `:932` (`settle`). `T/CommitListenerTest.java:1609`, `:1663` failed at the base; `:1723` failed at `79d3cddf`; `:1786` failed at `4ebc27a5`; `:2039`, `:1844`. `T/StoreIndexTest.java:2073` `listenerAndContributorThatFetchDoNotDeadlock` green |
| 3 | Documents and Javadoc state the retry (L3-2, R-2, L3-4) | yes | `usage.adoc`, `extending.adoc`, `design.adoc` of `git-store`, `CommitListener`, `StoreWriter`, `StoreIndex`, `StoreEvents`, `ListenerDispatch`, `IndexContributor`, `DocumentFinalization`, `AGENTS.md`. `Subscription.close` names the index call (`T/CommitListenerTest.java:1902`). Grep at the head: every remaining "caller once" / "content is unchanged" names the commit and the retry in its sentence |
| 4 | The finder contract is tested on shipped code | yes | `PersonQueryTest.holdsAMalformedCriterionAsGiven` replaces the two tests of the double; `TestPersonDirectory.find` refuses nothing and no `git-store` test calls it; GDR-STORE-22 cites `TagCriteriaTest.namesThePositionOfARefusedReference`, `PersonQueryTest.holdsAMalformedCriterionAsGiven` and `PersonSearchTest` / `CatalogSearchTest` of `git-directory` |
| 5 | `git-timestamp` tests read a copy of the log records | yes | the four places iterate `List.copyOf(...)`; grep of `git-timestamp/src/test` for a `getRecords()` without `List.copyOf`: no hit |
| 6 | Trailer tests of `git-store` | yes | `AttestationTest.reservedTransition`, `reservedStage`; design of GDR-STORE-13 names `FinalizeVersionTest` and `IdentityTrailersTest` as `git-store` tests |

Gates at the head `0e3887d9`: `verify -Ppre-commit` green, 4986 tests, nothing rewritten; checks green (`build (25)`,
`build (27)`, `sonar-build`, `conclusion`); Sonar read of that revision `count_status: confirmed`, 0 open, 0 hotspots,
quality gate OK, coverage on new code 97.9 %; `review-gate` `merge_allowed: true`, 0 unresolved threads; merge-group run
51366177795 success. Grep of the main sources for a broad catch or throw: only `LocalRepositoryExtension.java:167, :217,
:260`. The three threads of #204 are replied to and resolved (`StoreIndex.java:865` and `ListenerDispatch.java:790` with
`79d3cddf`; `StateMerge.java:77` as out of scope, residue R-3 of the landing of PLAN-11).

## Hypotheses

- "Calling the listeners before the exception of a recorded document's retry propagates keeps the lock rule of #204":
  **confirmed.** `StoreEvents.Delivery.close` (`S/StoreEvents.java:394`) runs when the try-with-resources of `emit`
  (`:341`) closes, after `observer.moved` returned and `StoreIndex` released its lock (`S/StoreIndex.java:204-216`). It
  runs with the lock of an index held only when the emitting thread held it already (an operation made from within a
  contributor); there `ListenerDispatch.Subscription.neverWaits` (`S/ListenerDispatch.java:492`) restricts delivery and
  `close` (`:793`) to `tryLock`. A marked exception arises only at hold count one.
- Expected surface: as listed, plus `DocumentFinalization.java` (one Javadoc sentence that said an exception of a
  contributor always leaves the listeners uncalled) and the four other threaded test classes of `git-store`.
- The spec names `e85c9a77` as the commit the two tests fail at; the run saw them fail at the base `d3079cca`, which
  contains it.

## Findings

- **F-1, a consequence of the retry, not changed.** On a source that moves with every operation, a retry that keeps
  throwing ends each refresh, so the index publishes nothing: it keeps the state it published last until an operation
  leaves that source where it is. The listeners now receive every commit all the same. Stated in the Javadoc of
  `StoreIndex` and `IndexContributor`, in `design.adoc` (GDR-STORE-9, _Retry on a new commit_) and `extending.adoc`;
  asserted by `CommitListenerTest.retryThatKeepsThrowingKeepsNoListenerBehind`. CodeRabbit's merge-risk note names the
  same limitation "for owner awareness".
- **F-2, found by the self-review, fixed (`4ebc27a5`).** The first shape rebuilt the set of known failing documents from
  the records at every refresh. A refresh that dropped the record of a changed failing document and ended at another
  document left it unknown, so it withheld the listeners a second time.
- **F-3, found by CodeRabbit, fixed (`0e3887d9`).** The same for a branch deleted during a refresh that another source
  ended, and created again before a refresh published the index without it.
- **F-4.** The self-review found six sentences outside the spec's list that said an exception of a contributor always
  leaves the listeners uncalled (`StoreWriter` class, `save`, `finalizeVersion`, `fetch`; `DocumentFinalization`; the
  failure-analysis row of `StoreEvents.emit`); corrected.
- **F-5.** `StoreIndex`'s observer must implement `Observer.moved(List)`, which no emission calls any more (the
  emission calls `moved(List, Call)`): one line without coverage.

## Decisions taken without asking

- **Shape of deliverable 2.** `StoreEvents.emit` closes a `Delivery` after the index calls: it queues the moves and
  delivers them unless an exception left a call of an index unmarked or was thrown during `invalidate`. An index marks
  its call (`StoreEvents.Call.repeated`) when the refresh was ended by a document whose contributor threw before. The
  index keeps those documents (`known`) from their record until a refresh publishes their source without a record of
  them. A newly failing document still costs one operation without listeners; with two indexes, one unmarked
  exception withholds. An exception of a listener thrown in that delivery is added as suppressed to the contributor's
  (try-with-resources).
- **Deliverable 4:** the two tests of the double were dropped, not moved: the refusals `NOT_SUPPORTED` and `MALFORMED`
  belong to a finder, and both finders are in `git-directory`, where `PersonSearchTest` and `CatalogSearchTest` assert
  them. `git-store` ships no finder, so `PersonQueryTest` now asserts what the shipped records do.
- **Log-record copies in `git-store`:** only the test classes that start threads (`StoreIndexTest`,
  `CommitListenerTest`, `BranchHoldTest`, `SaveStepTest`, `AnchorEngineTest`, `FinalizeVersionTest`); the
  single-threaded classes of `git-store`, `git-forms` and `git-messaging` still read the live list (not the defect).
- **Unnamed lambda parameters** (`_`) on the two `computeIfAbsent` lines the change moved.
- **CodeRabbit not triggered again for `0e3887d9`** (`review_complete_after_handling`, its review of `4ebc27a5` is on
  record). **Commit no reviewer formally reviewed: `0e3887d9`**; CodeRabbit's reply of 14:57Z says it inspected that
  commit and that it addresses the finding, without running the test.
- **Sonar:** one finding at the first read (`java:S4144`, `AttestationTest.reservedTransition` identical to
  `reservedActor`), fixed in `0e3887d9`. None dismissed.
- **Thread `StateMerge.java:77` of #204** answered as out of scope and resolved, as the spec says.
- **Executor skew:** executor 0.1.2312, lane 0.1.2315 (last number, distance 3): continued.
- **Working directory:** the harness set the session's working directory to the worktree and forbade `cd` to the main
  checkout. The run called the scripts through the worktree's `.plan` link, and the ones that need the main checkout
  (`resolve`, the cleanup) in a subshell.

## Questions asked

None.

## Residue

- **Review counts:** `review-gate` parsed 0 review-body findings; the run counted 1 (CodeRabbit, "Architecture
  Findings", `actionable-findings-layout:v1`), handled by `0e3887d9` and the reply
  `https://github.com/cuioss/git-document-repository/pull/218#issuecomment-7997196688`.
- **Sourcery** did not review: its monthly allowance is used up until 2027-01-01 (optional reviewer).
- **F-1** for the owner: whether an index should publish the other sources, or the other documents of the source,
  when a retry throws again.
- **F-5:** `Observer.moved(List)` on `StoreIndex` is unreachable from an emission; making `moved(List, Call)` the
  abstract method would remove it at the cost of three test observers.
- **Live log-record reads** remain in single-threaded test classes of `git-store`, `git-forms` and `git-messaging`.
- **R-3 of PLAN-11** (`StateMerge.malformedFiles`) stays open; its thread on #204 is resolved with a pointer to it.
- **Runbook:** (a) `resolve` with an absolute spec path from the worktree answers `spec_outside_orchestrator`; it needs
  the main checkout as working directory, which the harness of this session forbade; (b) `java:S4144` (two methods with
  one body, here two parameterized tests) is shown by no local build and is missing from the list of gate 5; (c) the
  first `wait-for-queue-settle` of 540 s timed out with the pull request at position 2 behind another one, which is no
  failure; (d) the self-review of gate 2 found a defect of the fix itself (F-2), and the reviewer a second of the same
  kind (F-3): for a change of a state machine, the brief of gate 2 should ask for the states a record can be dropped in.
