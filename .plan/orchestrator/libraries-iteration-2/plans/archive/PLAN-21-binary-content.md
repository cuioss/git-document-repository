# PLAN-21: Binary content — streamed upload and download, never held in memory

epic: libraries-iteration-2
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The owner (2026-12-08, second grilling of this epic's plans, Q5): "Consider here a general binary service (the logical
groundwork): images, documents, ... they return an Input / OutputStream depending on uploads / downloads. So we can move
them out of memory everywhere. Make a sensible design here."

Today every write of content is a `byte[]` (`TreeEdit.Put`, `git-core`) and every read is bounded but whole in memory
(`JGitRepositoryOperations.readFile`, 16 MiB; `ExplicitSave.BLOB_LIMIT`, 16 MiB). A profile image (PLAN-07) or an
attachment (PLAN-11) would sit in memory, and an image in the person index for as long as the directory is open.

Result: one bounded streaming path from the caller's `InputStream` into the object database and back out as an
`InputStream` or into an `OutputStream`. PLAN-07 (images) and PLAN-11 (attachments) are its first users. YAML and
generated text stay in memory: they are parsed anyway.

**Checked against JGit 7.8.1 (`org.eclipse.jgit-7.8.1.202611041320-r.jar`, `javap`, 2026-12-08):**
`ObjectInserter.insert(int type, long length, InputStream in)` needs the length before the first byte (the object
header carries it); `ObjectLoader` offers `getSize()`, `isLarge()`, `openStream()` and `copyTo(OutputStream)`. Whether
`openStream()` streams a small packed or deltified object or materialises it (the stream-file threshold) is to be
verified in the plan, against the same version, and stated in the design.

## Deliverables

1. **Bounded streams in `git-core`.** `BlobStreams` (or methods of `RepositoryOperations`; decide by the existing
   seams): *write* takes an `InputStream`, a declared length and a limit; a declared length over the limit is refused
   before a byte is read, and a stream longer or shorter than declared is refused, nothing referenced. *Read* opens a
   blob only after `getSize()` ≤ limit and returns an `InputStream`, or copies into an `OutputStream`. A new edit
   `TreeEdit.PutBlob(path, blob id, mode)` lets `InCoreWriter` reference an inserted blob without its bytes. Results,
   not exceptions, for every expected refusal (`REFUSED_BY_POLICY` as `readFile` does).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. **`Binaries` in `git-store`.** On `StoreWriter`: `upload(InputStream, long length)` writes into the clone's object
   database before any save and returns a `BinaryRef` handle; a save accepts a `BinaryRef` only from the writer that
   issued it, never a raw blob id from outside (decided (owner, 2026-12-08, Q16)). `open(key, path, at)` (tip, commit
   or release tag) returns a `BinaryContent` the caller closes, with `size()`, `id()` (stable, usable as an ETag),
   `stream()` and `transferTo(OutputStream)`. An upload never saved is pruned by draft expiry after its cutoff (below); `data-protection.adoc` gets no statement on it (owner, 2026-12-08, Q16).
   **Decided (owner, 2026-12-08, third grilling, Q5):** an upload stays reachable until its save: `upload` writes a
   local-only reference `refs/uploads/<id>` (never pushed, like `refs/anchoring/`), the save that consumes the
   `BinaryRef` deletes it, and draft expiry deletes the upload references older than its cutoff before its garbage
   collection runs. A collection between upload and save (`gc.pruneExpire=now`) therefore cannot prune a blob a save
   is about to reference.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
3. **Limits, checks and transforms.** `store.binaries.max-size` in `StoreConfiguration`, default 16 MiB, configurable,
   no hard upper cap in the library; a kind (`attachments.max-size`, PLAN-11) or a use (images, 256 KiB, PLAN-07)
   may lower it, never raise it; checked before reading (Q17). A use may *check* content while it streams (format
   sniffing, size) and *transform* it only in memory, within a 1 MiB bound (Q18); attachments are never transformed.
   The usage guide warns that every binary stays in every clone, and that an erasure cannot remove it from history.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Existing read paths.** Re-check the whole-in-memory reads of the store (`readFile`, the blob reads bounded by
   `ExplicitSave.BLOB_LIMIT`) and list in the PR body which of them hold content that should stream; move none that
   is parsed (YAML, `refs`, notes), and report the rest as a question to the owner rather than changing it.
   - Skills: pm-dev-java:java-core
   - Persona: implementer
5. **Decision and documentation.** An ADR (next free number at the PR) "Binary content is streamed, never held in
   memory": the layering, why upload is pull with a declared length (Q15: an `OutputStream` upload would need a pipe
   thread or an unencrypted temporary file outside Git and outside erasure; an upload without a known length is
   refused and spooled by the application if it must), the handle, the limits, the transform bound. Requirements in
   `doc/requirements/git-core.adoc` and `doc/requirements/git-store.adoc` (next free numbers); design, usage
   (upload and download from a web request, with a worked example from a test) and extending of both modules;
   `AGENTS.md` paragraphs of `git-core` and `git-store`.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
6. Caller tests for a FAILED identity lookup in git-core (PLAN-02 landing, finding L2-3, major; operator's decision of 2026-12-10 to append it here). Since PR #137 four callers return a FAILED lookup and no test reaches those branches: push and resolveRevision in JGitRepositoryOperations, and the worktreeAdd start point and existingBranchStart in JGitWorktreeOperations; only GitIdentity itself is tested (GitIdentityTest). Add one test per caller. How the failure is induced is the plan's choice (a damaged repository on disk, or an existing seam with the doubles of GitIdentityTest); a branch no test can reach is reported in the PR body with the reason. Tests only: change production code only where a new test shows a defect.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

## Inbound from PLAN-17's landing (2026-12-16)

PLAN-17 shipped as PR #163 (`491e90ec`, delivered by the plan `callback-failure-policy-rework`); this plan's dependency is
met. What it moved that this plan builds on, re-read at `491e90ec`: `ExplicitSave.BLOB_LIMIT` is still at
`ExplicitSave.java:225` (16 MiB) and its `readBlob` reads through `RepositoryReader.readBlob(reader, blob, limit)`, which
asks the size before it opens a blob; `ExplicitSave`'s tree work moved to the new `SaveTrees` (612 lines). The one
shared reader in `git-core` (`RepositoryReader`: `read`, `readBlob`, `history`, `changes`, `isMergedInto`, `parseCommit`)
converts JGit's unchecked parse failures and `LargeObjectException` into `CorruptObjectException`; a streaming read of
this plan goes through it or extends it, never a per-module copy (the owner's repository pattern). `JGitRepositoryOperations.readFile`
(`readFile` at 856, 16 MiB) reads through it. `TreeEdit` is `GitTreeEdit` (`GitTreeEdit.Put` at `GitTreeEdit.java:75`).
Raw blob opens that ask the size after the open remain at `KindConfiguration.java:229` and `OutputCheck.java:387`
(landings/PLAN-17.md L3-10); the list of reads that should stream (deliverable 2's PR-body list) includes them. The
declared surface already names `git-store`'s source directory and `git-core`'s: no file surface is added.

## Standing Constraints

- **Names since PLAN-22 (2026-12-11, `main` at `f1f090e`):** the `git-core` types naming a commit or a tree carry the
  prefix `Git`. Where this spec says `TreeEdit`, read `GitTreeEdit` (likewise `GitCommitMetadata`, `GitCommitSigning`,
  `GitTreeOperation`); lines cited at an older base have moved.

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception, e.g. `IllegalStateException(e)`)
  is fine. Catch only the specific exceptions that are expected outcomes and document what propagates.
- **Owner decisions are applied, not re-asked** (Q14 to Q19 of 2026-12-08); a question the spec does not settle goes to
  the owner through the question tool, with a recommendation.
- **No dependency** beyond those already declared, JGit included in its current version; `git-core` keeps its
  `consumer-isolation` and `direct-dependency-isolation` rules green. Do not touch `.github/project.yml`. Build through
  the canonical commands in `CLAUDE.md`.
- **Claims about JGit** name the version checked (CLAUDE.md).
- **Conventions of `AGENTS.md`:** JPMS, JSpecify `@NullMarked`, results instead of exceptions for expected outcomes,
  `CuiLogger` with the module's `LogRecord` holder, JUnit 5, `cui-test-generator`, EasyMock (HO-12), Javadoc on every
  public type and method. A `BinaryContent` is `AutoCloseable`; its Javadoc states who closes it.
- **Data protection (GDR-NFR-3):** no content, file name or person datum in a log line, exception message, commit
  message or trailer.
- **No test verifies a document** (owner, 2026-12-04). Documents written to the rules of PLAN-01 (`doc/README.adoc`
  style section). `AGENTS.md`: only the `git-core` and `git-store` paragraphs of "Current state".
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- A test streams a blob larger than the JVM heap share a byte array test would allow (or measures that no buffer of
  the content's size is allocated) through upload, save and download.
- A declared length over the limit, a stream shorter or longer than declared, a foreign `BinaryRef` and a blob over
  the limit at read time are results, not exceptions (tests).
- An upload never saved is gone after the draft-expiry garbage collection (test).
- A garbage collection between upload and save keeps the blob; an upload reference older than the draft-expiry
  cutoff is deleted and its blob pruned (test).
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19). The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`; Each of push, resolveRevision, the worktreeAdd start point and existingBranchStart has a test that reaches its FAILED lookup through the public operation and asserts the FAILED outcome and its detail (existingBranchStart: also that the addition is rolled back), or the PR body names the branch no test can reach and why.

## Claim Labels

- OBSERVED: the JGit 7.8.1 signatures named in the Objective (`javap` over the jar in the local Maven repository,
  2026-12-08).
  - verdict: corroborated | checked_at: 93e48158 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: unchanged since 491e90ec: the one tree difference to 93e48158 is AGENTS.md (a bullet on test-method throws); no claim rests on it. Earlier evidence: pom.xml:46-48 pins JGit 7.8.1.202611041320-r; signatures not re-read by javap
- OBSERVED: `TreeEdit.Put` carries `byte[] content` (`git-core`, `TreeEdit.java` 74 at `a6d44c3`).
  - verdict: corroborated | checked_at: 93e48158 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: unchanged since 491e90ec: the one tree difference to 93e48158 is AGENTS.md (a bullet on test-method throws); no claim rests on it. Earlier evidence: GitTreeEdit.java:75 record Put(String path, byte[] content, Mode mode)
- HYPOTHESIS: the draft-expiry garbage collection prunes unreferenced loose objects of the clone.
  - verdict: corroborated | checked_at: 93e48158 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: unchanged since 491e90ec: the one tree difference to 93e48158 is AGENTS.md (a bullet on test-method throws); no claim rests on it. Earlier evidence: DraftExpiry.java:299-303 sets gc.pruneExpire and calls git.gc(); Javadoc 63-85 states it prunes unreferenced loose objects
- HYPOTHESIS: `openStream()` of a small object materialises it; to be verified.
  - verdict: corroborated | checked_at: 93e48158 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: unchanged since 491e90ec: the one tree difference to 93e48158 is AGENTS.md (a bullet on test-method throws); no claim rests on it. Earlier evidence: JGit 7.8.1 sources jar read: ObjectLoader.SmallObject.openStream wraps the held byte[]; UnpackedObject.open inflates loose objects below the stream threshold into byte[]; packed objects not read

## Expected Surface

- HYPOTHESIS: `git-core/src/main/java/de/cuioss/git/document/core/`
- HYPOTHESIS: `git-core/src/test/java/de/cuioss/git/document/core/`
- HYPOTHESIS: `git-core/doc/`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-store/src/test/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-store/doc/`
- HYPOTHESIS: `doc/adr/`
- HYPOTHESIS: `doc/requirements/git-core.adoc`
- HYPOTHESIS: `doc/requirements/git-store.adoc`
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-17
- Overlaps with: PLAN-25 (`git-core` gaps requested by `pm-mcp-core`) on the `git-core` sources, the requirements and the
  documents; the later of the two takes the next free `GDR-CORE-n` numbers.
- Runs after PLAN-17 (same `git-store` files; PLAN-02's `git-core` changes are earlier still) and before PLAN-07 and
  PLAN-11, which use it (decided (owner, 2026-12-08, Q19)). Not folded into PLAN-03, which sits at six deliverables.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-21-binary-content.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
