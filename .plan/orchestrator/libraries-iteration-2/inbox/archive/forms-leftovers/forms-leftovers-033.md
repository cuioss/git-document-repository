envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:51Z

# Candidate lesson: "hides more, never less" claim about the redaction was false

- Source: Q-Gate finding 38cf3b, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (SchemaChecks Javadoc, design.adoc:236-238, usage.adoc:330-331)

The documents claimed a segment that only looks like patternProperties hides more, never less; the residual 1b2171
showed it could hide less. Same root cause as 1b2171.

Candidate rule: a safety claim of the form "never less" is backed by a test of the adversarial case, or not made.

Resolution in run: closed by functional review at a12c36c2.
