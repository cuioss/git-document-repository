envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:45:33Z

component=plan-marshall:phase-3-outline
category=improvement
source=qgate 3-outline 5dba3a (dependency ordering)

# Deliverables that link each other cannot each check link existence on their own

## What happened

Deliverable 2 (concept) linked both requirement documents and deliverable 3 (requirements) linked the concept, yet both
declared only `depends: 1` and the approach called them independent. Each one's verification criterion "every
cross-reference targets an existing file" would fail for whichever ran first.

## Rule

When documents created by different deliverables link each other, either order them explicitly or move the
link-existence check to a final deliverable that checks the end state. A per-deliverable link check is only valid
for links to files that exist before that deliverable runs.

## Resolution in this plan

TASK-003 depends on TASK-002; earlier tasks skip links to later documents; TASK-004 checks all cross-references.
