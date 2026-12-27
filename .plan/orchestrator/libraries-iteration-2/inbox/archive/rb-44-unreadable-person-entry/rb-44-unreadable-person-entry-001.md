envelope_version=1
sender_type=plan
sender_id=rb-44-unreadable-person-entry
epic=libraries-iteration-2
kind=landing
created=2026-12-27T01:17:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-44-unreadable-person-entry
epic=libraries-iteration-2
pr=#266
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2338
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
```

# Landing: PLAN-44, an unreadable person entry is not "no entry"

Pull request #266, merge commit `1910dc2e`. The runs of that commit on `main` are green (Maven Build with the snapshot deploy, Scorecard).

## Deliverables

1. **DIR-A-1.** While an entry file that does not read holds the subject hash of a pair, `login`, `create`, `bind` and `erase` of the pair are `MALFORMED` (`PAIR_UNREADABLE_DETAIL`), before the save and on the tip of every attempt. `entry` and `image` of its pseudonym are `UNAVAILABLE`, every write of it is `MALFORMED` (`ENTRY_UNREADABLE_DETAIL`). Nobody else is blocked. A file that does not tell whose it is is logged as the new WARN `GIT_DIRECTORY-104`.
2. **`DirectoryYaml`** (FORMS-B-1, NEW-FORMS-B-1). An escape that is no number is `MALFORMED`; a long value is read at a cost linear in its length.
3. **What PLAN-41 left.** The order of a single administrator is documented and tested; the bound of "an erased author writes nothing" is stated in the documents of `git-directory`; `create` and `erase` over a directory, a submodule or a symbolic link at `erasures.yaml` are refused.
4. **Documents.** Requirements, design (`unreadable-entry`), usage with the repair of such an entry, log messages, extending, concept, `AGENTS.md`, and the `*Fixed:*` line of DIR-A-1.

Two "Done when" were met as the owner decided or with a note:

- "3,000,000 letters": such a file is above the 1 MiB limit of a directory file and refused unread. The test compares 250,000 with 1,000,000 letters by allocated bytes, and shows the refusal of 3,000,000 (owner's answer of 2026-12-26).
- `verify -Ppre-commit` rewrote whitespace in two test files of the footprint once (`29ae22d5`), and nothing at the merged head.

## Hypotheses

- "The subject hash of an entry that breaks another rule can be read from its file": confirmed for every rule an entry can break (`UnreadablePersonEntryTest#shouldRefuseThePersonOfAnUnreadableEntry`, one case per rule). Not for a file above 1 MiB, which is not searched, and not where the hash itself is damaged or, in a file that is no YAML, stands behind another key on its line: those are logged as 104.

## Findings

- Review by a fresh agent before the pull request: 11 findings (S1 to S4, N1 to N7). Ten were handled, S3 is under Residue.
- CodeRabbit: 3 inline threads, all valid, all fixed. Two of the first fixes were incomplete, and its answers said so: `login` read the index twice for one decision, and an escaped quote ended a quoted text too early. Both fixed in `fc850ae4` and verified by it in the threads. The review body held no further finding by my own count, as by the gate's.
- Sonar: 2 findings on the first head (S8786, S3776), fixed; 0 at the merged head, coverage of new code 94.1 %.
- `build / sonar-build` failed once at the merged head on an unstable test (Residue) and was run again once, green.

## Decisions taken without asking

- A pair is refused also when a second, readable entry holds its subject hash; `pseudonym` keeps answering the readable one.
- `entry` of an unreadable file is `UNAVAILABLE` before the lookup of the former members.
- The other attested writes on an unreadable entry are `MALFORMED` instead of `NOT_FOUND`, the same pattern.
- An author whose own entry does not read stays `AUTHOR_NOT_BOUND`.
- `erase` goes on beside a file whose owner cannot be told.
- The owner of a file that is no YAML is searched in its lines (`SubjectHashText`), and the search errs towards not finding: a comment, a text or a longer key names nobody.
- Three existing tests asserted `NOT_FOUND` for a file that does not read; they now expect `UNAVAILABLE`.
- `git-directory/pom.xml` has compiler arguments for its tests, as `git-forms`, to measure allocations. No dependency was added.
- The race of two index reads in `login` has no test: the second read is gone, and there was no place to hook in.
- Commits after CodeRabbit's one full review (`2b5f3af2`): `c3b606a9`, `d02183c2`, the merge `ab386b25` and `fc850ae4`. It looked at the fixes in the threads, but made no full review of them. Sourcery did not review: its free quota is used up until 1 January 2027.
- The executor was 0.1.2338 beside the lane 0.1.2344, at the end 0.1.2346, within the allowed distance.

## Questions asked

1. A file whose owner cannot be told: refuse every first login, or go on? Answer: goes on, with a warning.
2. The criterion of 3,000,000 letters against the 1 MiB limit: answer: test up to the limit.

## Residue

- **Unstable test, on `main` before this plan:** `CatalogEntryTagsTest#shouldRefuseInvalidTag`, case "malformed: a mapping". It asserts that no log line contains `gip`, and the generated repository name in those lines can contain these letters (`igipqyg…`). Seed `-1926207618514732455`. The cure is a planted value from `GitGenerators.distinctTexts()`, as other cases of the test have.
- A symbolic link, a directory or a submodule at the path of an entry still counts as no entry and is not logged. The design and `TipViewTest#shouldLeaveOutSymbolicLinkEntry` state it on purpose; it is a known gap in the usage.
- "No write is authored under a pseudonym that names no entry" stands without its bound in ADR 0006, lines 85-86, and in `git-store/doc/design.adoc` at line 2292. `git-store` was off limits here.
- The runbook: a reviewer's answer to a fix is worth waiting for before the thread is resolved, as it says; it caught two incomplete fixes here.
