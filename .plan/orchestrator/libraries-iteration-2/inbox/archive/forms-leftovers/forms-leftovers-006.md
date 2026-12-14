envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:25Z

# Candidate lesson: implemented requirement placed in the wrong column of the documentation index

- Source: Q-Gate finding 86813a, phase 3-outline, severity warning, resolution taken_into_account
- Component: documentation (doc/README.adoc, git-forms/doc/design.adoc; deliverable 7)

Deliverable 7 added GDR-FORMS-13 to the State column of the requirements table in doc/README.adoc, which names only
unimplemented requirements and open defects. The requirement is implemented, so it belongs in the Content column. The
design.adoc contents list ("GDR-FORMS-1 to GDR-FORMS-9 implemented") also needed the new requirement.

Candidate rule: before adding a requirement to an index table, read the table's column definitions; an implemented
requirement goes into Content, and the module design's contents list is updated in the same change.

Resolution in run: TASK-13 used the Content column; TASK-5 added GDR-FORMS-13 to the design contents list.
