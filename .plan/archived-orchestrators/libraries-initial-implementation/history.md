# History — libraries-initial-implementation

Settled narrative relocated verbatim out of `epic.md` (append-only).

## Open Defects closed — PLAN-07, PLAN-08, PLAN-09, PLAN-10, PLAN-11 and PLAN-23 leftovers (shipped by PLAN-22 and PLAN-14)

- PLAN-07 layer-3 defects in `git-store` (`landings/PLAN-07.md`, L3-1 to L3-5, all minor, with the layer-2 residue L2-1 to L2-3):
  `save.max-attempts` has no upper bound and `Integer.MAX_VALUE` makes `git-core`'s `ReferenceUpdater.swap` loop wrap (the PLAN-04
  `attempts` class; latent until PLAN-08's save uses the value), `StoreRepository.toString` keeps a token in a remote's path or
  query (GDR-NFR-3), a throwing candidate `id()` escapes `StoreProviders.select` as an exception, `StoreProviders.load` instantiates
  every `AnchorProvider` even when none is configured (and `GIT_STORE-1` logs ids against the Javadoc's own argument), the
  anchor-key equality is textual; the codec test uses a test-local codec, provider selection is tested on the class path only,
  and the domain-term list is copied into a fourth module. — routed on the operator's word (2026-11-20): L3-1 into PLAN-08 (deliverable 2, a
  bound for `save.max-attempts`, no new surface), L3-2 to L3-5 and L2-1 to L2-3 into PLAN-20 (new deliverable 7; moved to PLAN-22 deliverable 1 on 2026-11-22). L3-1 is closed:
  PLAN-08 shipped (PR #48) with the bound at 100, stated in `git-store.adoc`, refused as `MALFORMED` naming the key and tested at the
  bound, above it and at `Integer.MAX_VALUE`; the loop in `git-core` stays PLAN-20 deliverable 3 (c). The rest is open until PLAN-20 ships.
- PLAN-08 minor defects in `git-store` (`landings/PLAN-08.md`, L3-1 to L3-5 and L2-1 to L2-3): guard maps never pruned, a permanent
  rejection retried up to 100 times with no pause under the clone-wide locks, `NOT_FOUND` for a malformed `expectedBlobIds` value, a
  non-commit reference under `refs/drafts/` blocking all expiry, garbage collection protected in process only; the landing's false "no
  suppression" claim, an outcome-only ten-writers test, and the unenforced "declared twice" check. — routed to PLAN-20 (deliverable 8)
  on the operator's word (2026-11-21), moved to PLAN-22 deliverable 2 on 2026-11-22; open until PLAN-22 ships. The per-attempt save step
  the later plans need is not a defect of PLAN-08's spec: it was PLAN-09 deliverable 5, now shipped.
- PLAN-09 minor defects in `git-store` (`landings/PLAN-09.md`, L3-1 to L3-9, L3-11 and L2-1 to L2-5, L1-4): a complete release reported
  INCOMPLETE after a tag-push race, a local release tag left after a failed push of `main`, a gitlink entry that fails every release,
  an `Error` that escapes the five isolation points, executable and symlink modes dropped on save, an all-or-nothing index refresh, a
  save step that self-deadlocks through `expireDrafts`, a subscription race, a silent repair to an older state, the numbered release
  that copies instead of merging, a weak GDR-NFR-1 measurement and test gaps, the "pushed together" bullet of GDR-STORE-6 that
  `git-core` cannot meet, and stale document sentences. — routed to PLAN-22 (deliverable 3) on the operator's word (2026-11-22); open
  until PLAN-22 ships.
- PLAN-23 defects in `git-forms` (`landings/PLAN-23.md`; one major, five minor): `DataNode.asObject` and `asArray` build a pointer string per
  child by copying the parent pointer, so a small document with long keys at depth and a wide mapping at the bottom costs gigabytes of strings
  (an `OutOfMemoryError` under an `additionalProperties`-through-`$ref` schema; the size is not shown); `SchemaChecks.holdsRequired` recurses
  along a `properties` → `$ref` chain that neither the depth limit nor the in-place chain bound covers (a `StackOverflowError` from a hostile
  kind schema); data depth times the in-place chain per level can still overflow the stack; a hexadecimal integer of 831 to 1000 digits is
  read but cannot be encoded (the reader counts digits in the source radix, the encoder in decimal); a caller-built shared-subtree value is
  walked as a tree (a hang); two registry aliases for one repository pass the duplicate-collection check; and the hostile in-memory value ends in
  an `IllegalArgumentException`, not a result. — routed to PLAN-14 (deliverable 5) under the routing rule on 2026-11-24 (PLAN-13 is running, so its spec is frozen; PLAN-14 is the next
  staged plan on `git-forms/`); open until PLAN-14 ships.
- PLAN-10 defects in `git-store` (`landings/PLAN-10.md`; ten minor, no blocker or major, with the layer-2 test gap L2-1 and the layer-1 residue
  L1-1 to L1-3): `AllowedSigners.read` has no size or line bound and `from` calls `Path.of` outside a try (an `OutOfMemoryError`, an
  `InvalidPathException` instead of a result, GDR-GEN-3); `SignatureVerification` strips every `gpgsig` header but verifies only the first
  (object-id malleability) and takes the validity time from the committer time inside the signed payload (a back-dated commit of an expired key is
  valid; Git's own semantics, but no revocation), and its `RevWalk` keeps the whole history in memory; the `Z` suffix is accepted where OpenSSH 8.8 and 8.9
  refuse it and one non-Ed25519 line disables the whole file; two log records name the reference (the document id); `IdentityClaims` throws for
  a token-derived `acr` or `amr`; a third-party `SigningKeySource` that throws is not isolated; `VerifySignatures` labels any
  `IllegalArgumentException` as "not a repository". — routed to PLAN-22 (deliverable 4) on the operator's word (2026-11-24, with the findings of PLAN-11); open until PLAN-22 ships.
- PLAN-11 defects in `git-store` (`landings/PLAN-11.md`; one major, eleven minor, with the layer-2 residue L2-1 to L2-3 and the layer-1 residue
  L1-2 to L1-5): `AnchorVerification` never compares a checkpoint's parent with the previous checkpoint (a moved checkpoint tag, a duplicate
  subject or a rewritten branch between two checkpoints verifies clean; the "never moved" invariant of GDR-STORE-16 is undetected); an unreadable
  checkpoint is reported clean; the verifier ignores `anchor.releases=false`; its cost is checkpoints times listed references; remote-controlled
  blobs are read with `getBytes(Integer.MAX_VALUE)`; `AnchorEngine.dueCheck` loses the collected fetch updates on a `RuntimeException`; an
  `Instant.plus` overflow with a huge configured duration; the INFO proof record is written before publication; an empty proof is accepted; a
  previous proof is chained unverified; `AllowedSigners.fromAnchor` calls `Path.of` outside a try; `StoreClone.close` has no closed flag; three
  in-code Sonar suppressions; raw threads in `AnchorInterleavingTest`; the mirrored set is not tied to `git-core`'s prune scope. — routed to PLAN-22
  (deliverable 4) on the operator's word (2026-11-24); open until PLAN-22 ships.

## Open Defects closed — PLAN-20, PLAN-13, PLAN-22 and PLAN-14 routings (shipped by PLAN-24, PLAN-25 and PLAN-29)

- PLAN-20 defects in `git-core` and `git-testing` (`landings/PLAN-20.md`; one major, four minor, with the layer-2 residue L2-1 to L2-6): the strict
  `ObjectChecker` of `InCoreWriter.checkPaths` is applied to a `Delete`, so a Windows-invalid name already stored in a tree (pushed from Linux)
  can no longer be removed through `InCoreWriter` or `compareAndSwap` (major); the duplicate and case-fold check ignores the parent tree and refuses
  a legitimate file-to-directory edit; `canonical()` treats every `FileSystemException` as missing (a symlink loop or an unreadable directory
  resolves through the ancestor); `storedOrigin` refuses a `//server/share/repo.git` path; `isBranchName` refuses any `refs/` prefix beyond git;
  no test pins the `HEAD` refusal of decision D3(d), the `rollBack` wiring is unobserved, the `Integer.MAX_VALUE` overflow fix has no test that can
  fail (the Done-when clause and deliverable 3(c) contradict), the hermetic fixture has one user, `AGENTS.md` omits `READ_FILE_LIMIT_BYTES`.
  — routed to PLAN-24 (deliverables 1 and 2), the new container plan for `git-core` and `git-testing`, under the routing rule on 2026-11-24
  (no staged plan edits those modules); open until PLAN-24 ships.
  **Resolved by PLAN-24's landing (2026-12-01, PR #94, `landings/PLAN-24.md`)**: the `Delete` portability, the parent-tree check, `canonical`, the release of a reservation, the `HEAD` and one-component refusals, the rollback wiring, the https clone test, the hermetic fixture list, `READ_FILE_LIMIT_BYTES` in `AGENTS.md` and the lost-lease wordings are fixed with tests; `//server/share` and the `Integer.MAX_VALUE` note are records; 2(g) is partly met (the reader's size is bounded, its depth is not), 2(f) is a prose recipe.
- **PLAN-13's code defects, routed 2026-11-24 and 2026-11-25** (`landings/PLAN-13.md`): L3-1 (major: a `release` transition that fails after its save
  cannot be retried, `TRANSITION_REFUSED`), L3-3 (the fragment cost outside the operation budget), L3-4 (the save reads files the check refuses over
  16 MiB), L3-6 (a part at depth 129 throws instead of a result), L2-1 and L2-2 (the missing tests), and the info items (`isOutput` without a production
  caller, an unescaped path, the undocumented duplicate-transition-name refusal) are **PLAN-14 deliverable 7**; L3-2 (the pinned release on the
  tag-only recovery path returns an `OK` `Release` naming an earlier release) is **PLAN-25**; L3-5 (an `auth_time` in the future always passes) is kept
  by decision and recorded in `git-forms.adoc` by PLAN-14 d7. Each stays open until its plan ships.
- **PLAN-22's defects, routed 2026-11-25** (`landings/PLAN-22.md`): L3-1 and the store half of the recovery, L3-4 to L3-7, L3-9, L3-10, L2-2 and L2-3 are
  **PLAN-25**; L3-2 and L2-1 are **PLAN-14 deliverable 7(h)**; L3-3 and the `git-core` half of L3-4 are **PLAN-24 deliverable 3**; L3-8 (the Javadoc memory
  claim) is **PLAN-25 deliverable 2(e)**; L3-11 to L3-13 are recorded and not routed (a documented scheduled-runner rule, a cost that predates the plan, a CI
  main class). Each stays open until its plan ships.
- **PLAN-14 shipped; the defects recorded as "PLAN-14 deliverable N" are closed by PR #81** (2026-11-27, `landings/PLAN-14.md`): the PLAN-23 leftovers (d5), the
  PLAN-13 and PLAN-22 findings including the resume of a failed release and the `branchMovedOn` mapping (d7), the Audit Notary step-up switch (d6). The landing's layer-2
  reading traces each to code and a test that can fail, with the gaps below as residue; an item whose test is weaker than its wording (L2-3 to L2-7) is not closed in
  substance.
- **PLAN-14's layer-3 defects, STAGED as PLAN-29 on the operator's word (2026-11-28)** (`landings/PLAN-14.md`; PLAN-29 is held back and runs after PLAN-28; none fixed; L3-6 is superseded by PLAN-28): **L3-1 (major)** a failed release after a
  narrative-only revision is never released, because `TransitionContext.unreleasedTip` compares only the document file with the release tags; **L3-2 (major)** a numbered
  entry whose first transition is a release loses its allocated key when the release fails (`TransitionSave` 124-127, 152-161), so a retry is refused or takes a second
  number; minors L3-4 (Period at an extreme instant dropped), L3-5 (one undecodable document blocks `due()`), L3-6 (enabled `StepUpPolicy` with empty `amr` and `acr`),
  L3-7 (the `from` guard weakened on resume), L3-8 (alias identity by remote string), L3-9 (fetch before the step-up check on resume); not shown by reading: L3-3, L3-10 to
  L3-12. The layer-2 test gaps are L2-1 to L2-7 and the unexplained files L2-8. Routed on the operator's word "stage plan-14 defects" (2026-11-28) into the new `git-forms`
  container plan **PLAN-29** (four deliverables: the two majors, the five minors, the four points reading could not settle, the test gaps and the GDR-FORMS-6 wording), not
  into PLAN-27, whose fold was declined once; PLAN-29 runs before PLAN-27.
  **Resolved by PLAN-29's landing (2026-12-01, PR #92, `landings/PLAN-29.md`)**: L3-1, L3-2, L3-4, L3-7 to L3-9 fixed with tests, L3-5 decided and documented (the whole listing ends), L3-3, L3-11 and L3-12 settled by a
  measurement or a test, L2-1 to L2-7 and the GDR-FORMS-6 wording closed (two of the new tests are weak, see the PLAN-29 entry below). L3-6 went with `StepUpPolicy` (PLAN-28). **Still open from this entry:** L3-10 (see below).

## Open Defects settled — incomplete landing records of PLAN-01 to PLAN-34

- Incomplete landings (PLAN-11 `plan-11-store-anchoring-signed-012.md` and PLAN-20 `plan-20-leftover-fixes-2-021.md`: both miss `effort` and the three review
  numbers (`unknown`: no finalize step records them); PLAN-11's `review-gate` re-read is undecidable (CodeRabbit "Minor comments: 1") and its Sonar read is
  undecidable (`head_revision_unavailable`, analysis revision `4db53c7`); PLAN-20's `review-gate` re-read is decidable (0 unresolved threads, 13 review-body
  findings, `handled: 0`, the handled count not re-verified: the progress file is gone) and its Sonar read is undecidable (analysis revision `5baca51`), so
  the `sonar_open_new_issues=0` of both is not re-verified; PLAN-10 `plan-10-store-signing-trailers-verify-015.md`: misses `effort` and the three review numbers (all `unknown`: no finalize step
  records them); its `review-gate` re-read is undecidable (CodeRabbit "Minor comments: 20") and the Sonar `0` is not re-verified; PLAN-01 `git-testing-fixtures-017.md`, PLAN-02 `git-core-import-013.md`, PLAN-18
  `plan-18-leftover-fixes-016.md`, PLAN-03 `plan-03-git-worktrees-import-020.md`, PLAN-19
  `plan-19-git-worktrees-hardening-018.md`, PLAN-04 `git-core-incore-write-cas-017.md`, PLAN-05
  `plan-05-git-core-merge-read-notes-013.md`, PLAN-06 `implement-plan-06-build-guards-014.md`, PLAN-07
  `plan-07-store-module-registry-spi-011.md`, PLAN-21 `plan-21-merge-worktrees-into-core-008.md`, PLAN-08 `plan-08-store-drafts-save-025.md`, PLAN-12 `plan-12-forms-kinds-schema-layout-004.md`, PLAN-23 `plan-23-forms-hardening-015.md`): `inbox landing-check` reports
  `complete: false`. PLAN-23 misses `effort` and the three review numbers (`unknown`); its `review-gate` re-read was decidable (0 unresolved
  threads, 1 review-body finding, `handled: 0`) and its Sonar read is undecidable (`head_revision_unavailable`, analysis revision `43dad67`),
  so `sonar_open_new_issues=0` is not re-verified. PLAN-12 misses the three review numbers and `sonar_open_new_issues` (all `unknown`: no finalize step records them; the
  lane names what it knows from the plan state: 0 open new-code issues on the merged head `a2792c7`); its `review-gate` re-read is
  undecidable (CodeRabbit's review-body section header) and the Sonar read is undecidable (`head_revision_unavailable`, analysis
  revision `a2792c7`), so nothing is re-verified. PLAN-09 was complete (the first). PLAN-08 misses `effort` only (the review and Sonar numbers were supplied: 0 unresolved threads, 2 body findings, 2
  handled, 0 open Sonar issues); its `review-gate` re-read is undecidable (the CodeRabbit "Minor comments: 10" section) and the Sonar
  read is undecidable (`head_revision_unavailable`, analysis revision `457160b2`), so none of the four is re-verified, and the lane's
  body-finding total (2) does not match the 11 findings its own lesson counts in the one review body (a difference of definition). PLAN-21 misses `effort` and the three review numbers (all `unknown`; `cleanup_owed=false` and
  `sonar_open_new_issues=0` were supplied); its `review-gate` re-read shows 0 unresolved threads and 1 review-body finding with no
  disposition (the lane's own account says four findings, three CodeRabbit and one Sourcery, were all handled; the handled count is not
  re-verified), and the Sonar read is undecidable (`head_revision_unavailable` on a merged PR), so `sonar_open_new_issues=0` is not
  re-verified either. PLAN-07 misses `cleanup_owed`, the three review numbers and `sonar_open_new_issues` (all `unknown`: no finalize
  step records them; `sonar-roundtrip` records `new_code_issue_count=0` under its own name); nothing was re-read. PLAN-06 misses the three review numbers; its `review-gate` re-read is decidable (0 unresolved threads, 3
  review-body findings, `handled: 0`) and the Sonar gate reads OK. PLAN-05 misses the three review numbers and `sonar_open_new_issues` (`effort` is `medium`, self-reported); its
  `review-gate` re-read is undecidable (the CodeRabbit "Minor comments: 1" section), the Sonar gate reads OK, and
  `archive-plan` is `unknown` in its steps. PLAN-04 misses `effort` and the three review numbers; its `review-gate` re-read was decidable (0 unresolved
  threads, 5 review-body findings, `handled: 0`), the Sonar gate reads OK (new coverage 87.3 %), and the lane's own statement
  (five CodeRabbit threads replied to and resolved) agrees with the 0 unresolved threads. PLAN-19 misses `effort` and the three review numbers; its `review-gate` re-read was decidable (0
  unresolved threads, 2 review-body findings, `handled: 0`, `body_findings_undisposed`), the Sonar gate reads OK and the
  hotspot read is empty. PLAN-01 misses
  `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled`, `sonar_open_new_issues`;
  PLAN-02, PLAN-18 and PLAN-03 miss `effort` and the first three (all `unknown`: no finalize step records them); the PLAN-03
  `review-gate` read was undecidable too (CodeRabbit's "Minor comments: 7" section). Each landing was
  reconciled as far as it goes. The provider re-read gave PLAN-01 0 and 6, PLAN-18 0 unresolved threads and 12 body findings,
  and was undecidable for PLAN-02 (the review-body parser cannot read CodeRabbit's "Minor comments: 18" section); the handled
  count and the open Sonar count were not re-verified for any of them (the Sonar gate reads OK for PLAN-02 and PLAN-18). A
  manual paste from a plan may still surface a required fact the inbox did not carry. Recurring cause: a tooling gap, filed as a lesson.
- **PLAN-13's landing is incomplete** (`plan-13-forms-output-workflow-stepup-009`, drained 2026-11-25): `landing-check` reports `complete: false`, missing key
  `effort` (`effort=unknown`; the other required facts are present). The landing was drained and reconciled as far as it goes; a manual paste from
  that plan may still surface the effort. Its review-gate re-read is `undecidable` (the parser cannot read CodeRabbit's "Minor comments: 1"), a
  recurrence of the producer gap already filed to the plan-marshall inbox (`-075`), so the three review numbers are recorded as not re-verified.
- **PLAN-17's landing is incomplete** (`plan-17-timestamp-rfc3161-012`, drained 2026-11-25): `landing-check` reports `complete: false`, missing keys
  `review_body_findings_total` and `review_body_findings_handled` (both `unknown`: no finalize step records them, the producer gap already filed as
  `-075`). Reconciled as far as it goes; the review-gate re-read is `undecidable` (the parser cannot read CodeRabbit's "Minor comments: 16"), so the
  three review numbers are not re-verified.
- **PLAN-17 merged without the review the barrier counts** (2026-11-25): CodeRabbit (required) did not review `15afbb5` and `67b17d7` (quota ran out;
  operator's choice "Merge without it"); the barrier reported `review_complete_after_handling`, a plan-marshall defect filed as `-090`. The two
  commits are covered by this epic's three-layer reading of the merged module, which found no blocker; they are not covered by a bot review.
- **PLAN-22's landing is incomplete** (`plan-22-store-hardening-024`, drained 2026-11-25): `landing-check` reports `complete: false`, missing keys `effort`,
  `unresolved_review_threads`, `review_body_findings_total` and `review_body_findings_handled` (all `unknown`: the runtime stamp has no effort and no finalize step
  records the review numbers, the producer gap `-075`). Reconciled as far as it goes; the review-gate re-read is `undecidable` (CodeRabbit's "Minor comments: 1"),
  so the review numbers are not re-verified. PLAN-22 also merged with the final head `09b57182` never reviewed by CodeRabbit (it paused itself; plan-marshall
  defect `-107`) and with three S4449 suppressions in `StoreConfiguration` (289, 309, 344) that carry a reason and no `operator-selected` record (PLAN-25's
  Standing Constraints put them to the operator).
- **PLAN-14's landing is incomplete** (`plan-14-forms-deadlines-links-numbers-023`, drained 2026-11-27): `landing-check` reports `complete: false`, missing keys
  `effort`, `unresolved_review_threads`, `review_body_findings_total` and `review_body_findings_handled` (all `unknown`, the producer gap `-075`). Reconciled as far as
  it goes; the provider re-read gives 0 unresolved threads and 6 body findings, the handled number is not re-verified (see the landing report).
- **PLAN-25's landing**: complete (`landing-check`); the three review numbers were re-read: 0 threads (matches), 3 body findings against the landing's 2 (`undecidable`: every record predates the merge), handled not re-verified; the
  Sonar read of PR 90 is `undecidable` (`head_revision_unavailable`). Open question 2(h): whether the reusable build workflow can set `GIT_STORE_REQUIRE_CROSS_CHECKS` (the owner's `.github/`).
- **Incomplete landings PLAN-26 and PLAN-28** (2026-11-30): `landing-check` reports `complete: false`, PLAN-26 missing `unresolved_review_threads`, `review_body_findings_total` and `review_body_findings_handled` (`unknown`: no
  finalize step records them), PLAN-28 missing `effort` (the harness reported none). The three review numbers were re-read from the provider (PLAN-26: 0 threads, 17 body findings; PLAN-28: 0 threads, 3 findings against the
  landing's 2, `undecidable` since all three records predate the merge); the handled counts are not re-verified. The Sonar read on both merged PRs is `undecidable` (`head_revision_unavailable`).
- **PLAN-29's landing** (2026-12-01): `landing-check` reports `complete: false`, missing `effort`, `review_body_findings_total` and `review_body_findings_handled` (`unknown`: no finalize step records them). Re-read: 0 threads
  (matches), 8 body findings against `unknown`, handled not re-verified; the Sonar `0` was not re-read (undecidable on a merged pull request). The squash commit carries CodeRabbit's summary, the PR body quotes 2584 tests (2623
  ran) and a dropped architecture commit; the `create-pr` step record still says `#91`.
- **PLAN-24's landing** (2026-12-01): `landing-check` reports `complete: false`, missing `effort`, `unresolved_review_threads`, `review_body_findings_total` and `review_body_findings_handled` (`unknown`: no finalize step records them). Re-read: 0 threads, 1 body finding against `unknown`, handled not
  re-verified; the Sonar `0` read by the lane at `76f648a` was not re-read (undecidable on a merged pull request). The functional review was closed by an operator override (the `HermeticGitConfigurationExtension` pre-construct callback) and a `weakened_test`
  finding was accepted as a false positive; CodeRabbit's review was not renewed at the final head (account quota).
- **PLAN-15's landing message was incomplete** (2026-12-01, `plan-15-directory-catalogs-persons-011`): `landing-check` `complete: false`, missing `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled` (written `unknown`); the plan's token total is not a clean
  measurement (two invented accumulator samples). The landing was reconciled as far as it went; the review numbers were re-read from the provider (0 threads, 2 body findings, handled not re-verified).
- **PLAN-27's landing message was incomplete** (2026-12-01, `plan-27-forms-stages-020`): `landing-check` `complete: false`, missing `effort`, `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled` (written `unknown`; no finalize step records them). The landing was reconciled as far as it went; the review numbers were re-read from the provider (0 threads, 1 body finding, handled 0, `merge_allowed: false` for `body_findings_undisposed`: CodeRabbit `minor-1`). The plan's token figure differs between the landing (43,290,497) and the retrospective (7,153,661).
- **PLAN-16's landing message was incomplete** (2026-12-02, `plan-16-directory-login-lifecycle-011`): `landing-check` `complete: false`, missing `effort`, `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled` (written `unknown`); `deliverables_total=7` against five staged (the split is not shown by git); the plan's tokens (61,421,340) include one estimated sample (over-count about 71k). Reconciled as far as it went; the review numbers re-read from the provider: 0 threads, 2 body findings (CodeRabbit `minor-1`, `nitpick-1`), handled 0, `merge_allowed: false` for `body_findings_undisposed`.
- **PLAN-30's landing message was incomplete** (2026-12-04, `plan-30-docs-restructure-084`, corrected by `-085`): `landing-check` `complete: false`, missing `effort`, the three review numbers and `sonar_open_new_issues` (written `unknown`); re-read: 0 unresolved threads, 1 body finding (CodeRabbit `additional-1`) handled 0, `merge_allowed: false` for `body_findings_undisposed`; the combined Sonar read after the merge was undecidable and is `unknown`; the plan's token figures (143,962,459 and 13.5M) disagree.
- **PLAN-34's landing was incomplete** (2026-12-06, `plan-34-module-docs-031`): `landing-check` `complete: false`, missing `effort`, `unresolved_review_threads`, `review_body_findings_total` and `review_body_findings_handled` (no lifecycle step records them; re-read through `review-gate`: 0, 0, 0). The plan's own record also holds one execution-log row with invented figures (2263000 / 470 / 3200000), re-recorded but not removed, and the code-review step record shows `operator_override` at `df2978c` after a clean closing round. These are plan-marshall defects for the lessons routing, not for this repository. The plan-marshall configuration is stale (0.1.2210 against 0.1.2237): `/marshall-steward`.
- **PLAN-33's landing was incomplete** (2026-12-06, `docs-currency-023`): `landing-check` `complete: false`, missing `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled`, `sonar_open_new_issues` (no review-gate or sonar-gate step in that lifecycle run; re-read through `review-gate`: 0, 0, 0, `merge_allowed: true`). The lessons name plan-marshall defects for the routing, not for this repository: the functional-review rubric grades an operator-sanctioned scope extension as blocking, criteria evidenced only by later finalize steps cost three review rounds, the description-drift check flags verbatim quotes of the outline's Decisions, a foreground Bash call is backgrounded at about 180 seconds against the 600000 ms build rule of `CLAUDE.md`, an account-wide review-bot quota is treated as a per-PR window (a new PR number cannot reset it), advisory findings open at merge are lost with the worktree. *Routed 2026-12-06 on the operator's word:* forwarded to plan-marshall lessons-routing as `libraries-initial-implementation-193` to `-197` (stubs folded into their cluster heads) and `-199`, landed through plan-marshall PR 2111 (`cc012eb`) except `-199`; the unlanded corrections to the consumed `-164`/`-170` went as `-198`.

## Watches settled — PLAN-07 to PLAN-17 module surfaces, and the PLAN-06 0.1.0 sequencing question

- New-module surfaces are unresolved until the module exists (`git-store/`, `git-forms/`, `git-directory/`,
  `git-timestamp/` are reported in `corpus surfaces` `unresolved[]`). Once PLAN-07 / PLAN-12 / PLAN-15 / PLAN-17 land
  the directory, the same entries resolve and the gate sees the in-module overlaps by itself. — re-check
  `corpus surfaces` at each module-creating landing. PLAN-07 has landed: `git-store/` resolves from `a558afd` on.
- PLAN-06 is the last foundation plan and the 0.1.0 release follows it (an operator act through `/release`; a Maven Central release
  cannot be withdrawn). PLAN-20 changes the behaviour of public `git-core` and `git-worktrees` operations and adds guards. —
  question to the operator, open: release PLAN-20 before 0.1.0, or release 0.1.0 first and carry the fixes into the next version.
  PLAN-07 has landed: `git-store` is on `main` and in the reactor, so 0.1.0 would publish it unless the release is cut first or
  `git-store` is left out of the cut. PLAN-21 (the merge) has landed (PR #46), so the artifact `git-worktrees` no longer exists and the
  coordinates are settled before 0.1.0; PLAN-20 and the remaining `git-store` plans are what is still open against the cut. PLAN-08
  has landed (PR #48), so the cut would also publish the draft and save write path, with its public `FetchInput` record change in
  `git-core` (a canonical-constructor break, acceptable only because nothing is released yet); PLAN-09 has landed too (PR #52: release,
  index, listeners, the save step, and `TreeEdit.Mode` in `git-core`, and a test-scope JOL dependency), so the cut would publish those;
  PLAN-12 has landed too (PR #54) and PLAN-23 closed its two majors (PR #59): `git-forms` is on `main` and in the reactor, and its own
  analysis still carries one major (the pointer-string memory amplification) and five minors, unrouted; PLAN-10 has landed too (PR #58,
  `ad9e773`: every save and release commit is signed, the identity trailers, the verifier and its CI main class, no new dependency) with ten
  minors, now routed to PLAN-22; PLAN-11 has landed too (PR #66, `b30ec14`: the anchoring engine, checkpoints, proofs as notes, the provider `signed`
  and the verifier, with a public `AnchorProvider.obtain` signature change) with one major and eleven minors, routed to PLAN-22 deliverable 4; PLAN-20 has landed
  (PR #69, `f7eda4e`: `git-core` and worktrees hardening, `git-testing` fixtures, the fourth build guard, EasyMock at test scope in `git-core`) with one
  major of its own (a refused `Delete` of a Windows-invalid name) and four minors, unrouted; PLAN-22 (now four deliverables, emitted 2026-11-24) is what is
  still open against the cut, besides PLAN-13 (`git-forms`), PLAN-17 (`git-timestamp`) and the unrouted `git-forms` major of PLAN-23. The operator's #50 (2026-11-21) added the consumer
  propagation block to `.github/project.yml` (no version change).
<!-- condense-generation: 1 -->
# Epic: Initial implementation of the libraries

slug: libraries-initial-implementation

> Hand-written narrative for one epic under `.plan/orchestrator/libraries-initial-implementation/`. The
> layout and authority contract live in the central standard — see
> `persona-plan-orchestrator/standards/orchestration-model.md`. The ledger JSON files
> (`status.json`, the `queue/{PLAN-ID}.json` rows) and `resume_anchor.md` are the machine
> authority; any statement here that conflicts with them is stale prose.
>
> START HERE and the Ordered Queue are not in this file. They live in the generated,
> git-tracked `queue-view.md` next to it (see the Persist / Stop-Resume Contract in that
> standard). `queue-view.md` is never hand-edited. A merge conflict in it is never merged by
> hand: merge the source files, run
> `python3 .plan/execute-script.py plan-marshall:plan-orchestrator:orchestrator regenerate-view --slug libraries-initial-implementation`
> on the merged tree, and `git add` the result.

## Vision

Turn the documented design of `git-document-repository` (`doc/concepts/`, `doc/adr/`, `doc/specification/`) into
working code: first the JGit foundation (`git-core`, `git-worktrees`, `git-testing`), taken over from
`pm-provider-git` in `~/git/pm-mcp-core` and extended by the new requirements, then built and released as 0.1.0;
then the aspect modules of the document store in the order `doc/concepts/module-structure.adoc` § Order gives —
`git-store`, `git-forms`, `git-directory`, `git-timestamp`. It is too large for one plan because it spans seven
modules and roughly fifty requirements (`GDR-GEN`, `GDR-NFR`, `GDR-CORE`, `GDR-WT`, `GDR-TEST`, `GDR-STORE`,
`GDR-FORMS`, `GDR-TSA`, `GDR-DIR`). Done means every `GDR` requirement of the library specification is implemented and
tested, the reactor holds all seven modules with the layering guard of GDR-GEN-1 enforcing the dependency graph, and
the documentation's "scaffold / planned / not yet implemented" statements are replaced by the actual state.

Out of scope: `doc/app/` (CISOs-Friend), which gets its own orchestrator epic, and the switch-over of
`pm-provider-git` in `pm-mcp-core`, which is work in that repository.

## Queue annotations

- PLAN-01 — First plan. Launch only after the ledger PR (`chore/orchestrator-ledger-init`) is merged, so its
  worktree, branched from `main`, carries the specs.
- PLAN-03 / PLAN-04 — Started side by side (git-worktrees vs git-core). Since the surface correction of 2026-11-18 they
  share `AGENTS.md` and `doc/README.adoc` (two files), so the gate put the pair to the operator, who accepted it; the real
  collision is the "Current state" paragraph and the "Implemented are ..." sentence. PLAN-03 shipped (PR #30), PLAN-04
  shipped (PR #35, `c8feb0b`).
- PLAN-04 / PLAN-05 — Each carries a deliverable 5 folded from the landing analysis of PLAN-02 (PLAN-04: code-side
  hardening of the taken-over operations; PLAN-05: test and verification residuals). Five deliverables each, below the
  split guard; they proceed unsplit because every item edits the files the plan already edits.
- PLAN-19 — Hardening of `git-worktrees` from the landing analysis of PLAN-03 (staged 2026-11-18). Depends on PLAN-03 only;
  shares `doc/specification/general.adoc` (and `GitOutcome.java` if a new outcome is needed) with PLAN-04, accepted by the
  operator. Not a prerequisite of PLAN-06 or later plans. Shipped (PR #31, `e2aced9`): the diff shares only `general.adoc`
  with PLAN-04, `GitOutcome.java` was not touched (the refused branch name reuses `REFUSED_BY_POLICY`).
- PLAN-06 — Last foundation plan. Shipped (PR #39, `e43c7e9`, `landings/PLAN-06.md`): it ran alone after PLAN-05; the consumer check
  became an Enforcer execution inside `git-core` (the owner's decision) and `git-worktrees` ships no native-image metadata. After
  it: the operator runs `/release` for 0.1.0 (not a queue row, see Decisions), then the aspect modules start (PLAN-07 first).
- PLAN-07..PLAN-11 — Strictly sequential: all edit `git-store/`, which the surface reader cannot see until PLAN-07
  creates it. The same holds for PLAN-12..14 (`git-forms/`), PLAN-15..16 (`git-directory/`) and PLAN-17
  (`git-timestamp/`).
- PLAN-12 — Can start once PLAN-08 has landed, in parallel with PLAN-09..11 (multi-file overlap on `pom.xml`,
  `general.adoc`, `AGENTS.md` → the gate puts it to the operator). PLAN-08 has landed; on 2026-11-21 the operator confirmed
  PLAN-09 and PLAN-12 together and the overlap it names (`general.adoc`, `AGENTS.md`, `doc/README.adoc`; `pom.xml` is only in
  PLAN-12's surface, `git-store/pom.xml` lies inside PLAN-09's `git-store/`). PLAN-12 shipped (PR #54, `8d09629`, `landings/PLAN-12.md`): the
  `git-forms` module (53 paths, +8903/-41), the largest change of the epic, merged on top of PLAN-09 after an operator override of the
  review barrier (CodeRabbit paused before the last three commits, the optional reviewer refused the diff on size). The landing does not
  say whether the rebase onto PLAN-09's documents conflicted, so the pairing's collision outcome is not recorded. Its two major defects
  (no nesting-depth limit, an unbounded decimal exponent) and its minors went to PLAN-23.
- PLAN-23 — `git-forms` hardening (staged 2026-11-22 on the operator's word, WS-03): both majors of PLAN-12 first, then the minors
  and the missing tests. Shipped (PR #59, `bdbb5e4`, `landings/PLAN-23.md`, 29 paths, +2596/-317): the depth limit 128 and the number bounds
  (1000 digits, exponent 1000) in the reader and in `encode`, the kinds hardening, the once-per-schema validator preparation and a rewritten
  native-image test; it ran beside PLAN-10 (three-file overlap, the operator accepted two) and merged under an operator override of the review
  barrier (Sourcery refused on size, CodeRabbit participated). Its own analysis found one major (the JSON Pointer string amplification of
  `DataNode`, an `OutOfMemoryError` from one small document, mechanism confirmed, size not shown) and five minor defects; routing is the
  operator's decision and is pending. PLAN-13 depends on it (WS-03: PLAN-12, PLAN-23, PLAN-13) and now waits only for PLAN-10.
- PLAN-08 — Shipped (PR #48, `c1e02fc`, `landings/PLAN-08.md`): the write path of `git-store` (41 paths, +7661/-54): drafts, explicit save
  with lease, conflicts, `expectedBlobId`, draft expiry with garbage collection, the bound of `save.max-attempts` (100) and the
  `commit.email` setting. It ran alone after PLAN-21. The spec said five deliverables, the lane reported seven (the outline split them);
  fix tasks of two loop-backs edited `git-core` against the outline (`FetchInput.prune`, the public `MIRROR_FETCH_REF_SPECS`). The
  layer-3 minors went to PLAN-20 (deliverable 8); the missing per-attempt save step went to PLAN-09 (deliverable 5).
- PLAN-09 — Shipped (PR #52, `4a5eed5`, `landings/PLAN-09.md`): release with tag and repair, the in-memory index, post-commit listeners
  and the per-attempt save step (37 paths, +6357/-164), emitted and run beside PLAN-12. It gained its fifth deliverable (the save step,
  GDR-STORE-3 amended) from PLAN-08's analysis on 2026-11-21. The run added a test-scope dependency (JOL 0.17, owner-approved) and
  `TreeEdit.Mode` to `git-core` against the spec's read-only line (owner-approved after the fact, the second plan to cross it). The first
  landing of the epic that `landing-check` reports complete. Its minor defects went to PLAN-22.
- PLAN-22 — `git-store` hardening (staged 2026-11-22 on the operator's word): PLAN-20's former deliverables 7 (PLAN-07's leftovers) and
  8 (PLAN-08's), plus PLAN-09's 13 items. **Held back from `next` until the operator releases it**; queued after PLAN-11 and strictly
  sequential with PLAN-10 and PLAN-11 on `git-store/` (they edit `ExplicitSave` and `DocumentRelease` too). Later analyses fold further
  `git-store` leftovers into it.
- PLAN-10, PLAN-12, PLAN-13, PLAN-17 — Each opens with an owner decision on a third-party library; expect a question
  early in the plan's refine phase.
- PLAN-18 — Shipped (PR #28). It was the collection plan for the minor leftovers of PLAN-01; once started its spec is
  frozen, so the leftovers of later landings fold into the staged specs they touch (see Decisions) or into a Watch.
- PLAN-05 — Shipped (PR #37, `14269fe`, `landings/PLAN-05.md`). It ran alone after PLAN-04, so no rebase conflict in the state
  documents; its outline split the five spec deliverables into six after the operator redesigned two recommendations.
- PLAN-04 — Shipped (PR #35, `c8feb0b`, `landings/PLAN-04.md`). PLAN-04 landed after PLAN-19 and its rebase conflicted by hand
  in four documents (`doc/README.adoc`, `AGENTS.md`, `README.adoc`, `doc/specification/general.adoc`): the pairing gate had
  predicted two of them plus `general.adoc`; the root `README.adoc` was in neither spec's surface. Sibling plans keep editing the
  same state lists, so a plan that changes a module's state expects those hand merges.
- PLAN-07 — Shipped (PR #41, `9bdc5ba`, `landings/PLAN-07.md`), the first aspect-module plan: it created `git-store` (41 paths, +5091/-58).
  It ran alone, started on the operator's word after the caution that the modules are released together, so `git-store` is now on
  `main` and reaches the 0.1.0 release unless that is cut first or leaves it out. The operator merged #42 (the AGENTS.md merge
  authorisation) and #43 (a comment-only change in `StoreConfiguration.java`) after it. The spec said four deliverables, the lane
  reported six (the outline split them, fix tasks followed).
- PLAN-21 — Shipped (PR #46, `9e3cfb0`, `landings/PLAN-21.md`): `git-worktrees` is merged into `git-core` as the package
  `de.cuioss.git.document.core.worktrees` (33 paths, +660/-935), the reactor has three modules (`git-core`, `git-store`,
  `git-testing`). It ran alone after PLAN-07, emitted alone because it shared three files with PLAN-08. The owner decisions put at its
  outline differ from the spec's defaults: the requirement ids were renumbered (`GDR-WT-1..4` became `GDR-CORE-12..15`), the log ids
  became INFO 2-4 and WARN 102-104 (the worktrees refusal stays the separate record `WORKTREE_CAPABILITY_REFUSED`), and ADR-0004 was
  rewritten in place with no new ADR. The names `GDR-WT-n` and `GIT_WORKTREES` in older landing reports and decisions are superseded.
- PLAN-20 — Second collection plan (staged 2026-11-19 on the operator's word): the layer-3 defects of PLAN-19 and PLAN-04, the
  test gaps beside them and the `git-testing` leftovers of PLAN-18, in one plan. **Held back from `next` until the operator
  releases it**; later analyses fold further leftovers into it, in the same edit as its Expected Surface. PLAN-05, with
  which it shared four declared entries, has shipped; it now shares `AGENTS.md` and `general.adoc` with PLAN-06 and the later
  plans that edit them, so the gate puts the pair to the operator when both are launched together. PLAN-05's analysis folded
  `InCoreMerger`, `GitNotes`, `JGitRepositoryOperations.log`, the guarded batch and the EasyMock question into it; all ten
  PLAN-04 defects are still present at `14269fe`. PLAN-06's analysis added deliverable 6 (the build guards' residue) and the
  root `pom.xml`, `git-core/pom.xml`, the native-image directory and `README.adoc` to its surface; PLAN-20 now has six
  deliverables, at the split guard, and proceeds unsplit because the operator asked for one collection plan and each
  deliverable is independent (the operator may split it when releasing it). PLAN-07's analysis added deliverable 7 (`git-store`: a
  token in a remote's query, a throwing `id()`, eager anchor providers, the textual anchor-key check and three test residues) and the
  `git-store` entries to its surface; it now has seven deliverables and proceeds unsplit on the same ground. PLAN-21 has landed and PLAN-20
  was re-grounded in the same act (2026-11-20): its worktrees paths, the spec references (`git-core.adoc` § Working Trees), the Expected
  Surface and the Done-when base (`9e3cfb0`) moved into `git-core`, the five worktrees claims were re-stamped at `9e3cfb0`, deliverable 2
  gained item (e) (two documentation residues of PLAN-21's analysis) and item (g) of deliverable 7 collapsed (the fourth domain-term copy
  went with the module). It is still held back until the operator names it in a `next` round. PLAN-08 has landed (2026-11-21); its
  analysis added deliverable 8 (`git-store` write-path leftovers: unbounded guard maps, a permanent rejection retried up to the bound,
  `NOT_FOUND` for a malformed expected blob id, a non-commit draft reference blocking expiry, cross-process garbage collection, the
  false "no suppression" claim, a weak concurrency test, an unenforced "declared twice" check) and an observed claim; it now has eight
  deliverables and proceeds unsplit on the same ground, with a note that deliverable 8 touches `ExplicitSave` and `StoreWriter`, which
  PLAN-09 edits, so it is released after PLAN-09 or split. Its `git-store` claim stamps (26 to 30), displaced by one bullet since the
  PLAN-07 analysis, were re-stamped on the right claims at `c1e02fc`. On 2026-11-22 (PLAN-09's landing) deliverables 7 and 8 moved to the
  new PLAN-22 with their claims, and PLAN-20 has six deliverables again (at the split guard), with the flaky `publishLosesRace` as item (f)
  of deliverable 4 and no `git-store` entry left in its Expected Surface. **Shipped (2026-11-24, PR #69, `f7eda4e`, `landings/PLAN-20.md`):**
  49 files, +3663/-411, six deliverables traced; it ran beside PLAN-11 and PLAN-13 (the planned three-file overlap was two in the diff: the
  root `pom.xml` was not touched, only `git-core/pom.xml`) and was rebased onto PLAN-11 at `branch-cleanup` (content-clean, which cost a
  second finalize pass). Its own analysis found one major (`InCoreWriter.checkPaths` refuses a `Delete` of a Windows-invalid name that is
  already in a tree) and four minor defects.
- PLAN-11 — Shipped (PR #66, `b30ec14`, `landings/PLAN-11.md`, 37 files, +8591/-57): the anchoring engine, checkpoints, proofs as notes, the
  provider `signed` and the verifier; it ran beside PLAN-13 and PLAN-20 (the overlap realised is the state lists only). Its public
  `AnchorProvider.obtain` gained a `commitTime` parameter (PLAN-17 implements this SPI). Its analysis found one major (the verifier does not
  check the checkpoint chain) and eleven minor defects; routed to PLAN-22 deliverable 4 on the operator's word.
- PLAN-24 — `git-core` and `git-testing` hardening, the container plan of the epic for those modules (staged 2026-11-24 under the standing routing
  rule, WS-01): PLAN-20's one major and four minor defects and its test, fixture and document residue. **Held back from `next` until the operator
  releases it**; later `git-core` and `git-testing` leftovers fold into it until it is launched. It declares `AGENTS.md`, `general.adoc` and the
  `git-core` and `git-testing` directories, so the gate puts it to the operator against any plan in flight that declares them.
  **SHIPPED 2026-12-01 (PR #94, `8f939ca`, `landings/PLAN-24.md`)**: the `git-core` and `git-testing` leftovers of PLAN-20 and the lost-lease wordings landed; no `git-core` plan is staged now.
- PLAN-14 — gained deliverable 5 on 2026-11-24 (PLAN-23's `git-forms` leftovers: the pointer-string amplification of `DataNode`, the unbounded
  `holdsRequired` chain, the hexadecimal digit drift and the residue), five deliverables, below ten; it stays blocked on PLAN-13. It gained
  deliverable 6 the same day (the step-up switch `step-up.enabled` and single-factor `step-up.amr` values of GDR-FORMS-7, from the Audit Notary request
  `audit-notary-001`); six deliverables, below ten, and two concept documents join its Expected Surface (seven declared entries). It gained
  deliverable 7 on 2026-11-24 from the analysis of PLAN-13 (the resume of a failed release, on the operator's answer "resume", and the
  `git-forms` minors L3-3, L3-4, L3-6, L2-1, L2-2), seven deliverables, below ten, no new surface. **Shipped 2026-11-27 (PR #81, `0187cf3`,
  `landings/PLAN-14.md`)**: emitted and launched on the operator's word of 2026-11-27, 65 files (+5703/-422), all seven deliverables trace to code and tests; the
  one `git-store` change the spec ruled out (the accessor `StoreIndex.sourceEntries`) was lifted by the operator during review. Its analysis found two major
  layer-3 defects in the resume of a failed release, seven minors and eight test and file gaps; routing is in Decisions and Open Defects (awaiting the operator's word).
- PLAN-13 — Shipped (PR #64, `e38e079`, `landings/PLAN-13.md`): generated output, workflow and step-up per transition in `git-forms` (45 files,
  +7569/-53); four spec deliverables, six reported. The one change to `git-store` the spec ruled out (a pinned release, GDR-STORE-6) was approved by
  the operator during review. It merged under an operator-recorded authorization over a review gap (Sourcery refused on size). Its analysis found one
  major defect (a failed release cannot be retried through the transition API), five minor ones and the two spec/surface gaps; routing is in
  Decisions.
- PLAN-25 — **SHIPPED 2026-11-30, PR #90 (`2f6c4c6`)**, analysed in `landings/PLAN-25.md`: no blocker, no major; one minor layer-3 defect (`branchMovedOn` of the recovery path is computed from the tip, not the pin), the pinned release kept
  as option A by the operator's decision at outline (no code change, locked in by tests and GDR-STORE-6). Historic text: `git-store` container plan (staged 2026-11-24 on the operator's answer, WS-02): the pinned release on the tag-only recovery path (L3-2
  of PLAN-13). **Held back from `next` until the operator releases it**; strictly sequential after PLAN-22 on `git-store/`; later `git-store`
  leftovers fold into it until it is launched. Re-grounded on 2026-11-25 at `c22700a` after PLAN-22 shipped: deliverable 1 is the pinned release on the
  tag-only recovery path (now carrying `branchMovedOn`), deliverable 2 the leftovers of PLAN-22's analysis; the former deliverable 2 (the unbounded read of a
  stored anchor proof, from PLAN-17's analysis) was refuted by PLAN-22 and dropped. Two deliverables, below ten.
- PLAN-17 — Shipped (PR #74, `729ca28`, `landings/PLAN-17.md`): the optional module `git-timestamp` with the `rfc3161` anchor provider (32 files),
  on an own bounded DER/CMS reader and writer, no dependency (the owner's decision of 2026-11-24); the reactor has four modules. The spec said four
  deliverables, the lane reported five. Merged with the open Sonar INFO java:S2143 (operator's choice) and without CodeRabbit's review of the
  last two commits (its quota ran out; operator's choice "Merge without it"). Its analysis found no blocker and no major code defect, one major
  test gap (the core verification rules have no test that can fail) and six minor defects; routing is in Decisions.
- PLAN-26 — `git-timestamp` container plan (staged 2026-11-25 under the routing rule, WS-05): the test gaps, the code defects and the TLS trust
  statement of PLAN-17's analysis, three deliverables. **SHIPPED 2026-11-30 (PR #88, `1c4d3e7`, `landings/PLAN-26.md`)**: four deliverables reported (the fourth is the shared `cui-http` 3.2
  client, by the owner's decision of 2026-11-30), 27 files, no `git-store` file touched; layer 3 found no blocker and no major, two minors (L3-1 `from` can throw, L3-2 a JDK-pinned test); the row is
  archived with its spec.
- PLAN-27 — `git-forms` stages within a document (staged 2026-11-25 on the operator's answer, WS-03), from the Audit Notary request
  `audit-notary-002`: five deliverables (the decision, the condition language, stages in the workflow, `complete` and `reopen`, the gate).
  **Held back from `next` until the operator releases it**; strictly sequential after PLAN-14 on `git-forms/`. At its outline the owner decides
  whether the library takes the full concept or the minimal excluded-parts alternative.
  **SHIPPED 2026-12-01 (PR #100, `4f139e7`, `landings/PLAN-27.md`)**: 37 files, +5022/-208; the full stages concept, one new outcome `STAGES_OPEN`, the condition language shared by deadlines and stages, `complete` and `reopen`, the gate; layer 3 found 4 minors and no blocker or major (Open Defects). It ran beside PLAN-15 and PLAN-16 on `AGENTS.md` and `module-structure.adoc` and was rebased once onto two upstream commits.
- PLAN-28 — identity seams (staged 2026-11-27 on the operator's word "stage and land", WS-02): an opaque `Attestation` recorded as signed trailers in `git-store`, the
  `IdentityVerifier` / `verifyIdentity` callback and the removal of `StepUpPolicy` in `git-forms`, the person key `authority` and `subject`, a new ADR amending ADR-0005 and ADR-0006,
  the documents, and the rename of `TrailHand` to `Audit-Notary`; four deliverables, below six. **SHIPPED 2026-11-30 (PR #86, `0681d36`, `landings/PLAN-28.md`)**: 83 files; layer 3 found no blocker and no major, six
minors (L3-1 a pre-marked attestation passes through `git-forms`, L3-2 the verifier runs before the attestation check, L3-3 the verifier runs after `fetch` on a resumed release, L3-4 the list copy is outside the isolating `try`,
L3-5 Unicode line and direction controls are not refused, L3-7 the `---` divider, pre-existing); the row is archived with its spec. Written while it was staged:
  PLAN-15, PLAN-16, PLAN-25 and PLAN-27 now name PLAN-28 in their Depends-on line and run after it (the shared documents and the `git-store/` and `git-forms/` trees are strictly
  sequential). It declares 17 surface entries (the two module trees, `doc/adr/`, three specifications, six concepts, `doc/README.adoc`, `AGENTS.md`); the gate puts it to the
  operator against any plan in flight that shares more than one of them. The three open points of the analysis were taken as recommended unless the operator says otherwise at the
  outline: the verifier receives the whole transition context (the request carries attestation, pseudonym, key and transition), the evidence trailer `Identity-Verification: performed`
  is in, and the optional `commit.required-trailers` is decided at the outline. Updated 2026-11-28 after the check against the local `Audit-Notary` checkout (`11169dc`): `Attestation` is an
  interface the application can implement, the `Transition` requirement stays readable, and the consumer's linked addresses stay stable (see the spec's claims).
- PLAN-29 — `git-forms` container plan for the findings of PLAN-14's landing (staged 2026-11-28 on the operator's word "stage plan-14 defects", WS-03): the two majors (the resume of a failed
  release after a narrative-only revision, the allocated key of a release-first numbered entry), the minors L3-4, L3-5, L3-7 to L3-9, the four points reading could not settle (L3-3, L3-10 to
  L3-12), the test gaps L2-1 to L2-7 and the GDR-FORMS-6 wording; four deliverables, below six. **Held back from `next` until the operator releases it**; runs after PLAN-28 and before
  PLAN-27 (PLAN-27's Depends-on names it); declares `git-forms/` and `git-forms.adoc` (and, as hypotheses, `general.adoc` and `AGENTS.md`). Later `git-forms` leftovers fold into it until it is launched.
  **SHIPPED 2026-12-01 (PR #92, `100cbde`, `landings/PLAN-29.md`)**: the two majors, the minors L3-4, L3-5, L3-7 to L3-9, the four points and the test gaps landed; PLAN-27 is unblocked.
- PLAN-17 — Emitted on 2026-11-24 beside PLAN-13 (PLAN-11 shipped, so its dependency is met); the operator accepted the 4 to 5 shared files with
  PLAN-13 (`AGENTS.md`, `doc/README.adoc`, `general.adoc`, `pom.xml`, `module-structure.adoc` against the live plan) and the two shared with
  PLAN-22 (`AGENTS.md`, `general.adoc`). Opens with the owner decision on the RFC 3161 library.
- PLAN-22 — Released and emitted on 2026-11-24 on the operator's word, after PLAN-10's and PLAN-11's `git-store` findings were folded into it as
  deliverable 4 (no new surface); it has four deliverables and proceeds unsplit. Shipped (PR #76, `c22700a`, `landings/PLAN-22.md`, 2026-11-25): the
  leftovers of PLAN-07 to PLAN-11 in `git-store`, widened by operator decisions into `git-core` (the lost-lease classification) and the public
  `git-store` API (`StoreWriter.open` with `collections`, `Release.branchMovedOn`, `SaveStep.Attempt.mode`, `IdentityClaims.of`); seven CodeRabbit rounds,
  the last head never reviewed by it (it paused itself). Its analysis found two layer-3 majors (the tag-only recovery ignores the pin, and `git-forms`
  ignores `branchMovedOn`), one more that is an accepted limit (the lease classification by exact text), ten minor ones and three layer-2 gaps. It
  refuted PLAN-25's former deliverable 2 (the unbounded note read is bounded now); routing is in Decisions.
- PLAN-15 — Shipped (PR #95, `3c953fb`, `landings/PLAN-15.md`, 40 files, +6945/-57): the new module `git-directory` (catalogs, the read side of the person directory `git`, resolution); it ran beside PLAN-27 (they share `AGENTS.md`, `module-structure.adoc` and `general.adoc`,
  accepted by the operator). The read side of the directory was delivered; `directory.confirmation-interval` is not read (it is PLAN-16's, folded there) and the write operations answer `REFUSED` naming PLAN-16. Five minor layer-3 defects are folded into PLAN-16 (its deliverable 5, on the operator's word). PLAN-16 follows (strictly sequential).
- PLAN-16 — Shipped (PR #102, `2036ac3`, `landings/PLAN-16.md`, 32 files, +8015/-400): the person life cycle of `git-directory` (first login, prefilled entries, confirmation, erasure) and the hardening of the PLAN-15 read side (its deliverable 5); it ran beside PLAN-27 on `AGENTS.md` and `module-structure.adoc` and lost no rebase. The staged requirement GDR-DIR-3 (outcomes through `StoreOutcome`) could not be met and was rewritten to the concrete class and `DirectoryOutcome`; deliverable 5e (the clone check of `attach`) is not met because `git-store` has no accessor. Layer 3 found 9 minors and no blocker or major (Open Defects).
- PLAN-30 — Shipped (PR #104, `bd259b2`, `landings/PLAN-30.md`, 98 files, +7469/-1594): requirements in `doc/requirements/`, each module's `doc/design.adoc` and a short `README.adoc`, four new ids (GDR-GEN-5, GDR-DIR-8, GDR-STORE-20, -21), a reference check per module, an approved behaviour fix in `SignatureVerification` and a public `LOST_RACE_MESSAGES`; no blocker, no major after the re-read. PLAN-33 and PLAN-34 are unblocked and re-grounded at `bd259b2`.
- PLAN-34 — Shipped (PR #109, `2f97ad1`, `landings/PLAN-34.md`, 37 files, +3483/-280): `README.adoc`, `doc/usage.adoc` and `doc/extending.adoc` for all six modules, design corrections, comment-only Java edits; no blocker, no major. Closed by the owner's selection, not on a clean review (functional review overridden, re-fires waived); the known gaps are listed in the PR body.
- PLAN-33 — Shipped (PR #111, `703fac7`, `landings/PLAN-33.md`, 34 files, +580/-355; the first PR #110 was closed by a review-bot account quota): eight concepts, six ADRs and the clients aligned with the code, the dependency and test text moved from requirements into the module designs, the four open defects `NOTE:`d, three guides added by the operator; no blocker, no major. Functional review closed by the operator. WS-06 has no live row left.
- PLAN-30, PLAN-33, PLAN-34 (PLAN-31 and PLAN-32 superseded) — **Documentation workstream WS-06** (staged 2026-12-01 on the operator's request; `workstreams/WS-06-documentation.md`): PLAN-30 restructures (requirements on top in `doc/requirements/`, the specification of each module in `<module>/doc/`, every reference, a reference check), PLAN-34
  (all six modules) writes the module READMEs, usage and extension guides, PLAN-33 corrects concepts and ADRs. PLAN-31 (`git-core`, `git-testing`, `git-store`) and PLAN-32 (`git-forms`, `git-timestamp`, `git-directory`) were merged into PLAN-34 on the operator's word (2026-12-01; both superseded and archived; PLAN-34 has seven deliverables, above the six that presumptively split, because the six modules are one job to one template and two plans would overlap on `AGENTS.md`, `README.adoc` and `doc/README.adoc`). PLAN-27 (2026-12-01) and PLAN-16 (2026-12-02) have both landed, so the workstream is **unblocked** (they edited the documents PLAN-30 moves); PLAN-30 runs alone first, PLAN-33 and PLAN-34 follow it
  and share only `doc/README.adoc`.

## Decisions

- 2026-11-17 — Epic scope is every library module of this repository: foundation, the 0.1.0 release, and the four
  aspect modules. `doc/app/` is excluded (separate orchestrator). The `pm-mcp-core` switch-over is excluded; it is
  tracked as a watch only. Alternatives offered: foundation + release only; all + the cross-repo switch-over.
  Operator choice.
- 2026-11-17 — `parallelization_scope` = 3 (operator). The foundation plans mostly serialise on `git-core` and the
  root `pom.xml` anyway; the scope pays off once the aspect modules diverge.
- 2026-11-17 — Dependencies approved by the owner for the foundation: JGit 7.8.0 (`git-core`, and directly in
  `git-testing`), the test stack (`cui-test-generator`, JUnit 5, EasyMock, `cui-test-juli-logger`), Lombok and
  `cui-java-tools` (both used by the `pm-provider-git` code being moved). Every third-party dependency of the aspect
  modules stays OPEN and needs the owner's approval inside the plan that introduces it: the SSH signature encoding
  (`org.eclipse.jgit.ssh.apache`, GDR-STORE-12), the YAML library, the JSON Schema validator and the template engine
  (`git-forms`), the RFC 3161 client (`git-timestamp`), and any heap-measuring tool for GDR-NFR-1.
- 2026-11-17 — The owner releases the `pm-provider-git` code under the Apache License 2.0 (this closes open
  question 2 of `doc/clients/pm-mcp-core.adoc`). The code is taken over as a **plain copy without history**, its
  provenance (source repository, path and commit) named in the commit message. This deviates from "with history" in
  `doc/concepts/module-structure.adoc` § Order and `doc/clients/pm-mcp-core.adoc`; the import plans update both
  documents. Alternative rejected by the operator: filtering the source history and merging it in.
- 2026-11-17 — The 0.1.0 release is NOT a queue row. It is an operator act through the project skill `/release`
  (`.claude/skills/release/SKILL.md`), a deliberate dispatch from `main` once the foundation modules carry code
  (AGENTS.md § Releases). It sits between WS-01 and WS-02 in the narrative order; no aspect-module plan depends on it
  technically, so the queue does not block on it.
- 2026-11-17 — Decomposed into five workstreams cut by module along the dependency graph (WS-01 foundation, WS-02
  `git-store`, WS-03 `git-forms`, WS-04 `git-directory`, WS-05 `git-timestamp`) and 17 plans in dependency order.
  Alternative considered: cutting by concern across modules (e.g. one "anchoring" workstream spanning store and
  timestamp) — rejected because every plan would then touch two not-yet-existing modules the gate cannot see.
- 2026-11-17 — Split guard: PLAN-02 and PLAN-08 carry five deliverables and proceed unsplit. PLAN-02 is one move of the
  git-core half of `pm-provider-git` (a split would separate moved tests from moved code); PLAN-08 is one save
  algorithm whose parts share one commit path and the GDR-NFR-2 acceptance test.
- 2026-11-17 — Non-functional placement: GDR-NFR-1 in PLAN-09, GDR-NFR-2 in PLAN-08, GDR-NFR-4 (foundation) and the
  GDR-GEN-1 guard in PLAN-06; GDR-GEN-2/3/4 and GDR-NFR-3 are standing constraints of every spec. Every open
  third-party choice is the first deliverable of the plan that needs it and goes to the owner there.
- 2026-11-17 — Resolved the git-ignored ledger (found at decompose: `.gitignore` `.plan/*` hid `.plan/orchestrator/`).
  `.gitignore` now un-ignores `.plan/orchestrator/` and `.plan/archived-orchestrators/` and keeps their `*/logs/`
  local; the ledger lands on `main` through `chore/orchestrator-ledger-init`, at the operator's instruction.
- 2026-11-18 — `orchestrator.use_worktree` switched on at the operator's instruction (ledger edits had been written to
  `main` by mistake and were reverted there); ledger state now reaches `main` only through `land`. The knob lives in
  `.plan/marshal.json` and landed through PR #22.
- 2026-11-18 — PLAN-01 shipped (PR #23, `6cc64f0`); landing report `landings/PLAN-01.md`. Its three-layer analysis found
  no blocker or major issue. Its verify-first clause was contradicted (the parent chain already manages the test stack, so
  only JGit went into the root `dependencyManagement`); the spec was not rewritten, the verdict is stamped on it.
  PLAN-01 declared 7 paths and touched 31 (seven documentation files, from two Q-Gate findings); no staged spec needed a
  declaration correction, because PLAN-02..PLAN-17 already declare those documents.
- 2026-11-18 — Staged PLAN-18 (`leftover-fixes`, WS-01) as a general collection plan for the minor leftovers of landed
  plans, starting with the layer-2 and layer-3 findings of PLAN-01 and the EasyMock deviation of `git-testing`.
  Operator's instruction ("a general fix plan as a collection for this and other leftovers"). Alternatives offered: a
  Watch only; ignore. It is held back from `next` until the operator releases it, so `analyze` can keep folding
  leftovers into it.
- 2026-11-18 — Candidate lessons of PLAN-01 (16 inbox messages). Operator's choice: the eight plan-marshall tooling
  lessons are filed in the local lessons store with `--allow-foreign-store` (`2026-11-18-07-001` to `-007`; the two
  outline lessons 001 and 002 merged into one entry); the eight lessons about this repository's own code are discarded
  as shipped, because their rules are embodied in the merged code, tests and Javadoc and later plans use the
  `git-testing` fixtures rather than writing their own.

> ↪ Relocated to `settled.md` § "Decisions 2026-11-18 — PLAN-02, PLAN-18, PLAN-03, PLAN-04 and PLAN-19: started, analysed, routed" — PLAN-02, PLAN-18, PLAN-03 and PLAN-19 shipped and analysed, their lessons disposed of and their findings routed (PLAN-04's rule below stays live)
> ↪ Relocated to `settled.md` § "Decisions 2026-11-19 — PLAN-19, PLAN-04 and PLAN-05: landings, lessons and routing" — PLAN-19, PLAN-04 and PLAN-05 shipped and analysed, their lessons disposed of, their defects routed into PLAN-20
> ↪ Relocated to `settled.md` § "Decisions 2026-11-20 — PLAN-06 shipped, the worktrees merge decision, PLAN-21 staged" — PLAN-06 shipped and analysed, and the `git-worktrees` merge into `git-core` decided and shipped as PLAN-21
> ↪ Relocated to `settled.md` § "Decisions 2026-11-20 to 2026-11-21 — PLAN-07, PLAN-21 and PLAN-08: started, landed, analysed, routed" — PLAN-07, PLAN-21 and PLAN-08 shipped and analysed, their lessons disposed of and their findings routed (PLAN-20, PLAN-22)
> ↪ Relocated to `settled.md` § "Decisions 2026-11-22 to 2026-11-23 — PLAN-09, PLAN-12, PLAN-23 and PLAN-10: landed, analysed, routed" — PLAN-09, PLAN-12 and PLAN-23 shipped and analysed, their lessons disposed of and their findings routed (PLAN-22, PLAN-23, PLAN-14)
> ↪ Relocated to `settled.md` § "Decisions 2026-11-23 to 2026-11-24 — PLAN-20, PLAN-10, PLAN-11 and PLAN-20 landed: analysed, dispositioned, routed" — PLAN-10, PLAN-11 and PLAN-20 shipped and analysed, the 33-message drain dispositioned and the emit round of 2026-11-24 closed
- 2026-11-24 — **STANDING ROUTING RULE (the operator's, binding for every later `analyze`, `handle-open` and `lessons` pass of this epic).** A
  defect, test gap, documentation gap or leftover that a landing analysis finds (layer 1 to 3) is routed without asking, in this order:
  (1) into the **staged plan that fits by content** (the same module or the same surface, not yet launched; a launched or running plan's
  spec is frozen and never takes a fold), as a new deliverable of that plan, in the same edit as its Expected Surface and with the claims
  stamped through `corpus set-verdict` (the same-act rule of the Fold disposition); (2) only when no staged plan fits, or the fitting plan
  already holds **more than 10 deliverables**, into a **follow-up container plan for the corresponding module or modules**: one container per
  module (or module group), staged with `queue --add-row`, held back from `next` until the operator releases it, and the later findings of
  that module fold into it until it is launched. The orchestrator records the routing as an Open Defect entry that names the plan and the
  deliverable, and asks the operator only where the rule leaves a real fork (a fix that changes a documented behaviour, an owner decision, a
  finding that touches two modules). The rule replaces the former "NOT YET ROUTED, to be placed on the operator's word" step; staging a fix
  plan for a finding still never launches or emits it. The scope-bloat guard (about six deliverables) is not changed by this rule for a plan
  that is emitted: a folded plan above six records its proceed-or-split rationale as a decision. *Applied on 2026-11-24:* PLAN-10's and
  PLAN-11's `git-store` findings went into PLAN-22 (deliverable 4, four deliverables), PLAN-23's `git-forms` findings into PLAN-14
  (deliverable 5, five deliverables), PLAN-20's `git-core` and `git-testing` findings into the new container plan PLAN-24 (no staged plan edits
  those modules).
- 2026-11-24 — PLAN-17 and PLAN-22 confirmed running on the operator's word ("both are running"; both plan directories observed, `plan_marshall_plan_id`
  stamped). PLAN-13, PLAN-17 and PLAN-22 are in flight, so `parallelization_scope=3` is full.
- 2026-11-24 — PLAN-24 (`git-core` and `git-testing` hardening, WS-01, two deliverables) staged under the routing rule, held back from `next`;
  PLAN-14 gained deliverable 5 (the PLAN-23 findings L3-1 to L3-6 and L2-1 to L2-4), adding no file surface; its claims are stamped
  (PLAN-24 claims 0 to 3 `corroborated` at `f7eda4e`).
> ↪ Relocated to `settled.md` § "Decisions 2026-11-24 — the Audit Notary step-up request folded into PLAN-14, and the plan-marshall lessons moved" — PLAN-14 shipped the fold (PR #81) and the lesson move of 2026-11-24 is complete (`lessons-moved.md` is its mapping)
- 2026-11-24 — **STANDING RULE: everything about plan-marshall leaves this epic for the plan-marshall repository (the operator's).** Any lesson, candidate lesson,
  tooling finding or leftover whose subject is plan-marshall itself, that is a component `plan-marshall:*` or a domain bundle of its marketplace (`pm-dev-java`,
  `pm-dev-java-cui`, `pm-dev-frontend`, `pm-dev-frontend-cui`, `pm-dev-oci`, `pm-dev-python`, `pm-documents`, `pm-plugin-development`, `pm-requirements` and any other
  `pm-*`), is NOT kept in this repository's lessons store, specs or Open Defects. It is filed into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall`
  (`inbox write --slug lessons-routing --sender-type orchestrator --sender-id libraries-initial-implementation`, run from that repository, `--kind candidate-lesson`
  for a lesson body, `--kind finding` for a tooling observation), after reading that epic's phase (a closed or unreadable one is not written to and the item is held
  and reported to the operator). The local copy is retired only after the write returned success (`manage-lessons remove --coverage-verdict superseded`, the reason
  names the message), and the move is recorded in `lessons-moved.md` and the decision log. It applies at every drain of this epic's inbox (a `candidate-lesson` or
  `finding` message of a plan whose subject is plan-marshall takes the move instead of Promote or an Open Defect; the message's own disposition line says so), at every
  landing analysis (a tooling gap the analysis finds goes as a `finding`, with the evidence kept in the landing report), and at every `lessons` sweep. A lesson whose
  subject is this repository's modules (`git-core`, `git-store`, `git-forms`, ...) stays here, and so does a plan-marshall finding that is also a defect of this
  repository (it is split: the defect stays, the tooling part moves). The inbox files sit as untracked files in the plan-marshall ledger worktree until that
  repository lands its ledger; this orchestrator never touches that repository's git state.
- 2026-11-24 — **Change request (priority: high) filed** into the plan-marshall `lessons-routing` inbox as `libraries-initial-implementation-078` (a `finding`; the envelope has no
  priority field, so the title and the first line carry it): the `plan-orchestrator` skill and `manage-lessons` should apply the standing rule above themselves: a configured and validated
  framework home, one ownership predicate (`plan-marshall:*` and every installed marketplace bundle), a `forwarded` disposition in the `analyze` drain, forwarding of tooling gaps found in
  a landing analysis, the same predicate in the `lessons` sweep, a `relocated` verdict of `manage-lessons remove` that names the destination, idempotence on `source_lesson` and
  `source_repo`, and a `lessons-moved.md` record. Until it ships the rule is applied by hand by this orchestrator. The inbox read 122 live messages, 0 invalid, after the write.

- 2026-11-24 — **Second change request (priority: high) filed** into the plan-marshall `lessons-routing` inbox as `libraries-initial-implementation-079` (a `finding`): the
  `plan-orchestrator` should apply the standing routing rule itself (a fit predicate over `corpus surfaces`, `deliverables_total` and the queue status; a `corpus fold` write that
  appends a deliverable, extends the Expected Surface and stamps claims in one act and refuses a frozen plan; a container-plan template with a held-back field on the queue row and a
  configured deliverable bound of 10; `analyze` Step 4 and `handle-open` reading an epic-level `routing_rule`; the question kept for a real fork). Until it ships the rule is applied by
  hand here. The inbox read 123 live messages, 0 invalid, after the write.
> ↪ Relocated to `settled.md` § "Decisions 2026-11-25 — the PLAN-13 and PLAN-17 landings analysed and reconciled, the ledger landed through PR #78" — PLAN-13 and PLAN-17 shipped, analysed and routed (PLAN-14, PLAN-25, PLAN-26); the land of PR #78 is complete
- 2026-11-25 — **Inbox drain: `audit-notary-002` (finding, sender `audit-notary`) staged as PLAN-27** (`git-forms` stages within a document, five
  deliverables, held back), on the operator's answer to the fork (full concept, minimal alternative into PLAN-14 d8, or Watch only). The request: stages
  declared in `workflow.yaml` (a split part with `after`, `when`, `narrative`, `complete.step-up`; the status `not-applicable` and `open` derived,
  `completed` stored as `completion: {at, by}`), `complete` and `reopen` operations, and a `required` check at the first-state exit and at every release that
  covers only the document part and the applicable stages. Verified against `main` at `3e3cfc4`: GDR-FORMS-2 checks `required` on the whole document (175-181),
  `required` under `if`/`then`/`else` stays refused (391), and the workflow and the concept have no stage concept. Not verified: the consumer's own concept
  and its owner decision (cuioss/Audit-Notary was not read); the message cites the open question as 3 where the concept's list has it as the second item.
  The fold into PLAN-14 was declined because PLAN-14 has seven deliverables and the change alters GDR-FORMS-2 and -5; the operator decides at the PLAN-27
  outline between the full concept and the minimal alternative.

> ↪ Relocated to `settled.md` § "Decisions 2026-11-25 — the PLAN-22 landing analysed and reconciled" — PLAN-22 shipped, analysed and routed (PLAN-25, PLAN-24, PLAN-14); its 23 lessons are disposed of
- 2026-11-27 — **Operator decisions on the identity vocabulary** (after the PLAN-14 analysis; nothing staged yet). (1) The "mfa" naming: the whole identity model of
  `git-store` and `git-forms` is OpenID Connect vocabulary (`IdentityClaims(issuer, authTime, acr, amr)`, the trailers `Actor-Issuer`, `Auth-Time`, `Auth-Context`, the
  keys `step-up.acr` / `step-up.amr`, the default value `mfa` of RFC 8176), which contradicts the concept's own "Not in Scope: the OAuth flows and the identity
  provider". Of the three defaults offered, the operator chose **(b): no protocol default; a deployment must name what holds when verification is enabled.**
  (2) **TrailHand is to be renamed Audit-Notary everywhere** (`cuioss/TrailHand` redirects to `cuioss/Audit-Notary` on GitHub; the mentions in this repository are
  `AGENTS.md` 17-18 and `doc/README.adoc` 17-18). (3) The operator asked whether the library can be made fully abstract: "step-up" and "mfa" are too specific, a
  callback (`verifyIdentity`, or a `Function` passed in) so that the library has no knowledge of the mechanism at all. The analysis is in the session; the route (a new
  plan, and an ADR superseding the identity part of ADR-0005 and the issuer/`sub` part of ADR-0006) awaits the operator's word. PLAN-14 deliverable 6 (shipped, not
  released) and the layer-3 minor L3-6 (an enabled `StepUpPolicy` with no value) are affected; PLAN-15, PLAN-16 and PLAN-27 name the vocabulary.
- 2026-11-28 — **Operator word: "stage plan-14 defects", "check against local checked out Audit-Notary", "settle narrative", "land all changes and prepare to restart".** (1) The PLAN-14
  defects are staged as **PLAN-29** (see Queue annotations and Open Defects). (2) The check of PLAN-28 against the local `Audit-Notary` checkout (`11169dc`, read-only) refuted the
  hypothesis that no consumer declares the old names: no Java code uses the identity types, but its specification declares the workflow key `step-up`, the library's trailers and
  `STEP_UP_REQUIRED` as the contract; PLAN-28 absorbed it (the verdict is stamped). **Correction:** the landing of PLAN-14 and the open item (7) of the anchor said "ADR-0005 of
  cuioss/Audit-Notary says step-up is MFA by default"; in the checkout its ADR-0005 is about local users and a switchable step-up, and the "MFA by default" sentence is in THIS repository's
  ADR-0005 and concepts, which PLAN-28 rewrites. (3) **Narrative settled** (`cleanup` Phase B, the relocation the 2026-11-27 pass had deferred): the dated Decisions of 2026-11-18 to 2026-11-25
  that closed (plans shipped, landings analysed, lessons disposed of, findings routed) and the entries marked Retired or Closed in Open Defects and Watches were moved VERBATIM to
  `settled.md`, with a pointer at each origin; the standing rules, the foundation decisions of 2026-11-17, the Queue annotations, every open defect and every open watch stay. The
  Open Defects of PLAN-08 to PLAN-11 and PLAN-20 that read "open until PLAN-22 ships" or "until PLAN-24 ships" were NOT judged resolved and stay.
- 2026-11-30 — **Inbox drain: the 34 candidate lessons of PLAN-26 (15) and PLAN-28 (19) disposed of** under the two standing rules, on the operator's word "analyze, cleanup, land and emit".
  19 are plan-marshall tooling and were filed as `candidate-lesson` messages 128 to 141 of the plan-marshall `lessons-routing` inbox (14 messages; where both plans reported the same
  lesson one message carries both: executor drift 128, `qgate query` 130, `--deliverable-number` 131, whole-tree build timeout 132, dispatch boundaries 134); 14 are lessons of this repository's modules and were promoted into the
  local lessons store (`2026-11-30-16-001` to `-014`: eight `git-timestamp`, five `git-store`, one `git-forms`); 1 (`plan-28-...-006`, `skills_by_profile` undeclared-empty) was discarded onto the open Watch of the
  same name. The mapping is in `lessons-moved.md` § "Drain of 2026-11-30". Not verified by this orchestrator: the claims inside the lessons are the plans' own reports (the retrospective aspects, the review-bot findings with
  their commits); none was re-read against code, which a lesson does not require.
- 2026-11-30 — **Landings PLAN-26 (PR #88, `1c4d3e7`) and PLAN-28 (PR #86, `0681d36`) analysed and reconciled** (`landings/PLAN-26.md`, `landings/PLAN-28.md`), one read-only level-3 leaf per landing, the orchestrator
  re-reading the points marked in each report. Both landing messages were incomplete (`landing-check`); both rows are `shipped`, stamped (`pr`, `landing`, `plan_marshall_plan_id`) and archived. No blocker and no major
  in either; the layer-3 minors are in Open Defects and need the operator's word to be staged (standing routing rule), none was folded.
- 2026-11-30 — **`cleanup` of the corpus and the emit** (the operator's word "analyze, cleanup, land and emit"). The six staged specs were re-grounded at `1c4d3e7` by one read-only level-3 leaf and 28 verdicts persisted
  (`corroborated` 22, `contradicted` 2, `unverifiable` 4 over PLAN-15, 16, 24, 25, 27, 29; `blocking_count` 0). PLAN-16 claim 1 flipped to `corroborated`: `StoreWriter.save(..., SaveStep)` and `SaveStep.Attempt.tip()` exist.
  PLAN-15 claim 1 stays `contradicted` (the Crockford encoder is private) and is now `rescoped: yes`, the spec carrying its own encoder. The specs of PLAN-15, 16, 24, 25, 27 and 29 were re-scoped in place (`authority` and `subject`,
  `Attestation`, `verify-identity`, `IDENTITY_NOT_VERIFIED`, the GDR-NFR-3 wording, moved lines, PLAN-26 and PLAN-28 shipped); nothing was declined except the line numbers inside PLAN-29's and PLAN-25's deliverables,
  which each re-reads at its outline. The `archive-plan` sweep moved the 21 shipped pairs and the WS-05 charter to the archive directories (`archive-plan --restore` moves one back); `compact` verified both invariants and no section
  of `epic.md` was relocated. **Emit:** the operator chose PLAN-25, PLAN-29 and PLAN-24 and accepted the two shared files (`AGENTS.md`, `general.adoc`) between each pair; PLAN-15 and PLAN-16 follow, PLAN-27 after PLAN-29;
  `auto_emit` is `false`, so nothing is recorded `launched` until the operator says so.
- 2026-11-30 — **The operator's word "all 3 are running"**: PLAN-25, PLAN-29 and PLAN-24 were recorded `running` (straight to `running`, `launched` skipped); their specs are frozen.
- 2026-11-30 — **Landing PLAN-25 (PR #90, `2f6c4c6`) analysed and reconciled** (the operator's word "analyze, land and emit"; `landings/PLAN-25.md`): the inbox held ten messages (nine candidate lessons, one complete landing).
  **Lessons:** all nine are plan-marshall tooling lessons, filed into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` as messages 142 to 150 (`lessons-moved.md` § "Drain of 2026-11-30 (PLAN-25)"); none concerns a module of
  this repository, so the local lessons store gets none. **Landing:** one read-only level-3 leaf, the orchestrator re-reading the points marked in the report; no blocker, no major; the one layer-3 defect (minor) and the
  other findings are in Open Defects and need the operator's word to be staged, none was folded (PLAN-29 and PLAN-24 are running and frozen, neither is a `git-store` plan). The review-gate numbers were re-read (0 threads;
  3 findings against the landing's 2, `undecidable`: every record predates the merge), the Sonar read is `undecidable`. The row is `shipped` and stamped.
- 2026-12-01 — **Landing PLAN-29 (PR #92, `100cbde`) analysed and reconciled** (the operator's word "analyze, land and emit"; `landings/PLAN-29.md`): the inbox held seventeen messages (sixteen candidate lessons, one landing,
  `landing-check` `complete: false`). **Lessons:** eight concern this repository's `git-forms` and are three local lessons (`2026-12-01-09-001` the repository-identity key, `-002` the resume path and the failed read, `-003` the
  test probes); eight are plan-marshall tooling lessons, three new (messages 151 invented flags and verbs, 152 the `no_overlap` baseline drift, 153 `--step-id` on `record-dispatch-boundary`) and four recurrences folded by `inbox amend`
  into 142, 147, 148 and 149 (`lessons-moved.md` § "Drain of 2026-12-01 (PLAN-29)"; the next number is 154). **Landing:** one read-only level-3 leaf, the orchestrator re-reading the points marked in the report; no blocker, no
  major; the layer-3 minors, the layer-2 test weaknesses and the Done-when evidence gap are in Open Defects and need the operator's word to be staged; PLAN-27 does not fit them by content, so none was folded. The review-gate numbers
  were re-read (0 threads, 8 body findings against the landing's `unknown`, handled not re-verified; every record predates the merge), the Sonar read was not repeated (undecidable on a merged pull request). The row is `shipped` and stamped.
- 2026-12-01 — **Landing PLAN-24 (PR #94, `8f939ca`) analysed and reconciled** (the operator's word "analyze land and emit", second round; `landings/PLAN-24.md`): the inbox held twenty-six messages (twenty-five candidate lessons, one landing,
  `landing-check` `complete: false`; PLAN-24 merged at 09:11Z, after the PLAN-29 drain, and its messages reached `main` through the land PR #96 unconsumed). **Lessons:** nine concern this repository's `git-core` and `git-testing` and are five
  local lessons (`2026-12-01-09-004` the case fold, `-005` the spec test for repeated constants, `-006` the narrowed rule and the new failure point, `-007` the host-dependent tests, `-008` the copies of a narrowed rule; related messages aggregated by cluster);
  fifteen are plan-marshall tooling lessons: seven new messages (154 `git-workflow commit`, 155 an undeclared-file fix blocks the functional review, 156 `weakened_test` on a parameterized test, 157 one owner per shared file, 158 survey and
  footprint, 159 the verification command copied verbatim, 160 `architecture-refresh` on untouched modules) and five recurrences folded by `inbox amend` (142 revision 2, 147 revision 2, 149 revision 2, 151, 153); one message (023, the pre-commit
  rewrites) became a Watch (`lessons-moved.md` § "Drain of 2026-12-01 (PLAN-24)"; the next number is 161). **Landing:** one read-only level-3 leaf, the orchestrator re-reading the points marked in the report; no blocker, no major; one narrative
  claim is not borne out (the worktree-commit staged-index fix was not made, the limit is documented as an owner decision), recorded in the lesson body and Open Defects; the layer-3 minors need the operator's word to be staged, none was folded (no
  `git-core` plan is staged). The review-gate numbers were re-read (0 threads against `unknown`, 1 body finding, handled not re-verified), the Sonar read was not repeated. The row is `shipped` and stamped.
- 2026-12-01 — **Landing PLAN-15 (PR #95, `3c953fb`) analysed and reconciled** (the operator's word "analyze land and emit", third round; `landings/PLAN-15.md`): the inbox held eleven messages (ten candidate lessons, one landing, `landing-check`
  `complete: false`: the three review keys `unknown`). **Lessons:** all ten are plan-marshall tooling lessons: seven new messages (161 PR-body edit inside the comment barrier window, 162 loop-back budget keyed by source name, 163 invented
  `accumulate-agent-usage` figures, 164 loop-back ceiling spent early, 165 blocking fixes outside fix tasks, 166 `-Ppre-commit` rewrites outside the footprint, 167 hand-backs counted as operator turns) and three recurrences folded by `inbox amend`
  (113 squash message, 134 `[DISPATCH]` lines, 149 re-fire cost; `lessons-moved.md` § "Drain of 2026-12-01 (PLAN-15)"; the next number is 168); two local lessons come from the landing's own defects (`2026-12-01-13-001`, `-002`). **Landing:** one read-only
  level-3 leaf, the orchestrator re-reading the points marked in the report; no blocker, no major. **Folded** (layer 1 and 2, standing rule 1) into staged PLAN-16, the plan that fits by content: the key `directory.confirmation-interval`, the test gaps
  of the read side and two documentation corrections; expected surface unchanged. The layer-3 minors were **folded into PLAN-16 as its deliverable 5 on the operator's word** (the question answer "Fold into PLAN-16 before emit"). The review-gate numbers were re-read (0 threads, 2 body findings against `unknown`,
  handled not re-verified), the Sonar read was not repeated. The row is `shipped`, stamped and archived.
- 2026-12-01 — **The operator's request for module documentation and a currency analysis** ("the modules lack a module documentation: at least README and a doc section (specification, how to use, how to extend); all of `doc/specification` must move into the module, so the top level has requirements, concepts, ADRs; create a plan to update all documentation, do not forget the references; and do the
  requirements, ADRs and concepts still hold? analyze"). **Decision (the operator's answer to the question tool):** the numbered requirements are SPLIT: statements keep their `GDR-*` ids and stay on top in `doc/requirements/`, design and behaviour move to `<module>/doc/`. **Analysis:** six read-only level-3 leaves (one per document group: ADRs 1-4 and three concepts; ADRs 5-7, 9 and three concepts; ADR 8, two concepts, the client
  doc and both READMEs; the requirements of `general`, `git-core`, `git-testing`; of `git-store`; of `git-forms`, `git-timestamp`, `git-directory`) against the code at `a8a53a7`; the orchestrator re-read the findings it relies on (`InCoreMerger`, the `PersonDirectory` selection, `GitIdentity`, `YamlWriter`, `FormsOutcome`, `pom.xml`, ADR-0005, `.github/project.yml`, the `general.adoc` intro). **Verdict:** the core decisions hold
  (ADRs 2, 4 and 7 hold untouched; 0001, 0003, 0006, 0009 and 0008 carry minor drift, ADR-0005's decision text is superseded in part and misleads a reader of it alone); 64 requirements, of which about 59 are met, with the text defects below; the concepts and the two READMEs are stale in listed places. **Staged:** PLAN-30, PLAN-33 and PLAN-34 (WS-06; PLAN-31 and PLAN-32 were merged into PLAN-34 on the operator's word of 2026-12-01), held until PLAN-27 and PLAN-16 land. Code-side items are NOT in the documentation plans (Open Defects, "documentation currency").
- 2026-12-01 — **Analysis of PLAN-27's landing** (operator: "analyze land and emit"; PR #100, `4f139e7`, `landings/PLAN-27.md`): one read-only level-3 leaf read the three layers (no blocker, no major; layer 3: 4 minors and 4 info), the orchestrator re-read the points it relies on (`TransitionSave` 122-125 drops the restore result, `DraftStaging` 130/208/243 captures before the draft write, `StageChecks` 88/155-156 `Map.copyOf`, `Workflow` 290-326 quadratic cycle check, the missing `VERIFIED` stage-operation test, `bc87be6` is the rebased PR head). The layer-3 minors are reported to the operator and stay unstaged until the operator's word. **Inbox:** 21 messages: the landing, 19 candidate lessons and one finding of PLAN-16. Standing rule 2: 5 new lessons filed into the plan-marshall `lessons-routing` inbox (168 to 172) and 8 recurrences amended (129, 130, 133, 140, 145, 149 revision 4, 151 revision 2, 166); standing rule 1 and the local store: 4 lessons of this repository (`2026-12-01-18-001` to `-004`); message 005 (empty `skills_by_profile` of `git-forms`) folded into the open item of the generated descriptors; PLAN-16's finding absorbed into Open Defects (a `git-store` accessor). Nothing emitted: PLAN-16 is still running and holds PLAN-30.
- 2026-12-02 — **Analysis of PLAN-16's landing** (operator: "analyze, cleanup and land"; PR #102, `2036ac3`, `landings/PLAN-16.md`): one read-only level-3 leaf read the three layers (no blocker, no major; layer 3: 9 minors and 5 info), the orchestrator re-read the points it relies on (`create` 926-948, the unchecked `attach` 405-410, the flow `[]` of `erasures.yaml` 654-667 against `PersonIndex` 247-253, the `PersonSave` unchanged-draft shortcut 344-349 and the O(entries) `holders` 588-600, the Configuration row 44-47, the rewritten GDR-DIR-3 236-242, `ENTRY_REQUIRED` and `NOT_BINDABLE` in `DirectoryOutcome`, the absent escape tests). The layer-3 minors are reported to the operator and stay unstaged until the operator's word. **Inbox:** 10 messages (the landing and nine candidate lessons). Standing rule 2: 2 new lessons filed into the plan-marshall `lessons-routing` inbox (173, 174) and 5 recurrences amended (132, 134, 151 revision 3, 163, 164); the local store: 3 lessons (`2026-12-02-16-001` to `-003`). **Folded** into the staged WS-06 plans (standing rule 1): the Configuration row omission into PLAN-30's text corrections, the services file, the concrete-class first login, the caller's obligations and the stale mark into PLAN-34's claims and its `git-directory` deliverable, `PersonYaml` into PLAN-33's ADR-0008 item. **Unblocked:** PLAN-27 and PLAN-16 have both landed, so PLAN-30 is emittable on the operator's word.
- 2026-12-04 — **Analysis of PLAN-30's landing** (operator: "analyze"; PR #104, `bd259b2`, `landings/PLAN-30.md`): one read-only level-3 leaf read the three layers and a second read-only level-3 leaf clustered the 83 candidate lessons (22 clusters). The orchestrator re-read the points it relies on and **withdrew the leaf's two major findings** (the rewording of GDR-STORE-3 and -7) together with the public-constant and CI-line findings: the PR body records the owner's answers. No blocker, no major; layer 3: 3 minors. Standing rule 2: 5 new lessons (175 to 179) and 10 recurrences (125, 129, 130, 131, 140, 155, 156, 164, 166, 170) into the plan-marshall `lessons-routing` inbox; local lessons `2026-12-04-10-001` to `-005`; one cluster discarded, one folded into the `skills_by_profile` item. **Staged plans corrected** (standing rule 1): the left-for-later documentation items above the modules into PLAN-33, those of each module into PLAN-34; the code items stay open.
- 2026-12-04 — **STANDING RULE (the owner's, binding for every spec, fold and review of this epic): no test verifies a document.** The owner removed every unit test that verified AsciiDoc (PR #105, `f1e4e9f`: the six `DocumentationReferencesTest`, the four outcome-specification tests, `LostRaceSpecificationTest`, `LostRaceListingTest`, the four `LogMessagesCatalogueTest`; `DomainTermAbsenceTest` holds its terms as constants; `LOST_RACE_MESSAGES` package-private again): "such tests are too unstable and cost more than they benefit". No test, helper, script, build step or CI integration that verifies documentation is re-introduced. **This was the orchestrator's mistake:** it staged the reference check as PLAN-30's deliverable 4, kept the older constraint "a rule a spec states needs a test that fails when removed" over documentation, and had PLAN-34 extend the check and pin every example to a test, without first comparing it with the configured skill `pm-documents:ref-asciidoc`, which already verifies the links. From now on: no staged spec asks for such a test; documentation is checked by review, links once by that skill during a plan; before a spec asks for any checking tool, the existing skills are compared and the overlap put to the owner; reviews that still find new cases after two rounds go to the owner as ship, cut or redesign.
- 2026-12-04 — **Drain of `plan-30-docs-restructure-086`** (finding, the owner's decision above; operator: "drain ... update staged plans accordingly"): PLAN-33 and PLAN-34 rewritten (standing constraints: the prohibition, existing tools first, no open-ended review; Done-when without the check; PLAN-34's seventh deliverable removed, six remain), the PLAN-30 follow-ups on the check voided, local lesson `2026-12-04-10-005` retired and replaced, plan-marshall lessons 164 and 170 annotated.
- 2026-12-04 — **Drain of `domain-term-archunit-001`** (finding of a plain Claude Code task outside plan-marshall, no queue row or landing; operator: "drain"): PR #106 (`c051c0a`) states GDR-GEN-1's `DomainTermAbsenceTest` as an ArchUnit rule in all six modules, with `com.tngtech.archunit:archunit` 1.5.1 in test scope (the owner's approval of 2026-12-04, so ArchUnit is an approved dependency). Corroborated: the PR is merged, six module POMs declare it, `doc/requirements/general.adoc` names it with the decision date; the CI result and the `slf4j-api` versions were not re-checked. **Rule for later specs:** a spec that adds a dependency names both places that list it, the section GDR-GEN-1 of each declaring module's design document and the dependency table under GDR-GEN-1 in `doc/requirements/general.adoc`, test scope included. PLAN-33 and PLAN-34 add none and need no change.
- 2026-12-06 — **Analysis of PLAN-34's landing** (operator: "analyze landed"; PR #109, `2f97ad1`, `landings/PLAN-34.md`): one read-only level-3 leaf read the three layers (no blocker, no major; layer 3: four minors and one unverified info) and a second read-only level-3 leaf clustered the 30 candidate lessons. The orchestrator re-read the refuting points at their lines (the `RELEASE_INCOMPLETE` Javadoc, `git-directory/doc/usage.adoc` 176 and 237, the `git-core` outcomes table, the 7.8.0 residue, the Java diff as comments and two `@DisplayName` strings only) and the review numbers through `review-gate` (0, 0, 0 where the landing said `unknown`); the leaf's other `checked` points are recorded in the landing as not re-read. `landing-check` was `complete: false` (missing `effort` and the three review numbers). Reconciled: row `shipped`, `pr` 109, landing stamped. **Lessons, updated the same day on the operator's word ("1", the leaf's proposal): 29 of the 30 dispositioned and archived (table in `lessons-moved.md`: C1 to C4 four local lessons `2026-12-06-20-001` to `-004`, C5 discarded, C6 to C12 forwarded to the plan-marshall `lessons-routing` inbox as `-180` to `-192`); only `plan-34-module-docs-030` (C13) stays queued for the operator.** The original reading before that word: the lessons stayed queued (`plan-34-module-docs-001` to `-030`): the leaf proposes 14 clusters, C1 to C5 local-store lessons on documentation review, C6 to C12 tooling lessons for the plan-marshall inbox, C13 (re-run the architecture enrichment) of unclear destination; the standing rule 3 sends plan-marshall lessons to another repository's inbox, so the operator is asked first. `docs-currency-001` (PLAN-33's finding) is folded into the existing PLAN-30 follow-up entry below as a recurrence, no new entry.
- 2026-12-06 — **Analysis of PLAN-33's landing** (operator: "analyze landed"; PR #111, `703fac7`, `landings/PLAN-33.md`): one read-only level-3 leaf read the three layers (no blocker, no major; layer 3: four minors, two info) and a second read-only level-3 leaf clustered the 21 candidate lessons into 11 clusters. Re-read by the orchestrator: the NOTE wording, the draft sentence against `PersonSave`, the dependency-management sentence against `pom.xml`, the debug-only log, the EasyMock declarations, the review numbers (0, 0, 0 against the landing's `unknown`); the rest is recorded in the landing as not re-read. `landing-check` was `complete: false` (the three review numbers and `sonar_open_new_issues` `unknown`). Reconciled: row `shipped`, `pr` 111, landing stamped. **Lessons:** the seven messages whose cluster the leaf found already covered by a lesson forwarded or filed earlier today are discarded and archived (`docs-currency-002`, `-012`, `-013`, `-016`, `-017`, `-018`, `-021`); the others stay queued: the plan-marshall lessons await the operator before anything is written to that repository (standing rule 3), and `docs-currency-022` mixes a rule with five concrete documentation defects of this repository (see Open Defects).
- 2026-12-07 — **handle-open over 24 items** (operator: "handle-open (auto-decide with 70+% confidence)"; threshold 70 from the argument, the knob holds 90; one read-only level-3 leaf re-read all 24 at `c117d5b`, the orchestrator re-read the load-bearing points). Decided by the orchestrator:
  - **HO-1 (Open Defect "PLAN-17's code defects and test gaps", confidence 80): retired.** Closed by PLAN-26, PR #88 (`1c4d3e7`): the verification rules have failing-path tests (`Rfc3161VerifyTest` 575-780, 793-833, 883-947), RSASSA-PSS refused (`TimeStampTokens` 80-83), the disabled-key rule for a directly trusted signer (`TimeStampTokens` 97), L3-4 the owner's decision of 2026-11-30 (`git-timestamp/doc/design.adoc` 220-224). Not shown: that the tests fail under mutation.
  - **HO-2 (Open Defect "AGENTS.md says CI builds on Java 21 and 25", confidence 92): retired.** `AGENTS.md` 296 now says 21, 25 and 27, matching `.github/project.yml` 15 (PR #104); `general.adoc` 89 names 21 and 25 as a minimum, no contradiction.
  - **HO-3 (Open Defect "`slf4j-api` differs", confidence 90): retired.** `pom.xml` 73-81 manages 2.0.19 (PR #107, `4fc605b`); the consumer side (JGit's 2.0.18, no consumer build run) is a note, not a defect.
  - **HO-4 (Open Defect "PLAN-15's layer-3 and layer-2 findings", confidence 78): retired in part.** L3-1 (`CatalogSnapshot` 532 `inCycles`), L3-2 (`PersonIndex` 240-256 item by item), L3-3 (stale marking by design), L3-4, L2-2 and the held-pseudonym bound of L3-5 closed by PLAN-16, PR #102. The residue moves: the clone check of L3-5 to the entry "`git-store` has no accessor", `MainTip` 44 (JGit 7.8.0) to the JGit-comment sweep of HO-5, the `enriched.json` remark to the architecture-inventory watch (PR #113).
  - **HO-5 (routing of the open code and text minors, confidence 75): decided, follow-up named, staging stays the operator's word.** Every item below still holds at `c117d5b` (sampled re-reads: `Rfc3161VerifyTest` 1239 no guard, `TransitionCall` 92-93, `StoreConfiguration` 267-269 "never throws", `JGitRepositoryOperations` 221, `StageChecks` 88, `StoreWriter` 591 package-private `storeClone()`, `git-directory/doc/usage.adoc` 240, no `TransitionSecretsTest` in `git-forms/doc/design.adoc`). When the operator words it, they go into one container plan per module, not into separate plans per landing: **`git-timestamp`** the PLAN-26 findings; **`git-store`** the PLAN-28 store items (L3-4, L3-5, L3-7), the PLAN-25 findings, the bare-clone accessor, the store half of PLAN-29 L3-3; **`git-forms`** the PLAN-28 forms items, the PLAN-29 findings other than L3-10, the PLAN-27 findings; **`git-core`** the PLAN-24 findings and PLAN-29 L3-2; **`git-directory`** the PLAN-16 findings and the clone check after the store accessor; and **one documentation and comment plan** for the PLAN-34 and PLAN-33 text findings (with the five `docs-currency-022` items) and the sweep of the JGit 7.8.0 code comments (about 158 lines in all modules, `pom.xml` 42 already says 7.8.1). The owner decisions inside these entries (PLAN-29 L3-10, the documentation-currency items, the PLAN-30 follow-ups) are put to the operator separately.
  - **HO-6 (Watch "no module-path run", confidence 75): retired.** A documented known gap: `<useModulePath>false</useModulePath>` in all six POMs, `git-testing/doc/usage.adoc` 140-143 § Known gaps.
  - **HO-7 (Watch "the `pm-mcp-core` switch-over", confidence 95): factual answer.** No release exists (no tag, no GitHub release; `release.current-version: 0.1.0` is the template value since `face5c1`); the watch waits on the 0.1.0 row of `owner-register.md`.
  - **HO-8 (Watch "Generated descriptors ... shared hotspot", confidence 80): retired.** Its retirement condition holds: neither PLAN-34 (`2f97ad1`) nor PLAN-33 (`703fac7`) carried a `.plan/project-architecture` path (`git show --stat`); PR #113 regenerates the descriptors on purpose.
  - **HO-9 (PLAN-29 L3-10, the operator's answer "1"): decided.** `SchemaChecks` refuses at parse time, as `MALFORMED`, a kind schema whose in-place `$ref` chain times the 128 nesting levels exceeds what the default stack validates; the safe figure is measured by the test that `NestingDepthTest.validateDepthTimesChainOverflows` pins today, and that test is replaced by the refusal test. Follow-up: a deliverable of the `git-forms` container plan (HO-5); no dependency, no larger stack.
  - **HO-10 (Documentation currency item 7, confidence 75): routed.** A code defect, not an owner decision: `StoreReferences` 108 and 169 parse release versions up to 999999999 and ignore a higher one, so the release after `v999999999` is written unparseable and every later release is `REJECTED`. Follow-up: a deliverable of the `git-store` container plan (HO-5): refuse the release that would exceed the bound, with a test.
  - **HO-11 (Documentation currency items 1, 2, 3 and 14 = PLAN-30 follow-up (a), the operator's answer "2"): decided, the code changes for all four.** (1) `GitIdentity.abbreviate`, `lookup`, `resolution`, `candidates` return a `GitResult` instead of `throws IOException` (API change before 0.1.0): `git-core` container plan. (14) a stage definition that is not a split object property is a `MALFORMED` result at load, not an `IllegalArgumentException` (`DocumentTransitions` 184, 190): `git-forms` container plan. (2) `git-forms` checks a person field against the directory and answers `INVALID` for an unknown pseudonym: `git-forms` container plan, which then reads the person directory at save time (the edge goes through the `PersonDirectory` interface of `git-store`, no new reactor edge). (3) `git-store` takes the author pseudonym from the selected `PersonDirectory` on every save: `git-store` container plan, the largest of the four. The `NOTE:`s under GDR-GEN-3, GDR-CORE-11 and GDR-STORE-19 go with the code. Confidence in the order: (3) before (2), because (2) needs the store's lookup.
  - **HO-12 (PLAN-30 follow-up (b), GDR-GEN-5 EasyMock, the operator's answer "2"): decided, adopt EasyMock everywhere.** The operator's answer is the owner's approval of `org.easymock:easymock` in test scope for `git-store`, `git-forms`, `git-timestamp` and `git-directory` (version from `cui-java-parent`, declared as in `git-core/pom.xml` 76-80, with the approval comment of 2026-12-07). Each module's container plan (HO-5) declares it and converts the hand-written test doubles where EasyMock fits; a double that is a real in-process implementation (the RFC 3161 authority on `HttpsServer`, the `git-testing` fixtures) stays. When all four have landed, `general.adoc` 29-31 drops "met in part" for GDR-GEN-5 (documentation plan). GDR-STORE-21's untested case (the large base behind a small delta blob) goes into the `git-store` container plan as a test.
  - **HO-13 (Documentation currency item 6, the `PersonDirectory` interface, the operator's answer "1 (but no deprecation, plain removal)"): decided.** `PersonDirectory` becomes read-only: `save`, `saveUnbound`, `unbound`, `bind` and `erase` are removed from the interface outright, no deprecation step (before 0.1.0, no consumer to protect); the attested writes and the first login stay on `GitPersonDirectory` with `DirectoryOutcome`. Follow-ups: the `git-store` container plan removes the methods and their Javadoc; the `git-directory` container plan drops the refusing overrides (the attested methods keep their names); the documentation plan updates ADR-0006, GDR-DIR-3 and the `git-store` and `git-directory` guides (writing needs the concrete directory). Order: the `git-store` removal and the `git-directory` overrides land in one plan or `git-directory` first, so the reactor never breaks.
  - **HO-14 (Documentation currency item 9, GDR-NFR-4, the operator's answer "2"): decided, the text changes.** GDR-NFR-4 is reworded: every module except `git-testing` must ship the reflection and resource metadata it needs in `META-INF/native-image`; whether it works in a native image is verified by the consumer that builds one. No native job in this repository. Follow-up: the documentation plan (`general.adoc` 337-345, the native-image layout of `git-core/doc/design.adoc` and each module's GDR-NFR-4 section).
  - **HO-15 (Documentation currency item 12, the catalog write path, the operator's answer "1"): decided.** `git-directory` provides a validating catalog check (a `SaveStep` or check an application plugs into its catalog saves on the `MAIN` collection) that refuses, as `MALFORMED` before the commit, a deleted entry (retire, never delete), an unknown team `parent` and a parent cycle, reusing the check `Catalogs` applies on read. No catalog write API. Follow-ups: the `git-directory` container plan; the documentation plan closes open question 2 of `directory-and-catalogs.adoc` (205-208) and rewrites 73-79 and GDR-DIR-1's "not enforced" wording.
  - **HO-16 (PLAN-30 follow-up (c), the three code-only log assertions, the operator's answer "1"): decided.** Every module (`git-core`, `git-store`, `git-forms`, `git-timestamp`, `git-directory`; `git-testing` logs nothing) gets one plain code test over its `LogRecord` holder: identifiers unique and each within the range of its level. It reads no document (the 2026-12-04 rule holds). Follow-up: one test class in each module's container plan; the earlier `GIT_STORE-6`, `-110`, `-113` pins are covered by the uniqueness and range checks.
  - **HO-17 (Watch "committed architecture inventory", the operator's answer "1"): PR #113 merged through the merge queue as `cb00a8b` (checks: `build / conclusion` pass, no review threads, Sourcery pass), watch retired.**
  - **HO-18 (Watch, the shared-surface rule, the operator's answer "1"): decided.** The "Current state" paragraph of `AGENTS.md` (line 37, about 120 lines, all six modules; `general.adoc` and `doc/README.adoc` carry no state lines any more, re-read 2026-12-07) is split into one paragraph per module under its own sub-heading, so the per-module container plans touch disjoint lines. Follow-up: the documentation plan, first in order so the container plans start on the split; the watch is retired when it lands.
  - **HO-19 (Watch "`-Ppre-commit` may rewrite files no plan changed", the operator's answer "1"): kept, settled by the first container plan.** Every container plan's spec carries the Done-when "`verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one"; the first landing that reports none retires the watch, one that reports some confirms it (then a pinned recipe or a chore PR on the operator's word).
  - **HO-20 (Open Defect "PLAN-28's fourth in-code Sonar suppression", the owner's answer): decided, a new rule and one plan.** The owner rejected approving the suppression and rejected catching `RuntimeException` as well: **"Catching / throwing a throwable / Exception / RuntimeException is always a bug if not in framework code. Make it a single plan to analyze and handle this correctly. The plan needs to understand what can go wrong and document the corresponding exception."** STANDING RULE from 2026-12-07 for every spec, fold and review of this epic. Staged as **PLAN-35-exception-handling** (WS-07, six deliverables at the split guard, unsplit on the owner's word "a single plan"): the 33 broad catch sites at `cb00a8b` in all six modules, the rule into `AGENTS.md` Conventions, the extension interfaces' `@throws` contracts, a "Failure analysis" section per module design; which sites are framework code is the owner's answer at refine; the isolation wording of GDR-STORE-10 and `general.adoc` 200-201 changes only on the owner's word. Sequencing: PLAN-35 runs alone and first; the container plans of HO-5 and the documentation plan of HO-18 are staged after it lands. Emitted only on the operator's word.
  - **HO-21 (Watch "PLAN-17's Sonar issue java:S2143", the owner's answer "use SuppressWarnings at code level"): decided.** `TimeStampTokens` (the `Date` of `Date.from(at)` at 770 and `parameters(..., Date)` at 807, forced by `X509Certificate.checkValidity(Date)` and `PKIXParameters.setDate(Date)`) gets `@SuppressWarnings("java:S2143")` on the narrowest element, with a comment naming the two JDK signatures. Follow-up: folded into PLAN-35 deliverable 5, which edits `TimeStampTokens` anyway; the watch retires when PLAN-35 lands and Sonar reports the key closed.
  - **2026-12-07, the owner's answers for PLAN-35 (given in the PLAN-35 session; recorded here, the running spec is not edited):** only the raw types `Throwable`, `Exception`, `RuntimeException` (and `Error`) count; `throw new IllegalStateException(e)` or any other specific type, even wrapping a checked exception, is fine and not a broad throw (this narrows the spec's Objective item 2 and its broad-throw hypothesis). Framework code: `CloneSchedules` runners and `ListenerDispatch`/`StoreEvents` are NOT framework code; `LocalRepositoryExtension` (`git-testing`) IS. PLAN-35's landing is analysed against these answers.
- 2026-12-08 — **PLAN-35 landed and is analysed** (PR #118, `d3d2fff`, `landings/PLAN-35.md`): all six deliverables shipped; HO-20 resolved and HO-21 retired. Its layer-3 majors (L3-1 to L3-4) wait for the operator's word and go to `libraries-iteration-2`, since this epic closes next.
- 2026-12-08 — **handle-open (threshold 70, the operator's argument; operator: "do so … handle-open, auto-decide with 70%+")**: inventory over four sources — Open Defects 21 (19 already decided), Watches 7 (all already decided), operator questions 4 (the resume anchor's PLAN-35 routing and the three owed rows of `owner-register.md`), residue 0 beyond those entries; no source unreadable. 5 items, all decided by the orchestrator:
  - **HO-22 (defect "PLAN-35's layer-3 findings", 80 %): routed to `libraries-iteration-2`.** The four majors share one design question — what the libraries do instead of containing a callback's exception — across `git-store` and `git-directory`; `PLAN-03` already holds six deliverables, so they get their own plan there: L3-1, L3-2, L3-3, L3-4, L3-5, L3-7, L3-8 and L1-1 (the GDR-STORE-9, -10 and -15 wording, on the owner's word). The minors fold into the container plans: `PLAN-02` deliverable 3 (L3-10, the untested I/O catch of `rollBackBeforeUnexpected`), `PLAN-03` deliverables 3 and 5 (L3-6, L3-9, L3-12; the `ClassCastException` commit shape through `SignatureVerification`), `PLAN-04` deliverable 4 (L3-11; the restore Javadoc of `TransitionSave`/`DraftStaging`), `PLAN-05` deliverable 1 (the `CertificateParsingException` and `DerException` branches of `TimeStampTokens`), `PLAN-01` deliverables 1 and 6 (`AGENTS.md` naming `CommitParsing` and `StoreEvents.Emission`; the `finally` wording of the `Catalogs.attach` row). Re-read this run: the four majors at their lines (`landings/PLAN-35.md`), the six container specs' deliverables. Follow-up: staging the new plan — the operator's word "do so" of 2026-12-08.
  - **HO-23 (defect "PLAN-35's landing is incomplete at four keys", 75 %): retired.** Account: `review-gate --pr-number 118` re-read 0 unresolved threads, 0 body findings, 0 handled; Sonar `gate-status` for PR #118 `OK` (new reliability, security, maintainability rating 1, new coverage 94.7 %) and `hotspots` 0, both re-read 2026-12-08; the open-issue count alone stays unmeasured (the REST `search` returns issues without their status, and `read_open_issues` answers `undecidable`), the lane's own count was 0, confirmed. The missing producer of the four keys is plan-marshall's, carried by the plan's lessons 2026-12-08-09-001..006.
  - **HO-24 (questions: the three owed rows of `owner-register.md` — the S4449 suppressions of `StoreConfiguration`, `GIT_STORE_REQUIRE_CROSS_CHECKS`, the 0.1.0 release; 90 %): carried, still open.** This epic closes, so the rows move unchanged to `libraries-iteration-2/owner-register.md`; the S4449 suppressions still stand at `d3d2fff` (`StoreConfiguration.java` 317, 337, 372, re-read). None is answered here: they are the owner's.
- 2026-12-07 — **Leftovers handed to the successor epic `libraries-iteration-2`** (operator: "prepare the next orchestrator. It should consist of all leftovers of this one and some new topics"). The HO-5 container plans and the documentation decisions are staged there as PLAN-01 (documentation, Claude Code direct) and PLAN-02 to PLAN-06 (one per module); its specs read this epic's § Decisions and § Open Defects by path. This epic keeps PLAN-35 until it lands and is analysed, then closes; the entries here stay the record the successor's specs point at.

## Open Defects

- **PLAN-35's layer-3 findings** (2026-12-08, `landings/PLAN-35.md`; no blocker, four majors; [decided handle-open 2026-12-08: HO-22, routed to `libraries-iteration-2` — Decisions § 2026-12-08 handle-open]; this epic closes, so they go to `libraries-iteration-2`):
  each major is the documented consequence of "the store isolates no callback", so the question is what the library does instead.
  L3-1 `StoreIndex` 463-490: one document whose contributor throws blocks every later save, release and fetch (the whole refresh publishes nothing and is retried and throws each time).
  L3-2 `GitPersonDirectory.refresh` 509-516 and `Catalogs.refresh` 282-289: an unchecked exception of `load()` escapes before `markStale()`, so stale roles, persons and erasures are served as current (fail-open; the old code answered `UNAVAILABLE`).
  L3-3 `CloneSchedules` 152-158 and 242-244: an exception ends the periodic fetch or anchoring silently; `FetchSchedule`/`AnchorSchedule` expose only `cancel()`, so the caller cannot learn it ended (tension with GDR-STORE-9 and -15, L1-1).
  L3-4 `ExplicitSave` 396-398 with `StoreEvents.Emission`: a listener exception after a pushed save or release replaces the result, so the caller loses the commit id (and a numbered entry's allocated key).
  Minors L3-5 to L3-12 and L1-1 (GDR-STORE-9/-10/-15 wording) are in the landing record with their candidate plans (`libraries-iteration-2` PLAN-01, PLAN-03, PLAN-06 and the other container plans).
- **PLAN-35's landing is incomplete at four keys** [decided handle-open 2026-12-08: HO-23, retired — Decisions § 2026-12-08 handle-open] (2026-12-08, inbox `plan-35-exception-handling-001.md`, `landing-check` `complete: false`): `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled` re-read by `review-gate` as 0/0/0; `sonar_open_new_issues` stays **unknown** (the Sonar read returned `undecidable`, `head_revision_unavailable`). A producer gap in plan-marshall (no finalize step records them), not a defect of the plan.

> ↪ Relocated to `settled.md` § "Open Defects retired — PLAN-03, PLAN-19, PLAN-04, PLAN-06 and PLAN-12 (closed by PLAN-19, PLAN-20 and PLAN-23)" — the entries for PLAN-03, PLAN-19, PLAN-04 and PLAN-06 (marked Retired)
> ↪ Archived to history.md § "Open Defects closed — PLAN-07, PLAN-08, PLAN-09, PLAN-10, PLAN-11 and PLAN-23 leftovers (shipped by PLAN-22 and PLAN-14)" — PLAN-22 (PR #76) shipped deliverables 1 to 4 and PLAN-14 (PR #81) deliverable 5; the residues went to PLAN-25, PLAN-24 and PLAN-29, all shipped
> ↪ Relocated to `settled.md` § "Open Defects retired — PLAN-03, PLAN-19, PLAN-04, PLAN-06 and PLAN-12 (closed by PLAN-19, PLAN-20 and PLAN-23)" — the entry for PLAN-12 (marked Closed)
> ↪ Archived to history.md § "Open Defects closed — PLAN-20, PLAN-13, PLAN-22 and PLAN-14 routings (shipped by PLAN-24, PLAN-25 and PLAN-29)" — every routed item shipped with its plan; what stayed open is carried by the PLAN-24, PLAN-25 and PLAN-29 entries (L3-10 there)
> ↪ Archived to history.md § "Open Defects settled — incomplete landing records of PLAN-01 to PLAN-34" — each landing was reconciled as far as it went and the producer gaps were routed to plan-marshall; owed facts copied to owner-register.md
- **PLAN-17's code defects and test gaps, routed 2026-11-25** (`landings/PLAN-17.md`): L2-1 (major, the core verification rules have no test that can
  [decided handle-open 2026-12-07: HO-1, retired — Decisions § 2026-12-07 handle-open]
  fail), L2-2, L2-3, L3-1 to L3-4, L3-6, L3-7 and L1-1 are **PLAN-26**; L3-5 (the unbounded read of a stored proof) went to PLAN-25 and is **closed**: PLAN-22 bounded every blob read
  on 2026-11-25 (re-read in `git-store` main), and PLAN-26 deliverable 2(e) keeps only the provider's own bound. Each other item stays open until its plan ships.
- **PLAN-26's layer-3 and layer-2 findings** (2026-11-30, `landings/PLAN-26.md`; all minor, none fixed inline, **awaiting the operator's word to stage**; no staged plan is a `git-timestamp` plan): L3-1
  [decided handle-open 2026-12-07: HO-5, routed to the `git-timestamp` container plan — Decisions § 2026-12-07 handle-open]
  `Rfc3161AnchorProvider.from` (137) builds the transport eagerly and `SharedHttpClient.defaultContext` (117-124) throws `IllegalStateException` when the JVM default `SSLContext` cannot initialise, so `from` throws
  although it is documented to return a result (re-read); L3-2 `Rfc3161VerifyTest` 1227 asserts a JDK behaviour (observed on OpenJDK 25.0.3 only) with no `assumeTrue` guard (re-read); layer 2: `ProductionTransportTest`
  is coupled to the class-path surefire run, and a self-issued signer signed by another key is now `UNTRUSTED` even when listed (documented, tested, not in the spec); not shown by reading: the Java 21 behaviour of the
  self-issued path validation, which only CI shows. The items of the PLAN-17 entry above that this plan names (L2-2, L2-3, L3-1 to L3-4, L3-6, L3-7, L1-1) were traced to code and to tests by the leaf; they are NOT yet
  judged resolved here and stay until a `handle-open` pass reads them one by one.
- **PLAN-28's layer-3, layer-2 and layer-1 findings** (2026-11-30, `landings/PLAN-28.md`; no blocker, no major, **awaiting the operator's word to stage**): `git-forms` — L3-1 `TransitionCall.commitAttestation` forwards an
  [decided handle-open 2026-12-07: HO-5, routed to the `git-forms` and `git-store` container plans — Decisions § 2026-12-07 handle-open]
  attestation the caller already marked `verified` for a transition that ran no verifier, so "git-forms marks only after VERIFIED" is false for a pre-marked one (re-read); L3-2 the verifier runs before the
  store checks the attestation, so a malformed one ends `MALFORMED` after a verification and a state draft; L3-3 the verifier runs after `writer.fetch()` on a resumed release (re-read; the spec's own ordering
  cannot hold literally); L3-6 the store re-reads `trailers()` on each save of one transition. `git-store` — L3-4 `IdentityTrailers.check` (204) copies the caller's list outside the isolating `try` (re-read); L3-5 U+2028, U+2029
  and U+202A to U+202E are not refused (re-read); L3-7 a caller message with a `---` line hides the trailers from `git interpret-trailers` (pre-existing). Layer 2: the evidence trailer has no test on a stale-output
  rewrite save or a resumed release; the fixture `Auth-Method: mfa` (`DocumentTransitionsTest` 125, `IdentityVerificationTest` 442-446, `TransitionSecretsTest` 105) names a method of authentication against the
  spec's standing constraint (re-read); `Rfc3161AnchoringTest` was edited and is not in the narrative. Candidates by content: PLAN-29 (`git-forms`) for L3-1 to L3-3 and the fixtures, PLAN-25 (`git-store`) for L3-4, L3-5 and L3-7.
  **Update 2026-12-01:** PLAN-29 shipped without folding any of them (it was running and frozen); its landing resolved L3-3 (`TransitionRunner.resume` verifies before it fetches, re-read). L3-1, L3-2, L3-6, the fixtures and the `git-store`
  items L3-4, L3-5, L3-7 stay open and have no staged plan by content (PLAN-27 adds stages), so they wait for the operator's word.
- **PLAN-28's fourth in-code Sonar suppression** (2026-11-30): the merged code carries four (`TransitionRunner` 217 `S1181` and 220 `S2583`, `IdentityTrailers` 162 `S1181` and 166 `S2583`); the operator selected three
  keys (`AaIr_HQ23m9LShut72fd`, `AaIr_HQ23m9LShut72fb`, `AaIr_HR53m9LShut72fk`); the fourth has no recorded selection. Needs the operator's word (same class as the open item on the PLAN-14, PLAN-17 and PLAN-22 suppressions).
  [decided handle-open 2026-12-07: HO-20, superseded by the owner's rule (no broad catch outside framework code); PLAN-35-exception-handling staged — Decisions § 2026-12-07 handle-open]
  [**Resolved 2026-12-08** by PLAN-35 (PR #118, `d3d2fff`): no `java:S1181` suppression is left; the remaining `NOSONAR` are `java:S2583` — `landings/PLAN-35.md`]
- **PLAN-25's layer-3, layer-2 and layer-1 findings** (2026-11-30, `landings/PLAN-25.md`; no blocker, no major, **awaiting the operator's word to stage**; no staged plan is a `git-store` plan, PLAN-29 and PLAN-24 are running and frozen):
  [decided handle-open 2026-12-07: HO-5, routed to the `git-store` container plan — Decisions § 2026-12-07 handle-open]
  L3-1 (minor defect, re-read) `DocumentRelease` 308-310 with `movedOn` 726-735: the tag-only recovery computes `branchMovedOn` from the fetched tip, not the pin, so a pinned release of B whose earlier incomplete release already
  holds B, with a later save C on the branch, returns `branchMovedOn=true`; `git-forms` `TransitionSave` 159 then reports `SAVED_NOT_RELEASED` for a released state, and the next retry pinned to B ends `CONFLICT`
  (`checkedAndWritten` 332); L3-2 the lease pause holds the shared maintenance lock (and the draft lock) up to 94.26 s, which may queue every other writer behind a pending `expireDrafts` (not shown by reading); L3-3 `close`
  does not stop a sleeping retry (not shown by reading); L3-4 the new JGit claims name 7.8.0 while the build resolves 7.8.1 (`pom.xml` 46, whose comment at 42 also says 7.8.0). Layer 2: L2-1 GDR-STORE-6 *Rejected*
  (`git-store.adoc` 595) says "the clone holds no tag" without the best-effort caveat of 556-563; L2-2 the Javadoc of `StoreClone.close` and `StoreWriter.close` does not say that close waits for no save, release, draft write or
  expiry (2(j) is done in the specification only); L2-3 2(h) answered "open"; L2-4 the `StoreConfiguration` Javadoc (266-270) says the expiry "never throws"; L2-5 no test for a gitlink on the changed-since-applied path.
  Layer 1: the Done-when "a test that fails at `c22700a`" cannot hold for deliverable 1 (option A is a decision), and premise 2(j) was partly stale. The four advisory notes the landing left open (a Javadoc
  overstating coverage in `DebugRecordReferencesTest`, the missing interrupted-pause `REJECTED` row in the GDR-STORE-3 save table, the hard-coded 94.26 s bound in the `StoreWriter` Javadoc, the copied CI pin in GDR-STORE-14)
  belong with these. The five `.plan/project-architecture` files committed by the finalize refresh are explained by no deliverable (the empty-`skills_by_profile` watch).
- **PLAN-29's layer-3, layer-2 and layer-1 findings** (2026-12-01, `landings/PLAN-29.md`; no blocker, no major, **awaiting the operator's word to stage**; no staged plan fits: PLAN-27 adds stages, PLAN-24 and PLAN-15 are running and frozen):
  [decided handle-open 2026-12-07: HO-5, routed to the `git-forms`, `git-core` and `git-store` container plans; L3-10 put to the operator — Decisions § 2026-12-07 handle-open]
  [decided handle-open 2026-12-07: HO-9, L3-10 by the operator: bound depth × chain at parse time, into the `git-forms` container plan — Decisions § 2026-12-07 handle-open]
  **L3-10 / L3-1 (the owner's decision)** `SchemaValidator.validate` overflows the stack at data depth 128 under a chain of 127 in-place references inside `dev.harrel:json-schema` 1.9.1, and `StoreEvents.rethrowIfFatal`
  222-231 rethrows a `VirtualMachineError`, so `writer.save` propagates an `Error` where the project rule says results (re-read the rethrow; the lane pinned the defect with `NestingDepthTest.validateDepthTimesChainOverflows` 345 and did
  not fix it): bound depth x chain at parse, validate on a larger stack, or change the library; **L3-2** `RepositoryReader.history` 257-289 (`git-core`) visits the whole ancestry without a tree filter, per due document and per resumed
  release (re-read; timing not shown); **L3-3** the numbered-entry resume cannot release a cycle byte-identical to the highest version, `git-store` `DocumentRelease` should record the released source commit (a `git-store` item, with the
  PLAN-25 leftovers); **L3-4** `KindConfiguration.normalisedRemote` 328 does not conflate a relative with an absolute path, `//` or `..` segments, a symlink, a host alias or `https` with `ssh`, and `git-forms.adoc` 158 says "however each
  spells the remote" (re-read); **L3-5** a new `@SuppressWarnings("unchecked")` at `SchemaValidatorPreparationTest` 116 against `git-forms.adoc` 63 "holds no `@SuppressWarnings`, its tests included" (re-read; the sentence was already false
  for `main`); L3-6 one undecodable document ends the listing (decided; the Javadoc says "the owner's decision", the specification "the operator's", no record in the repository); L3-7 merge topology and a rewritten tip untested. Layer 2:
  L2-1 the lane's `deliverables_met=4` is overstated on two Done-when criteria (failing at the base shown by reading only, no mutation named; re-read the squash message; the same shape as PLAN-25 L1-2); L2-3 a release of version 1 whose tag
  is missing is not shown to be covered; L2-4 `DeadlinesTest.historyWalkCost` measures a replica of the paging loop (re-read 570-580); L2-5 the retired-entry assertion of `TypedLinkCheckTest` 322 asks the fixture's own map (re-read);
  L2-6 `NotPerformed` gained a component (a consumer note for Audit-Notary); L2-7 `System.out` in three tests may draw a Sonar S106. The two Sonar-relevant leftovers belong with the open suppression item.
  **PLAN-28's L3-3 is resolved** by this landing (`TransitionRunner.resume`, re-read).
- **PLAN-24's layer-3, layer-2 and layer-1 findings** (2026-12-01, `landings/PLAN-24.md`; no blocker, no major, **awaiting the operator's word to stage**; no `git-core` plan is staged, PLAN-24 shipped): `git-core` — **L2-1** the lane's narrative that a worktree
  [decided handle-open 2026-12-07: HO-5, routed to the `git-core` container plan — Decisions § 2026-12-07 handle-open]
  commit no longer stages the index before an unresolvable-path failure is not borne out: `commit()` is unchanged (`git add` runs before `unstageLinkedRoots`, re-read) and the staged index of a failed commit is an owner-accepted limit in `git-core.adoc` 925-933,
  untested (**L3-4**); **L3-1** `checkAgainstTree` ignores the deletes of the same write, so a case-only change takes a delete-only and a put-only commit (re-read); **L3-2** the fold maps the dotless `ı` onto `i` (false duplicate, re-read), depends on the
  JDK's Unicode tables and its cost is unmeasured; **L3-3** the `Delete(a)` exemption compares by key, not by spelling (not shown); **L3-5** one unreadable registered worktree now fails every add, remove and commit (re-read); **L3-6** `failed to update ref` is
  treated as a lost race although the documents say Git answers a generic failure with it, so a permanent failure can be retried up to `save.max-attempts` (re-read); **L3-7** the new JGit claims name 7.8.0 while the pom resolves 7.8.1 (joins PLAN-25 L3-4);
  layer 2: 2(g) bounds the reader's size, not its depth, 2(f) is a prose recipe, `releaseOutcome` uses the production predicate as its oracle, the loop tests assert JDK exception class names and `inaccessibleDirectoryFails` can skip silently,
  `LostRaceSpecificationTest` misses the `RepositoryOperations` Javadoc, the stale-lock sentence and `AGENTS.md` and needs the repository tree, three methods lost `private`/`final` for a test, `git~1` has no merger test; `git-store` — **L2-9** the
  `ExplicitSave` 590 comment names two causes of `LEASE_REFUSED` for six wordings (re-read); `git-testing` — **L3-8** the exported extension now needs JUnit Jupiter 5.12 or later at the consumer (not shown). Layer 1: the Done-when asks for a failing-at-base test
  for items the spec allows as a record (the same shape as PLAN-25 and PLAN-29), the owner decisions are evidenced by the documents' own sentences only and the stale-lock limit carries no owner date.
- **AGENTS.md says "CI builds on Java 21 and 25"** (225) while `.github/project.yml` 15 sets `java-versions: ["21","25","27"]` (2026-12-01, re-read both); the JDK 27 build failed two new PLAN-24 tests. The sentence is this repository's, the matrix is the owner's: needs the operator's word on which one changes.
  [decided handle-open 2026-12-07: HO-2, retired — Decisions § 2026-12-07 handle-open]
- **PLAN-15's layer-3 and layer-2 findings** (2026-12-01, `landings/PLAN-15.md`; no blocker, no major, **layer 3 awaits the operator's word to stage**; the layer-1 and layer-2 findings are folded into PLAN-16): **L3-1** a team parent cycle of two or more teams is accepted
  [decided handle-open 2026-12-07: HO-4, retired in part, residue moved — Decisions § 2026-12-07 handle-open]
  (`CatalogSnapshot.checkParents` 337-351 refuses only the self-parent and a missing parent; re-read), a consumer that walks `CatalogEntry.parent()` loops for ever; **L3-2** `erasures.yaml` is all-or-nothing (`PersonIndex.erasures` 176-210): one malformed item or duplicate
  pseudonym empties the file and every erased pseudonym resolves `NOT_FOUND` instead of former member; a pseudonym with a `persons/` file and an erasure item resolves to the member, which the specification does not state; **L3-3** a failed refresh keeps the previous index with a WARN and
  no retry until the next commit of `main` (`GitPersonDirectory.refresh` 261; `Catalogs.refresh`), so an erased person's entry is served from memory with no staleness signal; **L3-4** an unquoted YAML scalar that resolves to a number, boolean or null (`id: 2024`, `id: true`) makes the whole
  catalog unreadable and every save linking it `MALFORMED` (`CatalogSnapshot` 407); **L3-5** `GitPersonDirectory.heldInMemory` (345-360) grows by one entry per authority and subject pair that never binds, `attach()` does not check that the clone is the writer's, and a closed subscription leaves the instance stale yet attached;
  **L2-2** the number of files is unbounded (every new commit of `main` re-reads and re-parses every `persons/*.yaml` and catalog entry file). **Folded into PLAN-16 as its deliverable 5 on the operator's word of 2026-12-01** (PLAN-16 is staged, not yet running).
  The generated `.plan/project-architecture/git-directory/enriched.json` lists `internal_dependencies []` although the module depends on `git-forms`. `MainTip` 44 cites JGit 7.8.0 (7.8.1 resolves).
- **Documentation currency: items where the code, not the text, may be wrong, or the text cannot be settled without the owner** (2026-12-01, the analysis behind PLAN-30 to PLAN-33; each re-read at `a8a53a7` unless marked; PLAN-30 deliverable 2 puts each to the owner and does not change the requirement text to fit): **(1)** `GitIdentity.abbreviate`, `lookup`, `resolution` and `candidates` declare `throws IOException` (`GitIdentity.java` 150, 218, 260, 275; re-read) against GDR-GEN-3 and GDR-CORE-11
  "results instead of exceptions": change the code or the rule; **(2)** `FormsOutcome` 32 and `general.adoc` 381 say `INVALID` is raised by "a person field without a known pseudonym" and `git-forms` has no such check (re-read: no pseudonym handling in main); **(3)** GDR-STORE-19 says the author pseudonym of every save "must come from" the selected `PersonDirectory`, and `git-store` main never reads the selection (re-read: `git grep 'persons()'` empty; `Author` is caller-built);
  **(4)** GDR-STORE-3 bullet 1 says a save is "a squash merge in core ... as in GDR-CORE-6" while a save replays path-level edits and only `DocumentRelease` calls `InCoreMerger` (re-read), so a path changed on both sides overwrites unless `expectedBlobId` is given, where GDR-CORE-6 would conflict; **(5)** GDR-STORE-7 reads as automatic draft expiry, `expireDrafts(now)` is caller-driven and `drafts.expiry` is a required key with no effect until called;
  **(6)** GDR-DIR-3 needed the outcomes `ENTRY_REQUIRED` and `NOT_BINDABLE` and a prefill argument that `StoreOutcome` and the `PersonDirectory` methods do not have. **Settled by PLAN-16's landing (2026-12-02, re-read at `2036ac3`) without the owner:** the outcomes live in `DirectoryOutcome`, the first login is reachable only through the concrete `GitPersonDirectory` (`login`, `pseudonym`, `unbound`, `create`, `bind` with six arguments), the requirement text was rewritten ("the application keeps its own prefill", `git-directory.adoc` 236-256), and the interface methods `save`, `saveUnbound`, `bind` and `erase` of `PersonDirectory` answer `REFUSED`, so a consumer holding only the interface from `StoreProviders.select` cannot log a user in. **Owner decision:** accept that, or change `PersonDirectory` in `git-store` (a login and the five operations on the interface, `ENTRY_REQUIRED` and `NOT_BINDABLE` in `StoreOutcome`) — ADR-0006 and the `git-store` guide of PLAN-34 describe whichever stands;
  **(7)** the release version rule "`k` at most 999999999" has no test and `highest=999999999` makes the next release `v1000000000`, which the parser then ignores, so every later release is `REJECTED` (leaf, not re-read); **(8)** GDR-STORE-10 bullet 2 "a failing listener must not fail the save" is absolute but a `VirtualMachineError` propagates after the push (the same family as the open L3-10);
  **(9)** GDR-NFR-4 (native image) is not verified anywhere in this repository; **(10)** `git-core` has no log-catalogue test (the four other modules have), and no `git-testing` test names a `GDR-TEST` id; **(11)** `AGENTS.md` and GDR-GEN-2 say CI builds Java 21 and 25 while `.github/project.yml` sets 21, 25 and 27 (open item j); **(12)** the owner's question whether catalogs get a write path at all (no operation exists or is planned; "retire, never delete" is unenforced).
  The text defects (the `general.adoc` intro, the JGit 7.8.0 citations, the stale READMEs, ADR-0005's decision text, ADR-0008's YAML rationale, the concepts' open questions and many smaller ones) are in the scope of PLAN-30 and PLAN-33 and are listed there.
  **Added by the PLAN-27 landing (2026-12-01):** **(13)** `git-forms.adoc` 1004-1005 says "the checks read only the parts of the stages" while `StageChecks.tipData` (98-104) reads the document file and every split part of the tip, so an undecodable unrelated part refuses a stage operation as `MALFORMED` (re-read: text wrong, PLAN-30 moves the sentence and PLAN-34 writes the guide); **(14)** the stage rule "the part is a split object property" is enforced in `DocumentTransitions.Definition` as an `IllegalArgumentException`, not as a result and not at load (the operator's answer at the outline), against GDR-GEN-3 and the spec wording: change the code or the rule (the same family as item 1); **(15)** the comments of `CloneReader` 242 and 314, `KindConfiguration` 227 and `OutputCheck` 389 cite JGit 7.8.0 (7.8.1 resolves; code comments, not in PLAN-33).
  [decided handle-open 2026-12-07: HO-10, item 7 routed to the `git-store` container plan; items 1, 2, 3, 14 decided by the operator as HO-11 (code changes) — Decisions § 2026-12-07 handle-open]
  [decided handle-open 2026-12-07: item 6 as HO-13 (interface read-only, writes removed), item 9 as HO-14 (NFR-4 reworded), item 12 as HO-15 (validating catalog save step) — Decisions § 2026-12-07 handle-open]
- **PLAN-27's layer-3 and layer-2 findings** (2026-12-01, `landings/PLAN-27.md`; no blocker, no major, **layer 3 awaits the operator's word to stage**; no staged plan fits by content, the same container question as the PLAN-28 and PLAN-29 minors of `git-forms`): **L3-1** `TransitionSave.notSaved` (122-125) drops the result of `DraftStaging.restore`: a restore that ends `FAILED` leaves the staged `completion` and document file in the author's draft, the next ordinary save is `INVALID` at `/<part>/completion` and `reopen` is refused, with no log and no test; **L3-2** the restore captures the held file (`DraftStaging` 208) and reads the part (243) before the draft write (130), so an autosave of the same author in that interval is overwritten and the restore then uses the stale content (a window wider than the documented one); **L3-3** `StageChecks` 88 keeps `Map.copyOf(completion)`, so `at` and `by` of a `completion` can be committed in either order across JVM runs; **L3-4** `Workflow.refuseCycles` is quadratic and the number of stages is unbounded; **L2-2** no test covers a `VERIFIED` stage operation (the evidence trailer `Identity-Verification: performed` of a verified `complete` or `reopen` is unpinned); **L3-5** (info) `Deadline`, `Deadlines.Entry` and `VerificationRequest` changed their public constructors without a compatibility form (a consumer note for Audit-Notary, with `NotPerformed.allocatedKey`); **L3-6** (info) two stages may name the same narrative fragment, a stage operation runs in a released state, `reopen` ignores completed successors; **L3-7** (info) a same-second repeated `complete` is `Performed` instead of "already completed". Layer 1: the spec's "validated at load" is item 14 above.
  [decided handle-open 2026-12-07: HO-5, routed to the `git-forms` container plan — Decisions § 2026-12-07 handle-open]
- **PLAN-16's layer-3 and layer-2 findings** (2026-12-02, `landings/PLAN-16.md`; no blocker, no major, **layer 3 awaits the operator's word to stage**; the text findings are folded into PLAN-30, PLAN-33 and PLAN-34; the same container question as the PLAN-15 minors, now for `git-directory` itself, since PLAN-16 has shipped): **L3-1** `create` can write a new person under an erased pseudonym when a refresh publishes the erasure between `GitPersonDirectory` 930 and 937 (microseconds, one instance); **L3-2** an unchanged save or re-confirmation of an operator-extended entry writes an empty signed commit logged as `PERSON_SAVED` (1379, 1244, 1028); **L3-3** an erase of an entry another writer already erased answers `OK` where the spec says `NOT_FOUND` (`PersonSave` 344-349); **L3-4** a flow `[]` as `erasures.yaml` refuses every erasure `MALFORMED` while `PersonIndex` reads it as empty (`PersonYaml` 654-667); **L3-5** the per-attempt step lists, sizes, reads and hashes up to 10,000 entry files under the store's locks (`PersonSave` 590-599; the `SaveStep` contract says milliseconds); **L3-6** `attach` does not check the clone (408-409, the `git-store` accessor below); **L3-7** held pseudonyms never expire (a ceiling of 10,000, then `REFUSED` until `drop`); **L3-8** a failed refresh is stale with no retry until a later commit of `main`; **L3-9** whether the reader accepts every escape the emitter writes is not shown by reading; **L2-2/L2-3/L2-5/L2-6** the concurrency tests do not force a lost lease, the `SecureRandom` test does not pin the wiring, the capture does not assert author, committer and trailers, `PersonYaml.quoted()` escapes are untested; **L2-7** `MainTip.read` is unbounded over the whole tree; info: an unbound entry with no membership is read, memberships are not validated against the catalogs, authorization is the caller's, test seams in the production type, new JGit calls without a version citation; and the hand-written emitter `PersonYaml` (742 lines, ten review rounds) against the canonical `YamlWriter` (ADR-0008, PLAN-33).
  [decided handle-open 2026-12-07: HO-5, routed to the `git-directory` container plan — Decisions § 2026-12-07 handle-open]
- **Follow-ups PLAN-30 recorded, none staged except the text items** (2026-12-04, PR #104 body and `landings/PLAN-30.md`): *(a) open requirement defects, `NOTE:`d (owner's Q5 to Q7):* GDR-GEN-3 `FormsOutcome.INVALID` "a person field without a known pseudonym" has no check; `GitIdentity` declares `throws IOException`; GDR-STORE-19 "the author pseudonym of every save must come from it" is not enforced. *(b) met in part:* GDR-GEN-5 asks for EasyMock, four of six modules write their doubles by hand (adopt it, a dependency approval, or reword); GDR-STORE-21 (delta-stored commits, delta bases, the large base behind a small delta blob, the last untested). *(c) the reference check:* **VOID since PR #105** (the check is removed: the 8 accepted and 7 deferred gaps, L3-2 and L3-3 fall away); of this group only L3-1 stays open (no test feeds `SignatureVerification` a tag object above 16 MiB, a code test, not a document test). **Accepted loss** (finding 086): nothing fails automatically on a broken link, anchor or image, an unknown or gapped requirement id, a missing module `README.adoc` or `doc/`, an outcome table that differs from its enum, a lost-race listing that differs from the code, or a log-message catalogue that differs from its `LogRecord` holder. **Open for the owner:** three code-only assertions that read no document went with the catalogue tests (PR #105 body): no `LogRecord` identifier declared twice in `git-timestamp`, `git-directory` identifiers in the range of their level, and `GIT_STORE-6`, `-110`, `-113` pinned; restoring them as pure code tests is the owner's word. "Documentation currency" item 10 (a `git-core` log catalogue test) is void. *(d) text left for later* is folded into PLAN-33 and PLAN-34. *(e) other:* `ConcurrentWritersTest.tenWritersWithOwnClones` failed once in cleanup (`DirectoryNotEmptyException`), cause not established (the flake family of lesson `2026-11-22-21-001`); the change ledger holds one row naming a nonexistent commit. A code plan for (a) to (c) is the operator's decision.
  **Recurrence (2026-12-06, `docs-currency-001`, PLAN-33's finding, no new entry):** PLAN-33 reports the four (a) defects again with a `NOTE:` under each requirement (GDR-GEN-3 `FormsOutcome.INVALID` person field, GDR-GEN-3 `GitIdentity` `IOException`, GDR-STORE-19 author rule, GDR-STORE-21 met in part) and two open questions left in the concepts (a catalog write path, whether an unbound prefilled entry expires); PLAN-33 has not landed.
  **"Documentation currency" after PLAN-30:** items 1, 2, 3 stay open as (a); **4 and 5 closed** (the owner reworded GDR-STORE-3 and -7); **8 closed** (GDR-STORE-10 says a `VirtualMachineError` propagates); **11 closed** (`AGENTS.md` and the GEN-5 design name 21, 25 and 27); **13 closed** (the stage-check sentence corrected); 6 (PersonDirectory interface), 7 (release version 999999999), 9 (native image), 12 (catalog write path, PLAN-33 asks), 14 (the stage rule's `IllegalArgumentException`) and 15 (JGit 7.8.0 comments in `git-forms`) stay open.
  [decided handle-open 2026-12-07: (a) as HO-11, (b) as HO-12 (EasyMock in all modules, STORE-21 test); (c) as HO-16 (a log-holder code test per module) — Decisions § 2026-12-07 handle-open]
- **`slf4j-api` differs between what four modules test against and what their consumers receive** (2026-12-04, `domain-term-archunit-001`, **reported, not verified here**: it needs `dependency:tree`): ArchUnit 1.5.1 declares `slf4j-api` 2.0.19 and JGit brings 2.0.18; in `git-store`, `git-forms`, `git-timestamp` and `git-directory` ArchUnit's path is the nearer one, so those modules build and test against 2.0.19 while consumers receive 2.0.18; `git-core` and `git-testing` stay on 2.0.18. The reported remedy, not tried, is an `slf4j-api` exclusion on ArchUnit in those four POMs. The owner was told and said "land it": no decision taken. **2026-12-04, the owner: "set the newer version in the dependency management"** — verified by `dependency:tree -Dverbose` before (2.0.19 in `git-store`, `git-forms`, `git-directory`, `git-timestamp`, 2.0.18 in `git-core`, `git-testing`) and after (2.0.19 in all six); `slf4j-api` 2.0.19 managed in the root `pom.xml` on branch `chore/slf4j-api-version` (edited by the orchestrator session on the owner's direct instruction, `verify` green). **Landed on the owner's word "land it on main (use skip-bot-review)": PR #107, label `skip-bot-review`, all checks green on Java 21, 25 and 27 and Sonar build, merged through the merge queue as `4fc605b`.** The consumer side is unchanged: no module declares `slf4j-api`, so a consumer is expected to resolve JGit's 2.0.18 (Maven resolution, not tested with a consumer build), which now differs from all six modules' test class path.
  [decided handle-open 2026-12-07: HO-3, retired — Decisions § 2026-12-07 handle-open]
- **`git-store` has no accessor for the bare clone of a `StoreWriter`** (2026-12-01, a finding of PLAN-16, `plan-16-directory-login-lifecycle-001`): `GitPersonDirectory.attach(StoreWriter, Repository)` and `Catalogs.attach` cannot check that the repository passed is the writer's own clone; PLAN-16 documented it in `git-directory.adoc` § Wiring and built no check (the same family as PLAN-15's L3-5). A later `git-store` plan adds the accessor, then `git-directory` adds the check and removes the documented decision. No staged `git-store` plan fits: a container plan for the `git-store` leftovers (PLAN-24 to PLAN-29 minors and this) is the operator's decision. PLAN-34 names the caller's obligation in the `git-directory` guide.
  [decided handle-open 2026-12-07: HO-5, routed to the `git-store` and then `git-directory` container plans — Decisions § 2026-12-07 handle-open]
- **PLAN-34's layer-3 minors and the Done-when gaps** (2026-12-06, `landings/PLAN-34.md`, no blocker, no major, **no staged plan; a plan only on the operator's word**; all but L3-5 re-read at `2f97ad1`): *L3-1* the Javadoc of `GitStoreLogMessages.WARN.RELEASE_INCOMPLETE` (201-202) says a repeated release creates the tag, but `DocumentRelease.pushTag` also logs it for a tag the remote holds at another commit (comment-only; the plan left it to keep the reviewed head); *L3-2* `git-directory/doc/usage.adoc` 176 says an administrator changes an entry with `save(administrator, ...)`, the code refuses a bound entry (`entry: bound`, `GitPersonDirectory` 1209); *L3-3* `git-directory/doc/usage.adoc` 237 has a garbled cell ("A bound, a refusal of the module"); *L3-4* JGit 7.8.0 is still named in `pom.xml` 42 and in the Javadoc and comments of `git-core` (39 in `JGitRepositoryOperations`), `git-store` and `git-forms`, the item (e) of the currency list; *L3-5* (unverified, the leaf's reading) the new `SignatureVerification` Javadoc names `OutOfMemory` and omits `ExceedsByteArrayLimit`. The known documentation gaps the owner accepted are in the PR body (`git-core` linked-working-trees example and the worktree outcomes, `git-store` `StoreProviders` failure outcomes and the expire-drafts example, `git-forms` lay-out example, three `git-timestamp` tasks, `git-directory` resolve-persons example); the PR's claim that the `git-core` table lacks seven non-worktree outcomes is wrong (it has a row for each). Done-when not met at the merged head: the link check ran at an earlier head and not after `62a5c8c` and `df2978c`, and the Sonar security hotspots were not read (`unknown`, not 0); the merge was admitted on the operator's waiver. A container plan per module (the open item (b)) or a small fix plan would take L3-1 to L3-4.
  [decided handle-open 2026-12-07: HO-5, routed to the documentation and comment plan — Decisions § 2026-12-07 handle-open]
- **PLAN-33's layer-3 findings and the documentation items it left to the owner** (2026-12-06, `landings/PLAN-33.md`, no blocker, no major, **no staged plan; a plan only on the operator's word**; L3-1 to L3-5 re-read at `703fac7`): *L3-1* the four `NOTE:`s of GDR-GEN-3 (twice, one entry id for two defects), GDR-STORE-19 and GDR-STORE-21 say "Tracked as a follow-up plan in the orchestrator record ... entry", but the epic record holds them as open items with no staged plan (item (a) above); *L3-2* `git-directory/doc/design.adoc` 230-232 and 284-285 and `directory-and-catalogs.adoc` 143-145 say a refused or failed save leaves its local draft, but `PersonSave.onFetchedTip` ends four cases before any draft exists and the store schedules no draft expiry; *L3-3* `git-core/doc/design.adoc` 1334 says only JGit and JOL are managed in the root POM, the root POM also manages `snakeyaml-engine`, `json-schema` and `slf4j-api`; *L3-4* `storage-engine.adoc` 102 and ADR-0003 35 say a failed write of the applied-draft reference "is logged", it is a debug line without a `LogRecord`; *L3-5* GDR-GEN-5 states "must build test doubles with EasyMock" while four modules declare none (the existing item (a), now without a NOTE under the requirement). The plan's own "Left for the owner" list (draft retention of a refused bind, who runs draft expiry, five advisory code-review items and four Minor CodeRabbit items of round four, `docs-currency-022`) belongs with L3-2 and the container plans of item (b): five concrete documentation defects (a retry of `create`/`bind` that answers OK, the four no-draft cases, the NFR-3 test name `TransitionSecretsTest` missing from `git-forms/doc/design.adoc` near 1287, the two open-defect entry ids) for one small documentation plan on the operator's word. *Drained 2026-12-06:* `docs-currency-022` is a recurrence of these five items (kept here, no second entry); its rule, carrying advisory findings open at merge into a follow-up record, went to the plan-marshall lessons-routing inbox as `libraries-initial-implementation-199`.
  [decided handle-open 2026-12-07: HO-5, routed to the documentation and comment plan — Decisions § 2026-12-07 handle-open]

## Watches

> ↪ Relocated to `settled.md` § "Watches retired — the leftovers of PLAN-18, the merge authorisation, the draft reference names, the per-attempt hook, the PLAN-22 rebase" — the PLAN-18 leftovers (marked Retired, routed to PLAN-20)
- PLAN-19 and PLAN-04 both edited `doc/specification/general.adoc` and the state lists. — observed at PLAN-04's landing: its
  rebase conflicted by hand in four documents (`doc/README.adoc`, `AGENTS.md`, `README.adoc`, `general.adoc`), both sides kept; no
  re-verify signal. Recorded in Queue annotations (PLAN-04) for the next pairing. **Recurrence (PLAN-10, 2026-11-23, candidate message 012):**
  PLAN-10's `phase-5-execute` found `origin/main` advanced by PR #59 and the merge-tree probe reported conflicts in `doc/README.adoc` and
  `doc/specification/general.adoc`; one `2-refine` envelope was spent on the reconcile. Every plan of the epic edits the implementation-state lines of those
  two files and the "Current state" paragraph of `AGENTS.md`, so plans that run at the same time conflict there whatever their module. The gate
  predicted the pair (both declared those files), so the pairing was already known. Open question for the operator, not decided here: a
  shared-surface rule (serialise such pairs, or defer the state-line edit to a landing step) or one line per module. **Recurrence (PLAN-20,
  2026-11-24):** PLAN-20 was rebased at `branch-cleanup` onto PLAN-11 (which edits `AGENTS.md`, `doc/README.adoc` and `module-structure.adoc`); the rebase
  was content-clean but voided four head-bound verdicts and cost a second finalize pass (lesson `2026-11-24-07-008`); the operator accepted the same
  overlaps again for the next block (PLAN-13, PLAN-17, PLAN-22 on `AGENTS.md`, `general.adoc` and `doc/README.adoc`). Still the operator's open
  question. Open.
  [decided handle-open 2026-12-07: HO-18, one "Current state" paragraph per module in `AGENTS.md`, documentation plan first; retire when it lands — Decisions § 2026-12-07 handle-open]
- The committed architecture inventory `.plan/project-architecture/` still names the removed module `git-worktrees` (`_project.json`,
  `git-document-repository/enriched.json` and a whole `git-worktrees/enriched.json`) after PLAN-21 (`landings/PLAN-21.md` L2-4). It is
  derived data of the steward, not repository source, and `.plan/` was outside the plan's content search, so no Done-when is broken. —
  regenerate it with the plan-marshall architecture refresh (an operator or steward act, not a queue row); open until then. It can
  mislead module resolution (`manage-architecture which-module`) for paths of the merged package. PLAN-08's run raised the same gap
  from the other side: `git-store` has an undeclared-empty `skills_by_profile.implementation` and `.module_testing` (Q-Gate findings
  41262d and b4bc7f, accepted), so its tasks ran on persona skills only; the architecture refresh should enrich them (java-core,
  java-null-safety, javadoc, cui-logging; junit-core, cui-testing) or declare them minimal. PLAN-09 raised the same two findings again
  (Q-Gate 0f7b46 and 3f11a5, messages 001 and 002) and the orchestrator added the skills by hand: every `git-store` plan repeats it until
  the architecture refresh runs. PLAN-23 raised it for `git-forms` (Q-Gate a061c4 and 5af2f5, the operator accepted both, "no config
  change"), and the persona resolver reported `module_status=unreadable` for the module `documentation`: the same refresh settles
  `git-store`, `git-forms` and `documentation` at once, and every later `git-forms`, `git-directory` and `git-timestamp` plan will
  repeat the finding until it runs. PLAN-11 raised it for `git-store` again (Q-Gate findings 4ad387 and e95926, both accepted as informational, messages
  001 and 002 of 2026-11-23): the third `git-store` plan to do so.
  **2026-12-06:** the enrichment of all six modules and the root was re-run directly on the operator's word (`plan-34-module-docs-030`): responsibility,
  purpose, key packages, key dependencies and the general-dev, java and java-cui domains; `git-worktrees` is gone from the inventory and
  `manage-personas resolve` reports `module_status: resolved`. PR #113 carries it; retire this watch when #113 is merged.
  [decided handle-open 2026-12-07: HO-17, retired — PR #113 merged as `cb00a8b` on the operator's word — Decisions § 2026-12-07 handle-open]
> ↪ Relocated to `settled.md` § "Watches retired — the leftovers of PLAN-18, the merge authorisation, the draft reference names, the per-attempt hook, the PLAN-22 rebase" — the merge authorisation of PLAN-04's manifest and the draft reference names (both marked Retired)
- The first `git-core` consumer of `git-testing` (PLAN-02) ran on the class path; no module-path run exists anywhere in the
  [decided handle-open 2026-12-07: HO-6, retired — Decisions § 2026-12-07 handle-open]
  reactor (recorded in `git-testing.adoc`). — re-check when PLAN-06 adds the layering guard.

- The `pm-mcp-core` switch-over (`doc/clients/pm-mcp-core.adoc` § Order of the Switch-Over, step 2) follows the
  [decided handle-open 2026-12-07: HO-7, answered — Decisions § 2026-12-07 handle-open]
  0.1.0 release and is work in `~/git/pm-mcp-core`. Its open question 3 (JGit in the native image of `pm-mcpd`
  against the first SNAPSHOT) is also the only verification of GDR-NFR-4 until this repository has a native test lane.
  — re-check after the 0.1.0 release.
> ↪ Archived to history.md § "Watches settled — PLAN-07 to PLAN-17 module surfaces, and the PLAN-06 0.1.0 sequencing question" — every module exists, so its surfaces resolve; every plan has shipped, so the before-or-after-0.1.0 question is moot; the release itself is in owner-register.md
> ↪ Relocated to `settled.md` § "Watches retired — the leftovers of PLAN-18, the merge authorisation, the draft reference names, the per-attempt hook, the PLAN-22 rebase" — the per-attempt hook of PLAN-09 and the PLAN-22 rebase over PLAN-13 (both retired)
- **PLAN-17's Sonar issue java:S2143 needs a manual dismissal** (2026-11-25): key `AaIN1JmnF1H5L5GKrffy`, INFO, `TimeStampTokens` (`java.util.Date` is forced by `X509Certificate.checkValidity(Date)` and `PKIXParameters.setDate(Date)`; the leaf confirmed it by reading). Sonar refused the `falsepositive` transition twice with HTTP 400 and no reason (a plan-marshall defect, filed as `-089`), so it stays open on SonarCloud until the operator dismisses it on the page or the permission is fixed. PLAN-26 reads the count at its head. Retire when dismissed.
  [decided handle-open 2026-12-07: HO-21, suppressed in code with `@SuppressWarnings("java:S2143")` by PLAN-35 deliverable 5; retire when PLAN-35 lands — Decisions § 2026-12-07 handle-open]
  [**Retired 2026-12-08**: PLAN-35 landed the suppressions at `TimeStampTokens.java:845` and `:885` (re-read at `d3d2fff`) — `landings/PLAN-35.md`]
- **`-Ppre-commit` may rewrite files no plan changed** (2026-12-01, a lead from PLAN-24's message 023, `landings/PLAN-24.md`; **a third plan reports it** (PLAN-15, message 008, filed as lessons-routing 166; PLAN-27, message 016, amended into 166 revision 1: every `-pl git-forms -am` gate rewrote about 18 files outside the task in `git-core` and `git-store` tests and `git-forms` main and tests, and some rewrites are regressions: inserted `TODO: Use CuiLogger` markers, changed exception signatures, record-parameter indent lost): every whole-tree `verify -Ppre-commit` rewrote 4 test files of `git-forms` and 5 of `git-store`, restored by hand by the leaf, so the drift is on `main`; still not run by the orchestrator): the execute agent of PLAN-24 reports that every `verify -Ppre-commit` run rewrote `JGitRepositoryOperationsTest`, `NativeImageMetadataTest` and five `git-store`
  tests and reverted them by hand, which suggests `main` is not at the fixed point of the configured OpenRewrite recipes (or a recipe is not idempotent). The orchestrator runs no implementation build, so this is not verified here. Settle by one `./mvnw -Ppre-commit clean verify -DskipTests` chore
  PR on a clean `main` (the operator's word), or pin the recipe; retire when a second run on `main` rewrites nothing.
  **2026-12-04, apparently gone:** PR #105 reports a `verify -Ppre-commit` run that rewrote no file and PR #106 one that only reordered imports in the tests it had rewritten itself (both PR bodies, not re-run here); retire at the next landing that reports no out-of-footprint rewrite.
  [decided handle-open 2026-12-07: HO-19, kept; every container plan's Done-when carries the out-of-footprint check, the first landing settles it — Decisions § 2026-12-07 handle-open]
- **Generated descriptors under `.plan/project-architecture` are a shared hotspot** (2026-12-01, recurrence): PLAN-24's `architecture-refresh` committed descriptors of untouched modules and conflicted with PLAN-25's on four files (the operator dropped the commit); PLAN-25's landing carried five such files no deliverable explained. Filed as plan-marshall lesson message 160; the empty
  [decided handle-open 2026-12-07: HO-8, retired — Decisions § 2026-12-07 handle-open]
  `skills_by_profile` watch stays. Retire when a landing no longer carries descriptors of untouched modules.
<!-- end-condense-generation: 1 -->


## Close — 2026-12-08

**Vision as pursued.** The six modules of `doc/concepts/module-structure.adoc` exist on `main` (`git-core`, `git-testing`,
`git-store`, `git-forms`, `git-timestamp`, `git-directory`), built by 35 plans; the last, PLAN-35, applied the owner's
exception rule (PR #118, `d3d2fff`).

**Queue outcome** (live queue empty; all rows read from `queue/archive/`): 33 shipped, 2 closed unshipped
(PLAN-31 and PLAN-32 superseded), 0 parked.

| Plan | Slug | Status | PR |
|------|------|--------|----|
| PLAN-01 | git-testing-fixtures | shipped | 23 |
| PLAN-02 | git-core-import | shipped | 25 |
| PLAN-03 | git-worktrees-import | shipped | 30 |
| PLAN-04 | git-core-incore-write-cas | shipped | 35 |
| PLAN-05 | git-core-merge-read-notes | shipped | 37 |
| PLAN-06 | build-guards | shipped | 39 |
| PLAN-07 | store-module-registry-spi | shipped | 41 |
| PLAN-08 | store-drafts-save | shipped | 48 |
| PLAN-09 | store-release-index-listeners | shipped | 52 |
| PLAN-10 | store-signing-trailers-verify | shipped | 58 |
| PLAN-11 | store-anchoring-signed | shipped | 66 |
| PLAN-12 | forms-kinds-schema-layout | shipped | 54 |
| PLAN-13 | forms-output-workflow-stepup | shipped | 64 |
| PLAN-14 | forms-deadlines-links-numbers | shipped | 81 |
| PLAN-15 | directory-catalogs-persons | shipped | 95 |
| PLAN-16 | directory-login-lifecycle | shipped | 102 |
| PLAN-17 | timestamp-rfc3161 | shipped | 74 |
| PLAN-18 | leftover-fixes | shipped | 28 |
| PLAN-19 | git-worktrees-hardening | shipped | 31 |
| PLAN-20 | leftover-fixes-2 | shipped | 69 |
| PLAN-21 | merge-worktrees-into-core | shipped | 46 |
| PLAN-22 | store-hardening | shipped | 76 |
| PLAN-23 | forms-hardening | shipped | 59 |
| PLAN-24 | git-core-hardening | shipped | 94 |
| PLAN-25 | git-store-pinned-release | shipped | 90 |
| PLAN-26 | git-timestamp-hardening | shipped | 88 |
| PLAN-27 | forms-stages | shipped | 100 |
| PLAN-28 | identity-seams | shipped | 86 |
| PLAN-29 | forms-hardening-2 | shipped | 92 |
| PLAN-30 | docs-restructure | shipped | 104 |
| PLAN-31 | module-docs-core-store | superseded | — |
| PLAN-32 | module-docs-forms-directory | superseded | — |
| PLAN-33 | docs-currency | shipped | 111 |
| PLAN-34 | module-docs | shipped | 109 |
| PLAN-35 | exception-handling | shipped | #118 |

**Terminal resume-summary** (rendered by `orchestrator resume-summary` before the close):

```text
summary: "**Resume anchor**: RESTART HERE (2026-12-08). PLAN-35 SHIPPED (PR #118, d3d2fff) and analysed: landings/PLAN-35.md. No plan is live in this epic.
OPEN FOR THE OPERATOR: PLAN-35's four layer-3 majors (L3-1 poison contributor blocks the index; L3-2 directory refresh fail-open; L3-3 periodic schedules end silently; L3-4 listener exception loses the save result) and the minors: route them to libraries-iteration-2 (new git-store plan, or fold into PLAN-03/PLAN-06/PLAN-01) on the operator's word. owner-register.md items stay open.
NEXT ACTION: after the routing decision, close this epic (/plan-orchestrator close slug=libraries-initial-implementation), then land the ledger.
**Phase**: orchestrating
**Plan profile**: default
**Inbox (derived)**: 0 queued, 611 archived
**Archived**: 35 rows in queue/archive/, 35 files in plans/archive/ and 7 charters in workstreams/archive/
**Queue** (staged, in order):
- (empty)"
ordered_queue: "| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| — | (empty) | — | — | — | — |"
```

**Decision record.** `epic.md` § Decisions (preserved verbatim through the condense of 2026-12-08), the last entries being
the 2026-12-08 handle-open (HO-22 to HO-24).

**Carried forward as leads** (to `libraries-iteration-2`, none silently dropped):
- PLAN-35's layer-3 majors and kin → `libraries-iteration-2` PLAN-17-callback-failure-policy; its minors → PLAN-01 to
  PLAN-05 there (HO-22).
- The owner's rows of `owner-register.md` (S4449 suppressions, `GIT_STORE_REQUIRE_CROSS_CHECKS`, the 0.1.0 release) →
  `libraries-iteration-2/owner-register.md` (HO-24).
- Every earlier finding the 2026-12-07 handle-open routed (HO-5 container plans, HO-18 documentation) → PLAN-01 to PLAN-06
  there; their specs read this epic's `epic.md` and `landings/` by path, so this tree stays in place (closed, not archived).
- Restart-check at close: `registry_parity` not ready (plan-marshall registry pin behind the executor; a plan-marshall
  meta-repository act, not this repository's).

**Closing rationale.** Every plan has shipped or been superseded, no inbox message is live, no defect or watch is open
without a recorded decision, and the remaining work and owner questions live in the successor epic.

## Queue annotations closed at the archive (2026-12-08)

Moved verbatim from the condensed `epic.md` before the archive; the full entries are in generation 1 above.

Digest of history.md:230-407. No entry of this section is live: every plan has shipped (PLAN-35 last) and every remaining item was decided and routed to `libraries-iteration-2` or retired.
- PLAN-01 — First plan. Launch only after the ledger PR (`chore/orchestrator-ledger-init`) is merged, so its w… — closed; [closed: no live subject] — history.md:232-233
- PLAN-03 / PLAN-04 — Started side by side (git-worktrees vs git-core). Since the surface correction of 2026-1… — closed; [closed: no live subject] — history.md:234-237
- PLAN-04 / PLAN-05 — Each carries a deliverable 5 folded from the landing analysis of PLAN-02 (PLAN-04: code-… — closed; [closed: no live subject] — history.md:238-240
- PLAN-19 — Hardening of `git-worktrees` from the landing analysis of PLAN-03 (staged 2026-11-18). Depends on … — closed; [closed: no live subject] — history.md:241-244
- PLAN-06 — Last foundation plan. Shipped (PR #39, `e43c7e9`, `landings/PLAN-06.md`): it ran alone after PLAN-… — closed; [closed: no live subject] — history.md:245-247
- PLAN-07..PLAN-11 — Strictly sequential: all edit `git-store/`, which the surface reader cannot see until PLA… — closed; [closed: no live subject] — history.md:248-250
- PLAN-12 — Can start once PLAN-08 has landed, in parallel with PLAN-09..11 (multi-file overlap on `pom.xml`, … — closed; [closed: no live subject] — history.md:251-258
- PLAN-23 — `git-forms` hardening (staged 2026-11-22 on the operator's word, WS-03): both majors of PLAN-12 fi… — closed; [closed: no live subject] — history.md:259-265
- PLAN-08 — Shipped (PR #48, `c1e02fc`, `landings/PLAN-08.md`): the write path of `git-store` (41 paths, +7661… — closed; [closed: no live subject] — history.md:266-270
- PLAN-09 — Shipped (PR #52, `4a5eed5`, `landings/PLAN-09.md`): release with tag and repair, the in-memory ind… — closed; [closed: no live subject] — history.md:271-275
- PLAN-22 — `git-store` hardening (staged 2026-11-22 on the operator's word): PLAN-20's former deliverables 7 … — closed; [closed: no live subject] — history.md:276-279
- PLAN-10, PLAN-12, PLAN-13, PLAN-17 — Each opens with an owner decision on a third-party library; expect a qu… — closed; [closed: no live subject] — history.md:280-281
- PLAN-18 — Shipped (PR #28). It was the collection plan for the minor leftovers of PLAN-01; once started its … — closed; [closed: no live subject] — history.md:282-283
- PLAN-05 — Shipped (PR #37, `14269fe`, `landings/PLAN-05.md`). It ran alone after PLAN-04, so no rebase confl… — closed; [closed: no live subject] — history.md:284-285
- PLAN-04 — Shipped (PR #35, `c8feb0b`, `landings/PLAN-04.md`). PLAN-04 landed after PLAN-19 and its rebase co… — closed; [closed: no live subject] — history.md:286-289
- PLAN-07 — Shipped (PR #41, `9bdc5ba`, `landings/PLAN-07.md`), the first aspect-module plan: it created `git-… — closed; [closed: no live subject] — history.md:290-294
- PLAN-21 — Shipped (PR #46, `9e3cfb0`, `landings/PLAN-21.md`): `git-worktrees` is merged into `git-core` as t… — closed; [closed: no live subject] — history.md:295-300
- PLAN-20 — Second collection plan (staged 2026-11-19 on the operator's word): the layer-3 defects of PLAN-19 … — closed; [closed: no live subject] — history.md:301-328
- PLAN-11 — Shipped (PR #66, `b30ec14`, `landings/PLAN-11.md`, 37 files, +8591/-57): the anchoring engine, che… — closed; [closed: no live subject] — history.md:329-332
- PLAN-24 — `git-core` and `git-testing` hardening, the container plan of the epic for those modules (staged 2… — closed; [closed: no live subject] — history.md:333-337
- PLAN-14 — gained deliverable 5 on 2026-11-24 (PLAN-23's `git-forms` leftovers: the pointer-string amplificat… — closed; [closed: no live subject] — history.md:338-346
- PLAN-13 — Shipped (PR #64, `e38e079`, `landings/PLAN-13.md`): generated output, workflow and step-up per tra… — closed; [closed: no live subject] — history.md:347-351
- PLAN-25 — **SHIPPED 2026-11-30, PR #90 (`2f6c4c6`)**, analysed in `landings/PLAN-25.md`: no blocker, no majo… — closed; [closed: no live subject] — history.md:352-357
- PLAN-17 — Shipped (PR #74, `729ca28`, `landings/PLAN-17.md`): the optional module `git-timestamp` with the `… — closed; [closed: no live subject] — history.md:358-362
- PLAN-26 — `git-timestamp` container plan (staged 2026-11-25 under the routing rule, WS-05): the test gaps, t… — closed; [closed: no live subject] — history.md:363-366
- PLAN-27 — `git-forms` stages within a document (staged 2026-11-25 on the operator's answer, WS-03), from the… — closed; [closed: no live subject] — history.md:367-371
- PLAN-28 — identity seams (staged 2026-11-27 on the operator's word "stage and land", WS-02): an opaque `Atte… — closed; [closed: no live subject] — history.md:372-382
- PLAN-29 — `git-forms` container plan for the findings of PLAN-14's landing (staged 2026-11-28 on the operato… — closed; [closed: no live subject] — history.md:383-387
- PLAN-17 — Emitted on 2026-11-24 beside PLAN-13 (PLAN-11 shipped, so its dependency is met); the operator acc… — closed; [closed: no live subject] — history.md:388-390
- PLAN-22 — Released and emitted on 2026-11-24 on the operator's word, after PLAN-10's and PLAN-11's `git-stor… — closed; [closed: no live subject] — history.md:391-397
- PLAN-15 — Shipped (PR #95, `3c953fb`, `landings/PLAN-15.md`, 40 files, +6945/-57): the new module `git-direc… — closed; [closed: no live subject] — history.md:398-399
- PLAN-16 — Shipped (PR #102, `2036ac3`, `landings/PLAN-16.md`, 32 files, +8015/-400): the person life cycle o… — closed; [closed: no live subject] — history.md:400-400
- PLAN-30 — Shipped (PR #104, `bd259b2`, `landings/PLAN-30.md`, 98 files, +7469/-1594): requirements in `doc/r… — closed; [closed: no live subject] — history.md:401-401
- PLAN-34 — Shipped (PR #109, `2f97ad1`, `landings/PLAN-34.md`, 37 files, +3483/-280): `README.adoc`, `doc/usa… — closed; [closed: no live subject] — history.md:402-402
- PLAN-33 — Shipped (PR #111, `703fac7`, `landings/PLAN-33.md`, 34 files, +580/-355; the first PR #110 was clo… — closed; [closed: no live subject] — history.md:403-403
- PLAN-30, PLAN-33, PLAN-34 (PLAN-31 and PLAN-32 superseded) — **Documentation workstream WS-06** (staged 2026… — closed; [closed: no live subject] — history.md:404-406

## Open Defects closed at the archive (2026-12-08)

Moved verbatim from the condensed `epic.md` before the archive; the full entries are in generation 1 above.

Digest of history.md:629-741. No entry of this section is live: every plan has shipped (PLAN-35 last) and every remaining item was decided and routed to `libraries-iteration-2` or retired.
- **PLAN-35's layer-3 findings** — closed; [decided handle-open 2026-12-08: HO-22, routed to `libraries-iteration-2` — Decisions § 2026-12-08 handle-open] — history.md:631-637
- **PLAN-35's landing is incomplete at four keys** — closed; [decided handle-open 2026-12-08: HO-23, retired — Decisions § 2026-12-08 handle-open] — history.md:638-638
- **PLAN-17's code defects and test gaps, routed 2026-11-25** — closed; [decided handle-open 2026-12-07: HO-1, retired — Decisions § 2026-12-07 handle-open] — history.md:645-648
- **PLAN-26's layer-3 and layer-2 findings** — closed; [decided handle-open 2026-12-07: HO-5, routed to the `git-timestamp` container plan — Decisions § 2026-12-07 handle-open] — history.md:649-655
- **PLAN-28's layer-3, layer-2 and layer-1 findings** — closed; [decided handle-open 2026-12-07: HO-5, routed to the `git-forms` and `git-store` container plans — Decisions § 2026-12-07 handle-open] — history.md:656-665
- **PLAN-28's fourth in-code Sonar suppression** — closed; [**Resolved 2026-12-08** by PLAN-35 (PR #118, `d3d2fff`): no `java:S1181` suppression is left; the remaining `NOSONAR` are `java:S2583` — `landings/PLAN-35.md`] — history.md:666-669
- **PLAN-25's layer-3, layer-2 and layer-1 findings** — closed; [decided handle-open 2026-12-07: HO-5, routed to the `git-store` container plan — Decisions § 2026-12-07 handle-open] — history.md:670-680
- **PLAN-29's layer-3, layer-2 and layer-1 findings** — closed; [decided handle-open 2026-12-07: HO-9, L3-10 by the operator: bound depth × chain at parse time, into the `git-forms` container plan — Decisions § 2026-12-07 handle-open] — history.md:681-694
- **PLAN-24's layer-3, layer-2 and layer-1 findings** — closed; [decided handle-open 2026-12-07: HO-5, routed to the `git-core` container plan — Decisions § 2026-12-07 handle-open] — history.md:695-704
- **AGENTS.md says "CI builds on Java 21 and 25"** — closed; [decided handle-open 2026-12-07: HO-2, retired — Decisions § 2026-12-07 handle-open] — history.md:705-706
- **PLAN-15's layer-3 and layer-2 findings** — closed; [decided handle-open 2026-12-07: HO-4, retired in part, residue moved — Decisions § 2026-12-07 handle-open] — history.md:707-714
- **Documentation currency: items where the code, not the text, may be wrong, or the text cannot be settled without the owner** — closed; [decided handle-open 2026-12-07: item 6 as HO-13 (interface read-only, writes removed), item 9 as HO-14 (NFR-4 reworded), item 12 as HO-15 (validating catalog save step) — Decisions § 2026-12-07 handle-open] — history.md:715-724
- **PLAN-27's layer-3 and layer-2 findings** — closed; [decided handle-open 2026-12-07: HO-5, routed to the `git-forms` container plan — Decisions § 2026-12-07 handle-open] — history.md:725-726
- **PLAN-16's layer-3 and layer-2 findings** — closed; [decided handle-open 2026-12-07: HO-5, routed to the `git-directory` container plan — Decisions § 2026-12-07 handle-open] — history.md:727-728
- **Follow-ups PLAN-30 recorded, none staged except the text items** — closed; [decided handle-open 2026-12-07: (a) as HO-11, (b) as HO-12 (EasyMock in all modules, STORE-21 test); (c) as HO-16 (a log-holder code test per module) — Decisions § 2026-12-07 handle-open] — history.md:729-732
- **`slf4j-api` differs between what four modules test against and what their consumers receive** — closed; [decided handle-open 2026-12-07: HO-3, retired — Decisions § 2026-12-07 handle-open] — history.md:733-734
- **`git-store` has no accessor for the bare clone of a `StoreWriter`** — closed; [decided handle-open 2026-12-07: HO-5, routed to the `git-store` and then `git-directory` container plans — Decisions § 2026-12-07 handle-open] — history.md:735-736
- **PLAN-34's layer-3 minors and the Done-when gaps** — closed; [decided handle-open 2026-12-07: HO-5, routed to the documentation and comment plan — Decisions § 2026-12-07 handle-open] — history.md:737-738
- **PLAN-33's layer-3 findings and the documentation items it left to the owner** — closed; [decided handle-open 2026-12-07: HO-5, routed to the documentation and comment plan — Decisions § 2026-12-07 handle-open] — history.md:739-740

## Watches closed at the archive (2026-12-08)

Moved verbatim from the condensed `epic.md` before the archive; the full entries are in generation 1 above.

Digest of history.md:742-799. No entry of this section is live: every plan has shipped (PLAN-35 last) and every remaining item was decided and routed to `libraries-iteration-2` or retired.
- PLAN-19 and PLAN-04 both edited `doc/specification/general.adoc` and the state lists. — observed at PLAN-04'… — closed; [decided handle-open 2026-12-07: HO-18, one "Current state" paragraph per module in `AGENTS.md`, documentation plan first; retire when it lands — Decisions § 2026-12-07 handle-open] — history.md:745-757
- The committed architecture inventory `.plan/project-architecture/` still names the removed module `git-workt… — closed; [decided handle-open 2026-12-07: HO-17, retired — PR #113 merged as `cb00a8b` on the operator's word — Decisions § 2026-12-07 handle-open] — history.md:758-775
- The first `git-core` consumer of `git-testing` (PLAN-02) ran on the class path; no module-path run exists an… — closed; [decided handle-open 2026-12-07: HO-6, retired — Decisions § 2026-12-07 handle-open] — history.md:777-779
- The `pm-mcp-core` switch-over (`doc/clients/pm-mcp-core.adoc` § Order of the Switch-Over, step 2) follows th… — closed; [decided handle-open 2026-12-07: HO-7, answered — Decisions § 2026-12-07 handle-open] — history.md:781-785
- **PLAN-17's Sonar issue java:S2143 needs a manual dismissal** — closed; [**Retired 2026-12-08**: PLAN-35 landed the suppressions at `TimeStampTokens.java:845` and `:885` (re-read at `d3d2fff`) — `landings/PLAN-35.md`] — history.md:788-790
- **`-Ppre-commit` may rewrite files no plan changed** — closed; [decided handle-open 2026-12-07: HO-19, kept; every container plan's Done-when carries the out-of-footprint check, the first landing settles it — Decisions § 2026-12-07 handle-open] — history.md:791-795
- **Generated descriptors under `.plan/project-architecture` are a shared hotspot** — closed; [decided handle-open 2026-12-07: HO-8, retired — Decisions § 2026-12-07 handle-open] — history.md:796-798
<!-- condensed: history.md -->
