envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:42:48Z

# Candidate lesson: description-drift check flags tokens copied verbatim from the outline's Decisions section

Signal source: Q-Gate finding f39e37 (4-plan, description drift, TASK-1, warning), resolution accepted.

## Observation

The 4-plan description-drift check compares a task description against its deliverable body only. TASK-1 quoted the
open-defect NOTE wording ("Tracked as a follow-up plan ... entry GDR-X-n.") copied verbatim from the outline section
Decisions, item 3 (the owner's answer of 2026-12-04). The check reported it as a structural token not present in the
deliverable, a false positive that had to be accepted by hand. The same happened for TASK-4 (a8c9d8).

## Candidate rule

The drift check should treat the outline's Decisions section (owner answers) as part of the source a task description
may quote, or the outline should place a decision that a deliverable depends on inside that deliverable's body, so a
verbatim quote of an owner decision is not reported as drift.

## Evidence

- Q-Gate findings f39e37 and a8c9d8 (4-plan, warning, accepted).
