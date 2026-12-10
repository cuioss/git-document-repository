# PLAN-18 landing: tags and the read-access convention (documents only)

epic: libraries-iteration-2
workstream: WS-07
PR: cuioss/git-document-repository #140, merged through the queue as `6987ebe` (base `fa4bfce`)
message: `plan-18-tags-concept-011.md` (`landing-check`: `complete: false`)

## Deliverable fidelity vs spec

| Spec deliverable | Fidelity | Note |
|---|---|---|
| 1 ADRs (read access, naming, topology) | shipped-modified | Four ADRs, 0010 to 0013: a fourth records tags and the display attributes. Two pointer notes on ADR-0006. |
| 2 Concept "Tags", data protection, schema documents, D14 | shipped-as-specified | Diagram `tag-catalog-and-search.svg`. |
| 3 Requirements | shipped-modified | GDR-GEN-6 to 8, STORE-22 to 25, DIR-9 to 15, FORMS-10 to 12; DIR-2 amended. `general.adoc` was not named by the spec. STORE-25 (draft search) and DIR-15 (tags on catalog entries) follow owner answers given during the run. |
| D1 to D15 | shipped | Each traces to ADR, concept and requirement; D15's "the application tells its administrator" is in the ADR only. |

15 files under `doc/`, 1559 insertions, 55 deletions; no code.

**Done-when not met:** `verify` on Java 21, 25 and 27. CI skipped the Java build for a documents-only change; the plan
ran Java 25 locally. The owner accepted an unknown Sonar count.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, reason: depth of a merged read, separate context). No build, no test.
**Verdict: layers 1 and 3 carried findings; layer 2 only notes. No blocker, two majors.**

Re-read by the orchestrator at `6987ebe` (marked "yes"); the rest are unverified leads.

| id | layer | severity | finding | re-read |
|---|---|---|---|---|
| M1 | 3 | major | `git-directory.adoc:201-207`: nothing says what happens to a stored person tag whose tag catalog cannot be read (it reads as "unknown", so invalid and ignored), or whether a later write keeps, drops or refuses an ignored tag. Dropping it loses data on a temporary failure. The PR body names both as open; no document records them. | yes |
| M2 | 3 | major | ADR-0012 `:64-70, :137-142`, `general.adoc:382-383`: the catalog history rewritten into `content` loses its signatures; nothing says how it passes `content`'s signature checks, or what happens to author names. The PR body names both as open; the ADR does not. | yes |
| m1 | 1 | minor | GDR-STORE-22 requires `UNAVAILABLE` on a stale source; `StoreIndex` has no public stale flag. A finder written naively returns partial lists. | partly |
| m2 | 3 | minor | No statement on which outcome refuses a write adding an unknown, malformed or over-cardinality tag (`git-directory.adoc:203` covers retired only). | yes |
| m3 | 3 | minor | No requirement says how the person directory obtains the tag catalogs it validates against. | no |
| m4 | 3 | minor | `CatalogQuery` on an unreadable catalog: `MALFORMED` (resolution, DIR-9) or `UNAVAILABLE` (STORE-22) is not stated. | partly |
| m5 | 3 | minor | ADR-0010 summary says "cannot read" where the body says "cannot decode". | no |
| m6 | 2 | minor | STORE-22 cites the no-paging answer; no requirement states it. | no |
| m7 | 3 | minor | The rename list omits `GitStoreLogMessages` `RELEASED`, `RELEASE_INCOMPLETE`, `RELEASE_NOT_COMPLETED` and `Result.Performed.release`. PLAN-22's "every name" covers them. | yes (log names) |
| m8 | 3 | minor | "must not use publish" has no scope and is not testable as written. | partly |
| m9 | 3 | minor | `Finder` states no expected outcome is thrown, not what an implementation may throw. | yes |
| m10 | 3 | minor | The rotation switch-over says nothing about the old cache clone, which holds the erased data. | partly |
| m11 | 3 | minor | Stale requirement ranges in three module READMEs (STORE 1-21, FORMS 1-9, DIR 1-8). | yes |
| i | 2, 3 | info | `git-directory/doc/design.adoc:21` still says every requirement is implemented (known); catalogs with own fields named `tags`, `color`, `icon` would clash; "checkpoint chain at that root" is loose. | partly |

Confirmed premises: `Catalogs` lists no catalog; `directory.persons.repository` defaults to
`directory.repository`; ADR-0011's `git-core` rename list is complete.

| rule | verdict |
|---|---|
| spec Done-when: `verify` on the CI matrix | deviates |
| D1 to D15 recorded | conforms (D15 partly) |
| requirement numbering without gaps | conforms |
| anchors and xrefs resolve | conforms (read, no link tool) |
| owner rule 2026-12-07: SPI states what it may throw | deviates (m9) |
| no test or build step verifies a document | conforms |
| doc style limits | not shown by reading |

## Routing (profile `consolidating`)

- **M1** → PLAN-19 spec, "Inbound": an owner question inside deliverable 4. No new deliverable.
- **M2** → Watch for the later rotation plan, outside this epic.
- **Spec drift against the landed requirements** → corrected: PLAN-22 gets deliverable 4 (`git-core` renames, owner
  2026-12-09) and loses "`git-core` is not touched"; PLAN-19 (declared catalog order) and PLAN-20 (`Deadlines.due`
  replaced, search fails as a whole) get "Inbound" sections.
- **m1, m11** → noted in the PLAN-19 and PLAN-20 "Inbound" sections. Other minors stay here.
- **Operator decision:** GDR-STORE-25, GDR-DIR-15 and the own tag write for bound entries have no deliverable, and
  PLAN-19 holds six of six.

## Metrics and anomalies

- Tokens `56,509,368`; wall clock `65,526` s (18 h 12 min) for 15 documents. The lane reports four code-review rounds
  and four functional-review rounds (candidates 008, 009); finalize took 80 % of the tokens (candidate 009).
- The functional review and the Sonar step closed as operator overrides.
- No code-review round read `a3ded7d`, `9f3eab3`, `35ad774`, `b46441c` (owner's waiver). This analysis read them.
- `plugin_version` 0.1.2254; `effort` unknown.

## Routing and merge behavior

- `review-gate --pr-number 140`, re-read 2026-12-10 after the merge: `unresolved_review_threads: 0`,
  `review_body_findings_total: 1`, `review_body_findings_handled: 0`, `merge_allowed: false`
  (`body_findings_undisposed`, CodeRabbit "additional" 1). The landing's values were `unknown`, so nothing is
  contradicted; the handled count is not re-verified. The finding (ADR-0011 `:40`, draft "state is never pushed",
  marked unverified by CodeRabbit, minor) is listed in the PR body as known.
- Sonar: `unknown` (CI skipped the Sonar build).
- `cleanup_owed=false`; the plan worktree is gone.

## Reconciliation actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] PLAN-19, PLAN-20, PLAN-22 specs corrected
- [x] candidate lessons: 001 → `2026-12-10-13-001`, 003 → `2026-12-10-13-002`; 002 discarded (covered by
  `2026-12-04-10-002`); 004 to 010 concern `plan-marshall`, discarded here
- [x] epic.md, resume anchor, `queue-view.md`

## Follow-ups

- **Operator:** where STORE-25, DIR-15 and the bound-entry tag write go; whether candidates 004 to 010 are sent to
  plan-marshall.
- **Owner questions:** M1 (asked by PLAN-19), M2 (the rotation plan).
