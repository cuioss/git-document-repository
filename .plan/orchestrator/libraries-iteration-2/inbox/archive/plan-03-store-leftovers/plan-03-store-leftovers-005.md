envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:24:15Z

# Candidate lesson: Javadoc listing reserved keys was missed when a new reserved key was added

- Source: Q-Gate finding 076599 (phase 4-plan, severity warning, resolution fixed)
- File: git-store/src/main/java/de/cuioss/git/document/store/Attestation.java

## Observation

Deliverable 4 reserved the trailer Source-Commit. A content search for places listing the reserved trailer keys found Attestation.java, whose public Javadoc said the reserved keys are Actor or Identity-Verification. No deliverable listed it; the finalizeVersion Javadoc in StoreWriter was also missing. Both were added to deliverable 4 and TASK-7.

## Possible rule

When a closed set (reserved keys, enum-like constants) grows, search for every place that enumerates the set, Javadoc included, and add each to the deliverable.
