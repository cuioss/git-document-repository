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
