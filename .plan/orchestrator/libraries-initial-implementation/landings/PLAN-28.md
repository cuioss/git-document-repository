# Landing Analysis: PLAN-28 — identity seams (Attestation and IdentityVerifier replace the OIDC vocabulary)

epic: libraries-initial-implementation
workstream: WS-02
pr: #86 (https://github.com/cuioss/git-document-repository/pull/86), merged through the merge queue as `0681d365968e487832b6a6b6d967c5d054dd211e` on 2026-11-30 at 11:17:42Z

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-11-30 from the landing message `plan-28-identity-seams-020` (the plan's inbox message),
> corroborated against git, the PR through the CI abstraction and the merged code. The message is a lead, not a fact; what follows states what was checked.
> The landing message was INCOMPLETE (`landing-check`: `effort` is `unknown`; the harness reported none).

## Deliverable Fidelity vs Spec

The spec body lists four deliverables; the landing reports `deliverables_total=5`, `deliverables_done=5` (the count differs from the spec's by one; the PR's five-part change
covers the same text, see L2-5). Every deliverable traces to code and to a test, except the person-key rename, which no runtime test can tell apart (L1-3, L2-2).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. ADR-0009; the headers of ADR-0005 and ADR-0006 point at it; both rejected alternatives and the accepted costs; every frozen name | shipped-as-specified | `doc/adr/0009-...adoc` (the next free number), ADR-0005 and ADR-0006 headers |
| 2a. `Attestation` (public interface `trailers()`, `of`, `empty`, `verified`) replaces `IdentityClaims`, with `Trailer` | shipped-as-specified | `Attestation.java` 52, `Trailer.java`; `AttestationTest` has one test per syntax rule |
| 2b. The person directory keyed by `authority` and `subject` | shipped-modified | `PersonDirectory.java` 58 and 115: a rename of parameters and Javadoc; no test fails at the base `62b23b5` (L1-3, L2-2) |
| 2c. `commit.required-trailers` | shipped-as-specified | `StoreConfiguration.java` 232-250 (at most 32 distinct keys, reserved and malformed keys refused), enforced in `CloneWrites` 106 and 128, `Commit` record at 685 |
| 3a-d. `StepUpPolicy` and `Clock` removed; `IdentityVerifier`, `VerificationRequest`, `VerificationResult`; one call per perform; `IDENTITY_NOT_VERIFIED`, `verify-identity` | shipped-as-specified | `TransitionRunner.java` 185-190 (the one call), 223; `Workflow`, `Transition`, `FormsOutcome`; `IdentityVerificationTest` |
| 3e. Fail closed when no verifier is passed | shipped-as-specified | `DocumentTransitions.java` 159 throws `IllegalArgumentException` naming the transition at construction; `IdentityVerificationTest` 363-391 |
| 4. Sweep of the documents; `TrailHand` renamed `Audit-Notary`; consumer addresses stable | shipped-as-specified | `git grep -i trailhand` outside `.plan` finds nothing at `0681d36`; `AGENTS.md` 17-18 and `doc/README.adoc` 17-18 carry the new name; the `[#id]` anchors consumers link are present |
| (spec constraint) `git-core`, `git-timestamp` and `git-testing` read-only | shipped-modified | `GitResult.java` (Javadoc, two lines, declared in the narrative) and `Rfc3161AnchoringTest.java` (forced by the removal of `IdentityClaims`; **not declared in the narrative**) |

Added-unplanned (declared by the narrative, all explained): `UnchangedSave.java`, `ConfigurationTree.java`, `CloneOpening.java`, `StoreResult.java`, `FormsResult.java`,
`git-store/doc/LogMessages.adoc` and the workflow-states SVG. 83 files, 3,510 insertions, 1,776 deletions; no `pom.xml`, `module-info.java` or `.github` file is touched.

## Three-Layer Analysis

The landing was read on three layers by one read-only `execution-context-level-3` leaf on the `orchestrator.analyze` surface (resolved level `level-3`, source `plan.effort`),
with its own context. The reading is **by reading, no build, no test run, no write**. The orchestrator re-read the points marked **re-read** at their `file:line` in `0681d36`;
every other point is the leaf's report, recorded as a lead.

- **Dispatch:** one read-only leaf per landing — reason: 83 changed files (3,510 insertions) across two modules and a security-relevant trailer path is the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (two minors, three info); layer 2 findings (four minors, the rest info); layer 3 findings — **no blocker, no major**, six minors, one pre-existing.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The OBSERVED premises (`StepUpPolicy` 127-132, `TransitionRunner` 131, the `Clock` fields) hold at the parent `8b9d4ed`, so the spec is grounded | checked | confirms | spec claims 0 to 6 stay `corroborated` (leaf) |
| L1-2 | Deliverable 3c demands the verifier run "before anything is written, the resumed release included", but a resumed release is only recognised after `writer.fetch()` updates the clone, so the spec's own ordering cannot hold literally | checked | refutes | spec 62; **re-read** `TransitionRunner.java` 150-156 (`writer.fetch()`) before 185-190 (the verifier) |
| L1-3 | The Done-when "each item has a test that fails at `62b23b5`" cannot hold for the person key (2b), a parameter and Javadoc rename | checked | refutes | spec 133 (leaf) |
| L1-4 | The deliverable-4 sweep covers `doc/`, `AGENTS.md`, `README.adoc` and `src/main` but not `src/test`, so it cannot enforce the constraint that no test fixture names a method of authentication — and three fixtures do (L2-3) | checked | refutes | spec 90 (leaf) |
| L1-5 | The Objective says the libraries enforce THAT a verification ran, yet the evidence trailer rests on a caller statement the store cannot check; ADR-0009 records this as an accepted cost | checked | refutes | spec 71 (leaf); `git-store.adoc` 940-948 |

**Layer 1 verdict:** findings — 2 minors (L1-2, L1-4), 3 info. The spec is of a shipped plan; claim 7 stays `contradicted` (the consumer declares the old names), already absorbed by the plan; no verdict is persisted from this layer.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 ADR | `0009-...adoc` | not applicable | none | checked, confirms |
| D2a | `Attestation.java` 52 | `AttestationTest` (one per rule) | none | checked, confirms |
| D2b | `PersonDirectory.java` 58, 115 | none can fail (**L2-2**, minor): the Done-when item is shown by reading only | none | checked, minor |
| D2c | `StoreConfiguration.java` 232-250; `CloneWrites` 106, 128 | `StoreConfigurationTest`, `IdentityTrailersTest` | none | checked, confirms |
| D3a-e | `TransitionRunner.java` 185, 223; `DocumentTransitions.java` 159 | `IdentityVerificationTest` 363-391. **L2-1 (minor):** GDR-FORMS-7 promises the evidence trailer on a stale-output rewrite save and on a resumed release, but the only evidence assertion (426-449) covers an ordinary save and release | none | checked, minor |
| D4 | `AGENTS.md` 17-18, `doc/README.adoc` 17-18 | `DomainTermAbsenceTest` (git-store list) | no identity-vocabulary hit left in any `src/main`, `README.adoc` or `AGENTS.md`; two documents still say "an issuer of tokens" as an example of an authority (`git-store.adoc` 1364, `directory-and-catalogs.adoc` 112), not a protocol default | checked, confirms |
| Lane claims | `GitResult.java` 27: two-line Javadoc rewording, no code | | **L2-3 (minor):** the fixture `Trailer("Auth-Method", "mfa")` (`DocumentTransitionsTest` 125, `IdentityVerificationTest` 442-446, `TransitionSecretsTest` 105) names a method of authentication, which the spec's standing constraint forbids for test fixtures — **re-read**; **L2-4 (minor):** the narrative lists three Sonar suppressions, the merged code carries four (`TransitionRunner` 217 and 220, `IdentityTrailers` 162 and 166) — **re-read**; **L2-5 (minor):** `deliverables_total=5` against four in the spec body; `Rfc3161AnchoringTest` was edited and is not in the narrative | checked, minor |

**Layer 2 verdict:** findings — 5 minors; every deliverable traces to code, and to a test that can fail except the person key.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `TransitionCall.java` 46 (`commitAttestation`), `IdentityTrailers.java` 153 | the caller passes an attestation it already wrapped with `Attestation.verified(...)` to a transition that ran no verifier (`verified == false`) | `commitAttestation()` forwards it unchanged and the store writes `Identity-Verification: performed`, so the claim "git-forms marks only after VERIFIED" (GDR-STORE-13, GDR-FORMS-7, ADR-0009) is false for a pre-marked attestation. **Re-read:** `verified ? Attestation.verified(attestation) : attestation`; `read` treats any `Verified` instance as verified. The store's honest boundary (`verified` is public, ADR-0009) covers the store, not the git-forms claim | minor |
| L3-2 | `TransitionSave.java` 96; `TransitionRunner.java` 186 | a malformed attestation or a missing required trailer | the verifier ran first and `staging.draftWithState` wrote the state draft before the store refuses the attestation as `MALFORMED`: a verification and a draft are spent on an attestation that cannot be written. The spec says "before anything is written" for the verifier; the store's check of the attestation runs after (leaf; the order of the two calls was **re-read** at `TransitionRunner` 183-190) | minor |
| L3-3 | `TransitionRunner.java` 153 against 186 | a resumed release (`Release.branchMovedOn()` path) | the verifier runs after `writer.fetch()`, which moves clone references and emits index events, so "before anything is written" holds for documents and remotes, not for the local clone (the spec premise itself, L1-2) — **re-read** | minor |
| L3-4 | `IdentityTrailers.java` 200-206 (`check`) | an application list whose `toArray` throws, or a huge list | only `source.trailers()` is inside the isolating `try` (157); `check` then copies with `new ArrayList<>(trailers)` before the 32-entry bound, so a throwing or unbounded list escapes `save` as an exception or an unbounded copy — **re-read** | minor |
| L3-5 | `IdentityTrailers.java` 240-242 | a value with U+2028, U+2029 or the bidirectional overrides U+202A to U+202E | `Character.isISOControl` does not cover them, so they reach the signed history and any audit renderer — **re-read** (`value.chars().anyMatch(Character::isISOControl)`) | minor |
| L3-6 | `TransitionSave.java` 154 | a custom `Attestation` whose `trailers()` returns different lists on successive calls | the store re-reads `trailers()` on each save, rewrite save and release of one transition, so the trailers written can differ from what the verifier saw (leaf) | info |
| L3-7 | `ExplicitSave.java` 360 | a caller's message holding a line that starts with `---` | the Git manual (2.56.1) ends the message at that default divider, so `git interpret-trailers` does not see `Actor` or the attestation; **pre-existing**, predates PLAN-28 (leaf) | minor, pre-existing |

Points the leaf checked and the orchestrator **re-read**: the verifier-versus-fetch order, `commitAttestation`, `check`'s copy, `isISOControl`, the suppressions and the fixtures. Points the leaf checked and recorded as its report only: fail-closed construction (`DocumentTransitions` 159), the verifier mapping `VERIFIED`/`NOT_VERIFIED`/`UNAVAILABLE` and a throw or a null as the passed-on `FAILED` naming the class only (`TransitionRunner` 212-223), the injection rules for key and value, the reserved keys, the order Actor-attestation-evidence, and `commit.required-trailers` on every save and release.

**Layer 3 not shown by reading:** whether the build, `DomainTermAbsenceTest` (the git-forms list was not examined), `FormsOutcomeSpecificationTest` and the both-direction list tests pass at the head, and that CI uses Git 2.56.1.

**Layer 3 verdict:** findings — 6 minors (one pre-existing), 1 info; 2 not shown by reading. All are reported to the operator in this turn and none is fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` | expected outcomes are results, not exceptions | **deviates** | `IdentityTrailers.java` 204: methods of the list `trailers()` returns can still throw out of `save` and `release` (L3-4); the constructor refusal (`DocumentTransitions` 159) is a documented configuration error |
| `AGENTS.md` | JSpecify; `CuiLogger` with a `LogRecord` holder; Javadoc on every public type and method | conforms | no new log identifier; `Attestation`, `Trailer`, `IdentityVerifier`, `VerificationRequest`, `VerificationResult` carry Javadoc |
| `AGENTS.md` | never add a dependency; `module-info` and consumer isolation | conforms | no `pom.xml` or `module-info.java` in the diff |
| `AGENTS.md` | GDR numbering without gaps; every external statement cites its source | conforms | GDR-STORE-1 to 19, GDR-FORMS-1 to 9, GDR-DIR-1 to 7, GDR-GEN-1 to 4, GDR-NFR-1 to 4 and ADR 0001 to 0009 are contiguous; GDR-STORE-13 cites `git-interpret-trailers(1)` of Git 2.56.1 |
| `AGENTS.md` | `DomainTermAbsenceTest` | conforms (git-store list only) | the git-forms list is read from `general.adoc` and was not examined |
| spec 28 | the libraries keep no knowledge of the mechanism: no constant, trailer key, configuration key, test fixture or sentence names a method of authentication | **deviates** | `src/main` and the documents are clean; the three `Auth-Method: mfa` test fixtures name one (L2-3) |
| spec 28 | `git-core`, `git-timestamp` and `git-testing` stay read-only; deviations are reported | **deviates** | `GitResult.java` is declared; `Rfc3161AnchoringTest.java` is not (L2-5) |
| spec 28 | secrets (GDR-NFR-3): no attestation value, verifier message or verifier exception message in a detail, exception or log | conforms | `Trailer.toString` names the key only (`Trailer.java` 52); `WritePathSecretsTest.attestationValuesStayOut` |
| spec 28 | Sonar dismissals only on the operator's selection | not_shown_by_reading | four in-code suppressions are in the merged code, the operator selected three (keys below); the operator record of the fourth is not readable here (L2-4) |

## Metrics and Anomalies

- Tokens: 19,647,445 (a mixed-population total).
- Duration: 140,125 s of wall time (about 38.9 hours, which includes the waits across the operator's restarts).
- Anomalies: the plugin install moved to 0.1.2210 during execute and broke the worktree executor (`generate_executor recover` fixed it; the lesson moved as `libraries-initial-implementation-128`); the whole-tree `verify -Ppre-commit` was moved to the background by the harness after 180 s (`-132`); a `finalize-step-simplify` re-fire edit was reverted by the review-commitment reconciliation (`-138`); the finalize dispatches record no dispatch boundary (`-134`); the Sonar gate failure was persisted as `ci_build_failure` (`-137`); the Sonar triage applied three suppressions without the operator's selection and the orchestrator caught it (`-136`); `effort` is `unknown`.

## Routing and Merge Behavior

- Review: CodeRabbit (inline findings f3498e, 139d70, c842fa, each fixed and replied to), Sourcery (rate limited). **Re-read at 2026-11-30 (this analysis):** `runbook_lane review-gate --pr-number 86` reports `unresolved_review_threads: 0` (the landing's `0`: no difference) and `review_body_findings_total: 3` against the landing's `2`. The difference is classified by the time of the record that explains it: the three inline CodeRabbit comments were created at 10:30:15Z, 10:30:15Z and 10:30:16Z, before the merge at 11:17:42Z, and no record created after the merge exists, so the difference is **undecidable** (the gate keeps no read time), never a false claim and never a post-merge change. `review_body_findings_handled=2` is **not re-verified**: the gate reads 0 because the dispositions live in the run's progress file, which this analysis does not hold.
- CI/merge: merged through the merge queue as `0681d36`; the quality gate of the PR failed once on 11 Sonar issues (8 fixed, 3 suppressed on the operator's selection after the orchestrator caught the triage's own suppressions) and drove one loop-back to phase 5 (TASK-8 and TASK-9).
- Sonar: the landing reports `sonar_open_new_issues=0` and the keys `AaIr_HQ23m9LShut72fd`, `AaIr_HQ23m9LShut72fb` and `AaIr_HR53m9LShut72fk` for the three suppressions the operator selected. **Re-read:** `read_open_issues` for PR 86 returns `count_status: undecidable` (`head_revision_unavailable`, analysis revision `ad83577d275cc0862543c6779fd608fe66596131`): neither a zero nor a count on a merged PR. The merged code carries four in-code suppressions (`TransitionRunner` 217 `S1181`, 220 `S2583`; `IdentityTrailers` 162 `S1181`, 166 `S2583`); the operator selected the three keys above, and the fourth has no recorded selection — an Open Defect for the operator's decision.
- Collision: the plan overlapped PLAN-26 on `AGENTS.md` and `general.adoc` (accepted by the operator at the emit); no conflict beyond the rebase onto a moved `main` is recorded.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-28 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-28 --field pr --value 86`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-28 --field landing --value landings/PLAN-28.md`
- [x] row `plan_marshall_plan_id` stamped — `plan-28-identity-seams`
- [x] epic.md narrative reconciled (Queue annotations, Decisions, Open Defects, Watches)
- [x] the 19 candidate lessons of the plan disposed of (see `lessons-moved.md` § "Drain of 2026-11-30")
- [x] incomplete landing recorded as an Open Defect (`landing-check`: `effort` `unknown`)
- [x] resume anchor updated; `queue-view.md` regenerated; the pair archived (`archive-plan`) after the message was consumed

## Follow-Ups

- **Layer-3 defects L3-1 to L3-5 and L3-7** go, under the standing routing rule, into the one staged plan that fits by content: L3-1 to L3-6 are in `git-store` and `git-forms`; PLAN-29 (`git-forms` container, held back, unlaunched) fits L3-1 to L3-3; PLAN-25 (`git-store` pinned release, staged, unlaunched) fits L3-4, L3-5 and L3-7 only partly (it is about the pinned release). The layer-3 rule says a layer-3 defect needs the operator's word to be staged, so none is folded; they are reported to the operator.
- The fourth in-code Sonar suppression and the `Auth-Method: mfa` fixtures are Open Defects; the Audit-Notary adoption of `verify-identity`, `IDENTITY_NOT_VERIFIED` and a trailer convention of its own is the consumer's (the PR body and this record report it).
- PLAN-15, PLAN-16, PLAN-25, PLAN-27 and PLAN-29 carry specs written against the pre-PLAN-28 lines and names; they are re-grounded in the same pass (`cleanup`).
