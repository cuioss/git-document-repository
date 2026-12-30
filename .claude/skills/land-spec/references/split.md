# Splitting a pull request

For `/land-spec` (`../SKILL.md`, _Setup_ 1), when the files of a spec pass the limit of one pull request. _Gates_ and _After the merge_ are sections of that file.

- Do the whole work on the first branch. Then one commit returns the files of the second part to the state of
  `main`; keep their list and their diff in the progress directory.
- Cut along commits, one per deliverable, and not along files when the parts share classes: parts cut by file did not
  compile on their own. Compile the first part with its tests before the push.
- Only where the deliverables share files, so that no commit holds one of them alone, cut by groups of files instead,
  and prove the cut before the gate build: on the first part, compile and run the tests of every module it touches. A
  test that stays in the first part can need a file of the second: one cut of 87 files failed there in 13 tests, and the
  cut that held was the third.
- Before the first push, search the first part for what only the second one brings: links to its new files and its
  rows in a register or a traceability table. Two such leftovers have cost a commit of their own.
- The first pull request passes every gate and merges. Its body says which "Done when" waits for the second.
- The second part is a new branch from `origin/main` in the same worktree, with the same body slot: apply the kept
  diff, pass every gate, merge.
- The landing is filed once, after the last part. _After the merge_ prunes every branch of the plan.
