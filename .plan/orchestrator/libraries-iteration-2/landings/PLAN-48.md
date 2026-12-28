# Landing analysis: PLAN-48, the anchoring reports what it finds, and what it could not do

epic: libraries-iteration-2
workstream: WS-08
pr: #279

- Pull request: #279, merged through the merge queue as `98a600a9` on 2026-12-28 00:10 UTC (head `8bbb5858`, 28 files, +1878 / −171, one PR).
- Run: `/land-spec`, runbook lane `rb-48-anchoring-reports-what-it-finds`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-48-anchoring-reports-what-it-finds-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: on the merge commit `build (25)`, `build (27)`, `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard
  pass. `review-gate` reads 8 body findings as not handled, the known reading after a merge; the run reports all 8 as handled. No review
  thread is open. The lane's Sonar `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A proof without a subject is a finding (STORE-E-1, E-2) | shipped-as-specified | `AnchorVerification.withoutSubject`, `VersionTags.anchored`; `AnchorVerificationTest.WithoutSubject` (five cases, exit `1`) |
| 2 | The proven time is kept (TS-1, STORE-E-3) | shipped-as-specified; a time is in the report only, by the owner's answer | `Report.times()`, `PROVEN_AGAIN`, `FetchedAnchoring`; `ProvenTimes`, `RejectedAgain`, `Fetched`, `Rfc3161AnchoringTest` |
| 3 | A run that verified nothing says so (STORE-E-4, E-18) | shipped; exit `2` by the owner's answer, `1` when such a repository has a finding | `VerifyAnchors.run`; `VerifyAnchorsTest#noSubjectExitsTwo`, `#allSubjectsRemovedExitsOne`, `AnchorVerificationTest.Guards` |
| 4 | A checkpoint that is not made is told (STORE-E-5, E-8, E-9) | shipped-as-specified | `AnchorEngine.checkpoint`, `Checkpoints.due`; five tests in `CheckpointsTest` |
| 5 | The reason of a refusal (STORE-E-6) | shipped-as-specified; an allow-list, which `rfc3161` leaves empty | `AnchorProvider.refusalDetails`, `Anchoring.reason()`; `AnchorEngineTest#declaredDetailIsPassedOn`, `AnchorVerificationTest.Refused`, `WritePathSecretsTest` |
| 6 | Documents | shipped-as-specified | GDR-STORE-15 to 17, design, usage and extension guide, `LogMessages.adoc`, the guide of `git-timestamp`, `AGENTS.md`, ten `*Fixed:*` lines |

Outside the expected surface: nothing. The concept on evidence was expected and needed no change.

## Three-Layer Analysis

Read by the orchestrator: the whole diff of the main sources, the documents and the tests, and the reviews; nothing was run. Verdict:
**no blocker, no major.**

### Layer 1 — Specified

- The hypothesis holds with one correction the run found: while `main` is held, a version above it is not on the `main` of the clone. Both
  the anchoring and the verification now read the versions through `VersionTags.anchored`.

### Layer 2 — Implemented

- Every Done-when is met by a test that can fail. The run switched the fixes off on its branch and saw 27 assertion failures.
- What PLAN-46 gave stays: the limit of the notes, the refusal before a proof is asked for, ordered collections, two proofs held at a time.

### Layer 3 — Correct

- Read as suspicions and found harmless: a failed push of a note or a checkpoint tag sets the local reference back under the transport lock,
  so the next fetch reports nothing; every refusal of a configured `rfc3161` provider is logged by its own module; the documented repair of
  the notes leaves one proof per commit, so it gives no `PROVEN_AGAIN`.

## Minors

- m1 A process that dies between the local write of a note and its push leaves the local notes ahead. The next fetch sets them back and logs
  `GIT_STORE-120`, for which `LogMessages.adoc` says that somebody else changed the remote. It names the same case for a checkpoint tag, not
  for the notes. For the next change of that document.
- m2 A fetch that ends as a failure logs no `GIT_STORE-120` for the references it had moved. Documented; needs the updates beside a failure
  from `fetch` of `git-core`. Goes with NEW-STORE-D-1.
- m3 The fixed text of the unconfigured `rfc3161` instance is not in `refusalDetails()`, so neither the caller nor a log tells that cause.
  Documented. Record only.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Two questions asked, each answered with the recommended option.
- The commits after `0e12b053` had no full external review (rate limit of CodeRabbit, which verified `8bbb5858` in its thread); a fresh agent
  of the run reviewed `4d59a237`. Sourcery reviewed nothing: its allowance is used up until 2027-01-01.

## Routing and Merge Behavior

- One pull request through the merge queue, after #278, #281 and #280, each merged into the branch and built again. No collision.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-48: `shipped`, `pr` = `#279`, `landing` = `landings/PLAN-48.md`; message archived; row and spec archived. PLAN-51 is free to start.

## Follow-Ups

- None with a plan. m1 waits for the next change of `LogMessages.adoc`, m2 for NEW-STORE-D-1.
