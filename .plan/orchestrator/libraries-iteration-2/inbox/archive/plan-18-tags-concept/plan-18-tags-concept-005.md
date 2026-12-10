envelope_version=1
sender_type=plan
sender_id=plan-18-tags-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-10T12:52:30Z

component=plan-marshall:phase-5-execute
category=bug

# Advance the per-task artifact diff base when per-deliverable commits are batched

## Context

In plan-18-tags-concept, phase-5-execute emitted `[ARTIFACT] (plan-marshall:phase-5-execute:{N})` lines for every
completed task, but each task re-announced the files of all earlier tasks: TASK-5 listed ADR-0010 to ADR-0013, which
TASK-1 to TASK-4 wrote. The plan produced 28 per-task artifact lines for 15 distinct files. The per-deliverable commits
for TASK-1 to TASK-5 were made in one batch after TASK-5 completed.

## Root cause

The per-task artifact emission diffs against a task start commit that did not advance while commits were deferred, so
each task's diff included every uncommitted change of earlier tasks.

## Proposed action

Compute each task's changed-file set against the state at task start including uncommitted work (or snapshot the
working-tree file set at task start), so a task announces only what it changed, whether or not the commits are batched.

## Evidence

- aspect: logging_gap_analysis - 28 per-task artifact lines for 15 distinct files; TASK-5 lists ADR-0010..0013
- aspect: log_analysis - artifact_emission 8 of 8 eligible tasks emitted, so the count looks clean while attribution is wrong
