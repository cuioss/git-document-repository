envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:56:38Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=9dfd3d
rule=code-review
severity=error
resolution=accepted

# Code review finding at git-core DocumentationReferencesTest.java:642-648: heading line inside a paragraph yields an id

## Record

A heading line inside a paragraph still yields a generated id, so a broken link passes. [fix_kind implementation]

## Resolution in the run

Operator selected on 2026-12-04: "Accept and ship" - all 8 accepted, none triggered by a document of the repository; listed as open follow-ups in the pull request, no new commit.

## Note

Raw record, transmitted unclassified. Open follow-up; part of the fail-open parser-gap series (see record 34684b).
