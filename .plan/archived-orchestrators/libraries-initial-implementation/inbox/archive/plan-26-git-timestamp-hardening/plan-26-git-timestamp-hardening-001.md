envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:04:54Z

# Candidate lesson: plugin cache update mid-run broke the build wrapper (stale executor)

Source plan: plan-26-git-timestamp-hardening (signal: script-failure cluster, notation `plan-marshall:build-maven:maven`).

## What happened

During phase 5 (TASK-3, 2026-11-30 ~09:41Z) the plan-marshall plugin cache was updated from 0.1.2191 to 0.1.2210 while the plan was running. The worktree executor was older (0.1.2149) and every `plan-marshall:build-maven:maven run` call then failed before reaching Maven:

```
File ".../plan-marshall/0.1.2210/skills/build-maven/scripts/maven.py", line 20, in <module>
  from _build_check_warnings import create_check_warnings_handler
ModuleNotFoundError: No module named '_build_check_warnings'
```

Three `[ERROR] ... script_failure notation=plan-marshall:build-maven:maven exit_code=1 failure_kind=script_internal_failure` lines were logged. The leaf also reported that the architecture verbs failed the same way (`_module_aggregation`). The TASK-3 dispatch returned `build_executor_broken` without running its verification.

## Recovery that worked

The orchestrator ran `generate_executor recover`, which regenerated the executor to 0.1.2210. Compile was green again and TASK-3 was re-dispatched. The decision log notes that the main checkout's executor was not recovered at that point.

## Candidate rule

When a build or architecture script fails with `ModuleNotFoundError` for a private `_*` helper module of the plugin, check whether the executor version differs from the installed plugin version. If it does, recover the executor (`generate_executor recover`) and re-run, instead of debugging the build. Recover the executor in every checkout that runs scripts, the worktree and the main checkout alike.
