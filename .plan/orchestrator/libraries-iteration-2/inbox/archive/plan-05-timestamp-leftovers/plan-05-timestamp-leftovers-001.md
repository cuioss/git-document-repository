envelope_version=1
sender_type=plan
sender_id=plan-05-timestamp-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T17:19:42Z

# Candidate lesson: a new failure path was documented with only one of its causes

- Source signal: automated review (review-bot finding fixed in-run)
- Finding: b101b1, PR #136 inline comment by sourcery-ai on git-timestamp/src/main/java/de/cuioss/git/document/timestamp/TimestampTransport.java:280
- Fixed by: TASK-5, commit 91a1e3b
- Module: git-timestamp

## Defect

The plan deferred the shared HTTPS client of `Rfc3161AnchorProvider` until the first request. `TimestampTransport.post` maps two client-construction failures to `UNAVAILABLE` (log record `CLIENT_UNAVAILABLE`):

1. the default TLS context is not available (`IllegalStateException`), and
2. the cui-http handler builder refuses with `IllegalArgumentException`.

`git-timestamp/doc/usage.adoc` and the `obtain` Javadoc of `Rfc3161AnchorProvider` named only the first cause. An operator diagnosing an `UNAVAILABLE` from a builder refusal found no matching explanation. The in-run code review and functional review did not catch the gap. Only the review bot did.

## Corrective action

When a change maps several exception types to one outcome, list every mapped cause in each place that documents the outcome: usage guide, Javadoc and log-message documentation. Take the list from the catch clauses in the code, not from the case that prompted the change. A reviewer checking a "maps to OUTCOME" statement should compare the documented causes with the catch clauses one to one.
