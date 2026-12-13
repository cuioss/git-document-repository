envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:24:19Z

# Candidate lesson: the documentation index carries requirement status that a fix makes stale

- Source: Q-Gate finding e1ab1e (phase 4-plan, severity error, resolution fixed)
- File: doc/README.adoc

## Observation

The success criterion "No document describes a caller-built author, a creating pseudonym, or a missing bare-clone accessor" found doc/README.adoc outside deliverable 10. Its Requirements table still listed the GDR-STORE-19 open defect (caller passes the author) and said git-store declares no EasyMock, which deliverable 9 made wrong. doc/README.adoc was added to deliverable 10 and TASK-18; the GDR-DIR-7 entry was left unchanged as the request excluded it.

## Possible rule

In this repository, any plan that closes a requirement defect or changes test-tool use must include doc/README.adoc's Requirements table in its documentation deliverable.
