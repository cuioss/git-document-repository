# PLAN-23 landing: allowed signers scoped by path

epic: libraries-iteration-2
workstream: WS-06
PR: cuioss/git-document-repository #161 (`c4fcfe23`), merged through the merge queue; base `14ab52b8` (53 files, +6074/-347)
message: `plan-23-signers-scoped-by-path-010.md` (nine candidate lessons before it; `landing-check`: `effort`, `review_body_findings_total` and `review_body_findings_handled` are `unknown`)

## Deliverable fidelity vs spec

| Spec deliverable | Fidelity | Note |
|---|---|---|
| 1 Decision and requirement | shipped-as-specified | The owner answered (a)-(c) and seven further questions q4-q10 through the question tool; they are in `doc/concepts/identity-and-signing.adoc` (129-189) and `GDR-STORE-26` in `doc/requirements/git-store.adoc`. The store does not stop at "the last good commit" only: it holds the branch (see D3). Audit Notary's answer to (c) is in the PR description and `git-store/doc/usage.adoc`; the operator sends it back. |
| 2 Path scope in the verification | shipped-modified | `AllowedSigners` reads `paths="..."` (malformed: the file is unreadable, detail `line n: reason`, never key, principal or path), `SignatureVerification.Reason.OUTSIDE_PATHS`. The spec said anchor verification applies it **unchanged**; it does the opposite: paths on an anchor key are `MALFORMED` (`readAnchor`, `AllowedSigners.java:456-471`; `SignedAnchorProvider.verifier` throws for a restricted signer set). Recorded as a `GDR-STORE-18` bullet. |
| 3 The store's reaction | shipped-modified (beyond the spec) | New package-private `BranchHold` moves the clone's `refs/heads/<branch>` to the commit before an offender on every open and fetch, refuses saves and finalizes onto a held branch, makes no checkpoint while a branch is held (q6), holds a commit above 16 MiB while a key is restricted (q10, new `HeaderOnlyReader`), and refuses to push a commit of the store's own that it would hold. Decisions q3, q6, q10 are recorded; the refusal to push the store's own commit is not one (the requirement says so itself). |
| 4 Documentation | shipped-as-specified | design, usage (worked example names its tests), extending, README, LogMessages, `AGENTS.md`. |

Added, unplanned: `StoreSchedules` (public) with `StoreWriter.schedules()`; `StoreWriter.fetchPeriodically` and `anchorPeriodically` are gone, **breaking, Audit-Notary must change its calls**. `InCoreMerger` in `git-core` returns `FAILED` for trees the merger refuses and offers public `InCoreMerger.attempt` (operator's choice in the plan per the narrative; not in the ledger). `general.adoc` and `git-core/doc/design.adoc` describe it.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, reason: 53 files and 6,000 lines of a merged read, separate context from every other landing). No build, no test run.
**Verdict: no blocker. Layer 1: two minor findings (beyond-the-spec behaviour; an unrequested breaking API move). Layer 2: one minor (requirement text outside the declared surface and not on the owner's word) and test gaps. Layer 3: two major, three minor, none a defect that loses data.**

Re-read by the orchestrator at `c4fcfe23` (column "re-read").

### Layer 3 — Correct

| id | severity | finding | re-read |
|---|---|---|---|
| L3-1 | major | While a branch is held every fetch and every save/finalize attempt re-verifies the **whole** history: `decision()` passes the held tip as the base, the offender is always after it, so `BranchHold.java:619-621` returns `decide(fetched, null, signers)`. One signature verification and one tree diff per commit, memory O(history) (chain, offence maps, two `RevWalk` pools), up to three times on a lost swap (`hold()` 469-478). Trigger: a held branch on a long history with `fetch.interval` set. Effect: CPU and heap grow with history on every periodic fetch for as long as the hold lasts. No test covers repeated fetches while held. | yes |
| L3-2 | major | The restore rule for an offending two-parent merge is a hand-written copy of `git-core`'s merge in `git-store`: `merged` (815-837), `threeWay`, `mergeBases`, `baseEntries` (876-906), the empty-tree base (851-854), and a private `entries` tree reader (917-953). Only the refusal catch is shared. This is the per-module copy the owner's repository-pattern rule forbids. A divergence (file/directory clash, mode-only change; `merged` sees files only) makes the hold release or keep a hold on a different state than `InCoreMerger.merge` would. The tests pin the cases the author thought of. | yes |
| L3-3 | minor | `BranchHold.refused` (849) runs a real merge to answer a yes/no question: it inserts the empty tree and, on a clean merge, the merged tree into the clone, so a read/check path writes unreachable objects; if `parseCommit` or the insert throws before `merge`, the merger created at 849 is never closed. | yes |
| L3-4 | minor | `SignedAnchorProvider.verifier` throws `IllegalArgumentException` for restricted signers (172-174), a condition the public `AllowedSigners.read` still lets a caller produce (only `readAnchor` refuses). An expected, caller-reachable outcome that is an exception, not a result. Javadoc names it. | yes |
| L3-5 | minor | `InCoreMerger.attempt` (225) catches `IllegalStateException | IllegalArgumentException`: specific types, rule met, but the net is wider than the three documented JGit 7.8.1 refusals; any other ISE/IAE (a closed inserter, a JGit bug) becomes a "refusal" and `BranchHold.refused` then silently takes the first-parent rule. | yes |
| L3-6 | minor | No checkpoint is made while any branch is held and the only trace is a `debug` line (`AnchorEngine.java:412`); the `WARN` `BRANCH_HELD` is logged once, on a change. An unresolved hold stops anchoring indefinitely with nothing at `WARN`. | not re-read |
| L3-7 | minor | A commit with no parents counts every file as changed (`SignatureVerification.java:555-568`); a shallow-boundary commit of a restricted key can be listed as `OUTSIDE_PATHS` by a CI run of `VerifySignatures` on a shallow checkout. The store never clones shallow. Not shown by reading whether the list appears before `INCOMPLETE`. | no |
| L3-8 | info | `HeaderOnlyReader` (63) opens a second lookup per commit; its constructor leaks the first reader if the second `newObjectReader` throws. Boundary `> BLOB_LIMIT` consistent. | no |

Not shown by reading: a race-free proof across two writers on one clone (state is under the clone's transport lock, `holds` is a `ConcurrentHashMap`; no deadlock found, `MOVE_ATTEMPTS = 3` bounds the retry); the JGit-version behaviour; `verify -Ppre-commit` (3495 tests), CI and Sonar (read from the provider below).

**Layer 3 verdict:** findings — 2 major, 5 minor, 1 info.

### Layer 1 — Specified

| id | severity | claim | re-read |
|---|---|---|---|
| L1-1 | minor | Deliverable 3 asked for "stops at the last good commit"; the build moves the clone's branch, refuses writes, suppresses checkpoints and refuses the store's own push. Decisions q3, q6, q10 cover most; the refusal to push the store's own commit is not an owner decision. The spec does not describe any of it. | yes |
| L1-2 | minor | `StoreWriter.fetchPeriodically`/`anchorPeriodically` moved to the new public `StoreSchedules`: no deliverable, no owner decision, no stated reason in the PR body or the docs. Allowed before 1.0; documented in `usage.adoc`, README, design, LogMessages. | yes |
| L1-3 | info | Spec premises hold: the options parser refused an unknown option; no reading path stopped at a commit before. Both persisted `corroborated` at `c4fcfe23`. The spec's "anchor verification applies it unchanged" did not hold (D2). | yes |
| L1-4 | minor | The restriction does not hold for what is read through tags or notes: `FETCH_REF_SPECS` still mirrors `refs/tags/*` and `refs/notes/*` unchecked and the hold covers branches only (owner q9; `design.adoc` 1927-1929). A restricted key's holder can push a version tag at an offending commit and the snapshot and anchoring read it. Accepted and documented. | yes |

### Layer 2 — Implemented

| Deliverable / claim | Trace | Test that can fail | Unexplained or unborne | Verdict |
|---|---|---|---|---|
| D2 inside/outside/unrestricted | `SignatureVerification.java:402-419` | `SignatureVerificationTest` restricted inside/outside | none | checked |
| D2 malformed restriction | `AllowedSigners.java:456-471,579-595` | `AllowedSignersTest.refusedPaths` (643-655) asserts `line 2: <reason>`, no principal, key or path | none | checked |
| D2 anchor key refuses paths | `AllowedSigners.java:456-471`, `VerifyAnchors.java:128` | `anchorFileTakesNoPaths`, `VerifyAnchorsTest.restrictedAnchorKeyExitsTwo`, `SignedAnchorProviderTest.Obtain.verifierRefusesRestrictedSigners` | none | checked |
| D3 third commit offending | `BranchHold.java` | `BranchHoldTest.heldOnOpenAndFetch` (422-461), real `LocalRemote`, asserts the held record, tip, index, fetched tip, no path/principal/key in the log | none | checked |
| D3 merge restoration | `BranchHold.java:815-906` | clean three-way 1349, both parents 1382, octopus 1470, refused 1522, two names 1933, mode 1978, stacked 1553, carried-in 1597, truncated tree 1812 | named scenarios; correctness for every tree shape not shown by reading (L3-2) | checked |
| "also for git-forms and git-directory readers" | `CloneOpening.java:169`, `MainTip.java:75` | none in those modules; holds by construction (they read the writer's `refs/heads`) | claim not pinned by a test there; a fetch by writer B is not propagated to writer A's index (per-writer hold state) | checked |
| Requirements | `general.adoc:115-119`, `git-core/doc/design.adoc` | no test verifies a document (conforms) | `general.adoc` and git-core text changed outside the declared surface and not on the owner's word | checked |

Test gaps (minor): the 16 MiB hold is tested only at `BLOB_LIMIT + 1`; no repeated fetch while held (L3-1); no sibling-prefix case (`dir/` vs `dirx/`) in `AllowedSignersTest.pathsParsed`; no fetch-by-writer-B test.

**Layer 2 verdict:** findings — 1 minor, 4 test gaps; no test that cannot fail was found.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|---|---|---|---|
| owner 2026-12-07 | no broad catch or throw | conforms | none of `Throwable`/`Exception`/`RuntimeException`/`Error` in `git-store`/`git-core` main; specific catches only (`BranchHold.java:220,375,455,857-861,949-951`, `InCoreMerger.java:225`); L3-5 notes the width of the last |
| AGENTS.md | expected outcomes are results | deviates | `SignedAnchorProvider.java:172-174` (L3-4) |
| GDR-NFR-3 | no key, principal or path in a message | conforms | constant reasons plus `line n`; `toString` prints counts; `BranchHoldTest.heldOnOpenAndFetch` asserts the log |
| owner 2026-12-04 | no test verifies a document | conforms | no `.adoc` read in the added test lines |
| owner repository pattern | one shared implementation in git-core | deviates | `BranchHold.java:815-906` (L3-2) |
| owner 2026-12-13 | requirements change only on the owner's word | deviates | the push-refusal of the store's own commit and the `general.adoc` merge-failure list |
| spec | breaking changes before 1.0 allowed | conforms | PR body names the `StoreSchedules` move |
| ADR-0011 | no domain term in a public type name | conforms by reading (the ArchUnit test not run) | `StoreSchedules`, `HeldBranch`, `Attempt`, `OUTSIDE_PATHS` |
| AGENTS.md | `CuiLogger`, one `LogRecord` holder with its test | conforms | `GitStoreLogMessages` ids 11 and 115, `GitStoreLogMessagesTest.holdMessages` |
| AGENTS.md | JPMS, `@NullMarked`, Javadoc on every public method, no dependency, no `.github/project.yml` | conforms | no `pom.xml` and no `project.yml` in the diff |
| AGENTS.md Build | `verify -Ppre-commit` the gate, CI 21/25/27, Sonar | not shown by reading | the lane reports 3495 tests with nothing rewritten (see metrics) |

## Minors kept here (no deliverable)

L3-3, L3-4, L3-5, L3-6, L3-7, L3-8, L1-1, L1-2, L1-4 and the four test gaps above stay in this record under the `consolidating` profile. L3-3 (garbage objects, unclosed merger) is removed with L3-2 when the restore rules move to `git-core`; the deliverable below carries that.

## Routing

- **L3-1 and L3-2 (two majors)** are one deliverable, number 6, appended to the staged **PLAN-24** (`WS-06`, the plan that follows this one on the store's reading side, 5 of 6 before, 6 of 6 now); its surface gains `BranchHold`, `BranchHoldTest`, `InCoreMerger`, `InCoreMergerTest`. Handled by `corpus append-deliverable`, Done-when linted (0 findings). No other staged plan that touches the store had room under the cap of six (PLAN-21 and PLAN-25 are at six; PLAN-17 is in flight).
- **Owner decisions owed** (nothing is applied until the owner answers): (a) confirm or reverse the refusal to push the store's own commit (GDR-STORE-26); (b) confirm the `general.adoc` and `git-core/doc/design.adoc` edit for `InCoreMerger.merge` returning `FAILED` for malformed trees (a behaviour change from a throw); (c) confirm the `StoreSchedules` move or ask for it back (breaking for Audit-Notary).
- **Operator sends to Audit Notary**: the answer to the spec's question (c) (hold, not stop), and the breaking change `writer.schedules().fetchPeriodically(...)` / `writer.schedules().anchorPeriodically(...)`.

## Metrics, review and anomalies

- Landing facts: `total_tokens` 97,707,432 and `total_wall_seconds` 137,086 (38 h); model `claude-sonnet-5-5`; effort `unknown`. The plan's own retrospective (candidate lesson -008) reports **17.3M** tokens against a 2.5M anchor and 13.3M in finalize: the two figures differ by about 5.6 and are not reconciled here, one of them is a different population.
- Review state, re-read from the provider: `review-gate` PR #161: 0 unresolved threads, 0 review-body findings, `merge_allowed: true`, matching the landing's 0 threads; the landing's two review-body counts are `unknown` and the re-read gives 0 and 0 (`handled` not re-verified: the progress file is not read). CI at the merge head: `build / conclusion` pass, Java 21, 25, 27, `sonar-build` and `quarkus-alignment` pass; Sonar 0 per the landing. CodeRabbit's hourly allowance ran out after its review of `26e66a40`: the three last pushes (`26e66a40`, `fab6b469`, `28daa1a2`) had only delta rounds, and the lane's candidate lesson -008 says that finalize marked four review steps done within two seconds, without a dispatch, in the last three cycles after production-code changes (the race fixes in `CloneOpening`, `fab6b469`). That is a finding about the lane (candidate lesson -008, plan-marshall).
- The `verify -Ppre-commit` run: the PR test plan states 3495 tests and no source rewritten; the landing record does not name the commit it ran on (candidate lesson -006).
- Declared surface: 30 files declared, 53 changed. Of the 23 undeclared files, the undeclared **directories** are `git-core/` (3 files: `InCoreMerger`, `JGitRepositoryOperations`, `InCoreMergerTest`, plus `git-core/doc/design.adoc`) and `doc/requirements/general.adoc`; the rest are git-store files the spec declared at directory level.

## Routing and merge behaviour — PLAN-17 collision

PLAN-17 and PLAN-23 were emitted together on the operator's word with a predicted overlap of weight 4 (the declared `git-store` directories). The measured overlap is **25 files** (`StoreIndex`, `StoreEvents`, `StoreWriter`, `ListenerDispatch`, `CommitListener`, `IndexContributor`, `CloneSchedules`, `FetchSchedule`, `AnchorSchedule`, `AnchorProvider`, `ExplicitSave`, `DocumentFinalization`, `GitStoreLogMessages`, their tests and the docs). A trial merge of PLAN-17's branch (head `ffc9f8bb`, based on `14ab52b8`, 34 commits ahead of `main`) with `main` at `c4fcfe23` conflicts in **9 files, 7 of them sources** (`CommitListener`, `GitStoreLogMessages`, `IndexContributor`, `ListenerDispatch`, `StoreEvents`, `StoreIndex`, `StoreWriter`; and `design.adoc`, `LogMessages.adoc`). The overlap was predicted and accepted, not an under-declared surface; the evidence for the next pairing is that a declared `git-store` **directory** shared by two plans meant file-level conflicts in the dispatch and index files. PLAN-17 moved `periodicFetch`/`scheduledDueCheck` semantics, PLAN-23 moved `fetchPeriodically`/`anchorPeriodically` into `StoreSchedules`: the PLAN-17 lane must merge `main` before its pull request can merge.

## Reconciliation

- Row `PLAN-23`: `shipped`, `pr` `#161`, `landing` `landings/PLAN-23.md`, `plan_marshall_plan_id` `plan-23-signers-scoped-by-path`.
- Claims persisted: `corroborated` for the two hypotheses (claims 2 and 3) at `c4fcfe23`.
- Candidate lessons: nine messages, dispositions in `epic.md`'s decision entry.
