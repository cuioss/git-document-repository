# PLAN-18: Tags and the read-access convention — concept, ADR, requirements

epic: libraries-iteration-2
workstream: WS-07

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The owner (2026-12-08): "I want to add a label mechanism, technically they are catalogs but I want them for adding
special semantics and having filtered queries. e.g.: A label for company, say GIP, Google, Amazon. I can query a
domain type, 'Give me all user from GIP'." And: "Do we have a repository style for the API / Basic Domain-Objects by
now? If not model it [with] interfaces ... that define that search capability." And, on keeping the old reads: "Why?
We are still pre 1.0." Later the same day, on the name and the display: "I prefer Tags. I want them to have the
following standard attributes (optional, but modelled): color, description, icon so we can later model different
display aspects", and "on the domain view, at least on the UI we talk about release, not tag. So at the domain level we
should use the domain specific terms, while on the root level (git-core) we use it like GitTag".

Today (read at `a6d44c3`) the libraries have no search contract. Reads are point lookups
(`PersonDirectory.entry(pseudonym)`, `Catalogs.entry(reference)`, `CatalogResolver.resolve(catalog, id)`), searches
hard-wired to one criterion (`PersonDirectory.holders(team, role)`, `GitPersonDirectory.unbound(memberships)` and
`unconfirmed()`), and `StoreIndex.entries(...)` maps the consumer filters itself; `Deadlines` and `Stages` each define
their own index entry type, so an application that wants both composes its own. `Catalogs` cannot list a catalog, so
an application cannot get the roles and teams it is to offer for picking.

This plan writes the design down, documents only: the read-access ADR, the naming ADR, the tag concept and the
requirements. PLAN-19
(`git-store`, `git-directory`) and PLAN-20 (`git-forms`) implement it.

## Deliverables

1. **ADR: read access** (`doc/adr/`, the next free number at the PR). A lookup by key returns one subject as a result;
   every search is `find(<query record>)` of a `Finder<T, Q>` (`git-store`): read-only, no loose parameters, results
   in a stated fixed order, a malformed or unknown criterion refused as `MALFORMED` with a detail that names the
   position and never the value, a stale source `UNAVAILABLE`, never an exception for an expected outcome. It applies
   to every module above `git-core`; `git-core` (low-level Git reads) and the `StoreIndex` substrate stay as they are.
   The migration it records, breaking before 1.0 without migration of stored data (owner, 2026-12-08, Q36):
   `holders`, `unbound`, `unconfirmed` become `PersonDirectory.find(PersonQuery)`; `Catalogs` gains
   `find(CatalogQuery)`; `Deadlines.Entry` and `Stages.Entry` give way to one library index entry for documents with
   `find(DocumentQuery)`; lookups (`entry`, `resolve`, `pseudonym`) stay lookups.
   **Also recorded (owner, 2026-12-08, second grilling):** no paging until a consumer needs it; results are bounded
   by the in-memory index and paging is an open question (Q13). A finder answers for one repository; merging the
   sorted lists of several repositories is the application's job (Q25). The document finder returns the key with
   its library entry (Q11). The inbox of PLAN-10 follows the convention with `find(InboxQuery)` (Q20).
   **A second ADR, naming: Git terms in `git-core`, domain terms above it** (the next free number after the first).
   `git-core` names Git objects with Git terms, a type prefixed `Git` (as `GitIdentity`, `GitResult`; a tag type there
   would be `GitTag`). Every module above it uses the domain vocabulary (owner, 2026-12-08: "version, finalize from
   draft"): a user works on a *draft*, a *save* stores it and keeps the document open, *finalize* freezes the saved
   state into the next *version* (numbered, signed, possibly identity-verified, never changed again); *checkpoint*
   stays anchoring's technical term; *tag* means the tags of this plan only. Neither "release" nor "tag" names a
   version above `git-core`; an application names its own process steps (a transition `publish` or `approve` binds
   to the mechanism `finalize`), the libraries do not use "publish". Design text says "Git tag" only where it explains
   how a version is stored. The template language's own term is "template tag". Not affected: the Maven release of
   these libraries and releasing a lock or reservation. PLAN-22 makes the renames.
   **A third ADR: two repositories per installation; the persons repository is rotated** (the next free number after
   the second; owner, 2026-12-08, third grilling, Q10 to Q14). The documented default installation has two
   repositories: `content` (configuration: `kinds.yaml`, schemas, workflows, templates; the catalogs; the documents)
   and `persons` (person entries, `erasures.yaml`, the inbox of PLAN-10). Reasons: catalogs and configuration are not
   personal data, and their history belongs beside the documents for an audit (which schema and which roles held when
   a version was finalized); one anchoring chain, one set of CI checks, one fetch. `persons` holds the personal data
   and is rotated, so erased data leaves the history too. The registry of several repositories, the aliases and the
   cross-repository links stay as the escape hatch for an installation that needs Git-level confidentiality or
   deletion by retention period; the code changes nothing (`directory.persons.repository` already defaults to
   `directory.repository`). The rotation is designed here, not implemented: what it keeps (the current `persons/`,
   `erasures.yaml`, open inbox items), what it drops (the history), how signatures and anchoring restart (a new root
   commit, a new checkpoint chain) and how a running writer switches to the new remote; its implementation is a later
   plan outside this epic. **The design leaves room (D15)** for a repository that holds person entries and is not
   rotated: an application may place personal data in the repository of the documents, rotating it would rewrite their
   signed history, and an erased entry then stays in that history, which the application tells its administrator. The concepts follow: `data-protection.adoc` (the typical cut becomes the two-repository
   default; rotation), `git-as-document-persistence.adoc` (repositories), `directory-and-catalogs.adoc` (catalogs in
   `content`, persons in `persons`). Each module's usage guide shows the two-repository configuration as its example
   when its plan next touches it.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
2. **Concept.** A section "Tags" in `doc/concepts/directory-and-catalogs.adoc`: a tag is an entry of a tag
   catalog, an application catalog with a `tag` block (`applies-to: [persons, documents]`, `cardinality: one|many`);
   its entries carry the standard display attributes, each optional but part of the model: `description` (plain
   text, as every catalog entry has today), `color` (`#rrggbb`) and `icon` (a name of at most 64 characters of
   `[a-z0-9-]` that the application maps to its own icon set; the libraries hold no image or URL and fetch nothing),
   available on every catalog entry, so roles and teams may carry them too; how they are displayed is the
   application's matter;
   references `<catalog>:<id>`, retiring instead of deleting and PLAN-06's catalog check apply unchanged; tags on
   persons (field `tags`, set by the attested writes, covered by the periodic confirmation, also on prefilled
   entries); tags on documents (schema format `gdr-tag`); the search (`TagCriteria` with `allOf`, `anyOf`,
   `noneOf` inside `PersonQuery`, `CatalogQuery`, `DocumentQuery`); worked example "every person of `company:gip`"
   (`find(PersonQuery...)`), with a diagram of tag catalog, person entry, document and query (block type). Its open
   questions: tag hierarchies (subsidiaries), inheritance of a tag through a team, tags on catalog entries,
   rights derived from tags, sending a message to every holder of a tag. `doc/concepts/data-protection.adoc`: a
   tag on a person is personal data (with team it narrows who someone is); it never appears in a commit message,
   trailer, log line or exception message; an erasure drops it and `erasures.yaml` records none.
   `doc/concepts/schema-driven-documents.adoc`: the `gdr-tag` format and the document query in a short paragraph.
   **Also from D14 (Audit Notary's requirements R1 to R5):** the section "Catalogs" of
   `doc/concepts/directory-and-catalogs.adoc` states the optional per-language `name` and `description` of an entry and
   of a catalog (the plain `name` stays the fallback; the library validates the shape and never chooses the language)
   and the optional declared order of a catalog's entries (id order as the fallback); the search paragraph states the
   text criterion of `PersonQuery` and `CatalogQuery` (never written to a log line, GDR-NFR-3) and the sub-team
   option of `anyMembership`; `schema-driven-documents.adoc` states the link field restricted to named catalogs.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-narrative-styles, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
3. **Requirements**, "must" statements only, each at the next free number at the PR: in
   `doc/requirements/git-store.adoc` the search contract (`Finder`, `TagCriteria`, `PersonQuery`, the
   `PersonDirectory` search every provider must answer); in `doc/requirements/git-directory.adoc` tag catalogs, tags
   on persons, the person search and the catalog search, and GDR-DIR-2 amended to allow the field `tags`; in
   `doc/requirements/git-forms.adoc` the `gdr-tag` format, the library index entry and the document search.
   **D14 adds:** in `git-directory.adoc` the per-language texts (R2), the declared order (R3), the text criterion of
   `PersonQuery` and `CatalogQuery` (R4) and the sub-team option (R5); in `git-forms.adoc` the link field restricted
   to named catalogs, checked on every save with a field error naming the path (R1).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

**Decisions of the owner (2026-12-08), recorded by the ADR and cited by the requirements:**
- D1. **A tag catalog** is an application catalog (`directory.catalogs[n]`) with a `tag` block; no separate
  configuration section.
- D2. **Who sets a person's tags:** the user and administrators, like memberships, through the attested writes; no
  right is derived from a tag.
- D3. **The person search is mandatory:** `PersonDirectory extends Finder<PersonEntry.Member, PersonQuery>`, so every
  provider answers it (a provider over LDAP or SCIM maps its own attributes).
- D4. **Erasure drops a person's tags;** `erasures.yaml` keeps memberships only, as today.
- D5. **An unknown or malformed tag in a query is refused** (`MALFORMED`), never an empty result, so a typo cannot pass
  as "nobody".
- D6. **The existing searches move to the convention now** (`holders`, `unbound`, `unconfirmed`, `Deadlines.Entry`,
  `Stages.Entry`), before 1.0; `git-core` and the `StoreIndex` substrate do not change.
- D7. **One library index entry for documents** (state, name of PLAN-14, stage status, deadline fields, tags) with
  `DocumentQuery`, instead of one entry type per feature.
- D8. **The name is "tag"** (owner, 2026-12-08), with the naming ADR above: Git terms in `git-core` (`GitTag`), domain
  terms above it: a draft is finalized into a version (owner: "version, finalize from draft"); "tag" above `git-core`
  means this feature only.
- D9. **Standard display attributes** (owner, 2026-12-08): `description`, `color`, `icon`, optional but modelled as typed
  fields of a catalog entry, not free `fields`; the libraries check their syntax only and never interpret them.
- D10. **Two repositories per installation** by default, `content` and `persons`; more stay possible (owner,
  2026-12-08, third grilling, Q10).
- D11. **Catalogs live in `content`**, not in `persons`, so a rotation keeps their audit history (Q11).
- D12. **The inbox of PLAN-10 lives in `persons`** (Q12).
- D13. **The rotation of `persons` is designed in the ADR now** and implemented by a later plan (Q13, Q14).
- D14. **Audit Notary's five requirements are taken** (operator, 2026-12-09; finding
  `audit-notary-ui-extensibility-001` of the epic `ui-extensibility` in `cuioss/Audit-Notary`; no change to D1 to D13):
  R1 a link field restricted to named catalogs, checked on save (PLAN-20); R2 optional per-language `name` and
  `description` of a catalog entry and of a catalog, the plain `name` as fallback (PLAN-19); R3 an optional declared
  order of a catalog's entries, id order as fallback (PLAN-19); R4 a text criterion in `PersonQuery` (name and the
  initials of PLAN-07) and `CatalogQuery` (name), never logged (PLAN-19); R5 `anyMembership` matches the named team
  only, and the option `includeSubTeams` widens it along the `parent` chain (PLAN-19). This plan writes them into the
  concept and the requirements; PLAN-19 and PLAN-20 carry one added deliverable each.
- D15. **The rotation design leaves room for a persons repository that is not rotated** (operator, 2026-12-09; Audit
  Notary finding `audit-notary-ui-extensibility-002`, the note on rotation; no change to D10 to D13). Its other two
  requirements, R6 (allowed signers scoped by path) and R7 (logical aliases, links in a path form, rollover of an
  alias), are PLAN-23 and PLAN-24.

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only specific
  expected exceptions, document what propagates, and state on every SPI what an implementation may throw.
- **Owner decisions are applied, not re-asked:** the decisions above are recorded in the ADR; a question no spec
  settles goes to the owner through the question tool.
- **Documentation:** written to the rules of PLAN-01 (`doc/README.adoc` style section); diagrams with
  `pm-documents:ref-svg-diagrams` in `doc/resources/diagrams/`. No test verifies a document (owner, 2026-12-04).
- **No domain term in the libraries:** "company", "GIP" and the like appear in examples of the documents only;
  `DomainTermAbsenceTest` stays green in PLAN-19 and PLAN-20.
- **Data protection (GDR-NFR-3, `doc/concepts/data-protection.adoc`):** personal data never appear in a commit
  message, trailer, log line or exception message; an erasure removes it from the current record.
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands
  in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- Every decision above is recorded in the ADRs; the requirements cite them.
- The naming ADR states the rule and the vocabulary (draft, save, finalize, version, checkpoint, tag) with the renames
  PLAN-22 makes; the concepts and requirements written by this plan use finalize and version.
- The concept answers "every person of `company:gip`" with one `find` call and shows it in a diagram.
- The concept shows a tag entry with `description`, `color` and `icon` and states their syntax.
- The topology ADR states the two-repository default, its reasons, the escape hatch and the rotation design.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `Catalogs` offers `entry` and `resolve` only, no listing of a catalog (`Catalogs.java` 386, 409 at `a6d44c3`).
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: Catalogs.java public resolve 386, entry 409; no listing method
- OBSERVED: `holders`, `unbound` and `unconfirmed` are called only inside `GitPersonDirectory` in main code (827, 884, 1407 at `a6d44c3`); Audit-Notary is the outside consumer.
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: GitPersonDirectory.java 827, 884, 1407 are the only main-code callers

## Expected Surface

- HYPOTHESIS: `doc/adr/`
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc`
- OBSERVED: `doc/concepts/git-as-document-persistence.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/requirements/git-directory.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- HYPOTHESIS: `doc/resources/diagrams/`
- OBSERVED: `doc/README.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-01
- Documents only; may run beside a container plan. Shares `doc/adr/` with PLAN-08: each takes the next free ADR number
  at its own PR.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-18-labels-concept.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
