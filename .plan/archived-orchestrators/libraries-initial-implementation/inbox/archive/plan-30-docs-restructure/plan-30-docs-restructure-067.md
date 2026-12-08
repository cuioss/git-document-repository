envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:43Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=8b3173
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: blob limit linked to the wrong requirement (git-forms/doc/design.adoc:603)

## Record

GDR-STORE-3 describes explicit saves but does not specify the 16 MiB bound; GDR-STORE-21 does. The sentence should link GDR-STORE-21.

## Resolution in the run

Fixed in 01b2a20: the sentence on the blob bound now links GDR-STORE-21.

## Note

Raw record, transmitted unclassified.
