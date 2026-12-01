envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:47:13Z

# Candidate lesson: dispatched agents fall back to Bash grep when the Grep tool is denied

component=plan-marshall:execution-context
category=anti-pattern
confidence=high
source=plan-retrospective (chat-history-analysis, subagent hand-backs)

## Context

In plan-29-forms-hardening-2 the harness denied the Grep tool to dispatched execution-context leaves. Three leaves reported it in their hand-backs: the second refine pass ran one `grep` through Bash to list the headings of `request.md`, and the round-2 code review ran two plain `grep` calls through Bash before switching to `architecture search --content`.

## Root cause

The leaf learns that Grep is denied only when a call fails, and its first reflex is the Bash `grep` it would use in a shell. The envelope text says Bash grep is never a fallback and names `architecture search --content` first, but the rule is not acted on before the first search.

## Proposed action

State the denial up front where a leaf reads it before its first search (the execution-context Step 2 load, or a one-line reminder in the dispatch prompt): "Grep/Glob may be denied; search with `architecture search --content` / `architecture find`, and `Read` inside a known file". Optionally have the Bash-blocking hook return that hint in its refusal message.

## Evidence

- aspect: chat_history_analysis - refine hand-back "I ran one grep through Bash ... then found that the Grep tool was not granted"
- aspect: chat_history_analysis - code-review hand-back "The Grep tool was denied ... I ran two plain grep calls through Bash early on before noticing that rule"
