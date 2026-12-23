# PLAN-26: Tags on catalog entries and the own tag write of a bound person entry

epic: libraries-iteration-2
workstream: WS-07

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Two requirements that PLAN-18 wrote and no plan carried (handle-open of 2026-12-16, operator: split them, GDR-STORE-25
went to PLAN-20): GDR-DIR-15, tags on the entries of catalogs, and the third bullet of GDR-DIR-12, the tags of a bound
person entry change by an attested write of their own, by that user or an administrator, at any time. PLAN-19 holds
the tag catalogs, the catalog search and the tags a person entry carries through `create`, `bind`, `saveUnbound` and
`save`; this plan adds what those leave out. Read the requirements and ADR-0013 first; where this spec differs, they apply.

## Deliverables

1. **Tags on catalog entries (GDR-DIR-15).** An entry of any catalog other than a tag catalog may hold the field `tags`:
   references to tag catalogs that apply to `entries`, within each catalog's `cardinality`; an entry of a tag catalog
   holds none. `CatalogSnapshot` reads them, `CatalogEntry` exposes the valid ones, and a tag is invalid when it is
   malformed, unknown, of a catalog not applying to `entries`, or above the `cardinality`; an invalid tag makes the
   entry's catalog unreadable, as other invalid catalog content does (GDR-DIR-9). While a tag catalog cannot be read, the
   catalogs whose entries carry its tags stay readable and usable (only whether those tags exist goes unchecked), and a
   search naming such a tag answers as GDR-STORE-23 states. `CatalogQuery` of PLAN-19 gains the tag criteria
   (`TagCriteria`), matched against the entry's own tags (GDR-DIR-14's last bullet).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. **The own tag write of a bound entry (GDR-DIR-12).** The tags of a bound person entry change by an attested write of
   their own, by that user or an administrator, at any time, without any other field of the entry changing: the write
   checks every attempt against the tip (the reference resolves, its catalog is a tag catalog that applies to
   `persons`, its `cardinality` holds, a retired tag may stay and is never newly assigned, apart from the window of
   GDR-DIR-11), takes an `Attestation` like every write of the directory, and leaves the periodic confirmation as it is.
   The name and the shape of the call are decided before the code and put to the owner when the spec does not settle them.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
3. **Documentation.** `git-directory` `design.adoc`, `usage.adoc` (the tag field of a catalog entry and the tag write,
   each with a worked example from a test), `extending.adoc` and the README; the two `NOTE: Not met` lines of GDR-DIR-12
   and GDR-DIR-15 name what is met and by which plan; the `AGENTS.md` paragraph of `git-directory`.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
4. Corrections of PLAN-19's landing in `git-directory` (landings/PLAN-19.md L3-3, L3-2, L3-1, L2-1, L3-5). (a) `SearchText.refusal` (`SearchText.java:57-66` at `a6b18dfc`) refuses a text criterion holding an unpaired surrogate as `MALFORMED` naming its position, as the membership check does (`GitPersonDirectory.java:1132`) and as `Finder` promises (`Finder.java:32-34`: a malformed criterion is never answered with an empty list). (b) `git-directory/doc/usage.adoc` (:573-575) warns that `entry()` returns only the valid tags and `save` writes exactly the given list, so a read, edit and `save` drops every ignored stored tag, and a `Member` built without tags drops all of them; the behaviour stays (owner answer 2 of PLAN-19). (c) `withSubTeams()` without a membership: either it is `UNAVAILABLE` while the catalogs are stale, as `usage.adoc:354-355` and the design (:1169) say, or the documents say it answers as without the flag; the run decides and records it. (d) Tests reach the tag check on the tip for `save` and for the confirmation (`GitPersonDirectory.java:2158`, `:2464`), not only for `saveUnbound`. (e) Javadoc: the stale `@param contacts` at `GitPersonDirectory.java:2367` and `:2441`, the missing `@param tags` of `Entered` (:1660-1668) and `@param current` of `PersonTags.java:229-237`, the line above 120 characters at `PersonTags.java:52`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. A test method may
  declare `throws Exception` (owner, 2026-12-16). Every read of a commit, tree or blob goes through `RepositoryReader`
  of `git-core` (owner's repository pattern); no per-module copy.
- **Owner decisions are applied, not re-asked.** A question the spec does not settle goes to the owner through the
  question tool, never decided by the plan: the shape of the tag write of deliverable 2 is such a question.
- **Requirements change only on the owner's word.** The owner's word for the `NOTE` lines of GDR-DIR-12 and GDR-DIR-15
  was given with the staging of this plan (2026-12-16); any other change of a requirement needs it again.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **Data protection (GDR-NFR-3):** a tag value, a name or a subject hash never appears in a log line, exception message
  or result detail beyond what the result value carries; a refusal names the position of the tag, never the value.
- **No test verifies a document** (owner, 2026-12-04).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical
  commands in `CLAUDE.md`; `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one. The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A catalog entry holding a valid tag is returned by `Catalogs` with that tag, and a catalog search by that tag finds it
  (test); an entry of a tag catalog holding a `tags` field makes its catalog unreadable (test).
- A catalog entry holding an invalid tag (malformed, unknown, of a catalog not applying to `entries`, above the
  `cardinality`) makes its catalog unreadable, and a catalog whose tag catalog cannot be read stays readable (tests).
- The own tag write of a bound person entry changes its tags and no other field, by the user and by an administrator, is
  refused for a retired tag the entry does not hold and for any other invalid tag, and is attested (tests).
- The `NOTE: Not met` lines of GDR-DIR-12 and GDR-DIR-15 are gone or name what remains.
- A grep of the main sources for a broad catch or broad throw finds only `LocalRepositoryExtension`.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- `find(PersonQuery.text("\uD800"))` and the same text in a `CatalogQuery` answer `MALFORMED` naming the position (tests that fail at `a6b18dfc`); a `save` and a confirmation that set a tag the tip no longer admits are refused (tests); `usage.adoc` states that a `save` writes exactly the given tags; the `withSubTeams()` case behaves as its documents say (test).

## Claim Labels

- OBSERVED: GDR-DIR-12 (third bullet) and GDR-DIR-15 are in `doc/requirements/git-directory.adoc` at `491e90ec`, and
  GDR-DIR-15 carries "NOTE: Not met: design, implemented by PLAN-19"; PLAN-19's deliverables 3 and 4 hold the tag
  catalogs, the catalog search and the tags a person entry takes through `create`, `bind`, `saveUnbound` and `save`
  (PLAN-19 spec read 2026-12-16), and none holds the `tags` field of a catalog entry or a write of a bound entry's tags
  alone.
  - verdict: contradicted | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at a6b18dfc: git-directory.adoc:285 (GDR-DIR-15) now says implemented by PLAN-26 and :221-223 (GDR-DIR-12) says Met in part; the substance holds: no catalog-entry tags and no tags-only write exist. Rescoped by the re-grounding section of the spec (cleanup 2026-12-23).
- HYPOTHESIS: `CatalogSnapshot` reads a catalog entry into `CatalogEntry` with free `fields`, and PLAN-19 deliverable 3
  moves `color` and `icon` out of `fields`; whether `tags` can follow the same path without a second read is to be
  confirmed before building on it.
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: CatalogSnapshot.checkedEntry (:1162-1180) builds the entry from one key map, color/icon are typed keys (:164, :1180; CatalogEntry.java:48-49); checking referenced tags against other catalogs is a separate step.
- HYPOTHESIS: the existing person-entry write `save` of PLAN-19 deliverable 4 cannot change tags alone, so deliverable 2
  is a call of its own; confirm or refute before building on it.
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: GitPersonDirectory.java:2043-2044 and :2056 refuse a bound entry in save; confirm(..., contacts, tags) at :2323 changes tags only together with contacts and confirmed.

## Expected Surface

- HYPOTHESIS: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-directory/doc/`
- HYPOTHESIS: `git-directory/README.adoc`
- HYPOTHESIS: `doc/requirements/git-directory.adoc` (the two `NOTE` lines only, on the owner's word)
- HYPOTHESIS: `AGENTS.md`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/SearchText.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/PersonTags.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/PersonTagWritesTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/SearchTextTest.java`
- OBSERVED: `git-directory/doc/usage.adoc` [append]
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/README.adoc` (re-grounding 2026-12-23)

## Dependencies and Sequencing

- Depends on: PLAN-19
- Runs after PLAN-19 (the tag catalogs, `CatalogQuery`, the tags of a person entry; same `Catalogs`, `GitPersonDirectory`
  and `DirectoryConfiguration` files) and before or beside PLAN-20 (`git-forms`, which reads tag catalogs through the
  `CatalogResolver`; both touch `Catalogs.java`, so never in parallel with PLAN-20).

## Re-grounding at `a6b18dfc` (cleanup, 2026-12-23)

The orchestrator re-read this spec against `main` at `a6b18dfc` (after #197, #199, #204, #206, #208). Where the text above
differs from a point below, the point below applies.

1. Objective, claims and Done when: #208 changed the requirement notes. GDR-DIR-12 reads "Met in part … PLAN-26" (`doc/requirements/git-directory.adoc:221-223`), GDR-DIR-15 says implemented by PLAN-26 (:285), and GDR-DIR-11 (:195-196) and GDR-DIR-14 (:265-266) also name PLAN-26. Deliverable 3 updates all four NOTE lines; the owner's word given at staging covers GDR-DIR-12 and -15, ask it for GDR-DIR-11 and -14.
2. Deliverable 2: bound tags already change through `confirm(..., contacts, tags)` (`GitPersonDirectory.java:2323`), which also sets the confirmation; the tags-only write is still missing. `saveContacts`, `saveInitials` and `saveImage` are the pattern for a single-field write; put the name to the owner (for example `saveTags`).
3. Deliverable 1: today the `tags` key of an application entry is an ordinary schema-validated field in `fields`, and role and team entries refuse it as unknown (`CatalogSnapshot.java:1174-1196`, `:1305-1320`). `tags` becomes a typed key of every catalog other than a tag catalog, removed from the schema view and from `fields`: a behaviour change, documented. A catalog list file has a mapping at its root since #208.
4. Deliverable 1: "GDR-DIR-14's last bullet" is the tag-criteria bullet, the fourth (`git-directory.adoc:261`).
5. Deliverable 4 (corrections of PLAN-19) is appended from `landings/PLAN-19.md`.
6. The concept `doc/concepts/directory-and-catalogs.adoc` (:118, :242, :300, :331, :367, :383) and `doc/README.adoc` (:310-314) say "design of PLAN-26"; update them.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-26-tags-on-catalog-entries.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
