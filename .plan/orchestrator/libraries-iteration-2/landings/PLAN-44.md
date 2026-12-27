# Landing analysis: PLAN-44, an unreadable person entry is not "no entry"

epic: libraries-iteration-2
workstream: WS-08
pr: #266

- Pull request: #266, merged through the merge queue as `1910dc2e` on 2026-12-27 01:07 UTC (parent `f138d698`, head `fc850ae4`, 24 files,
  +1834 / −180, one PR).
- Run: `/land-spec`, runbook lane `rb-44-unreadable-person-entry`, Opus 5.6, effort not named, plugin 0.1.2338 (lane 0.1.2344, at the end
  0.1.2346). Landing message `rb-44-unreadable-person-entry-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: `review-gate` allows the merge (0 threads, 0 body findings); on the merge commit `build (25)`, `build (27)`,
  `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard pass. The lane's Sonar `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`D/` = `git-directory/src/main/java/de/cuioss/git/document/directory/`; at `1910dc2e`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | An unreadable person entry is not "no entry" (DIR-A-1) | shipped-as-specified; a file that does not tell whose it is blocks nobody, by the owner's answer | `D/GitPersonDirectory.java:1582`, `:1596`, `:1758`, `:3333`, `D/SubjectHashText.java`; `UnreadablePersonEntryTest` |
| 2 | The YAML reader of `git-directory` (FORMS-B-1, NEW-FORMS-B-1) | shipped; linear up to the 1 MiB limit of a file, by the owner's answer | `D/DirectoryYaml.java:121`, `:155`; `DirectoryYamlTest` |
| 3 | Three points PLAN-41 left | shipped-as-specified | `D/PersonSave.java:231`, `:1038`; `ErasureTest`, `UnreadableErasuresTest` |
| 4 | Documents | shipped, with the minors below | requirements, design, guides, log messages, concept, `AGENTS.md`, the `*Fixed:*` line |

Every touched file is explained. `git-directory/pom.xml` gives its tests compiler arguments; no dependency was added.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only; no write reported. Verdict: **layer 1 sound;
layer 2 implemented; layer 3 no blocker, no major.** The orchestrator read `SubjectHashText` itself and re-read the minors at their lines.

### Layer 1 — Specified

- The premises held. The hypothesis is settled for the form the module writes: the subject hash can be read for every rule an entry can
  break, not above 1 MiB and not where the line of the hash itself is damaged.
- "3,000,000 letters" contradicted the limit of 1 MiB; the owner chose the test up to the limit.

### Layer 2 — Implemented

- Every Done-when a reading can settle is met by a test that can fail; the order of a single administrator worked before and has its test.

### Layer 3 — Correct

- One broken file blocks its own person only. A repair takes effect with the next commit.
- No detail, log line or commit message carries a name, a hash or a value; `GIT_DIRECTORY-104` is logged once per blob and instance.
- The other modules cope with `UNAVAILABLE` for such an entry: messaging reports it for that recipient, a save is refused only when it
  newly enters that person.

## Minors

- m1 The search for the hash copies the rest of a line for every `&` or `!` in it (`D/SubjectHashText.java:187-193`): a file of nearly
  1 MiB with one such line takes about 5×10^11 copied bytes, computed and not run, inside a refresh. Needs a push. PLAN-47.
- m2 Initials: while an entry does not read its initials count as free (`D/PersonIndex.java:263`), so a repair can leave two holders.
  `git-directory/doc/design.adoc:1864` says that only a hand-written file can hold a duplicate. PLAN-47, text.
- m3 A hash that stands in the file in another form (no blank after the colon, on the next line, UTF-16, behind another key) is not found:
  logged as 104, the person can create a second entry. The documents say "cannot be told"; the `*Fixed:*` line of DIR-A-1 does not say that
  this case is left. PLAN-47, text.
- m4 "No write is authored under a pseudonym that names no entry" stands without its bound in ADR 0006, `git-store/doc/design.adoc:2292` and
  the Javadoc of `PersonDirectory.pseudonym`. PLAN-46, text.
- Record only: the Javadoc of message 104 leaves out cases; a link or a directory at the path of an entry counts as no entry (a disclosed gap).

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Two questions asked.
- Reviews: a fresh review agent (11 findings), CodeRabbit (3 threads; two of the first fixes were incomplete and its answers said so).
  Commits after `2b5f3af2` had no full review.
- **Unstable test:** `CatalogEntryTagsTest#shouldRefuseInvalidTag`, "malformed: a mapping", looks for the absence of `gip`, which the
  generated name of the repository can contain; it failed `sonar-build` once. PLAN-47.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-43 and PLAN-45. No collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-44: `shipped`, `pr` = `#266`, `landing` = `landings/PLAN-44.md`; message archived; row and spec archived.
- DIR-A-1 is marked: no high finding of the report is open.

## Follow-Ups

- PLAN-47: m1, m2, m3, the unstable test. PLAN-46: m4.
