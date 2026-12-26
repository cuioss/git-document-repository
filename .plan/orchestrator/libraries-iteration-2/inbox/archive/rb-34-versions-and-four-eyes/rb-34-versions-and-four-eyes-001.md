envelope_version=1
sender_type=plan
sender_id=rb-34-versions-and-four-eyes
epic=libraries-iteration-2
kind=landing
created=2026-12-26T02:22:07Z

```landing-facts
schema=landing-facts/1
plan_id=rb-34-versions-and-four-eyes
epic=libraries-iteration-2
pr=#249
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2319
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# Landing PLAN-34: what counts as a version, and who may approve it

Pull request #249, merge commit `aa9d3b97`, merged through the merge queue. The Maven Build and the Scorecard run of
the merge commit on `main` are green. Worktree removed, branch pruned, main checkout at `aa9d3b97`.
Executor `0.1.2319`, lane `0.1.2326` at the start and `0.1.2329` at the end (last number only, within 10).

## Deliverables

1. **One rule of what a version is** (SEC-B-1, SEC-B-9, SEC-B-10): done. New public `VersionTags` in `git-store`: a
   tag `refs/tags/<collection>/<id>/v<n>` is a version when it points at a commit on the first-parent chain of `main`
   whose subject is `Finalize <collection>/<id> v<n>`. The finalize and its next number, the anchoring, the anchor
   verification, `Binaries.open`, `CloneReader`, the four-eyes rule, `VerifyFourEyes` and `VerifyAnchors` read through
   it; both main classes report every other tag as `NOT_A_VERSION` and exit `1`.
   Tests: `ForeignVersionTagTest`, `VersionTagsTest`, `AnchorNotesTest#foreignVersionTagIsNotAnchored`.
2. **A completed finalize is not performed again** (FORMS-A-9): done. `VersionRulesTest#completedFinalizeIsNotRepeated`.
3. **`VerifySignatures` follows `Source-Commit`** (SEC-B-3): done, `Reason.SOURCE_MISSING`.
   `VerifySignaturesTest#sourceOfAVersionIsChecked`.
4. **A key of a numbered kind that names no entry is refused** (FORMS-A-1): done, the passed-on `NOT_FOUND`
   `key: names no entry of the kind`. `VersionRulesTest#keyWithoutAnEntryIsRefused`; the three named tests adapted.
5. **Documents**: done. Requirements, designs, guides (section _Protect the references on the Git server_ in
   `git-store/doc/usage.adoc`, NEW-STORE-E-1), three concepts, `AGENTS.md`, quality report with `*Fixed:* #249` under
   SEC-B-1, SEC-B-3, SEC-B-9, SEC-B-10, FORMS-A-1, FORMS-A-9, NEW-STORE-E-1.
6. **A restore never takes back what was published** (landings/PLAN-31 M1, m1, m2): done. New
   `StoreWriter.restoreDraft(caller, key, edits, stagedDraftCommit, expectedDraftCommit, message)`.
   `StageOperationsTest` (three tests), `AppliedDraftTest`.
7. **`VerifyFourEyes` reports every version it did not check** (landings/PLAN-24 M3): done.
   `VersionRulesTest#versionsOfAnotherPathAreReported`.

## Hypotheses

- "`versionShaped` already keeps a save commit from being taken for a version": refuted for tags. It guards only the
  search for a merged version without a reference (`DocumentFinalization.java:867-879` at the base); every reader of
  the tags took any tag of the name form. Corrected by deliverable 1.
- "The first two restore tests fail at `c0b2d9b7`" and "the path test fails at `3bba92e3`": confirmed at the base
  `ba4dcea8`, whose `DraftStaging`, `AppliedDrafts` and `VerifyFourEyes` are those of the named commits.
- "A numbered kind can carry stages" (the "Done when" of deliverable 2 names a stage for a numbered entry): refuted,
  `Definition.of` refuses stages on a numbered kind. The stage variant is tested for a document, the numbered entry
  with a transition that stays in the state.

## Findings

- Own find, by `VersionTagsTest`: a tag on the version commit of another document or number counted as a version.
  Fixed before the pull request.
- Self-review (one fresh agent): 4 major, 10 minor. Fixed: a tag on an unreadable object ended every read; the
  restore decided outside the draft lock; records left on a failure; complexity; `Binaries.open` took any tag; silent
  skip in `VerifyFourEyes`; duplicate `SOURCE_MISSING`.
- CodeRabbit, first review (of `82ab53d5`), 6 inline and 1 body finding, all fixed in `ac1ea14d` with a failing test
  each: a numbered finalize blocked for good when another tag took the name of an unpushed version (new
  `DocumentFinalization.baseline`); versions above a held `main` not anchored (GDR-STORE-26); a restore whose process
  ends between records and draft; a shared walk that let one malformed commit make another tag foreign; the source
  trailer read above the walk's load limit; the byte comparison of a version without `Source-Commit` on other than
  the highest version; a Javadoc of `AnchorVerification.verify`.
- CodeRabbit, second review (of `f65178d8`), 2 inline and 1 body finding, all fixed in `7ef76c71` with a failing test
  each: the parent recovery of a record could take the start of a deleted draft; a save with a step did not run its
  step after an ended restore; an annotated tag naming its object with another type ended the read.
- `review-gate` reported `review_body_findings_total: 0`; the two body findings are my own count, each answered in a
  comment on the pull request.
- Sonar: first read 3 (`java:S4449`, twice `java:S1130`), after the first review fixes 1 (`java:S3776`), each fixed;
  `0` open and quality gate `OK` at the head, new coverage 88.9 %.

## Decisions taken without asking

- The chain of `main` is the first-parent chain. A merge pushed onto `main` with the earlier tip as second parent
  takes earlier versions off it; both checks then report them. Reachability would let a save commit with a forged
  subject count. Documented as a limit, `VersionTagsTest#secondParentIsNotMain`.
- A tag on a missing, unparseable or mistyped object is foreign and reported, and ends no read.
- Literals: `NOT_A_VERSION`, `SOURCE_MISSING`, `key: names no entry of the kind`, the conflict details
  `written since it was read` and `a save that may be published applied another commit`.
- New public API: `VersionTags`, `StoreWriter.restoreDraft`, `AppliedDrafts.unsettled`.
- A record an ended restore left is read as naming the parent of its commit, bound to commits of the draft, instead
  of a second durable record or an atomic batch update.
- The anchoring reads the versions on the fetched `main` too; every other reader keeps the held tip.
- The protection of the collection branches is in the guide and the concept, not a requirement; no statement about
  the tag protection of GitHub or GitLab was added, since none was verified.
- A second CodeRabbit review was triggered although `resolve` marks it `review_complete_after_handling`: the first
  fixes were new code in the write path. It found three more defects.
- Commit no review saw as a whole: `7ef76c71`. The reviewer confirmed its two inline fixes in their threads.
- Sourcery refused the size (2,603 changed lines, optional reviewer).

## Questions asked

- The next number when a foreign tag holds a name: the owner chose the lowest number above the highest version
  whose tag name is free. No finalize is blocked; numbers can have a gap.

## Residue

- `DraftReferences.discard` deletes the draft before its records (order of the base). A record left that way now
  counts for nothing, but the order could be turned.
- A streamed commit between 5 MiB and 16 MiB as the tip of the verified reference ends `VerifySignatures` as `FAILED`:
  `SignatureVerification.start` parses the target through the walk. Older than this change, found by the new test.
- Cost: every read of the versions walks `main` from the tip, each tag on a walk of its own, and the anchoring reads
  twice while `main` is held. Not cached.
- A retargeted latest tag of a numbered entry (needs a forced push) ends the next finalize as
  `paths changed on main since the previous version`.
- The check for an unknown entry runs before the access check and fetches once.
- Not tested: the per-attempt repetition of the unknown-key check under a concurrent save, and `giveBack` after a
  failed compare-and-swap of the draft.
- The runbook: see the points told to the user.
