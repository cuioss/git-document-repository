envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:51Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=4c9873
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: .adoc fallback skipped for a parent-folder xref (git-timestamp DocumentationReferencesTest.java:318)

## Record

xref:../target#intro[Intro] is valid when ../target.adoc declares intro, but the dot in ".." made the "no extension" test false, so the checker reported a missing file without trying ../target.adoc.

## Resolution in the run

Fixed in 5f3b650 (TASK-17): the .adoc fallback looks at the last path segment only; a fixture test covers a parent-folder target.

## Note

Raw record, transmitted unclassified.
