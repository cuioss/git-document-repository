# WS-07: Tags and the search contract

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
searches onto it before 1.0, and adds tags: entries of tag catalogs carried by persons and documents and searched
through `TagCriteria` inside each domain type's query.

Later the same day the owner named them: "I prefer Tags", with "standard attributes (optional, but modelled): color,
description, icon so we can later model different display aspects", and set the naming rule: "at the domain level we
should use the domain specific terms, while on the root level (git-core) we use it like GitTag", choosing "version,
finalize from draft": above `git-core` a draft is finalized into a version, "release" disappears from the libraries,
checkpoint stays anchoring's technical term, and "tag" means the tags of this workstream.

## Scope

- In scope: the read-access ADR, the tag concept and requirements (PLAN-18); `git-store` and `git-directory`:
  `Finder`, `TagCriteria`, `PersonQuery`, `CatalogQuery`, tag catalogs, tags on persons (PLAN-19); `git-forms`:
  the `gdr-tag` format, one library index entry for documents and `DocumentQuery` (PLAN-20); the display attributes
  `description`, `color`, `icon` of every catalog entry (PLAN-18, PLAN-19); the naming ADR (PLAN-18) and the renames
  of release to finalize and version above `git-core` (PLAN-22).
- Out of scope: `git-core` and the `StoreIndex` substrate; tag hierarchies, inheritance through a team,
  rights derived from tags, sending to a tag (open questions of the concept).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-18-labels-concept | staged | documents only, after PLAN-01 |
| PLAN-19-person-search-and-labels | staged | after PLAN-18 and PLAN-07 |
| PLAN-20-document-search-and-labels | shipped | #224 `79ad6a6e`, landings/PLAN-20.md |
| PLAN-26-tags-on-catalog-entries | shipped | #211; GDR-DIR-15 and the own tag write of a bound entry |
| PLAN-22-domain-terms | staged | after PLAN-02, PLAN-05 and PLAN-18, alone, before PLAN-03 and PLAN-08; release becomes finalize and version above `git-core` |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations. PLAN-10 builds its inbox reads and workflow tasks on PLAN-20's `DocumentQuery`
  and PLAN-19's `PersonQuery`; PLAN-15 builds its possible-transitions read to PLAN-18's ADR.
