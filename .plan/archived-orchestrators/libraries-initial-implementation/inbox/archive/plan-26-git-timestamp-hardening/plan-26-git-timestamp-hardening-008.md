envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:05:50Z

# Candidate lesson: an empty directoryName in the RFC 3161 `tsa` field matched an empty certificate subject

Source plan: plan-26-git-timestamp-hardening. Review-bot finding 3d1650 (CodeRabbit, PR #88, `TimeStampTokens.java:494`), resolution `fixed` by TASK-8 (commit 56988ba).

## Defect

The new `tsa` name check compared a `directoryName` from the token with the signer certificate subject as `X500Principal` values. A certificate may have an empty subject when all its names are in `subjectAltName` (RFC 5280). An empty `directoryName` in `tsa` then compared equal to the empty subject. A directly trusted, CA-issued signer could pass the name check even though `tsa` named none of its identities.

## Fix

An empty `directoryName` is rejected as "no name". The canonical `X500Principal` comparison stays for non-empty names. There is a test with an empty-subject signer.

## Candidate rule

In any name-matching check, treat an empty name as matching nothing, never as equal to another empty name. Add an empty-subject or empty-value case to the test matrix of every identity comparison.
