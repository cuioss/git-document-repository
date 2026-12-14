envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:45Z

# Candidate lesson: comment claims caller order for keys the codec orders

- Source: Q-Gate finding 69fa51, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (StageChecks.java:91)

A comment said the written completion keys keep the caller order; YamlDocumentCodec orders them by schema declaration
and sorts undeclared keys.

Candidate rule: a comment about serialized order names the component that decides the order (the codec and schema),
not an intermediate collection.

Resolution in run: closed by functional review at 19bf726e with no blocking finding.
