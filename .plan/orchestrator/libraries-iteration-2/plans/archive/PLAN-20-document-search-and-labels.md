# PLAN-20: Tags on documents, one library index entry and the document search

epic: libraries-iteration-2
workstream: WS-07

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Implement the `git-forms` half of PLAN-18's read-access ADR and tag concept (read them first; the owner's
decisions D1 to D9 of 2026-12-08 are in PLAN-18's spec and the ADR), on PLAN-19's `Finder`, `TagCriteria` and `TagCatalog`.

Today (`a6d44c3`) `Deadlines` and `Stages` each define their own index entry type (`Deadlines.Entry`, `Stages.Entry`)
and contributor, PLAN-14 adds the name of a document to the forms contributor, and a consumer that wants several of them
composes its own entry over `StoreIndex<E>` and filters `entries(...)` maps itself. A document can already reference a
catalog entry through a `gdr-link` field, but nothing marks a field as a tag or finds documents by one. After this
plan an application asks "every document of kind X in state Y tagged `company:gip`" with one `find`. Breaking changes
are allowed before 1.0, without migration (owner, 2026-12-08, Q36).

## Deliverables

1. **The `gdr-tag` format.** A schema field marked `"format": "gdr-tag"` (a string, or an array of strings) holds
   tag references; checked on every save beside the typed links: the reference resolves through the
   `CatalogResolver`, its catalog is a tag catalog that applies to `documents` (the `CatalogResolver` gains the tag
   declaration of a catalog, implemented by PLAN-19's `Catalogs`), its `cardinality` holds, and a retired tag may stay
   but is never newly assigned against the tip. A refusal is a result naming the field path, never the value.
   **Decided (owner, 2026-12-08, third grilling, Q7):** the tag is checked against the `CatalogResolver`'s published
   snapshot on every attempt, not atomically with the document's branch; a stale catalog read is `UNAVAILABLE`; the
   window of a tag retired between read and push is accepted, as for persons (PLAN-19).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **One library index entry for documents.** A public entry record carrying the state, the name (PLAN-14's
   `gdr-title`), the status per stage, the deadline fields and the tags, with one `IndexContributor` per kind built
   from the kind's schema and workflow; `Deadlines.Entry`, `Stages.Entry` and their contributors give way to it, and
   `Deadlines.due` and the stage computations work over it. A document whose data cannot be read gets the unreadable
   entry, as today.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **The document search.** `DocumentQuery` (kind, state, `TagCriteria`, `dueAtOrBefore`, open stages) and a
   `Finder<DocumentIndex.Hit, DocumentQuery>` (the key with its library entry, so no lookup per key follows; owner,
   2026-12-08, second grilling, Q11) over `StoreIndex` of that entry, per source and collection, for one repository
   (the application merges several, Q25); results in key order; an unknown or malformed tag refused as `MALFORMED`; an unavailable index `UNAVAILABLE`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documentation.** `git-forms` `design.adoc`, `usage.adoc` (the tag field in a schema, the worked example from a
   test), `extending.adoc`, the README, and the `AGENTS.md` paragraph; the requirements of PLAN-18 cited.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
5. Audit Notary requirement R1 (D14): a link field restricted to named catalogs, checked on every save
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. Draft search (GDR-STORE-25, which no plan carried; operator decision of 2026-12-16): a `DraftQuery` naming the user's pseudonym and a `Finder` over the user's drafts replace `StoreWriter.drafts`
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

## Inbound from PLAN-18's landing (2026-12-10)

Read the requirements on `main` first (GDR-FORMS-10 to -12, ADR-0010); where this spec differs, they apply.

- **`Deadlines.due` goes:** deliverable 2 keeps it over the new entry. GDR-FORMS-11 replaces it with the document
  search; a due match names each due deadline and its instant, ordered by earliest due instant, then key.
- **A search fails as a whole** with `MALFORMED` on a document it cannot decode, never a partial list. A state history
  that cannot be read answers a due search `UNAVAILABLE`.
- **Stale statement, fix with deliverable 4:** `git-forms/README.adoc` names `GDR-FORMS-1` to `-9`.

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
- **Documentation:** design in `git-forms/doc/design.adoc`, `usage.adoc`, `extending.adoc`, `README.adoc`, written to
  the rules of PLAN-01 (`doc/README.adoc` style section). No test verifies a document (owner, 2026-12-04).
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
- A test answers "every document of a kind in a state tagged `company:gip`" with one `find`, and combines tags with
  a due deadline and an open stage.
- `Deadlines.Entry` and `Stages.Entry` no longer exist; the deadline and stage tests pass over the library entry.
- A tag of a catalog that does not apply to documents, a second tag of a `one` catalog, an unknown tag and a newly
  assigned retired tag are results, not exceptions.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`; A test shows a save refused with a field error naming the field path, never the value, when the target of a catalog reference belongs to none of the catalogs named in the schema, accepted when it belongs to one of them (one catalog or several), a retired target that was already held staying valid and a newly assigned retired target refused; the schema keyword is not settled by this spec, so the plan asks the owner through the question tool (Audit Notary uses `x-catalog` today) and documents the choice in the documents of deliverable 4; A test shows that the drafts of one user are found through the `Finder` of PLAN-19 over a query record naming that user's pseudonym, in key order, that a stale or unreadable source answers `UNAVAILABLE`, and that no other user's draft is returned; `StoreWriter.drafts` no longer exists and its callers use the finder (at 491e90ec `StoreWriter.drafts` is still public); the `NOTE: Not met: design, implemented by PLAN-19` of GDR-STORE-25 names this plan and is removed when the finder exists (requirement text on the owner's word given on 2026-12-16 with the decision of GDR-STORE-25).

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-forms/README.adoc`
- HYPOTHESIS: `git-directory/src/main/java/de/cuioss/git/document/directory/Catalogs.java`
- HYPOTHESIS: `doc/resources/diagrams/`
- OBSERVED: `AGENTS.md`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/StoreWriterDraftTest.java`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `git-store/doc/design.adoc`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java` (re-grounding 2026-12-23)
- OBSERVED: `git-store/doc/usage.adoc` (re-grounding 2026-12-23)
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/` (re-grounding 2026-12-23)
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/WritePathSecretsTest.java` (re-grounding 2026-12-23)
- OBSERVED: `doc/requirements/git-forms.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/requirements/git-directory.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/concepts/schema-driven-documents.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/README.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/adr/` (landing of PLAN-16)
- OBSERVED: `doc/concepts/messaging.adoc` (landing of PLAN-16)
- OBSERVED: `doc/concepts/module-structure.adoc` (landing of PLAN-16)

## Dependencies and Sequencing

- Depends on: PLAN-19, PLAN-16
- The end of the `git-forms` chain (PLAN-04, 17, 11, 14, 15, 16): it replaces the index entries PLAN-14 and PLAN-16
  extend. PLAN-10 builds its inbox reads and workflow tasks on this plan's `DocumentQuery`.

## Re-grounding at `a6b18dfc` (cleanup, 2026-12-23)

The orchestrator re-read this spec against `main` at `a6b18dfc` (after #197, #199, #204, #206, #208). Where the text above
differs from a point below, the point below applies.

1. Objective and deliverable 2: #206 delivered the name of a document — `gdr-title` (`FormSchema.java:94`), `Stages.Entry(state, status, name)` (`Stages.java:237`); an entry is also unreadable when `gdr.kind` records another kind (`Stages.java:214`). The library entry takes the name over with the recorded-kind check.
2. Deliverable 2: GDR-FORMS-11 (`doc/requirements/git-forms.adoc:180`) requires the search to replace `Deadlines.due`; it is replaced, not built upon.
3. Deliverable 1: #208 shipped `TagCatalog` and `Catalogs.tagCatalog` (`Catalogs.java:594`). `CatalogResolver` (`CatalogResolver.java:45-57`) is still a functional interface with `resolve` only, which answers `true` for retired entries: it needs a default method for the tag declaration and a way to tell a retired target.
4. Deliverable 3: `StoreIndex` keeps its staleness private (`StoreIndex.java:280`), and the design of GDR-STORE-22 says there is no public question for it; add one for the finder.
5. Done when: the NOTE lines of GDR-STORE-25 already name PLAN-20 (`doc/requirements/git-store.adoc` ~:29, ~:395); remove both when the finder exists. The same holds for the NOTE lines of `git-forms.adoc` (:99, :161, :190, :205) and `git-directory.adoc` (:196), and for the concept sentences "design, implemented by PLAN-20".
6. The inbound bullet of PLAN-18 about `git-forms/README.adoc` naming GDR-FORMS-1 to -9 is settled (:92 names 1 to 16).
7. Callers of `writer.drafts(pseudonym)` beyond the listed surface: `git-store/doc/usage.adoc:198`, `WritePathSecretsTest.java:299`, and in `git-directory` tests `CatalogCheckTest`, `PersonSaveTest`, `FirstLoginTest`, `IdentityScopeTest`.

## Re-grounding at `9a7e031a` (landing of PLAN-16, 2026-12-23)

PLAN-16 (#220) and PLAN-28 (#218) have landed. Where the text above differs from a point below, the point below applies.

1. Deliverable 1: the prefix `gdr-` is reserved, so a schema with `"format": "gdr-tag"` is `MALFORMED` today. Add the value to
   `LinkFields.FORMATS` (`LinkFields.java:60`). A keyword of deliverable 5 that starts with `gdr-` joins
   `FormSchema.KEYWORDS` (`FormSchema.java:100`); any other name is no concern of the reserved prefix.
2. Deliverable 2: `Deadlines.Entry` is now `Entry(state, fields, notHolding, met)` (`Deadlines.java:561`), and the workflow has
   deadlines with `offset` and `met-by` (GDR-FORMS-6). The library entry carries what they need.
3. Deliverables 2 and 3: beside `Deadlines.due` (:256) there is `Deadlines.statuses` (:284), which answers `OPEN`, `MET` or
   `MISSED` per deadline (`Tracked`, :642), and `due` is computed from it. GDR-FORMS-11 replaces `due` by the search;
   `statuses` belongs to GDR-FORMS-6 and stays, over the library entry. A met deadline is not due.
4. Deliverable 4: `git-forms/README.adoc:105` names GDR-FORMS-1 to -16; there are 20 now.
5. The NOTE lines moved: `git-forms.adoc` :157, :219, :248, :263; `git-store.adoc` :29, :397; `git-directory.adoc` :196.
   "PLAN-20" also stands in ADR-0010 (:118), ADR-0013, ADR-0014 (:276), `doc/README.adoc` (:294, :304, :314),
   `messaging.adoc:21`, `module-structure.adoc:174` and `tag-catalog-and-search.svg`: correct each that is no longer true.
6. Deliverable 6: `StoreWriter.drafts` is at `StoreWriter.java:326`; the staleness of an index is the private field at
   `StoreIndex.java:338`. PLAN-28 changed what a failing contributor does: read GDR-STORE-9's design before deliverable 3
   decides when a search is `UNAVAILABLE`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-20-document-search-and-labels.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
