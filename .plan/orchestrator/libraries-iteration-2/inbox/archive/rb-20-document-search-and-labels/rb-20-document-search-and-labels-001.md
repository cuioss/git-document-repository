envelope_version=1
sender_type=plan
sender_id=rb-20-document-search-and-labels
epic=libraries-iteration-2
kind=landing
created=2026-12-24T01:17:16Z

```landing-facts
schema=landing-facts/1
plan_id=rb-20-document-search-and-labels
epic=libraries-iteration-2
pr=#224
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=high
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=5
review_body_findings_handled=5
sonar_open_new_issues=0
```

# Landing: PLAN-20 document search and labels

Pull request #224, merged through the merge queue as `79ad6a6e` on 2026-12-24. Worktree removed, branch
`feature/20-document-search-and-labels` pruned locally and on the remote, `main` pulled.

## Deliverables

1. `gdr-tag` format (GDR-FORMS-10): done. `CatalogReferences.tags`, `LinkFields.collectTags`,
   `CatalogResolver.tagCatalog` and `retired`; tests `CatalogFieldCheckTest`.
2. One library index entry (GDR-FORMS-11): done. `DocumentEntry`, one contributor per kind
   (`DocumentIndex.contributor`); `Deadlines.Entry`, `Stages.Entry`, their contributors and `Deadlines.due` are gone.
3. Document search: done. `DocumentIndex` as `Finder<DocumentIndex.Hit, DocumentQuery>`; tests `DocumentSearchTest`.
4. Documentation: done. `git-forms` and `git-store` design, usage, extending and README, requirements notes,
   ADR-0010, -0013, -0014, the concepts, the tag diagram and `AGENTS.md`.
5. Link field restricted to named catalogs (GDR-FORMS-12): done, with the schema keyword `gdr-catalogs`.
6. Draft search (GDR-STORE-25): done. `StoreWriter.draftFinder()` returns `DraftFinder` over `DraftQuery`;
   `StoreWriter.drafts` is gone.

Evidence at the final head `90d60936`: `verify -Ppre-commit` green locally with nothing rewritten; CI green on
Java 25 and 27; Sonar 0 open findings, quality gate `OK` with a new-code coverage of 95.2 %.

## Hypotheses

- `git-directory/.../Catalogs.java` is touched: confirmed. `Catalogs.retired(catalog, id)` is new and
  `Catalogs.tagCatalog` is the resolver's answer (`@Override`); `CatalogSnapshot.retired` beside it.
- `doc/resources/diagrams/` is touched: confirmed. `tag-catalog-and-search.svg` named the document field as design
  of PLAN-20 in a comment, its description and one label.

## Findings

- Review before the pull request (one agent): a closed `StoreIndex` never reported stale; the finder could read
  entries of two published indexes; the Javadoc of `CatalogResolver.retired` and two texts on a skipped document
  contradicted the code. Fixed in `67a685f4`.
- CodeRabbit on `67a685f4`: six inline findings, fixed in `f839ec0c`. The one of weight: a second stale check does
  not see a refresh that completes between two reads. `StoreIndex.view()` now gives the published index as a whole
  and the search reads every kind from one view.
- Review body: five further findings without a thread, fixed in `90d60936` and answered in one comment on the pull
  request. `review-gate` reported `review_body_findings_total: 0` for this body; the figure above is my own count.
- Sonar listed five code smells on `67a685f4` (S4449, S135 twice, S6878, S6539) and one on `873ae547` (S7475).
  All are fixed. S6539 counted 22 dependencies of `StoreWriter` against 20 allowed, which is why
  `draftFinder()` returns the own type `DraftFinder` instead of `Finder<Draft, DraftQuery>`.

## Decisions taken without asking

- "Stale" for the draft search is a closed writer (`UNAVAILABLE`); the spec does not define it for a source that is
  read on every call. Drafts are ordered by collection, then id.
- `StoreIndex.isStale()` is `true` also while a failed document is held and after `close()`. One document whose
  contributor keeps throwing makes the document search `UNAVAILABLE` until its source moves.
- New public API beyond the spec's list: `StoreIndex.isStale()`, `StoreIndex.view()` with `StoreIndex.View`,
  `DraftFinder`.
- `gdr-tag` stands on a string, on an array or on its items. The cardinality of a tag catalog counts across all tag
  fields of a document. The retired check applies to newly entered values only.
- A restricted link field refuses a link to a document.
- A document whose data do not match its schema tells no tags: a search with tag criteria is `MALFORMED` naming its
  key, a search without reads its state.
- `openStages` matches when every named stage is open. A state or stage known to at least one searched kind is a
  valid criterion. One finder covers the kinds of one repository.
- Due search: a history that cannot be read is `UNAVAILABLE`, a version that cannot be decoded `MALFORMED`.
- Requirement texts keep their "must replace `Deadlines.due`" and "must replace `StoreWriter.drafts`" wording; only
  the "Not met" notes went.
- Executor skew continued under the owner's decision of 2026-12-22: executor 0.1.2312, lane 0.1.2316.
- Commits no reviewer saw: `f839ec0c`, `873ae547`, `90d60936`. CodeRabbit reviewed `67a685f4` only and is marked
  `review_complete_after_handling`.

## Questions asked

- The keyword of deliverable 5, as the spec requires: the owner chose `gdr-catalogs` (2026-12-24).

## Residue

- `Deadlines.statuses` asks no stale question; it reads one view, but answers from a stale index as it did.
- `DocumentSearchTest#tagResolvedOnce` was not run against the code before its fix.
- Changed main-source lines without coverage remain in `CatalogReferences`, `DocumentEntries`, `DocumentIndex`,
  `SchemaValidator` and the defaults of `CatalogResolver` (13 of 466 lines at `67a685f4`).
- `CloneWrites.findDrafts` checks "closed" outside the maintenance lock, so a close between check and read is
  possible.
- Runbook: `review-gate` counted none of the five review-body findings. A local build that overlaps source edits
  compiles a mix of both states.
