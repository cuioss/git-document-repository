# Landing Analysis: PLAN-26 — git-timestamp hardening (the leftovers of PLAN-17)

epic: libraries-initial-implementation
workstream: WS-05
pr: #88 (https://github.com/cuioss/git-document-repository/pull/88), merged through the merge queue as `1c4d3e75632d1653e9207db35845efb00a19b5d9` on 2026-11-30

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-11-30 from the landing message `plan-26-git-timestamp-hardening-016`
> (the plan's inbox message), corroborated against git, the PR through the CI abstraction and the merged code. The message is a lead, not a fact;
> what follows states what was checked. The landing message was INCOMPLETE (`landing-check`: `unresolved_review_threads`, `review_body_findings_total` and
> `review_body_findings_handled` are `unknown`); the three numbers are re-read below.

## Deliverable Fidelity vs Spec

The spec staged three deliverables (`deliverables_total: 3`); the landing reports four (`deliverables_total=4`, `deliverables_done=4`). The fourth is not a spec
deliverable: it is the move of the transport onto one shared `cui-http` client, which the PR body names as part of the approach and which follows from the owner's
decision of 2026-11-30 (see L1-1). Every deliverable traces to code and to tests (layer 2).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Pin every verification rule of `TimeStampTokens` with a test that fails when the rule is removed (`messageDigest`, `contentType`, single signer, weak algorithms, EKU, RSA, `sid`, production transport) | shipped-as-specified | `Rfc3161VerifyTest` 574-832 (attribute, signer, algorithm, EKU, RSA and `sid` cases, on the extended `TestTimestampAuthority` builder); `ProductionTransportTest` 41 runs `obtain` in a child JVM with a PKCS12 trust store |
| 2. Fix the defects: (a) path constraints for a directly trusted signer, (b) the `tsa` name, (c) algorithm parameters (RSASSA-PSS), (d) `toString` host, (e) unbounded stored proof, (f) client per provider, (g) `javax.net.debug` guard | shipped-modified | (a) `TimeStampTokens` 768-781: a self-issued trusted signer is validated as a path of itself, a trusted signer issued by another certificate keeps the validity-only branch (the owner's decision, L1-2); (b) 488-542; (c) `TimeStampRequests.algorithmIdentifier` 550, `TimeStampTokens.plain` 473-478; (d) the specification sentence was corrected (decided by the owner on 2026-11-30); (e) `Rfc3161AnchorProvider` 262, `MAX_REPLY_BYTES` 1 MiB; (f) `SharedHttpClient` 58-130; (g) `TimestampTransport` 230-232, 400-410 |
| 3. Documentation: the TLS trust decision, the limits | shipped-as-specified | `git-timestamp.adoc` 78 (JVM default trust, TLS 1.2/1.3, host name verified), 219-223, 233-234 |
| (landing: 4th) the shared `cui-http` client | shipped-unplanned | `SharedHttpClient`, `git-timestamp/pom.xml` 37-40, `module-info.java` 38-41 (`requires de.cuioss.http`), `general.adoc` dependency paragraph |

Added-unplanned files: `README.adoc`, `AGENTS.md` and `general.adoc` (they follow from the `cui-http` decision); blank-line formatting in six test files and four main files
(the pre-commit gate); `Der.CONSTRUCTED_NULL` (supports 2(c)). No `git-store` file and no `.github` file is touched (27 files in the diff).

## Three-Layer Analysis

The landing was read on three layers by one read-only `execution-context-level-3` leaf on the `orchestrator.analyze` surface (resolved level `level-3`, source
`plan.effort`), with its own context. The reading is **by reading, no build, no test run, no write**. The orchestrator re-read the points marked **re-read** at
their `file:line` in `1c4d3e7`; every other point is the leaf's report, recorded as a lead.

- **Dispatch:** one read-only leaf per landing — reason: 27 changed files (3,467 insertions) in a cryptographic verification path is the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (three minors, two info); layer 2 clean (all deliverables trace to a test that can fail; one tightening beyond the spec, one coupling); layer 3 findings — **no blocker, no major**, two minors.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The standing constraint "no new dependency, the module stays on its own DER/CMS reader" (spec 94) was overtaken by the owner's `cui-http` 3.2 approval of 2026-11-30, so the staged spec was stale at landing | checked | confirms | spec 94; `general.adoc`, `git-timestamp/pom.xml` 17-23 (leaf) |
| L1-2 | Deliverable 2(a) "apply the same constraints on both branches" cannot be met for a trusted signer issued by another certificate (it has no path to itself); the landing narrowed it to self-issued signers as an owner decision | checked | refutes | spec 43; **re-read** `TimeStampTokens.java` 762-790 (the two branches) |
| L1-3 | The Done-when asks a test that fails at `729ca28` for every behaviour fix, unsatisfiable for the decision items (d), (f) and the documentation deliverable 3; the spec states no alternative acceptance | checked | refutes | spec 112 (leaf); consistent with the landing's "not reproduced" |
| L1-4 | The spec lists three deliverables, the landing four | not_shown_by_reading | none | spec 26-76; PR body names the shared client as part of the approach |
| L1-5 | The Done-when counts open new-code issues plus hotspots plus the manual `java:S2143` dismissal, while the landing reports the narrower `sonar_open_new_issues=0` | not_shown_by_reading | none | spec 114 |

**Layer 1 verdict:** findings — 3 minors (L1-1 to L1-3), 2 info. The spec is of a shipped plan and its claims (0 to 2) stand `corroborated` at `729ca28`; no verdict is persisted from this layer.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 verification rules | `TimeStampTokens` 364-371 and the rules around it | `Rfc3161VerifyTest` 574-832: removing the `messageDigest`/`contentType` check fails them (`ATTRIBUTES_MISMATCH`) | none | checked, confirms |
| D1 production transport | `TimestampTransport`, `SharedHttpClient` | `ProductionTransportTest` 41: OK for a named authority, UNAVAILABLE with zero exchanges for a wrong host and an untrusted CA, OK for a second authority. **Coupling (minor):** the child JVM is started with `-cp java.class.path`, so the test depends on the surefire class-path run (pom 102-107) and would break on a module-path run | none | checked, minor |
| D2(a) | `TimeStampTokens` 768-780 | `Rfc3161VerifyTest` 882 (a 512-bit RSA self-issued signer untrusted directly and through a CA path); skipped by `assumeTrue` when the JVM does not disable that key size | **beyond the spec (minor):** a self-issued signer signed by another key is now `UNTRUSTED` even when the operator lists that exact certificate; this tightens what the direct branch accepted at `729ca28`; tested (`Rfc3161VerifyTest` 925) and documented, not named in the spec | checked, minor |
| D2(b) to (g) | see the table above | `Rfc3161VerifyTest` 946-1370, 1383, 1418, 1472; `Rfc3161ObtainTest` 714-778 | none | checked, confirms |
| D3 | `git-timestamp.adoc` 78, 219-234 | not applicable (documentation) | none | checked, confirms |
| Lane claims | `sonar_open_new_issues=0` cannot be checked against the diff; the `java:S2143` on the `Date` use in `TimeStampTokens` 770 and 783-807 is still in the code | | the JDK-21 wording of the narrative matches `git-timestamp.adoc` 233-234; the Java 21 CI result is not in the diff | not_shown_by_reading |

**Layer 2 verdict:** clean for the four deliverables; 2 minors (the class-path coupling, the unnamed tightening); the narrative's Sonar zero is not shown by the diff.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `SharedHttpClient.java` 117-124 (`defaultContext`), reached from `Rfc3161AnchorProvider.from` 137 through `TimestampTransport(url, bearer)` 149 | a JVM whose default `SSLContext` cannot initialise (for example a wrong `javax.net.ssl.keyStore` password), or an `HttpHandler.build` refusal | `from` throws `IllegalStateException` or `IllegalArgumentException` although it is documented to return a result and declares only `NullPointerException`; a deployment fails at provider construction instead of reporting `UNAVAILABLE`. **Re-read:** `defaultContext` throws `IllegalStateException` on `NoSuchAlgorithmException`; `from` builds the transport eagerly at 137-138. The `SSLContext.getDefault()` failure path of a broken key store is the leaf's reading and was not re-read in JDK source | minor |
| L3-2 | `Rfc3161VerifyTest.java` 1227 | a JDK build whose `getSubjectAlternativeNames` does not throw for a 32-octet IPv6 `iPAddress` with a non-contiguous mask (the behaviour was observed on OpenJDK 25.0.3 only) | the test fails, the module does not; no `assumeTrue` guard around the `assertThrows`. **Re-read:** the `assertThrows` stands unguarded at 1236-1240 | minor |

Points the leaf checked and the orchestrator **re-read**: the lazy initialisation of the shared client (`SharedHttpClient` 91-105: one `compareAndSet`, the losing racer closes the handler it built), the two branches of `checkPath` (762-790). Points recorded as the leaf's report only: no redirects and the bounded reply (`TimestampTransport` 233, 283-309), the credential guard, the JPMS `requires de.cuioss.http` (a named module of cui-http 3.2).

**Layer 3 not shown by reading:** whether `CertPathValidator` accepts a one-certificate path anchored at that same certificate on OpenJDK 21 (the compile target) — only the Java 21 CI run shows it; the lane's narrative says it was verified on OpenJDK 25.0.3 only.

**Layer 3 verdict:** findings — 2 minors; 1 not shown by reading. L3-1 is reported to the operator in this turn and is not fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` | no new dependency without the owner's approval | conforms | `cui-http` 3.2 approved on 2026-11-30, recorded in `general.adoc` and `git-timestamp/pom.xml` 17-23; the version is managed by the parent |
| `AGENTS.md` | consumer isolation, `module-layering` | conforms | `git-core/pom.xml` untouched; `cui-http` is a dependency of `git-timestamp` only |
| `AGENTS.md` | JPMS: `module-info` and exports | conforms | `module-info.java` 38-41 adds `requires de.cuioss.http` |
| `AGENTS.md` | expected outcomes are results, not exceptions | **deviates** | `Rfc3161AnchorProvider.from` 137 can throw (L3-1); verdict, proof-size, `tsa` and algorithm failures are returned as results |
| `AGENTS.md` | JSpecify `@NullMarked`/`@Nullable`; `CuiLogger` with a `LogRecord` holder | conforms | no log message added or changed; `PROOF_TOO_LARGE` rides the existing `PROOF_REJECTED` warning |
| `AGENTS.md` | Javadoc on every public type and method; AsciiDoc; GDR numbering without gaps | conforms | no GDR id added or removed (GDR-TSA-1 and -2 extended) |
| `AGENTS.md` | `.github/project.yml` untouched; no release change | conforms | no `.github` file in the 27 files |
| `CLAUDE.md` | every external statement cites its source and version | conforms | RFC sections, OpenJDK 21 and 25.0.3, `cui-http` 3.2; the unchecked JDK 21 behaviour is stated as unchecked |

## Metrics and Anomalies

- Tokens: 26,862,352 (a mixed-population total: main-context transcript plus dispatched figures; the landing's own residue says so).
- Duration: 22,982 s (about 6.4 hours of wall time).
- Anomalies: the plugin cache moved to 0.1.2210 during the run and broke the executor (the lesson moved as `libraries-initial-implementation-128`); the whole-tree `verify -Ppre-commit` outlived the wrapper's learned timeout (`-132`); the 6-finalize accumulator carries a placeholder sample reversed with negative values, so its `samples` counter reads two higher than the real dispatch count; every dispatch-boundary row is keyless (`-134`); `plugin_version` and `executor_version` are the start-time values (0.1.2149), the stamp refresh reported `model_unknown`.

## Routing and Merge Behavior

- Review: CodeRabbit (inline findings, all replied to and resolved during `automatic-review`, per the landing), Sourcery (optional) refused on diff size. **Re-read at 2026-11-30 (this analysis):** `runbook_lane review-gate --pr-number 88` reports `unresolved_review_threads: 0` and `review_body_findings_total: 17` (CodeRabbit: 1 nitpick, 16 inline); the landing reported all three numbers as `unknown`, so there is no difference to classify. `review_body_findings_handled` is **not re-verified**: the gate reads 0 because the dispositions live in the run's progress file, which this analysis does not hold; a missing disposition record is not a difference.
- CI/merge: merged through the merge queue as `1c4d3e7` (PR state `merged`). Loop-back budgets: `wait-region-unified-triage` spent all 3 rounds, `ci-verify` 1 of 3 (the Sonar `new_coverage` gate, 72.7 against 80, fixed by TASK-7), `branch-cleanup` 1 of 3 (the rebase onto a moved `main` before the merge).
- Sonar: the landing reports `sonar_open_new_issues=0` at head `f35abd9`. **Re-read:** `read_open_issues` for PR 88 returns `count_status: undecidable` (`head_revision_unavailable`, analysis revision `f35abd9797e51748133d8457aa941eee30478004`), so a measured zero is neither confirmed nor contradicted on a merged PR; the analysis revision does match the head the landing names.
- Collision: the plan overlapped PLAN-28 on `AGENTS.md` and `general.adoc` (accepted by the operator at the emit). Both merged without a recorded conflict beyond the `branch-cleanup` rebase onto a moved `main`; the pair is recorded here for the next pairing.
- Unrelated flaky test seen in CI and locally: `git-store` `ConcurrentWritersTest.tenWritersWithOwnClones` (`DirectoryNotEmptyException` in `TemporaryDirectories.delete`), accepted as out of scope by the triage; the diff touches no `git-store` file, which bears that out.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-26 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-26 --field pr --value 88`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-26 --field landing --value landings/PLAN-26.md`
- [x] row `plan_marshall_plan_id` stamped — `plan-26-git-timestamp-hardening`
- [x] epic.md narrative reconciled (Queue annotations, Open Defects, Watches)
- [x] the 15 candidate lessons of the plan disposed of (see `lessons-moved.md` § "Drain of 2026-11-30")
- [x] incomplete landing recorded as an Open Defect (`landing-check`: three review keys `unknown`)
- [x] resume anchor updated; `queue-view.md` regenerated; the pair archived (`archive-plan`) after the message was consumed

## Follow-Ups

- **L3-1** (`from` can throw) and **L3-2** (the JDK-pinned test) go, under the standing routing rule, into the one staged plan that fits by content. No staged plan is a `git-timestamp` plan, so both are reported to the operator: a per-module container plan for `git-timestamp` (held back) is staged only on the operator's word, as a layer-3 defect needs it.
- The unnamed tightening (a self-issued signer signed by another key is `UNTRUSTED`) is documented and tested; the spec is of a shipped plan, so nothing is corrected.
- The Java 21 path-validation behaviour is a point only CI shows; the Java 21 CI run of PR #88 was green at merge (the merge queue required it).
