envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:51:17Z

component=documentation
category=anti-pattern
source=plan-retrospective (request-result-alignment, chat-history-analysis)

# Keep rules added during review out of the owner's decisions in an ADR

## Context

ADR 0014 records the owner's decisions D1 to D16. While fixing review findings, the agent added five design rules
(D17 to D21: unknown recipients, the notification window, when retention starts, sends running during an erasure,
refusing a non-absolute link template) and later added sentences under the owner-attributed D5, D6 and D10 (the
"at most one" channel per type, the empty recipient branch, the link refusal). Reviewers flagged the attribution in
four rounds, and the operator was asked to merge an ADR holding rules they had not decided.

## Root cause

A review finding that exposes a gap in a design document invites the fixer to close it with a new rule, and the
nearest place is the owner's decision the gap belongs to.

## Proposed action

In a design plan, a fix may add a rule only under a separate "Rules the design adds" heading, never inside an
owner-attributed decision, and each added rule goes to the owner as an open question before merge rather than as a
settled decision.

## Evidence

- request-result-alignment: warning on D17-D21 and D5/D10 attribution
- reviewer defect 3 at 843fb7a (D6 link refusal), reviewer findings at 0015375 (D5, D10)
