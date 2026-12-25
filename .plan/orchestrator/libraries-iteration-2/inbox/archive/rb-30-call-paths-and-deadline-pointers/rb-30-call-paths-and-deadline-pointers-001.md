envelope_version=1
sender_type=plan
sender_id=rb-30-call-paths-and-deadline-pointers
epic=libraries-iteration-2
kind=landing
created=2026-12-25T10:04:36Z

```landing-facts
schema=landing-facts/1
plan_id=rb-30-call-paths-and-deadline-pointers
epic=libraries-iteration-2
pr=#227
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=high
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

# PLAN-30 landed: PR #227, merge commit a6a79fed

## Deliverables

1. A call writes only its own files (new requirement GDR-FORMS-22): the package-private `OwnFiles` checks the edits, the files the
   caller's draft changes, and every attempt of a save. The refusal is the passed-on `MALFORMED` and names no path. `git-store` is
   unchanged. `OwnFilesTest`, `DocumentTransitionsFinalizeRetryTest#retryWithForeignDraft`.
2. `field` and `met-by` take a JSON Pointer (package-private `DataField`); the format check of an `offset` and the refusal of
   `gdr-personal` follow it. `DeadlineRulesTest`, `DueNotificationsTest#reportsAFieldInsideAPart`.
3. Requirements, design, usage, extending, ADR 0016, the concept, Javadoc, `AGENTS.md`.
4. (a) `gdr-link`, `gdr-person` and `gdr-catalogs` on a list check each item. (b) The quoted detail of `gdr-personal` is right.
   (c) `DocumentIndex.find` answers from a view known to be current; `Inbox` had the same defect and is fixed too.
5. An undecodable earlier version neither ends nor dates the time in a state. A current one still fails the search.

"Done when" at the head f01c0afe: CI green on Java 25 and 27 (run 51760900234); `verify -Ppre-commit` green locally, 5399 tests,
nothing rewritten; Sonar 0 open issues and hotspots, gate OK, new coverage 93.3 %. Over the whole run the profile reformatted six
test files, all of this change. The tests the spec wants to fail before the change were seen failing: 15 of the 17 first tests of
`OwnFilesTest`, 19 further ones in `git-forms`, 2 in `git-messaging-inbox`. They failed on the sources of 7169aa74, the start of the branch,
not on the older commits the spec names.

## Hypotheses

- "PLAN-20 has landed": confirmed, `DocumentEntry` and `DocumentEntries` are what deliverable 2 builds on.
- "The per-attempt view does not show which paths a save changes": refuted, as the re-grounding said. `SaveStep.java:147-188`
  gives the blob ids and modes of the tip and of the attempt; comparing them shows the changed paths. It names no list of them.

## Findings

- Self-review by a fresh agent: 10 findings, no write path missed. Fixed: a race when a draft is deleted between two reads, the order
  of the checks in the documents, Javadoc.
- CodeRabbit reviewed ca7b5fe0, c139504d, a97afae7, 079414a1 and the final head f01c0afe; the last review brought no finding.
  8 inline and 7 body findings, all answered; `review-gate` reports 0 body findings, 7 is my own count. Fixed in code: the retry of an
  unfinished finalize did not check the draft; a keyword was read inside the items of a list at the root; an `offset` could name an
  item of a list; the staleness of an index was asked once only.
- Merge of `main` with #229: one conflict, in `CloneReader`. `startCommit` now uses `AppliedDrafts` and takes its answer only when the
  draft commit the caller has read descends from it (`CloneReaderTest#startOfADraftAppliedMeanwhile`, seen failing without that check).
- Sourcery (optional) did not review: its monthly quota is used up.

## Decisions taken without asking

- The edits are checked before the state is read, as the attestation is: a foreign edit on a frozen document is `MALFORMED`, not
  `DOCUMENT_FROZEN`. GDR-FORMS-22 says so.
- The retry of an unfinished finalize refuses a foreign draft although it saves none of it.
- The field of an `offset` is never an item of a list. A property named by a number, below the root, needs a parent whose `type` rules
  out a list.
- `attach`, `detach` and `intermediate-save` can succeed when a foreign file reaches the draft right after their check; the next save
  refuses it. This is a documented limit: closing it needs a precondition in `git-store`.
- Gate 1 was split at c139504d (`-Ppre-commit -DskipTests`, then `verify`), because the kernel had killed two combined runs for memory.
  Later heads, the final one included, passed it in one run.
- The failed `build (27)` was rerun once, before I had read message libraries-iteration-2-001. Both inbox messages are followed; 002
  replaces 001, so the spec applies as written and Java 27 is tested.
- Executor 0.1.2312 against lane 0.1.2316, within the permitted distance.

## Questions asked

- Whether to merge #228. Unanswered, and void since Adoptium is back and #228 is closed.

## Residue

- `StoreIndex` should offer the view with its currency: `DocumentIndex` and `Inbox` each hold the same `current` helper. Its view also
  needs a mark per publication, since a change and its reversal between two reads are not seen today.
- Each attempt of a save lists the files of the whole tree. A list of the changed paths in `SaveStep.Attempt` would remove the cost.
- A draft write of `git-store` with a precondition on the whole draft would close the limit of `attach`, `detach` and
  `intermediate-save`.
- `AppliedDrafts.newest` reads the draft reference itself. A variant for a given draft commit would remove the check in `CloneReader`.
- A new document whose draft starts from a newer `main` than its working branch is refused; the author has to enter the change again.
- Runbook: a gate that reads the last comment of the bot in a thread needs a new answer of the bot, an edit of its first comment
  does not clear it. A review of CodeRabbit without a finding leaves no entry in `ci pr reviews`: its status comment ("Last reviewed
  commit") tells it.
