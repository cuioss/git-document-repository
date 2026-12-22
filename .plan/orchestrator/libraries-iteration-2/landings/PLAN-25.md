# Landing Analysis: PLAN-25 — `git-core` gaps requested by the client `pm-mcp-core` (PLAN-PV-10)

epic: libraries-iteration-2
workstream: WS-02
pr: #199 (https://github.com/cuioss/git-document-repository/pull/199), merged 2026-12-22 as `da05a2b5`

> Landing record for one shipped plan. Written by `analyze` (inbox scan, message `rb-25-git-core-client-gaps-001.md`)
> after verifying the message against git, the pull request and the merged code. Run through the project skill
> `/land-spec` (Fable 5.2, effort high), concurrent with PLAN-09.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Merge-base read | shipped-as-specified | `RepositoryReader.mergeBase` and static `mergeBases` (`RepositoryReader.java:690`), `NO_COMMON_ANCESTOR`; the only main-source `RevFilter.MERGE_BASE` left; `InCoreMerger`, `BranchHold.java:872`, `SaveTrees`, `CloneReader` call it. Placement asked and answered (owner, question tool, 2026-12-22) |
| 2. Blame read | shipped-as-specified | `RepositoryReader.blame` with `BlameLine`, `LineRange`; `BINARY_FILE`, `RANGE_REFUSED`; above 16 MiB `REFUSED_BY_POLICY` |
| 3. Status with conflicting and ignored | shipped-as-specified | `WorktreeStatus` five sets; GDR-CORE-14 reworded in place on the owner's answer (question tool, 2026-12-22) |
| 4. Commit of listed paths | shipped-modified | `GitCommitInput.paths`, package-private `ListedPaths`; refusals beyond the request (below a file of index or `HEAD`, operation heads read directly, backslash). Gap L3-1 below |
| 5. Tree listing with kinds and prefix | shipped-as-specified | `FileKind` `SYMLINK`, `GITLINK`; `snapshot` prefix; `isRepositoryPath`; callers filter `kind().isFile()` (`StoreIndex.java:463`, `OutputCheck`, `KindConfiguration`) |
| 6. `readFile`, outcomes, documents | shipped-as-specified | any git directory (owner's answer), `PATH_NOT_FOUND`, `UNAVAILABLE`; GDR-CORE-17 to 22 |
| 7. Credential on the pinned fetch | shipped-as-specified | `GitFetchCommitInput.credentials` (`JGitRepositoryOperations.java:962`), https only, cross-host redirect refused, no credential in `toString`; `CredentialEndToEndTest.java:203`, `JGitCacheRepositoryTest.java:481` |

Corroboration: `ci pr view 199` reads `merged`, merge commit `da05a2b5`; `git diff --stat da05a2b5^1 da05a2b5`: 37
files, +5028/-348. `review-gate --pr-number 199` (re-read 2026-12-22T14:49Z): `merge_allowed: true`,
`unresolved_review_threads: 0`, `review_body_findings_total: 0` against the landing's own count of 2 — the known gap of
the gate, not a misstatement. Sonar `read_open_issues --pr 199` after the merge: `undecidable`
(`head_revision_unavailable`; analysed revision `5910814d` = the head the landing names), so
`sonar_open_new_issues=0` is **not re-verified**; the landing reports gate `OK`, coverage of new code 94.9 %.

Owner questions: four, asked through the question tool and answered with the recommended option (merge-base on
`RepositoryReader`, `GitCommitInput.paths`, `readFile` for any git directory, GDR-CORE-14 reworded in place). The
leaf could not see these answers in the diff (the design sections state the placement without a reason, L2-1); the
landing record is the place that holds them.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) — reason: every full ship is
  read on three layers by its own leaf; PLAN-09's landing had its own. No JGit 8.0.0 sources jar in `~/.m2`, so JGit
  behaviour was not verified by the leaf.
- **Verdict:** layer 1 findings (1 minor, 2 info); layer 2 findings — 1 minor; layer 3 findings — **1 major**, 3 minor,
  5 info.
- Re-read by the orchestrator at `file:line`: `ListedPaths.java:257-300` (L3-1: no ignore rule is handled anywhere in
  the class; `stage` calls `git.add().setAll(true)` without force). The other `checked` points are recorded as the leaf
  gave them.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The spec forbids changing an existing requirement without the owner's word, yet deliverable 3 cannot be met without rewording GDR-CORE-14 ("exactly three sets") | checked | refutes | `doc/requirements/git-core.adoc:148`; settled: the owner answered "reword in place" (landing) |
| L1-2 | H1: a switch over `GitOutcome` needs one arm per new constant — false: type-pattern switches calling `name()` | checked | refutes | `StoreResult.java:112`, `TransitionOutcomes.java:252`, `MessagingResult.java:190` |
| L1-3 | H2: JGit 8.0.0 blame follows renames; `MERGE_BASE` order not stable, hence the sort | not_shown_by_reading | none | `RepositoryReader.java:690` (run's evidence only) |

**Layer 1 verdict:** findings — 3 (1 minor, settled by the owner's answer; 2 info)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `RepositoryReader.java:690` | merge-base tests | L2-1 (minor): GDR-CORE-17 design states the placement but not why (`git-core/doc/design.adoc:1877`) | checked |
| 4 | `ListedPaths.java:118` | `CommitListedPathsTest.java:328, 378`, `CommitListedPathsRefusalTest` | narrative "index race documented as a caller duty" only partly borne out (L3-2) | checked |
| 5 | `StoreIndex.java:463` | snapshot tests | none | checked |
| 7 | `JGitRepositoryOperations.java:962` | `CredentialEndToEndTest.java:203` | none | checked |
| 2, 3, 6 | as in the fidelity table | their tests | none | checked |

**Layer 2 verdict:** findings — 1 (minor)

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ListedPaths.java:272-275` | `paths = [changed.txt, ignored.log]`, `ignored.log` untracked and excluded by `.gitignore` | no refusal, no Javadoc, design or test: `AddCommand` without force skips the ignored path, the commit returns `OK` without it (`NOTHING_TO_COMMIT` if it is alone). A caller that lists a path is told it was committed when it was not. The effect rests on JGit `AddCommand` behaviour, not verified against the 8.0.0 source | **major** |
| L3-2 | `ListedPaths.java:276-287`, `WorktreeOperations.java:162-164`, GDR-CORE-20 (`git-core.adoc:172`) | another process stages an entry between the index read (`JGitWorktreeOperations.java:914`) and the relock | the entry is reverted also on a successful commit; Javadoc and GDR-CORE-20 say it "stays staged"; `usage.adoc:498` tells the caller to keep other index writers away | minor |
| L3-3 | `JGitRepositoryOperations.java:1622`, `:1710` | `http.sslVerify=false` in the cache, user or system Git configuration | https-only does not mean a verified peer: the credential of `fetchCommit` can reach a man in the middle; GDR-CORE-21, design and usage do not say so (push and fetch share it) | minor |
| L3-4 | `RepositoryReader.java:690` | commit-time skew | GDR-CORE-17's "no returned base is an ancestor of another" rests wholly on JGit `MERGE_BASE`; no test under skew | minor (not shown by reading) |
| L3-5 | `CredentialEndToEndTest.java:203` | redirect of the upload-pack POST | only the advertisement GET is covered | info (not shown by reading) |
| L3-6 | `ListedPaths.java:181` | a listed path through an intermediate link to a directory outside the tree | the detail tells "a directory" from "a parent directory leaves"; nothing is read or staged | info |
| L3-7 | `ListedPaths.java:152` | a failure after staging | listed paths stay staged; `design.adoc:1692` says so, the Javadoc of `commit` does not | info |
| L3-8 | `JGitRepositoryOperations.java:1070` | a `..` segment in `readFile` | `isRepositoryPath` ("the one path rule") is not applied; likely `PATH_NOT_FOUND`, no traversal | info (not shown by reading) |
| L3-9 | `RepositoryReader.java:1258` | a history with a huge former version | blame bounds only the file at the revision (`design.adoc:1960`); GDR-CORE-18 reads wider | info |

**Layer 3 not shown by reading:** native-image reachability of blame and `DiffConfig` (no metadata change); the JGit
behaviours under L1-3, L3-4, L3-5, L3-8.

**Layer 3 verdict:** findings — 9 (1 major, 3 minor, 5 info)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md | no broad catch or throw in main code | conforms | only the exempt `LocalRepositoryExtension.java:217, 260` |
| AGENTS.md | `throws Exception` on test methods only | deviates | helpers and `@BeforeEach`: `CommitListedPathsTest.java:103-170, 253`, `CommitListedPathsRefusalTest.java:83, 112`, `CredentialEndToEndTest.java:123` (minor; the OpenRewrite recipe produces it) |
| AGENTS.md | results, not exceptions; Javadoc | conforms | new members of `RepositoryReader`, `WorktreeOperations`, `RepositoryOperations`, `GitOutcome` |
| GDR-NFR-3 | no path, name or credential in logs or details | conforms | `ListedPaths.java:164-166` (position only); JDK `FINE` header log documented (`usage.adoc:485`) |
| ADR-0011 | `Git` prefix for commit or tree types | conforms | `BlameLine`, `LineRange`, `ListedPaths` name neither |
| AGENTS.md, spec | no new dependency, enforcer rules unchanged, `.github/project.yml` untouched | conforms | no `pom.xml` in the diff |
| spec | every read through `RepositoryReader` | conforms | `BlameGenerator`'s own walk inside `RepositoryReader.read`, documented (`design.adoc:1922`) |
| CLAUDE.md | JGit claims name the version | conforms | Javadoc and design name 8.0.0 |

## Routing (profile `consolidating`)

- **L3-1 is a major and becomes a deliverable.** WS-02 has no open staged plan, and no staged plan claims
  `git-core/.../worktrees/`; a layer-3 finding is staged only on the operator's word — put to the operator
  2026-12-22 (see the decision log).
- All minors and infos stay in this record with their file and line; nothing is planned from them.
- Residue for a later reader: the `git-timestamp` tests iterate `TestLoggerFactory.getTestHandler().getRecords()`
  without a copy (`TimestampConfigurationTest`, `Rfc3161ObtainTest`, `TimestampSecretsTest`), the pattern that failed
  once on Java 27 in this pull request (`ConcurrentModificationException`) — recorded beside the open
  `ConcurrentWritersTest` flake watch, not planned. A first Sonar read right after the first green CI run saved a round
  (runbook note, for `/land-spec`). A reply on the pull request stated native git's partial-commit refusal wrongly for
  `REVERT_HEAD` and was corrected in a second comment (the library's rule never claimed it).

## Metrics / Anomalies

- `total_tokens=unknown` — the only missing key of `landing-check` (`complete: false`), as the skill allows.
- Executor skew at start (0.1.2310 against 0.1.2311) and again at the end (0.1.2311 against 0.1.2312); continued on the
  operator's word.
- CodeRabbit rate-limited at opening (34, then 45 minutes); one trigger after the wait. Sourcery declined the size
  (4,398 changed lines).
- `verify -Pcoverage` timed out at the 300 s default; passed with `--timeout 1800`.
- `main` moved twice while open (#198, #197); merged in each time and gates re-run.
- Commits no reviewer reviewed: `3b58dc1b` (fixes of CodeRabbit's review), `5910814d` (merge of `main`).

## Reconciliation Actions

- Row PLAN-25 → `shipped`; `pr` `#199`, `landing` `landings/PLAN-25.md`, `plan_marshall_plan_id` `25-git-core-client-gaps`.
- PLAN-24: inbound note (the `BranchHold` merge-base walk now calls `RepositoryReader.mergeBases`; #191 is merged).
- Watch "git-core change requests of PLAN-PV-10" retired: all seven requests shipped; the client `pm-mcp-core` may now
  delete its six local operations (its own repository; nothing written there).
- Message archived, then the pair archived.
