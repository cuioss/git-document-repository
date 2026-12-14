envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:40Z

# Candidate lesson: log message description not widened with its emitting path

- Source: Q-Gate finding 8322ec, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (LogMessages.adoc:47-53, GitFormsLogMessages.WARN.RESTORE_INCOMPLETE, design.adoc:1243-1246)

GIT_FORMS-100 was described as reporting the draft of a stage operation; since 9aab52b6 a non-stage save or finalize
that overtook an autosave logs it too. Same root cause as 41c9d0.

Candidate rule: as for 41c9d0; include LogMessages.adoc and the LogRecord holder's description in the search.

Resolution in run: closed by functional review at 79a69b59 with no blocking finding.
