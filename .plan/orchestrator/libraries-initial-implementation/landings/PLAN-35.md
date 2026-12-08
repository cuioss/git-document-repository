# Landing Analysis: PLAN-35 — Exception handling: analyse what can go wrong, catch the specific exception, remove every broad catch

epic: libraries-initial-implementation
workstream: WS-07
pr: #118 (merged through the merge queue as `d3d2fff`, 2026-12-08T09:13:04Z; head `b9b622c`)

> Landing record for one shipped plan, written by `analyze` on 2026-12-08 from the inbox message
> `plan-35-exception-handling-001.md`, corroborated against the merge commit, PR #118 and the merged code.

## Deliverable Fidelity vs Spec

Measured against the spec as narrowed by the owner's answers of 2026-12-07 (epic.md Decisions § 2026-12-07 handle-open:
only the raw types count; `LocalRepositoryExtension` is framework code; `CloneSchedules` and
`ListenerDispatch`/`StoreEvents` are not).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Rule, inventory, extension-point contracts, requirement wording | shipped-as-specified | `AGENTS.md` Conventions bullet; inventory and changed tests in the PR #118 body; Javadoc of `Attestation`, `SaveStep`, `CommitListener`, `IndexContributor`, `AnchorProvider`, `SigningKeySource`, `Codec`, `CatalogResolver`, `PersonDirectory`, `IdentityVerifier`, `RepositoryOperations`, `WorktreeOperations`; `git-store.adoc` GDR-STORE-10, `general.adoc`, ADR-0009 changed (the PR states owner-approved wording; not visible in git) |
| 2. `git-core`, `git-testing` | shipped-as-specified | `JGitWorktreeOperations` five sites narrowed (229, 253/268, 439, 555, 877); `LocalRepositoryExtension` keeps its three catches with the owner-decision comment; `JGitWorktreeOperationsTest`, `LinkedWorktreesTest`, `FailingIterationFileSystem` |
| 3. `git-store` callbacks and schedules | shipped-modified | isolation removed as specified; added beyond the spec: `CommitParsing` (malformed-commit conversion), `StoreEvents.Emission`, `Observer.invalidate()`, the `ListenerDispatch` re-queue, the `AnchorNotes` NoteMap→TreeWalk rewrite (all operator-decided review fixes per the PR body) |
| 4. `git-store` signing and verification | shipped-as-specified | `SourceSigner`, `CommitSignatures`, `SignatureVerification`, `AnchorVerification` (read-everything-first) with tests |
| 5. `git-forms`, `git-timestamp`, S2143 | shipped-modified | sites narrowed; `DraftStaging`/`DraftRestoreGuard` restore added; `TimeStampTokens` DER pre-check of subjectAltName added; `@SuppressWarnings("java:S2143")` at `TimeStampTokens.java:845` and `:885` (re-read) |
| 6. `git-directory` | shipped-as-specified | `Catalogs`, `GitPersonDirectory` (`AttachRollback`), `CatalogSnapshot` |

Done-when: CI green on the PR (merged through the queue); inventory greps clean (re-run by the leaf over 427 files:
only the three `LocalRepositoryExtension` catches; no broad `throw new`; no broad `throws` in main; `java:S1181` 0 hits,
re-read by `git grep` at `d3d2fff`); Failure-analysis sections exist in every module (read in full only for
`git-forms`); pre-commit and Sonar see Routing below.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) — reason: a 106-file landing
  whose correctness lives in exception paths across five modules; the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings — 1; layer 2 findings — 2 (minor), rest not shown by reading; layer 3 **findings — 4
  major, 8 minor**. No blocker.

Re-read by the orchestrator before recording: `StoreIndex.java:463-490` and `:640-650`, `GitPersonDirectory.java:500-516`,
`Catalogs.java:274-289`, `CloneSchedules.java:140-160` and `:235-245`, `FetchSchedule` (only `cancel()` is public),
`ExplicitSave.java:394-398`, `StoreEvents.java:255-278`, `ListenerDispatch.java:166-175`, `TimeStampTokens.java:845,885`.
Every other `checked` point below is the leaf's and is marked (leaf).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The spec removes callback isolation but changes only GDR-STORE-10's wording; GDR-STORE-9 ("must fetch periodically", `git-store.adoc:118-119`) and GDR-STORE-15 (a failing provider must not fail a save, `:187`) are now reinterpreted by the design documents, not by the requirements. GDR-STORE-10 bullet 1 ("must call every registered listener", `:127-128`) contradicts bullet 2 ("the remaining listeners are not called"). | checked (leaf) | refutes | `doc/requirements/git-store.adoc:118-130,187` |

No spec claim label maps to L1-1 (it concerns the requirements the spec left to the owner), so no corpus verdict is persisted; the spec is archived with this landing.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 2 | `JGitWorktreeOperations` 229-877 | `JGitWorktreeOperationsTest`, `LinkedWorktreesTest::failedIterationIsIOException` | none | checked (leaf) |
| 3, 4 | `StoreEvents`, `ListenerDispatch`, `CommitParsing` | `CommitListenerTest` 353-815, `SaveStepTest`, `StoreProvidersTest`, `WritePathSecretsTest`, `SourceSignerTest`, `MalformedObjects` | `CommitParsing`, `Emission`, the `AnchorNotes` TreeWalk rewrite: consequential, named in the PR body as review fixes | checked (leaf) |
| 5, 6 | `DraftStaging`, `TimeStampTokens`, `Catalogs`/`GitPersonDirectory` | `StageOperationsTest`, `Rfc3161VerifyTest`, `CatalogsTest`, `GitPersonDirectoryTest` | `DraftStaging.restore` contains-check changes the ordinary not-saved path too (`DraftStaging.java:178`) | checked (leaf) |
| 1 | requirements, ADR-0009 | — | the owner's wording is stated in the PR body only | not shown by reading |

L2-1 (minor): per-site propagation tests for `AnchorEngine`, `StoreIndex`, `AnchorVerification` were not enumerated.
L2-2 (minor): the Failure-analysis sections of `git-core`, `git-store`, `git-directory`, `git-timestamp`, `git-testing` were not read in full.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `StoreIndex.java:463-490`, `:640-650` (re-read) | one document whose `IndexContributor` throws (e.g. a commit fetched from another writer) | the whole refresh publishes nothing and marks stale; every later save, release and fetch retries the refresh and throws again: one poison document blocks the writer until the document or the contributor changes | major |
| L3-2 | `GitPersonDirectory.java:509-516`, `Catalogs.java:282-289` (re-read) | an unchecked exception of `load()` during a refresh | escapes before `markStale()`; the previous roles, teams, persons and erasures stay published as current: **fail-open** where the old code answered `UNAVAILABLE`. Documented ("the published state is left as it was") but security-relevant for roles and erasure | major |
| L3-3 | `CloneSchedules.java:152-158`, `:242-244`; `FetchSchedule` (re-read) | any exception of a listener, contributor or anchor provider on a periodic run | `scheduleWithFixedDelay` ends the schedule; nothing is logged, and `FetchSchedule`/`AnchorSchedule` expose only `cancel()`, so the caller cannot learn that it ended; tension with GDR-STORE-9 and -15 (L1-1) | major |
| L3-4 | `ExplicitSave.java:396-398`, `StoreEvents.java:271-275` (re-read) | a listener or contributor throws during the emission after a pushed save or release | the exception replaces the `SaveResult`/`Release`: the commit is pushed and the draft gone, but the caller never gets the commit id (nor, for a numbered entry, the allocated key) | major |
| L3-5 | `ListenerDispatch.java:166-175` (re-read) | the first of several listeners throws | later subscriptions are not handed the commit until a later move of the branch, never if none comes: one listener starves the others | minor |
| L3-6 | `StoreProviders.java:313` (leaf) | a `LinkageError` other than `ServiceConfigurationError` while `ServiceLoader` loads a provider | escapes `open` as an `Error` instead of `MALFORMED` | minor |
| L3-7 | `CommitParsing.java:65` (leaf) | any converted malformed-commit exception | `CorruptObjectException` carries no cause; diagnostics lose the original type | minor |
| L3-8 | `git-forms` `CloneReader`, `GitPersonDirectory.contains` 600-602, `PersonSave`, `DocumentRelease`, `ExplicitSave` (leaf) | a malformed fetched commit read outside the converted sites | the raw JGit unchecked exception escapes, now through the listener into the caller of fetch/save | minor |
| L3-9 | `AnchorVerification.java:368` (leaf) | a long notes chain of large proofs | all proofs (each ≤ 16 MiB) held before the first verify; listed advisory | minor |
| L3-10 | `JGitWorktreeOperations.java:514`, `:880` (leaf) | a non-I/O exception in a rollback step, or in `writeLinkedReflogs` | rollback stops part-way (target, branch, reservation left); a commit exists but the caller sees a throw | minor |
| L3-11 | `SchemaValidator.java:95`, `:210` (leaf) | a schema pattern such as `[` compiled at validate time | `PatternSyntaxException` may now escape `DocumentTransitions.perform` raw | minor |
| L3-12 | `AnchorNotes.java:317` (leaf) | a fanned-out notes tree written by `NoteMap` | the own TreeWalk parser has no test against a NoteMap-written fan-out | minor |

**Layer 3 not shown by reading:** L3-6, L3-8, L3-11, L3-12 need a run. **Layer 3 verdict:** findings — 4 major, 8 minor.

Reading confirmed sound (leaf, info): the `ListenerDispatch` re-queue (no double delivery), `StoreEvents.Emission`
suppression and stale-first marking, `worktreeAdd` settled/rollback ordering, `DraftRestoreGuard`, the `AttachRollback`
exits, the DER mask check.

L3-1 to L3-4 are not coding slips: each is the documented consequence of "the store isolates no callback". They are a
design question for the owner — what the library does instead of isolating (e.g. a per-document index failure kept as a
result, fail-closed stale marking in a `finally`, a schedule that reports its end, returning the save before emitting).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md owner rule 2026-12-07 | no broad catch/throw outside framework code | conforms | greps: only `LocalRepositoryExtension` (3, commented) |
| AGENTS.md owner rule | no `java:S1181` suppression | conforms | 0 hits; three `NOSONAR` remain, all `java:S2583` |
| AGENTS.md Conventions | expected outcomes as results, unexpected documented | conforms | specific types only; Javadoc states propagation |
| AGENTS.md Conventions | no dependency; `.github/project.yml` untouched | conforms | no `pom.xml`/`.github` in the diff |
| CLAUDE.md | JGit claims name the version | conforms | JGit 7.8.1 named in `CommitParsing`, `StoreIndex`, `AnchorNotes`, `JGitWorktreeOperations` |
| AGENTS.md Documentation | no unit test reads a document | conforms | no test reads `.adoc` |
| AGENTS.md Conventions | Javadoc on every public type and method | not shown by reading | touched interfaces documented; full coverage not enumerated |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-7 | minor | `CommitParsing.java:65` |
| L3-12 | minor | `AnchorNotes.java:317` |
| L2-1, L2-2 | minor | see Layer 2 |
| CommitParsing/Emission not named in AGENTS.md Current state | info | `AGENTS.md` |

## Metrics and Anomalies

- Tokens: 80,308,989 (landing fact); model `claude-sonnet-5-5`, effort low, executor 0.1.2254.
- Duration: 87,992 s wall (≈ 24.4 h).
- Anomalies: code-review fired 12 times and functional-review 15 times; both closed on operator-override heads
  (`ef530fe`, `8f11857`), against the spec's "stop after the second round" constraint. The landing is `complete: false`
  at the four review/Sonar keys (a producer gap: no finalize step records them).

## Routing and Merge Behavior

- Review: re-read at 2026-12-08 by `runbook_lane review-gate --pr-number 118`: `unresolved_review_threads` 0,
  `review_body_findings_total` 0, `review_body_findings_handled` 0 (landing: `unknown` for all three). `automatic-review`
  recorded 1 comment, refused as structural. CodeRabbit and Sonar second-round fixes operator-decided 2026-12-08.
- CI/merge: green, merged through the merge queue; `branch-cleanup` merge_state merged, cleanup not owed. No collision:
  PLAN-35 ran alone.
- Sonar: `sonar_open_new_issues` **unknown** — the read at the head returned `count_status: undecidable`
  (`head_revision_unavailable`); the lane's `sonar-roundtrip` reported 0 new-code issues, confirmed, without hotspots.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-35 --status shipped`
- [x] row `pr` stamped — `#118`
- [x] row `landing` stamped — `landings/PLAN-35.md`
- [x] row `plan_marshall_plan_id` stamped — `plan-35-exception-handling`
- [x] epic.md: Open Defect "PLAN-28's fourth in-code Sonar suppression" (HO-20) and Watch "PLAN-17's Sonar issue java:S2143" (HO-21) retired; new Open Defect "PLAN-35's layer-3 findings" added, awaiting the operator
- [x] Open Defect for the incomplete landing (four keys `unknown`; review keys re-read, Sonar still unknown)
- [x] inbox message archived, plan pair archived
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

Profile: default (`standards/plan-profiles/default.md`, Handling leftovers). Layer-3 findings are reported to the
operator at once and staged only on the operator's word. This epic closes next, so the follow-ups go to the successor
epic `libraries-iteration-2`:

- L3-1 to L3-4 and L1-1 (the design question of what replaces callback isolation, and the GDR-STORE-9/-10/-15 wording):
  awaiting the operator's word — candidate: a new `git-store` plan in `libraries-iteration-2`, or fold into its
  `git-store` container plan (PLAN-03).
- L3-2: candidate fold into the `git-directory` container plan PLAN-06 of `libraries-iteration-2`.
- L3-5, L3-6, L3-8 to L3-11 and the seven listed advisories: candidates for the per-module container plans
  (PLAN-02 to PLAN-06 of `libraries-iteration-2`) on the operator's word.
- The `git-directory` design `finally` wording, the GDR-STORE-10 missing "must", the restore text of
  `TransitionSave`/`DraftStaging`: documentation plan PLAN-01 of `libraries-iteration-2`.
