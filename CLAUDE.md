# CLAUDE.md

@AGENTS.md

Claude Code specifics, in addition to the shared guidance above.

- The release runbook is the project skill `/release` (`.claude/skills/release/SKILL.md`). Use it for every
  release; do not improvise the steps.
- Implementing one staged orchestrator spec in a single session, up to a merged pull request, is the project skill
  `/land-spec` (`.claude/skills/land-spec/SKILL.md`). The user starts it with the spec path; it runs without a merge
  confirmation (`AGENTS.md`, _Git Workflow_ 6).

## Build Commands

`AGENTS.md` writes `./mvnw <args>` for every reader. Do not hard-code build tool invocations: pass those arguments to
the canonical build commands.

- Compile: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "compile"`
- Quality gate: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Ppre-commit"`
- Full verify: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify"`
- Coverage: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Pcoverage"`

plan-marshall's canonical `quality-gate` (the step `default:verify:quality-gate`) resolves to the quality gate above.
Use a Bash timeout of 600000 ms for builds, and analyze each build's TOON result (`status`,
`errors[N]{file,line,message,category}`, `log_file`).

## Tool Usage

- Do not use a shell command for a file operation that a tool of the session covers: Read, Edit and Write, and Glob and
  Grep where the session has them. Otherwise search with `find`, `grep` and `ls` through Bash.
- `.plan/temp/` is covered by the `Edit(.plan/**)` permission, so temporary files there raise no prompt.
