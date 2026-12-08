envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:42:47Z

# Candidate lesson: an unreadable fetched tip ended a resumed release with the wrong outcome

Source: review-bot finding a982a2 (coderabbit, PR #92, doc/specification/git-forms.adoc:754), resolution fixed (TASK-11 fix, TASK-12 regression test).

Observation: when the fetched tip had a malformed `document.yaml`, `TransitionContext.unreleasedTip` returned `Optional.empty()` for a failed state read, so `TransitionRunner.resume` returned the original `TRANSITION_REFUSED` instead of the `MALFORMED` the specification promises.

Fix applied: the resumed-release lookup ends with the failed state read of the tip (MALFORMED passed on); a readable tip in another state stays an ordinary refusal.

Possible rule: do not collapse a failed read into "absent" (`Optional.empty()`); carry the failure so the caller reports it, not a downstream refusal.
