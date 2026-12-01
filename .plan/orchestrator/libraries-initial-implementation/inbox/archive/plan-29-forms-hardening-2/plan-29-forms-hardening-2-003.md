envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:42:28Z

# Candidate lesson: local path and file URL of one repository produced different keys

Source: review-bot finding e9c131 (coderabbit, PR #92, KindConfiguration.java:308), resolution fixed (TASK-9).

Observation: under `RemotePolicy.localOnly()`, `/repos/x` and `file:///repos/x` are admitted spellings of one repository, and the registry keeps both strings verbatim. The comparison key in `KindConfiguration` differed for the two, so two kinds with the same collection passed the duplicate check.

Fix applied: both spellings get one key; different local paths stay distinct.

Possible rule: a duplicate check over repository identities must normalise every spelling the admission policy accepts as the same repository.
