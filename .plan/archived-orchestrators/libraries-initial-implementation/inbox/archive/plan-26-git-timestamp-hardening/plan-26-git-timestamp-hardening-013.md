envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:06:33Z

# Candidate lesson: the production-transport probe had only negative cases after the first authority

Source plan: plan-26-git-timestamp-hardening. Review-bot finding 723341 (CodeRabbit review-body nitpick, PR #88, on `git-timestamp/src/test/.../ProductionTransportProbe.java` lines 91-94), resolution `fixed` by TASK-8 (commit 56988ba).

## Defect

The child-JVM probe of the production transport path (`ProductionTransportProbe`, run by `ProductionTransportTest`) expected a request only at the first authority. Every later provider was a TLS rejection case expected to report `UNAVAILABLE` with zero calls. If a later provider had reused the first provider's URL on the one shared client, those negative cases would still pass. Nothing showed that the shared client sends to a URL other than the one it was first used with.

## Fix

A fourth authority on its own port, trusted and correctly named, was added. The test asserts that it receives exactly one exchange and that the result is OK.

## Candidate rule

When several callers share one client (connection pool, shared `HttpClient`), every test of per-caller routing needs at least one positive case after the first caller: a second, distinct, valid endpoint that must receive its own request. Negative cases with zero calls cannot tell correct routing apart from reused routing.
