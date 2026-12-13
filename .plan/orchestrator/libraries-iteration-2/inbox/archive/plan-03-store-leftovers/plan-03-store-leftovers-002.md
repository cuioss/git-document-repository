envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:22:14Z

# Candidate lesson: a behaviour change in one deliverable breaks fixtures edited by an earlier one

- Source: Q-Gate finding 4002ab (phase 3-outline, severity warning, resolution taken_into_account)
- File: git-directory/src/test/java/de/cuioss/git/document/directory/ConfirmationTest.java

## Observation

Deliverable 2 made GitPersonDirectory.pseudonym create nothing, so writes by a Caller with no entry and no login are refused. ConfirmationTest, PrefilledEntryTest and DirectoryFixtures write as administrator Callers; they were edited in deliverable 1 but were missing from deliverable 2's affected files. After reading them, only PrefilledEntryTest was fully affected; DirectoryFixtures was added as the home of a shared login helper.

## Possible rule

When a deliverable tightens a precondition (here: no implicit creation), list as affected every test that relies on the old leniency, including tests already touched by an earlier deliverable.
