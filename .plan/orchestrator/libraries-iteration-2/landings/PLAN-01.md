# Landing Analysis: PLAN-01 — Readable documentation

epic: libraries-iteration-2
workstream: WS-01
pr: #124, #125, #127, #128, #129, #130 (merge commits `7a24435`, `04ca9cc`, `f74a63f`, `a63166f`, `d1373fe`, `89445b3`)

> Landing record for PLAN-01. Lane: Claude Code directly, no `/plan-marshall`, no runbook. Source: inbox message
> `plan-01-docs-readable-001.md` (2026-12-09), corroborated against git, the six PRs and the code at `89445b3`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Rules and `AGENTS.md` | shipped-as-specified | #124 merged `7a24435`. `AGENTS.md` has one `###` paragraph per module (HO-18); `git-store` names `CommitParsing` and `StoreEvents.Emission`. |
| 2. Index, concepts, ADRs, clients | shipped-as-specified | #125 merged `04ca9cc`. New `module-structure.svg`; `save-sequence.svg` corrected. |
| 3. Requirements | shipped-as-specified | #127 merged `f74a63f`. Requirement ids 68 before and 68 after (`git grep '^\[#GDR-'` over `doc/requirements`). Owner answers applied as listed in the landing; meaning changes beyond them went to the owner questions. |
| 4. `git-core`, `git-testing` | shipped-as-specified | #128 merged `a63166f`. Two new diagrams; JGit citations moved to 7.8.1. |
| 5. `git-store`, `git-timestamp` | shipped-as-specified | #129 merged `d1373fe`. Three new diagrams. |
| 6. `git-forms`, `git-directory` | shipped-modified | #130 merged `89445b3`. Four new diagrams and the pseudonym section. The spec's `ENTRY_EXISTS` premise holds for `saveUnbound` only; `create` answers `NOT_BINDABLE` (`GitPersonDirectory.java:1091`, `1636`). The design states what the code does. |

Done-when: `verify` green on the head (PR #130: 16 checks, `build / conclusion` pass, Java 21, 25 and 27); no broken link
per directory (reported by the lane, not re-run here); "reactor" remains in the anchors `reactor-*` of `git-core/doc/design.adoc`,
the ADR-0004 file name and the writing rule (lane's claim; the remaining live-document hits are `doc/README.adoc` 2,
`doc/concepts/module-structure.adoc` 4, `doc/requirements/general.adoc` 3, `git-core/doc/design.adoc` 8 and one each in
six more design documents, not enumerated line by line here); no paragraph over 8 lines (re-measured: the only longer
runs are YAML and code examples).

## Three-Layer Analysis

Read by the orchestrator inline: the dispatched read-only leaf was stopped by the operator before it returned, so no
leaf result exists. The reading is by reading, no build, no test run, no write. Points below were checked at
`89445b3`; everything not listed is `not shown by reading`.

- **Dispatch:** the orchestrator inline, because the dispatch did not return (leaf stopped by the operator).
- **Verdict:** layer 1 findings (1 minor); layer 2 clean on the points read, rest not shown by reading; layer 3 findings (3 minor, 1 info).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The save refuses `ENTRY_EXISTS` for every pseudonym collision | checked | refutes | `GitPersonDirectory.java:1091`, `1366`, `1636` (`saveUnbound` is `REFUSED` "entry exists", `create` is `NOT_BINDABLE`) |

**Layer 1 verdict:** findings — 1

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 to 6 | the 128 files of `git diff e2c24cc 89445b3 --stat` | none asked for (spec: no test reads a document) | `.plan/orchestrator/libraries-iteration-2/inbox/audit-notary-ui-extensibility-001.md`, which arrived through ledger PR #126 and is no part of the plan's diff | checked |
| Java edits | 59 `*.java` files, 220 insertions and 219 deletions | n/a | every changed line is a comment line (grep of `+`/`-` lines not starting with `//`, `*` or `/*`: none) | checked |

Anchors: no `[#…]` anchor is removed in `*.adoc` over the range. The lane's claim "175, 37 and 5 citations" was not recounted.

**Layer 2 verdict:** clean on the points read

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `git-directory/.../GitPersonDirectory.java:98` | reading the class Javadoc | says a refused or failed save leaves the draft until the draft expiry; the design now says no draft exists before `saveDraft` and the store schedules no expiry | minor |
| L3-2 | `pom.xml:73` | reading the comment | names slf4j-api 2.0.19; the managed version is 2.0.20 (landing's claim; the comment text is verified, the managed version is not re-read) | minor |
| L3-3 | `RemotePolicyTest.java:144`, `StoreReferencesTest.java:331` | reading `@DisplayName` | strings name JGit 7.8.0 although the claims hold on 7.8.1 | minor |
| L3-4 | `git-store` `GitStoreLogMessages.WARN.RELEASE_INCOMPLETE`, `SignatureVerification`, `TimeStampTokens.java:70-73` | carried PLAN-34 L3 items | Javadoc and comment wording that disagrees with the documents (landing's claim; not re-read here) | info |

**Layer 3 not shown by reading:** L3-5, the JGit 7.8.1 follow-ups of the landing (lock-directory race in `RefDirectoryUpdate.unlock`, `ConcurrentWritersTest` on 7.8.1, `FetchProcess`): only a run could show them.

**Layer 3 verdict:** findings — 4 (minor and info)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` § Documentation | no unit test reads or verifies a document | conforms | no test file added in the range |
| `AGENTS.md` § Conventions | no dependency added | conforms | no `pom.xml` change in the range's file list |
| `CLAUDE.md` | JGit claims name the version checked | conforms | `git-core/doc/design.adoc:1470` names 7.8.1 and the compared 7.8.0 jars |
| `PLAN-01` spec § Standing Constraints | no main or test code change except comments | conforms | Java hunks comment-only (above) |
| `AGENTS.md` § Conventions | no broad catch | not_shown_by_reading | no code logic touched |

## Minors kept here (no deliverable)

Profile `consolidating`, § Handling leftovers: only a blocker, a major, a false claim or a test that cannot fail becomes a
deliverable; minors and infos stay in this record.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-1 | minor | `GitPersonDirectory.java:98` |
| L3-2 | minor | `pom.xml:73` |
| L3-3 | minor | `RemotePolicyTest.java:144`, `StoreReferencesTest.java:331` |
| L3-4 | info | see above |

L3-1 is the one finding that states something the code does not do. It stays here by the profile; the operator may
route it to PLAN-06 (`git-directory`, same file) with `corpus append-deliverable`. Nothing was appended.

## Metrics and Anomalies

- Tokens: unknown (the landing carried no facts block).
- Duration: 2026-12-08 20:47Z (#124) to 2026-12-09 10:34Z (#130), one merge per owner's word.
- Anomalies: the landing is a prose report; `landing-check` returns `complete: false` with the whole required set missing (17 keys). Recorded as an Open Defect. Review-bot findings: the lane says most were qualifications lost while shortening.

## Routing and Merge Behavior

- Review: CodeRabbit on each PR, findings handled in the PRs (landing). Review numbers (`unresolved_review_threads`,
  `review_body_findings_*`) not re-read: the landing supplied none, so there is nothing to compare.
- CI/merge: six PRs merged in order, each cut from `main` after the previous merge; merge commits match the PR reads via `ci pr view`; #130's 16 checks pass.
- Sonar: not supplied by the landing, not read.
- Collisions: none observed; PLAN-01 ran alone.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped
- [x] row `landing` stamped
- [x] row `plan_marshall_plan_id` stamped (`n/a`, a direct Claude Code run)
- [x] epic.md narrative reconciled: Open Defect for the incomplete landing, owner questions, Decisions
- [x] message archived, pair archived
- [x] resume anchor updated, `queue-view.md` regenerated

## Follow-Ups

Owner questions raised by the landing (profile document: `consolidating.md`, nothing staged):

1. ULID sentence: should PLAN-11, which redraws the directory, state why the directory is named by the ULID? Fold into PLAN-11 when it is next opened.
2. `create` answers `NOT_BINDABLE` and keeps the held pseudonym on a collision: keep, or change (behaviour change)?
3. GDR-DIR-2: define one refusal precedence for `pseudonym`, `login`, `bind` and `create` (behaviour change)?
4. L3-1 to L3-4: leave in this record, or append to PLAN-06 (L3-1) and PLAN-03 (L3-4)?
5. JGit 7.8.1 follow-ups: the lock-directory race is in principle an `IOException` instead of `LOCK_FAILURE` on a shared `refs/drafts/<pseudonym>/` directory; route to PLAN-03 as a watch or investigate?
