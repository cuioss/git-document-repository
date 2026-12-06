# WS-06: Documentation — structure, module documentation, currency

epic: libraries-initial-implementation

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

Bring the documentation of the six modules to the shape the owner asked for on 2026-12-01: the top level `doc/` holds
requirements, concepts and architecture decisions; the specification (design and behaviour of a module) lies within the
module it describes, next to the code, together with a README, a usage guide and an extension guide; every reference is
updated; and what concepts, ADRs and requirements say is brought back in line with the code (the currency analysis of
2026-12-01, `epic.md` Open Defects). The workstream closes when no document names `doc/specification/` and every module
has a README and a `doc/` section. No unit test, script, build step or CI integration verifies a document (the owner's
standing rule, `epic.md` Decisions 2026-12-04); documentation is checked by review.

## Scope

- In scope: `doc/` (index, requirements, concepts, ADRs, clients, diagrams), the root `README.adoc`, `AGENTS.md`, each
  module's `README.adoc` and `doc/`, the Javadoc references to moved documents.
- Out of scope: the behaviour of any module (a defect the analysis found in the code is the operator's decision and a
  separate plan), `.github/`, the documentation of Audit-Notary, the generated `.plan/project-architecture/` descriptors.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-30-docs-restructure | shipped | PR #104 (`bd259b2`): layout, split of requirements and specification, move, every reference; its reference check was removed by PR #105 |
| PLAN-33-docs-currency | staged | concepts, ADRs and the remaining text defects the analysis found |
| PLAN-34-module-docs | staged | README, usage and extension guides of all six modules (replaces PLAN-31 and PLAN-32, merged on the operator's word 2026-12-01; six deliverables) |

## Sequencing and Surface Notes

- PLAN-27 (PR #100), PLAN-16 (PR #102) and PLAN-30 (PR #104) have shipped; nothing holds the workstream any more.
- PLAN-33 and PLAN-34 are disjoint by directory, sharing only `doc/README.adoc` (a single file does not block them). PLAN-31 and PLAN-32 were merged into PLAN-34 on 2026-12-01 (superseded, archived).
