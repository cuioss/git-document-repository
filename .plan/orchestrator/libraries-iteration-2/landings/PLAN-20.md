# Landing analysis: PLAN-20, document search and tags

- Pull request: #224, merged through the merge queue as `79ad6a6e` on 2026-12-24 01:16 UTC (head `90d60936`, 62 files,
  +4039 / −828, one PR).
- Run: `/land-spec`, Fable 5.2. Landing message `rb-20-document-search-and-labels-001` (landing-check: complete except
  `total_tokens`).
- Re-read after the merge: `merge_allowed: true`, 0 unresolved threads; `build (25)`, `build (27)`, `sonar-build` and
  `conclusion` pass. The gate counts 0 review-body findings against the run's 5 (known parser gap). Sonar's open count is
  **not re-verified**; the run reports 0.
- By the run's report CodeRabbit reviewed `67a685f4` only; `f839ec0c`, `873ae547` and `90d60936` (its fixes) nobody reviewed.
- Plan profile: `consolidating`.

## Fidelity

`F/` = `git-forms/src/main/java/.../forms/`, `T/` its tests; lines at `79ad6a6e`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | Format `gdr-tag` (GDR-FORMS-10) | yes | `F/CatalogReferences.java:164-243`, `F/LinkFields.java:105-126`; `T/CatalogFieldCheckTest.java` |
| 2 | One library index entry | yes | `F/DocumentEntry.java:56`, `F/DocumentEntries.java:108-134`; `T/StagesTest.java`, `T/DeadlinesTest.java` |
| 3 | Document search | yes, M2 | `F/DocumentIndex.java:226-251`; `T/DocumentSearchTest.java` |
| 4 | Documentation | partly | M3: one stale statement; m1, m2 |
| 5 | Restricted link field (GDR-FORMS-12) | partly | M1: string fields only |
| 6 | Draft search (GDR-STORE-25) | yes | `DraftFinder`, `DraftReferences.java:360-406`; `StoreWriterDraftTest.Listing` |

## Three-layer analysis

One read-only leaf (level 3; one landing, one leaf). By reading: no build, no test run. The orchestrator re-read M1 to M3, m1 and
m3 at their lines; the rest and the "no defect" answers are the leaf's reading. Layer 1: the spec was silent on the two points
behind the majors. Layer 2: every deliverable traces to code and to tests that can fail. Layer 3: two majors, no blocker.

- **M1 major, a declared restriction checks nothing on an array.** Schema `{"type": "array", "format": "gdr-link",
  "gdr-catalogs": ["role"], "items": {"type": "string"}}`. `F/SchemaChecks.java:327-337` asks for the format beside the
  keyword, not for the type, and accepts it; `F/LinkFields.java:81-92` collects a location only when its value is a string.
  Any item is saved: another catalog, a retired or missing entry, plain text. `gdr-tag` takes the format on the array
  (:105-126), so the shape is a likely one. The same silent gap exists for a plain `gdr-link` and `gdr-person` on an array,
  since before this plan.
- **M2 major, one document that no longer matches its schema ends every tag search.** `F/DocumentEntries.java:196-205` tells no
  tags for such data, `F/DocumentIndex.java:333` then fails the search as `MALFORMED`, before it looks at the other criteria. A
  schema change that refuses one old finalized or frozen document stops every tag search of the kind and every one without a
  kind. GDR-FORMS-11 asks this only for a document that cannot be decoded. Documented, and named by the run as decided
  without asking.
- **M3 minor, false document:** `git-forms/doc/usage.adoc:19` names the index contributors of `Stages` and `Deadlines`, which
  are gone.
- m1 minor: `DocumentIndex.find` asks `isStale()` (:226) and takes the view later (:241); a refresh between them that leaves a
  source unread gives `OK` with older entries of that source.
- m2 minor: `StoreIndex.isStale()` is true from the report of a move until its refresh published (`invalidate`, :228-238), so a
  search beside a save can answer `UNAVAILABLE` for a moment; the Javadoc names only a move during a refresh.
- m3 minor: the default of `CatalogResolver.retired` answers `false`, documented; an application resolver that has retired
  entries and does not override it is not refused.
- m4 minor, tests: no second attempt for the retired check, none that all kinds are read from one view.
- Infos: `findDrafts` checks "closed" outside the lock; the same tag in two fields counts twice for a catalog of cardinality
  one; one failing document makes every search `UNAVAILABLE`, as documented; an unreadable part now makes the whole entry
  unreadable; `FormSchema.CATALOGS` is missing in the run's list of new API.

## Conformance

No broad catch or throw, no new conversion of JGit exceptions, no test reads a document, no dependency, no `.github` change, no
value, tag or pseudonym in a detail.

## Run report leads

Confirmed: deliverables 1, 2, 3, 6, both hypotheses, the listed decisions, the residue on `statuses` and `findDrafts`.
Overstated: "Documentation: done", "Link field restricted: done". Not checked: coverage, Sonar and review history.

## Routing (consolidating)

- PLAN-30 deliverable 4: M1 (with `gdr-link` and `gdr-person`), M3, m1 and its sentence in `design.adoc`.
- M2: owner question, epic.md, Decisions 2026-12-24.
- PLAN-10 (it changes `StoreIndex`): the Javadoc of m2, as a re-grounding point.
- Stay here: m3, m4, the infos.
- Closed by this landing: the watch "Work from PLAN-18" (GDR-STORE-25).

## Metrics

Tokens unknown. 62 files, +4039 / −828.
