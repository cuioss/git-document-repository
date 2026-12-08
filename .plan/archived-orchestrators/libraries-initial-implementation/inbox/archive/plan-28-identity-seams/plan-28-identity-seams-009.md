envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:21:04Z

## Candidate: concatenating two caller-chosen values with a separator they may contain

**Signal:** PR-review finding f3498e (CodeRabbit inline, `doc/specification/git-directory.adoc:46`, resolved fixed in 66c667a).

**What happened:** The plan generalised the person key to an application-chosen `authority` and `subject`, hashed as `authority + "\n" + subject`. The specification did not exclude line feeds, so `("a\nb", "c")` and `("a", "b\nc")` give the same hash input and two different persons the same subject hash. The fix: the module refuses an authority that contains a line feed, so the first line feed always separates the two values.

**Possible rule:** when a value that used to be fixed (an issuer URL) becomes caller-chosen, re-check every encoding that concatenates it. A separator-joined encoding is unambiguous only if the separator is refused in every part but the last, or if the encoding is length-prefixed; state which in the specification.

**Classification:** left to the orchestrator (project design lesson; slipped past outline and execute, caught by the review bot).
