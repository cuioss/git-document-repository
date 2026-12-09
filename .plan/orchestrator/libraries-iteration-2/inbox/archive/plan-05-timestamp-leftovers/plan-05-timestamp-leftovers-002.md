envelope_version=1
sender_type=plan
sender_id=plan-05-timestamp-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T17:19:46Z

# Candidate lesson: an EasyMock nice mock cannot enforce "any other call fails the test"

- Source signal: automated review (review-bot finding fixed in-run)
- Finding: af6a57, PR #136 inline comment by coderabbitai on git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TestStoreProviders.java:83
- Fixed by: TASK-6, commit 91a1e3b
- Module: git-timestamp (test scope; EasyMock was introduced to this module in the same plan, TASK-3/TASK-4)

## Defect

TASK-4 replaced the hand-written `EmptyDirectory` double in `TestStoreProviders` with `EasyMock.niceMock(PersonDirectory.class)` that answers only `id()`. The Javadoc and the design text said that any directory call other than `id()` fails the test. A nice mock answers unexpected calls with empty or default values and does not fail. An `entry(...)` call whose result was ignored would therefore pass unnoticed, so the stated enforcement had no mechanism. Both the in-run code review and the functional review accepted it.

## Corrective action

When a test double has to reject unexpected calls, use a default (strict-on-unexpected) `mock(...)` or `strictMock(...)` with only the expected calls stubbed. Use `niceMock(...)` only where unexpected calls are explicitly allowed. If prose, Javadoc or a design doc says a double "fails on any other call", make sure the mock type actually enforces it. The general rule is "stated enforcement must have a mechanism". This module had just adopted EasyMock, which makes the rule worth recording here for the remaining EasyMock conversions in the epic.
