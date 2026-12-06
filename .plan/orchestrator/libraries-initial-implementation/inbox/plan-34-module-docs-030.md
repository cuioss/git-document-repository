envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:48:20Z

component=plan-marshall:manage-architecture
category=improvement
source=plan-retrospective (work.log phase-4-plan warnings, 4-plan Q-Gate findings, refine hand-back)

# Enrich this project's architecture so tasks get their domain skills

## Context

In plan-34-module-docs, persona skill resolution reported module_status unreadable for all six modules, and
skills_by_profile was undeclared-empty for git-store, git-forms and git-timestamp (implementation and module_testing).
Phase 4 filed 5 Q-Gate findings for it. TASK-4 and TASK-6 edited Java Javadoc with only the persona skill loaded, no
Java or Javadoc skill. Refine also reported the inventory stale: git-forms, git-store and git-timestamp have no purpose
text, and git-core and git-testing are still described as scaffolds.

## Root cause

The architecture data of this repository was not re-enriched after the modules gained code, so every later plan of
the epic resolves skills from an empty profile.

## Proposed action

Run architecture enrichment for all six modules (purpose, skills_by_profile per profile, module status) once, as its
own small plan, before the next implementation plan of the epic; or declare a profile `minimal: true` where empty is
intended.

## Evidence

- work.log 2026-12-04 18:17: 5 UNRESOLVED skills_by_profile warnings, module_status unreadable for 6 modules
- qgate-4-plan findings 9717ed, 4ff824, f0fce3, 7ee632, e062c6
- refine hand-back: architecture inventory marked stale
