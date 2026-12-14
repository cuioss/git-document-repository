envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:57Z

# Candidate lesson: guide describes a test double's behaviour wrongly

- Source: Q-Gate finding ecdcfc, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (git-forms/doc/extending.adoc:144-145)

extending.adoc said TestPersons answers per pseudonym; its entry method always answers NOT_FOUND.

Candidate rule: a guide that names a test double as an example states what the double actually returns, read from its
source.

Resolution in run: closed by functional review at 19bf726e with no blocking finding.
