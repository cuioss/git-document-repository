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

## Claim Labels

- OBSERVED: GDR-DIR-12 (third bullet) and GDR-DIR-15 are in `doc/requirements/git-directory.adoc` at `491e90ec`, and
  GDR-DIR-15 carries "NOTE: Not met: design, implemented by PLAN-19"; PLAN-19's deliverables 3 and 4 hold the tag
  catalogs, the catalog search and the tags a person entry takes through `create`, `bind`, `saveUnbound` and `save`
  (PLAN-19 spec read 2026-12-16), and none holds the `tags` field of a catalog entry or a write of a bound entry's tags
  alone.
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: git-directory.adoc GDR-DIR-12 (:207) and GDR-DIR-15 (:268) still carry 'NOTE: Not met: design, implemented by PLAN-19' (:228, :283); PLAN-07 added GDR-DIR-16 to 18. Earlier evidence: doc/requirements/git-directory.adoc GDR-DIR-12 (third bullet) and GDR-DIR-15 read 2026-12-16; GDR-DIR-15 NOTE says implemented by PLAN-19; PLAN-19 spec deliverables 3 and 4 read: catalogs, search, person tags only
- HYPOTHESIS: `CatalogSnapshot` reads a catalog entry into `CatalogEntry` with free `fields`, and PLAN-19 deliverable 3
  moves `color` and `icon` out of `fields`; whether `tags` can follow the same path without a second read is to be
  confirmed before building on it.
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: CatalogEntry.java:43-44 has no tags component, and 'tags' occurs in no main source of git-directory or in PersonEntry.java. Earlier evidence: CatalogSnapshot.java:824-829 builds CatalogEntry with application fields in a LinkedHashMap; CatalogEntry.java:43-44 has no tags or display component; whether tags can follow the color/icon path without a second read stays an outline question
- HYPOTHESIS: the existing person-entry write `save` of PLAN-19 deliverable 4 cannot change tags alone, so deliverable 2
  is a call of its own; confirm or refute before building on it.
  - verdict: unverifiable | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: GitPersonDirectory.java at 0e1620d9 has create, bind, saveUnbound and contacts but no tag field ('tags' occurs in no main source); PLAN-19 deliverable 4 has not landed. Earlier evidence: forward claim on PLAN-19 deliverable 4, not landed at 93e48158; GitPersonDirectory.java at HEAD has create, bind, saveUnbound and attested writes but no tag field

## Expected Surface

- HYPOTHESIS: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-directory/doc/`
- HYPOTHESIS: `git-directory/README.adoc`
- HYPOTHESIS: `doc/requirements/git-directory.adoc` (the two `NOTE` lines only, on the owner's word)
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-19
- Runs after PLAN-19 (the tag catalogs, `CatalogQuery`, the tags of a person entry; same `Catalogs`, `GitPersonDirectory`
  and `DirectoryConfiguration` files) and before or beside PLAN-20 (`git-forms`, which reads tag catalogs through the
  `CatalogResolver`); never in parallel with PLAN-07 or PLAN-19.

## Hand-Off Command

```text
claude --model claude-fable-5-2 --effort high "/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-26-tags-on-catalog-entries.md effort=high"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
