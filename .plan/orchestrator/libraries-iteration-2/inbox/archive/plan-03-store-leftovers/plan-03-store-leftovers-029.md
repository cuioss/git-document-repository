envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:59Z

# Candidate lesson: review_completeness rejects pair-shaped token on a bare-form bot flag

- Source: script failure cluster, notation plan-marshall:automatic-review:review_completeness (exit 1, script_internal_failure, 2026-12-13T12:00:12Z)

## Observation

--finished-review-bots was given the pair-shaped token coderabbit:review_body; the flag expects bare bot_kind tokens. The script refused with malformed_bot_flag. The automatic-review step still completed done.

## Possible rule

Pass bare bot_kind tokens to --finished-review-bots; bot_kind:value pairs go on the pair-form flags. Consider making the workflow doc show both forms side by side.
