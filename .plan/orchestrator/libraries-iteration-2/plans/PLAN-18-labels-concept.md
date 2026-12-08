# PLAN-18: Labels and the read-access convention — concept, ADR, requirements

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
We are still pre 1.0."

Today (read at `a6d44c3`) the libraries have no search contract. Reads are point lookups
(`PersonDirectory.entry(pseudonym)`, `Catalogs.entry(reference)`, `CatalogResolver.resolve(catalog, id)`), searches
hard-wired to one criterion (`PersonDirectory.holders(team, role)`, `GitPersonDirectory.unbound(memberships)` and
`unconfirmed()`), and `StoreIndex.entries(...)` maps the consumer filters itself; `Deadlines` and `Stages` each define
their own index entry type, so an application that wants both composes its own. `Catalogs` cannot list a catalog, so
an application cannot get the roles and teams it is to offer for picking.

This plan writes the design down, documents only: the read-access ADR, the label concept and the requirements. PLAN-19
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
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
2. **Concept.** A section "Labels" in `doc/concepts/directory-and-catalogs.adoc`: a label is an entry of a label
   catalog, an application catalog with a `label` block (`applies-to: [persons, documents]`, `cardinality: one|many`);
   references `<catalog>:<id>`, retiring instead of deleting and PLAN-06's catalog check apply unchanged; labels on
   persons (field `labels`, set by the attested writes, covered by the periodic confirmation, also on prefilled
   entries); labels on documents (schema format `gdr-label`); the search (`LabelCriteria` with `allOf`, `anyOf`,
   `noneOf` inside `PersonQuery`, `CatalogQuery`, `DocumentQuery`); worked example "every person of `company:gip`"
   (`find(PersonQuery...)`), with a diagram of label catalog, person entry, document and query (block type). Its open
   questions: label hierarchies (subsidiaries), inheritance of a label through a team, labels on catalog entries,
   rights derived from labels, sending a message to every holder of a label. `doc/concepts/data-protection.adoc`: a
   label on a person is personal data (with team it narrows who someone is); it never appears in a commit message,
   trailer, log line or exception message; an erasure drops it and `erasures.yaml` records none.
   `doc/concepts/schema-driven-documents.adoc`: the `gdr-label` format and the document query in a short paragraph.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-narrative-styles, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
3. **Requirements**, "must" statements only, each at the next free number at the PR: in
   `doc/requirements/git-store.adoc` the search contract (`Finder`, `LabelCriteria`, `PersonQuery`, the
   `PersonDirectory` search every provider must answer); in `doc/requirements/git-directory.adoc` label catalogs, labels
   on persons, the person search and the catalog search, and GDR-DIR-2 amended to allow the field `labels`; in
   `doc/requirements/git-forms.adoc` the `gdr-label` format, the library index entry and the document search.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

**Decisions of the owner (2026-12-08), recorded by the ADR and cited by the requirements:**
1. **A label catalog** is an application catalog (`directory.catalogs[n]`) with a `label` block; no separate
   configuration section.
2. **Who sets a person's labels:** the user and administrators, like memberships, through the attested writes; no
   right is derived from a label.
3. **The person search is mandatory:** `PersonDirectory extends Finder<PersonEntry.Member, PersonQuery>`, so every
   provider answers it (a provider over LDAP or SCIM maps its own attributes).
4. **Erasure drops a person's labels;** `erasures.yaml` keeps memberships only, as today.
5. **An unknown or malformed label in a query is refused** (`MALFORMED`), never an empty result, so a typo cannot pass
   as "nobody".
6. **The existing searches move to the convention now** (`holders`, `unbound`, `unconfirmed`, `Deadlines.Entry`,
   `Stages.Entry`), before 1.0; `git-core` and the `StoreIndex` substrate do not change.
7. **One library index entry for documents** (state, name of PLAN-14, stage status, deadline fields, labels) with
   `DocumentQuery`, instead of one entry type per feature.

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
- Every decision above is recorded in the ADR; the requirements cite it.
- The concept answers "every person of `company:gip`" with one `find` call and shows it in a diagram.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `Catalogs` offers `entry` and `resolve` only, no listing of a catalog (`Catalogs.java` 386, 409 at `a6d44c3`).
- OBSERVED: `holders`, `unbound` and `unconfirmed` are called only inside `GitPersonDirectory` in main code (827, 884, 1407 at `a6d44c3`); Audit-Notary is the outside consumer.

## Expected Surface

- HYPOTHESIS: `doc/adr/`
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc`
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
