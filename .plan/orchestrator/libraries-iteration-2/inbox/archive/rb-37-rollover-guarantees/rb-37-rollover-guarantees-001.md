envelope_version=1
sender_type=plan
sender_id=rb-37-rollover-guarantees
epic=libraries-iteration-2
kind=landing
created=2026-12-26T17:16:28Z

```landing-facts
schema=landing-facts/1
plan_id=rb-37-rollover-guarantees
epic=libraries-iteration-2
pr=#256
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2338
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# Landing of PLAN-37: after a rollover the library holds its guarantees itself

Pull request #256, merge commit `2f05c866` on `main` (2026-12-26, 17:04Z), 37 files, +2428 -315. Worktree removed,
branch pruned, main checkout on `main` at the merge commit.

## Deliverables

1. **No two entries of an alias receive one number** (GDR-FORMS-24): done.
   - `RunningNumbers.close(writer, definition, caller, attestation)` writes `<collection>/.closed` with the counter
     the alias reached; a closed repository allocates no number, whichever instance asks.
   - `RunningNumbers.earlier` answers the counter of a closed repository only; a clone not fetched since gives none.
   - `Definition.within(registry, entry[, clock])`: a number is allocated only in the repository
     `RepositoryRegistry.current` answers; a later repository without the earlier counter refuses its first entry.
   - A transition on `save` or `finalize` asks before its draft is written and on every attempt of its save.
   - Tests: `AliasRolloverTest#earlierRepositoryAllocatesNoNumberAfterTheLaterOne` (refused, every reference of the
     remote and of the clone unchanged, no number twice; failed at the base), `#earlierCounterOfACloneNotFetched`.
2. **The listing for the retention names the documents of every repository or is refused** (GDR-STORE-31): done.
   `AliasDocuments.of` refuses an index at another path, and one of another entry, as `MALFORMED` naming the position;
   `RepositoryDocuments.unread` names the collections no contributor reads
   (`AliasDocumentsTest.Rollover#refusesAnIndexOfAnotherPath`, `#namesTheCollectionsNoContributorReads`).
3. **Documents**: done. GDR-FORMS-20, GDR-FORMS-24, GDR-STORE-6, GDR-STORE-31 with design, both `usage.adoc`,
   `extending.adoc`, log messages, `AGENTS.md`, STORE-A-13 of the quality report.
4. **Before `main` exists, no save commit counts as a version**: done, by the second alternative of the criterion:
   the save is refused (`FinalizeVersionTest#saveWithFinalizeSubjectOfAnotherDocumentBeforeMainIsRefused`).
5. **`VerifyFourEyes` can pass after a rollover within one repository**: done. `--path` once per path
   (`VersionRulesTest#rolloverToAFurtherPathInOneRepository`, `#ruleBrokenAtTheLaterPathOnly`,
   `#documentBelowSeveralPathsOfTheRun`).

Evidence at the merged head `8bb64289`: checks green (Java 25, 27, sonar-build); `verify -Ppre-commit` green with
5781 tests on `026b4595`, rewriting the indentation of three wrapped lines of this change (`git diff -w` empty),
committed as `8bb64289`; Sonar `0` open findings, no hotspot, quality gate OK (new coverage 97.0 %, duplication
0.3 %). The runs of the merge commit on `main` are green: Maven Build (run 51979633889, snapshot deploy included)
and Scorecard.

## Hypotheses

- "The transitions hold the registry, or can be given it": refuted in its first half. `Definition` held kind, schema,
  workflow, template and the earlier reading (`DocumentTransitions.java:670-674` at the base), `StoreWriter.open`
  takes one `StoreRepository`. They can be given it: `Definition.within`.

## Findings

- Setup: executor 0.1.2319 against lane 0.1.2338 (19 apart): stopped and asked; regenerated on the operator's choice.
- First Sonar analysis (`72e98aee`): six code smells no local build showed (`java:S6878`, `java:S8491`, three
  `java:S1130`, `java:S5961`), fixed in `a714118d`.
- Gate 2 (fresh review agent on `efa99cab`): 12 findings recorded, 2 major (a third repository restarted at `R-001`;
  the writer check was blind for two entries of one alias at one path). All fixed in `02680163` except finding 8.
- CodeRabbit reviewed `a714118d`: 5 threads and a review body with 3 findings (my count; `review-gate` parsed 2,
  it does not count the architecture context of an inline comment). Fixed in `04c9c3f3`: a draft written before the
  allocation check; a directory at the path of the counter read as "no counter" (a repository was closed at 0); the
  closing asked only once whether its repository takes the new entries; a stale Javadoc sentence of
  `VerifyFourEyes`; the wording of what `unread` proves.
- A numbered kind has no stages (`Definition.of` refuses it), so a stage operation never allocates: found by a test
  written for a check that was then not needed.
- Sourcery did not review: the monthly allowance of the account is used up.

## Decisions taken without asking

- D4: a save refuses the finalize subject of any document on every branch (the recommendation of STORE-A-13).
- D2: refusal by position; `unread` read from the branch tips and `main`; an index of another entry refused too.
- D5: `--path` repeatable; a version below several paths of the run is reported as not checked (fail closed).
- D1: the marker `.closed`; `close` takes the definition and records the counter of the alias; the current
  repository is not closed; the writer must be the one of the entry; an unfetched clone gives no counter.
- Gate-2 finding 8 not changed: the detail of an application's `Earlier` is not passed on (GDR-NFR-3).
- The check before the draft reads the clone as it is, without a fetch, and sits in the save of a transition, so an
  `intermediate-save` of a new entry is not refused.
- CodeRabbit thread on `StoreIndex` (major): no code change, documents corrected (see Residue 1).
- Requirement texts narrowed to what the library does: GDR-FORMS-24 (refused before anything is written where the
  clone shows the reason, and on every attempt) and GDR-STORE-31 (the listing names the collections no index was
  opened for).
- `b9e12390` lands the operator's change of `.plan/marshal.json`, on the operator's word.
- Commits no reviewer saw: `04c9c3f3`, the merge `026b4595` (#255, #257), `8bb64289`. `resolve` marks the required
  reviewer `review_complete_after_handling`.
- New public API: `RunningNumbers.close`, `DocumentLayout.CLOSED_FILE` and `closed()`, `Definition.within` (two
  forms), `AliasDocuments.RepositoryDocuments.unread`, `StoreWriter.entry()`, log record `GIT_FORMS-101`.
- Outside the expected surface: `doc/quality-report/git-store-save.adoc` and `.plan/marshal.json`.

## Questions asked

1. Executor skew of 19: "I regenerate it".
2. The uncommitted `.plan/marshal.json` of the main checkout: "land it as part of your plan".
3. Deliverable 1, how the transitions learn of the takeover: "Registry and marker".
4. Deliverable 1, whether existing entries keep their saves: "Yes, only new numbers refused".

## Residue

1. **The retention listing can leave documents out without a sign.** A contributor that answers `null`, and an index
   that declares a collection with another kind than the writer, leave documents out of the keys, and `unread` does
   not name their collection. The documents now say so; a check that reads the repository independently of the
   contributors is a follow-up (CodeRabbit kept the finding open as such).
2. A transition refused on an attempt of its save (a clone behind its remote) leaves its draft, as every refused save
   does; only a refusal the clone shows writes nothing.
3. An instance of a build without the closing record is outside both checks; a deployment must not let such an
   instance write into a repository once it is closed.
4. A repository closed with a definition that continued none records 0; the application passes
   `RunningNumbers.highest`.
5. `--path --since` is read as a path (existing rule of `PathOption`); the listing parses branches of other aliases.
6. Waiting: about 25 minutes for build slots behind other sessions, and about 1 h 45 min for the CodeRabbit review
   (one refused trigger, two hours taken by pull requests of other sessions; one review per hour for the account).
7. This runbook: see the message to the user (stage operations, the place of a check before a draft, the progress
   note of a disabled fix).
