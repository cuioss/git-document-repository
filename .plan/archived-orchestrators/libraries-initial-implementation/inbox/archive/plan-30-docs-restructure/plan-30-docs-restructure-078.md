envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:59Z

component=plan-marshall:automatic-review
category=anti-pattern
source=script-failure
source_plan=plan-30-docs-restructure
notation=plan-marshall:automatic-review:review_completeness
failure_kind=script_internal_failure
occurrences=2

# Script failure cluster: review_completeness rejected malformed bot flags at the pre-merge barrier

## Record

Two [ERROR] script_failure lines during branch-cleanup (exit 1, error: malformed_bot_flag):
- 2026-12-04T09:19:00Z: --participated-bots expects bot_kind:evidence_kind pairs but received the token 'coderabbit', which is not a pair.
- 2026-12-04T09:19:06Z: --finished-review-bots expects bare bot_kind tokens but received the pair-shaped token 'coderabbit:review_body'.

The next call passed: "Pre-merge review barrier: clean" at 2026-12-04T09:19:26Z.

## Note

Raw record, transmitted unclassified. The caller swapped the bare and pair forms between the two flags on successive attempts.
