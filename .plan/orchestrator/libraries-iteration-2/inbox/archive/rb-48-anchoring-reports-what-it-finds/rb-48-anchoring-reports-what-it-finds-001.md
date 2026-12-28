envelope_version=1
sender_type=plan
sender_id=rb-48-anchoring-reports-what-it-finds
epic=libraries-iteration-2
kind=landing
created=2026-12-28T00:11:44Z

```landing-facts
schema=landing-facts/1
plan_id=rb-48-anchoring-reports-what-it-finds
epic=libraries-iteration-2
pr=#279
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
```

# PLAN-48: the anchoring reports what it finds, and what it could not do

Merged as #279, merge commit `98a600a9`, head `8bbb5858`. Executor and lane both 0.1.2351.

## Deliverables

1. **Orphan proof** (STORE-E-1, -2): `PROOF_WITHOUT_SUBJECT` for a stored proof whose commit is neither a version
   commit nor a checkpoint, over the whole notes history; not clean, `VerifyAnchors` exits `1`.
2. **Proven time** (STORE-E-3, TS-1, STORE-E-4): `Report.times()`, the finding `PROVEN_AGAIN`, WARN `GIT_STORE-120`
   for a fetch that removes or sets back a checkpoint tag or the notes of a provider (`FetchedAnchoring`).
3. **`VerifyAnchors`** (STORE-E-6, -18): counts as the first line, exit `2` for a repository without a subject and
   without a finding, the three guard tests.
4. **A checkpoint not made is told** (STORE-E-5, -8, -9): list above 16 MiB makes none (`GIT_STORE-118`, success),
   a newest checkpoint dated ahead does not make the next one wait (`GIT_STORE-119`), not kept or not tagged ends
   the due check as `INCOMPLETE`.
5. **Why a provider refused**: `Anchoring.reason()`, `AnchorProvider.refusalDetails()` as an allow-list.
6. **Documents**: requirements GDR-STORE-15/16/17, design, usage, extending, `LogMessages.adoc`, usage of
   `git-timestamp`, `AGENTS.md`, the Fixed lines of the ten findings.

Every "Done when" is met as written. Evidence is in the body of #279.

## Hypotheses

- "No legitimate state of a repository holds a proof of a commit that is neither a version nor a checkpoint":
  confirmed, with one correction. While `main` is held, a version commit is not on the `main` of the clone, so the
  subjects are read with `VersionTags.anchored`, which takes the fetched `main`. Retention and rollover delete
  nothing.

## Findings

- `git-forms` `ForeignVersionTagTest.pushedTagOnTheSubmitCommit` pins exit `1` of `VerifyAnchors` for a foreign tag
  in a repository without subjects. `git-forms` may not be changed, so a repository without a subject exits `1`
  when it has a finding and `2` only without one. Found by the full gate, not by the module tests.
- `LogRecord` templates of `cui-java-tools` take no positional argument (`%2$s`).
- Sonar listed three findings no local build shows (`java:S5961`, `java:S4449` twice); fixed in pushed commits.

## Decisions taken without asking

- `refusalDetails()` is an allow-list; `rfc3161` declares none, so its detail stays in its own log records.
- `PROVEN_AGAIN` is one finding per commit and needs at least two verified proofs (changed after the review: a
  rejected further proof is a `PROOF_REJECTED` only).
- A list of references above the limit ends the due check as a success with WARN 118; requirement text says so.
- Clock ahead: WARN 119 and the checkpoint is due; a fixed skew of five minutes, no configuration key.
- `INCOMPLETE` for a checkpoint not made carries no anchored list; its detail names the reason of a pending
  subject.
- A failed push of a checkpoint tag stays a success: the commit is kept, `GIT_STORE-112` is logged and the next
  due check repairs it. The spec names "kept or tagged" only. CodeRabbit withdrew its finding on it.
- `GIT_STORE-120` names a notes reference only when its last part has the form of a provider id (`[a-z0-9-]+`).
  The form is all the rule checks: a name within it that a remote writer chose is still logged.
- Requirement text was extended in GDR-STORE-15/16/17 without new ids.
- Commits no full external review saw: everything after `0e12b053` (`4d59a237`, `9764dffb`, the merge of `main`
  `7d3640f3`, `c24ac2cc`, `8bbb5858`). CodeRabbit's review of that range was refused by its rate limit; it read
  the commits when it answered the replies and verified `8bbb5858` in its thread. A fresh agent reviewed
  `4d59a237`: no major finding, five of its six points taken in `9764dffb`.
- Not taken from the reviews: the wall clock in `Rfc3161AnchoringTest`; the line citations of the quality report
  (they are the report's own).

## Questions asked

- A proof dated before or long after its commit: report only (owner, 2026-12-27).
- `VerifyAnchors` without any subject: exit `2` with its own message (owner, 2026-12-27).

## Residue

- **A fetch that ends as a failure logs no `GIT_STORE-120`.** `fetch` of `git-core` answers a failure without the
  references it moved, so a regression applied by such a fetch is not logged, and a later fetch does not see the
  move again. Needs a change in `git-core` (updates beside a failure). Documented; CodeRabbit offered to open an
  issue, none was opened.
- `rfc3161` could declare its fixed text for the unconfigured instance in `refusalDetails()`; the caller would
  then read it from the result.
- Sourcery did not review (monthly quota used up; optional).
- CodeRabbit: the automatic review and one trigger met the account-wide rate limit; the review came about 2 h 40
  min after the pull request opened.
- The predicted pull request number (278) was taken by another session; the Fixed lines were corrected to #279.
- `main` moved three times outside the ledger during the run (#278, #281, #280); each was merged and gated.
