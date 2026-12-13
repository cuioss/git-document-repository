envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:39Z

# Candidate lesson: Javadoc and design promised one pseudonym per transition while each write resolved again

- Source: Q-Gate finding bb1135 (phase 6-finalize, code-review, severity error, resolution fixed)
- File: git-forms/src/main/java/de/cuioss/git/document/forms/DocumentTransitions.java:204-208

## Observation

The Javadoc and the design promised one pseudonym per transition, but every store write resolved it again. TASK-020 (37842bc) corrected the text to say the pseudonyms agree unless the directory answer changes; TASK-023 later made one identity per StoreWriter operation real.

## Possible rule

When documentation promises an invariant across several calls, check the code enforces it; if not, either enforce it or weaken the text in the same change.
