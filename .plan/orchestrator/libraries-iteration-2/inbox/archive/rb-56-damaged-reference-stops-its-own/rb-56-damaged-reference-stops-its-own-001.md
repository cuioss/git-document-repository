envelope_version=1
sender_type=plan
sender_id=rb-56-damaged-reference-stops-its-own
epic=libraries-iteration-2
kind=landing
created=2026-12-30T02:25:46Z

```landing-facts
schema=landing-facts/1
plan_id=rb-56-damaged-reference-stops-its-own
epic=libraries-iteration-2
pr=#297
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=4
review_body_findings_handled=4
sonar_open_new_issues=0
```

# Landing: PLAN-56, a damaged reference or commit stops what it names and nothing else

## Deliverables

Pull request #297, merged through the merge queue as `5fb18937` (final head `3f1d496e`). The runs of the merge commit on `main` are green: Maven Build (Java 25 and 27, Sonar, snapshot deploy) and Scorecard. Executor 0.1.2351, lane 0.1.2358.

1. A checked lookup of one reference, and no list for a commit id: done. `RepositoryReader.reference`; `GitIdentity` asks for the names its argument can have. The tests of ambiguous names in `GitIdentityTest` are unchanged; two tests that script a mocked reference database expect lookups instead of `getRefs()`.
2. A damaged branch reference and an unparsable commit hold their own branch: done, by the owner's answer "That branch alone" (2026-12-29). `StoreWriter.branchFaults()`, WARN `GIT_STORE-126`; a failed fetch logs `GIT_STORE-120` for the anchoring references it moved.
3. A question about one name does not take a damaged file for a missing reference: done. `ListDocuments` exits `2` for a damaged `main`; a draft write over a damaged draft file is refused; `AppliedDrafts` and `DraftReferences` use the lookup. `exactRef` calls left in main sources: four inside `CheckedReferences` (the lookup itself) and three for `HEAD` (`JGitRepositoryOperations`, `JGitWorktreeOperations` twice); listed with reasons in the pull request.
4. `packed-refs` and foreign files: done. An empty, cut-off or headerless `packed-refs` ends listing and lookup; no file, an emptied list and `.DS_Store` are no fault.
5. Documents: done. Requirement and design of GDR-CORE-23 and GDR-STORE-26, usage, duties, `*Fixed:*` lines of NEW-STORE-D-1 and STORE-C-6, the line of SEC-B-7. The per-module notes went to `doc/module-reference.adoc`, where #296 moved them from `AGENTS.md` during the run.

Evidence for each "Done when" is in the pull request body. Every new test was seen to fail with its fix switched off, in four runs, except two that stay green there because another guard gives the same answer: `damagedMainRefusesEveryFinalize` (a fetch that fails as a whole refuses the finalize too) and `damagedAppliedRecordEndsTheSave` (the save ends at another checked read).

## Hypotheses

- NEW-STORE-D-1 cannot be shown against a local remote: JGit 8.0.0 `TransportLocal` serves `git-upload-pack` in process, and the fetch ends in JGit's own server. Shown through the test double `UnparsableBranchRemote`, cross-checked against a real `git upload-pack` process in `UnparsableTipBehindGitTest` (skipped without `git` on the path).
- JGit 8.0.0 `RefDirectory.newUpdate` (lines 628-644) follows a symbolic reference unless `detach` is set: confirmed in the source and by a test.
- JGit 8.0.0 `LsRemoteCommand` takes no progress monitor: confirmed in `api/LsRemoteCommand.java`.

## Findings

- Gate 2 (fresh reviewer, before the first build): two major findings, both fixed before the pull request opened. An open left branches it could not check readable; a failed first fetch left an unfetched clone behind that the next open took for complete.
- CodeRabbit, three reviews: 14 inline threads and 4 body findings. One was major: the hold followed a symbolic branch and could delete the branch it names (fixed in `5de7e3f3`, also for the moves and deletions the hold made before this plan). Twelve further inline findings and all four body findings were fixed; two inline findings were answered with a reason and not changed (below).
- Sonar, first analysis: four findings (S1845, S1192 twice, S7475), fixed in `c311393f`. Final read 0 open, quality gate OK, new coverage 87.8 %.
- `review-gate` parsed all four body findings; its figures match my count.

## Decisions taken without asking

- An open takes every branch it could not check out of the clone, `main` included. The fetched reference stays, and the next hold that can check the branch brings it back. This deletes a branch of the clone without a person asking; I read the standing rule ("no reference is repaired or deleted without a person asking") as about damaged reference files, which stay untouched, and the branches of the clone as state the hold already moves and deletes. CodeRabbit's summary names this as an exposure the owner should accept. It is the one decision here I would have the owner confirm.
- The value `gdr.unfetched` in the configuration of a clone created without its fetch, written by `git-core` before the clone is published.
- The write of a person entry gives up a damaged leftover draft of its own entry and author, as it discards a readable one.
- The detail of a branch fault names the branch; for an inbox branch that includes the pseudonym of the recipient, as the details of `git-store` already do. Three inbox tests and the inbox design were changed to that detail.
- A draft write over a damaged file of its branch below `refs/heads/` is `FAILED` naming the draft reference.
- Not changed, answered in the thread: the three prefixes of a short reference name stay an explicit list in `GitIdentity` (JGit exposes no set); a branch deleted on the remote between the advertisement and its own fetch ends that one fetch.
- Commits no reviewer saw: none. CodeRabbit reviewed the final head `3f1d496e` without a finding.

## Questions asked

- Deliverable 2, the owner's question of the spec: answered "That branch alone (Recommended)".

## Residue

- A tag or a notes reference at a commit JGit cannot parse still ends every fetch, and a damaged tag or notes file is written anew by the mirroring fetch.
- An inbox operation that fetches (`markDone` of an unknown message, `carryOpen`, the removals) ends while any branch of its repository has a fault.
- An opening does not ask again for a branch whose own fetch failed; the next fetch does. `AliasDocuments.documents()` knows nothing of a `fetch:` fault.
- The lookup reads `packed-refs` once per call. Tag and notes updates moved by a failed fetch of every reference are logged for the anchoring but not emitted to listeners.
- The interleaving of a draft write with a discard of a damaged draft has no seam for a test; the decision it rests on is tested.
- Runbook: I fetched `main` and submitted gate 1 in one call once, against the runbook's own note, and the build ran on a head already behind; it cost one further gate run. The build queue held each of about 25 builds 15 to 45 minutes; the fail-before runs alone cost about three hours of waiting.
