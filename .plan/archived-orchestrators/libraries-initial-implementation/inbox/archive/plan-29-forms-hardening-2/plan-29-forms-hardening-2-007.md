envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:42:54Z

# Candidate lesson: strip() merged two distinct local paths into one repository key

Source: review-bot finding a582d2 (coderabbit, PR #92, KindConfiguration.java:320), resolution fixed (TASK-11 fix, TASK-12 regression test).

Observation: the round-1 fix of the remote comparison key stripped whitespace before parsing, so `/repos/x` and `/repos/x ` (distinct POSIX paths that `RemotePolicy.localOnly()` accepts and the registry keeps verbatim) both became `file:/repos/x`, and two valid kinds with the same collection failed as MALFORMED.

Fix applied: the stripping was removed so the key follows the registry; the local-path and file-URL equivalence stays.

Note: this was introduced by the fix of the earlier key findings (round 1), so the key normalisation needed two review rounds.

Possible rule: a normalising key must not be more lenient than the registry it guards; normalise only spellings the policy itself treats as equal.
