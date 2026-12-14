envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:45Z

# Candidate lesson: redaction keyed on a segment name is fooled by a member with that name

- Source: Q-Gate finding 1b2171, phase 6-finalize, functional-review residual at D4.R1, severity error, resolution taken_into_account (fixed by TASK-021, 390f1f43)
- Component: git-forms (SchemaChecks.withoutPatternKeys)

A bad-pattern refusal could still name a patternProperties key when a property or $defs entry is itself named
patternProperties and holds the keyword; the Javadoc, design.adoc and usage.adoc claimed otherwise.

Candidate rule: redact by structural position in the schema (keyword vs member name), not by matching the segment
text; test with a member named like the keyword.

Resolution in run: TASK-021 fixed the residual; functional review closed at a12c36c2.
