envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:04:10Z

component=plan-marshall:execution-context
category=improvement
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=retrospective
confidence=high

# Give leaves a sanctioned line-locate path when Grep is denied

## Context

In plan-25 the harness denied `Grep` to the dispatched leaves. Three leaves needed the line numbers of a symbol or a
heading inside a file they already knew. Execute envelope 2 ran an inline `python3 -I` line filter through Bash to find
line numbers in `git-store.adoc`. Code review ran one Bash `grep` against `DocumentRelease.java`. Both calls break the
no-Bash-search rule. Functional review cited line numbers it took from diff hunk positions, and said they were approximate.

## Root cause

The documented fallback for a missing `Grep` is `architecture search --content` (which files contain X) plus `Read`.
Neither returns line positions for a pattern inside one known file. Without a line-locate path, a leaf either pages
through the whole file with `Read` or breaks the rule.

## Proposed action

Add a read-only verb that returns the line numbers of a pattern inside one named file (for example on the architecture
or tools-file-ops surface), and name it in the execution-context "Runtime tool availability" section as the fallback for
in-file search. Until it exists, state explicitly that the fallback is paged `Read`, and that a Bash `grep`/`python`
filter is never acceptable, even for one call.

## Evidence

- aspect: chat_history_analysis: execute leaf "ran one inline `python3 -I` line-filter through Bash"; code-review
  leaf "ran one Bash `grep` call against DocumentRelease.java"; functional-review "line numbers ... approximate".
- aspect: llm_to_script_opportunities: 3 repetitions, low complexity.
- The retrospective leaf of the same plan was also dispatched without Grep.
