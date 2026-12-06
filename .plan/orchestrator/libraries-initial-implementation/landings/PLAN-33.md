# Landing Analysis: PLAN-33 — documentation currency: concepts, ADRs and clients aligned with the code, design text moved out of requirements

epic: libraries-initial-implementation
workstream: WS-06
pr: #111 (https://github.com/cuioss/git-document-repository/pull/111), merged through the merge queue as a squash, `703fac7` (parent `2f97ad1`); the first attempt, PR #110, was closed (see Routing)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-06 from the landing message `docs-currency-023`, corroborated against git (`git diff 2f97ad1 703fac7`), the CI abstraction (`ci pr view --pr-number 111`: state merged), the merged documents and code, and the PR body (the plan's own record of the owner's answers). The message is a lead, not a fact.

## Deliverable Fidelity vs Spec

The spec staged four deliverables (concepts, ADRs, clients, the moved design text with the open-defect NOTEs); the landing reports `deliverables_total=5`, `deliverables_done=5`, the fifth being the guides the operator added to the scope during the run. The squash commit touches 34 files (580 insertions, 355 deletions): documents, one SVG (`doc/resources/diagrams/save-sequence.svg`) and a comment in `pom.xml` (re-read: no test, script, workflow or build file, no `.plan` path).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 concepts | shipped-as-specified | eight concepts changed (module-structure, storage-engine, git-as-document-persistence, data-protection, directory-and-catalogs, schema-driven-documents, evidence-and-companion-stores, identity-and-signing); JGit strings moved to 7.8.1 |
| 2 ADRs | shipped-as-specified | ADR 0001, 0003, 0005, 0006, 0008 and 0009 changed, each with a dated "Corrected on 2026-12-04" NOTE, status left Accepted; 0002, 0004 and 0007 untouched |
| 3 clients | shipped | `doc/clients/pm-mcp-core.adoc` re-pointed; the release outcomes it names match `DocumentRelease` |
| 4 moved design text, open-defect NOTEs | shipped, one claim wrong | the dependency table, test class names and `dependency:tree` note moved into the module designs, the four open defects `NOTE:`d under their requirements; the NOTEs claim a tracking state the epic does not hold (L3-1) |
| 5 (added) the guides | shipped, operator-extended scope | exactly three guides changed: `git-directory/doc/usage.adoc`, `git-timestamp/doc/usage.adoc`, `git-timestamp/doc/extending.adoc`, plus the design edits the PR discloses |

Not borne out by the diff (leaf, **not re-read**): the PR lists a `git-store/doc/design.adoc` correction in GDR-NFR-2 that has no hunk there, and a `git-testing` row naming GDR-TEST-1 to GDR-TEST-4 that was already in `doc/README.adoc`.

## Three-Layer Analysis

The landing was read on three layers by one read-only `execution-context-level-3` leaf on the `orchestrator.analyze` surface (resolved level `level-3`, source `plan.effort`; `--workflow plan-marshall:plan-orchestrator/standards/three-layer-analysis.md`). The orchestrator re-read the points marked "re-read" at `703fac7`; the leaf's other `checked` points are the leaf's reading, **not re-read**, and count as unverified leads.

- **Dispatch:** one read-only leaf per landing — reason: 34 documents across concepts, ADRs, requirements and six module designs, whose statements can only be established by reading the code they describe; one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (two spec miscounts, not re-read); layer 2 findings (one unexplained deliverable count, two PR claims not borne out, not re-read); layer 3 findings (five minors, one info, the first five re-read) — **no blocker, no major.**
- **Not shown by reading:** `verify` (3059 tests), the link check (0 broken of 1398), the Sonar count, the JGit 7.8.1 source citations of `storage-engine.adoc` (no JGit source is readable here), the run results quoted in the module designs (`dependency:tree` of 2026-12-06, the POM answer), who decided the review rounds.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The four OBSERVED labels hold at `2f97ad1` (ADR-0005 lines, `YamlWriter` quoting, `pom.xml` 42, `InCoreMerger` use) | checked | confirms | leaf; not re-read |
| L1-2 | The spec says eight ADRs but names nine; its Done-when "eight concepts and eight ADRs" does not fit the repository | checked | refutes | leaf; not re-read; the plan shipped what the repository holds |
| L1-3 | The Expected Surface lists no module design and no guide and calls the plan disjoint from PLAN-34 by directory, yet the moved dependency tables and NFR-3 tests can only land in `git-*/doc/design.adoc` | checked | refutes | leaf; not re-read; the plan ran beside PLAN-34 and both touched guides and designs, no conflict recorded |

**Layer 1 verdict:** findings — 2 minors, nothing to correct (the spec is shipped and archived).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 to 5 | 34 files, every one explained by a deliverable, the moved text, the Scope note (`git-testing.adoc`, `save-sequence.svg`) or the operator-extended guides | none by design (no test verifies a document) | `deliverables_total=5` against four in the spec (the fifth is the guide scope); two PR claims not borne out (above) | checked |

Done-when against the record: `verify`, the link check and the Sonar read at the head are asserted by the PR and the narrative and cannot be shown by reading; the landing wrote `sonar_open_new_issues` as `unknown` while the narrative says the round trip read 0 (`count_status` confirmed).

**Layer 2 verdict:** findings — 1 minor, 2 info.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `doc/requirements/git-store.adoc` 249-251, 289-293; `doc/requirements/general.adoc` 101-107 | a reader following "Tracked as a follow-up plan in the orchestrator record ... entry `GDR-STORE-19`" (and `-21`, `GDR-GEN-3`) | the epic holds the four defects as open items with no staged plan, and both `GDR-GEN-3` NOTEs cite the same entry id for two defects; the requirement documents assert a tracking state that does not exist (re-read) | minor |
| L3-2 | `git-directory/doc/design.adoc` 230-232 and 284-285, `doc/concepts/directory-and-catalogs.adoc` 143-145 versus `PersonSave.java` 298-316, 340 | a save whose fetch, tip read, precheck or already-saved result ends before `saveDraft` | the design says a refused or failed save "leaves its local draft"; in those four branches no draft exists, and "until the draft expiry removes it" names no trigger (the store schedules none; the PR lists this under "Left for the owner") (re-read at `PersonSave`; the two other places not re-read) | minor |
| L3-3 | `git-core/doc/design.adoc` 1334 versus `pom.xml` 58-81 | a reader of the GDR-GEN-1 dependency paragraph | it says only JGit and JOL are managed in the root POM, the others by `cui-java-parent`; the root POM also manages `snakeyaml-engine`, `json-schema` and `slf4j-api`, as `module-structure.adoc` and the `git-forms` design say (re-read) | minor |
| L3-4 | `doc/concepts/storage-engine.adoc` 102 and `doc/adr/0003` 35 versus `ExplicitSave.java` 890 | the applied-draft reference cannot be written | "the failure is logged": it is a `LOGGER.debug` with the exception class and no `LogRecord`, so an operator at INFO sees nothing (re-read at `ExplicitSave`; the concept line not re-read) | info |
| L3-5 | `doc/requirements/general.adoc` 345-355 | a module owner reading GDR-GEN-5 | the "must build test doubles with EasyMock" bullet is a must while only `git-core` and `git-testing` declare EasyMock (re-read: `git grep easymock` over the poms), and unlike the four open defects it has no NOTE; the open item (a) of `epic.md` already tracks "GDR-GEN-5 EasyMock in four modules" | minor |
| L3-6 | `doc/requirements/general.adoc` 147, `git-store.adoc` 291 | residual decision text | the owner's decision and an acceptance date still sit in requirements, so deliverable 3 is only partly cleared (leaf, not re-read) | info |

Checked and clean by the leaf, **not re-read**: the four NOTEs hold against the code (`FormsOutcome.java` 32; `GitIdentity` 150, 218, 260, 275; `StoreWriter` taking the `Author`; the delta limit in the `git-store` design 1444-1478); requirement anchors count 9/15/21/9/8/2/4 without a gap; the new GDR-NFR-3 design sections exist; the 20 cited test classes exist; the directory and storage statements match `GitPersonDirectory`, `CatalogSnapshot`, `ExplicitSave`, `StoreReferences` and `DraftExpiry`; the ADR corrections match the code; the pom comment names 7.8.1 and no `7.8.0` remains in concepts, ADRs, clients or requirements.

**Layer 3 not shown by reading:** the JGit source citations, and every run result quoted in the documents.

**Layer 3 verdict:** findings — 4 minors, 2 info; no major, no blocker; reported to the operator in the same turn (a staged plan only on the operator's word).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md § Documentation | no test, script or build step verifies a document | conforms | re-read: the only non-`.adoc` files are one SVG and `pom.xml` |
| AGENTS.md § Releases and Conventions | no behaviour change, no dependency, no `.github` or release version | conforms | the `pom.xml` edit is a comment (lines 42-44) |
| AGENTS.md § Documentation | requirements hold "must" statements, design in the module, ids without gaps | conforms, with L3-5, L3-6 | anchor counts 9/15/21/9/8/2/4 (leaf) |
| CLAUDE.md | name the JGit version checked | not shown by reading | every changed citation names 7.8.1; the sources could not be read |
| AGENTS.md GDR-NFR-3 | no secrets or person names | conforms | leaf scan of the added text |
| spec Done-when | `verify`, links, Sonar at the head | not shown by reading | runs |
| spec Standing Constraints | stop review after the second round and put ship, cut or redesign to the owner | not shown by reading | the PR records four rounds with owner choices; no artifact shows who decided |

## Metrics and Anomalies

- Tokens: `total_tokens=40380705`; wall `total_wall_seconds=183047` (about 50.8 hours); `effort=high`; all finalize steps `done`, `archive-plan:pending`.
- Review: code review 0 blocking and 5 advisory (4 rules cited); the functional review ended on an operator close (three findings accepted, the operator's scope extension to three guides), so no functional verdict counts are carried. Five advisory items and four further Minor CodeRabbit items of the fourth round were left as follow-ups, listed in the PR under "Left for the owner" and in `docs-currency-022`.
- Anomalies: the plan was run beside PLAN-34 and wrote 21 candidate lessons; its lessons describe the functional-review rubric grading an operator-sanctioned scope extension as blocking, three review rounds spent on criteria evidenced only by later finalize steps, a host that backgrounded a foreground build at about 180 seconds, and a review-bot account quota treated as a per-PR window. The plan-marshall configuration is stale (0.1.2210 against 0.1.2237).

## Routing and Merge Behavior

- Review: CodeRabbit, Sourcery and a third bot reviewed; every thread was answered and resolved before the merge. **Review numbers re-read** on 2026-12-06 (`runbook_lane review-gate --pr-number 111`): `unresolved_review_threads` 0, `review_body_findings_total` 0, handled 0, `merge_allowed: true` (`all_handled`). The landing wrote the three numbers and `sonar_open_new_issues` as `unknown` because this lifecycle run has no review-gate or sonar-gate step; the re-read adds facts and contradicts nothing.
- CI/merge: squash through the merge queue as `703fac7`. A review-bot account quota (not a per-PR window) stopped the first PR, #110, which was closed; the work was recreated as #111 (lesson `docs-currency-020`: a new PR number cannot reset an account quota, the run lost hours).
- Sonar: the round trip at the merge head read 0 new-code issues (`count_status` confirmed, the narrative); the landing's own value is `unknown`; security hotspots not stated.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-33 --status shipped`
- [x] row `pr` stamped `111`, `landing` stamped `landings/PLAN-33.md`, `plan_marshall_plan_id` stamped `docs-currency`
- [x] epic.md: Decisions entry for this analysis, Open Defects entries (layer-3 findings, the incomplete landing), the plan's four "left as follow-up" items noted
- [x] `landing-check`: `complete: false`, missing `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled`, `sonar_open_new_issues` — recorded as an Open Defect, the landing still reconciled
- [ ] the 21 candidate lessons: clustered into 11 clusters by a second leaf; the covered ones are discarded, the new plan-marshall ones await the operator (see Follow-Ups)

## Follow-Ups

- L3-1 to L3-5 have no staged plan; they fit the container plan per module of the open item (b), or a small documentation fix plan on the operator's word. The NOTEs of L3-1 could be reworded to say "open defect of the epic record" without a plan claim, or the entries added.
- The lessons: the plan-marshall ones (functional-review scope extension, criteria evidenced by later steps, description-drift on Decisions, the 180-second foreground ceiling, the account-quota classification, advisory findings lost at merge) are not forwarded yet; the five concrete documentation defects of `docs-currency-022` are a follow-up for this repository, not a lesson.
