envelope_version=1
sender_type=plan
sender_id=rb-65-what-a-save-and-a-finalize-take
epic=libraries-iteration-2
kind=landing
created=2027-01-02T00:40:15Z

```landing-facts
schema=landing-facts/1
plan_id=rb-65-what-a-save-and-a-finalize-take
epic=libraries-iteration-2
pr=#314
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

# Landing PLAN-65: what a save and a finalize take

Pull request #314, merged 2027-01-02 as `38f7ffe5`. Executor 0.1.2369, lane 0.1.2373 (distance 4, allowed).

## Deliverables

1. Messages: a control character, the scissors line and a reserved trailer in any case are `MALFORMED`. Done.
2. Expected blob ids: an expected path that is no repository path is `MALFORMED`; a path the step writes, moves or deletes is compared on each attempt. Done.
3. A file takes the place of a directory when the same edits delete every file below it, in one draft and in two saves. Done.
4. A finalize refuses a branch that changes paths outside its document, and names that are not UTF-8. Done, by the owner's answer below.
5. An unknown key in a section only `git-store` reads stops the start; `Binaries.open` documents the commit id as unchecked. Done.
6. Requirements, designs, guides, duties, module reference and eight `*Fixed:* #314` lines. Done.

## Hypotheses

- Confirmed: no module above `git-store` reads a key in the closed sections (`TimestampConfiguration.java:71-80`, `DirectoryConfiguration.java:69-81`, `InboxConfiguration.java:45-48`).
- Confirmed: no caller above composes a message the new rules refuse (`RunningNumbers.java:113`, `DraftStaging.java:47`, `Inbox.java:317,449,544`, `OpenMessages.java:107`, `GitPersonDirectory.java:3816`).

## Findings

- Gate 1 at the merged head `ea527c23`: `verify -Ppre-commit` green, 6808 tests, nothing rewritten. CI on 25 and 27 green. Sonar: 0 open, coverage of new code 99.2 %.
- Review by a fresh agent: 12 findings, none high. All fixed, except the place of some message tests and a suspected S1192 that Sonar does not report.
- CodeRabbit: 5 inline findings and 1 in the review body. Four fixed in `ea527c23`; two suggestions to derive sets from the code declined, with reasons.
- Sourcery: 1 inline finding, not correct, answered with the code and the tests. Its review body repeats that finding only and is not counted as a second one.
- The body finding of CodeRabbit was real: `signingFailureCarriesNoSecretAndNoThrowable` passed on the new refusal and no longer reached the signing. A build in which each new refusal of a message, a finalized path or an unknown key threw an exception then failed in 51 of 6808 tests, all tests of these refusals, so none of those hides another test.

## Decisions taken without asking

- A foreign path is `REFUSED` with the number of such paths; taking them back on the branch unblocks the finalize.
- A name that is not UTF-8 is refused for a delete too.
- A delete below a put is accepted where the parent holds nothing there.
- U+2028 and U+2029 count as line ends; the scissors are refused anywhere in a line.
- A dotted root key of a closed section is unknown. A misspelled section name, and a key of `directory`, stay ignored.
- The zero id is met by a directory the save replaces; in a draft only when the write puts the file there and deletes files of the directory.
- `RepositoryReader.isRepositoryPath` refuses a NUL, which covers every read as well.
- Outside the expected surface: `ExpectedDocument` of `git-forms` refuses an expected path that is no repository path, and two swapped lines in `TransferDeadlineTest` of `git-core`, whose clock started after the deadline.
- No reviewer saw `ea527c23` as a whole. CodeRabbit reviewed `7e6e02e5`; it then checked the fixes in its threads and found no other blocker, but said that this was no full new review (`review_complete_after_handling`).

## Questions asked

- Whether a finalize may bring paths outside its document onto `main`. Owner, 2027-01-01: "(a) No, refuse".

## Residue

- On the `git-forms` route without a draft, an expectation for the status file is ignored: `saveFromStep` takes none.
- `Binaries.open` still serves every commit of the repository, by design of the deliverable.
- An expectation that names an existing path in another case or Unicode form has no effect.
- `review-gate` read "settled, I am not marking it as fixed" of CodeRabbit as an open concern. It was asked to withdraw the suggestion or to state an objection, and withdrew it.
- `main` did not compile for part of the run (a new SNAPSHOT of cui-workflow-core); #313 repaired it.
