# Landing analysis: PLAN-19, person search and labels

- Pull request: #208, merged through the merge queue as `a6b18dfc` on 2026-12-23 (head `71cce277`, 68 files, one PR).
- Run: `/land-spec`, Fable 5.2, `effort=high`. Landing message `rb-19-person-search-and-labels-001` (landing-check:
  complete except `total_tokens`).
- Review gate after the merge: `merge_allowed: true`, 0 unresolved threads; the last review came 21 minutes before the
  merge. The gate counted 0 review-body findings against the run's 7 (known gap; CodeRabbit's
  `actionable-findings-layout:v1` is not parsed).
- Three owner questions asked through the question tool, all answered with the recommendation (tag catalog unreadable,
  invalid stored tag on a later write, write setting an invalid tag).
- Plan profile: `consolidating`.

## Fidelity

`S/` = `git-store/src/main/java/.../store/`, `D/` = `git-directory/src/main/java/.../directory/`, `T/` its tests.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | Search contract in `git-store` | yes; records do not check syntax when built, the finder answers `MALFORMED` (GDR-STORE-22/23) | `S/Finder.java:46-60`, `S/TagCriteria.java:46-62,201-206`, `S/PersonQuery.java:54-76`, `S/PersonDirectory.java:114` |
| 2 | Person search, old reads removed | yes; no caller of `holders`, `unbound`, `unconfirmed` left | `D/GitPersonDirectory.java:1092-1121`; `T/PersonSearchTest.java:229` |
| 3 | Tag catalogs and catalog search | yes | `D/Catalogs.java:534,583,594`, `D/DirectoryConfiguration.java:323-349`, `D/CatalogEntry.java:160`; `T/CatalogSearchTest` |
| 4 | Tags on persons | yes, along GDR-DIR-12 (no tags at `create`/`bind`) | `D/PersonTags.java:94-259`, `D/GitPersonDirectory.java:2158,2464`; `T/PersonTagWritesTest` |
| 5 | Documentation | yes, with L3-1, L3-2, L3-5 | READMEs, design, usage, extending, concept, four diagrams, `AGENTS.md` |
| 6 | Audit Notary R2 to R5 | yes but L1-1 | `T/CatalogSearchTest.java:296,375,540,568`, `T/PersonSearchTest.java:312,356,388` |

## Three-layer analysis

One read-only leaf (level 3); the orchestrator re-read `D/SearchText.java:40-80`, `git-directory/doc/usage.adoc:570-576`
and `D/GitPersonDirectory.java:1009-1015`.

### L1 (spec)

- L1-1 minor, deliberate: the "Done when" clause "text criterion of `CatalogQuery` combined with a tag criterion" is
  not met — `CatalogQuery` holds no tag criteria (`D/CatalogQuery.java:43`); GDR-DIR-15 moved to PLAN-26 (decision of
  2026-12-16), and the requirement note on GDR-DIR-14 says so.
- L1-2 info: the run's decisions taken without asking contradict no requirement or owner answer.

### L2 (tests)

- **L2-2 minor, a test that cannot fail.** `git-store/src/test/.../PersonQueryTest.java:140-176` checks the refusals of
  the test double `TestPersonDirectory`, so no defect of shipped refusal logic can fail it; `git-store/doc/design.adoc:2182`
  cites one of them as a test of the finder contract.
- L2-1 minor: no test reaches the tag check on the tip for `save` or the confirmation (`D/GitPersonDirectory.java:2158,
  2464`); both tip tests (`T/PersonTagWritesTest.java:581-671`) use `saveUnbound`.
- L2-3 info: missing negatives — `withSubTeams()` without a membership while stale; a `one` catalog with one valid and
  one unknown tag; a text with an unpaired surrogate.
- L2-4 info: the "value not logged" assertion for `icon: ''` looks for `''` (`T/CatalogSearchTest.java:247-249,276`).

### L3 (correctness and documents)

- **L3-3 minor, false claim.** A membership with an unpaired surrogate is refused (`D/GitPersonDirectory.java:1132`), a
  text with one is not (`D/SearchText.java:57-66`, no surrogate check): `PersonQuery.text("\uD800")` answers `OK`.
  `S/Finder.java:32-34` says a malformed criterion is never answered with an empty list.
- **L3-2 minor, a misleading consumer statement.** `git-directory/doc/usage.adoc:573-575` says an ignored stored tag
  leaves "the entry otherwise unchanged"; `entry()` returns the valid tags only (`D/GitPersonDirectory.java:1011-1014`)
  and `save` writes exactly the given list, so read, edit a name and `save` drops every ignored tag (for example after a
  catalog changes from `many` to `one`); a `Member` built with the six-argument constructor (`S/PersonEntry.java:100-103`)
  drops all tags. The behaviour matches owner answer 2; the guide does not warn.
- L3-1 minor: `withSubTeams()` is documented `UNAVAILABLE` while stale (`git-directory/doc/usage.adoc:354-355`,
  design :1169); without a membership it returns early (`D/GitPersonDirectory.java:1186`) and answers `OK`.
- L3-4 minor, for the owner: the fold drops every `\p{M}` (`D/SearchText.java:44,78`), the vowel signs of Indic and Thai
  scripts included, so "रोम" matches "राम". GDR-DIR-13 asks to ignore case and diacritics; the design states "every
  combining mark". A documented limit that over-matches.
- L3-5 minor: Javadoc — `@param contacts` left at `D/GitPersonDirectory.java:2367,2441` (now `Confirmed given`/`written`);
  `Entered` (:1660-1668) has no `@param tags`; `D/PersonTags.java:229-237` no `@param current`; `D/PersonTags.java:52`
  above 120 characters.
- L3-6 info: `PersonQuery.toString()` prints tag criteria and memberships, hides the text.
- L3-7 info: an unknown tag counts toward cardinality `one` (`D/PersonTags.java:117-127`), per GDR-DIR-12's text.
- L3-8 info: `PersonDirectory.find` lets other provider exceptions propagate, `Finder` names only the
  `NullPointerException`; `TestPersons` of `git-forms` answers `NOT_SUPPORTED` to a malformed query.

Checked and fine: cycles of teams make the catalog unreadable, so the sub-team walk ends (`D/CatalogSnapshot.java:1056-1090`);
one catalog snapshot answers a person search; no name, tag value, subject hash or query text in a log line, exception
message or result detail.

## Conformance

Only specific catches; no `pom.xml`, `.github` or `LogRecord` holder change; no test reads a repository document. No deviation.

## Run report leads

All confirmed (the four `git-store` types, four diagrams, removal of the old reads, `create`/`bind` without tags, the
cardinality rule, `includeSubTeams`, the refusal order, the marks-only and surrogate-membership fixes, `TestPersons`).
"Every Done when has its evidence" holds with L1-1, which the run states itself. Not checked: CI, test count, Sonar,
review counts, the Maven Central 429 flake.

## Routing (consolidating)

- **Deliverables:**
  - L3-3 with L3-2, L3-1, L2-1 and L3-5 (all `git-directory`) → **PLAN-26 deliverable 4** (PLAN-26 goes to 4).
  - L2-2 (`git-store` test of the double, and the design citation) → **PLAN-28 deliverable 4** (PLAN-28 goes to 4).
  Kept apart so PLAN-26 and PLAN-28 stay disjoint and can run side by side.
- **For the owner:** L3-4 (the fold drops Indic and Thai vowel signs).
- Residue, recorded here: L1-1 (PLAN-26 carries it), L2-3, L2-4, L3-6 to L3-8.
- **PLAN-26 re-grounding:** its claims and Done-when describe GDR-DIR-12/15 as "Not met … implemented by PLAN-19"; at
  `a6b18dfc` GDR-DIR-12 reads "Met in part … PLAN-26" (`doc/requirements/git-directory.adoc:221-223`), tags of bound
  entries already change by confirmation, and a catalog list file must have a mapping root. Corrected in the cleanup pass
  of 2026-12-23.
- Run residue for `/land-spec`: CodeRabbit was rate limited at the PR's opening (about 90 minutes); `review-gate` parses
  none of the review-body findings of `actionable-findings-layout:v1`; `verify` needed `--timeout 900` on a loaded machine;
  CI `quarkus-alignment` flaked once on HTTP 429 from Maven Central.

## Metrics

Tokens unknown. 68 files, +7251 / −625.
