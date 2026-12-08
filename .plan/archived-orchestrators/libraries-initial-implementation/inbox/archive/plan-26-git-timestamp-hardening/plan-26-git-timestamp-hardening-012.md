envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:06:26Z

# Candidate lesson: the test rounds of SharedHttpClient never closed their winning client

Source plan: plan-26-git-timestamp-hardening. Review-bot finding ee47d0 (CodeRabbit, PR #88, `git-timestamp/src/test/.../Rfc3161ObtainTest.java:737`), resolution `fixed` by TASK-8 (commit 56988ba).

## Defect

The concurrency test of the shared cui-http client (`SharedHttpClient`) built a short-lived holder in each round. The holder closed the losing handlers, but nothing closed the winning client, and `pool.shutdownNow()` shut down only the test executor. Up to five HTTP client selectors per run were left for garbage collection.

## Fix

Each round's published client is closed after the round, also when an assertion fails. The JVM-wide production holder stays open, as designed.

## Candidate rule

A test that creates instances of a "never closed in production" shared resource must close its own instances in a `finally` block or a JUnit cleanup hook. The production never-close rule does not carry over to test-created instances.
