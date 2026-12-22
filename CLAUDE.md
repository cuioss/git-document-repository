# CLAUDE.md

@AGENTS.md

Claude Code specifics, in addition to the shared guidance above.

- The release runbook is the project skill `/release` (`.claude/skills/release/SKILL.md`). Use it for every
  release; do not improvise the steps.
- Implementing one staged orchestrator spec in a single session, up to a merged pull request, is the project skill
  `/land-spec` (`.claude/skills/land-spec/SKILL.md`). The user starts it with the spec path; it runs without a merge
  confirmation (`AGENTS.md`, _Git Workflow_ 6).
- Plan before changing the module structure or adding a module: the order and the open decisions are in
  `doc/concepts/module-structure.adoc`, the decisions in `doc/adr/`, and the open questions at the end of each concept.
- Verify claims about JGit APIs against its documentation or source before relying on them, and name the JGit
  version checked.
- Ask before adding any dependency and before touching `.github/project.yml` (see _Releases_ in `AGENTS.md`).

## Temporary Files

Use `.plan/temp/` for ALL temporary and generated files (covered by `Edit(.plan/**)` permission — avoids permission prompts).

## Tool Usage

- Use proper tools (Edit, Read, Write) instead of shell commands (echo, cat)
- Never use Bash for file operations (find, grep, cat, ls) — use Glob, Read, Grep tools instead

## Development Notes

### Build Commands

- Never hard-code build tool invocations; run builds through these canonical commands:
- Compile: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "compile"`
- Quality gate: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Ppre-commit"`
- Full verify: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify"`
- Coverage: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Pcoverage"`
- The quality gate is `verify -Ppre-commit` (owner's decision of 2026-12-13): it stamps license headers and runs the
  OpenRewrite recipes, which rewrite sources. plan-marshall's canonical `quality-gate` (the step
  `default:verify:quality-gate`) resolves to plain `verify` and omits the profile, although
  `build.maven.profiles.map.canonical` and `build.maven.profiles.mutating` are set: the profile is declared in
  `cui-java-parent` only, and the resolver does not ask for the enrichment that finds it. Until that is fixed, run the
  quality-gate command above explicitly as the last task of every plan, commit what it rewrites and record the run.
  OpenRewrite runs at `process-test-classes` (the default phase of its `run` goal, after compilation), so a run that
  rewrote sources did not compile or test them: run `verify` again before committing the rewrites.
- Use a Bash timeout of 600000ms for builds.
- Analyze each build's TOON result: `status`, `errors[N]{file,line,message,category}`, `log_file`.
