# PLAN-25: `git-core` gaps requested by the client `pm-mcp-core` (PLAN-PV-10)

epic: libraries-iteration-2
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The client `plan-marshall/pm-mcp-core` (plan PLAN-PV-10, sender `rb-pv-10-git-core-snapshot-migration`, six change
requests of 2026-12-13) moves its `pm-provider-git` onto `git-core` and must keep six operations local for want of a
counterpart here. `doc/clients/pm-mcp-core.adoc` says a gap a second client would want is a request to this repository,
not a patch in the client, and names a merge-base read, a blame, a status with ignored paths and a commit of an explicit
path set. The operator staged this plan on 2026-12-13 as the one container plan of `git-core` (WS-02 is one plan per
module). Each request names the gap, the request and the behaviour the caller pins; the client's own evidence (its
`ProjectReads`, `CommitPathRefusals`, `WorktreeStatusReader`, ADR provider-git/018 to 020) is in another repository and
is a lead, not a fact. Breaking changes are allowed before 1.0, without a shim.

## Deliverables

1. **A merge-base read.** `GitResult<String> mergeBase(Repository repository, String revision, String other)` on
   `RepositoryOperations` or beside `RepositoryReader` (the plan chooses and records why), with the revision resolution
   the library already shares, the outcome `AMBIGUOUS` where it applies, `CONFLICT` replaced by the new outcome
   `NO_COMMON_ANCESTOR` for two histories without a common ancestor, and a tie-break for a criss-cross history that is
   stated in the Javadoc and makes a repeated call and a swapped argument order answer the same base (the client uses the
   newest commit time, then the lowest commit id).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc
   - Persona: implementer
2. **A blame read.** `GitResult<List<BlameLine>> blame(Repository repository, String revision, String path,
   @Nullable LineRange range)` on `RepositoryReader`, per line the number, the original path, the commit, the author and
   the commit time, renames followed and no copy or move detection, with the outcomes `NOT_FOUND` (a path that is absent
   or no regular file at the commit), `BINARY_FILE` and `RANGE_REFUSED` (new), and a path outside the library's path rule
   refused as the other reads refuse it. Verify the JGit `BlameCommand` behaviour against its source and name the version.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
3. **A working-tree status with its conflicting and ignored sets.** `WorktreeStatus` gains `conflicting` as its own
   set, disjoint from `changed`, and `ignored`, filled only on request (a boolean input), an ignored directory in its
   trailing-separator form as Git reports it, so that the client's digest over the union is the library's own union.
   The current "a path may be in more than one set" rule is restated for five sets.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A commit of an explicit path set.** `WorktreeOperations.commit` takes a `List<String> paths` (or a second operation
   beside it): an empty list means every change of the working tree; a listed path is refused before anything is staged
   when it is not repository-relative or leaves the root, is a directory, has a parent that a symbolic link carries
   outside, or names a directory of the index or of the head tree that the work tree no longer holds as one; a path a
   symbolic link replaced as a directory is staged as the link and the directory's entries leave the index; an index
   that holds an unresolved conflict entry under a listed path is refused; an entry another process staged is not carried
   into the commit; a call whose staged state equals `HEAD` restores the index and reports `NOTHING_TO_COMMIT`. Each is
   a test that fails without the behaviour.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **A tree listing with entry kinds and a path prefix.** `RepositoryReader.FileKind` gains `SYMLINK` and `GITLINK`
   (a submodule), reported by kind and never followed, and `snapshot` takes an optional repository-relative path prefix
   (a literal path or a segment-bounded directory prefix, never a glob; a glob or an escaping path is refused). Every
   caller of `snapshot` and `FileKind` in the other modules is adapted in the same change, so the build never breaks.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **A read of any git directory, the last outcomes, and the documents.** `readFile` serves the raw blob of a path at a
   commit for a git directory whether it is bare or not, or its Javadoc and `GDR-CORE-8` say why not (the guard is a
   hardening decision: put it to the owner first); `GitOutcome` gains `PATH_NOT_FOUND` and `UNAVAILABLE` (the other three
   come with deliverables 1 and 2; `UNKNOWN_REVISION` is deliberately not added, `NOT_FOUND` is its name) and every
   `switch` over `GitOutcome` in the other modules is adapted. Requirements `GDR-CORE-n` (the next free numbers,
   "must" statements only), `git-core/doc/design.adoc`, `usage.adoc`, `README.adoc`, `LogMessages.adoc` if a message is
   added, the `git-core` paragraph of `AGENTS.md`, and `doc/clients/pm-mcp-core.adoc` (which gaps are now in the
   library) follow the code in the deliverable that changes it.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: implementer
7. An optional credential on the fetch of one pinned commit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer

## Inbound from the pm-mcp-core credential request (2026-12-21)

The operator made the request `pm-mcp-core-providers-001` deliverable 7 (a seventh, past the guide of about six). It adds one
member to one record and one rule of the transport; the six requests above are unchanged. Read `fetchCommit` and
`guardedTransport` at `main` after PLAN-27 (JGit 8.0.0), where the transport classes may differ from 7.8.1.

## Inbound from PLAN-23's landing (2026-12-15)

PLAN-23 left two merge-base walks in `git-store` (`BranchHold.java:896` and `ExplicitSave.java:826`, each `RevFilter.MERGE_BASE`)
and a copy of the merge rules in `BranchHold` (`merged`, `threeWay`, `baseEntries`). Deliverable 1's merge-base read is the
shared implementation the owner's repository pattern asks for: state the multi-base answer so that both sites can take it
(PLAN-24 deliverable 6 moves the `BranchHold` copy). `InCoreMerger` now has a public `attempt` and returns `FAILED` for
trees the merger refuses; re-read it before the read is added.

## Inbound from PR #163's landing (2026-12-16)

PR #163 (`491e90ec`, the PLAN-17 rework) put every read of a commit, object, blob and path of `git-store`, `git-forms` and
`git-directory` through `RepositoryReader` (new there: `history(repository, revision, path, maxCount)`, `changes(from, to)`,
`isMergedInto`, `readBlob`), and it moved the walks above: the `RevFilter.MERGE_BASE` walks are now in `BranchHold.java:875`,
`SaveTrees.java:126` (was `ExplicitSave`) and, in `git-forms`, `CloneReader.java:366`, each its own walk. Deliverable 1's
merge-base read replaces all three, so the three modules take the one shared implementation. `RepositoryReader` is still
without a merge-base read, a blame and a path prefix on `snapshot`; re-read it at `main` before building on it.

## Inbound from PLAN-21's landing (2026-12-17)

PLAN-21 shipped as PR #166 (`e5e2b92c`, the plan `binary-content-streaming`); the overlap named below is gone and this plan
is the only one on `git-core`. Re-read at `e5e2b92c`: new `BlobStreams` (write of a declared length as a one-object pack,
open, copy), `GitTreeEdit.PutBlob(path, blobId, mode)` (the sealed type, so every exhaustive `switch` over it changed),
`RepositoryReader.openBlob` and `findBlobSize` (which opens at threshold 0 before it asks the size, landings/PLAN-21.md L3-3).
`GDR-CORE-16` is taken: this plan's requirements start at `GDR-CORE-17`. `BlobStreams.write` catches `IOException` and
`Sha1CollisionException` only (L3-2); a streaming read of this plan goes through `RepositoryReader`, as the owner's
repository pattern says. At `e5e2b92c` the merge-base walk of `SaveTrees` is at line 128 and `RepositoryReader.snapshot` at 731. No file surface is added.

## Inbound from the JGit 8.0.0 analysis (2026-12-20)

The owner decided that PLAN-27 (JGit `8.0.0.202612020050-r`, compile target Java 25) runs before this plan. Read the
JGit source at 8.0.0: `ReflogWriter`, `FetchProcess`, `FileRepository`, `RevCommit` and `PackedBatchRefUpdate` differ
from 7.8.1, and the release changes blame (`BlameCache` with ignored revisions, among others), so deliverable 2 verifies
`BlameCommand` there. Every JGit line number and claim above that names 7.8.1 is re-read.

## Inbound from PR #191 (2026-12-22)

PR #191 (`5412d426`, the PLAN-27 follow-up) changed `InCoreMerger` (`attempt` now serves `BranchHold.refused`, so the
copy of the merge rules in `BranchHold` named in PLAN-23's note above is gone) and removed the JGit 7.8 history from the
documents of `git-core`, `git-store`, `git-forms` and `git-testing`. Re-read `InCoreMerger`, `BranchHold` and
`git-core/doc/design.adoc` at `main` before deliverable 1 builds on them. No file surface is added.

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only expected
  exceptions, document what propagates.
- **Owner decisions are applied, not re-asked.** A question no spec settles goes to the owner through the question tool,
  never decided by the plan: the placement of the merge-base read, the form of the commit's path input, and the
  `readFile` guard are such questions.
- **`git-core` stays dependency-light:** no new dependency; the enforcer rules `consumer-isolation` and
  `direct-dependency-isolation` of `git-core/pom.xml` stay as they are. A new use of JGit classes is checked against
  `NativeImageMetadataTest` and the metadata under `META-INF/native-image`.
- **Verify JGit claims** against its documentation or source and name the version (`CLAUDE.md`).
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder (`GitCoreLogMessages`) with its holder test, license headers through
  `-Ppre-commit`.
- **Data protection (GDR-NFR-3):** an author name, e-mail or path never appears in a log line, exception message or
  result detail beyond what the result value carries.
- **No test verifies a document** (owner, 2026-12-04). Requirements change only through the new `GDR-CORE-n` this plan
  writes; the owner's word is needed for any change of an existing one.
- **Domain terms (ADR-0011):** `git-core` names Git objects by Git terms and a type naming one carries the prefix `Git`;
  a new type that names a commit or a tree follows it.
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical
  commands in `CLAUDE.md`; `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one. The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27), and `NativeImageMetadataTest` passes.
- Each of the seven requests has a test that fails without it, and each outcome the client maps today by a detail prefix
  (`NO_COMMON_ANCESTOR`, `BINARY_FILE`, `RANGE_REFUSED`, `PATH_NOT_FOUND`, `UNAVAILABLE`) is a `GitOutcome` constant a
  caller switches on.
- The PR lists every new and every changed public name and says, for each request, whether it was taken as asked or
  how it differs and why.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- GitFetchCommitInput takes an optional @Nullable CredentialsProvider credentials, the last component, like FetchInput, the push input and CloneInput; fetchCommit hands it to the transport through guardedTransport; a null keeps today's behaviour exactly; a cleartext URL with a credential is refused and nothing is sent; a redirect to another host does not carry the credential (a test that fails without the rule, beside the existing setCredentialsProvider(null) path of the pinned fetch); the credential appears in no log line, message or toString of the input; every caller of the record in the other modules is adapted in the same change; the requirement GDR-CORE-n and the document of the pinned fetch (git-core/doc, README) name the credential; the PR says the request came from pm-mcp-core (message pm-mcp-core-providers-001) and that the plan has seven deliverables by the owner's decision of 2026-12-21.

## Claim Labels

- OBSERVED: `git-core` has no merge-base read and no blame; the only use of `RevFilter.MERGE_BASE` is inside `InCoreMerger` (`InCoreMerger.java` 27, 51 at `9f9acab`).
  - verdict: contradicted | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at 0e1620d9: the diff e5e2b92c..0e1620d9 (PLAN-07 #174 and #167, #171 to #173) touches none of the files this claim names. Earlier evidence: git-core has no merge-base read or blame, but RevFilter.MERGE_BASE is used outside InCoreMerger (Javadoc only): CloneReader.java:366, BranchHold.java:875, SaveTrees.java:126; spec carries an inbound note of 2026-12-16
- OBSERVED: `WorktreeOperations.worktreeStatus` reports three sets and no ignored path (`WorktreeOperations.java` 150-151, 194-197 at `9f9acab`).
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: the diff e5e2b92c..0e1620d9 (PLAN-07 #174 and #167, #171 to #173) touches none of the files this claim names. Earlier evidence: WorktreeOperations.java:203 WorktreeStatus(changed, untracked, deleted); ignored not reported (151)
- OBSERVED: `GitCommitInput(root, message, author, committer)` carries no path set (`WorktreeOperations.java` 301 at `9f9acab`).
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: the diff e5e2b92c..0e1620d9 (PLAN-07 #174 and #167, #171 to #173) touches none of the files this claim names. Earlier evidence: WorktreeOperations.java:301 GitCommitInput(root, message, author, committer), no path set
- OBSERVED: `RepositoryReader.FileKind` has `REGULAR` and `EXECUTABLE` only, and `snapshot(Repository, String)` takes no path prefix (`RepositoryReader.java` 85-91, 202 at `9f9acab`).
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: the diff e5e2b92c..0e1620d9 (PLAN-07 #174 and #167, #171 to #173) touches none of the files this claim names. Earlier evidence: RepositoryReader.java:135-142 FileKind REGULAR and EXECUTABLE; snapshot(Repository, String) at 629 has no path prefix; PR #163 added history and changes only
- OBSERVED: `readFile` answers `NOT_A_REPOSITORY` for a git directory that is not bare (`JGitRepositoryOperations.java` 536-540 at `9f9acab`).
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: the diff e5e2b92c..0e1620d9 (PLAN-07 #174 and #167, #171 to #173) touches none of the files this claim names. Earlier evidence: JGitRepositoryOperations.readFile 856-865 answers NOT_A_REPOSITORY for a non-bare cache
- OBSERVED: `GitOutcome` names none of `NO_COMMON_ANCESTOR`, `BINARY_FILE`, `RANGE_REFUSED`, `PATH_NOT_FOUND`, `UNAVAILABLE` (`GitOutcome.java` at `9f9acab`).
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: the diff e5e2b92c..0e1620d9 (PLAN-07 #174 and #167, #171 to #173) touches none of the files this claim names. Earlier evidence: GitOutcome constants: none of NO_COMMON_ANCESTOR, BINARY_FILE, RANGE_REFUSED, PATH_NOT_FOUND, UNAVAILABLE
- HYPOTHESIS: a `switch` over `GitOutcome` in `git-store`, `git-forms` or `git-directory` has no default branch and needs one arm per new constant — confirm or refute at `StoreResult.java` 114 and the mapping sites (verify before building on it).
- HYPOTHESIS: the JGit version in `pom.xml` offers `BlameCommand` with rename following and `RevFilter.MERGE_BASE` with a stable order for a criss-cross history — confirm or refute against the JGit source of that version (verify before building on it).
- Verify-first clause: the client's statements about `pm-provider-git` (its tie-break, its refusal rules, its tests and ADRs) are leads, not facts; the plan reads the behaviour it is asked for from the requests and from the tests it writes.

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/src/main/resources/META-INF/native-image/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-core/README.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/clients/pm-mcp-core.adoc`
- OBSERVED: `AGENTS.md`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/` (callers of `snapshot`, `FileKind` and `GitOutcome`)
- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/` (callers of `snapshot` and `GitOutcome`)
- HYPOTHESIS: `git-directory/src/main/java/de/cuioss/git/document/directory/` (callers of `snapshot` and `GitOutcome`)
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java`

## Dependencies and Sequencing

- Depends on: PLAN-22, PLAN-27
- Overlaps with: PLAN-04 (`git-forms`), PLAN-06 (`git-directory`, `PersonDirectory.java`) and PLAN-23 (`git-store`
  sources) only where a caller of the changed `git-core` types is adapted, and every plan on `AGENTS.md` (separate
  per-module paragraphs). Emit it when the scope has a free slot and no running plan holds the same caller files.
- The client waits for it: PLAN-PV-10 of `plan-marshall/pm-mcp-core` deletes six local operations when the library has
  them.

## Hand-Off Command

```text
claude --model claude-fable-5-2 --effort high "/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-25-git-core-client-gaps.md effort=high"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
