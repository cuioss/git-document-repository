envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:43Z

# Candidate lesson: pinned numbered completion failed for a pin the clone does not hold

- Source: Q-Gate finding c6adbf (phase 6-finalize, code-review, severity error, resolution fixed)
- File: git-store/src/main/java/de/cuioss/git/document/store/DocumentFinalization.java:355-357

## Observation

A pinned completion of a numbered entry failed with FAILED for a pin the clone does not hold, although the contract completes it whatever the pin. Fixed in a70259777: heldCommitTree treats an unheld pin as newer on a numbered completion; FinalizeVersionTest covers a missing id and a tree id.

## Possible rule

For every pin or id input, test the cases "object absent from the clone" and "object of the wrong type", not only the matching and mismatching commit.
