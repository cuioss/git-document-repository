envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:39Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=0ddb42
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: link check accepts automatic anchors an explicitly anchored heading does not emit (AGENTS.md:274)

## Record

anchors() adds an automatic id for every heading even when an explicit id such as [#explicit] sits on the line directly above it. AsciiDoc processors use the explicit id and do not emit the automatic one, so a link to the automatic id passes the check but is broken when rendered. The same helper exists in the DocumentationReferencesTest of every module.

## Resolution in the run

Fixed in 5f3b650 (TASK-18), in all six copies: a heading registers its generated id only when it has no explicit id; a fixture test covers it.

## Note

Raw record, transmitted unclassified. A slipped-then-caught defect: the in-run code review raised the same point (Q-Gate record f71b0a) only after the bot did.
