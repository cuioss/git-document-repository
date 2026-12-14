envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T12:07:49Z

# Person-save retry could overwrite and then delete a concurrent draft

Source: PR #156 review by CodeRabbit, finding c7cd92 (PersonSave.java:296), fixed in 2426acaa ("second run writes only where no draft exists"; adds `StoreWriter.newDraft`).

Defect: the TASK-024 fix ("run a person save again when the store found a stale draft unchanged") retried by writing the draft again and saving a second time. No lock covers the gap between the two runs. A draft written by another writer in between was overwritten on shared paths; if the retry's tree then matched, the store deleted that draft and the retry returned `CONFLICT`, so the concurrent value was on neither `main` nor a draft ref.

Defect pattern: a retry added inside a review loop-back assumed it still owned state that another writer can change between attempts.

Candidate rule: a retry of a draft-based write must create its draft only where none exists (compare-and-create) and must never settle or delete a draft it did not write; test the retry with a concurrent draft written between the two runs (now `PersonSaveTest.shouldKeepADraftAddedBetweenTheTwoRuns`).

Module: git-directory (PersonSave), git-store (DraftReferences, StoreWriter.newDraft).
