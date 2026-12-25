# Landing analysis: PLAN-10, messaging inbox

- Pull request: #226, merged through the merge queue as `7f004e68` on 2026-12-24 15:15 UTC (head `9c59b5c6`, 83 files,
  +7696 / −344, one PR).
- Run: `/land-spec`, Opus 5.6. Landing message `rb-10-messaging-inbox-001` (landing-check: complete except `total_tokens`;
  effort sent as `not-named`, by the report set to high in the session).
- Re-read after the merge: `merge_allowed: true`, 0 unresolved threads; `build (25)`, `build (27)`, `sonar-build` and
  `conclusion` pass. The gate counts 0 review-body findings against the run's 7 (known parser gap). Sonar's open count is
  **not re-verified**; the run reports 0.
- By the run's report CodeRabbit reviewed `575aaeb8` only; `33682a19`, which changes behaviour in `git-store` and the inbox,
  nobody reviewed but the reading below. Sourcery refused the size.
- Plan profile: `consolidating`.

## Fidelity

`I/` = `git-messaging-inbox/src/main/java/.../inbox/`, `S/` = `git-store/src/main/java/.../store/`; lines at `7f004e68`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | Module skeleton | yes | `git-messaging-inbox/pom.xml`; the channel is passed as an instance, not through `ServiceLoader` |
| 2 | Inbox store and life cycle | yes | `I/Inbox.java:240-601`, `S/DocumentCollection.java` (`PER_KEY`, GDR-STORE-29); `PerKeyCollectionTest`, `InboxRemovalTest` |
| 3 | Workflow tasks and due notifications | yes | `I/WorkflowTasks.java`, `I/DueNotifications.java`; `DueNotificationsTest` |
| 4 | Documentation | yes | GDR-INBOX-1 to -8 each with design and test |
| 5 | Index retry | yes | `S/StoreIndex.java:698-775, 872-1080`; the four statements of the spec agree with the code |

## Three-layer analysis

One read-only leaf (level 3; one landing, one leaf). By reading: no build, no test run. The orchestrator re-read m1 to m6 at
their lines; the infos and the "no defect" answers (no lost or returning message, no deadlock, no gap between due windows) are
the leaf's reading. Layers 1 and 2: sound, everything traces to code and tests. Layer 3: no blocker, no major, six minors.

- **m1, false statements since `PER_KEY`:** a missing target branch starts at `main`. For a per-key collection it starts empty.
  `S/StoreWriter.java:222, :251, :264`, `S/Binaries.java:94, :128`, `S/ExplicitSave.java:68-69`, `git-store/doc/design.adoc:343,
  :419`.
- **m2, false statement:** "a detail never names a pseudonym" (`S/SaveAttempt.java:56`, `S/ExplicitSave.java:187`,
  `design.adoc:847`). A save onto a held inbox answers `refs/heads/inbox/<pseudonym>: held before …`, as GDR-STORE-29 allows.
- **m3:** `doc/resources/diagrams/store-reference-layout.svg` shows no per-key branch.
- **m4:** `doc/concepts/git-as-document-persistence.adoc:186` says seven modules; there are eight.
- **m5:** ADR-0012:58 says a rotation leaves one new commit; the amendment at :49 and the table at :72 say one root commit per
  kept branch.
- **m6, code, older than this plan (#81):** `git-forms` `Deadlines.entered` (:203-228, `holdsState` :248) ends every search with a
  due criterion over a kind as `MALFORMED` for one version of the current state it cannot read, also after a repair, until the
  document leaves the state. It takes a write outside the library. The inbox's own history passes such a version over.
- Infos: `markDone` and `expire` on a held inbox answer the store's detail, not the documented one; a role is answered for its
  own team, not for teams below, undocumented; one file above 16 MiB makes the inbox search `UNAVAILABLE` for everyone;
  `carryOpen` skips an inbox that already has a branch, documented; a hand-written file with a lone surrogate may make
  `markDone` throw (not shown by reading); no inbox test covers a numbered kind.

## Conformance

No broad catch or throw, reads through `RepositoryReader`, every search a `find`, no dependency beyond the module's edges, no
`.github` change, no test reads a document, commit messages fixed.

## Run report leads

Confirmed: all deliverables, the residue. Partly: "a held inbox is `REFUSED`" (`find` and `markDone` of a done message answer
`OK`). Not checked: coverage, Sonar and review history.

## Routing (consolidating)

- PLAN-30 deliverable 5: m6 and the statements m1 to m5.
- PLAN-24, re-grounding: a stored message holds a document link, `PER_KEY`, the new requirement numbers.
- PLAN-29 runs; it has to merge `main` (`AGENTS.md`, the inbox tests). Its pull request already touches `DocumentHistoryTest`.
- Stay here: the infos. The two runbook hints of the run (stale or held answers as a review question; Sonar S1130 and S6878)
  are for a later change of `/land-spec`.
- Closed by this landing: the Open Defect of the index retry (PLAN-28 F1, F2, F3, F5, F6); the inbound points of PLAN-08.

## Metrics

Tokens unknown. 83 files, +7696 / −344.
