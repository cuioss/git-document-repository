envelope_version=1
sender_type=plan
sender_id=plan-02-core-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T20:05:32Z

component=plan-marshall:platform-runtime
category=bug
source=plan-retrospective chat-history aspect (extract-chat-signal run, session aa8795e4)

# Stop counting subagent hand-backs and loop ticks as operator turns in chat extract-signal

## Context

For this plan's session, `chat extract-signal` (via `plan-retrospective:extract-chat-signal`) reported
`operator_turn_count: 42` and kept 42 raw turns, 164 KB. Almost every kept `user:` turn is either a harness
"Another Claude session sent a message" subagent hand-back or an "Autonomous loop tick" prompt; each hand-back is
kept twice (once with a leading system-reminder, once without). The only operator-authored signal is the 9
recovered gate decisions. The reduced transcript is roughly double its useful size and the operator count overstates
operator involvement by a factor of four or more.

## Root cause

The operator-provenance predicate treats any user-role turn that is not empty and not a known harness injection as
operator-authored; subagent hand-back frames and scheduled loop prompts are user-role but not operator-typed, and the
duplicate copies are not collapsed.

## Proposed action

Classify `<agent-message ...>[Subagent hand-back]` turns and autonomous-loop tick prompts as non-operator (keep the
hand-backs as context if wanted, but out of `operator_turn_count`), and de-duplicate identical hand-back bodies. Add a
fixture with a hand-back pair and a loop tick asserting operator_turn_count 0.

## Evidence

- aspect: chat_history_analysis — operator_turn_count 42, gate_decision_count 9, reduced_bytes 164925
- reduced transcript: hand-back from agent ac8e9f00cb5eced4d appears twice in a row; loop-tick prompts appear at least four times
