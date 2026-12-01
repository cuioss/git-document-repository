envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:15:13Z

# Script failure: architecture search rejected with --plan-id ahead of the verb

Source: script-failure cluster plan-marshall:manage-architecture:architecture, plan-24-git-core-hardening, 6-finalize code-review round (2026-12-01T08:13:06Z).

## Record

`[ERROR] script_failure notation=plan-marshall:manage-architecture:architecture exit_code=2 failure_kind=argparse_rejection detail=architecture.py --plan-id plan-24-git-core-hardening search --content --pattern 'deleteOfWindowsInvalidName|putCaseFoldsOntoParentName|putOverwritingWindowsInvalidName|Sigma'`

## Candidate lesson

A code-review leaf passed `--plan-id` to `architecture` before the `search` verb, and the parser rejected it. This is the router-scoped versus verb-scoped `--plan-id` placement class. The `ci` router takes `--plan-id` before the verb, and the caller seems to have assumed `architecture` does the same. The log does not record which part was rejected (the position of `--plan-id`, or the flag on this verb at all). The code-review workflow's content-search example should show the exact `architecture search --content` invocation it expects.
