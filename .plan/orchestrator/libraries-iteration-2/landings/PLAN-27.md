# Landing Analysis: PLAN-27 — JGit 8.0.0 and the Java 25 baseline (the Fable 5.2 trial)

epic: libraries-iteration-2
workstream: WS-02
pr: #184 (`205f1162`) and #186 (`5d8910dc`), both merged through the merge queue

> Landing record for one shipped plan, delivered by the runbook-lane session `rb-27-jgit-8-java-25` (model
> `claude-fable-5-2`, effort `high`, the short runbook `.plan/temp/implement-spec.md`), inbox message
> `rb-27-jgit-8-java-25-001.md` (`landing-check`: `complete: false`, `missing_keys: total_tokens`, which a runbook
> landing writes as `unknown` by design). Analysed 2026-12-22 against `main` at `135acd57`. Plan profile `consolidating`.
> The lane named #186 as its PR, the one that completed the plan; the plan landed in two pull requests.

## Deliverable Fidelity vs Spec

The spec lists five deliverables; the lane reports "5 of 5". Every deliverable shipped. The plan was split into two pull
requests because CodeRabbit refused 149 files (limit 100), as the runbook's rule says: #184 carries the code, the tests
and every document with new text, #186 the 95 files whose change is the version a statement names, plus eight tests the
Sonar coverage condition on new code asked for (the lane says "91 files"; the diff of #186 shows 95 files, 586
insertions, 363 deletions, and the six added test files are in it, which the lane also says).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 Baseline | shipped-modified | JGit `8.0.0.202612020050-r`; the spec's `maven.compiler.release` 25 does not set the target (`cui-parent-pom` reads `maven.compiler-plugin.release`, default 21), so the lane set both to 25 (the owner approved the target). `.github/project.yml` touches `java-versions` and `java-version` only; `release.*` untouched (re-read in the diff). `doc/requirements/general.adoc:45` now says Java 25 and 27 (the second part added after #186). |
| 2 Fetch destination guard | shipped-as-specified, widened | `JGitRepositoryOperations.java:854` `hasHostileDestination` (same rule as JGit 8.0.0 `FetchProcess.isValidFetchDestination`: `refs/` prefix and `Repository.isValidRefName`); also applied to the configured refspecs the fetch will use, and the transport runs on the checked specs (`checkedTransport`, `applyConfig`). `FetchDestinationGuardTest`: 12 hostile shapes, a premise class showing JGit alone writes `refs/../<n>`; the lane says 27 of 31 cases failed without the guard. |
| 3 Reference format `files` | shipped-as-specified | `JGitRepositoryOperations.java:473` requests `FILES` when the common directory has no `config`; `ReferenceFormatTest`, `ReferenceFormatFixtureTest`; `LocalRepositoryExtension` and `HermeticGitConfigurationExtension` follow. |
| 4 Re-proofs | shipped-as-specified, widened | (a) `ReferenceUpdaterTest.fileBackendRefusesBatch`; (b) the commit-graph proof found a defect (a graph answers a damaged commit without reading it; 14 of 15 new cases failed) and the fix is `RepositoryReader.walk` (a `CommitObjectWalk` whose `createCommit` passes position -1), 61 `new RevWalk(` lines replaced in main sources, one left on purpose (`CommitGraphs.java:117`, the fixture); the members that take a walk refuse a foreign walk whose reader has a graph in use (`RepositoryReader.java:456`); (c) `linkHead` (`JGitRepositoryOperations.java:713`); (d) `linkedReflogSanitisedAsJGit`; (e) `MalformedObjectsTest` green. |
| 5 Version citations | shipped-as-specified | `git grep -n "7.8" -- . ':!.plan'` at `main` finds exactly 8 lines, each saying why it names the old version (re-run by the leaf, re-read here: 7 documents and `JGitRepositoryOperations.java:808`); the version comparison is `git-core/doc/design.adoc#jgit-version-comparison`. Whether each restamp is true needs the JGit and OpenJDK sources: not shown by reading. |
| Added, unplanned | see Layer 2 | `RepositoryReader.update`/`delete` public with the conversion (every reference update of the main sources); `InCoreMerger` owns inserter and reader and checks each tree's type (a JGit 8.0.0 `Merger.merge` parses the tips before its `try`); `CommitGraphs` fixture in `git-testing`; 109 `_` renames (Sonar `java:S7467`, `S1481`, `S7466`, `S7475` at source level 25) and eight tests in #186. |

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`
surface), by reading, with no build, no test run and no write. The orchestrator re-read the points it records below at
their lines on `main` at `135acd57` (the list is under Layer 3). What only a run could show is tagged `not shown by
reading`.

- **Dispatch:** one read-only leaf per landing — reason: two pull requests, 125 changed files and +4,574 lines across
  five modules, with a new reader entry point (`RepositoryReader.walk`) that 61 call sites now depend on.
- **Verdict:** layer 1 findings (three infos, two `not shown by reading`); layer 2 findings (two minors, infos); layer 3
  findings (one minor, one `not shown by reading`). No blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The spec premise "`maven.compiler.release` 25 sets the compile target" is false: `cui-parent-pom` 1.7.7 and 1.8.0 read `maven.compiler-plugin.release` (default 21). The lane found it at the first build (class major 65) and set both. | checked | refutes | `pom.xml` (the leaf read the parent POM in `~/.m2`, lines 136 and 187) |
| L1-2 | The spec premise "`cui-java-parent` 1.7.7" is false: the parent was 1.8.0 at #184 and is 2.0.0 now (#187, #188). Three comments of `pom.xml` still say 1.7.7. | checked | refutes | `pom.xml:49`, `:57`, `:64` (re-read) |
| L1-3 | "About 620 lines in about 120 files name JGit 7.8.x" holds: 626 lines in 121 files at `21b102ce`. | checked | confirms | `git grep 7.8` at `21b102ce` (leaf) |
| L1-4 | The search of the Done-when finds only claims that say why they name the old version: 8 lines, each with its reason. | checked | confirms | `git-core/doc/design.adoc:655,2024,2040,2046`; `JGitRepositoryOperations.java:808`; `git-forms/doc/design.adoc:37`; `git-store/doc/design.adoc:36`; `git-testing/doc/design.adoc:16` |
| L1-5 | "No change lets a workaround be removed" and "RevWalk, RefDatabase, ObjectLoader, URIish and RevFilter are identical between the tags" need the JGit sources. | not_shown_by_reading | none | `git-core/doc/design.adoc:2040` |

**Layer 1 verdict:** findings — 3 infos (two refuted premises, both corrected by the lane), 2 not shown by reading. The
claims of the spec's `## Claim Labels` are settled by this landing and the spec is archived in the same pass, so no
`corpus set-verdict` call is made for them.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `pom.xml`, `.github/project.yml`, `doc/requirements/general.adoc:45` | the build itself; `NativeImageMetadataTest` (not shown by reading) | none | checked |
| 2 | `JGitRepositoryOperations.java:854`, `checkedTransport` (`:1598`) | `FetchDestinationGuardTest` (12 shapes, JGit-alone premise, `configuredAfterTheCheck`) | the test misses `refs/` alone, `refs//x`, a trailing dot and a control character (M-2) | checked |
| 3 | `JGitRepositoryOperations.java:473` | `ReferenceFormatTest`, `ReferenceFormatFixtureTest`, both host settings | none | checked |
| 4 | `RepositoryReader.java:422,456`, `InCoreMerger.java:165-211`, `JGitWorktreeOperations` reflog (`:1007-1017`) | `RepositoryReaderCommitGraphTest` (control with a plain walk, then 5 damages with and without retained body), `CommitGraphRefusalTest`, `closesTheMergerWhenItsBaseCannotBeSet` | no ArchUnit or other mechanical rule keeps a bare `new RevWalk(` out of main sources (M-1) | checked |
| 5 | documents | n/a (no document test, by rule) | none | checked |

The lane's claims the diff bears out: 61 `new RevWalk(` lines removed (the lane says 58, a miscount, stated once, nothing
chased); the one bare walk left is the fixture; no `@SuppressWarnings`, no `NOSONAR` and no broad catch in the two
commits (re-run on `git diff 21b102ce 5d8910dc`: no hit); the 109 renames are catch parameters and
try-with-resources variables and change no behaviour (leaf).

**Layer 2 verdict:** findings — 2 minors, infos. Every deliverable traces to code and to a test that can fail.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `git-store/.../BranchHold.java:914` (`refused`) | a fetched merge commit, outside the restricted key's paths, whose tree line names a non-tree object, or any tip JGit 8.0.0 `Merger.merge` cannot parse | `trees` (`newMerger(repository)`) holds its own inserter and reader, never closed on that path: an unclosed `WindowCursor` and `Inflater` per occurrence; no wrong answer. It also lacks the tree-type check `InCoreMerger.requireTree` has. The lane names it a follow-up. | minor |
| L3-2 | `git-store/.../ReferenceUpdates.java:72` | a future caller of `ReferenceUpdates.run` that does not set `setForceUpdate(true)` | `RefUpdate` could reach `isMergedInto` on a malformed ancestor and throw JGit's unchecked failure, which only `RepositoryReader.update`/`delete` convert. Today both callers force (`BranchHold.java:310,564`, `Checkpoints.java:449,470`), so nothing escapes. The conversion is kept twice. | minor |

**Layer 3 not shown by reading:** (i) `JGitWorktreeOperations.commit` (`:904`) resolves `HEAD^{commit}` and runs
`CommitCommand`, which open JGit's own walks; with `core.commitGraph` and a graph file listing HEAD the empty-commit
check might answer from the graph. The class documents that it excludes walks JGit opens inside a command; effect not
traced, graph files are host-written. (ii) Whether `verify` passes on Java 25 and 27, `NativeImageMetadataTest`, the
enforcer rules, `-Ppre-commit` rewriting nothing and the Sonar count of 0 need runs; the lane's claims for them stand
as its own record, and CI at the heads was green (`build / conclusion`).

**Layer 3 verdict:** findings — 2 minors, 1 not shown by reading (two points).

Points the orchestrator re-read at `main` `135acd57`: `git grep "new RevWalk("` in main sources (one hit,
`CommitGraphs.java:117`); `git diff 21b102ce 5d8910dc` count of removed `new RevWalk(` (61); `BranchHold.java:905-930`;
`ReferenceUpdates.java:55-80` and the `setForceUpdate` lines of its callers; `JGitRepositoryOperations.java:473` and
`:848-862`; `RepositoryReader.java:450-462`; `InCoreMerger.java:165-215`; `FetchDestinationGuardTest.java:125-160`;
`pom.xml:49,57,64`; `doc/requirements/general.adoc:45`; the added-line search for `@SuppressWarnings`, `NOSONAR` and
broad catches (none). Points not re-read: the `javap` readings of the 8.0.0 classes in `~/.m2` and the rest of the
leaf's line citations are recorded as the leaf's own.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md § Conventions | no broad catch or throw outside framework code | conforms | no hit in the two diffs; main: `LocalRepositoryExtension` only (exempt) |
| AGENTS.md § Conventions | expected outcomes are results | conforms | guard returns `REFUSED_BY_POLICY`; `update`/`delete` convert to `CorruptObjectException` |
| AGENTS.md § Project | every read through `RepositoryReader` (one shared reader, no per-module copy) | deviates (minor) | `ReferenceUpdates.run` keeps the conversion beside `RepositoryReader.update`/`delete` (L3-2); `BranchHold.refused` uses a bare merger (L3-1) |
| owner's repository pattern | no suppressions as workarounds | conforms | none added |
| AGENTS.md § Documentation | no test verifies a document | conforms | the new tests read repositories only |
| AGENTS.md § Conventions | no new dependency | conforms | `pom.xml` changes versions only |
| AGENTS.md § Conventions | Javadoc and JSpecify | conforms (by reading) | `RepositoryReader.walk`, `update`, `delete`, `CommitGraphs` are documented; javadoc not run |
| GDR-NFR-3 | no name, address or path in a log line or result detail | conforms | fixed texts; the id only in `REFLOG_NOT_WRITTEN` |
| AGENTS.md § Releases | never touch `release.current-version` / `release.next-version` | conforms | the diff of `.github/project.yml` is `java-versions` and `java-version` only |
| AGENTS.md § Build checks | `DomainTermAbsenceTest` | not_shown_by_reading | needs a run |

## Minors kept here (no deliverable)

Under the `consolidating` profile only a blocker, a major, a false claim or a test that cannot fail becomes a
deliverable; the rest stays here. L3-1 and L3-2 are minors, and both fall inside the plan that already owns the code
(see Follow-Ups).

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 No mechanical rule against a new bare `new RevWalk(` in main sources (a reintroduced one reads from a commit-graph file again) | minor | `RepositoryReader.java` (convention in the design text only) |
| M-2 `hostileDestinations()` has no case for `refs/` alone, `refs//x`, a trailing dot or a control character (the same `isValidRefName` call refuses them: a gap, not a defect) | minor | `FetchDestinationGuardTest.java:131` |
| M-3 Stale citations of `cui-java-parent` 1.7.7 in three `pom.xml` comments (pre-existing; the parent is 2.0.0 since #187) | minor | `pom.xml:49`, `:57`, `:64` |
| M-4 The lane's `~/.m2` holds this branch's SNAPSHOT jars of `git-testing`, `git-core`, `git-store` from one `install -DskipTests` (class major 69); not removed | info | `~/.m2/repository/de/cuioss/` (local, not in the repository) |
| M-5 Test-local repository creations outside the hermetic annotation still follow the host's reference format (older core tests call `Git.init()` or `FileRepositoryBuilder` directly) | info | `git-core/src/test/java/` (several) |
| M-6 `JGitWorktreeOperations.commit` and a commit graph, see Layer 3 not shown | info | `JGitWorktreeOperations.java:904` |

## Metrics and Anomalies

- Tokens: `unknown` in the landing, as a runbook landing writes it. **Usage read by the operator, 2026-12-22:** Fable
  **14 %** of its own allowance, overall weekly usage **36 %**, against the baseline of Fable 0 and weekly 29 % before
  the run (30 % shortly after the start). **The operator's hint: the token counting changed during the night and counts
  half of the normal usage afterwards, so the figures are imprecise for this run.** Read the run's cost as "about 7
  points of weekly usage, uncertain by the change of counting", not as a measurement; the comparison with a Sonnet plan
  of the same size stays open until a second Fable run is read under the new counting.
- Duration: started about 17:20 UTC on 2026-12-21; #184 merged 21:30 UTC, #186 merged 22:55 UTC (commit times). About
  5.5 hours of wall time for two pull requests, one session, no pause for a question except the one below.
- Anomalies: 4133 tests at #184's head and 4141 at #186's (the lane's counts); `verify -Ppre-commit` takes 355 to 390 s
  while `resolve` gives a build timeout of 330 s, so it always returns `running` and needs `build_server wait`.

## Routing and Merge Behavior

- Review: CodeRabbit required (`review_complete_after_handling`), Sourcery optional. CodeRabbit refused #184's 149 files
  (limit 100) and Sourcery the size, so the plan was split. CodeRabbit left 3 inline findings and 1 review-body finding
  on the part-1 head and 2 more review-body findings on #186; all were confirmed by a failing test or a read, fixed and
  answered (the lane's disposition record; the progress file carries no `finding:` lines, so `review_body_findings_handled`
  is **not re-verified**). `runbook_lane review-gate` re-read at 2026-12-22: #184 and #186 both 0 unresolved threads, 0
  review-body findings, `merge_allowed: true`; the gate does not parse review bodies, so its 0 differs from the lane's
  count of 4 for a reason the lane states itself (a gate limit, not a false claim). On #186 the lane merged on the review
  of an earlier head after waiting 9 minutes for a new one (the runbook allows it for a reviewer marked
  `review_complete_after_handling`); the last commits (eight tests, two Javadoc and link fixes) have no bot review.
- CI/merge: both through the merge queue; `build / conclusion` green at the heads. #186 first failed the Sonar quality
  gate at 61.0 % coverage on new code with 0 open findings (the renames of `catch` clauses count as new code); the lane
  added eight tests and met the condition. Release workflow for #184: run 50904874652, `release / guard` success, the
  release jobs skipped, no tag on origin (the lane's reading with `gh run`, since `ci` has no verb for it; not re-read).
- Halt-answer provenance: none recorded. One question asked and answered by the operator on 2026-12-21 (84 Sonar
  findings on unused variables: fix with `_`, also in part 2).
- Sonar: the landing says 0 open for both heads (count confirmed, analysis revision equal to the head); not re-measured
  here (no new head since).
- Other merges since: #187 (the operator's move to the Java 25 baseline and cui parent 2.0.0, which dropped
  `maven.compiler.release` and `maven.compiler-plugin.release`) and #188 (the release bot's parent bump) are not part of
  this plan.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-27 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-27 --field pr --value 186`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-27 --field landing --value landings/PLAN-27.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-27-jgit-8-java-25` (the sender, not typed by hand)
- [x] epic.md narrative reconciled (queue annotation of PLAN-27, Decisions entry, Watches, the `landing-check` note)
- [x] resume anchor updated; `queue-view.md` regenerated
- [x] inbox message archived, then the plan pair archived (`archive-plan`)

## Follow-Ups

Routing applied under `standards/plan-profiles/consolidating.md` (§ Handling leftovers: minors stay in the record):

- **Update 2026-12-22 (operator: the minors are fixed by a Fable follow-up plan):** pull request #191
  (`fix/branch-hold-merger-resources`, open) fixes L3-1 (`InCoreMerger.attempt` on trees; `BranchHold.refused` creates no
  merger) and removes the history of JGit 7.8 from the documents (M-3's neighbour, the eight `7.8` lines of L1-4). It does not
  touch `ReferenceUpdates.run` (L3-2). PLAN-24's inbound note now carries L3-2 and the empty-tree question only.
- **L3-1 and the copy of the merge rules in `BranchHold`** — folded into **PLAN-24 deliverable 6** as an inbound note
  (it already moves `BranchHold.merged`, `threeWay`, `mergeBases`, `baseEntries` and the `refused` merge to one shared
  implementation in `git-core`, and asks that the check writes no object into the clone): the leak and the missing tree-type check of
  `refused` are part of that move. Expected surface unchanged (`git-store/src/main` is declared).
- **L3-2** — the same note: when `BranchHold` and `Checkpoints` take their reference updates, `ReferenceUpdates.run`
  becomes `RepositoryReader.update`/`delete`, so the conversion lives once. No new surface.
- **M-1 to M-6** — stay here.
- **The usage figures** — recorded above; the counting change makes this run a weak reading. The verdict on the short
  runbook is in `epic.md` Decisions: what it missed (the lane's own list) is the Residue below.

## Residue — what the short runbook missed (the lane's own list, re-read)

1. No rule for a failing Sonar quality gate with 0 open findings (coverage of new code), which the renames at source
   level 25 triggered.
2. It tells the lane to take review-body counts from a gate that does not count them (`review-gate` reads 0 where the
   bodies hold findings).
3. The build timeout `resolve` gives (330 to 340 s) is below the duration of the quality-gate build (355 to 390 s).
4. It names no tool for the check of a Release workflow run that is not a pull-request check (`ci` has no verb; read-only
   `gh run list` and `gh run view` were used).
5. The spec expected about 120 files and the change touched 151, which turned the reviewer's limit of 100 files into a
   split of the plan (the runbook has the rule; the spec's file estimate was low).
