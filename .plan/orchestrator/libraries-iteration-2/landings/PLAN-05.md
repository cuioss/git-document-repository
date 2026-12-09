# Landing Analysis: PLAN-05 — `git-timestamp` leftovers

epic: libraries-iteration-2
workstream: WS-02
pr: #136 (merge commit `511858c`)

> Landing record for PLAN-05. Lane: `/plan-marshall` (plan `plan-05-timestamp-leftovers`, model `claude-sonnet-5-5`).
> Source: inbox messages `plan-05-timestamp-leftovers-001` to `-007` (2026-12-09), corroborated against git, PR #136
> through the CI abstraction, and the code at `511858c`. The message text is a lead; every claim below was checked.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. PLAN-26's findings, and the two untested `TimeStampTokens` branches | shipped-modified | L3-1 (eager HTTPS client in `from`) fixed: `TimestampTransport.java:273-281` builds at the first request and maps `IllegalStateException \| IllegalArgumentException` to `UNAVAILABLE`; `SharedHttpClient.java:109-135` publishes only through `compareAndSet`, so a failed build is not kept. L3-2 (JDK-rendering probe) fixed in `Rfc3161VerifyTest`. L2 `ProductionTransportTest` reported "no longer valid" (known gap HO-6). **Only one of the two branches was untested**: `shouldRejectTsaWhenAlternativeNamesUnparseable` already exists at `511858c^` (`Rfc3161VerifyTest.java:1145`), so the `CertificateParsingException` path was covered; the PR added the test for the `Der.DerException` branch only, and its body says so. |
| 2. EasyMock and log test (HO-12, HO-16) | shipped-as-specified | `git-timestamp/pom.xml` declares `org.easymock:easymock` in test scope as `git-core/pom.xml` does, with the 2026-12-07 approval comment. Mock sites: `Rfc3161ObtainTest.java:787` (`createMock`, verified) and `TestStoreProviders.java:81` (`mock`). `GitTimestampLogMessagesTest` checks prefix, range per level and uniqueness by reflection over the holder; it opens no document. |

Done-when: `verify` on the CI matrix: `build / conclusion` merged through the queue (PR state `merged`; per-job results not
re-read). `-Ppre-commit` rewrote two files, both in the footprint (the lane's claim, in the PR body; not re-run). Sonar: the
lane reports `0` (`sonar-roundtrip`, hotspots excluded); not re-read here, the Sonar project key is not in this ledger.

## Three-Layer Analysis

Read by one read-only leaf on `execution-context-level-3` (the `orchestrator.analyze` surface), one leaf for this landing
as the dispatch rule requires: reading merged code is the depth the rule exists for. By reading, no build, no test run, no
write. The orchestrator re-read these points at their `file:line` before recording them: `TimestampTransport.java:268-285`,
`SharedHttpClient.java:105-135`, `Rfc3161AnchorProvider.java:183-192` and `244-249`, `TestStoreProviders.java:70-90`,
`Rfc3161ObtainTest.java:810-822`, `TimeStampTokens.java:524-528`, `541-545` and `570-574`; and by `git grep` over the whole
tree: no caller of `SharedHttpClient.client(`, no `catch` of `Throwable`/`Exception`/`RuntimeException`/`Error` in
`git-timestamp/src/main`, no `niceMock`/`strictMock` in `git-timestamp/src`, `PersonDirectory` mock used only at
`Rfc3161AnchoringTest.java:157` with no `verify`, no `IllegalArgument` in `Rfc3161ObtainTest`. Points the leaf could not
settle by reading are carried as `not shown by reading`.

- **Dispatch:** one read-only leaf per landing — reason: full ship, merged code read on three layers.
- **Verdict:** layer 1 findings (1 minor, stale premise); layer 2 findings (2 minors); layer 3 findings (3 minors, 2 not shown by reading).
  No blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | Spec: "two untested branches PLAN-35 left in `TimeStampTokens`". Only the `Der.DerException` branch was untested at the base. | checked | refutes | `TimeStampTokens.java:526` (the `CertificateParsingException` catch), base test `Rfc3161VerifyTest.java:1145` at `511858c^` |
| L1-2 | Spec's "(543)" for the pre-check is a Javadoc line; the `DerException` catch is at 572. | checked | confirms (the branch exists) | `TimeStampTokens.java:543`, `572` |
| L1-3 | HO-12 and HO-16 agree with "a log test reads no document". | checked | confirms | `GitTimestampLogMessagesTest.java:62` |

Persisted verdict: none. L1-1 is a premise of the spec's prose, not a claim of its `## Claim Labels` section, so no corpus
claim addresses it; the spec is archived with this landing.

**Layer 1 verdict:** findings — 1 (L1-1, minor; the PR body reported the true state).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| L3-1 lazy client | `Rfc3161AnchorProvider.java:123-125`, `TimestampTransport.java:273-281`, `SharedHttpClient.java:109-135` | `Rfc3161ObtainTest#shouldReportUnavailableClientAtObtainNotAtFrom` (line 783): scripted context source throws once; asserts `from` OK, first obtain `UNAVAILABLE` with `CLIENT_UNAVAILABLE`, authority not contacted, log `GIT_TIMESTAMP-100`, second obtain OK, two context calls. Fails with an eager build and with a cached failure. | none | checked |
| L3-2 verify probe | `Rfc3161VerifyTest.java:1247` | the module's own assertions plus a contiguous-mask control | none | checked |
| `TimeStampTokens` branch | `TimeStampTokens.java:572` | `shouldRejectTsaWhenAlternativeNameExtensionUnreadable` via `TestCertificates.withAlternativeNameExtension` (`Rfc3161VerifyTest.java:1158`) | none | checked |
| EasyMock | `pom.xml:72`, `TestStoreProviders.java:81`, `Rfc3161ObtainTest.java:787` | n/a (test infrastructure) | none | checked |
| Log holder test | `GitTimestampLogMessagesTest.java:62-93` | range and uniqueness; fails if a record moves out of range or repeats | none | checked |

No changed file is unexplained: 13 files, all under `git-timestamp/`; `design.adoc` grew beyond the code-following edits (a
GDR-GEN-4 section, a test-doubles section, a failure-analysis subsection), all inside the module's own documents.

**Layer 2 verdict:** findings — 2 (both minor, listed below as M-1 and M-2).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| M-3 (L3-A) | `TimestampTransport.java:276` | a builder refusal or a TLS-context failure | Both become the one fixed detail; the cause is dropped (deliberate, GDR-NFR-3), so an operator cannot tell the two apart. What cui-http throws was not read. | minor |
| M-4 (L3-B) | `Rfc3161AnchorProvider.java:188` | reading the `obtain` Javadoc | `@throws` lists only `NullPointerException`; that any other build exception propagates is stated in `TimestampTransport.post` and `design.adoc:723` only. The owner rule asks to document what propagates. | minor |
| M-5 (L3-C) | `Rfc3161ObtainTest.java:817` | the second obtain fails to publish a handler | the `finally` call to `client().close()` reaches the scripted mock a third time and throws `AssertionError`, masking the first failure. Green path unaffected. | minor |

**Layer 3 not shown by reading:**
- L3-D: that `createHttpClient()` of cui-http returns one stable client, and what `HttpHandler.close()` releases, is shown only by the `assertSame` tests, not by reading cui-http. Up to N transient handler builds under contention are expected by design (`SharedHttpClient.java:122`).
- L3-E: the claim in `design.adoc:171-177` and `SharedHttpClient.java:60` that the JDK keeps a failed default `SSLContext` for the life of the JVM (cited to jdk21u sources) was not checked here. It matters only to the `usage.adoc:251` sentence "repeats until the JVM restarts"; the code retries on every request, which is correct either way.

**Layer 3 verdict:** findings — 3 minors; not shown by reading — 2 (L3-D, L3-E).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| Owner rule 2026-12-07 | No broad catch or throw | conforms | new catch is `IllegalStateException \| IllegalArgumentException` at `TimestampTransport.java:276`; `git grep` finds no broad catch in `git-timestamp/src/main`. `throws Exception` on test methods is a pre-existing pattern, not a catch or throw. |
| AGENTS.md Conventions | Expected outcomes are results; other exceptions propagate and are documented | conforms, with M-4 | `from` no longer throws for an unavailable TLS context. |
| Owner decision 2026-12-04 | No test verifies a document | conforms | `GitTimestampLogMessagesTest` reflects over the holder only. |
| AGENTS.md Conventions | One `LogRecord` holder, `CuiLogger` | conforms | Javadoc-only change in the holder. |
| AGENTS.md Conventions / HO-12 | EasyMock for simple doubles; approved in test scope, declared as `git-core` | conforms | `pom.xml:72`. |
| AGENTS.md Conventions | JSpecify, Javadoc on every public type and method, licence header | conforms | new members and new test file carry them. |
| AGENTS.md Build checks | `DomainTermAbsenceTest` | not shown by reading | no new public type; the rule needs a build. |
| CLAUDE.md | JGit/JDK claims name the version checked | conforms | the new JDK statements name OpenJDK 21 (the sources themselves: see L3-E). |
| Spec standing constraints | Only the module's own paths; `AGENTS.md`, requirements and `project.yml` untouched | conforms | `git show --stat 511858c`: 13 files, all in `git-timestamp/`. |

## Minors kept here (no deliverable)

Routed by the `consolidating` profile (Handling leftovers): no blocker, no major, no false claim, no test that cannot fail, so
nothing is planned.

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 The `IllegalArgumentException` half of the new catch has no test (the `IllegalStateException` half and "a failed build is not kept" are tested). The path is nearly unreachable: `TimestampConfiguration` already refuses a URL that is not `https`. The PR's "each with a test that fails without the fix" holds for the ISE path only. | minor | `TimestampTransport.java:276` |
| M-2 The `PersonDirectory` mock is never `verify`'d. "Any other call fails" rests on the `AssertionError` at the call site; a store path that swallowed it would pass. The lane's narrative says "strict mock", the code uses the default `mock(...)`, which rejects unexpected calls but checks no order. Stated once here; no corrective plan. | minor | `TestStoreProviders.java:82`, `Rfc3161AnchoringTest.java:157` |
| M-3 Cause dropped: one detail for two causes (deliberate, GDR-NFR-3). | minor | `TimestampTransport.java:276` |
| M-4 `obtain` Javadoc `@throws` omits propagation of other build exceptions. | minor | `Rfc3161AnchorProvider.java:188` |
| M-5 `finally` in the new test can mask the first failure. | minor | `Rfc3161ObtainTest.java:817` |
| M-6 The description of `GIT_TIMESTAMP-100` in `LogMessages.adoc:36-38` and `GitTimestampLogMessages.java:69-73` names the client case but still omits interruption and deadline, which emit the same record (single emitter `Rfc3161AnchorProvider.java:247`). Pre-dates the PR. | info | `Rfc3161AnchorProvider.java:247` |
| M-7 On an unbuildable JVM-wide TLS context every due anchoring check logs a WARN until restart (documented in `usage.adoc:251`). | info | `Rfc3161AnchorProvider.java:214` |

## Metrics and Anomalies

- Tokens: `17,519,552` (whole plan, from `generate`). The retrospective measured `1.74M` before 6-finalize closed and flagged it above the 1.2M warning level; the factor of ten between the two figures is not explained by the landing, so the larger figure is recorded as the lane's measurement, not as a verified one.
- Duration: `19,800` s wall clock (5 h 30 min).
- Anomalies: HEAD moved during finalize (two unpushed execute commits were rewritten to correct the `Co-Authored-By` trailers), which invalidated head-bound step records: `finalize-step-simplify` fired 5 times, `functional-review` 4, and `code-review`, `pre-push-quality-gate`, `ci-verify`, `automatic-review`, `sonar-roundtrip` twice each. Both automatic-review waits (`--timeout 180`) were moved to the background by the host (already recorded as lesson `2026-12-08-09-005`). One unrelated `git-store` `ConcurrentWritersTest` flake, disclosed in the PR body (known lesson `2026-11-22-21-001`).

## Routing and Merge Behavior

- Review: CodeRabbit (required) and Sourcery (optional) participated. Two inline findings, both valid and fixed in `91a1e3b` (usage guide and `obtain` Javadoc named one cause of `UNAVAILABLE`; the nice mock did not enforce the stated rule). Both threads resolved. CodeRabbit's re-review was refused for quota, so its last review is stale against the merged head; Sourcery approved the head. Re-read at 2026-12-09 (after the merge): `review-gate --pr-number 136` returns `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`, `merge_allowed: true`. The landing's three values were `unknown`; the re-read contradicts nothing. The handled count is not re-verified (the progress file is not read).
- CI/merge: squash through the merge queue, PR state `merged`, merge commit `511858c`; no conflict. Branch `feature/plan-05-timestamp-leftovers`; `cleanup_owed=false`.
- Sonar: lane `sonar_open_new_issues=0` at head `91a1e3b` (hotspots not counted); not re-read here.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] epic.md narrative reconciled (Decisions, Open Defects)
- [x] Open Defect for the incomplete landing (`complete: false`: three keys)
- [x] six candidate lessons dispositioned (1 promoted, 5 discarded)
- [x] resume anchor updated, `queue-view.md` regenerated

## Follow-Ups

Profile applied: `consolidating` (`standards/plan-profiles/consolidating.md`). Nothing becomes a deliverable and nothing is
appended to a staged plan.

- **Candidate lessons** (`plan-05-timestamp-leftovers-001` to `-006`):
  - `-002` (a nice mock cannot enforce "any other call fails") **promoted** as lesson `2026-12-09-17-001`, component `git-timestamp`; it applies to the EasyMock conversions still to come in PLAN-03, PLAN-04 and PLAN-06.
  - `-001` (list every mapped cause of an outcome) **discarded** as a recurrence of `2026-12-06-20-003`.
  - `-005` (the 180 s review-bot wait is backgrounded by the host) **discarded** as a duplicate of `2026-12-08-09-005`; this is its second occurrence.
  - `-003` (invented `qgate query` verb), `-004` (list the log catalogue when a fix reuses a log record) and `-006` (derive commit trailers from the runtime stamp) concern `plan-marshall` components; `manage-lessons` refused to file them here (`wrong_store`: this repository does not own the bundle `plan-marshall`). **Discarded for this epic**; their text stays in the archived messages `inbox/archive/plan-05-timestamp-leftovers/` for the owner of the plugin. Operator's choice whether to route them to that repository with the `lessons` verb.
- **Unplanned minors:** M-1 to M-7 above.
- **Open Defect:** the landing carried no `unresolved_review_threads`, `review_body_findings_total` or `review_body_findings_handled` (`landing-check: complete: false`), see epic.md.
