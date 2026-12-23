envelope_version=1
sender_type=plan
sender_id=rb-26-tags-on-catalog-entries
epic=libraries-iteration-2
kind=landing
created=2026-12-23T10:54:03Z

```landing-facts
schema=landing-facts/1
plan_id=rb-26-tags-on-catalog-entries
epic=libraries-iteration-2
pr=#211
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=high
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=6
review_body_findings_handled=6
sonar_open_new_issues=0
```

# Landing: PLAN-26 tags on catalog entries

Merged as `c1d32a9e` (pull request #211, one pull request, 32 files, all in `git-directory`, `doc/` and `AGENTS.md`).
The worktree is removed, the branch pruned locally and on the remote, `main` pulled.

## Deliverables

1. **Tags on catalog entries (GDR-DIR-15): done.** `CatalogEntry.tags()`, `CatalogQuery.withTags(TagCriteria)`,
   the typed key `tags` of every catalog other than a tag catalog (communication types included), read in two steps
   in `CatalogSnapshot`: form, tag catalog applying to `entries`, duplicate and cardinality per catalog; whether a
   tag names an entry across the catalogs on every read. New package-private `TagReferences` (shared with
   `PersonTags`) and `EntryTags`. Tests: `CatalogEntryTagsTest` (new), `CatalogCheckTest`, `CatalogQueryTest`,
   `CatalogTextsTest`.
2. **Own tag write of a bound entry (GDR-DIR-12): done.** `GitPersonDirectory.saveTags(author, attestation,
   pseudonym, tags)`, the shape the owner chose. Test: `SaveTagsTest` (new).
3. **Documentation: done.** `git-directory` design (new section GDR-DIR-15; GDR-DIR-1, -11, -12, -13, -14, NFR-3),
   usage (two worked examples from tests, the warning of 4b, known gaps), extending, README; requirement notes of
   GDR-DIR-11 (names the tags of a document, PLAN-20, as what remains), -12 and -14 (gone), -15 (`Design:` line);
   the concept, `doc/README.adoc`, ADR-0010, ADR-0013, the diagram `person-entry-structure.svg`, `AGENTS.md`. No
   document names PLAN-26 any more.
4. **Corrections of PLAN-19's landing: done.** (a) a text with an unpaired surrogate is `MALFORMED`
   `text: no well-formed text` in both searches, tests seen failing before the fix; (b) the warning in `usage.adoc`;
   (c) `withSubTeams()` without a membership: the documents were wrong, not the code, see Decisions; (d)
   `SaveTagsTest#shouldRefuseTagOnTheTipOfAnAttempt` and `#shouldBeUnavailableWhenCatalogsDetachBeforeAnAttempt`
   for `save`, the confirmation and `saveTags`; (e) the Javadoc fixes.

Every "Done when" is met as written; the evidence per criterion is the table in the body of #211. CI `verify` on
Java 25 and 27 green at the head `18613566`; Sonar `0` open, quality gate `OK`, new coverage 97.5 %.

## Hypotheses

- H1 (`CatalogSnapshot.checkedEntry` builds an entry from one key map with typed keys): corroborated,
  `CatalogSnapshot.java:1162-1180` at `9ec6ac77`.
- H2 (`save` refuses a bound entry, `confirm` writes tags only with the date): corroborated,
  `GitPersonDirectory.java:2100-2101` and `:2323` at `9ec6ac77`.
- The NOTE lines read as the spec's re-grounding says (GDR-DIR-12 "Met in part", GDR-DIR-15 "Not met") at `9ec6ac77`.

## Findings

- **Behaviour change for consumers.** `tags` is no longer shown to the schema of an application catalog and no
  longer among `CatalogEntry.fields()`; an application catalog with a field `tags` of its own meaning has to rename
  it. `CatalogQuery` and `CatalogEntry` gained a record component, so their canonical constructors changed.
- **Found by the reviewer, fixed (762e5b41).** (1) A catalog held back only for a tag naming no entry served no
  entry to the deletion rule of the catalog check, so a save repairing the tag could drop another entry of that
  catalog; the held-back entries are now the deletion baseline. (2) A write of tags returned without a commit when
  the entry read as the tags given although the stored field held more (`tags: [17, "skill:java"]`, a scalar, a key
  without a value). This was in `PersonYaml.updated` since PLAN-19 and held for `save` and the confirmation with
  tags too; all three now leave exactly their list.
- **Cross-catalog rule has an operational edge.** A commit outside `Catalogs.saveStep()` that removes an entry of a
  tag catalog makes every catalog carrying that tag unreadable until repaired (`usage.adoc`, Known gaps). A save
  with the check cannot cause it.
- **Person tags are outside the catalog check.** A repair of an unreadable tag catalog that omits an entry no
  catalog entry carries passes; persons storing that tag then hold it no more (documented).
- **Build bound.** `verify -Ppre-commit` ended once as terminal `timeout` at its learned 1000 s while another
  session built on the machine (load 24); no test had failed. The reruns with `--timeout 2700` took 978 to 1093 s.
- **Executor skew.** Executor 0.1.2312, lane 0.1.2313 (last number, distance 1): continued, as the owner's decision
  of 2026-12-22 allows.
- **Review gate count.** `review-gate` reported `review_body_findings_total: 0`; the body of CodeRabbit's review
  held 6 findings (1 architecture, 5 additional comments), all answered in one comment on the pull request. Sourcery
  did not review (monthly allowance used).

## Decisions taken without asking

- D1: `tags` is allowed on communication types too ("any catalog other than a tag catalog").
- D3: a tag twice in one entry is invalid.
- D4 (deliverable 4c): `withSubTeams()` without a membership answers as without the flag and reads no catalog for
  it; `usage.adoc` and `design.adoc` said `UNAVAILABLE` while the catalogs are stale and were corrected; a test pins
  the behaviour.
- D5: a tag naming an entry its tag catalog leaves out counts as unknown; a retired tag on a catalog entry is taken.
- D6: a catalog refused only by the cross-catalog rule keeps its parsed entries; its refusal is logged when it
  arises or changes, not with every commit of `main`.
- D7: `saveTags` has no size check before the save; the step refuses a file above 1 MiB.
- D8: `saveTags` assigns initials to a hand-written entry without them, as every attested write does.
- From the self-review: unchanged lines of touched files with an unused `catch` parameter or a repeated literal
  were left as they are (they predate #208, which touched the same files and landed with 0 open; Sonar reported
  none here either).
- **Commits no reviewer saw:** `762e5b41` (the two fixes and the document points from the review) and `18613566`
  (indentation of one test line). CodeRabbit reviewed `296157a5`, is marked `review_complete_after_handling`, and
  skipped the later head; it confirmed the answer in one of its two threads against the new revision.
- The skill `pm-dev-java:javadoc` of deliverable 4 was loaded only before the merge; its review rules were then
  checked against the Javadoc changes.

## Questions asked

1. Shape of the tag write: the owner chose `saveTags(Caller, Attestation, String, List<String>)` for bound entries
   only, returning the pseudonym, like `saveContacts`.
2. Requirement notes of GDR-DIR-11 and GDR-DIR-14: the owner agreed to update both, and to a `Design:` line for
   GDR-DIR-15.

## Residue

- Nothing of the spec is left open.
- For a follow-up, not started: the module refuses no retired tag set anew on a catalog entry (it writes no
  catalog; GDR-DIR-11 leaves this to whoever edits the catalog). The tags of a document stay with PLAN-20.
- Runbook: the quality gate reindented a continuation line inside a nested call twice (`296157a5`, `18613566`),
  each costing a further commit and a `verify`; the runbook could say that OpenRewrite indents such a line by eight
  further columns. A module-only test run needs `-am` with a `-Dtest` pattern and an explicit `--timeout`, which
  the runbook does not mention.
