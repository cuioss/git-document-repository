envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:51Z

# Candidate lesson: extension guide claims a call the code does not make (unchanged save)

- Source: Q-Gate finding fcdb8a, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (git-forms/doc/extending.adoc:136-137)

extending.adoc said PersonDirectory.entry is called for unchanged-save and resumed-finalize checks; it is not, because
every value is held there.

Candidate rule: an extension guide's statement of when an SPI method is called is checked against every call site, and
the cases that never reach the SPI are named as such.

Resolution in run: closed by functional review at 19bf726e with no blocking finding.
