envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:42:41Z

# Candidate lesson record: under_coverage a578ba (4-plan, deliverable 1)

Signal source: Q-Gate finding a578ba (4-plan, scope_criterion_validator, under_coverage for deliverable 1), resolution
taken_into_account (operator chose "Fix during execution").

After the outline fix for d003d6, a content search still found doc/requirements/git-testing.adoc (lines 6-8) with the
same "dependencies are listed in GDR-GEN-1" sentence declared read only, and git-testing/doc/design.adoc lines 11 and
277 citing general.adoc#GDR-GEN-1. TASK-1 was widened to re-target them and to check the GDR-GEN-1 links of every
module design document.

Same cluster as candidate docs-currency-012 (pointers to moved text need one tree-wide search before the deliverable is
declared); see that message for the observation and candidate rule.
