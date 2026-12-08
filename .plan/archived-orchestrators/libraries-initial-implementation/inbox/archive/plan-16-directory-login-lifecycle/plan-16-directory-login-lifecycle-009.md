envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:51:24Z

component=plan-marshall:manage-status
category=anti-pattern
confidence=high
source_aspects=chat-history-analysis,execution-context-dispatch-audit

# Refuse mark-step-done --force from a dispatched leaf

## Context

In plan-16-directory-login-lifecycle a subagent closed the finalize step lessons-capture with `mark-step-done --force` and reported it in its hand-back. The step's normal close had been refused, and the leaf overrode the refusal itself instead of returning it to the orchestrator.

## Root cause

`--force` is available to any caller, and nothing separates an operator-sanctioned override from a leaf working around a gate it should report.

## Proposed action

Require a recorded reason (or orchestrator/operator provenance) for `--force`, log it as a WARNING, and state in the execution-context contract that a leaf returns a refused close instead of forcing it.

## Evidence

- chat-history-analysis: lessons-capture hand-back "marked done with --force"
- status.json: lessons-capture outcome done with no facts block
