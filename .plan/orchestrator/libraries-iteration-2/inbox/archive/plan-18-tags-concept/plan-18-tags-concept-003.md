envelope_version=1
sender_type=plan
sender_id=plan-18-tags-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-10T12:48:41Z

component=documentation
category=bug

# Claims about data migration, history and erasure must be limited to what they cover

## What happened

In PR #140 (plan-18-tags-concept), three statements about stored data said more than is true:

- ADR-0010 D6 said "stored data needs no migration". That holds for the search move. It does not hold for the catalog
  list-file root changing from a sequence to a mapping, which the new reader refuses in the old format.
- ADR-0012 and GDR-GEN-8 required catalogs to be moved out of `persons` before rotation. Copying only the current
  files would satisfy that wording, and rotation would then lose the catalogs' earlier versions. The section on
  accepted costs accepts history loss only for person entries. The operator decided that the move must carry the
  catalog history over.
- The data-protection concept said that deleting the old copies after rotation removes the erased data. Rotation keeps
  `erasures.yaml`, which still lists the memberships of erased entries. Only the earlier history is removed.

## Lesson

When a sentence says that data needs no migration, that history survives, or that erased data is gone, list each kind
of stored data the change affects: index entries, list files, catalog history, erasure records. Check the sentence
against each of them. Limit the claim to the data it is true for, and name the exceptions explicitly. An unlimited
claim about data integrity or privacy is the kind of statement a reviewer rates Major, and fixing it later can need an
operator decision.
