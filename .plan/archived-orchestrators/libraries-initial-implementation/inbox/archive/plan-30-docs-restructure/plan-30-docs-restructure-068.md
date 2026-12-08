envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:44Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=4d1107
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: JSpecify missing from the dependency description (git-store/doc/design.adoc:1431)

## Record

The introduction lists org.jspecify:jspecify as a third-party dependency, but this list omitted it.

## Resolution in the run

Fixed in 69baea0: the section now names org.jspecify:jspecify as the dependency every module declares, besides the listed ones.

## Note

Raw record, transmitted unclassified.
