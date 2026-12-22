envelope_version=1
sender_type=plan
sender_id=rb-27-jgit-8-java-25
epic=libraries-iteration-2
kind=landing
created=2026-12-21T23:03:16Z

```landing-facts
schema=landing-facts/1
plan_id=rb-27-jgit-8-java-25
epic=libraries-iteration-2
pr=#186
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=high
plugin_version=0.1.2310
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
```

PLAN-27 landed in two pull requests, both merged through the queue: #184 (squash 205f1162, code, tests and every
document with new text) and #186 (squash 5d8910dc, the 91 files whose only change is the version a statement names).
The block names #186, the one that completed the plan. The three review counts are the review gate's values; the gate
does not parse review bodies, and the real count of review-body findings is 4, all handled (see Findings).

## Deliverables

1. **Baseline: done (#184).** JGit `8.0.0.202612020050-r`, compile target 25 (`maven.compiler.release` and
   `maven.compiler-plugin.release`), CI matrix Java 25 and 27. `verify` green on both, `NativeImageMetadataTest` passes.
2. **Fetch destination guard: done (#184).** An explicit or configured destination outside `refs/` or of no valid
   reference name is `REFUSED_BY_POLICY` before the transport and writes nothing (`FetchDestinationGuardTest`; without
   the guard 27 of 31 cases failed). The fetch runs on the refspecs that were checked (`Transport.applyConfig`).
3. **Reference format `files`: done (#184).** Every repository the operations and the fixtures create has the `files`
   format with each host setting at `reftable` (`ReferenceFormatTest`, `ReferenceFormatFixtureTest`).
4. **Re-proofs: done (#184).** Per differing JGit class, what changed and what followed is in the body of #184 and in
   `git-core/doc/design.adoc#jgit-version-comparison`. The commit-graph proof found a defect and fixed it (below).
5. **Citations: done (#184 and #186).** `git grep -n "7\.8" -- . ':!.plan'` on main finds 8 lines, each saying why it
   names the old version. `verify -Ppre-commit` rewrote no file at either final head.

Final heads: #184 at 4fbe5fd9 (4133 tests), #186 at dab974b1 (4141 tests). Sonar read `0` open, count confirmed,
analysis revision equal to the head, for both. Release workflow: run 50904874652 for #184, `release / guard` success,
the jobs release, wait-for-maven-central and propagate-to-consumers skipped, no tag on origin. #186 does not touch
`.github/project.yml` and started no Release run.

## Hypotheses

- Sources and tests compile against 8.0.0 without a change: CONFIRMED (first build, 4010 tests).
- A hostile explicit fetch destination writes outside `refs/` on 8.0.0: CONFIRMED (`FetchProcess.expandSingle` checks
  nothing; `refs/../<n>` wrote `<gitdir>/<n>`).
- Plugins, test libraries, OpenRewrite and Sonar read Java 25 class files: CONFIRMED. Sonar also activates its
  Java 22+ rules with the source level (see Findings).
- `PackedBatchRefUpdate` still refuses an atomic batch with a symbolic reference command, so the fall-through of
  `ReferenceUpdater` stays: CONFIRMED (`ReferenceUpdaterTest.fileBackendRefusesBatch`).
- Reads through a commit-graph file still refuse a missing, oversized or malformed commit: REFUTED. 14 of 15 new cases
  failed. Fixed with `RepositoryReader.walk`, which reads every commit from its object.

## Findings

- `maven.compiler.release` in the root pom never set the target: `cui-parent-pom` reads
  `maven.compiler-plugin.release` (default 21). The classes of the first build had major version 65.
- A malformed commit listed in a commit graph was not refused on 7.8.1 either.
- JGit 8.0.0 `Merger.merge` parses the tips before its `try`, so it leaves inserter and reader open when a tip cannot
  be parsed. `InCoreMerger` owns both now. `BranchHold.refused` of `git-store` has the same pattern and is unchanged:
  a follow-up.
- JGit `FetchProcess` gives a reference to the first matching refspec; a fetch to `HEAD` writes the branch `HEAD`
  points to; `FileRepository.create` fails for a `GIT_COMMON_DIR` that does not exist.
- **Sonar and Java 25.** The source level 25 activates `java:S7467` and `java:S1481` (unused variables want `_`), with
  the follow-ons `java:S7466` and `java:S7475`. Sonar reports them on every file a pull request touches, also on lines
  it did not change. Fixing them renames `catch` clauses, which Sonar then counts as new code for the quality-gate
  condition of 80 % coverage. #186 failed that gate at 61.0 % with 0 open findings. Every later pull request that
  touches a file with such code will meet both effects.
- The review gate reported `review_body_findings_total: 0` for both pull requests. CodeRabbit left 2 findings in
  review bodies of #184 and 2 in the review body of #186. I read the bodies myself; all four are fixed and answered.
- The `ci` tool has no verb for a workflow run that is not a pull-request check; the Release run was read with
  read-only `gh run list` and `gh run view`.
- `verify -Ppre-commit` takes 355 to 390 s here; `resolve` gives a build timeout of 330 s, so it always returns
  `running` and needs `build_server wait`.
- Stale citations of `cui-java-parent` 1.7.7 existed before this plan and were not in its scope. #188 has since moved
  the parent to 2.0.0.

## Decisions taken without asking

- `maven.compiler-plugin.release` 25 beside `maven.compiler.release` 25 (the owner approved the target).
- The guard also checks the configured refspecs the fetch would use, and the transport is bound to the checked
  configuration.
- `createRepository` requests `files` only when the common directory has no `config`.
- `RepositoryReader.walk` everywhere (58 places); a member that takes a walk refuses a foreign walk whose reader has a
  commit graph in use (`IllegalArgumentException`). Public `RepositoryReader.update` and `delete` with the conversion.
- `InCoreMerger` selects the base on the reader's walk, hands the merger trees, checks each tree's type and owns
  inserter and reader.
- `linkHead` leaves an advertised `HEAD` target that is no valid name below `refs/` out.
- New fixture `CommitGraphs` in `git-testing`; six `git-store` tests request `files`.
- Split into two pull requests when CodeRabbit refused more than 100 files (the runbook's rule).
- Part 2: 109 unused variables renamed before Sonar reported them, found by a scanner that reproduced Sonar's 84
  findings of part 1 exactly. This follows the owner's selection, which named part 2.
- Part 2: eight new tests for failure branches to meet the coverage condition, each asserting the result of its
  branch. Eight more branches stay without a test because I found no input that takes them; the body of #186 lists
  them. This added six test files to a pull request planned as citations only.
- Part 2: after the last push I triggered CodeRabbit once more and waited 9 minutes without a new review, then merged
  on the review of e71c3610, as the runbook allows for a reviewer marked `review_complete_after_handling`. The
  commits after e71c3610 (eight tests, two Javadoc and link fixes) have no bot review.
- One version comparison recorded once, in `git-core/doc/design.adoc`, and referred to from the other designs.

## Questions asked

One, on 2026-12-21: how to handle the 84 Sonar findings on unused variables, since fixing them bends the spec's
non-goal on newer language features and dismissing them is the owner's. Answer: fix with `_`, also in part 2.

## Residue

- `BranchHold.refused` creates its merger before `setBase` with the resource pattern fixed in `InCoreMerger`.
- `~/.m2` once received this branch's SNAPSHOT jars of `git-testing`, `git-core` and `git-store` from one
  `install -DskipTests`; not removed.
- Test-local repository creations outside the hermetic annotation still follow the host's reference format.
- What the runbook missed: it has no rule for a failing Sonar quality gate with 0 open findings (coverage of new
  code); it tells the lane to take review-body counts from a gate that does not count them; its build timeout from
  `resolve` is below the duration of the quality-gate build; and it names no tool for the Release-run check.
- The spec expected about 120 files; the change touched 151, which is what made the reviewer's limit a split.
