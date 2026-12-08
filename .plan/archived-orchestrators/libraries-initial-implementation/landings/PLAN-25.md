# Landing Analysis: PLAN-25 — git-store, the pinned release, the retry and the leftovers of PLAN-13 and PLAN-22

epic: libraries-initial-implementation
workstream: WS-02
pr: #90 (https://github.com/cuioss/git-document-repository/pull/90), merged through the merge queue as `2f6c4c64b8329645910eb53ceca81f85d3cb6733` on 2026-11-30

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-11-30 from the landing message `plan-25-git-store-pinned-release-010` (the plan's inbox
> message), corroborated against git, the PR through the CI abstraction and the merged code. The message is a lead, not a fact; what follows states what was
> checked. The landing message was COMPLETE (`landing-check`: `complete: true`, no missing key).

## Deliverable Fidelity vs Spec

The spec staged two deliverables with sub-items 2(a) to 2(j); the landing reports eight (`deliverables_total=8`, `deliverables_done=8`), the plan's own split of deliverable 2.
All deliverables trace to code and to docs; a test that can fail exists for every behaviour fix except deliverable 1 (see L1-2).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. The pinned release on the tag-only recovery path | shipped-modified | the operator chose option A at outline (keep the `OK` naming the earlier commit with `branchMovedOn=true`); no code change, the decision is locked in by `ReleaseTest` 1517 (the A/B pinned sequence) and 1565 (a pin equal to the merged commit), stated in `git-store.adoc` GDR-STORE-6 and the Javadoc of `DocumentRelease` and `StoreWriter.release`; the refine answer "refuse with `CONFLICT`" was reversed because a pinned retry could never complete the earlier tag |
| 2(a) pause between lost-lease attempts | shipped-as-specified | `LeasePause` (new, package-private), `ExplicitSave` 421-433, `DocumentRelease` 261-277; `ExplicitSaveTest` and `ReleaseTest` `LostLeasePause` against a scripted remote that refuses every push |
| 2(b) local tag after the last lost lease | shipped-as-specified (tag removed) | `DocumentRelease.deleteTag` 832-845, called for every failed push of `main`; `ReleaseTest` 960 `lostLeaseOnEveryAttemptLeavesNoLocalTag`; best effort (L2-1) |
| 2(c) gitlink in a draft | shipped-as-specified | `ExplicitSave.entries` 655-680 and `edits` 803-830; `ExplicitSaveTest` 537 and 568; release side: `DocumentRelease.holdsGitlink` 580-595 and the main-absent branch 470-477 (`ReleaseTest` 1158) |
| 2(d) `expireDrafts(Instant.MAX)` | shipped-as-specified | `DraftExpiry.cutoff` 156-186 (`MALFORMED`, nothing deleted); `DraftExpiryTest` 450 |
| 2(e) `SignatureVerification` memory claim | shipped-as-specified (claim corrected) | Javadoc 70-80 says the walk keeps one `RevCommit` per visited commit; documentation only, no test |
| 2(f) debug records name the reference | shipped-as-specified | `DocumentRelease`, `ExplicitSave`, `DraftReferences` 126-130, `DraftExpiry`, `ListenerDispatch` now name the alias, the outcome or the exception class; `DebugRecordReferencesTest` (486 lines) |
| 2(g) the attempt boundary of `ConcurrentWritersTest` | shipped-as-specified | `lastAllowedAttemptSaves` 255 and `everyAttemptRefusedIsRejected` at `save.max-attempts` 10 |
| 2(h) can CI set `GIT_STORE_REQUIRE_CROSS_CHECKS` | answered as "open" | `git-store.adoc` 1113-1121: no file of the repository sets it, the reusable workflow `v0.46.0` was not readable; `.github/` untouched (L2-3) |
| 2(i) `SaveStep.Attempt.mode` is abstract | shipped-as-specified | `AGENTS.md` 66-81 |
| 2(j) what `StoreClone.close` waits for | shipped-partly | `git-store.adoc` 1212-1220 states it; the Javadoc of `StoreClone.close` and `StoreWriter.close` is not in the diff and does not say that close waits for no save, release, draft write or expiry (L2-2) |

Added-unplanned: a symbolic link in a draft without a merge base is now saved as a symbolic link (the old snapshot fallback dropped it silently), documented at
`git-store.adoc` 327-330 and covered by `ExplicitSaveTest` 594 (`symbolicLinkInDraftWithoutMergeBaseIsSaved`). Five `.plan/project-architecture` files were committed by the finalize
architecture refresh (`_project.json`, `enriched.json` for `git-forms`, `git-store` and `git-timestamp`, and the removal of `git-worktrees/enriched.json`, 132 deletions); no deliverable
explains them and the leaf did not open them. `git-worktrees` is not a module of this repository (`worktrees` is a package of `git-core`), so the removal is plausible; the stubs for the
three aspect modules are the empty-`skills_by_profile` watch already open. Two files named in the spec's surface are not touched: `git-store/doc/LogMessages.adoc` (no log message added).

## Three-Layer Analysis

The landing was read on three layers by one read-only `execution-context-level-3` leaf on the `orchestrator.analyze` surface (resolved level `level-3`, source `plan.effort`), with its own
context. The reading is **by reading, no build, no test run, no write**. The orchestrator re-read the points marked **re-read** at their `file:line` in `2f6c4c6` (the leaf's line
numbers are those of that tree; where they differ by one or two, the re-read lines are given); every other point is the leaf's report, recorded as a lead.

- **Dispatch:** one read-only leaf per landing — reason: 25 changed files (1,849 insertions) in the release and save path of the store, with a compare-and-swap and tag lifecycle, is the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (two minors, one info); layer 2 findings (four minors, one open answer); layer 3 findings — **no blocker, no major**, one defect (minor) and three minors / not shown by reading.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The spec premise of deliverable 1 holds at `1c4d3e7`: the recovery path is taken before the pin is consulted, the pin is compared only in `checkedAndWritten` | checked | confirms | **re-read** `DocumentRelease.java` 296-340: `mergedRelease` goes to `tagAndPush` (308-310) before `checkedAndWritten`, whose pin check is 329-336 |
| L1-2 | The Done-when "every behaviour fix of deliverables 1 and 2 has a test that fails at `c22700a`" cannot hold for deliverable 1: option A keeps the code path unchanged, so the pinned-sequence test passes at the old head too; it locks a decision in and is not a fail-first fix test | checked | refutes | **re-read** `ReleaseTest` 1517-1523 and 1565; the recovery code (`DocumentRelease` 305-314) is not in the diff |
| L1-3 | Spec premise 2(j) is partly stale: the Javadoc of `StoreClone.close` (117-136) and `StoreWriter.close` (595-608) already stated the refusal inside a callback and that close does not wait for the event delivery; the open gap was only that close waits for no save, release, draft write or expiry | checked | refutes | **re-read** `StoreClone.java` 117-136 and `StoreWriter.java` 595-608 |
| L1-4 | The spec's "Done-when" Sonar clause (open new-code issues plus hotspots, a failed read is `unknown`) against the lane's `sonar_open_new_issues=0` | not_shown_by_reading | none | the Sonar read for PR 90 is undecidable at this analysis (see Routing) |

**Layer 1 verdict:** findings — 2 minors (L1-2, L1-3), 1 info (L1-1). The spec is of a shipped plan; its three claims (OBSERVED recovery path, `git-forms` reads `branchMovedOn`, stale lock retried
without a pause) stand as settled at cleanup (`corroborated`, `contradicted` with rescope, `corroborated` at `1c4d3e7`); no verdict is persisted from this layer (they are of a launched plan,
frozen, and a shipped plan's spec is archived).

### Layer 2 — Implemented

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L2-1 | 2(b) is best effort: when the tag delete fails the tag stays until the next pruning fetch and `StoreIndex.snapshot` resolves it. `git-store.adoc` 556-563 says so; the GDR-STORE-6 *Rejected* bullet (593-597) states without the caveat "the clone holds no tag of that version". The release commit itself stays resolvable by its commit id until GC, so the "commit never released" half of the spec premise is not removed | checked, refutes | **re-read** `DocumentRelease.java` 828-846 (a failed delete is logged at debug level only) and `git-store.adoc` 556-563 against 593-597 |
| L2-2 | 2(j) is done in the specification (`git-store.adoc` 1212-1220) and not in the Javadoc of `StoreClone.close` / `StoreWriter.close`, which the spec also named | checked, refutes | **re-read** `StoreClone.java` 117-136, `StoreWriter.java` 595-608 against `git-store.adoc` 1212-1220 |
| L2-3 | 2(h) is answered "open": no file of the repository sets the variable and the reusable workflow was not readable, so a green CI does not prove the cross-checks ran | checked, none | **re-read** `git-store.adoc` 1113-1121 |
| L2-4 | A stale comment: the Javadoc of `StoreConfiguration` (266-270) says the draft expiry "never throws", which holds only for an epoch-relative `now`; `DraftExpiry.cutoff` now catches the extreme case | checked, refutes | **re-read** `StoreConfiguration.java` 264-271 against `DraftExpiry.java` 156-186 |
| L2-5 | No test pins a gitlink in the changed-since-applied path of `ExplicitSave.changes` or with a `SaveStep` present; by reading both reach `edits()` before the step, so the behaviour holds | checked, none | `ExplicitSaveTest` 537 and 568 cover the merge-base and the no-merge-base paths only (**re-read**) |
| L2-6 | 2(a) to 2(d), 2(f), 2(g) trace to code and to a test that, by reading, fails at `c22700a` (no pause seam, tag kept, gitlink `FAILED`, `DateTimeException`, the untested boundary); 2(e) is documentation only | checked, confirms | **re-read** `ExplicitSave.java` 421-433, `LeasePause.java` 40-106, `DocumentRelease.java` 828-846 and 470-477, `DraftExpiry.java` 156-186, `ConcurrentWritersTest.java` 255; not run |

**Layer 2 verdict:** four minors (L2-1 to L2-4), one test gap (L2-5), one open answer (2(h)); the eight deliverables trace to code and docs. The five `.plan/project-architecture` files are
unexplained by any deliverable and unopened (see above).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `DocumentRelease.java` 308-310 (the recovery call) with `movedOn` 726-735 | release of B incomplete (version 1 merged onto `main` without its tag), then another writer saves C on the working branch, then a retry pinned to B | the recovery path computes `branchMovedOn` from the fetched tip (`!merged.equals(source)`, where `source` is the tip, not the pin): the earlier release already holds B, the tip is C, so `branchMovedOn` is true; `git-forms` `TransitionSave` (159) then returns `SAVED_NOT_RELEASED` for a state that is released, and the retry pinned to B ends `CONFLICT` in `checkedAndWritten` (332, B is not the tip) although version 1 holds B. Spec and docs describe only the unmoved case. **Re-read:** `movedOn` and the call site as quoted; the git-forms line is the leaf's | minor |
| L3-2 | `ExplicitSave.java` 428 (and `DocumentRelease` 261-277) with `RepositoryGuard.maintenance` | a stale remote lock on one document, then a pending `expireDrafts` (the exclusive side of the maintenance lock) | the pause sleeps up to 94.26 s in total while the shared side of the maintenance lock and, for a save, the draft lock stay held; by the usual JDK behaviour of a non-fair `ReentrantReadWriteLock` a queued writer holds back new readers, so every other save, release and draft write of the clone then queues behind the sleeping retry; documented as "stay held" without this effect; the JDK queueing behaviour is not shown by reading | minor |
| L3-3 | `LeasePause.java` 64-74, `StoreClone.close` | `close()` while a retry sleeps | `close` takes no maintenance lock, so a pause of up to 1 s per attempt can end on a released repository; the effect on a closed repository is not shown by reading | minor, not shown |
| L3-4 | `ExplicitSave.java` 660, `DocumentRelease.java` 581, `git-store.adoc` 327-330, `ExplicitSaveTest` `addGitlink` | n/a | the new JGit claims name 7.8.0 while `pom.xml` 46 resolves 7.8.1.202611041320-r (the comment at 42 still says 7.8.0); CLAUDE.md asks the version checked to be named; the behaviour is unlikely to differ | minor (rule) |

Points the leaf checked and the orchestrator **re-read**: `LeasePause` bounds (20 ms, cap 1000 ms, shift capped at 16 so no overflow, jitter between half the bound and the bound, 99 pauses sum 94,260 ms), the pause
after the transport lock and never after the last attempt, `deleteTag` (expected old id, forced, no reflog, failure logged), the gitlink walk in `holdsGitlink` and `entries`, the `DraftExpiry` cutoff, the
specification text of the push order and of `close`. Points recorded as the leaf's report only: the `git-forms` consumer line 159, the debug-record sweep of every other `git-store/src/main` record, the
test counts.

**Layer 3 not shown by reading:** the queueing effect of L3-2, the effect of L3-3 on a closed repository, and that the new tests fail at `c22700a` (no run is allowed).

**Layer 3 verdict:** findings — 1 minor defect (L3-1), 2 minors (L3-2, L3-4), 1 not shown (L3-3). L3-1 is reported to the operator in this turn and is not fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` | expected outcomes are results, not exceptions (GDR-GEN-3) | conforms | `edits` returns `MALFORMED`; `DraftExpiry.cutoff` catches `DateTimeException` and `ArithmeticException`; `LeasePause.maximumDelayMillis` throws only for a programmer error on a package-private seam |
| `AGENTS.md` | JSpecify `@NullMarked` / `@Nullable` | conforms | no new nullable public surface |
| `AGENTS.md` | `CuiLogger` with a `LogRecord` holder, catalogue (GDR-GEN-4) | conforms | only DEBUG records changed or added |
| `AGENTS.md` | Javadoc on every public type and method | conforms | no new public type; the package-private `LeasePause` and the new `open` overloads carry Javadoc |
| `AGENTS.md` | no dependency without the owner's approval | conforms | the diff touches no `pom.xml` |
| GDR-NFR-3 | no reference, subject or person name in a log message | conforms | the debug records name the alias, the outcome or the class; the `WARN RELEASE_NOT_COMPLETED` record still carries the source reference (`DocumentRelease` 886), unchanged and catalogued |
| `CLAUDE.md` | verify JGit claims against the version named | **deviates** | L3-4: 7.8.0 named, 7.8.1 resolved |
| spec | no public signature change of `StoreWriter.release`; `git-core`, `git-forms`, `.github/` untouched | conforms | only the Javadoc of `release` changed; the two new `open` overloads are package-private |
| spec | every behaviour fix has a test that fails at `c22700a` | not_shown_by_reading | holds by reading for 2(a) to 2(d), 2(g); not for deliverable 1 (L1-2) |

## Metrics and Anomalies

- Tokens: 18,729,055 (the landing's measured total; the lane's retrospective reports 4.0M over five measured phases against an error anchor of 2.0M for the bucket, finalize 41%).
- Duration: 16,121 s (about 4.5 hours of wall time).
- Anomalies: one loop-back for three review-bot findings (two real gitlink gaps, one overstated guarantee) re-fired every head-bound gate (simplify four times); a leaf's 240 s review-bot wait was
  backgrounded by the host and handed back to the main context; `Grep` was denied to the leaves; one argparse rejection (`get-deliverable --number`). The nine candidate lessons are filed
  (see `lessons-moved.md` § "Drain of 2026-11-30 (PLAN-25)", messages 142 to 150).
- The landing's own residue: four advisory code-review notes left open (the `DebugRecordReferencesTest` Javadoc overstates coverage; the GDR-STORE-3 save table lacks the interrupted-pause `REJECTED` row;
  the 94.26 s bound is hard-coded in the `StoreWriter` Javadoc; GDR-STORE-14 copies the CI workflow pin and a dated note); the PR body says 2574 tests, the final head ran 2577.

## Routing and Merge Behavior

- Review: CodeRabbit (three inline findings, replied to and resolved; its included review allowance was used up, so the final head was not re-reviewed by it), Sourcery refused on diff budget. **Re-read at
  2026-11-30T21:31Z:** `runbook_lane review-gate --pr-number 90` reports `unresolved_review_threads: 0` (the landing's `0` stands) and `review_body_findings_total: 3` (the landing reports 2);
  `review_body_findings_handled: 0` is not re-verified (the dispositions live in the run's progress file, which this analysis did not read). Every provider record on the pull request
  (the latest `created_at` 2026-11-30T20:13:26Z) is earlier than the merge commit (2026-11-30T20:50:47Z), so the difference 3 against 2 is not explained by a later record and is classified
  **undecidable** under the review-number rule, never a contradiction: the three CodeRabbit inline comments are the three findings, two of which the landing counts as real and one (the specification
  overstatement 9c81cc) it fixed as documentation.
- CI/merge: merged through the merge queue as `2f6c4c6` (PR state `merged`).
- Sonar: the landing reports `sonar_open_new_issues=0`. **Re-read:** `read_open_issues` for PR 90 returns `count_status: undecidable` (`head_revision_unavailable`, analysis revision
  `5e727a08eefbc79d0c9c56f42052e00def889d3b`), so a measured zero is neither confirmed nor contradicted on a merged PR.
- Collision: PLAN-25 ran with PLAN-29 and PLAN-24 on `AGENTS.md` and `general.adoc` (accepted by the operator at the emit). PLAN-25 merged first; PLAN-29 and PLAN-24 are still running and will
  rebase onto `2f6c4c6`, where `AGENTS.md` and `general.adoc` changed (13 and 5 lines); no collision is known yet.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-25 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-25 --field pr --value 90`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-25 --field landing --value landings/PLAN-25.md`
- [x] row `plan_marshall_plan_id` stamped — `plan-25-git-store-pinned-release`
- [x] epic.md narrative reconciled (Queue annotations, Open Defects, Watches)
- [x] the 9 candidate lessons of the plan disposed of (see `lessons-moved.md` § "Drain of 2026-11-30 (PLAN-25)")
- [x] resume anchor updated; `queue-view.md` regenerated; the pair archived (`archive-plan`) after the message was consumed

## Follow-Ups

- **L3-1** (`branchMovedOn` from the tip, not the pin) is a `git-store` defect in a recovery path that `git-forms` relies on. No staged plan fits: PLAN-29 and PLAN-24 are running and frozen and
  neither is a `git-store` plan. Under the standing rule it becomes a staged plan only on the operator's word; reported to the operator in this turn.
- **L3-2** (the pause holds the maintenance and draft locks), **L3-3** (close during a sleeping retry) and **L2-5** (no test for the changed-since-applied gitlink path) belong with L3-1 in a
  `git-store` container plan (held back), staged only on the operator's word.
- **L2-1**, **L2-2**, **L2-4** and **L3-4** are documentation and Javadoc corrections in `git-store` and the JGit version note; they belong to the same container plan.
- The five unexplained `.plan/project-architecture` files and the empty `skills_by_profile` of `git-store`, `git-forms` and `git-timestamp` stay the open watch (recurrence recorded).
- 2(h) stays open: whether the reusable build workflow can set `GIT_STORE_REQUIRE_CROSS_CHECKS` is the operator's to answer; `.github/` is the owner's.
