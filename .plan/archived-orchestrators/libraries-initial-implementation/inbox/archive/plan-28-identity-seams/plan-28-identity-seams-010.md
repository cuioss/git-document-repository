envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:21:12Z

## Candidate: validate a private copy of a caller-supplied list, not the live list

**Signal:** PR-review finding 139d70 (CodeRabbit inline, `git-store/src/main/java/de/cuioss/git/document/store/IdentityTrailers.java:209`, resolved fixed by TASK-8, commit ad83577 range).

**What happened:** `IdentityTrailers.check` validated the list returned by `Attestation.trailers()` in place, then returned `List.copyOf(trailers)`. An application `Attestation` can return a mutable list; if another thread replaces an entry between the validation loop and the copy, the unvalidated replacement is returned. A value with a line feed would then enter the signed commit as an extra trailer line. The fix validates a private `ArrayList` snapshot and returns a copy of that same snapshot (`ArrayList`, not `List.copyOf`, because `List.copyOf` rejects null before the `missing` rule can report it).

**Possible rule:** at a trust boundary where the input comes from an application callback (Attestation, SaveStep, verifier), copy first, then validate the copy, then use only the copy. Check-then-copy is a time-of-check/time-of-use gap. This repository already has the same rule implicitly for the store's callbacks; the new Attestation seam missed it.

**Classification:** left to the orchestrator (project code lesson for git-store seams; slipped past execute, caught by the review bot).
