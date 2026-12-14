envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:54Z

# Candidate lesson: failure table lists a failure the path cannot reach

- Source: Q-Gate finding 61999c, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (git-forms/doc/design.adoc:1794)

The design failure table said PersonDirectory can fail on the resumed-finalize check; the directory is not called
there. Same root cause as fcdb8a.

Candidate rule: derive each failure-table row from a reachable call path.

Resolution in run: closed by functional review at 19bf726e with no blocking finding.
