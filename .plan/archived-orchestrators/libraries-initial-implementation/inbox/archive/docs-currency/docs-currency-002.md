envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:41:26Z

# Candidate lesson: review rounds on documentation do not converge sentence by sentence

Signal source: automatic-review (signal_automated_review_count=1); 23 review-bot findings fixed in run, PR 111.

## Observation

PR 111 (plan docs-currency) went through three CodeRabbit review rounds. The rounds on the module guides that a
different plan had added (PR 109: git-directory/doc/usage.adoc, git-timestamp/doc/usage.adoc,
git-timestamp/doc/extending.adoc, plus git-directory/doc/design.adoc) kept producing new Minor items on the very
sentences the previous round had just corrected:

- Round 2 corrections (commit 923253b, operator answer "Also fix the verified guide items") broadened a claim; round 3
  (finding e5b116, git-timestamp/doc/extending.adoc:58) then said the duplicate-id refusal must be limited to the
  selected id (StoreProviders.unique compares only the selected id). Fixed in 377f2d7, together with the same sentence
  in usage.adoc and design.adoc.
- After round 3 the next review raised two more Minor items on the neighbouring sentences about the draft a refused
  save leaves (findings 97062b and 76fe82, git-directory/doc/design.adoc:231-232). The owner decided on 2026-12-06 that
  after the third round any further new Minor item is answered as a follow-up, not fixed in the PR (no fourth round).

## Candidate rule

When a review round corrects a sentence of documentation, re-check the whole claim family the sentence belongs to
(every sentence that states the same behaviour, in every guide and design document) against the code in the same
fix, instead of narrowing only the cited line; and set a round budget for documentation review up front (stop new
Minor items after N rounds and route them as follow-ups), so the run does not chase a reviewer that rewrites the
previous fix.

## Evidence

- Decision log 93bbdf (round 3 operator answer "Fix the 3 and replay"), b9ec3e (scope extension to the PR 109 guides).
- Work log b1fdf3 (unified triage round 3: three Minor items corrected in 377f2d7).
- Findings e5b116 (fixed), 97062b and 76fe82 (taken_into_account, owner stop after round 3).
