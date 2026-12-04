envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:47Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=141b94
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: listing text counted as requirement anchor (git-testing DocumentationReferencesTest.java:364)

## Record

If the only [#GDR-TEST-1] in the requirements corpus is inside a ---- listing, requirementAnchors still counted it and the citation check accepted the id although the listing declares no anchor.

## Resolution in the run

Fixed in 5f3b650 (TASK-17): a requirement anchor is counted only outside comments and delimited blocks; a fixture test covers it.

## Note

Raw record, transmitted unclassified.
