# Landing Analysis: PLAN-02 — `git-core` and `git-testing` leftovers

epic: libraries-iteration-2
workstream: WS-02
pr: #137 (merge commit `2f82075`)

> Landing record for PLAN-02. Lane: `/plan-marshall` (plan `plan-02-core-leftovers`, model `claude-sonnet-5-5`).
> Source: inbox messages `plan-02-core-leftovers-001` to `-014` (2026-12-09), corroborated against git, PR #137
> through the CI abstraction, and the code at `2f82075`. The message text is a lead; every claim below was checked.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. `GitIdentity` returns results (HO-11 (1)) | shipped-modified | `abbreviate`, `lookup`, `resolution`, `candidates` return `GitResult` and declare no checked exception (`GitIdentity.java`). The `NOTE:` under GDR-GEN-3 / GDR-CORE-11 is gone (`doc/requirements/general.adoc`, 3 lines removed, no id touched). **"Adapt every caller in the other modules" was a stale premise:** `git grep` over `2f82075` finds callers only in `git-core` (`JGitRepositoryOperations.java:712` and `:1255`, `JGitWorktreeOperations.java:221` and `:634`); `git-store` uses only `GitIdentity.isFullCommitId`, and `git-forms`, `git-timestamp`, `git-directory`, `git-testing` do not reference it. The PR changed `ExplicitSave.java` (comment only). Every caller returns the FAILED result; none handles an `IOException` that can no longer occur. |
| 2. PLAN-24's findings | shipped-as-specified, not checkable here | The carried entry and `landings/PLAN-24.md` belong to the first epic and were not read. What the diff carries: `InCoreWriter` allows a case-only or composition-only rename in one write (owner, 2026-12-09); the permanent `failed to update ref` failure is the third accepted lease limit (GDR-CORE-7, push Javadoc, `ExplicitSave` comment). Several test hunks fit no listed item (see L2-4). |
| 3. PLAN-29 L3-2, PLAN-35 L3-10 | shipped-modified | L3-2 (dotless i): **not a fix.** The fold `Character.toLowerCase(Character.toUpperCase(cp))` is at `a0c6efa` already (`InCoreWriter.java`, comparison key), the diff to it is Javadoc; `dotlessIFoldsOntoPlainI` (`InCoreWriterTest.java:827`) pins an accepted limit and would pass at the base. The spec's "a test that fails without the fix" cannot hold for it. L3-10: `AddAttempt.rollBack` runs its steps as the resources of one try-with-resources (`JGitWorktreeOperations.java:582`), so the first exception propagates and no step is skipped; `rollBackBeforeUnexpected` is package-private and its I/O path is tested. `writeLinkedReflogs` throwing after the commit exists was already fixed at the base for `IOException` and `IllegalArgumentException` (the lane reported it as such). |
| 4. Log-message holder test (HO-16) | shipped-as-specified | `GitCoreLogMessagesTest` reflects over the holder: range per level, duplicate identifier, prefix, and the name of **every** nested class whether or not it holds a record (`GitCoreLogMessagesTest.java:117-124`); `violationsAreReported` feeds a broken holder with exactly five violations and asserts the set. It opens no document. `git-testing` logs nothing, so it has no holder test (the spec said so). |

Done-when: `build / conclusion` merged through the queue (PR state `merged`); per-job results and the Java 21/25/27
matrix not re-read. `-Ppre-commit` rewrote two files, both in the footprint (the lane's claim, in the PR body; not
re-run). Sonar: the lane reports `0` (`sonar-roundtrip`, hotspots excluded); not re-read here, the Sonar project key
is not in this ledger. Every carried item is listed in the PR body as fixed, already fixed, or no longer valid, except
that the PR body does not say that the dotless-i item is a documented limit rather than a fix.

## Three-Layer Analysis

Read by one read-only leaf on `execution-context-level-3` (the `orchestrator.analyze` surface), one leaf for this
landing as the dispatch rule requires: reading merged code is the depth the rule exists for. By reading, no build, no
test run, no write. The orchestrator re-read these points at their `file:line` before recording them:
`JGitRepositoryOperations.java:706-719` and `1248-1262`; `JGitWorktreeOperations.java:215-299` and `626-641`;
`InCoreWriter.java:376-384` and the base's comparison key (`git show a0c6efa:...InCoreWriter.java`, lines 366-383);
`InCoreWriterTest.java:820-840`; `GitCoreLogMessagesTest.java:112-140`; `doc/requirements/general.adoc:76-84`;
`git-core/doc/usage.adoc:283-295`; and by `git grep` over the tree: the callers of the four `GitIdentity` methods, no
`catch` of `Throwable`/`Exception`/`RuntimeException`/`Error` in `git-core` and `git-store` main, and the names of the
tests of FAILED lookups (`GitIdentityTest.java:325`, `:361`, `:380` only). Points the orchestrator did not re-read are
carried as unverified leads: L3-7 (`JGitWorktreeOperations.java:582` resource order), L3-8 (`:907` `writeLinkedReflogs`),
L3-10, L3-11 (Javadoc imprecision), L3-12, L3-13, L3-14, L3-16, L3-17 (test soundness).

- **Dispatch:** one read-only leaf per landing — reason: full ship, merged code read on three layers.
- **Verdict:** layer 1 findings (1 info, 1 minor); layer 2 findings (1 major, 2 minors); layer 3 findings (1 minor,
  infos). One major: L2-3. No blocker. No broad catch or throw.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | Spec: "adapt every caller in the other modules". There is none outside `git-core`. | checked | refutes | `git grep` over `2f82075`; `JGitRepositoryOperations.java:712`, `:1255`, `JGitWorktreeOperations.java:221`, `:634` |
| L1-2 | Spec: every item implemented "with a test that fails without the fix". The dotless-i item is an accepted limit; its test passes at the base. | checked | refutes | `InCoreWriter` comparison key at `a0c6efa` (`toLowerCase(toUpperCase(cp))`), `InCoreWriterTest.java:827` |
| L1-3 | The accepted limit (a permanent `failed to update ref` is `LEASE_REFUSED`, retried) sits uneasily with requirement text the spec says only the owner changes: `general.adoc:81` ("a save or release whose push the remote refuses permanently" ends at once) and `git-store.adoc:39`. | checked | refutes | `doc/requirements/general.adoc:81`; the code agrees with GDR-CORE-7 and the design (`JGitRepositoryOperations` `LOST_RACE_MESSAGES`, `git-core/doc/design.adoc:613-628`) |

Persisted verdict: none. L1-1 to L1-3 are premises of the spec's prose, not claims of its `## Claim Labels`
section (those two claims, the archived epic's entries and the cited line numbers, stand as `corroborated`).

**Layer 1 verdict:** findings — 3 (L1-1 info, L1-2 minor, L1-3 minor, which is an owner question).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 `GitIdentity` results | `GitIdentity.java`, the four callers above | `GitIdentityTest.java:325-381`: three EasyMock tests (`createMock`, `replay`, `verify`) with a refusing `RefDatabase` / object database, asserting the detail and that the message is not carried. **No test reaches the FAILED branches of the callers** (L2-3). | `ExplicitSave.java` (comment only, explained by the accepted limit) | partial |
| 3 rollback | `JGitWorktreeOperations.java:264-292`, `:582` | `unexpectedRollbackStepContinues` (order, first exception unchanged, later one suppressed, `ROLLBACK_INCOMPLETE` logged); suppressed-logging tests | — | checked |
| 3 in-core rename and raw path | `InCoreWriter.java:289-330`, `:376-384` | `caseOnlyRename`, `compositionOnlyRename`, `twoSpellingsRepaired`, `deleteInOtherCaseRemovesNothing`, `putBelowRenamedName`, the non-UTF-8 delete test | — | checked |
| 4 log holder test | `GitCoreLogMessagesTest.java:117-140` | out-of-range, duplicate, wrong prefix, empty unknown class (non-vacuous: `violationsAreReported`) | — | checked |

- **L2-3 (major).** The new FAILED-lookup branches no test reaches: `push` (`JGitRepositoryOperations.java:712-715`),
  `resolveRevision` (`:1255-1258`, reached by `log`, snapshot, history), `worktreeAdd`'s start point
  (`JGitWorktreeOperations.java:221-224`) and `existingBranchStart` (`:634-637`, also the "refusal that rolls the
  addition back"). `git-core/doc/design.adoc` states the behaviour ("log and push return a FAILED lookup...") and no test
  pins it. The orchestrator confirmed by `git grep` that the only FAILED-lookup tests call `GitIdentity` directly.
  Severity: the leaf said major; the orchestrator keeps it, with the remark that each branch is a three-line
  pass-through and the doubles already exist in `GitIdentityTest`, so the correction is small.
- **L2-4 (minor, not shown by reading).** Test and document hunks that fit no listed deliverable:
  `GitWorktreeListCompatibilityTest`, `UnresolvableSegments` in `JGitWorktreeOperationsTest` (including
  `commitWithLinkedRootThroughLoopFails`, which the PR body reports as L3-4), `InCoreMergerTest`
  (`.GIT`, `git~1`, `GIT~1`), `git-testing/doc/design.adoc` and `usage.adoc`, and three `design.adoc` paragraphs (log
  walk cost, linked-root availability cost, the staged index after a failed commit). Most are PLAN-24 or PLAN-29 items
  of deliverable 2 and 3, which this record cannot see; nothing contradicts the PR body.
- **L2-5 (minor).** An owner decision of 2026-12-09 changed behaviour beyond the four listed deliverables: a delete plus a
  put of one key in another spelling was `edits: duplicate path` at `a0c6efa` and is now allowed. The orchestrator traced
  `checkPaths` and `overlaps` with the leaf: the old overlap rule is reproduced exactly. It is real and tested.

**Layer 2 verdict:** findings — 1 major (L2-3), 2 minors (L2-4 not shown, L2-5 confirmed).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-6 | `JGitWorktreeOperations.java:236` and the catch at `:239` | an addition that ends in a refusal (for example `BRANCH_CHECKED_OUT`, or the new FAILED lookup of an existing branch) and whose first failing rollback step throws one of `JGitInternalException`, `IllegalArgumentException`, `NoWorkTreeException`, `LargeObjectException` | `rollBackAfterRefusal` runs inside the `try` whose catch lists those types: the exception is not propagated as the Javadoc of `rollBackAfterRefusal` (`:273-284`) and `design.adoc` say. It is caught, `rollBackAfterExpected` runs `rollBack` a second time, and the caller gets `FAILED` with the class name while the original refusal is lost. The shape pre-dates the PR (the rollback was in the same `try`), the new text states the opposite. Untested. | minor |
| L3-9 | `doc/requirements/general.adoc:81`, `git-core/doc/usage.adoc:283-295`, `git-store/doc/design.adoc:391-399` | reading the three documents together | `usage.adoc` names one `LEASE_REFUSED` limit and ends with "Known gaps: None is known" although three accepted limits exist; `git-store/doc/design.adoc` lists one. The code, GDR-CORE-7, the Javadoc and the `ExplicitSave` comment agree on three. The requirement text is the owner's (L1-3). | minor |
| L3-11 | `JGitRepositoryOperations.java:1248-1250` | reading the `resolveRevision` Javadoc | says "a detail naming the field" for the refusals; the new FAILED result carries `repository not readable: <Class>`, no field. `push`'s FAILED detail omits the remote target. | info |
| L3-13 | `GitCoreLogMessages.java:22` | reading the class Javadoc | says a working-tree message never names anything but a commit id or a refused capability; `ROLLBACK_SUPPRESSED_FAILURE` (106) carries a simple exception class name. | info |

**Layer 3 not shown by reading:**
- Whether JGit 7.8.1 decodes a non-UTF-8 tree path to U+FFFD on every host, and whether `.GIT`, `git~1` and `GIT~1` are refused by the plain `ObjectChecker` on every host: only the CI matrix shows it.
- Sonar `0`, `DomainTermAbsenceTest`, `-Ppre-commit` rewrites, and that every new test fails without its fix: need a run.

**Layer 3 verdict:** findings — 2 minors (L3-6, L3-9) and 2 infos; not shown by reading — 2 groups above. Unverified leads
(not re-read): L3-7, L3-8, L3-10, L3-12, L3-14, L3-16, L3-17 — the leaf found them sound (resource order and
`ROLLBACK_INCOMPLETE`, `writeLinkedReflogs`, detail text without message, strict EasyMock `createMock`, JDK-dependent
comparison key documented in `design.adoc`).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| Owner rule 2026-12-07 | No broad catch or throw | conforms | `git grep` finds no broad catch or `throws Exception` in `git-core` and `git-store` main; rollback catches `IOException`, `UncheckedIOException` and the listed specific types. `Exception`/`Throwable` appear only as parameter and loop types. |
| AGENTS.md Conventions | Expected outcomes are results, not exceptions | conforms | the four `GitIdentity` methods |
| Owner decision 2026-12-04 | No test verifies a document | conforms | `GitCoreLogMessagesTest` reflects over the holder |
| AGENTS.md Conventions | One `LogRecord` holder, `CuiLogger` | conforms | `ROLLBACK_SUPPRESSED_FAILURE` (106, WARN range) in `GitCoreLogMessages`, `LogMessages.adoc` updated |
| Lesson 2026-12-09-17-001 | Strict `mock(...)` where a double must reject unexpected calls | conforms | `GitIdentityTest` uses `createMock` with `verify` |
| AGENTS.md Conventions | Javadoc on every public method, licence header | conforms | the only new file starts with the header |
| CLAUDE.md | JGit/JDK claims name the version | conforms | JGit 7.8.1, Git 2.49.0/2.56.1 named; one design bullet (`DirCacheEditor.deleteOverlappingSubtree`) names none (minor) |
| Spec standing constraints | Requirements change only on the owner's word | conforms | `general.adoc`: the 3-line `NOTE:` removal only; L1-3 is the open owner question |
| Spec standing constraints | `AGENTS.md` and `project.yml` untouched, no dependency | conforms | not in the 22-file diff; no pom in it |
| AGENTS.md Build checks | `DomainTermAbsenceTest` | not shown by reading | needs a build |
| AGENTS.md Conventions | `@NullMarked`/`@Nullable` | not shown by reading | `package-info.java` was not diffed |
| Spec Done-when | Each deliverable with a test that fails without the fix | deviates | L1-2 (dotless i), L2-3 (caller branches), L3-6 (rollback after a refusal) |

## Routing what the analysis found (profile `consolidating`)

Resolved with `orchestrator profile get`: `consolidating`, cap six deliverables.

- **Becomes a deliverable: L2-3** (the one major). No open staged plan has the `git-core` surface and the WS-02 charter
  except **PLAN-21** (`git-core/src/test/...` declared; five deliverables, so one slot of six). The orchestrator proposes
  it as PLAN-21 deliverable 6; the operator decides (profile: the operator owns every fix-plan decision). **Appended on
  2026-12-10 at the operator's word.**
- **Stays here:** L1-1, L1-2, L2-4, L2-5, L3-6, L3-9, L3-11, L3-13 and the unverified leads (minors and infos).
- **Owner question (not a plan):** L1-3. `general.adoc:81` and `git-store.adoc:39` say a permanent refusal ends a save at
  once; the owner accepted on 2026-12-09 that a permanent `failed to update ref` is `LEASE_REFUSED` and retried. Asked
  with the other owner questions.

## Metrics and Anomalies

- Tokens: `30,414,099` (whole plan). Duration: `23,554` s wall clock (6 h 32 min).
- The merge took extra passes: one loop-back for an edited review-bot summary comment, one refused enqueue because the
  simplify step had run on an older commit (re-run, no change); the sonar-roundtrip looped back to execute once (TASK-9).
  Lesson candidates -006 to -013 record plan-marshall script failures during this run.
- The functional review closed as an operator override (two findings accepted), not as a clean close; both are inside
  the PR body's "Fixes from the bot reviews and Sonar".

## Routing and Merge Behavior

- Review: CodeRabbit and Sourcery participated; five review threads, fixed in-run (commits e1abcce and f321e2d, from the lessons' sources) and resolved. Re-read at
  2026-12-09T20:38Z (after the merge): `review-gate --pr-number 137` returns `unresolved_review_threads: 0`,
  `review_body_findings_total: 0`, `review_body_findings_handled: 0`, `merge_allowed: true`. The landing's four values
  were `unknown`; the re-read contradicts nothing. The handled count is not re-verified (the progress file is not read).
  The `ci pr comments` listing reports `unresolved: 8` of 20 records over the whole PR, against 0 open threads in the
  gate. The two counts are not reconciled here (the listing was not read record by record); the gate is the merge
  authority and the PR is merged.
- CI/merge: squash through the merge queue, PR state `merged`, merge commit `2f82075`; no conflict. Branch
  `feature/plan-02-core-leftovers`; `cleanup_owed=false`.
- Sonar: lane `sonar_open_new_issues` `unknown` by contract; its sonar step recorded `0` new-code issues; not re-read here.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] epic.md narrative reconciled (Decisions, Open Defects, Watches)
- [x] fold into the Open Defect "plan-marshall landing is incomplete" (`complete: false`: four keys)
- [x] thirteen candidate lessons dispositioned (5 promoted, 8 discarded)
- [x] resume anchor updated, `queue-view.md` regenerated

## Follow-Ups

- **Operator:** L2-3 is routed: PLAN-21 deliverable 6 (2026-12-10). The eleven plugin candidates below are sent to
  plan-marshall's `lessons-routing` inbox (`libraries-iteration-2-001` to `-011`, its PR #2128, 2026-12-10).
- **Owner question:** L1-3 (requirement text against the accepted `failed to update ref` limit).
- **Candidate lessons** (`plan-02-core-leftovers-001` to `-013`):
  - `-001` to `-005` (`git-core`) **promoted** as lessons `2026-12-09-20-001` to `-005`: rollback that catches by type inspects suppressed failures; a converted throwing path keeps the original outcome primary; guards over tree entries compare raw bytes; a result detail names its failing component; a structure test iterates the members. `-005` applies to the log-holder tests PLAN-03, PLAN-04 and PLAN-06 carry (HO-16): they start from `GitCoreLogMessagesTest` at `2f82075`.
  - `-006` to `-013` concern `plan-marshall` components (`manage-findings`, `manage-architecture`, `phase-6-finalize`, `automatic-review`, `phase-5-execute`, `platform-runtime`); `manage-lessons` refuses them here (`wrong_store`). **Discarded for this epic**; their text stays in the archived messages `inbox/archive/plan-02-core-leftovers/`. With PLAN-05's `-003`, `-004`, `-006` that is eleven candidates for the plugin's owner; the operator chooses whether to route them with the `lessons` verb.
- **Unplanned minors and infos:** L1-1, L1-2, L2-4, L2-5, L3-6, L3-9, L3-11, L3-13 above.
- **Open Defect:** the landing carried `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled` and `sonar_open_new_issues` as `unknown` (`landing-check: complete: false`), folded into the existing defect in epic.md.
