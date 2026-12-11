envelope_version=1
sender_type=plan
sender_id=plan-22-domain-terms
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T08:26:29Z

## `pr wait-for-comments` was moved to the background by the host

In `automatic-review` (2026-12-10T20:00:43Z) `ci pr wait-for-comments --timeout 180` was moved
to the background after 180 s although the Bash call carried a 240 s timeout. The output had to
be read after completion (`timed_out: true`, `new_count: 0`). A wait whose result the caller
needs should not be able to detach silently.
