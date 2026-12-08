# Landing Analysis: PLAN-24 — git-core and git-testing hardening (the leftovers of PLAN-20)

epic: libraries-initial-implementation
workstream: WS-01
pr: #94 (https://github.com/cuioss/git-document-repository/pull/94), merged through the merge queue as `8f939ca74c19734e9ab964ed5c4ea465e8a288fd` on 2026-12-01 (first parent `100cbde`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-01 from the landing message `plan-24-git-core-hardening-026` (the plan's inbox message), corroborated against git, the PR through
> the CI abstraction and the merged code. The message is a lead, not a fact; what follows states what was checked. The landing message was INCOMPLETE (`landing-check`: `complete: false`, missing keys `effort`,
> `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled`; recorded as an Open Defect). The plan's 25 candidate lessons were drained in the same pass (see Follow-Ups).

## Deliverable Fidelity vs Spec

The spec staged three deliverables (1(a) to 1(f), 2(a) to 2(h), 3); the landing reports seven (`deliverables_total=7`, `deliverables_done=7`), the plan's own split. The diff is 35 files, +1796 -164, in `git-core`,
`git-testing` and documents (`AGENTS.md`, `general.adoc`, `git-core.adoc`, `git-testing.adoc`, `pm-mcp-core.adoc` and `git-store.adoc`, the last only for its specification text); no `pom.xml`, no `.github/` file and no
`git-store` / `git-forms` / `git-timestamp` source changed (**re-read** the stat). Every deliverable traces to code or to a record, and every behaviour fix named below has a test that, by reading, fails at `f7eda4e`.
One narrative claim is not borne out by the diff (L2-1).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1(a) portability of a `Delete` | shipped-as-specified | `InCoreWriter.checkPaths` uses the strict checker for a put and the plain one for a delete (the leaf, 283-292); `deleteOfWindowsInvalidName` and `...BySwap` fail at `f7eda4e`; `putOverwritingWindowsInvalidName` pins the owner-kept refusal. The spec's "target of a rename" does not exist: `TreeEdit` has no rename (L1-1) |
| 1(b) the check against the parent tree, `Delete(a)` with `Put(a/b)` | shipped-as-specified, one gap | `checkAgainstTree` 340-351 compares the puts with the first parent's tree by comparison key; the exemption admits a put below a deleted directory (`!(put && directoryDeleted)`, 302); `putCaseFoldsOntoParentName`, `...Directory`, `...BySwap` (the leaf's report) fail at `f7eda4e`; the tree check ignores deletes of the same write (L3-1) (**re-read**) |
| 1(c) `canonical` | shipped-as-specified | `JGitWorktreeOperations.canonical` 1034-1061 catches `NoSuchFileException` and `NotDirectoryException`, and a plain `FileSystemException` only below a non-directory; the rest is rethrown and ends `FAILED` with the exception class (**re-read**); `removalThroughLoopFails`, `additionThroughLoopFails`, `inaccessibleDirectoryFails` (the last skips silently as root or off POSIX, L2-7) |
| 1(d) `//server/share/repo.git` | decision and record only | `storedOrigin` and `isUnparsedAuthority` are not changed (the diff touches only the Javadoc, **re-read**), so the refusal held at `f7eda4e`; `doubleSlashPathRefused` pins it and passes at the base too; recorded in `git-core.adoc` 207-211, `general.adoc` and `pm-mcp-core.adoc`; the spec's alternative allowed a record |
| 1(e) release of a reservation the add path refuses | shipped-as-specified | `releaseBranchReservation` checks only `Repository.isValidRefName(refs/heads/<branch>)`; `addOnlyRefusedNamesReleased` fails at `f7eda4e`; the compatibility test's oracle is the production predicate (L2-5) |
| 1(f) overflow note, `readFile` bound | documentation only | the attempt loops at `ReferenceUpdater` 227 and 364 confirm the reading, `maximalAttempts` stays the guard; the bound stays 16 MiB, recorded in `git-core.adoc` 703 as an owner decision; whether the owner was asked is not shown (L1-2) |
| 2(a) `HEAD` and one-component names | shipped-as-specified, probably passes at the base | `ReferenceUpdaterTest.oneComponentNamesRefused` fills a gap; it is not a failing-first test |
| 2(b) the rollback wiring | shipped-as-specified, with a price | `rollBackRunsEveryStep` drives `AddAttempt.rollBack` with three throwing overrides; `AddAttempt` (238) and three step methods lost `private` and `final` for the test (L2-10) |
| 2(c) `cloneStoresNoQueryData` over https | shipped-as-specified | `httpsCloneStoresNoQueryData` through the intercepting protocol with a distinct token (the leaf's report) |
| 2(d) the hermetic fixture and its list | shipped-modified (an unrequested exported-type change, accepted by the operator) | the list in `git-testing.adoc` 127 equals the classes carrying `@HermeticGitConfiguration` at the merge; `HermeticGitConfigurationExtension` became a `TestInstancePreConstructCallback` after a review-bot finding, GDR-TEST-4 and the tests were updated (L2-11) |
| 2(e) `AGENTS.md` names `READ_FILE_LIMIT_BYTES` | shipped-as-specified | `AGENTS.md` 49 names it with its 16 MiB bound and `REFUSED_BY_POLICY` before the content is read (**re-read** `AGENTS.md`) |
| 2(f) the negative runs | shipped-modified (a prose recipe) | `general.adoc` 115 gives the recipe with the canonical wrapper command; the binding of both enforcer executions to `validate` is confirmed; that the runs end as quoted was not run (L2-3) |
| 2(g) the `NativeImageMetadataTest` reader | partly met | the file size is bounded (`readBounded`, 64 KiB); `MinimalJson.parse(content)` has no depth bound (**re-read** the call site 134-142); its input is the module's own resource (L2-2) |
| 2(h) the `.GIT` and `git~1` merger test | met by pre-existing code | `refusedPathInATip` existed; the diff touches `InCoreMergerTest` by one annotation; `git~1` is not covered there (L2-6) |
| 3 the lost-lease wordings | shipped-as-specified | `LOST_RACE_MESSAGES` has six wordings, each compared whole (`lostRace` 1027); `lostRaceWordingsAreTheRecognisedSet`, `lostRaceWordingOnRemote`, `otherRefusalOfLeasedPush`, `unrecognisedRefusalOfLeasedPush` fail at `f7eda4e` for the four new wordings (the leaf's report); `LostRaceSpecificationTest` keeps the four documents in step (L2-8); the stale-lock limit carries no owner date (L1-2) |

Added-unplanned: the `TestInstancePreConstructCallback` of `HermeticGitConfigurationExtension` (above); `doc/specification/git-store.adoc` (the lost-lease wording; the operator confirmed the specification document is in scope although the module is not); one-line
`@HermeticGitConfiguration` edits on eleven test classes (2(d)); `RepositoryOperations`, `WorktreeOperations` and `TreeEdit` (Javadoc and records of the rules above). No `.plan/project-architecture` file is in the diff: the lane's
architecture-refresh commit (descriptors of untouched modules, which conflicted with PLAN-25's) was dropped at the operator's choice.

## Three-Layer Analysis

The landing was read on three layers by one read-only `execution-context-level-3` leaf on the `orchestrator.analyze` surface (resolved level `level-3`, source `plan.effort`), with its own context. The reading is
**by reading, no build, no test run, no write**, against `git show 8f939ca:<path>` and `git diff 100cbde 8f939ca`. The orchestrator re-read the points marked **re-read** at their `file:line` in `8f939ca` (the leaf's lines held);
every other point is the leaf's report, recorded as a lead.

- **Dispatch:** one read-only leaf per landing — reason: 35 changed files (1,796 insertions) in the in-core writer, the worktree operations, the push-classification and a test fixture of two modules, with Unicode folding and a review history of several rounds, is the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (one minor, two info); layer 2 findings (one major as the leaf rated it, minors, infos); layer 3 findings — **no blocker, no major**, six minors, the rest info / not shown by reading.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | Spec 1(a) names "the target of a rename" to check strictly; `TreeEdit` has no rename, so a put is the only edit that creates a name. The lane recorded this at `InCoreWriter` 76-84 and `TreeEdit` 26-31; the premise was imprecise and harmed nothing | checked | confirms | the leaf's report (`InCoreWriter` 282) |
| L1-2 | The owner decisions the spec asked for (the put over an invalid existing name stays refused, `//` is not accepted, the `readFile` bound stays 16 MiB, the staged index of a failed commit) are evidenced only by the documents' own sentences dated 2026-11-24 or 2026-11-30; whether the owner was asked is not shown by the diff, and the stale-lock limit of deliverable 3 (`git-core.adoc` 586-590) states no owner date. The Done-when "recorded as an owner decision with its reason" is met by prose | not_shown_by_reading | none | the leaf's report; `git-core.adoc` 925-933 **re-read** for the 2026-11-30 decision |
| L1-3 | Done-when "every behaviour fix has a test that fails at `f7eda4e`" cannot hold for 1(d) and 1(f), which the spec itself allowed as a record; the Done-when did not carve them out (the same shape as PLAN-25 L1-2 and PLAN-29 L1-2) | checked | refutes | the leaf's report (`doubleSlashPathRefused` passes at the base) |

**Layer 1 verdict:** findings — 1 minor (L1-3), 2 info (L1-1, L1-2). The spec is of a shipped plan; its claim labels were settled at cleanup and stand (a launched plan's spec is frozen and archived), so no verdict is persisted from this layer.

### Layer 2 — Implemented

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L2-1 | The lane's narrative says a worktree commit "staged the index before an unresolvable-path failure ... until a fix" (finding b4445b, "fixed and closed at acc7955"). The merged `commit()` is unchanged: `git add .` still runs before `unstageLinkedRoots` resolves the linked roots, and `git-core.adoc` 925-933 records the staged index of a failed commit as an owner-accepted limit (decision of 2026-11-30). No test covers a commit that fails on an unresolvable linked-root path. The claim is contradicted by the code and the document (the leaf rated this major; it is a narrative and evidence gap, the limit itself is documented) | checked, refutes | **re-read** `JGitWorktreeOperations` 786-800 (`git.add()` twice, then `unstageLinkedRoots`), the diff hunks (none near `commit()`), `git-core.adoc` 925-933 |
| L2-2 | Spec 2(g) is only partly met: the reader's input size is bounded, its recursion depth is not (64 K nested `[` could throw `StackOverflowError`); negligible for the module's own resource | checked, refutes | **re-read** the call site `NativeImageMetadataTest` 134-142 (`readBounded` then `MinimalJson.parse`); the parser's depth is the leaf's report |
| L2-3 | Spec 2(f) is a prose recipe; that the runs end with the quoted failure while `consumer-isolation` passes was not run | not_shown_by_reading | the leaf's report (`general.adoc` 115) |
| L2-4 | 1(d) and 1(f) are records; `doubleSlashPathRefused` and `maximalAttempts` pass at the base | checked, confirms | the leaf's report; `storedOrigin` diff **re-read** (Javadoc only) |
| L2-5 | `GitWorktreeListCompatibilityTest.releaseOutcome` uses the production predicate `Repository.isValidRefName` as its oracle, so it is partly tautological for the refused names | checked, refutes | the leaf's report |
| L2-6 | 2(h) was met by pre-existing code; `git~1` has no merger test | checked, confirms | the leaf's report |
| L2-7 | The loop tests assert a hard-coded list of JDK exception simple names (`FileSystemException` on JDK 25.0.3, `FileSystemLoopException` on JDK 27), so another JDK or platform fails them; `inaccessibleDirectoryFails` skips silently as root or off POSIX and can pass vacuously; the JDK 27 observation cites a CI run, not sources | checked, confirms | the leaf's report |
| L2-8 | `LostRaceSpecificationTest` covers four documents by prose-substring anchors and finds the reactor root from the working directory; it does not cover the `RepositoryOperations` Javadoc (134-142), the stale-lock sentence `git-core.adoc` 586-590 or the `AGENTS.md` paragraph, and fails if the module is built outside the repository tree | checked, confirms | the leaf's report |
| L2-9 | `git-store` `ExplicitSave` 590-592 still says LEASE_REFUSED has two causes ("could not lock it ... or found a stale old value"); the set is now six wordings. Not changed (the module is read-only): a report item for `git-store` | checked, confirms | **re-read** `ExplicitSave` 588-593 |
| L2-10 | The test of 2(b) cost visibility: `AddAttempt` and three step methods lost `private` and `final` | checked, confirms | the leaf's report (`JGitWorktreeOperations` 238) |
| L2-11 | `HermeticGitConfigurationExtension` became a `TestInstancePreConstructCallback` with `getTestInstantiationExtensionContextScope`, which no deliverable declared; the operator accepted it (the functional review closed by `operator_override`); GDR-TEST-4 (`git-testing.adoc` 104-118), the Javadoc and `HermeticGitConfigurationTest` were updated with it | checked, confirms | the leaf's report |
| L2-12 | `AGENTS.md` "Current state" matches the code for `LOST_RACE_MESSAGES`, `initCache`, `fetchCommit`, `readFile` and `READ_FILE_LIMIT_BYTES`; it does not describe the narrowed `InCoreWriter` checks or the pre-construct callback (not required for names); `git-core.adoc`, `general.adoc`, `git-store.adoc` and `pm-mcp-core.adoc` agree on the six wordings; no GDR number added, numbering without a gap | checked, confirms | the leaf's report; `AGENTS.md` **re-read** |

**Layer 2 verdict:** every deliverable traces to code or a record; findings — 1 major as the leaf rated it (L2-1), 4 minors (L2-2, L2-5, L2-7, L2-8), the rest info.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `InCoreWriter.checkAgainstTree` 340-351 | parent tree `{readme}`, edits `Delete(readme)` + `Put(README)`, or `Delete(a)` + `Put(A/b)` over a file `a` | the tree check compares the puts with the first parent's tree and ignores the deletes of the same write, so it refuses `edits: duplicate path`; a case-only change, or the repair of a tree already holding two spellings (documented: it refuses any put of either), takes a delete-only commit followed by a put-only commit; untested. **Re-read:** the method reads no delete | minor |
| L3-2 | `InCoreWriter.comparisonKey` 379-388 | `ı.txt` and `i.txt` | the key is NFD, then `Character.toLowerCase(Character.toUpperCase(cp))` per code point, then NFC; the dotless U+0131 upper-cases to `I` and folds to `i`, so the two collide as a false duplicate, untested and undocumented; the result depends on the JDK's Unicode tables (JDK 21, 25 and 27 may differ for newer scripts); the cost is a normalisation per name and a map of all names on every write and every compare-and-swap attempt, not measured. **Re-read:** the code and its Javadoc (the simple-fold limit and the sharp s are documented) | minor |
| L3-3 | `InCoreWriter` 302 (the exemption) | `Delete(A)` + `Put(a/b)` over a parent file `a` | the exemption compares by comparison key, not by the spelling the `DirCacheEditor` deletes, so the check passes while the exact-case delete may remove nothing; the resulting file/directory tree conflict depends on JGit behaviour, not read in the JGit sources and not tested | minor, not shown |
| L3-4 | `JGitWorktreeOperations.commit` 792-794 | a registered linked-tree path behind an unreadable directory or a symbolic-link loop | the index is staged, `canonical` throws in `unstageLinkedRoots`, the commit ends `FAILED` and creates nothing; an owner-accepted limit (`git-core.adoc` 931-932), untested. **Re-read** | minor |
| L3-5 | `JGitWorktreeOperations.canonical` 1034-1061, called from `refuseTarget` (642), the removal loop (737) and `unstageLinkedRoots` | one registered worktree whose path lies below a directory the process cannot read | every add, remove and commit of the repository ends `FAILED` where the old code resolved through the ancestor; documented as intended, the availability cost is not noted. **Re-read** `canonical`; the call sites are the leaf's | minor |
| L3-6 | `JGitRepositoryOperations` 214-226 (`REMOTE_FAILED_TO_UPDATE_REF`) | a remote whose permanent failure (a directory/file reference conflict, permissions) is answered `failed to update ref` | the wording is recognised as a lost race, but the documents say Git 2.49.0 answers every failed per-command commit with it and 2.56.1 `update()` answers a generic `ref_transaction_update` failure with it, so a permanent failure can end `LEASE_REFUSED` and be retried by `git-store` up to `save.max-attempts`; the recorded limit names only the stale lock. **Re-read** the Javadoc 214-221 | minor |
| L3-7 | `JGitRepositoryOperations` Javadoc, `git-core.adoc`, `InCoreWriter` 76-84 | n/a | the new JGit claims name 7.8.0 while `pom.xml` resolves 7.8.1 (CLAUDE.md asks the version checked to be named; the same finding as PLAN-25 L3-4); the native Git citations (`refs.c`, `receive-pack.c`, tags v2.49.0 and v2.56.1) cannot be verified by reading | minor (rule) |
| L3-8 | `HermeticGitConfigurationExtension` 40-102 | a consumer on JUnit Jupiter older than 5.12; a later `Previous.close()` after another fixture installed a reader | the exported class now implements `TestInstancePreConstructCallback`, which needs Jupiter 5.12 or later at the consumer; a `close` could clobber a reader installed since; the lifecycle of install once per method context, removal in `afterEach` and with the store is read as correct | info, not shown |

Points the leaf checked and the orchestrator **re-read**: the commit path and the documented limit, the exemption and the tree check, `comparisonKey`, `canonical`, the `failed to update ref` Javadoc, the `storedOrigin` diff, the `ExplicitSave` comment, the `NativeImageMetadataTest` call site, `AGENTS.md`
and `.github/project.yml`. Points recorded as the leaf's report only: the test bodies, the `LostRaceSpecificationTest` anchors, the `git-testing.adoc` list against the annotated classes, `ReferenceUpdater` 227 and 364, and the JGit and Git source readings.

**Layer 3 not shown by reading:** that the new tests fail at `f7eda4e`, `verify`, the Sonar count, the negative enforcer runs, the cost of the fold, the behaviour of `DirCacheEditor` for L3-3, the Java 21 and 25 differences of the Unicode tables, and the Jupiter callback order.

**Layer 3 verdict:** findings — 6 minors (L3-1, L3-2, L3-4 to L3-7), 1 minor not shown (L3-3), 1 info (L3-8). L3-4 and L3-6 are reported to the operator in this turn and are not fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` | no dependency without the owner's approval; `git-core/pom.xml` untouched | conforms | no `pom.xml` in the diff (**re-read** the stat) |
| `AGENTS.md` | no new `GitOutcome` constant | conforms | `GitOutcome.java` is not in the diff; an invalid name and `//` return `REFUSED_BY_POLICY`, an unresolvable path `FAILED` (the spec asked for a refusal; documented at `git-core.adoc` 917-932) |
| `AGENTS.md` | do not touch `.github/project.yml`; sibling modules read-only | conforms | no `.github` or `git-store` / `git-forms` / `git-timestamp` source file in the diff; only `git-store.adoc` changed, and the `ExplicitSave` comment drift is reported (L2-9) |
| `AGENTS.md` | results instead of exceptions for expected outcomes | conforms | `InCoreWriter` returns `NOT_FOUND` details; `canonical` failures end `FAILED` through `failure(e)` |
| `AGENTS.md` | Javadoc on every public type and method; JPMS, JSpecify, license header | conforms | the public extension methods and the new `LostRaceSpecificationTest` carry Javadoc and header |
| GDR-NFR-3 | no secret in a result detail, log or commit metadata | conforms | details are class names, constants or the reference name; no new log record |
| `AGENTS.md` | tests: fixture content distinct by construction; a guard test fails on the regressed code | conforms | `distinctContent()` and generated names; `directoryInTwoSpellings`, `finalSigmaInTwoCases`, `dotAboveInTwoCases`; `inaccessibleDirectoryFails` can pass vacuously when skipped (L2-7) |
| `CLAUDE.md` | name the JGit version a claim was checked against | **deviates** | L3-7: 7.8.0 named, 7.8.1 resolved (**re-read** the Javadoc 214-221 naming v2.49.0 / v2.56.1 and the `InCoreWriter` Javadoc naming 7.8.0) |
| `AGENTS.md` | "CI builds on Java 21 and 25" | **deviates** | `AGENTS.md` 225 against `.github/project.yml` 15 (`java-versions: ["21","25","27"]`) (**re-read** both); the JDK 27 build failed two new tests |
| spec | every behaviour fix has a test that fails at `f7eda4e`; verify green; Sonar `0` | not_shown_by_reading | shown by reading for 1(a), 1(b), 1(c), 1(e) and 3; 1(d) and 1(f) are records (L1-3) |
| spec | the lane's narrative matches the diff | **deviates** | L2-1 |

## Metrics and Anomalies

- Tokens: 36,681,195 (the landing's measured total, a floor: only seven subagent dispatches were accumulated for finalize; the lane's retrospective counts 9 dispatch-boundary rows, 5-execute 2,143,973 by boundaries against 406,855 by phase total).
- Duration: 98,775 s (about 27.4 hours of wall time).
- Anomalies: finalize re-fired head-dependent steps many times (simplify 10 firings, functional-review 9, code-review 7), driven by review rounds (a case-fold check needed two Unicode fixes), two rebases onto `main` and a JDK 27 CI loop-back; the functional review closed by an operator override (the pre-construct callback); a `weakened_test` finding on a test that became parameterized, accepted by the operator as a false positive; the architecture-refresh commit conflicted with PLAN-25's descriptors and was dropped; the host backgrounded leaf Bash calls at about 180 s three times;
  `Grep` was not usable by leaves; four argparse rejections (`get-deliverable --number` twice, `manage-references get` without `--field`, `architecture` with `--plan-id` before the verb); every dispatch-boundary row was recorded without a step key.
  The 25 candidate lessons are disposed of (see `lessons-moved.md` § "Drain of 2026-12-01 (PLAN-24)").
- The landing's own residue: `effort`, the three review counts are `unknown`; CodeRabbit had a finished review on record that was not renewed at the final head (account quota); the token total is a floor.

## Routing and Merge Behavior

- Review: CodeRabbit (inline findings replied to and resolved). **Re-read at 2026-12-01T09:48Z:** `runbook_lane review-gate --pr-number 94` reports `unresolved_review_threads: 0` (the landing reports `unknown`: no finalize step records it, so nothing contradicts) and `review_body_findings_total: 1`
  (the landing: `unknown`); `review_body_findings_handled: 0` is not re-verified (the dispositions live in the run's progress file, not read). The provider records read (the latest 2026-12-01T08:40:37Z) are earlier than the merge (2026-12-01T09:11:27Z), so no later record explains a difference; there is none to explain.
- CI/merge: merged through the merge queue as `8f939ca` (PR state `merged`).
- Sonar: the landing reports `sonar_open_new_issues=0`, read by the lane at the final head `76f648a` (quality gate OK, 0 issues, 0 hotspots); **not re-read** (the read is `undecidable` on a merged pull request, `head_revision_unavailable`).
- Collision: PLAN-24 ran beside PLAN-25, PLAN-29 and PLAN-15 on `AGENTS.md` and `general.adoc` (accepted by the operator at the emits). Its two rebases onto `main` and the architecture-refresh conflict (four derived `.plan/project-architecture` files that PLAN-25 changed) are not declared-surface collisions: the gate compares declared
  surfaces and those files are generated, so no declaration was wrong; the recurrence of generated descriptors as a shared hotspot is filed as a plan-marshall lesson (message 160) and stays the open watch.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-24 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-24 --field pr --value 94`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-24 --field landing --value landings/PLAN-24.md`
- [x] row `plan_marshall_plan_id` stamped — `plan-24-git-core-hardening`
- [x] epic.md narrative reconciled (Queue annotations, Decisions, Open Defects; the PLAN-20, PLAN-22 and PLAN-25 entries read for the items this landing resolves)
- [x] the 25 candidate lessons of the plan disposed of (see `lessons-moved.md` § "Drain of 2026-12-01 (PLAN-24)")
- [x] incomplete landing recorded as an Open Defect (`complete: false`)
- [x] resume anchor updated; `queue-view.md` regenerated; the pair archived (`archive-plan`) after the message was consumed

## Follow-Ups

- **L3-4** (the staged index of a failed commit) and **L3-6** (`failed to update ref` can classify a permanent failure as a lost race) are `git-core` items; **L3-1**, **L3-2**, **L3-3** (`InCoreWriter`), **L3-5** (the availability cost of `canonical`), **L2-2**, **L2-7**, **L2-8**, **L2-10** and the `HermeticGitConfigurationExtension` notes (L3-8) are `git-core` / `git-testing` items. No `git-core` plan is staged now (PLAN-24, the container plan, shipped), and PLAN-29's open `RepositoryReader.history` item is also `git-core`: a successor container plan for `git-core` and `git-testing` is the operator's word to stage (the WS-01 charter is archived and restorable).
- **L2-9** (the `ExplicitSave` comment) belongs with the `git-store` leftovers (PLAN-25, PLAN-29 L3-3); **L3-7** (7.8.0 against 7.8.1) joins PLAN-25 L3-4.
- **AGENTS.md "CI builds on Java 21 and 25"** against the matrix 21, 25, 27 of `.github/project.yml` is an open item: the sentence is this repository's, the matrix is the owner's; the operator decides which one changes.
- **-Ppre-commit rewrites files no plan changed** (message 023 of the plan, unverified lead): every pre-commit run is said to rewrite `JGitRepositoryOperationsTest`, `NativeImageMetadataTest` and five `git-store` tests, so `main` may not be at the recipes' fixed point; a Watch, to be settled by one `-Ppre-commit clean verify -DskipTests` chore PR (the operator's word; the orchestrator runs no implementation build).
- **L1-3 / L2-1** recur from PLAN-25 L1-2 and PLAN-29 L1-2: the Done-when asks for a failing-at-base test or a named mutation for items the spec itself allows as a record, or for a fix the lane did not make; three landings in a row. A Done-when should carve out the items the spec allows as a decision or a record, and name how the lane evidences the rest.
