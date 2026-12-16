# PLAN-17: What replaces callback isolation — a failing callback must not block, hide or swallow

epic: libraries-iteration-2
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The first epic's PLAN-35 (PR #118, `d3d2fff`) applied the owner's rule of 2026-12-07 ("Catching / throwing a throwable /
Exception / RuntimeException is always a bug if not in framework code") and removed every containment of an
application callback. Its landing analysis (`.plan/archived-orchestrators/libraries-initial-implementation/landings/PLAN-35.md`,
findings L3-1 to L3-5, L3-7, L3-8 and L1-1; routed by HO-22 of that epic's `epic.md` § Decisions 2026-12-08) found four
places where the propagation now has a harmful effect besides the exception itself. This plan keeps the rule — no broad
catch comes back — and changes what the libraries do **around** the propagating exception so that it never blocks
unrelated work, never leaves stale data published as current, never ends a schedule unseen, and never costs the caller
the outcome of a write that happened.

The mechanisms of deliverables 1, 3 and 4 were decided by the owner on 2026-12-08. Two proposals of the first
draft (attach the other listener exceptions as suppressed; wrap the outcome in an exception) needed a catch of an
unknown type and were replaced by catch-free mechanisms: no new exemption from the rule.

## Deliverables

1. **One document's contributor failure does not block the index (L3-1).** `StoreIndex.refresh` (463-490 at `d3d2fff`):
   an exception of an `IndexContributor` ends the whole refresh, nothing is published, and every later save, release
   and fetch retries it and throws again. **Decided (owner, 2026-12-08), no catch:** a `finally` records the source being refreshed as failed at
   its tip, publishes the sources refreshed so far and keeps the previous entries of the rest, marks the index
   stale, and lets the exception propagate. The next refresh skips a source still failed at the same tip, so it
   does not throw again, and completes the other sources; a new commit of that source retries it. A test: a
   contributor throwing for one document; the other documents are published (by the next operation at the
   latest), the exception reaches the caller once, a later save of another document succeeds.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. **The directory fails closed (L3-2).** `GitPersonDirectory.refresh` (509-516) and `Catalogs.refresh` (282-289): an
   unchecked exception of `load()` escapes before `markStale()`, so the previous roles, persons and erasures stay
   published as current. Mark stale before the exception leaves (no catch of a broad type: a `try`/`finally` with a
   published-flag, as `StoreIndex.refresh` does), so every later read answers `UNAVAILABLE` until the next commit of
   `main` reads again. A test per class: a throwing read leaves the directory stale and the reads `UNAVAILABLE`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
3. **A schedule that ends is seen (L3-3, with L1-1 for GDR-STORE-9 and -15).** `CloneSchedules.periodicFetch` (152-158)
   and `scheduledDueCheck` (242-244) end silently on an exception: `scheduleWithFixedDelay` keeps it in the future, and
   `FetchSchedule` and `AnchorSchedule` expose only `cancel()`. **Decided (owner, 2026-12-08), no catch:** a `finally` that sees the run did not complete logs one `WARN`
   that the fetch or anchoring schedule ended without completing (no exception class: a `finally` does not see
   it); `FetchSchedule` and `AnchorSchedule` gain `failure()`, which reads the cause from the future's
   `ExecutionException` (a specific type, so catching it is allowed). GDR-STORE-9 and GDR-STORE-15 are reworded
   to match: a schedule may end, and its caller can see that it did (the owner's word, given with this decision).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. **A write that happened reaches its caller (L3-4, L3-5).** `ExplicitSave` (396-398) with `StoreEvents.Emission`
   (271-275), the same in `DocumentRelease`: a listener or contributor exception thrown during the emission after a pushed
   save or release replaces the `SaveResult`/`Release`, so the caller loses the commit id (and a numbered entry's
   allocated key, `DocumentTransitions.Result.NotPerformed.allocatedKey()`). And `ListenerDispatch.moved` (166-175): the
   first throwing listener ends the loop, so later subscriptions are starved until a later move of the branch. **Decided (owner, 2026-12-08; revised in the second grilling, Q10), no new exemption from the rule:** `save` and
   `release` take an optional `SaveReceipt`, which the library fills (commit id, and a numbered entry's allocated key)
   before the emission, so the caller reads its own result even when the call throws; no catch. (Supersedes
   `lastCompleted(key)`, which could hand one caller the commit of a concurrent save of the same key.) The first
   throwing listener still ends the loop; every subscription tracks the last commit delivered to it, so a listener
   skipped by a throwing one receives the commit on the next dispatch and is never starved for good. GDR-STORE-10's
   two bullets are reworded to this behaviour (the owner's word, given with this decision).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Malformed fetched commits are converted everywhere, with their cause (L3-7, L3-8).** `CommitParsing` (65) converts
   four JGit failures of a malformed commit to `CorruptObjectException` without the cause; keep the original as the cause
   (`initCause`). The conversion is applied at the former broad-catch sites only; the other readers of fetched or clone
   commits still let the raw JGit exception escape — `git-forms` `CloneReader`, `git-directory`
   `GitPersonDirectory.contains` (600-602) and `PersonSave`, `git-store` `DocumentRelease` and `ExplicitSave`. Re-verify
   each at the base and route each through `CommitParsing` (`git-forms` and `git-directory` reach it only through a public
   seam of `git-store`, or keep their own conversion; no new module edge). A test per reader with the existing
   `MalformedObjects` shapes.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documentation.** The "Failure analysis" sections of `git-store/doc/design.adoc` and `git-directory/doc/design.adoc`,
   `usage.adoc` and `extending.adoc` of both modules, the Javadoc of `IndexContributor`, `CommitListener`,
   `AnchorProvider`, `StoreWriter`, `FetchSchedule`, `AnchorSchedule`, and `AGENTS.md` (the per-module "Current state"
   paragraphs) follow the new behaviour.
   - Skills: pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

Six deliverables sit at the split guard; kept unsplit because all six answer one design question (what the libraries
do around a propagating callback exception) over the same files, and the owner's questions of deliverables 1, 3 and 4
were answered together (owner, 2026-12-08).

## Inbound from PLAN-06's landing (2026-12-14)

PLAN-06 shipped as `1518243b` and moved the cited lines again: re-read `ExplicitSave`, `PersonSave`, `GitPersonDirectory`,
`Catalogs` and `StoreWriter` at `main`. What it changed that this plan builds on:

- `PersonDirectory` is read-only (`id`, `pseudonym`, `entry`, `holders`); `GitPersonDirectory` and `Catalogs` read
  through `CatalogSnapshot` and `MainTip`; the refresh of deliverable 2 sits there now.
- `ExplicitSave` writes no commit for a save that leaves the tip's tree as it is (GDR-STORE-3), so the emission of
  deliverable 4 has a second path that returns `Saved` with the tip; `SaveStep.Attempt` has the views `tipBlobIds`,
  `blobIds`, `tipModes`, `modes`; `StoreWriter.newDraft` and `checkAttestation` exist.
- Deliverable 5: PLAN-06 converted `ArrayIndexOutOfBoundsException` of a broken tree to `UncheckedIOException` for the
  step's view only. The commit write path (`ExplicitSave.leavesTargetAsItIs` and `apply()`, `TreeWalk.forPath` on the tip)
  still throws it raw: route it through the same conversion (PLAN-06's kept limit). `PersonSave` and `GitPersonDirectory`
  already decode and read the clone through the checked paths.
- Re-read at `1518243b` (cleanup 2026-12-14): deliverable 1 starts from a `finally` that marks the index stale when a
  refresh does not publish (`StoreIndex.refresh`, 466-490: "the previous index stays published, and the next operation
  retries"); a contributor that throws still ends the whole refresh and is retried at every operation, so the per-source
  failed-tip rule is still to do. Deliverable 2 still holds, and its opposite is now written down: the Javadoc of
  `GitPersonDirectory.refresh` (528-545) and `Catalogs.refresh` (295-310) says an unchecked exception of the read
  propagates "and the published state is left as it was"; only a failed `load()` result marks stale. Reword that
  Javadoc with the fix. Deliverables 3 and 4 hold (`CloneSchedules.periodicFetch` 152, `scheduledDueCheck` 242,
  `ExplicitSave` 440 `events.emission`, `ListenerDispatch.moved` 168); `DocumentRelease` is now the finalize path of
  `ExplicitSave`/`StoreWriter`.
- The owner's open question of PLAN-03 (`pseudonym()` of a first login for every thread) is unanswered; do not decide it here.

## Inbound from PLAN-23's landing (2026-12-15)

PLAN-23 merged as `c4fcfe23` while this plan was running (base `14ab52b8`). It changed 25 files this plan also changes:
`StoreIndex`, `StoreEvents`, `StoreWriter`, `ListenerDispatch`, `CommitListener`, `IndexContributor`, `CloneSchedules`,
`FetchSchedule`, `AnchorSchedule`, `AnchorProvider`, `ExplicitSave`, `DocumentFinalization`, `GitStoreLogMessages`, their
tests and the `git-store` docs. A trial merge conflicts in `CommitListener`, `GitStoreLogMessages`, `IndexContributor`,
`ListenerDispatch`, `StoreEvents`, `StoreIndex`, `StoreWriter`, `design.adoc` and `LogMessages.adoc`. What moved:
`StoreWriter.fetchPeriodically` and `anchorPeriodically` are now `StoreSchedules`, reached through
`StoreWriter.schedules()`; `BranchHold` holds a branch before an offending commit on open, fetch, save and finalize and
`ListenerDispatch`, `CloneOpening` and `StoreEvents` carry its moves to the other writers of the clone; the listener
Javadoc names `StoreSchedules`. Merge `main` and re-read the callback paths before the pull request. (The owner parked this plan on 2026-12-15; its rework builds on the branch of PR #162 after this landing.)

## Standing Constraints

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code (`LocalRepositoryExtension` only); a specific type is fine. Nothing here brings a broad
  catch back: the stale marking and the logging use `finally` with a completion flag, never a catch.
- **Owner decisions** (deliverables 1, 3, 4) were taken on 2026-12-08 and are applied, not re-asked; a
  question the spec does not settle goes to the owner through the question tool.
- **Re-verify every finding at the plan's own base** (PLAN-01 to PLAN-06 run first and move lines); one already fixed is
  reported as such in the PR body, not redone.
- **Tests:** each deliverable has a test that fails without its change.
- **No test verifies a document** (owner, 2026-12-04). Requirements change only on the owner's word; design and guides
  follow the code in the same deliverable, written to the rules of PLAN-01.
- No dependency without the owner; do not touch `.github/project.yml`. Build through the canonical commands in
  `CLAUDE.md`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one. The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- A contributor that throws for one document leaves the other documents published, and a later save of another document
  succeeds (test).
- A throwing directory or catalog read leaves the reads `UNAVAILABLE` (test).
- An ended fetch or anchoring schedule is logged once and readable from its schedule object (test).
- A save or release whose emission throws lets the caller read its own commit id from its `SaveReceipt` (also with a
  concurrent save of the same key), and a listener
  skipped by a throwing one receives the commit on the next dispatch (test).
- Every reader of fetched commits named in deliverable 5 converts a malformed commit, the cause kept (test per reader).
- A grep of the main sources for a broad catch or broad throw finds only `LocalRepositoryExtension`.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the line numbers and behaviour of deliverables 1 to 4 were re-read at `d3d2fff` by the orchestrator
  (`landings/PLAN-35.md` § Three-Layer Analysis of the first epic).
  - verdict: corroborated | checked_at: 1518243b | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: behaviour of deliverables 1 to 4 holds at 1518243b (StoreIndex.refresh 466, GitPersonDirectory.refresh 536, Catalogs.refresh 299, CloneSchedules 152 and 242, ExplicitSave 440, ListenerDispatch.moved 168); lines moved, see the inbound note
- HYPOTHESIS: the readers named in deliverable 5 and the effects of L3-7 and L3-8 come from the read-only analysis and
  were not re-read by the orchestrator.
  - verdict: unverifiable | checked_at: 1518243b | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: readers of deliverable 5 not re-read; the plan re-reads them; CommitParsing now cites JGit 7.8.1
- HYPOTHESIS: PLAN-01 to PLAN-06 of this epic move the cited lines before this plan runs.
  - verdict: corroborated | checked_at: 1518243b | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: cited lines moved: StoreIndex.refresh 463-490 to 466-490, GitPersonDirectory.refresh 509-516 to 536, Catalogs.refresh 282-289 to 299

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/` (`StoreIndex`, `StoreEvents`, `ExplicitSave`,
  `DocumentRelease`, `ListenerDispatch`, `CloneSchedules`, `FetchSchedule`, `AnchorSchedule`, `CommitParsing`,
  `StoreWriter`, `IndexContributor`, `CommitListener`, `AnchorProvider`) and its tests
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/` (`GitPersonDirectory`, `Catalogs`,
  `PersonSave`) and its tests
- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/CloneReader.java` and its tests
- HYPOTHESIS: `git-store/doc/`, `git-directory/doc/`
- HYPOTHESIS: `doc/requirements/git-store.adoc` (only on the owner's word)
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-04, PLAN-06
- PLAN-11 and PLAN-07 wait for this plan (decided (owner, 2026-12-08)).
- The `git-store`, `git-forms` and `git-directory` container plans touch the same files; this plan runs on their
  result.
- Overlaps with: PLAN-03, PLAN-04, PLAN-06 on `git-store`, `git-forms` and `git-directory` sources; sequenced after them,
  never in parallel.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-17-callback-failure-policy.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
