envelope_version=1
sender_type=plan
sender_id=plan-23-signers-scoped-by-path
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-15T12:36:15Z

# Candidate lesson: settle the semantic edge cases of a security policy before the outline Q-Gate

**Component:** plan-marshall:phase-3-outline
**Category:** improvement
**Source:** plan-retrospective (aspects request-result-alignment, chat-history-analysis, manifest-decisions, plan-efficiency). This lesson is distinct from message 002 and message 005:
- 002 is about multi-actor races, which the review bot found.
- 005 is about decisions that were already settled at outline but never carried into the deliverables.
- This lesson is about policy-semantics questions that nobody asked until the finalize security audit.

## Context

The feature is a security policy: allowed signers restricted to paths, with a hold before an offending commit. Refine asked q1 to q4, and outline settled q5 and q6. The first finalize security audit then produced three more owner decisions, q7 to q9:
- the restore rule for octopus merges and for merges the in-core merge refuses;
- whether restoring a file resolves earlier offenses;
- tags are not held.

The next cycle produced q10: hold every commit over 16 MiB while any key is restricted. q10 added a new class, HeaderOnlyReader. The operator also chose to fix git-core InCoreMerger for malformed trees in this PR.

The first two security-audit runs cost 0.87M and 0.77M tokens, about 88 minutes in total. The plan declared 30 files and changed 53: 23 files were changed without any declaration, in git-core, 12 further git-store main classes, tests and two docs.

## Root cause

The outline turned the owner's answers into deliverables, but nobody systematically attacked the policy's semantics before the Q-Gate. The questions to ask were what each input shape does under the rule: merges with more than two parents, refused merges, oversized or unparseable commits, references other than branches, and ordering of several offenses. The security audit in finalize was the first step that asked them, so design work happened after execute.

## Proposed action

For a deliverable that adds or changes an enforcement policy (verification, authorization, hold, or refusal), the outline must carry an input-shape table before the Q-Gate. The table lists:
- commit and merge shapes: root, rename, two-parent, octopus, refused merge;
- size and parse limits;
- reference kinds: branches, tags, notes;
- repeated or overlapping offenses;
- interaction with existing limits.

Each row gets an owner decision, a must-statement and a test, or is marked out of scope. When finalize produces a new owner decision anyway, log it as an outline miss, so the recurrence can be counted.

## Evidence

- decision.log 2026-12-14T17:12:44Z (q7-q9), 19:55:31Z (q10), 20:38:41Z (q5 per whole file), 2026-12-15T06:20:56Z (git-core fix kept in PR).
- manifest-decisions M6: 0 declared-but-unrealized and 23 realized-but-undeclared paths.
- request-result-alignment: scope creep of 23 files against the 5-file tolerance.
- record-step: finalize-step-security-audit 866,703 tokens / 2,399,657 ms and 770,768 tokens / 2,877,075 ms.

Classification: left to the orchestrator.
