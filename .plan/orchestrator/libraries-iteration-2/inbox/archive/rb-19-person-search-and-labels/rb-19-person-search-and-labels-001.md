envelope_version=1
sender_type=plan
sender_id=rb-19-person-search-and-labels
epic=libraries-iteration-2
kind=landing
created=2026-12-23T00:32:37Z

```landing-facts
schema=landing-facts/1
plan_id=rb-19-person-search-and-labels
epic=libraries-iteration-2
pr=#208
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
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

# Landing of PLAN-19: search contract, person and catalog search, tag catalogs, tags on persons

Pull request #208, merged through the merge queue as `a6b18dfc` on `main` (head `71cce277`). One pull request, no
split. Worktree removed, branch pruned locally and on the remote, main checkout at `a6b18dfc`.

## Deliverables

1. **Search contract in `git-store`** - done. `Finder<T, Q>`, `TagCriteria`, `PersonQuery`, `TagCatalog`;
   `PersonDirectory extends Finder<PersonEntry.Member, PersonQuery>`; `holders` removed; `PersonEntry.Member` carries
   `tags`.
2. **Person search in `GitPersonDirectory`** - done. `find(PersonQuery)`; `holders`, `unbound`, `unconfirmed` removed,
   their tests ask through `find`.
3. **Tag catalogs and catalog search** - done. `directory.catalogs[n].tag`, `Catalogs.find(CatalogQuery)`,
   `Catalogs.texts`, `Catalogs.tagCatalogs`, `CatalogEntry.Display`.
4. **Tags on persons** - done, along GDR-DIR-12 where it differs from the spec (see Decisions).
5. **Documentation** - done. Requirements notes, design, usage, extending and README of both modules, the concept
   `directory-and-catalogs`, four diagrams, `AGENTS.md`.
6. **Audit Notary R2 to R5** - done: texts per language, declared order, text criterion, sub-team membership. One
   reading to know: "combined with a tag criterion" is shown on `PersonQuery` only, because `CatalogQuery` holds no tag
   criteria (they belong to PLAN-26 with GDR-DIR-15). The pull request body says so.

Every "Done when" has its evidence in the pull request body. At the head `71cce277`: checks `build (25)`, `build (27)`,
`sonar-build` and `conclusion` green; `verify -Ppre-commit` without rewrites and `verify` with 4,822 tests locally;
Sonar `0` open (issues and hotspots, analysis revision equal to the head), quality gate `OK`, coverage on new code
98.2 %.

## Hypotheses

- Surface `git-store/src/main/java/.../store/` with new `Finder`, `TagCriteria`, `PersonQuery`, `TagCatalog`:
  confirmed, the four files exist.
- Surface `git-store/src/test/java/.../store/`: confirmed (`TagCriteriaTest`, `TagCatalogTest`, `PersonQueryTest`,
  `PersonEntryTest`, `TestPersonDirectory`).
- Surface `doc/resources/diagrams/`: confirmed, four diagrams (`directory-layout`, `person-entry-structure`,
  `first-login`, `tag-catalog-and-search`).
- OBSERVED `holders`, `unbound`, `unconfirmed` only inside `GitPersonDirectory`: held at `caadb7c8`
  (`GitPersonDirectory.java:1023`, `:1130`, `:1977`; interface `PersonDirectory.java:95`).
- OBSERVED `Catalogs` offers `entry` and `resolve` only: held.
- Beyond the expected surface: `doc/requirements/*.adoc` (notes and `Design:` lines), `doc/README.adoc`,
  `doc/concepts/*`, the implementation-state sentences of ADR 0006, 0010 and 0013, and the test double `TestPersons`
  of `git-forms` (a compile fix: it implemented `holders`).

## Findings

- **Gate 2 (fresh review agent)** found three defects, fixed in `79caf0f0` with tests that failed first: a commit or
  save changing only `catalog.meta.yaml` was neither reread nor checked; a text of combining marks alone matched every
  value; a membership with an unpaired surrogate answered an empty list instead of `MALFORMED`.
- **First Sonar analysis** (`79caf0f0`) listed five code smells no local build showed (`java:S1192` three times,
  `java:S1845`, `java:S8491`), fixed in `28a2ffc4`.
- **CodeRabbit** reviewed `59dffc7b`: five inline comments and seven findings in the review body, fixed in `2471f75e`
  but for one that is answered with a reason. Real defects among them: a text of marks around white space was
  accepted; the fold wrote a final sigma, so a sigma query missed it; the person search read the catalog snapshot
  once for the query and again per candidate. `review-gate` reported `review_body_findings_total: 0`; my own count is
  7 of 7 handled.
- **`main` moved twice** during the gates (`75270484`, then `22b0a23c`); each was merged and gate 1 rerun.
- **CI flake**: the job `build / quarkus-alignment` failed once at `71cce277` with HTTP 429 from Maven Central while
  resolving `cui-java-parent:2.2.0`; a rerun of the run passed.

## Decisions taken without asking

- **GDR-DIR-12 over the spec**: `create` and `bind` take no tags, `bind` keeps them; tags are set by `saveUnbound`,
  `save` and the confirmation with tags. No write that changes only the tags of a bound person (PLAN-26).
- **Query records hold their texts as given**; a refused criterion is a `MALFORMED` result of the finder naming the
  position (GDR-STORE-22/23 over "each record checks its syntax when built").
- **Not built**: GDR-DIR-15, the tag criteria of `CatalogQuery`, the own tag write (PLAN-26); GDR-STORE-25 (PLAN-20).
- **Catalog file format**: the root of a list file is a mapping (`entries` and the catalog's own keys); a root sequence
  is refused; a directory catalog keeps its own keys in `catalog.meta.yaml`. CodeRabbit's finding that a conversion of
  a sequence-root file is not checked against the old ids was answered, not fixed: no release reads the other format,
  and the rule for an unreadable tip applies.
- **Typed keys**: the schema of an application catalog is not shown `names`, `descriptions`, `color`, `icon`; a schema
  that requires one of them is violated by every entry (documented).
- **Text criterion**: bound 128 UTF-16 units; fold = strip, NFD without marks, the replacements of the initials, upper
  then lower case, final sigma to sigma; a text that folds to white space is `text: blank`.
- **Order of refusals** in `find`: unavailable, text, membership (`anyMembership: a team or role that is no well-formed
  text`), tags. One catalog snapshot answers a whole person search.
- **Stored tags**: two stored tags of a `one` catalog are both ignored.
- **`includeSubTeams`** follows `parent` downwards, naming a team below as the membership names its team.
- **`confirmedBefore` with `confirmationDueBefore()`** replaces `unconfirmed`.
- **A former assertion changed its input**: `holders(" ", role)` was `MALFORMED`; `Membership` refuses a blank team when
  built, so the test asserts a team that is no well-formed text.
- **Requirement text**: GDR-STORE-19 lost its holders bullet, GDR-STORE-24 reworded, GDR-DIR-3/-4/-5 name the person
  search, `Design:` lines added. Finder and a stale index: documented in the design of GDR-STORE-22.
- **`verify` ran with `--timeout 900`** after one run ended `timeout` at its learned bound of 437 s on a loaded machine.
- **Commits no reviewer saw**: `2471f75e` (the fixes of CodeRabbit's findings) and the merge `71cce277` of `main` at
  `22b0a23c`. CodeRabbit is marked `review_complete_after_handling`, its review of `59dffc7b` is on record, and it
  confirmed all five threads as addressed; its review of the later push was rate limited.
- **Sourcery** (optional) refused the size: 6,249 changed lines against its limit of 2,500. No split.
- **Executor skew at the end**: executor `0.1.2312`, lane `0.1.2313` (match at the start); continued under the owner's
  rule for a distance of at most 10 in the last number.

## Questions asked

Three, through the question tool on 2026-12-22, all answered with the recommendation:

1. A stored person tag whose tag catalog cannot be read: returned unchecked; a search naming such a tag is
   `UNAVAILABLE`.
2. A stored invalid tag and a later write: kept unless the write sets tags; a write that sets tags writes exactly its
   list.
3. A write setting an invalid tag: `MALFORMED` naming position and rule, never the value; an unreadable tag catalog or
   stale catalogs: `UNAVAILABLE`; nothing written.

## Residue

- PLAN-26: tags on catalog entries, tag criteria of `CatalogQuery` (then the text criterion of `CatalogQuery` combined
  with a tag criterion), the tag write of a bound person. PLAN-20: draft search and the document side.
- `TestPersons` of `git-forms` answers every query `NOT_SUPPORTED`, also a malformed one; left as it is.
- Runbook: CodeRabbit was rate limited when the pull request opened (about 90 minutes of waiting), and a trigger two
  minutes before the end of the window was answered with the rate limit again. `review-gate` parsed none of the seven
  findings of CodeRabbit's review body (layout `actionable-findings-layout:v1`).
