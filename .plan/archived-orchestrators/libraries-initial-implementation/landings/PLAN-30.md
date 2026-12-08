# Landing Analysis: PLAN-30 — documentation structure: requirements on top, design in the module, references updated and checked

epic: libraries-initial-implementation
workstream: WS-06
pr: #104 (https://github.com/cuioss/git-document-repository/pull/104), merged through the merge queue as `bd259b2720b877a68159169234be1c8aee33cc68`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-04 from the landing message `plan-30-docs-restructure-084` and its correction `-085`, corroborated against git, the CI abstraction, the merged code and the PR body (the plan's own record of the owner's answers). The message is a lead, not a fact.

## Addendum, 2026-12-04: the reference check is gone

After this report the owner removed every unit test that verified a document (PR #105, `f1e4e9f`; inbox finding `plan-30-docs-restructure-086`) and forbade re-introducing any. Deliverable 4 of the spec, its Done-when line and the standing constraint that named the check no longer describe the target state; the check's follow-ups, the findings L3-2 and L3-3 below and the lesson clusters that propose hardening it are void; `LOST_RACE_MESSAGES` is package-private again. L3-1 (no test of a tag above 16 MiB, a code test) stays. The orchestrator staged that check, and that was a mistake (`epic.md` Decisions, standing rule of 2026-12-04).

## Deliverable Fidelity vs Spec

The spec staged five deliverables; the landing reports `deliverables_total=9`, `deliverables_done=9`, eight met and deliverable 4 (the split of the `git-store` document) with a residual (the correction message: not the reference check). The squash commit touches 98 files (7,469 insertions, 1,594 deletions). The five staged deliverables trace to the diff.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 the target layout | shipped, one name differs | `doc/requirements/<name>.adoc` (seven) and `<module>/doc/design.adoc` (six), a `README.adoc` in every module; the spec's Done-when names `doc/specification.adoc` as the module file, the landed name is `design.adoc` (decided in the run) |
| 2 the split and move | shipped-as-specified, with recorded owner changes | all 64 old `[#GDR-*]` anchors exist once; four new ids (GDR-GEN-5, GDR-DIR-8, GDR-STORE-20, GDR-STORE-21); no statement found lost by sampled diff; the rewordings of GDR-STORE-3 ("written in core by `InCoreWriter`") and GDR-STORE-7 (caller-driven expiry), the new bullets of GDR-STORE-6 and GDR-DIR-1 and the restated GDR-STORE-21 and GDR-DIR-8 are **the owner's answers recorded in the PR body** (Q8, Q9 and the "Requirement changes" section); the three open defects the owner would not reword (GDR-GEN-3 twice, GDR-STORE-19) are `NOTE:`s under their requirements (Q5, Q6, Q7) |
| 3 every reference | shipped-as-specified | no `doc/specification` or removed anchor name remains in tracked files outside `.plan`; the tests that read documents by path moved in the same commit; `DocumentationReferencesTest` of `git-core` reads every requirements document (the residual of deliverable 4: "no test of `git-core` reads a document of `git-store`" is read literally and the git-core check resolves anchors in higher modules' designs) |
| 4 the reference check | shipped, gaps recorded | six copies of about 720 lines, one per module; it fails on a missing README or `doc/`, a missing relative target, anchor or image, a cited id anchored zero or twice, a gap or duplicate in a prefix and the former folder name; 15 ways a broken reference passes are recorded in the PR (8 accepted, 7 CodeRabbit points deferred) |
| 5 index and state | shipped, text gaps recorded | `doc/README.adoc` rewritten with a "Moved documents" table; `AGENTS.md` states the CI Java versions as 21, 25 and 27 (the owner selected the fix on 2026-12-03) |

Added-unplanned, each with an owner's word recorded in the PR: a **behaviour fix in `SignatureVerification`** (an annotated tag no longer peels before the commit size is asked; the walk reader's stream threshold bounds loose and whole-packed commits, e5d9ecc and 4f9bb5b, "Fix the code now"), `JGitRepositoryOperations.LOST_RACE_MESSAGES` made **public and immutable** ("Make it public", for `git-store`'s own `LostRaceListingTest`), OpenRewrite reformatting and test modernisation, three `.plan/project-architecture` descriptors.

## Three-Layer Analysis

The landing was read on three layers by one read-only `execution-context-level-3` leaf on the `orchestrator.analyze` surface (resolved level `level-3`, source `plan.effort`; `--workflow plan-marshall:plan-orchestrator/standards/three-layer-analysis.md`).

- **Dispatch:** one read-only leaf per landing — reason: 98 changed files that move every requirement and design statement of six modules; the fidelity of the split and the new check can only be established by reading; one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (the Done-when file name, the "no source behaviour changes" premise); layer 2 findings (no lost statement; the leaf's two major findings, the rewording of GDR-STORE-3 and -7, and its public-constant and CI-line findings are **withdrawn on the orchestrator's re-read of the PR body**, which records the owner's answers the leaf could not read); layer 3 findings (three minors) — **no blocker, no major after the re-read.**
- **Not shown by reading:** `verify` at the head, Asciidoctor rendering and generated ids, the Sonar head count (the lane's combined read was undecidable), the `ConcurrentWritersTest.tenWritersWithOwnClones` cleanup flake, `.plan` descriptors, long design prose line by line (`git-core`, `git-testing`, `git-forms`, `git-timestamp` read through their requirement files and diffs).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | 64 anchored requirement sections in seven documents at `0b651ca` | checked | confirms | per file GEN/NFR 8, CORE 15, DIR 7, FORMS 9, STORE 19, TEST 4, TSA 2 |
| L1-2 | The Done-when asks `<module>/doc/specification.adoc` | checked | refutes | the layout was left to be confirmed by deliverable 1; the landed name is `doc/design.adoc`, so the condition is literally unmet |
| L1-3 | "No source behaviour changes" holds for this restructure | checked | refutes | turning "bounded reads" into the requirement GDR-STORE-21 and moving the lost-race check led to the two main-source changes above, both approved in the run |

### Layer 2 — Implemented

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L2-1 | No requirement statement was lost; ids 64 to 68 | checked | confirms | sampled diffs of all seven; GEN-1 to GEN-4 prose, NFR test sentences and defaults sit in design documents (some normative-sounding text, the CUI LogRecord ranges and the duration cap, is design only now) |
| L2-2 | Changed normative text beyond the moves | checked | confirms (owner-approved) | GDR-STORE-3 bullet 1 and outcome list (5 to 11), STORE-6 bullet 2 and the new protection bullet, STORE-7 bullet 1, STORE-10, CORE-3, CORE-1 `NOTE:`, DIR-1 and DIR-8 (re-read: `git-store.adoc` 36-38, 95-98; the PR body names each with the owner's answer) |
| L2-3 | The "text wrong, code right" corrections of the spec's claims | checked | confirms | all found made (general introduction, JGit 7.8.1, EasyMock row, Java 27 in design, 16 MiB, STORE-2, -3, -6, -10, -14, -15 and introduction, CORE-1 and -3, forms preamble and FORMS-5, `git-testing` consumers, `TSA_NAME_MISMATCH`, the confirmation-interval row, the stage-check sentence at `git-forms/doc/design.adoc` 978-979); `pom.xml` 42 still names JGit 7.8.0 (PLAN-33) |
| L2-4 | Old anchors and addresses | checked | refutes, accepted | every `[#GDR-*]` anchor resolves in `doc/requirements`; removed with no alias: `#store-configuration`, `#blob-bound`, `#wiring`, `#test-approach`, `#_specification`; some headings exist only in design documents; all `doc/specification` URLs break and the moved table maps documents, not anchors (a consumer note for Audit-Notary; the PR body carries the old-to-new table) |
| L2-5 | `git-store` design and the STORE-19 open defect | checked | refutes | the design introduction (26) calls the person directory interface implemented and § GDR-STORE-19 (1335-1348) does not mention the defect the requirement's `NOTE:` records (PLAN-34) |
| L2-6 | GDR-STORE-21 is stated as an unqualified must | checked | refutes, recorded | met in part (delta commit, delta base, larger base behind a small delta blob, the last untested), recorded in design, general and the index but with no `NOTE:` under the requirement (PLAN-33) |

### Layer 3 — Correct

| Finding | Severity | File:line | Claim |
|---------|----------|-----------|-------|
| L3-1 | minor | `git-store/doc/design.adoc` 1050, `SignatureVerification` 196 | the design says a tag larger than the blob bound ends the verification `FAILED` and no test of the oversized suite feeds a tag object over 16 MiB; the "never raise a lower threshold" `Math.min` is pinned by no test |
| L3-2 | minor | `DocumentationReferencesTest` 75, 143, 151 | the former-folder rule is the literal `doc/specification` over module `README`, `doc`, `src` and the top-level documents only; a `pom.xml`, `.claude` or `.github` file or a Java comment naming `specification/git-store.adoc` passes (head is clean outside `.plan`); silent passes also for directory targets, `include::`, Markdown fragments, everything after an unterminated block delimiter and `GDR` ids cited only in documents or `pom.xml` |
| L3-3 | minor | `git-core/doc/design.adoc` 1341-1342 | "each rule has a negative test on a fixture text, so removing a rule fails a test" overstates: the negative tests call helpers only, so dropping a prefix entry, the `AGENTS.md` root, the `src/main` root or a whole real `@Test` fails nothing (re-read) |
| info | info | `SignatureVerification` 263 (pre-existing) | an effective stream threshold below a tip commit's size ends `FAILED` although `read()` would accept it as a parent (needs a run) |
| info | info | `DocumentationReferencesTest` (six copies) | about 720 duplicated lines per module, stated as a trade-off; a correct link to a suffixed repeated-heading id is reported and not listed among the false reports |

Checked and clean by reading: the `SignatureVerification` change is correct against the local JGit 7.8.1 sources (`UnpackedObject.open`, `Pack.load`, `RevWalk.peel`) and its on-disk oversized tests fail when the threshold is removed; `LostRaceListingTest` fails on a missing, extra or doubled wording; no new dependency, `.github/project.yml` untouched, license headers present.

**Layer 3 verdict:** findings — 3 minors, 2 info, no major, no blocker; reported to the operator in the same turn (layer 3 becomes a staged plan only on the operator's word).

## Metrics and Anomalies

- `total_tokens=143962459`, `total_wall_seconds=140760` (39 hours), the largest run of the epic, 2.3 times PLAN-16; the retrospective's 13.5M figure for the same run is not reconciled with it; 1-init has no token figure and 7 of 41 finalize boundary rows are zero (plan-marshall 140, revision 2).
- Review: code review fired 10 times (8 loop-backs, 3 operator-granted rounds) and was closed by operator override with 8 findings accepted; the functional review was closed by override on the `SignatureVerification` change (raised five times as an unrequested change); 15 of 47 finalize Q-Gate findings were on the hand-written reference check; finalize took 73% of the tokens.
- Sources: 83 candidate lessons, mostly raw Q-Gate records sent unclassified.
- CI failed three times at `a5d52d3` on SonarCloud-side errors only; the verification-feedback dispatch was skipped and triaged inline; the change ledger holds one row naming a commit that does not exist (72bba1a).
- `landing-check` `complete: false`: missing `effort`, the three review numbers and `sonar_open_new_issues` (written `unknown`). **Review numbers re-read** on 2026-12-04 (`runbook_lane review-gate --pr-number 104`): `unresolved_review_threads` 0, `review_body_findings_total` 1 (CodeRabbit `additional-1`), handled 0, `merge_allowed: false` for `body_findings_undisposed`. Sonar: the lane's roundtrip at `a5d52d3` counted 0 new-code issues, the combined read after the merge was undecidable (`head_revision_unavailable`): recorded `unknown`, never 0.

## Routing and Merge Behavior

Merged through the merge queue as a squash. Required check green at the head after the fourth CI run. No `.github/project.yml` change, no release. It ran alone, as its spec required.

## Reconciliation Actions

- Queue row PLAN-30: `running` → `shipped`; `pr` 104, `landing` `landings/PLAN-30.md`, `plan_marshall_plan_id` `plan-30-docs-restructure`; row and spec archived.
- Lessons: 83 candidate lessons clustered by one read-only leaf into 22 clusters (`lessons-moved.md`): plan-marshall 5 new (175 to 179) and 10 recurrences amended (125, 129, 130, 131, 140, 155, 156, 164, 166, 170); 5 local lessons (`2026-12-04-10-001` to `-005`); 1 cluster discarded (two run-only records); 1 folded into the open item of the empty `skills_by_profile`.
- Staged plans re-grounded at `bd259b2`: PLAN-33 gains the left-for-later items above the modules and `doc/requirements/` in its surface; PLAN-34 now names the existing `README.adoc` files and `design.adoc`, re-checks the moved JGit citations per module and takes the module-level left-for-later items.
- `epic.md`: PLAN-30 SHIPPED; Open Defects added (landing incomplete; PLAN-30's recorded follow-ups); "Documentation currency" items updated with the owner's answers.
