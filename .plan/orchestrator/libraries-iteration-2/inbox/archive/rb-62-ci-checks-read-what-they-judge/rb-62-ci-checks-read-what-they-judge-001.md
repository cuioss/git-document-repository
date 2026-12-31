envelope_version=1
sender_type=plan
sender_id=rb-62-ci-checks-read-what-they-judge
epic=libraries-iteration-2
kind=landing
created=2026-12-30T23:37:36Z

```landing-facts
schema=landing-facts/1
plan_id=rb-62-ci-checks-read-what-they-judge
epic=libraries-iteration-2
pr=#310
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-sonnet-5-6,claude-fable-5-2
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

# Landing of PLAN-62: the checks for CI read every unit and judge only what they can prove

Pull request #310, merged through the merge queue as `851da60b` on 2026-12-31. Worktree removed, branch pruned
locally and on the remote, main checkout on `main` at the merge commit. `claude-sonnet-5-6` ran the setup only; the
implementation is by `claude-fable-5-2`.

## Deliverables

1. **Clauses of the application (done).** `ListDocuments`, `VerifyOutput` and `VerifyFourEyes` take
   `--clause <place>:<keyword>` (`header`, `state`, `act`), once per clause, in any order with the other options, and
   a public `run(args, out, err, DocumentDialect)`. `PathOption` reads the options of all three.
   Test: `CiChecksApplicationClausesTest`.
2. **SEC-B-8 (done).** A shallow boundary ends `VerifyFourEyes` with `2`; the first line is
   `kinds=<n> versions=<n>` (with `--since` followed by `left-out=<n>`); no version of any kind with the rule ends
   with `2` and `INCOMPLETE versions: no version to check`; `kinds=0` ends with `0`.
   Test: `VerifyFourEyesCompletenessTest`.
3. **SEC-B-4 (done).** `--allowed-signers <file>`: one `SignatureVerification.verify` of `main` per run; a version
   whose rule read a commit without a valid signature is `UNVERIFIED` with `1`; a rule-breaker stays `SAME_PERSON`.
4. **One read of the history (done).** `CloneReader.walkedOutside`, `VersionHistory.read` and `Reading.upTo`;
   `TransitionGuards.names` with a cache of the content changes. The count test failed on the walks per commit
   ("45 for 6 saves, 120 for 12"), the listing test without the cache (7 listings for 4 commits).
5. **Documents (done).** GDR-FORMS-4, -16, -20, the design, the usage guide, `extending.adoc`, `doc/duties.adoc`,
   `doc/module-reference.adoc`, `*Fixed:* #310` for SEC-B-4 and SEC-B-8.

Done-when: CI `build (25)` and `build (27)` green at the head `50f38ce7`; `verify -Ppre-commit` green there (6686
tests, nothing rewritten; the first run reindented three files of the change); Sonar 0 open at the head, quality gate
OK, new coverage 95.2 %.

## Hypotheses

- H1, one walk gives the unverified commits of every version: confirmed. `VersionTags.java:43-50` and `:167-171`
  (a version lies on the first-parent chain of `main`), `SignatureVerification.java:348-349` (parents and
  `Source-Commit`).
- H2, a `ClauseSpec` with an empty check takes every value at the three places: confirmed by the run of
  `CiChecksApplicationClausesTest` (header, state, act).
- The order of JGit's walk for equal commit times (first reached first) was checked by the reviewing agent in the
  bytecode of `DateRevQueue` of JGit 8.0.0, not by a test.

## Findings

- **A premise of the spec is off:** deliverable 5 names GDR-FORMS-11 "where it names the listing". GDR-FORMS-11 is
  the index and the search and names no listing; the listing is GDR-FORMS-16, which was changed.
- For a version with a version before it, `VersionHistory.read` still asks `CloneReader.contains` once per changed
  commit and held commit; each is a walk of JGit over the commits between. This existed before and is stated in the
  design. The count test uses a first version, where it does not occur.
- The commits that bound the range of a rule (the version commit before and its `Source-Commit`) are not asked for a
  signature. An attacker would need a push to `main`; stated in the design.
- A clone with only some of its tags passes with a lower count; the duties tell the operator to compare the counts.

## Decisions taken without asking

- The counts are the first line of standard output; `versions` counts the versions the run checks, those reported
  as not checked for their path included; `left-out` is counted apart.
- "No version" is decided per run, as the spec words it. CodeRabbit asked for a check per kind and withdrew the
  finding after the answer. **Open point for the owner:** a kind with the rule and without any version beside one
  with versions passes silently; the stricter rule would fail every job until the first version of each such kind.
- A run without a version that has a finding keeps the exit code `1`.
- `UNVERIFIED` only where the rule is not broken. An unsigned version commit that names a transition with the rule
  is `UNVERIFIED` also where it names no performer.
- The walks in memory (`Reading.upTo`) stay one per commit that names a transition, to keep the order of a walk of
  the repository for merged histories; the requirement was worded for what is read from the repository. CodeRabbit
  withdrew its finding.
- Existing tests: `PlacedFixtures.findings` removes the counts line and asserts the note on signatures; two
  expectations of `VerifyFourEyesTest` and one of `ForeignVersionTagTest` changed with deliverable 2.
- `CloneReader.changedOutside` and `changedContentOutside` were removed: nothing called them any more.
- Commits no reviewer saw: `b00de963` (the fixes of the review and of Sonar, a method move and documents) and the
  merge `50f38ce7` of `main` (#308). CodeRabbit is `review_complete_after_handling` and reviewed `148b231b`.
- Sourcery did not review: its monthly allowance was used up (optional reviewer).

## Questions asked

None. The inbox was read at the start and before the merge: empty.

## Residue

- No test isolates "only the version commit is unsigned, every read commit is signed"; every unsigned case of the
  tests also has an unsigned commit among the read ones.
- The count test asserts relations (`forTwelve > forSix`, `forTwelve <= 2 * forSix`), no fixed number.
- No test for two kinds with the rule of which one has no version (the decision above).
- The fallback of `VerifyFourEyes` to `history.since` for a commit the reading does not hold is probably not
  covered; by the review's analysis it can only return an empty list.
- PLAN-63 runs beside this plan in `git-forms` and takes `main` in: `PathOption`, `ListDocuments.kindsWith` and
  `VerifyFourEyes` changed their signatures.
- Runbook: see the message to the user (the queue of the build server, the Fixed line before the pull request
  exists, a fetch and a push in one call).
