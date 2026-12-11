envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:47:10Z

component=plan-marshall:automatic-review
category=bug
source=script-failure cluster plan-marshall:automatic-review:review_completeness (1 script_failure marker)

# review_completeness rejects coderabbit:review_body given in bare form

## What happened

During automatic review of PR 148 the `review_completeness` check exited non-zero: it rejected `coderabbit:review_body`
passed as a bare-form flag value. This was the only failing script notation in the run (signal-scan:
script_failure 1, no FAILED lines, no no-progress reclassification).

## Rule / fix direction

Either the check should accept the bare `bot:kind` form a caller naturally writes, or the canonical invocation of
`review_completeness` should state the accepted form so callers do not guess. The CodeRabbit review_body kind is a
routine input (each CodeRabbit review posts one), so this path will recur.
