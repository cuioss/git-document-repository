# Landing analysis: PLAN-38, the transport of `git-core` holds what its documents claim

epic: libraries-iteration-2
workstream: WS-08
pr: #248

- Pull request: #248, merged through the merge queue as `09794847` on 2026-12-26 00:16 UTC (head `d8a9e9a3`, 22 files,
  +2385 / −124, one PR).
- Run: `/land-spec`, runbook lane `rb-38-transport-holds-its-claims`, Fable 5.2, effort not named, plugin 0.1.2319.
  Landing message `rb-38-transport-holds-its-claims-001` (landing-check: complete except `total_tokens`, which the lane
  sends as `unknown`).
- Re-read at 2026-12-26 09:48 UTC, after the merge: `merge_allowed: true`, 0 unresolved threads; on the merge commit
  `build (25)`, `build (27)`, `sonar-build`, `conclusion` and Scorecard pass. Sonar: the analysed revision is the head
  `d8a9e9a3`; the count of open findings is `undecidable` after the merge (`head_revision_unavailable`), so the lane's
  `0` is not re-verified. The gate counts 0 review-body findings against the run's 2: the known parser gap,
  `undecidable` by the rule of the landing-payload spec; the lane says so itself.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`JRO` = `git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java`, `T/` =
`git-core/src/test/java/de/cuioss/git/document/core/`, `design` = `git-core/doc/design.adoc`; at `09794847`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | Only the credentials of the call authenticate (CORE-A-5, NEW-CORE-A-1) | shipped-as-specified, with m3 | `JRO:1820-1827`, `:1954-1957`; `T/UrlUserInformationEndToEndTest.java:226-251`; NEW-CORE-A-1 by the guide |
| 2 | The certificate check (CORE-A-7; owner: ignore `http.sslVerify` in code) | shipped-as-specified | `JRO:1737-1773`, `:1884-1887`; `T/CertificateCheckEndToEndTest.java:264-314` |
| 3 | Invalid configuration and Git variables (CORE-A-3, -4, -9) | shipped-as-specified | `JRO:395`, `:420`, `:512-521`, `:1008`, `:1068`, `:1141-1164`; `T/GitConfigurationFailuresTest`, `T/GitEnvironmentVariablesTest`; the `UncheckedIOException` branch (`JRO:1972-1975`) has no test, as the `*Fixed:*` line says |
| 4 | A cached commit is complete (CORE-A-2, -10) | shipped-as-specified, with m1 and m2 | `JRO:1041-1059`, `:1095-1098`; `T/IncompleteCacheTest.java:137`, `:195`; no depth-1 fetch |
| 5 | A leased push (CORE-A-1, CORE-A-8; owner: add the three texts) | shipped-as-specified, with m4 to m6 | `JRO:916-920`, `:987-989`, `:318-320`; `T/PushRemoteRefTest`, `T/LostRaceOverHttpsTest` |
| 6 | Documents | shipped, with m2 to m9 | ten `*Fixed:* #248` lines in `doc/quality-report/git-core-transport.adoc`, no other finding marked; `README.adoc` untouched |

All 22 files of the diff are explained by a deliverable.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only; it read JGit 7.8.0 sources
(8.0.0 is not on the machine) and reports no write. Verdict: **layer 1 sound, two hypotheses not shown by reading;
layer 2 implemented, one test arm that cannot fail; layer 3 no blocker, no major, minors.** The orchestrator re-read
m1 to m7 and the conformance point on `design:785` at their lines.

### Layer 1 — Specified

- The four OBSERVED claims held at `0ea9c38f`: checked, confirms. Already `corroborated`.
- The two hypotheses (the environment can be left out; JGit checks the graph of a wanted commit it holds): the lane
  names `BaseRepositoryBuilder.java:512-561` and `FetchProcess.java:199`, `:441-463` of JGit 8.0.0. JGit 7.8.0 agrees
  with both; 8.0.0 was not read: not shown by reading. The settled `unverifiable` stands.
- Two wordings of the spec did not fit the owner's answers: deliverable 2 asks `extending.adoc` to say the provider is
  also asked to trust a certificate, and the built answer is that it is never asked; the title of deliverable 1 is wider
  than the code (m3).

### Layer 2 — Implemented

- Every deliverable and readable Done-when traces to code and to a test that can fail. `pushInsteadOf` and a push URL
  with user information are named in `design:175-190` and have no test.
- **m1, a test arm that cannot fail:** `T/IncompleteCacheTest.java:166-190` (`pinDecides`). The comment says `OK`
  proves no contact, but the unpinned arm of the same test shows that a contacted remote also answers `OK`, because the
  cache is complete. The no-contact case is covered by `T/JGitCacheRepositoryTest.java:286` (a remote that is gone).
  Re-read.
- Run-only conditions (CI matrix, red runs before each fix, `verify -Ppre-commit`) are not shown by reading; CI is green
  on the merge commit.

### Layer 3 — Correct

- No blocker and no major.
- Sound by reading: user information is refused on every transport path and no detail or log line carries it; the
  wrapper answers every yes/no item with no and passes every other item; no builder reads the environment; fetch,
  completeness walk, commit check and pin run in that order; `remoteRef` is checked before anything opens; the texts are
  compared whole and the retries of `git-store` are bounded.
- Not shown by reading: whether a checked `CorruptObjectException` of the completeness walk ends as `UNREACHABLE`
  instead of `FAILED` (`JRO:1066`, JGit 7.8.0 wraps it in a `TransportException`); a concurrent `fetchCommit` of one
  commit (`JRO:1199`); whether one of the three new texts can answer a push that lost no race (hidden references).

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|---|---|---|
| No raw broad catch or throw | conforms | no hit in `git-core` main sources |
| Only a test method declares `throws Exception` | deviates | private helpers: `T/LostRaceOverHttpsTest.java:201`, `T/PushRemoteRefTest.java:68`, `T/UrlUserInformationEndToEndTest.java:173` |
| Results for expected outcomes | conforms | the new refusals are `GitResult` |
| Reads through `RepositoryReader` | conforms | `JRO:1051`, `:1084-1085` |
| GDR-NFR-3 | conforms | `JRO:191`, `:347`, `:1956` |
| No test reads a document | conforms | the new tests read their own fixtures |
| Documents state the current state only | deviates | `design:785` ("replaces the limit the owner accepted on 2026-11-24"), older than the plan, in a paragraph it rewrote |
| A finding fixed in part says what is left | deviates | m4 |
| Design text under its own requirement | deviates | the environment is GDR-CORE-1 (`git-core.adoc:18-19`), its design under GDR-CORE-2 (`design:228-245`) |
| JGit statements name the version | conforms | 8.0.0 named |
| No dependency, `.github/project.yml` untouched | conforms | diff |

## Minors kept here (no deliverable)

- m1: the test arm above.
- m2 `design:908`: "A bare cache repository holds single commits fetched by id" is the sentence CORE-A-10 quotes as
  false; it is unchanged, and only the new section below says that the history comes along. Re-read.
- m3 `doc/requirements/git-core.adoc:34`, `doc/quality-report/git-core-transport.adoc:96`,
  `RepositoryOperations.java:143`: "only the credentials of the call authenticate a transport" is unqualified, while
  `http.extraHeader` and `http.cookieFile` of a user configuration are still sent (`design:863-869`; CORE-A-13, low,
  open at `git-core-transport.adoc:479`). Re-read.
- m4 `doc/quality-report/git-core-transport.adoc:284`: the `*Fixed:*` line of CORE-A-8 does not say what is left: a
  JGit remote that denies non-fast-forward updates answers a reference created meanwhile as a non-fast-forward, so that
  push stays `REJECTED` (`design:741-742`). Re-read.
- m5 `git-store/doc/design.adoc:541-543`: the list of lost-race texts holds the earlier six; the three new ones are
  missing. Outside the declared surface. Re-read.
- m6 `JRO:1357-1370`: the Javadoc of `toPushResult` names `failed to lock` as the answer of JGit and omits the three
  new constants. Re-read.
- m7 `JRO:1051` with `RepositoryReader.java:421-426`: `RepositoryReader.read` wraps the whole fetch, not only the
  completeness walk. A `ClassCastException`, `ArrayIndexOutOfBoundsException` or `DateTimeException` from anywhere
  inside, the caller's credentials provider included, ends as `FAILED` naming a corrupt object instead of propagating.
  Re-read.
- m8 `GitOutcome.java:68-78`, `git-core/doc/usage.adoc:463-465`: the causes of `REFUSED_BY_POLICY` do not name user
  information in a transport URL or a refused `remoteRef`.
- m9 `design:964`: the new heading "A Repository JGit Cannot Open" stands before the 16 MiB text of `readFile`
  (`:978-1000`), which now reads as part of it. `design:200`: "against the trust store of the JVM" does not hold when
  the application replaced the default socket factory (SEC-A-4, low, open).
- info: the low findings CORE-A-22 (`design:785`), CORE-A-17 (`extending.adoc:78`) and CORE-A-13 lie in places the plan
  rewrote and stay open. The "always trust" path of SEC-A-4 (`security-boundary.adoc:208-210`) looks closed by #248 and
  is unmarked, as the spec requires.
- The lane's residue: NEW-CORE-A-1 is answered by a document only; a pin written onto an incomplete commit by
  something other than the current `fetchCommit` counts as complete (the design names it).

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: setup, implement, build-gate, self-review (clear), pr, reviews, merge: all done.
- Reviews: CodeRabbit, two review-body findings and the inline threads, all handled; no full review saw `d8a9e9a3`
  (verified in the thread). Sourcery did not review (allowance used up).
- The lane read the spec from the ledger worktree: the path of the emitted command does not exist in the main checkout.
- `executor-skew` answered `skew` (executor 0.1.2319, lane 0.1.2327 to 0.1.2329); the run continued.
- The number for the `*Fixed:*` lines was taken by #247 before the pull request was opened; corrected in the next push.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-34 and PLAN-39; only `AGENTS.md` was shared with PLAN-34.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-38: `shipped`, `pr` = `#248`, `landing` = `landings/PLAN-38.md`, plan id
  `rb-38-transport-holds-its-claims`; message archived; row and spec archived.
- The landing-record defect extended (#248: 2).

## Follow-Ups

- None planned by the profile: no blocker and no major. m1 is a test arm that cannot fail whose case another test
  covers; the orchestrator records it as minor and names it to the operator.
- The rows of CORE-A-7 (`doc/quality-report/README.adoc:254`) and CORE-A-8 (`:275`) are marked in the quality-report
  plan staged after PLAN-39 landed; that plan can take m4 and the mark of SEC-A-4.
