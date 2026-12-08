envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:49Z

component=git-forms
category=bug
source=pr-comment finding e87ed8 (PR #109, coderabbit, resolved fixed)

# Usage guide said every retry after a state change is refused

## What happened

`git-forms/doc/usage.adoc` said that when another writer moves the document to another state, a retry returns
`TRANSITION_REFUSED`. `TransitionRunner.perform` looks the transition up in the current state first; when that state
allows it, the retry runs as a new transition on the current document, and only otherwise does `resume` run and end as
`TRANSITION_REFUSED`.

## Fix applied in the run

The guide describes both cases.

## Rule

Same as f96065: describe retry behaviour from the dispatch order in `TransitionRunner`, covering the case where the
current state also allows the transition.
