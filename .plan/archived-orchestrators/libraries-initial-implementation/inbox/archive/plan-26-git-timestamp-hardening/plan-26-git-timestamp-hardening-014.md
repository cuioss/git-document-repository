envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:10:59Z

component=plan-marshall:workflow-integration-sonar
category=improvement
source=plan-retrospective

# Measure Sonar new-code coverage locally before push

Source plan: plan-26-git-timestamp-hardening (PR #88). Confidence: high (chat-history, LLM-to-script and plan-efficiency aspects agree).

## Context

The first CI run of PR #88 failed the SonarCloud quality gate on one condition, `new_coverage` 72.7 against the threshold 80. Every per-task verification had been green (`test` / `verify -pl git-timestamp -am`), and none of them measured coverage of the new lines. The ci-verify triage then wrote an ad-hoc helper, `new_code_coverage.py`, into the session scratchpad: it intersects the added lines of `git diff origin/main...HEAD` with `target/site/jacoco/jacoco.xml` and computes the Sonar-style figure. That helper was reused by TASK-7, TASK-8, TASK-9 and TASK-10, five dispatches in all, and each fix task carried a hand-written "new-code coverage at least 85%" criterion.

## Root cause

No script in the marketplace computes Sonar-style new-code coverage locally, so the gate is first evaluated by CI after push. The finalize chain then pays a full loop-back (fix task, pre-commit gate, push, CI, review, Sonar) for a condition that a local check would have shown before the first push.

## Proposed action

Promote the helper into a script verb (for example `sonar new-code-coverage --jacoco-xml PATH --base origin/main`) that returns lines covered, conditions covered and the Sonar-style percentage as TOON, and let `pre-push-quality-gate` (or the per-deliverable verify of a plan whose manifest includes `sonar-roundtrip`) run it after a `-Pcoverage` build and compare against the project's new-code gate threshold.

## Evidence

- aspect: chat_history_analysis: loop-back 1 of 4 from 6-finalize was the Sonar coverage gate (72.7 under 80), fixed by TASK-7
- aspect: llm_to_script_opportunities: `new_code_coverage.py` used 5 times from a scratchpad, low complexity
- aspect: plan_efficiency: 6-finalize boundary floor 4,144,946 tokens over 22 dispatches is the dominant phase; each loop-back re-runs the finalize chain
