envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:18Z

# Candidate lesson: removing code left a design sentence that describes it

- Source: Q-Gate finding 522137, phase 3-outline, severity warning, resolution taken_into_account
- Component: git-forms (deliverables 1 and 5)

git-forms/doc/design.adoc described three cui-rewrite:disable markers on the System.out.printf calls of three measuring
tests. Deliverables 1 and 5 removed those prints but neither planned to update the sentence or the markers.

Candidate rule: when a deliverable removes code, search the design and usage documents for statements about that code
(markers, suppressions, counts) and plan their update in the same deliverable.

Resolution in run: sentence removal carried into TASK-9, print and marker removal into TASK-2 and TASK-10.
