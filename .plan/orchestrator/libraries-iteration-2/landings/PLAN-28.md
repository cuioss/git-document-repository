# Landing analysis: PLAN-28, containment of a failing contributor

- Pull request: #218, merged through the merge queue as `8f3aea01` on 2026-12-23 15:30 UTC (head `0e3887d9`, 24 files,
  +1043 / −229, one PR).
- Run: `/land-spec`, Fable 5.2. Landing message `rb-28-index-failure-containment-001` (landing-check: complete except
  `total_tokens`).
- Re-read after the merge: `merge_allowed: true`, 0 unresolved threads; CI `verify` on Java 25 and 27 and `sonar-build` pass.
  The gate counts 0 review-body findings against the run's 1 (known parser gap). Sonar's open count is **not re-verified**;
  the run reports 0.
- CodeRabbit reviewed up to `4ebc27a5`; the final commit `0e3887d9` fixes its finding and was not formally reviewed.
  Sourcery did not review (allowance used up until 2027-01-01).
- Plan profile: `consolidating`.

## Fidelity

`S/` = `git-store/src/main/java/.../store/`, `T/` its tests; lines at `8f3aea01`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | An exception of `reads` is a contributor failure | yes | `S/StoreIndex.java:875,907`; `T/StoreIndexTest.java:1496` |
| 2 | A document that keeps failing keeps no listener from its commits | yes | `S/StoreEvents.java:227,360-399`, `S/StoreIndex.java:288,919,932`; `T/CommitListenerTest.java:1609,1663,1723,1786,1844,2039` |
| 3 | Documents and Javadoc state the retry | partly | F1: `git-store/doc/design.adoc:2667-2668` was missed |
| 4 | Finder contract tested on shipped code | yes | `T/PersonQueryTest.java:148`; `design.adoc:2242` |
| 5 | `git-timestamp` tests read a copy | yes | the four classes named in the spec |
| 6 | Trailer tests of `git-store` | yes | `T/AttestationTest.java:177,187`; `design.adoc:1588-1590` |

## Three-layer analysis

One read-only leaf (level 3; one landing, one leaf). By reading: no build, no test run. The orchestrator re-read F1 to F7,
F9, F10 and the code of C1 to C3 in `StoreIndex` and `StoreEvents`; F8, F11 to F13 and the `ListenerDispatch` part of C1
are the leaf's reading. Verdict: layer 1 sound; layer 2 one false sentence left; layer 3 no blocker, no major. The lock
rule of #204 holds (C1), a listener's exception is kept as suppressed as documented (C2), and no input was found where a
document that stays known withholds the listeners again (C3).

- **F1 minor, false document and false claim of the run:** the failure analysis (`design.adoc:2667-2668`) says the next
  refresh skips the document "while its content is unchanged", without the commit and the retry. The phrase wraps over two
  lines, so the run's line grep missed it.
- **F2 info, false document:** `design.adoc:2670` says the moves are queued "in a `finally`"; since this landing it is the
  resource `StoreEvents.Delivery`, as `:2720` says.
- **F3 minor, false document, older than #218:** `design.adoc:1154` lists "a later finalize of another document not
  throwing"; `T/StoreIndexTest.java:1152` asserts that it throws.
- **F6 minor, code and document, root older than #218:** the index is published at commit C with document D at content X
  skipped (older entry kept). C2 changes D to Y, which drops D's record, and another document fails first, so nothing is
  published. C3 restores X. The changes from C to C3 do not name D and D has no record (`S/StoreIndex.java:795-797`), so its
  older entry is published without WARN `GIT_STORE-117` and D is not retried with later commits. `S/StoreIndex.java:324` and
  `design.adoc:1121` call this "the content the index holds".
- **F5 minor:** `usage.adoc:825` does not say that the whole index keeps its last published state while a contributor
  keeps throwing and every operation moves that source (F-1 of the run).
- F4 minor: `known` is kept per source, so one document that fails on its working branch and again on `main` counts as newly
  failing twice. The design states this reading (`design.adoc:1142-1145`); GDR-STORE-10 does not settle it. Accepted.
- F7 info: a contributor that completed in a refresh another document ended stays known; harmless, the listeners are called
  earlier than the Javadoc says (`S/StoreEvents.java:57`).
- F8 info: "until an operation leaves the source where it is" holds for one failing document; k of them need k operations
  (`extending.adoc:319`).
- F9 info: `git-forms/doc/extending.adoc:257` says the exception reaches the caller "once"; the sentence after it names the
  retry.
- F10 info: `S/CommitListener.java:37` says "propagates unchanged"; the suppressed case follows at :45. The Javadoc of
  `Catalogs.refresh` (`git-directory`) does not name it.
- F11 info: no test pins the branch of `settle` for an unread source (`S/StoreIndex.java:934`).
- F12 info: the test double's `find` answers an empty list to every query; no test calls it.
- F13 info: log-record copies in four further threaded test classes, stated by the run.

## Conformance

No broad catch or throw, no new git read, no historical wording, no test reads a document, no dependency, no `.github`
change, no requirement change.

## Run report leads

Confirmed: the lock hypothesis, F-1, F-2, F-3, F-5, deliverables 1, 2, 4, 5, 6. Refuted: "every remaining ... names the commit
and the retry" (F1). Not checked: fail-first runs, coverage, test count, the replies on #204.

## Routing (consolidating)

- PLAN-10 deliverable 5: F1, F2, F3, F5, F6 (first staged plan with room below the cap that claims these files).
- Stay here: F4, F7 to F13, and the run's F-5 (`Observer.moved(List)` of the index is unreachable).
- Owner question from the run (F-1): should an index publish the other documents when a retry throws again? Open Defects.
- Closed by this landing: PLAN-11 R-1, L3-1, L3-2 and the three threads of #204; PLAN-19 L2-2; PLAN-15 L2-2, L3-5; the
  `Rfc3161ObtainTest` watch.
- Run residue for `/land-spec`: (a) `resolve` with an absolute spec path fails from a worktree; (b) `java:S4144` belongs in
  the list of gate 5; (c) a queue wait of 540 s can end behind another pull request; (d) for a state machine the self-review
  asks for the states in which a record can be dropped; from F1: a grep for a phrase must match across line breaks.

## Metrics

Tokens unknown. 24 files, +1043 / −229.
