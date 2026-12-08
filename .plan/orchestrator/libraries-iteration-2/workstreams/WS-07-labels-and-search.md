# WS-07: Labels and the search contract

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

The owner (2026-12-08): "I want to add a label mechanism, technically they are catalogs but I want them for adding
special semantics and having filtered queries. e.g.: A label for company, say GIP, Google, Amazon. I can query a
domain type, 'Give me all user from GIP'." And: "Do we have a repository style for the API / Basic Domain-Objects by
now? If not model it."

There is none: reads are point lookups (`PersonDirectory.entry`, `Catalogs.entry`, `CatalogResolver.resolve`), single
hard-wired searches (`holders`, `unbound`, `unconfirmed`), and `StoreIndex` maps the consumer filters itself; a catalog
cannot even be listed. This workstream introduces one read-access convention for every module above `git-core` (a
lookup by key returns one subject; every search is `find(<query record>)` through `Finder<T, Q>`), moves the existing
searches onto it before 1.0, and adds labels: entries of label catalogs carried by persons and documents and searched
through `LabelCriteria` inside each domain type's query.

## Scope

- In scope: the read-access ADR, the label concept and requirements (PLAN-18); `git-store` and `git-directory`:
  `Finder`, `LabelCriteria`, `PersonQuery`, `CatalogQuery`, label catalogs, labels on persons (PLAN-19); `git-forms`:
  the `gdr-label` format, one library index entry for documents and `DocumentQuery` (PLAN-20).
- Out of scope: `git-core` and the `StoreIndex` substrate; label hierarchies, inheritance through a team, labels on
  catalog entries, rights derived from labels, sending to a label (open questions of the concept).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-18-labels-concept | staged | documents only, after PLAN-01 |
| PLAN-19-person-search-and-labels | staged | after PLAN-18 and PLAN-07 |
| PLAN-20-document-search-and-labels | staged | after PLAN-19 and PLAN-16 |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations. PLAN-10 builds its inbox reads and workflow tasks on PLAN-20's `DocumentQuery`
  and PLAN-19's `PersonQuery`; PLAN-15 builds its possible-transitions read to PLAN-18's ADR.
