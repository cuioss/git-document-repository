envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:42Z

# Candidate lesson: documents promise an outcome that can fail

- Source: Q-Gate finding 2016a6, phase 6-finalize, code-review, severity error, resolution taken_into_account
- Component: git-forms (DocumentTransitions.java:664-667, usage.adoc, design.adoc)

The Conflicting result, usage.adoc and design.adoc promised a restored draft although the restore can fail.

Candidate rule: a document states a best-effort step as attempted, and names what the caller sees (log, result) when
it fails.

Resolution in run: closed by code review at 6c7fdba7 with no blocking finding.
