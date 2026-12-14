envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:00Z

# Candidate lesson: documents claim a log entry the code never writes

- Source: Q-Gate finding f54b5d, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (git-forms/doc/usage.adoc:574, git-forms/doc/LogMessages.adoc:49)

usage.adoc and LogMessages.adoc said an incomplete restore is logged; DraftRestoreGuard.close discarded the restore
result and logged nothing.

Candidate rule: every documented log message has a reachable emitting call on the described path; a discarded result
is a sign the documented log is missing.

Resolution in run: closed by functional review at 19bf726e with no blocking finding.
