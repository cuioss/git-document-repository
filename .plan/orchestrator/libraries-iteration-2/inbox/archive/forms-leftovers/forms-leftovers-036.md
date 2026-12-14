envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:59Z

# Candidate lesson: error location leaks an ancestor key the redaction should hide

- Source: review-bot finding ecf468 (PR #155, inline, SchemaChecks.java:144), resolution fixed (TASK-019, 9b9a214a)
- Component: git-forms (SchemaChecks, SchemaResources.index, FormSchema.parse)

The refusal of an invalid pattern omitted the pattern itself but the JSON-pointer location still contained an outer
patternProperties key, which may be personal data (GDR-NFR-3). The internal reviews did not catch it.

Candidate rule: when redacting a value from an error detail, also check the location path for ancestor segments that
carry user-supplied keys; test a nested case.

Resolution in run: TASK-019 redacts ancestor pattern keys; the residual in 1b2171 followed.
