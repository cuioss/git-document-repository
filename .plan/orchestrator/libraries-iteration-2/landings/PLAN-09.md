# Landing Analysis: PLAN-09 — Module `git-messaging`: model, `send` API, channel SPI, type mapping

epic: libraries-iteration-2
workstream: WS-04
pr: #197 (https://github.com/cuioss/git-document-repository/pull/197), merged 2026-12-22 as `fcc5d737`

> Landing record for one shipped plan. Written by `analyze` (inbox scan, message `rb-09-messaging-module-001.md`)
> after verifying the message against git, the pull request and the merged code. First run through the project skill
> `/land-spec` (Fable 5.2, effort high), concurrent with PLAN-25.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Module skeleton | shipped-as-specified | `git-messaging/pom.xml:181-191` (layering include `git-store` only), root `pom.xml:86`, `module-info.java`, `DomainTermAbsenceTest`, `GitMessagingLogMessages` and its test; native image: none, reason in `git-messaging/doc/design.adoc:449-466` |
| 2. Model and API | shipped-modified | `Messaging.send(sender, attestation, recipients, body, types...)` (`Messaging.java:291`) with recipients and fallback, as ADR-0014 D3 says; the spec's "no fallback" was contradicted by its own Inbound note (ADR wins) |
| 3. SPI and mapping | shipped-as-specified | `MessageChannel`, sealed `Delivery`, `ServiceLoader` or candidates (`Messaging.java:171-222`), preferred-else-first address (`Dispatch.java:223-237`), fallback along `messaging.fallback` |
| 4. Documentation | shipped-as-specified | `git-messaging/README.adoc` with `messaging-model-and-channels.svg`, `design.adoc` GDR-MSG-1 to 8, `usage.adoc`, `extending.adoc`, `LogMessages.adoc`, `AGENTS.md:184-202` |
| (added) `TypedLink` to `git-store` | added-unplanned, owner-decided | D26 (ADR-0014): `de.cuioss.git.document.store.TypedLink`, `parse` returns `StoreResult` (`MALFORMED`); `git-forms` keeps `INVALID` at the field. Surface wider than declared: `git-store`, `git-forms`, ADR-0014, concepts, `general.adoc`, diagrams |

Corroboration: `ci pr view 197` reads `merged`, merge commit `fcc5d737`; `git diff --stat fcc5d737^1 fcc5d737`: 70 files,
+6711/-174, as the landing says. `review-gate --pr-number 197` (re-read 2026-12-22T14:49Z): `merge_allowed: true`,
`unresolved_review_threads: 0`, `review_body_findings_total: 0` against the landing's own count of 8 — the known gap of
the gate (it parses no CodeRabbit body finding; PLAN-27, open watch), not a misstatement of the run. Sonar
`read_open_issues --pr 197` after the merge: `undecidable` (head revision of a merged pull request unavailable), so
`sonar_open_new_issues=0` is **not re-verified**; the landing reports gate `OK`, coverage of new code 100 %.

Owner questions: the five questions of the spec were asked through the question tool and recorded as D25 to D29 in
ADR-0014 (`ADR-0014:154-182`, read). Executor skew at setup (0.1.2310 against lane 0.1.2311): continued on the
operator's word.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) — reason: every full ship is
  read on three layers by its own leaf; PLAN-25's landing had its own.
- **Verdict:** layer 1 findings (info only); layer 2 findings — 1 minor; layer 3 findings — 2 minor, 3 info.
- Re-read by the orchestrator at `file:line`: `MessagingOutcome.java:59-64`, `Dispatch.java:122-130`, `:174-190`,
  `PersonIndex.java:271-284`. The other `checked` points are recorded as the leaf gave them.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | Deliverable 2 ("no fallback", no recipients) contradicts deliverable 3 and ADR-0014 D3; the spec's Inbound note makes the ADR win | checked | refutes | spec deliverables 2-3, Inbound from PLAN-08 |
| L1-2 | `TypedLink` is a `git-forms` type, so `git-messaging` cannot use it on `git-store` only — true at the base, resolved by D26 | checked | confirms | `git-store/.../TypedLink.java` |
| L1-3 | D29: the default provider answers passed-on `NOT_FOUND` for an unknown pseudonym, `MALFORMED` for a non-pseudonym | checked | confirms | `GitPersonDirectory.java:997-1007` |

**Layer 1 verdict:** findings — 3 (info; the spec's inconsistency was self-resolved)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `git-messaging/pom.xml:185`, root `pom.xml:86` | `DomainTermAbsenceTest`, holder test | none | checked |
| 2 | `Messaging.java:291` | `MessagingSendTest.java:117-162, 355-387` | none | checked |
| 3 | `Dispatch.java:154-237`, `Messaging.java:171-222` | `MessagingFallbackTest` (the four named cases at 91, 125, 168, 202; order fix 284-320), `MessagingOpenTest` | L2-1 (minor): no test can fail for "a fallback step without a mapped channel is passed" (`Dispatch.java:187`; `design.adoc:290`) | checked |
| 4 | README, design, usage, extending, `AGENTS.md` | — (no test verifies a document) | the landing's surface list omits `git-core/doc/design.adoc`, `README.adoc`, `doc/README.adoc` (documentation only) | checked |

The run's claims hold: order-dependent fallback fix (`Dispatch.java:178-183`), `%` check (`LinkTemplate.java:95`), empty
recipients `OK`, `SendReceipt` overload. Done-when items on CI and Sonar are `not shown by reading`.

**Layer 2 verdict:** findings — 1 (minor)

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `MessagingOutcome.java:60-62`, `doc/requirements/general.adoc:248` | types `TEAMS, SMS` on one channel, recipient with an sms contact only | Javadoc and GDR-GEN-3 table say the *later* type is dropped; the code drops the one whose channel already serves (here the earlier, `TEAMS`). GDR-MSG-6 is right | minor |
| L3-2 | `PersonIndex.java:271-284` with `Dispatch.java:125-127` | a current member whose `persons/<pseudonym>.yaml` breaks a rule | the provider leaves the entry out, `entry()` answers `NOT_FOUND`, `send` reports `UNKNOWN_RECIPIENT` "no entry" instead of a cannot-answer outcome; only `GIT_DIRECTORY-100` names the cause | minor |
| L3-3 | `doc/resources/diagrams/messaging-send-flow.svg:12`, ADR-0014:74-75 (D9) | fallback onto a channel the call requested whose type had no contact | the diagram and D9 say "dropped"; the code delivers (only an *already used* channel drops); requirement and D28 are right | info |
| L3-4 | `Messaging.java:102-136` | a configuration mapping no type | Javadoc of `open` promises an NPE for a null candidate and one id read per candidate; neither happens | info |
| L3-5 | `LinkTemplate.java:107` | `https:/app.example/{id}` | a hostless template is accepted; GDR-MSG-4 as written holds | info |

**Layer 3 not shown by reading:** `ServiceLoader` discovery on the module path and in a native image (tests run on the
class path, `git-messaging/pom.xml:200-206`).

**Layer 3 verdict:** findings — 5 (2 minor, 3 info)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md | no broad catch or throw | conforms | `LinkTemplate.java:104` (`URISyntaxException`), `Messaging.java:216` (`ServiceConfigurationError`, `LinkageError`) |
| AGENTS.md | results, not exceptions | conforms | `Messaging.java:299-313`, `DeliveryReport` |
| AGENTS.md | `@NullMarked`, Javadoc, one `LogRecord` holder | conforms | `package-info.java:28`; `GitMessagingLogMessages` ids match `LogMessages.adoc` |
| AGENTS.md | layering, no new dependency | conforms | `git-messaging/pom.xml:181-191` |
| AGENTS.md | no test verifies a document | conforms | no document read by a test |
| GDR-NFR-3 | no content, address or name in logs or details | conforms | redacted `toString`; `MessagingSecretsTest.java:104-177` |
| spec | `.github/project.yml` untouched | conforms | not in the diff |

## Routing (profile `consolidating`)

No blocker, no major, no false claim of the run, no test that cannot fail beyond L2-1 (a missing test, minor). All
findings stay in this record with their file and line; nothing is planned from them. Corrections that land in staged
specs as notes (no new deliverable, no surface change):

- PLAN-10: `MessageChannel` for `internal` must read `Delivery.Internal` (with the sender's `Caller` and `Attestation`,
  D25); `send` keeps no record of an earlier send (a receipt-taking `send` is a possible follow-up, not staged).
- PLAN-24: `TypedLink` is `de.cuioss.git.document.store.TypedLink` (D26); its `parse` answers `StoreResult`.

## Metrics / Anomalies

- `total_tokens=unknown` (the operator reads the usage; two runs concurrent, one counter) — the only missing key of
  `landing-check` (`complete: false`, `missing_keys: [total_tokens]`), as the skill allows.
- `verify -Ppre-commit` exceeded the learned bound once the module existed (478 s against 507 s); rerun with
  `--timeout 1200`. PR #195 (`/land-spec`: builds without an explicit timeout) landed meanwhile.
- Sourcery reviewed nothing (6,885 changed lines above its 2,500 limit; below 100 files). The skill's split rule
  counts files only.
- Commits no reviewer saw: `719dda24` (merge of `main`), `ba4e70a4` (text only).
- `.plan/project-architecture/*` not re-enriched for the new module.

## Reconciliation Actions

- Row PLAN-09 → `shipped`; `pr` `#197`, `landing` `landings/PLAN-09.md`, `plan_marshall_plan_id` `09-messaging-module`.
- Inbound notes on PLAN-10 and PLAN-24 (above).
- Message archived, then the pair archived.
