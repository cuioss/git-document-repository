envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:42:35Z

# Candidate lesson: a resumed release skipped the required-field check

Source: review-bot finding 001ec5 (coderabbit, PR #92, TransitionRunner.java:200), resolution fixed (TASK-9).

Observation: the new commit-ancestry rule in `unreleasedTip` admitted a tip produced by an `approved -> approved` save (custom workflow) that removed a required field from a split part while `document.yaml` stayed unchanged. That save is a plain save and skips `required`; `TransitionSave.resumeRelease` then called `release` directly, publishing a document that a normal `approve` would refuse. The earlier byte comparison had refused this case.

Fix applied: the resumed tip is checked for required fields, split parts included, before it is released, with no commit on a refusal; the ancestry rule stays.

Possible rule: a resume or retry path that skips the normal transition must re-apply the release-time checks to what it publishes; relaxing the resume guard widens what reaches release.
