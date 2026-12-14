envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:21Z

# Candidate lesson: list position used as identity for held values

- Source: Q-Gate finding 54a2a7, phase 6-finalize, code-review, severity error, resolution fixed (TASK-014, f594500a)
- Component: git-forms (TransitionStep.java:516-519)

A person value already held in a list was refused as newly entered once an item before it was removed or moved,
because "held" compared values at the same JSON pointer.

Candidate rule: when deciding whether a list element is new, compare by value within the same list field (counting
occurrences), never by index.

Resolution in run: held values counted per list field (TASK-014).
