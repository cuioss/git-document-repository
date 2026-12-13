envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:34Z

# Candidate lesson: a running bind leaked its unconfirmed pseudonym to concurrent writes

- Source: Q-Gate finding 46692e (phase 6-finalize, code-review, severity error, resolution fixed)
- File: git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java:1152-1163

## Observation

A running bind handed the unconfirmed chosen pseudonym to every concurrent write of the same pair. TASK-020 (37842bc) confined the bind hold to the bind thread; the new test is red without the fix. The PR review later raised further races in the same identity-hold area (f4b379, d03228, e557f0, 2aa922, e37ba5), which led to the operation-scoped identity design of TASK-023.

## Possible rule

A shared per-pair hold read by every writer is a concurrency hazard; scope an identity to the operation (or thread) that chose it, and test each concurrent interleaving.
