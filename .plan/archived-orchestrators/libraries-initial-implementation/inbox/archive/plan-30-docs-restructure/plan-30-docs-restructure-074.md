envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:54Z

component=plan-marshall:manage-findings
category=anti-pattern
source=script-failure
source_plan=plan-30-docs-restructure
notation=plan-marshall:manage-findings:manage-findings
failure_kind=argparse_rejection
occurrences=2

# Script failure cluster: manage-findings qgate called with the unregistered verb "query"

## Record

Two [ERROR] script_failure lines (2026-12-02T19:04:20Z at the start of the outline dispatch, 2026-12-03T15:52:00Z in finalize), both: `query` is not a registered verb for `plan-marshall:manage-findings:manage-findings qgate`: ['add', 'clear', 'list', 'resolve', 'resolve-by-rule', 'resolve-evidenced'].

## Note

Raw record, transmitted unclassified. A verb-paraphrase rejection (query for list), repeated across phases.
