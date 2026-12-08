envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:42:35Z

# Candidate lesson: moving text out of a section misses the pointers to it unless the pointer search runs before the deliverable is declared

Signal source: Q-Gate finding d003d6 (3-outline, scope_criterion_validator, under_coverage for deliverable 1), fixed.

## Observation

Deliverable 1 moved the third-party dependency table out of GDR-GEN-1 (doc/requirements/general.adoc) into the module
design documents. Its success criterion required every pointer at the moved text to be re-targeted, but the outline
marked the requirement documents whose introductions say "the third-party dependencies are listed in GDR-GEN-1" as read
only. The outline Q-Gate found four (git-core, git-forms, git-timestamp, git-directory); the plan Q-Gate (a578ba) then
found a sixth, doc/requirements/git-testing.adoc, and dependency citations in git-testing/doc/design.adoc, still
undeclared. Two gates were needed to close the pointer set.

## Candidate rule

Before declaring a deliverable that moves or removes a section, run one content search for every reference to the
section anchor and to its key sentence across the whole documentation tree (requirements, module design documents,
guides), and declare every hit write-replace with its re-targeting, instead of naming the pointers from memory.

## Evidence

- Q-Gate findings d003d6 (3-outline) and a578ba (4-plan).
