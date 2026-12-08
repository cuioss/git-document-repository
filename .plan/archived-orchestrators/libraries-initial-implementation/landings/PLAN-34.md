# Landing Analysis: PLAN-34 — module documentation: README, usage guide and extension guide for all six modules

epic: libraries-initial-implementation
workstream: WS-06
pr: #109 (https://github.com/cuioss/git-document-repository/pull/109), merged through the merge queue as a squash, `2f97ad1fa81025448196760297ff112240dfcab6` (first parent `007a956`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-06 from the landing message `plan-34-module-docs-031`, corroborated against git (`git show --stat 2f97ad1`, `git diff 007a956 2f97ad1`), the CI abstraction (`ci pr view --pr-number 109`: state merged, merge commit `2f97ad1`), the merged code and the PR body (the plan's own record of the owner's answers). The message is a lead, not a fact.

## Deliverable Fidelity vs Spec

The spec staged six deliverables; the landing reports `deliverables_total=6`, `deliverables_done=6`. The squash commit touches 37 files (3,483 insertions, 280 deletions): 18 new files, 19 edited.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 `git-core` README, usage, extending | shipped, gaps recorded by the owner | the three files are in the diff; `git-core/doc/usage.adoc` has no example for "Linked working trees" (re-read: the section lists the methods and points to the design) |
| 2 `git-testing` | shipped-as-specified | the three files are in the diff, same README section order as the others |
| 3 `git-store` | shipped, gaps recorded by the owner | the three files; the PR lists the missing `StoreProviders.load` `MALFORMED` handling, the "Expire drafts" example and the pinned release of a numbered entry |
| 4 `git-forms` | shipped, gap recorded | the three files; "Lay out the files of a document" has no example |
| 5 `git-timestamp` | shipped, gap recorded | the three files; three tasks have no example |
| 6 `git-directory` | shipped, gaps recorded | the three files; "Resolve persons" and the concrete-class writes have no example |

Added beyond the deliverables, each explained by the narrative and the PR body: corrections in six `design.adoc` files, `git-store/doc/LogMessages.adoc` and `git-timestamp/doc/LogMessages.adoc` (the spec's "correct what is found wrong"), links in `AGENTS.md`, `README.adoc` and `doc/README.adoc`, the example name replaced in `git-directory/doc/design.adoc` (GDR-NFR-3), and Javadoc, comment and `@DisplayName` edits in five main sources and three tests (re-read: `git diff 007a956 2f97ad1 -- '*.java'` changes 8 files by 35 insertions and 17 deletions; every changed line outside comments is one of two `@DisplayName` strings; no assertion, import or signature changed). No deliverable names the Javadoc edits of `DocumentTransitions`, `TransitionOutcomes` and `DocumentRelease`.

## Three-Layer Analysis

The landing was read on three layers by one read-only `execution-context-level-3` leaf on the `orchestrator.analyze` surface (resolved level `level-3`, source `plan.effort`; `--workflow plan-marshall:plan-orchestrator/standards/three-layer-analysis.md`). The orchestrator re-read the points marked "re-read" below at their `file:line` against `2f97ad1`; the leaf's other `checked` points are recorded as the leaf's reading, **not re-read**, and count as unverified leads.

- **Dispatch:** one read-only leaf per landing — reason: 37 files across six modules, and documentation statements (limits, signatures, outcome names, configuration defaults) that can only be established by reading the code they describe; one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (two stale spec labels, not re-read); layer 2 findings (the Done-when evidence is incomplete at the merged head; the PR's gap list overstates one gap); layer 3 findings (four minors, one info) — **no blocker, no major.**
- **Not shown by reading:** `verify` at the head (3059 tests), CI `build / conclusion` at `df2978c`, the Sonar count, the compile-neutrality of the Java edits (read as comment-only, no compiler run), the exit-code behaviour of `VerifySignatures` and `VerifyAnchors`, the claim that edits after `bce99d0` were wording only (the squash diff shows only the net change), and four of the cited 7.8.0-to-7.8.1 source comparisons (one sampled by the leaf).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | Every module has a 9 to 12 line index README and `design.adoc` and no `usage.adoc` or `extending.adoc` at `007a956` | checked | confirms | leaf: old READMEs 12/9/12/12/11/11 lines; not re-read |
| L1-2 | `LOST_RACE_MESSAGES` is package-private again; `git-store` has three `uses` directives | checked | confirms | leaf: `JGitRepositoryOperations.java` 260, `git-store` `module-info.java`; not re-read |
| L1-3 | The OBSERVED label cites `GitPersonDirectory` lines 855-857, 874-889 and 1024-1026 for the refused interface writes | checked | refutes | leaf: the lines moved, the claim itself is true; spec frozen; not re-read |
| L1-4 | The label that the `StoreConfiguration` Javadoc still speaks of a "specification" | checked | refutes | leaf: `007a956:StoreConfiguration.java` has no such word, and the diff correctly does not touch it; not re-read |
| L1-5 | The Done-when asks the link check "at the head" and a Sonar read including security hotspots | checked | none | both depend on steps the spec leaves to the lane; they were not met at the merged head (layer 2) |

**Layer 1 verdict:** findings — 2 minors (stale labels in a frozen, now shipped spec), nothing to correct.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 to 6 | 18 new files, one trio per module, same sections (README: What it is, Coordinates, Packages, Documentation; usage: Overview, Setup, Wiring order, Tasks, Outcomes, Limits, Known gaps; extending: Extension points, What is not an extension point, Known gaps) | none by design: no test verifies a document (owner's decision of 2026-12-04) | the Javadoc edits above are named by no deliverable; the PR's gap list says the `git-core` outcomes table gives no handling for `NOT_A_REPOSITORY`, `FAILED`, `REJECTED`, `NOT_FOUND`, `UNSERVED`, `AMBIGUOUS` and `IDENTITY_MISMATCH` (re-read `git-core/doc/usage.adoc` 229-243: the table has a row for each; only the seven worktree outcomes are deferred to the design, so the gap is overstated) | checked |

Done-when against the record: (1) `verify` at the head — not shown by reading; (2) the link check at the head — the PR says it ran at an earlier head and not after `62a5c8c` and `df2978c`, so the quoted run does not cover the merged head; (3) the Sonar read — the narrative says security hotspots were not read, so by the spec the read is `unknown`, not 0, and the merge was admitted on the operator's waiver.

**Layer 2 verdict:** findings — 2 minors (Done-when evidence), 1 info (overstated gap).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `git-store/.../GitStoreLogMessages.java` 201-202 versus `DocumentRelease.java` 405-423 | a repeated release after the remote holds the release tag at another commit | the Javadoc of `RELEASE_INCOMPLETE` says a repeated release creates the tag on that commit, but `pushTag` logs it also for a tag the remote holds at another commit and then answers `INCOMPLETE`; the landed `LogMessages.adoc`, `usage.adoc` and `design.adoc` say it correctly (re-read) | minor |
| L3-2 | `git-directory/doc/usage.adoc` 176 versus `GitPersonDirectory.java` 1209, 157 | an administrator calls `save(administrator, attestation, member)` for a bound entry | the guide says an administrator "changes an entry" with it; the code answers `REFUSED` with `entry: bound` (re-read; the PR lists it as an accepted gap) | minor |
| L3-3 | `git-directory/doc/usage.adoc` 237 | a reader of the outcomes table | the row for passed-on `REFUSED`, `MALFORMED` and `NOT_FOUND` starts "A bound, a refusal of the module": a garbled phrase (re-read) | minor |
| L3-4 | `pom.xml` 42; Javadoc and comments of `git-core` (39 hits in `JGitRepositoryOperations`, 25 in `ReferenceUpdater`, 14 in `JGitWorktreeOperations`, others), `git-store` and `git-forms`; `git-core/doc/design.adoc` 1327 | a reader checking a JGit statement against the managed version | JGit 7.8.0 is still named where 7.8.1 was checked (CLAUDE.md: name the version checked); reported unfixed in the PR; `design.adoc` 533 and 1323 name 7.8.0 deliberately (what was tested, what was approved) (re-read, counts by `git grep`) | minor |
| L3-5 | `SignatureVerification.java` 91 | a delta result beyond the array limit | the new Javadoc names `LargeObjectException.OutOfMemory`; JGit 7.8.1 `Pack.load` also throws `ExceedsByteArrayLimit` (leaf, from the sources jar; **not re-read**, an unverified lead) | info |

**Layer 3 not shown by reading:** the compile-neutrality of the Java edits, and any behaviour of the verification main classes.

**Layer 3 verdict:** findings — 4 minors, 1 info (unverified); no major, no blocker; reported to the operator in the same turn (a staged plan only on the operator's word).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md § Documentation | no unit test reads or verifies a document | conforms | three test files changed, comments and two `@DisplayName` strings only; no build or CI file in the diff (re-read) |
| spec Standing Constraints | no behaviour change | conforms | re-read: no code line changed; compile-neutrality not shown by reading |
| AGENTS.md § Releases and Conventions | no `.github/project.yml`, no release version, no dependency | conforms | no `pom.xml`, `module-info.java` or `.github` file among the 37 (leaf, consistent with `git show --stat`) |
| spec Standing Constraints | GDR-NFR-3: no secret or person data in examples | conforms | leaf scan of the 18 guides; the one person name in a design example was replaced |
| spec Standing Constraints | one template for the six modules | conforms | leaf: the same section order in each trio (the section lists above) |
| CLAUDE.md | name the JGit version checked | deviates | L3-4 |
| spec Done-when | link check and Sonar read at the head | deviates | layer 2 |

## Metrics and Anomalies

- Tokens: `total_tokens=76807515`; wall `total_wall_seconds=165085.0` (about 45.9 hours); all 16 finalize steps `done`; `effort` was not recorded (`unknown`).
- Review: the functional review was never clean; the owner closed it (`operator_override`, last review at `bce99d0`) and waived its re-fire at `2266b54` and `df2978c`; the merge was admitted with `head_binding_waived=functional-review`. Code review took seven rounds (6 spent, 3 operator-granted), its record shows `operator_override` at `df2978c` although the closing round was clean (a side effect of `loop-back close` used to place the waiver); the unified-triage loop-back budget is fully spent. Every round found a real error in text written to correct the previous finding.
- Anomalies: one early execution-log row for code-review carries invented figures (2263000 / 470 / 3200000), re-recorded with measured ones, the invented row remains; several inline step rows have unmeasured tokens; an extra zero sample inflates the 6-finalize accumulator; `finalize-step-simplify` was not re-fired at `df2978c` until the pre-merge head binding refused the merge. The plan-marshall configuration is stale (0.1.2210 against 0.1.2237).
- Sources: 30 candidate lessons (`plan-34-module-docs-001` to `-030`, queued, not yet dispositioned) and this landing message.

## Routing and Merge Behavior

- Review: CodeRabbit (required) and Sourcery reviews are on record; both predate the last three text commits, so the quorum proves participation, not review of the head. **Review numbers re-read** on 2026-12-06 (`runbook_lane review-gate --pr-number 109`): `unresolved_review_threads` 0, `review_body_findings_total` 0, handled 0, `merge_allowed: true` (`all_handled`). The landing wrote all three as `unknown` (no lifecycle step records them), so the re-read adds facts and contradicts nothing; the PR body says every inline thread was replied to and resolved.
- CI/merge: merged through the merge queue as a squash, `2f97ad1`; CI green at `df2978c` per the PR body (not shown by reading). No collision with PLAN-33, which runs beside it and shares `doc/README.adoc`; PLAN-33 has not landed.
- Sonar: `sonar_open_new_issues=0` is the roundtrip count of new-code issues; security hotspots were not read, so the full read is `unknown`.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-34 --status shipped`
- [x] row `pr` stamped `109`, `landing` stamped `landings/PLAN-34.md`, `plan_marshall_plan_id` stamped `plan-34-module-docs`
- [x] epic.md: Decisions entry for this analysis, Open Defects entries (layer-3 minors, the incomplete landing, the Done-when gaps), the `docs-currency-001` recurrence folded into the existing PLAN-30 follow-up entry
- [x] `landing-check`: `complete: false`, missing `effort`, `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled` — recorded as an Open Defect, the landing still reconciled
- [ ] the 30 candidate lessons: clustered by a second leaf into 14 clusters, **disposition awaits the operator** (see Follow-Ups)

## Follow-Ups

- Layer-3 minors L3-1 to L3-4 have no staged plan; they fit the container plan per module already open in `epic.md` (Open Defects, PLAN-16 to PLAN-29 minors) or a small fix plan on the operator's word. L3-1 and L3-4 are comment-only.
- The 30 lessons: proposed clusters C1 to C13 are in the inbox drain record of `epic.md` Decisions; nothing was written to the lessons store or to the plan-marshall repository.
