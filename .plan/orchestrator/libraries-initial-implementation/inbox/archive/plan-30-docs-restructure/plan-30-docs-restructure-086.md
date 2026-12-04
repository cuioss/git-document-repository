envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=finding
created=2026-12-04T11:36:45Z

## Owner decision: no unit test verifies AsciiDoc; all such tests are removed and must not be re-introduced

Decided by the repository owner on 2026-12-04, after PR #104 (`bd259b2`) merged: such tests are too unstable and cost
more than they benefit.

### Decision

- Every unit test that verifies an AsciiDoc document is removed: the six `DocumentationReferencesTest`, the four
  outcome-specification tests, `LostRaceSpecificationTest`, `LostRaceListingTest` and the four
  `LogMessagesCatalogueTest`. The three `DomainTermAbsenceTest` that read their terms from documents hold them as
  constants instead.
- None of it must be re-introduced: no test, helper, script, build step or CI integration that verifies documentation.
- The removal runs outside plan-marshall, as a plain Claude Code task: `.plan/temp/remove-documentation-checker.md` in
  the main checkout. **State when this message was written: the task is prepared, not yet run; the tests are still on
  `main`.**

### What the epic has to update

- PLAN-30: deliverable 4 (the reference check), the "Done when" line naming that check as green, and the standing
  constraint that calls it the test for the documentation rules, no longer describe the target state.
- The landing message `plan-30-docs-restructure-084`: its open follow-ups on the reference check (8 accepted
  code-review gaps, 7 deferred review-bot points) are void.
- Candidate lessons from this plan that propose hardening or extending the checker are void.
- Staged specs, PLAN-33 and PLAN-34 among them, must not require, assume or extend any test that verifies a document,
  and must not ask for a new one. The review lesson "a rule that a spec states needs a test that fails when the rule is
  removed" does not apply to documentation, and "a document that a test reads is moved in the same commit as its test"
  is obsolete.

### Latest facts

- The skill `pm-documents:ref-asciidoc` already verifies AsciiDoc `xref:`, `<<>>` and relative `link:` references,
  generated section ids included. On 2026-12-04: 1,236 links of `doc/`, the six modules and `README.adoc`, 0 broken,
  145 external URLs unchecked. It does not verify image targets (and does not list them as unchecked), does not read
  Markdown, and is not part of `mvn verify`.
- Accepted loss after the removal: nothing fails automatically on a broken link, anchor or image, an unknown or gapped
  requirement id, a missing module `README.adoc` or `doc/`, an outcome table that differs from its enum, a lost-race
  listing that differs from the code, or a log-message catalogue that differs from its `LogRecord` holder.
- Unaffected: tests that use AsciiDoc files as product data, requirement statements and ids, the
  `SignatureVerification` fix.
- Of the lines PR #104 added, 4,360 of 7,469 were the six copies. The plan cost 39h06m wall (34h09m idle, 4h56m worked)
  and 144M tokens (mixed populations); code review ran 10 times, functional review 17 times.
- The merge commit of PR #104 carries the whole pull request description as its message, because the squash-message
  step was skipped. `main` is not rewritten.
- The limits of the skill and of the run are reported to plan-marshall: `live-blockers` inbox, message
  `plan-30-docs-restructure-001`, landed with cuioss/plan-marshall PR #2096; edited afterwards to carry this
  decision and landed with cuioss/plan-marshall PR #2097.
