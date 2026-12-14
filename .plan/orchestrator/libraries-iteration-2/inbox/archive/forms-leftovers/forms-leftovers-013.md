envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:48Z

# Candidate lesson: design text attributes YAML key order to the wrong cause

- Source: Q-Gate finding 7dd00b, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (git-forms/doc/design.adoc:1180-1182)

design.adoc said YAML key order is deterministic because of an insertion-ordered copy; it comes from the codec and the
schema. Same root cause as finding 69fa51 (StageChecks comment).

Candidate rule: as for 69fa51; check the design document and the code comment together when a claim about ordering is
written.

Resolution in run: closed by functional review at 19bf726e with no blocking finding.
