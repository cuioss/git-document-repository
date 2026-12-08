envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:41Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=ea7948
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: "design document" link opens the modules index (doc/concepts/git-as-document-persistence.adoc:200)

## Record

The "design document" link opens the modules index, not a module design document. The coding guideline says a link to design text targets the module design document.

## Resolution in the run

Fixed in 69baea0: the sentence now speaks of the design document of each module, listed in the module index the link opens.

## Note

Raw record, transmitted unclassified.
