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

The mechanism is open where the deliverables say so: each such point is put to the owner once, through the question
tool, with the plan's proposal; the proposals below are the orchestrator's.

## Deliverables

1. **One document's contributor failure does not block the index (L3-1).** `StoreIndex.refresh` (463-490 at `d3d2fff`):
   an exception of an `IndexContributor` ends the whole refresh, nothing is published, and every later save, release
   and fetch retries it and throws again. Owner question, proposal: the exception still propagates to the caller of the
   operation that ran the refresh, but the refresh first publishes every other source and keeps the failing document's
   previous entry (or leaves a new one out), marking the index stale — the per-source rule the refresh already applies to
   an `IOException`. The next operation then does not re-throw for a source whose tip did not move. A test: a contributor
   throwing for one document; the other documents are published, the exception reaches the caller once, a later save of
   another document succeeds.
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
   `FetchSchedule` and `AnchorSchedule` expose only `cancel()`. Owner question, proposal: the schedule logs its end once
   (a `WARN`/`ERROR` with the exception's class, never a value) through a `finally` that sees the run did not complete,
   and `FetchSchedule`/`AnchorSchedule` gain a read of whether the schedule ended and with which exception. The wording of
   GDR-STORE-9 ("must fetch periodically") and GDR-STORE-15 (a failing provider must not fail a save) is put to the owner
   with the proposed text matching the new behaviour — a requirement changes only on the owner's word.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. **A write that happened reaches its caller (L3-4, L3-5).** `ExplicitSave` (396-398) with `StoreEvents.Emission`
   (271-275), the same in `DocumentRelease`: a listener or contributor exception thrown during the emission after a pushed
   save or release replaces the `SaveResult`/`Release`, so the caller loses the commit id (and a numbered entry's
   allocated key, `DocumentTransitions.Result.NotPerformed.allocatedKey()`). And `ListenerDispatch.moved` (166-175): the
   first throwing listener ends the loop, so later subscriptions are starved until a later move of the branch. Owner
   question, proposal: every listener of a commit is called; the first exception propagates afterwards with the others
   suppressed onto it; and the exception carries the outcome of the completed write (a specific exception type of
   `git-store` holding the `SaveResult`/`Release`, documented in `@throws`), so a caller can learn the commit id.
   GDR-STORE-10's two bullets (127-130: "must call every registered listener" against "the remaining listeners are not
   called", and the bullet without a "must") are made consistent, on the owner's word.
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
are best answered together.

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code (`LocalRepositoryExtension` only); a specific type is fine. Nothing here brings a broad
  catch back: the stale marking and the logging use `finally` with a completion flag, never a catch.
- **Owner questions** (deliverables 1, 3, 4) are asked once, at refine, through the question tool, with the proposals
  above; the plan does not decide them.
- **Re-verify every finding at the plan's own base** (PLAN-01 to PLAN-06 run first and move lines); one already fixed is
  reported as such in the PR body, not redone.
- **Tests:** each deliverable has a test that fails without its change.
- **No test verifies a document** (owner, 2026-12-04). Requirements change only on the owner's word; design and guides
  follow the code in the same deliverable, written to the rules of PLAN-01.
- No dependency without the owner; do not touch `.github/project.yml`. Build through the canonical commands in
  `CLAUDE.md`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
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
- A save or release whose emission throws lets the caller read the commit id, and every listener of the commit is
  called (test).
- Every reader of fetched commits named in deliverable 5 converts a malformed commit, the cause kept (test per reader).
- A grep of the main sources for a broad catch or broad throw finds only `LocalRepositoryExtension`.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the line numbers and behaviour of deliverables 1 to 4 were re-read at `d3d2fff` by the orchestrator
  (`landings/PLAN-35.md` § Three-Layer Analysis of the first epic).
- HYPOTHESIS: the readers named in deliverable 5 and the effects of L3-7 and L3-8 come from the read-only analysis and
  were not re-read by the orchestrator.
- HYPOTHESIS: PLAN-01 to PLAN-06 of this epic move the cited lines before this plan runs.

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

- Depends on: PLAN-04, PLAN-06 (the `git-store`, `git-forms` and `git-directory` container plans touch the same files;
  this plan runs on their result).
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
