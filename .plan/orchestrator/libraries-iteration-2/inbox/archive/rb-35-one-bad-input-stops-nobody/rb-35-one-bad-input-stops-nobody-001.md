envelope_version=1
sender_type=plan
sender_id=rb-35-one-bad-input-stops-nobody
epic=libraries-iteration-2
kind=landing
created=2026-12-26T22:33:42Z

```landing-facts
schema=landing-facts/1
plan_id=rb-35-one-bad-input-stops-nobody
epic=libraries-iteration-2
pr=#262
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2338
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
```

# Landing PLAN-35: one bad input stops nobody else

Pull request #262, merge commit `458e3c72` on `main`, 2026-12-26. 64 files in `git-core`, `git-testing`, `git-store`,
`git-forms`, `doc/` and `AGENTS.md`; none below `git-directory/`, `git-timestamp/`, `git-messaging/`,
`git-messaging-inbox/` or the package `worktrees`.

## Deliverables

1. **Bounded walk over a tree (SEC-D-1): done.** `TreeBound` (200,000 entries, 64 levels), `BoundedTreeWalk` behind
   `RepositoryReader.treeWalk`, `TreeTooLargeException`. A branch with such a tree, or one that cannot be read, is held
   at its last commit within the bound, with and without a restricted key; every other branch goes on. The library
   writes no commit of such a tree: a draft, save or finalize is `REFUSED`. Tests `TreeBoundTest`, `OversizedTreeTest`
   (before the fix: `OutOfMemoryError`).
2. **One commit or branch stops no other (STORE-D-1): done.** The key is looked up before the time is read; the hold
   goes on after a branch it cannot read and then ends as `FAILED` naming it. Tests
   `BranchHoldTest.unreadableCommitterTime`, `failingBranchIsNamed`, `SignatureVerificationTest.committerTimeOutOfRange`.
3. **YAML reader of `git-forms` (FORMS-B-1, NEW-FORMS-B-1): done.** Tests `YamlReaderTest.escapeThatIsNoNumber`,
   `linearInTheLength` (before: 1.1 GB allocated for 750,000 letters, 17.6 GB for 3,000,000).
4. **Budget of `pattern` (FORMS-B-2): done.** `MatchBudget`, `BoundedPatterns`; tests `PatternLimitsTest`.
5. **Documents: done.** Requirements, designs, usage guides, log messages, `AGENTS.md`, the `*Fixed:*` lines.

Gate values at the merged head `ab9260e9`: `verify -Ppre-commit` green, 5881 tests, nothing rewritten; CI green on Java
25 and 27; Sonar 0 open, quality gate `OK`, coverage of new code 93.9 %, duplication 0.0 %.
The runs of the merge commit on `main` are green: Maven Build with the snapshot deploy, Scorecard.

## Hypotheses

- Confirmed: dev.harrel json-schema 1.9.1 takes an own evaluator of `pattern` through
  `ValidatorFactory.withEvaluatorFactory`; used at `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaValidator.java:246`.
- Found with it: `patternProperties` and `propertyNames` match with the same engine and are bounded as well.

## Findings

- Review agent before the pull request: 10, all handled. The main ones: JGit's rename search of `blame` was unbounded;
  an unrestricted commit that gives back the held tree did not release stacked or merged offenses.
- First Sonar read: 5 (`java:S1182`, `S2975`, `S1117`, `S3776`, `S5961`), all fixed, none dismissed.
- CodeRabbit, reviews of `e020158e` and `6fa9a259`: 7 inline and 8 in the review bodies. My count and that of
  `review-gate` agree (8). 12 fixed, 3 declined with the reason in the pull request:
  - `ListDocuments` ends with exit code 2 at a tree above the bound: GDR-FORMS-16 defines a read failure that way.
  - A draft that is above the bound already cannot be edited: nothing is released, no such draft is written any more,
    `discardDraft` removes one.
  - A chain of offending commits costs memory with the square of its length: stated in the design (GDR-STORE-26). It
    held for commits outside their paths before; it now holds for commits of a restricted key on an oversized tree too.
- Sourcery (optional) refused the size of the change.

## Decisions taken without asking

- A branch is held also for a tree that cannot be read (malformed or missing), not only for one above the bound. An
  answer that rests on a missing object is forgotten with the next hold.
- Each tree of a walk over several trees is counted for itself. The generic reads (`snapshot`, `changes`, lookups) are
  bounded too.
- The base and the result of a merge and the result of a write are measured, not only the trees the finding names.
- `blame` follows no rename when the search would pass the bound, instead of ending as `FAILED`.
- A commit of a restricted key whose own tree or a parent's is unusable is an offense on the whole tree, also inside its
  paths. The tree of the held tip, from an unrestricted key, releases every open offense.
- A listed key with an unreadable time is `OUTSIDE_VALIDITY`.
- Pattern limits: 4,096 characters per text, 4,096² reads plus 32 per character for one check. A stack overflow of the
  matcher is a violation, caught by its type `StackOverflowError`. A check with a refused match reports the refusals
  only, also below `not`, `anyOf` and `if`. A property name that cannot be matched keeps the schemas for the other names.
- Commit no reviewer saw: `ab9260e9` (the last fixes, a one-line count and two sentences; its inline finding was
  confirmed by the reviewer in the thread).
- The gate's removal of one unused import was pushed before the plain `verify` on it had ended; that build was green.
- Executor 0.1.2338, lane 0.1.2342 (`skew`, within the owner's rule).

## Questions asked

1. The bound of a tree: 200,000 entries and 64 levels, a fixed constant.
2. Search beside an oversized branch without a restricted key: always hold that branch. GDR-STORE-26 changed with it.

## Residue

- Walks outside the bound: `GitNotes` (JGit's `NoteMap`), the conflict walk of `InCoreMerger` (after the trees were
  measured), `MainTip` of `git-directory`, `ListedPaths` of `worktrees`. The last two lie outside this plan's surface.
- A commit JGit cannot parse still ends open and fetch as `FAILED` (NEW-STORE-D-1), now after the other branches moved.
- `DirectoryYaml` of `git-directory` keeps FORMS-B-1 and NEW-FORMS-B-1 (PLAN-44).
- A repository of `git-forms` reaches the bound at about 14,000 documents on `main`; the usage guide names the rollover.
- For the runbook: see the last section.

## What the runbook missed

- A rule that bounds what is read has to bound what is written as well. The spec named only the read, and neither the
  review agent nor I asked who can still write such an input. That was the largest group of the review's findings.
- `java:S1182` and `java:S2975` on a `TreeFilter` subclass cannot both be met: JGit's abstract `clone()` forces the
  method. The way out was a subclass of `TreeWalk`. Neither rule is in the list of gate 5.
