# Landing analysis: PLAN-30, call paths and deadline pointers

- Pull request: #227, merged through the merge queue as `a6a79fed` on 2026-12-25 10:03 UTC (head `f01c0afe`, 43 files,
  +1982 / −358, one PR).
- Run: `/land-spec`, Opus 5.6, effort high. Landing message `rb-30-call-paths-and-deadline-pointers-001` (landing-check: complete except
  `total_tokens`).
- Re-read after the merge: `merge_allowed: true`, 0 unresolved threads; `build (25)`, `build (27)`, `sonar-build`, `conclusion` and
  CodeRabbit pass. The gate counts 0 review-body findings against the run's 7 (known parser gap). Sonar's open count is
  **not re-verified**; the run reports 0. By the run's report CodeRabbit reviewed the final head.
- Plan profile: `consolidating`.

## Fidelity

`F/` = `git-forms/src/main/java/.../forms/`, `T/` its tests; at `a6a79fed`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | A call writes only its own files | yes | GDR-FORMS-22, `F/OwnFiles.java:55-128`; `T/OwnFilesTest.java`, `T/DocumentTransitionsFinalizeRetryTest.java` |
| 2 | JSON Pointer for `field` and `met-by` | yes | `F/DataField.java`; `T/DeadlineRulesTest.java`, `DueNotificationsTest#reportsAFieldInsideAPart` |
| 3 | Documentation | yes | requirements, design, guides, ADR 0016, concept |
| 4 | Formats on lists, false detail, current view | yes | `F/LinkFields.java`, `F/DocumentIndex.java`; `T/CatalogFieldCheckTest.java`, `T/DocumentSearchTest.java` |
| 5 | An undecodable earlier version | yes | `F/Deadlines.java`; `T/DocumentSearchTest.java#undecodableEarlierVersion` |

## Three-layer analysis

One read-only leaf (level 3). By reading: no build, no test run. The orchestrator re-read m1 at its lines; the rest is the leaf's
reading. Layer 1 and 2: sound. Layer 3: no blocker, no major.

- **m1 minor, one read of the inbox still asks for staleness too late:** `Inbox.markDone` reads the view (`Inbox.java:346`) and asks
  `isStale()` afterwards (:356, :363). A refresh in between can give `OK` with a message another instance has erased, or
  `NOT_FOUND` for one that has just arrived. Older than this plan; the run's report says `Inbox` is fixed, which holds for the other calls.
- Infos: `attach` checks the draft before the upload, so the documented window covers the whole upload; a list of lists with a link
  format is accepted and its inner values are not checked (as with `gdr-tag`); a draft started from a newer `main` than its branch is
  refused until it is discarded (documented); `DueNotifications` takes two views, and a document that left and re-entered its state
  between them is dated from the older one; the Javadoc of `StoreIndex.view` still leads a finder's author to the wrong order.

## Conformance

No broad catch or throw, reads through `RepositoryReader`, no dependency, no `.github` change, no test reads a document, details name no
path.

## Run report leads

Confirmed: all five deliverables, the merge with #229 in `CloneReader`, the documented limit of `attach`, `detach` and `intermediate-save`.
Partly refuted: "`Inbox` had the same defect and is fixed too" (m1). Not checked: the red runs, test counts, coverage.

## Routing (consolidating)

- m1 and the infos stay here; m1 goes with the first later plan that changes `Inbox` for the medium findings of the quality report.
- Residue of the run, kept for the same time: one shared "view with its currency" in `StoreIndex`, a list of changed paths in
  `SaveStep.Attempt`, a draft write with a precondition.
- Closed by this landing: landings/PLAN-20.md M1, M3 and m1, landings/PLAN-10.md m6, landings/PLAN-29.md m1 and m2.

## Metrics

Tokens unknown. 43 files, +1982 / −358.
