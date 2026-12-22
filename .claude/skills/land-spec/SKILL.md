---
name: land-spec
description: Implement one staged orchestrator spec in a single session and carry it to a merged pull request, with no merge confirmation and a landing message at the end. A short runbook for a capable model (first run on Fable 5.2, PLAN-27); also the template for what plan-marshall's runbook lane should become. Started by the user only, with the spec path.
user-invocable: true
disable-model-invocation: true
allowed-tools: Bash, Read, Edit, Write, Agent, Skill, AskUserQuestion
---

# Land Spec

Implement one staged spec until it has landed. For a capable model working in one session. The call names the spec and
the effort: `/land-spec <spec> effort=<level>`. `<spec>` is the path of the spec file. These are outcomes and gates; the
way there is yours. `CLAUDE.md` and `AGENTS.md` apply. Do not load `/plan-marshall` or the runbook lane skill; the
runbook-lane scripts named below are tools, not a workflow to follow.

Started by the user only. The spec is `plans/PLAN-NN-<slug>.md` of an orchestrator epic: objective, numbered
deliverables with `Skills:` and `Persona:` lines, "Done when", claim labels and an expected surface.

## Run on your own

Work until the pull request is merged and the landing message is filed. Do not ask for confirmation, not before
merging either (`AGENTS.md`, _Git Workflow_ 6). An approval the spec records counts; do not ask for it again. Decide
what you can, and put each such decision in the landing.

Pause and ask the user only for a real problem:

- a "Done when" you cannot meet as written;
- a rule that would have to bend;
- a decision that is the user's: a new dependency, a version or release setting the spec does not approve, dismissing a
  Sonar finding;
- a required review you cannot obtain;
- a failure you cannot fix.

## Tooling

Every script call is `python3 .plan/execute-script.py <notation> …`, from the main checkout. A verb's flags: `--help`.

- CI and pull requests: `plan-marshall:tools-integration-ci:ci`, not the `gh` commands `AGENTS.md` shows (same merge
  queue). Bodies: `ci pr prepare-body` / `prepare-comment` with `--plan-id NO_PLAN --slot <body_slot>`, write the file
  it returns, then the consuming verb with the same flags.
- The one read `ci` cannot do is a workflow run that is not a pull-request check (the Release run): read it with
  `gh run list` and `gh run view`, read-only.
- Builds: only as under _Builds_, never `./mvnw`. Never `install`: a compile check uses `compile`, so `~/.m2` receives
  no SNAPSHOT of this branch.
- Edit, commit and push only in the worktree. Never `git stash`. Never edit the spec or anything under
  `.plan/orchestrator/`. Never read a token or credential file.

## Setup

1. Read `<spec>` fully. Ignore its Hand-Off Command; translate "verify-at-outline" to "before you build on it". Count
   the files its surface and citations touch: a reviewer refuses a pull request above 100 files, so when the estimate
   passes it, plan the split now (code, tests and every document with new text first; the files whose only change is a
   version or a citation second).
2. `plan-marshall:runbook-lane:runbook_lane executor-skew`. `skew` means the executor is stale: stop and tell the user.
3. `plan-marshall:runbook-lane:runbook_lane resolve --spec <spec>`. Take every value from it: plan id, worktree, body
   slot, progress file, landing file, build timeout, reviewers and trigger comments, commit trailer, inbox commands,
   Sonar project key and wait budget. Stop if it does not report `sonar: configured`.
4. The main checkout must be clean. `git fetch origin main`, then
   `plan-marshall:workflow-integration-git:git-workflow worktree-create --plan-id <plan> --branch <feature|fix|chore>/<plan> --base origin/main`,
   and push the branch.
5. Run the inbox read command, now and again before merging. Answer every item.

## Builds

`plan-marshall:build-maven:maven run --command-args "<goals>" --project-dir <worktree> --timeout <seconds>`, with a Bash
timeout of 600000.

- Before the first build, record both:
  `plan-marshall:build-server-client:build_server preflight --project-path <worktree>` (`ready|disabled|down`) and
  `plan-marshall:runbook-lane:runbook_lane build-routing --worktree <worktree>`.
- Pass no `--execution-mode`: the default sends the build to the build server when it is `ready`, else runs it
  in-process. Only if `build-routing` answers `in_process`, pass `--execution-mode in_process`.
- The timeout `resolve` gives is for an ordinary build. `verify -Ppre-commit` takes 355 to 390 s here, longer than that
  timeout: pass `--timeout 900` for it.
- Never background a routed build. Re-attach to a `running` or `queued` one with `build_server wait`, never blindly
  retry a `killed` one. A `timeout` is raised with a higher `--timeout`.
- Read `status`, `errors` and `log_file` of every result.

## Rules

- Meet every "Done when" as written. Do not merge, narrow or reword one.
- Confirm or refute every HYPOTHESIS by reading code, and record `file:line`. A premise of the spec that is false is
  corrected in your work and named in the landing; it is not a reason to stop.
- Evidence is something you ran and read. Where a fix needs a test, see the test fail without it first.
- Keep the progress file current: decisions, evidence, what is done. After a restart or a compaction, read it.
- Before a deliverable, load the skills and the persona its `Skills:` and `Persona:` lines name
  (`plan-marshall:persona-<name>`).

## Gates

1. Build with `"verify -Ppre-commit"` (the canonical `quality-gate` of `resolve` omits the profile), commit what it
   rewrote, then build with `"verify"`. Both green at the head.
2. Have one fresh agent, with `plan-marshall:persona-code-reviewer` loaded, check the diff against every "Done when".
   It reports and does not edit. Fix what holds.
3. Open the pull request (`ci pr create`). The body lists each "Done when" with its evidence. Post each required
   reviewer's trigger comment (`ci pr reply`), and wait for the checks (`ci checks wait --timeout 540`).
4. Reviews: read `ci pr comments` and `ci pr reviews` after every push. Fix or answer, then resolve, every comment
   (`ci pr thread-reply` before `ci pr resolve-thread`). **Read every review body yourself**: `review-gate` counts
   inline threads and some findings, not every kind (it reported 0 for review bodies that held 4 findings on #184 and
   #186, and missed an "Architecture Findings" one on #171). Give each body finding a `--disposition` and take the
   landing's `review_body_findings_total` from your own count, saying in the landing where the gate's figure differs.
   - After a push, trigger a required reviewer again if its last review predates the head, unless `resolve` marks it
     `review_complete_after_handling` and its review is on record.
   - Rate limit: wait at least 90 minutes (`ci pr wait-for-comments`, never `sleep`), then trigger again. Never merge
     without the required review; after three tries, ask the user.
   - A reviewer that refuses the size: split the pull request (Setup 1).
5. At the final head, with all checks green:
   - `runbook_lane review-gate --pr-number <N> --required-reviewer <bot>` (once per required bot, one `--disposition`
     per review-body finding) reports `merge_allowed: true`.
   - `plan-marshall:workflow-integration-sonar:sonar read_open_issues --project <key> --pr <N> --ce-wait-timeout
     <seconds>` answers `0` open (issues and hotspots). Fix every finding; you never dismiss one. `undecidable` or a
     failed read is `unknown`, never `0`, and blocks the merge.
   - **The Sonar quality gate can fail with 0 open findings**: new code must meet its conditions, coverage above all.
     A source-level change (a new Java baseline) makes Sonar report rules on every line of a touched file and count a
     rename as new code. Read the failing condition, and meet it with tests that assert a result of the branch they
     cover; list the branches you could not reach with an input in the pull request body. Do not dismiss, narrow or
     lower anything.
6. If `origin/main` moved, merge it into the branch and pass gates 1 and 3 to 5 again. Then
   `ci pr merge-queue --pr-number <N>` and `ci pr wait-for-queue-settle --pr-number <N> --timeout 540`, until it
   settles `merged`. If the queue drops it, find out why, fix it, pass the gates again and enqueue again.
7. A pull request that touches `.github/project.yml` starts the Release workflow on merge: read its run afterwards
   (`gh run list --workflow release`, `gh run view`), confirm the `release / guard` job succeeded and no tag exists, and
   record it. Never change `release.current-version` or `release.next-version`.

## After the merge

1. Do what the spec asks for after a merge. Then, from the main checkout: `git worktree remove <worktree>` (never with
   force), `git-workflow prune-local-and-remote-ref --project-dir . --head <branch>`,
   `git-workflow switch-and-pull --project-dir . --base main`. Never `git branch -D`.
2. Run `resolve` again for the current stamp. Write the landing file and send it with the inbox write command. It
   starts with this block, then short sections: Deliverables (with every pull request of the plan), Hypotheses,
   Findings, Decisions taken without asking, Questions asked, Residue (what this runbook missed or got wrong, and what
   you left for a follow-up).

```landing-facts
schema=landing-facts/1
plan_id=<sender_id>
epic=<slug>
pr=#<N, the one that completed the plan>
merge_state=merged
cleanup_owed=false
deliverables_total=<n>
deliverables_done=<fully met>
total_tokens=unknown
harness=claude
model=<your exact model id; every model used, comma-separated>
effort=<the effort named in the call>
plugin_version=<from resolve>
steps=setup:done,implement:done,build-gate:done,self-review:<clear|budget-exhausted>,pr:done,reviews:done,merge:done
unresolved_review_threads=<from review-gate>
review_body_findings_total=<your own count>
review_body_findings_handled=<your own count>
sonar_open_new_issues=<measured count|unknown>
```

3. Validate it: `plan-marshall:plan-orchestrator:orchestrator inbox landing-check --slug <slug> --message <name>`.
   The check counts `unknown` as missing: only `total_tokens` may be reported (the user reads the usage before and
   after the run).

## Residue of the first run

The first run (PLAN-27, Fable 5.2, 2026-12-21, #184 and #186) is `landings/PLAN-27.md` in the orchestrator ledger. It
brought: a split into two pull requests at 149 files, the `--timeout 900` of the quality-gate build, the review-body
count taken by hand, the Sonar condition on new code, and the read of the Release run. Add what the next run misses.
