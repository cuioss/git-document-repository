envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:05:40Z

# Candidate lesson: a malformed DER NULL algorithm parameter was classified as unsupported instead of unreadable

Source plan: plan-26-git-timestamp-hardening. Review-bot findings c6bcb5 (CodeRabbit, PR #88, `TimeStampRequests.java:570`, fixed by TASK-8) and b4e365 (`TimeStampRequests.java:573`, fixed by TASK-10, commit 277c432). Two rounds on the same defect class.

## Defect

The plan added an `ALGORITHM_UNSUPPORTED` outcome for algorithm identifiers that carry parameters (for example RSASSA-PSS). `algorithmIdentifier` treated every non-plain parameter as unsupported. As a result, two malformed encodings that the merge base rejected as `UNREADABLE` became `ALGORITHM_UNSUPPORTED`:

1. A NULL with content octets. X.690 8.8.2 requires an empty NULL. (Round 1, TASK-8.)
2. A constructed universal NULL tag. X.690 requires NULL to be primitive, and `Der.read` keeps the constructed tag. (Round 2, found by the bot only after the round-1 fix, TASK-10.)

## Fix

`algorithmIdentifier` throws `DerException` for both malformed forms, so they read as `UNREADABLE`. The empty primitive NULL and absent parameters are still accepted. Well-formed non-plain parameters stay `ALGORITHM_UNSUPPORTED`. There is a test for each arm.

## Candidate rule

When a new "unsupported" outcome is added next to an existing "malformed/unreadable" outcome in a DER/ASN.1 reader, enumerate every malformed encoding of the field in one pass before routing anything to the new outcome: wrong length, content octets, constructed instead of primitive, wrong tag. Only well-formed but unsupported values go to the new outcome. Fixing one malformed form per review round costs one triage loop each.
