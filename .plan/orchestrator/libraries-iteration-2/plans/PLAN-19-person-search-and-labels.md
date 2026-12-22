# PLAN-19: The search contract, person and catalog search, tag catalogs and tags on persons

epic: libraries-iteration-2
workstream: WS-07

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Implement the `git-store` and `git-directory` half of PLAN-18's read-access ADR and tag concept (read them first;
the owner's decisions D1 to D9 of  2026-12-08 are in PLAN-18's spec and the ADR). After this plan, "every person of
`company:gip`" is one call on any person directory:

```java
directory.find(PersonQuery.tags(TagCriteria.allOf("company:gip")))
```

Today (`a6d44c3`) the searches are hard-wired: `PersonDirectory.holders(team, role)` (`PersonDirectory.java` 80),
`GitPersonDirectory.unbound(memberships)` (874) and `unconfirmed()` (1390), each over `PersonIndex`; `Catalogs`
(`Catalogs.java`) offers `entry` and `resolve` and cannot list a catalog. Breaking changes are allowed before 1.0,
without migration (owner, 2026-12-08, Q36).

## Deliverables

1. **The search contract in `git-store`.** `Finder<T, Q>` (`StoreResult<List<T>> find(Q query)`), `TagCriteria`
   (`allOf`, `anyOf`, `noneOf` of tag references, with factories), `PersonQuery` (`anyMembership`, `tags`,
   `binding` `ANY|BOUND|UNBOUND`, `confirmedBefore`), the `TagCatalog` declaration record (name, `appliesTo`,
   `cardinality`) shared with `git-forms`; `PersonDirectory extends Finder<PersonEntry.Member, PersonQuery>`, and
   `holders` removed from the interface. Each record checks its syntax when built; results come in pseudonym order.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core
   - Persona: implementer
2. **The person search in `GitPersonDirectory`.** `find(PersonQuery)` answered from `PersonIndex`, with inverted maps
   from membership and from tag to pseudonyms; `holders`, `unbound` and `unconfirmed` removed and their tests moved
   onto `find` (the periodic confirmation's interval becomes the caller's `confirmedBefore`, computed by a documented
   helper from `directory.confirmation-interval`); an unknown or malformed tag refused as `MALFORMED`, the detail
   naming the position, never the value; a stale directory `UNAVAILABLE`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **Tag catalogs and the catalog search.** `directory.catalogs[n].tag` (`applies-to`: `persons` and/or
   `documents`; `cardinality`: `one` or `many`) read by `DirectoryConfiguration` and refused as `MALFORMED` naming the
   key path when invalid; `Catalogs` exposes the tag declarations and implements `Finder<CatalogEntry, CatalogQuery>`
   (`CatalogQuery`: catalog name, `includeRetired`), so an application lists a catalog for picking; results in id
   order. Every catalog entry gains the standard display attributes of PLAN-18 (owner, 2026-12-08), optional but
   modelled: `CatalogEntry` keeps `description` and gains a `Display` record with `color` (`#rrggbb`) and `icon` (at
   most 64 characters of `[a-z0-9-]`), both nullable, read by `CatalogSnapshot` from the keys `color` and `icon` and
   no longer left in `fields`; a value of the wrong syntax makes its catalog unreadable, logged like every other entry
   error. The libraries never interpret them.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Tags on persons.** The field `tags` of a person entry (GDR-DIR-2 as PLAN-18 amends it), exposed by
   `PersonEntry.Member`; the attested writes `create`, `bind`, `saveUnbound` and `save` accept tags, checked on every
   attempt against the tip: the reference resolves, its catalog is a tag catalog that applies to `persons`, its
   `cardinality` holds, and a retired tag may stay but is never newly assigned; the periodic confirmation covers
   them; an erasure drops them and `erasures.yaml` records none.
   **Decided (owner, 2026-12-08, third grilling, Q7):** catalogs and persons live in different repositories (PLAN-18's
   topology ADR), so "against the tip" means the tip of the persons repository for the entry and the attached
   `Catalogs`' published snapshot for the tag, read on every attempt; a stale catalog read is `UNAVAILABLE`. A tag
   retired between that read and the push may still be assigned once; the concept states this window as accepted.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **Documentation.** `design.adoc`, `usage.adoc` (configuration key `tag`, the worked example from a test),
   `extending.adoc` (what a person directory provider must answer for `find`) of `git-store` and `git-directory`; the
   data-structure diagram of the `git-directory` README extended by tags; `AGENTS.md` paragraphs of both modules.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
6. Audit Notary requirements R2 to R5 (D14): per-language catalog texts, declared catalog order, text criterion, sub-team membership
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer

## Inbound from PLAN-18's landing (2026-12-10)

Read the requirements on `main` first; where this spec differs, they apply.

- **Catalog search order:** deliverable 3 says id order. GDR-DIR-9 adds an optional declared order; id order is the
  fallback.
- **Open, ask the owner with a recommendation:** what happens to a stored person tag whose tag catalog cannot be read
  (GDR-DIR-12 calls an unknown tag invalid and ignored); whether a later write keeps, drops or refuses an ignored tag;
  which outcome a write adding an invalid tag has. Dropping on a temporary read failure would lose data.
- **Finder and a stale index:** a finder must answer `UNAVAILABLE` on a stale source, and `StoreIndex` has no public
  way to ask whether it is stale. Say how the finder learns it.
- **Stale statements, fix with deliverable 5:** `git-store/README.adoc` names `GDR-STORE-1` to `-21`,
  `git-directory/README.adoc` `GDR-DIR-1` to `-8`, and `git-directory/doc/design.adoc` says every requirement is
  implemented.
- **Not assigned to a deliverable (the operator decides):** GDR-STORE-25 (draft search), GDR-DIR-15 (tags on catalog
  entries) and the own tag write for bound entries of GDR-DIR-12.

## Standing Constraints

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only specific
  expected exceptions, document what propagates, and state on every SPI what an implementation may throw.
- **Conventions of `AGENTS.md`:** JPMS `module-info.java`, JSpecify `@NullMarked`, results instead of exceptions for
  expected outcomes, `CuiLogger` with a `LogRecord` holder and its holder test (unique ids in level range), JUnit 5,
  `cui-test-generator`, EasyMock (approved for every module, HO-12), `DomainTermAbsenceTest`, Javadoc on every public
  type and method, license headers via `-Ppre-commit`.
- **Owner decisions are applied, not re-asked:** the decisions D1 to D9 of 2026-12-08 in PLAN-18 and its ADR; a question
  no spec settles goes to the owner through the question tool.
- **No domain term in a public type:** examples such as `company:gip` live in tests and documents only.
- **Documentation:** requirement in `doc/requirements/`, design in `<module>/doc/design.adoc`, `usage.adoc`,
  `extending.adoc`, `README.adoc` with a diagram (load `pm-documents:ref-svg-diagrams`), written to the rules of
  PLAN-01 (`doc/README.adoc` style section). No test verifies a document (owner, 2026-12-04).
- **Data protection (GDR-NFR-3, `doc/concepts/data-protection.adoc`):** personal data, a person's tags included,
  never appear in a commit message, trailer, log line or exception message; an erasure removes it from the current
  record.
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands
  in `CLAUDE.md`. `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one. The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A test answers "every person of `company:gip`" with one `find` on `GitPersonDirectory`, prefilled entries included,
  and combines it with a membership criterion.
- `holders`, `unbound` and `unconfirmed` no longer exist; their former tests pass through `find`.
- A test lists a catalog through `Catalogs.find`, with and without retired entries.
- A test reads `description`, `color` and `icon` of a tag entry, an entry without them, and shows an invalid color
  and an invalid icon making the catalog unreadable.
- An unknown tag in a query, a tag of a catalog that does not apply to persons, a second tag of a `one`
  catalog and a newly assigned retired tag are results, not exceptions.
- An erasure test shows the tags gone from the current record and absent from `erasures.yaml`.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`; Tests show: an entry and a catalog carrying `name` and `description` in two languages, the plain `name` as fallback, and a malformed language tag making the catalog unreadable; `Catalogs.find` listing entries in the declared `order` with id order as the fallback; a text criterion in `PersonQuery` (name and the initials of PLAN-07) and in `CatalogQuery` (entry name), case- and diacritics-insensitive, combined with a tag criterion, with the query text absent from every log record, exception message and result detail and a blank or over-long text refused as MALFORMED naming the position; `anyMembership` matching the named team only, and with `includeSubTeams` also the teams below it along the `parent` chain over three levels; each documented in the documents of deliverable 5.

## Claim Labels

- OBSERVED: `holders`, `unbound` and `unconfirmed` are called only inside `GitPersonDirectory` in main code (827, 884, 1407 at `a6d44c3`).
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: holders, unbound and unconfirmed are public only on GitPersonDirectory.java:1024, :1131, :1978 (the PersonDirectory interface declares holders at :87) and delegate to PersonIndex.java:688, :618, :633; PersonSave.java:1062 holders is an unrelated private helper. Earlier evidence: holders/unbound/unconfirmed called only in GitPersonDirectory.java:906,930,1519 (PersonIndex delegates); PersonSave has an unrelated private holders helper
- OBSERVED: `Catalogs` offers `entry` and `resolve` only (386, 409 at `a6d44c3`).
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: Catalogs.java public read methods are resolve at 464 and entry at 487 only (attach 195, saveStep 419). Earlier evidence: Catalogs.java read methods resolve:446 and entry:469 only, no listing method

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/` (new `Finder`, `TagCriteria`, `PersonQuery`, `TagCatalog`)
- HYPOTHESIS: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-store/README.adoc`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `git-directory/README.adoc`
- HYPOTHESIS: `doc/resources/diagrams/`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-18, PLAN-07, PLAN-27
- PLAN-07 changes the same person entry and `GitPersonDirectory` files (contacts, image, initials); PLAN-06 and
  PLAN-17 come before PLAN-07. PLAN-20 and PLAN-10 build on this plan's contract.

## Hand-Off Command

```text
claude --model claude-fable-5-2 --effort high "/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-19-person-search-and-labels.md effort=high"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
