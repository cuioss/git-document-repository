envelope_version=1
sender_type=plan
sender_id=rb-41-persons-erasure-and-authors
epic=libraries-iteration-2
kind=landing
created=2026-12-26T18:58:00Z

```landing-facts
schema=landing-facts/1
plan_id=rb-41-persons-erasure-and-authors
epic=libraries-iteration-2
pr=#259
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2338
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# PLAN-41: the person directory holds what it claims about erasures and authors

Merged on 2026-12-26 as `0e8a3cf7` (#259, final head `12b63a05`). 23 files, all below `git-directory/`, `doc/` and
`AGENTS.md`; none below another module, and neither `doc/requirements/git-store.adoc` nor `git-forms.adoc`.

## Deliverables

1. **DIR-A-2, done.** While `erasures.yaml` or one of its items does not read, `entry` of a pseudonym without an entry
   is `UNAVAILABLE` with one of two fixed details. Members and the former members of the readable items are still
   answered. The same holds for a symbolic link, a submodule or a directory at the path (found by the review agent).
2. **DIR-A-4, done.** `erase`, `saveUnbound`, `save` and the plain `confirm` use `namesBound`, before the save and on
   the tip of every attempt. `namesUnbound` is gone. A test with two instances covers the four writes.
3. **DIR-A-3, done.** Documents and Javadoc of `git-directory` and the concepts say what links the two pseudonyms and
   until when.
4. **DIR-A-8, done** as the owner answered (_Questions asked_): the documents state the limit; no write is built.
5. **Documents, done**, with the `*Fixed:*` lines, the README of the report, the correction of DIR-B-4 and `AGENTS.md`.

Evidence: `verify -Ppre-commit` at `12b63a05` ran 5792 tests, 0 failed, and rewrote no file (job
`9d000bb7566547e8822464c81a536d45`). CI is green on Java 25 and 27. Sonar at the final head: 0 open, gate OK, 96.7 %
coverage of new code. The tests for DIR-A-2 and DIR-A-4 were seen failing before the fix.
Both runs of the merge commit on `main` are green (Maven Build with the snapshot deploy, Scorecard).

## Hypotheses

- `entry` can answer `UNAVAILABLE` without a change of the contract of `PersonDirectory`: **confirmed.** The contract
  says "Every other non-success says nothing about the pseudonym"
  (`git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java:82-83`).

## Findings

- Own review agent on `8faa6b89`: no blocker, 8 should-fix, 5 nits. All fixed but the one under Residue (DIR-A-14).
- Sonar at `b9a179d0`: one, `java:S1845`, fixed by a rename.
- CodeRabbit on `b9a179d0`: three, all valid, all fixed in `12b63a05`. One thread (the statement that a reader of a
  content repository sees no link is wrong for the default layout, where person entries share the repository) and two in
  the review body (erase and prefill needs another administrator than the person erased; a duplicate item that breaks
  another rule does change the answer).
- CodeRabbit then asked to change the text of the finding DIR-A-3 in the quality report as well. It was kept, as the
  report records the review at `7169aa74`; CodeRabbit withdrew the request.
- Sourcery (optional) did not review: its monthly allowance is used up.

## Decisions taken without asking

- Two fixed details (list, item). The position of an item is in the log only.
- A second item of one pseudonym that breaks no other rule does not make the list unreadable. A file without content
  records nobody.
- One refusal for all these writes: `REFUSED`, `author: names no bound entry`.
- Two ways for a changed team are documented: erase, prefill and bind; or a commit on `main` outside the module.
- GDR-DIR-4 and GDR-DIR-6 each got one bullet.
- **No full review of the last commit.** CodeRabbit reviewed `b9a179d0`; its check skipped `12b63a05`. It read the
  documents of that commit when it answered in the thread, not the rename in `PersonIndex`. `resolve` marks its review
  as complete after handling.
- The attribution lines of the session were used, not the trailer `resolve` names.
- The executor was 0.1.2338 and the lane 0.1.2339, within the allowed distance.

## Questions asked

- Deliverable 4, whether to build a write for a changed team or state the limit. The owner chose "State the limit".

## Residue

- `doc/requirements/git-store.adoc:302` ("a new, unlinked pseudonym") and the Javadoc `PersonDirectory.java:40` ("not
  linked to the erased one") still make the claim without its bound. Both were outside this plan.
- Writers of documents, catalogs and the inbox on an instance that has not fetched an erasure still author under the
  erased pseudonym. Only the writes of the person directory are guarded.
- DIR-A-14 (low) stays: `saveContacts`, `saveTags`, `saveInitials` and the image write check the author twice before the
  save.
- Runbook: two forms the gate rewrites are not named there: a string concatenation as the parameter of a log call (gets
  a TODO marker) and enum constants with a body (re-indented). They cost a second build of 12 minutes.
- Runbook: the pull request number reserved for the `*Fixed:*` lines went to an orchestrator ledger pull request, which
  cost a commit.
