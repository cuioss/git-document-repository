envelope_version=1
sender_type=plan
sender_id=plan-22-domain-terms
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T08:26:31Z

## Rename outlines missed files that use the old name indirectly

Two coverage gaps were caught before execution:

- Deliverable 1 omitted two `git-forms` test files that call the renamed
  `StoreReferences.releaseTag`, so its verification could not have compiled (087000).
- `RunningNumbers.java` was in no deliverable: its Javadoc said "tags" for a document's versions
  and held no "release" wording, so a sweep for one old term could not find it (95f318).

Candidate: a rename outline should derive its file list from every old term and from the callers
of every renamed symbol.
