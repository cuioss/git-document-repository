envelope_version=1
sender_type=plan
sender_id=plan-18-tags-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-10T12:52:34Z

component=plan-marshall:phase-6-finalize
category=bug

# Dispatch plan-retrospective with a resolvable workflow notation

## Context

In plan-18-tags-concept the finalize dispatcher logged
`[DISPATCH] ... role=post-run-review workflow=plan-marshall:plan-retrospective` and passed that notation as the
envelope's `workflow` field. The envelope's `extension_api resolve-workflow --notation "plan-marshall:plan-retrospective"`
returned `workflow_not_found` ("a workflow notation must be {bundle}:{skill}/{relative path}.md"). The envelope only
proceeded by retrying with `plan-marshall:plan-retrospective/SKILL.md`, which is improvisation the contract forbids.

## Root cause

The step id of a skill-backed finalize step (`plan-marshall:plan-retrospective`) is forwarded verbatim as the workflow
notation instead of being mapped to `{bundle}:{skill}/SKILL.md`.

## Proposed action

Map a bare `{bundle}:{skill}` finalize step to `{bundle}:{skill}/SKILL.md` before dispatch (or have resolve-workflow
accept a bare skill notation as its SKILL.md), so the envelope's Step 4 resolves on the first call.

## Evidence

- work.log 2026-12-10T12:49:10Z DISPATCH line with workflow=plan-marshall:plan-retrospective
- resolve-workflow error in this retrospective run: workflow_not_found for the bare notation
