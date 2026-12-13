envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:24:30Z

# Candidate lesson: Javadoc @param kept the old parameter name after a signature change

- Source: Q-Gate finding 78c639 (phase 6-finalize, functional-review, severity error, resolution fixed)
- File: git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java:343

## Observation

The six-argument public save documented @param author, but the parameter had become Caller caller and was undocumented. Fixed in TASK-019 (d578b1b). The build did not catch it.

## Possible rule

After replacing a parameter type and name in a public API (here Author to Caller), check every @param of the changed methods; consider enabling a doclint check that fails on unknown @param names.
