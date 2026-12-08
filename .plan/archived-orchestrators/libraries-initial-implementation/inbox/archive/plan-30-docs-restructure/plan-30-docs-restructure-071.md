envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:48Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=767048
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: four-backtick fence never closes, later links skipped (git-timestamp DocumentationReferencesTest.java:275)

## Record

If a code block opens and closes with four backticks, rendered stored three backticks as the expected closer, so the four-backtick closer did not match and the checker skipped every link after the block.

## Resolution in the run

Fixed in 5f3b650 and tightened in later commits: a Markdown fence closes only on a line of its own character at least as long as its opening; a fixture test covers it.

## Note

Raw record, transmitted unclassified.
