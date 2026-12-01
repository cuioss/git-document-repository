# WS-06: Documentation — structure, module documentation, currency

epic: libraries-initial-implementation

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

Bring the documentation of the six modules to the shape the owner asked for on 2026-12-01: the top level `doc/` holds
requirements, concepts and architecture decisions; the specification (design and behaviour of a module) lies within the
module it describes, next to the code, together with a README, a usage guide and an extension guide; every reference is
updated; and what concepts, ADRs and requirements say is brought back in line with the code (the currency analysis of
2026-12-01, `epic.md` Open Defects). The workstream closes when no document names `doc/specification/`, every module has
a README and a `doc/` section, and the reference check passes.

## Scope

- In scope: `doc/` (index, requirements, concepts, ADRs, clients, diagrams), the root `README.adoc`, `AGENTS.md`, each
  module's `README.adoc` and `doc/`, the Javadoc and test references to moved documents, the tests that read a document by
  path, a reference check (no dependency).
- Out of scope: the behaviour of any module (a defect the analysis found in the code is the operator's decision and a
  separate plan), `.github/`, the documentation of Audit-Notary, the generated `.plan/project-architecture/` descriptors.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-30-docs-restructure | staged | layout, split of requirements and specification, move, every reference, the reference check |
| PLAN-33-docs-currency | staged | concepts, ADRs and the remaining text defects the analysis found |
| PLAN-34-module-docs | staged | README, usage and extension guides of all six modules (replaces PLAN-31 and PLAN-32, merged on the operator's word 2026-12-01; seven deliverables, rationale in the spec) |

## Sequencing and Surface Notes

- PLAN-27 shipped on 2026-12-01 (PR #100, `4f139e7`); the workstream now waits for PLAN-16 alone. It waited for PLAN-27 (`git-forms.adoc`, `schema-driven-documents.adoc`, `general.adoc`, `AGENTS.md`,
  `module-structure.adoc`) and PLAN-16 (`git-directory.adoc`, `AGENTS.md`, `module-structure.adoc`, `doc/README.adoc`),
  both running on 2026-12-01: they edit the very documents the restructure moves.
- PLAN-30 first, alone; PLAN-33 and PLAN-34 follow it and are disjoint by directory, sharing only `doc/README.adoc`
  (an overlap prompt at the emit). PLAN-31 and PLAN-32 were merged into PLAN-34 on 2026-12-01 (superseded, archived).
