envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:35Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=f71b0a
rule=code-review
severity=error
resolution=accepted

# Code review finding at git-core DocumentationReferencesTest.java:349-362: generated id accepted for explicitly anchored heading

## Record

The reference check accepts the generated id of a heading that has an explicit anchor, so a link to that generated id passes although Asciidoctor replaces it with the explicit one (custom-id rule confirmed by the verifier in local Asciidoctor core 2.2.9). [fix_kind implementation]

## Resolution in the run

Accepted under the operator's "One last pass" selection of 2026-12-03. The same defect was raised by the review bot (pr-comment record 0ddb42) and fixed in 5f3b650.

## Note

Raw record, transmitted unclassified.
