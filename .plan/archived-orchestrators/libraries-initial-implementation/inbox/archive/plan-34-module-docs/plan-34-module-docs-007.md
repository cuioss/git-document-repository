envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:47Z

component=git-forms
category=bug
source=pr-comment finding f96065 (PR #109, coderabbit, resolved fixed)

# Usage guide gave the target state as the only condition for resuming a release transition

## What happened

`git-forms/doc/usage.adoc` said a failed release transition resumes when the document is in the target state. The
resume also requires that the state was entered from the source state of the release transition
(`TransitionContext.enteredFrom`); otherwise the retry returns `TRANSITION_REFUSED`.

## Fix applied in the run

The history condition is now stated.

## Rule

Recovery guidance for `DocumentTransitions` must list every predicate the resume path checks (state and history), read
from `TransitionRunner` and `TransitionContext`, not inferred from the happy path. Related: e87ed8.
