envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:42Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=d74b3a
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: image targets missing from the reference check (git-directory DocumentationReferencesTest.java:296)

## Record

An AsciiDoc document containing image::missing.png[] produced no target, so the check passed without checking the missing file. Both image::target[] and image:target[] forms exist; relative targets resolve against the document's imagesdir.

## Resolution in the run

Fixed in 5f3b650 (TASK-18), in all six copies: the targets of image macros are resolved against :imagesdir:, external ones excluded.

## Note

Raw record, transmitted unclassified.
