envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:53:03Z

component=plan-marshall:phase-3-outline
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=3-outline
source_record=5d8f4d
severity=warning
resolution=taken_into_account

# Q-Gate scope criterion under-coverage: tracked enriched.json kept the doc/specification key

## Record

The D9 success criterion "git grep doc/specification finds nothing outside .plan/orchestrator/ and history.md" could not be met as written: the tracked descriptor .plan/project-architecture/documentation/enriched.json held the key_packages key `doc/specification` and the text "per-module specifications". No deliverable declared it as a write target (D8 listed it as read). `architecture discover` does not regenerate enrichment, so the key survives.

## Resolution in the run

Carried into TASK-13: discover, descriptor-regression-check against HEAD, then (because no verb removes a key_packages entry) git rm of the documentation enriched.json, architecture init force, and enrich module, package and skills-by-profile from the HEAD values; never a hand edit. TASK-15 verified the D9 criterion.

## Note

Raw record, transmitted unclassified. Observation in the record: no architecture verb removes a stale key_packages entry.
