envelope_version=1
sender_type=plan
sender_id=rb-58-reserved-directory-and-step-save
epic=libraries-iteration-2
kind=landing
created=2026-12-29T17:58:50Z

```landing-facts
schema=landing-facts/1
plan_id=rb-58-reserved-directory-and-step-save
epic=libraries-iteration-2
pr=#295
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
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

# Landing: PLAN-58 reserved directory and step save

Pull request #295, merged as `fc890711` through the merge queue. Final head `732444aa`. Executor 0.1.2351, lane
0.1.2358 (skew of 7 in the last number, continued by the owner's decision of 2026-12-22).

## Deliverables

1. **ADR-0019.** Holds the owner's answers of 2026-12-29: a template and a condition go on reading `gdr.state`, the
   final name of the directory is `gdr/`. The rejected alternative is "A template and a condition no longer see the
   state". The table of steps names ADR-0008, GDR-FORMS-3 and GDR-FORMS-4 at step 2 and GDR-STORE-6 at step 5.
2. **Save from the step alone (GDR-STORE-3).** `StoreWriter.saveFromStep` with a receipt overload; `SaveAttempt.runStep`.
   `SaveFromStepTest`, 14 tests.
3. **The directory is the library's (GDR-FORMS-3, -22).** `DocumentLayout.RESERVED_DIRECTORY`, `reserved(id)`,
   `isReserved`; the three points of `OwnFiles`; `isRead` leaves it unread. `ReservedDirectoryTest`, nested `Refused`
   and `NewEntry`.
4. **It is no content (GDR-FORMS-5, -19, -20).** `DocumentLayout.content`, used by `ContentChange.between`,
   `TransitionGuards.sameDirectory`, `VersionHistory.since` and `TransitionContext.versionHolds`, the last through
   the new `CloneReader.newestContentChange`. `ReservedDirectoryTest`, nested `NoContent`.
5. **Documents.** GDR-STORE-3 and GDR-FORMS-3, -5, -19, -20, -22 with their designs, ADR-0008, ADR-0016, the guides
   of `git-store` and `git-forms`, `doc/duties.adoc`, `AGENTS.md`.

Every "Done when" is met as written; the body of #295 lists each with its evidence and the other readers of a
document's directory that were looked at. Local gate at the final head: `verify -Ppre-commit` green, 6366 tests,
no file rewritten. Sonar at the final head: 0 open, quality gate OK, coverage of new code 92.2 %.

## Hypotheses

- `AllowedSigners.contains` (`AllowedSigners.java:450-460`): confirmed. A listed directory with a trailing `/`
  covers every depth, so a key restricted to the directory of a collection covers `gdr/`; without the slash it is an
  exact file match. The guide and the duties row say "listed directory".
- `UnreadCollections` and `DocumentPaths` (`UnreadCollections.java:165-179`, `DocumentPaths.java:68-123`): confirmed,
  they group by the first segment at any depth and need no change.
- The "used by" list of deliverable 4: `versionHolds` has no caller for which the rule changes a result a caller of
  the transitions can see today. A finalize is found complete through its entering commit, whose history holds no
  later commit. The rule is tested on `versionHolds` itself (`versionHoldsAcrossIt` and the two tests below).

## Findings

- Gate 2 (one agent with the code-reviewer persona): no blocker, three majors, all fixed before the pull request.
  The detail `step: no target branch` was written with a prefix in two documents. Two edits of the step on one path
  ended as a passed-on `NOT_FOUND` instead of the later one counting. `finalizeIsCompleteAfterIt` passed without the
  code.
- First Sonar read: 5 findings (`java:S1192` in `CloneWrites`, four `java:S1130` in `SaveFromStepTest`), fixed in
  `3112c555`.
- CodeRabbit, three reviews. The paged read of `versionHolds` read up to 16 commits and failed at an older commit
  without an author line. My first fix (one commit, then pages) left the case of two commits of `gdr/`. My second
  fix (go on at the parent) was wrong below a merge the history walk leaves out, a major finding. The third is one
  lazy walk, `CloneReader.newestContentChange`, with `versionReadStopsAtTheContentChange` and
  `versionReadKeepsBothSidesOfAMerge`; each test was seen failing on the code before its fix.
- CodeRabbit also corrected the new duties row twice: the refusal holds for the paths the listed lines give the key
  for that commit.

## Decisions taken without asking

- The reviewed commit of a per-document kind stays an equality of commit ids: every commit onto its branch ends the
  review, one of `gdr/` alone included. The "Done when" names the numbered entry; GDR-FORMS-19, its design and
  ADR-0016 say both. Step 2 will meet this as soon as the library writes a status onto that branch.
- `git-store` does not protect `gdr/`: a direct `StoreWriter.save` may write there, and the next call of `git-forms`
  refuses the draft (guide, _Limits_).
- A directory that holds only files below `gdr/` counts as an existing entry for `RunningNumbers` and
  `TransitionGuards.unknownEntry` (design).
- A failed read inside `versionHolds` is now a `ReadFailure` of the clone reader and no longer the passed-on outcome
  of `RepositoryReader.history`; both end the call as the passed-on `FAILED`, the detail differs.
- `saveFromStep` shares the code of `save` for binaries, moves, events and the anchor due check; these have no test
  through the new entry point.
- The diagram `document-directory-layout.svg` is unchanged.
- The asciidoc validation reported `list_formatting` warnings on wrapped list items in changed files; they follow
  the style of the text around them and were left.
- Every commit was reviewed: CodeRabbit's last review is of the final head `732444aa`. Sourcery reviewed nothing
  (its monthly allowance is used up).

## Questions asked

- What a template and a condition see of the state from step 2 on: "Keep `gdr.state`".
- The final name of the directory: "`gdr`".

## Residue

- Deliverable 2 was written before its test; the test of deliverable 3 and 4 came first and failed on 15 of 20
  tests before the code.
- The build queue cost most of the run: 14 builds waited between 14 and 42 minutes each, about five hours together,
  behind the sessions of PLAN-56, PLAN-57 and of other repositories. The two runs that showed a regression test
  failing cost about 55 minutes of them.
- The sessions of PLAN-56 and PLAN-57 held their merges on request and take `main` in now. PLAN-56 overlaps in
  `SaveAttempt`, `ExplicitSave`, `StoreWriter` and `CloneReader`, PLAN-57 in `AGENTS.md` and three documents of
  `git-forms`.
