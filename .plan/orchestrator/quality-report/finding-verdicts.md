# Verdicts on the findings of the quality report

Checked at `436cda02` (2027-01-01) by reading code, tests and documents; no build or test was run. An OPEN or PARTLY row
names the plan that holds its evidence; the other rows carry what was read. IN-FLIGHT names a plan of `libraries-iteration-2`.

OPEN: 287, FIXED: 115, PARTLY: 46, IN-FLIGHT: 15, NOTHING-TO-DO: 4, ACCEPTED: 2. Total 469.

Checked again at `7dded25e` (2027-01-02), after #314 to #317: the 172 entries of the staged plans that name a changed file. 157 hold as
written, 14 have a changed text or file list, 1 is closed. PLAN-09 (#316) has landed; its rows keep the verdict of `436cda02`, and the
report says what it fixed. Of the IN-FLIGHT rows all are closed but for what the report names as left.

| Finding | Severity | Verdict | Plan | Read |
|---|---|---|---|---|
| CORE-A-5 | medium | FIXED |  | `guard` refuses a transport URL with user or password (git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java:2147-2158); fetch, push, clone, fetchCommit and advertised all g |
| NEW-CORE-A-1 | medium | ACCEPTED |  | code unchanged (no Authenticator handling). The named fix exists: the limit "An authenticator of the JVM" in git-core/doc/usage.adoc, section Limits (PROXY only, null for SERVER). The "Left:" rest is  |
| CORE-A-7 | medium | FIXED |  | `VerifyingSession.configure` always passes `true` (JGitRepositoryOperations.java:2206-2215); `CallCredentials` answers a yes/no item as unsupported (:2062-2100). Test CertificateCheckEndToEndTest; des |
| CORE-A-2 | medium | FIXED |  | a commit is answered from the cache only when readable and pinned (JGitRepositoryOperations.java, fetchIntoCache, `holdsReadableCommit && isPinned`). Test IncompleteCacheTest. |
| CORE-A-1 | medium | FIXED |  | `isFullRefName` refuses before the repository is opened (JGitRepositoryOperations.java:1167-1174, :1248). Test PushRemoteRefTest. |
| CORE-A-3 | medium | FIXED |  | init, cloneIfMissing, initCache and fetchCommit catch IllegalArgumentException (JGitRepositoryOperations.java:494-575, :1253-1330); `isEmptyDirectory` unwraps UncheckedIOException (:2319-2329). Test G |
| CORE-A-4 | medium | FIXED |  | `isRepositoryPath` is checked before the repository is opened and a later IllegalArgumentException is FAILED (JGitRepositoryOperations.java:1454-1488). |
| CORE-A-8 | medium | FIXED |  | `invalid old id sent`, `already exists`, `no such ref` are recognised (design git-core/doc/design.adoc:871-883, Javadoc of RepositoryOperations.push). Test LostRaceOverHttpsTest. Rest (a remote that d |
| CORE-A-10 | medium | FIXED |  | requirement GDR-CORE-8 (doc/requirements/git-core.adoc), usage Limits "Volume of `fetchCommit`" and the Javadoc of fetchCommit say the history comes along, only the commit is pinned, volume unbounded. |
| CORE-A-9 | medium | FIXED |  | `createRepository` drives `FileRepositoryBuilder` without `readEnvironment` (JGitRepositoryOperations.java:618-655). Test GitEnvironmentVariablesTest; design `#environment`, usage Limits. |
| CORE-A-6 | low | OPEN | PLAN-01 |  |
| NEW-CORE-A-2 | low | OPEN | PLAN-01 |  |
| CORE-A-15 | low | OPEN | PLAN-01 |  |
| CORE-A-11 | low | OPEN | PLAN-01 |  |
| CORE-A-12 | low | OPEN | PLAN-01 |  |
| CORE-A-13 | low | OPEN | PLAN-01 |  |
| CORE-A-14 | low | OPEN | PLAN-01 |  |
| CORE-A-16 | low | OPEN | PLAN-01 |  |
| CORE-A-26 | low | OPEN | PLAN-01 |  |
| CORE-A-17 | low | OPEN | PLAN-01 |  |
| CORE-A-18 (a, range) | low | OPEN | PLAN-01 |  |
| CORE-A-18 (b, module texts) | low | OPEN | PLAN-01 |  |
| CORE-A-19 | low | OPEN | PLAN-01 |  |
| CORE-A-20 | low | OPEN | PLAN-01 |  |
| CORE-A-21 | low | FIXED |  | git-core/doc/usage.adoc Setup and Wiring order say to install the refusing system reader first, with the reason; doc/duties.adoc lists it as a duty. "Optionally" is gone. |
| CORE-A-22 (a, history) | low | OPEN | PLAN-01 |  |
| CORE-A-22 (b, plan ids) | low | OPEN | PLAN-01 |  |
| CORE-A-23 | info | OPEN | PLAN-01 |  |
| CORE-A-24 | info | OPEN | PLAN-01 |  |
| CORE-B-4 | medium | FIXED |  | `mergeBases` drops bases merged into another (git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java:924-990, `withoutAncestors`). Test RepositoryReaderMergeBaseTest.ancestorWithLate |
| CORE-B-1 | medium | FIXED |  | InCoreWriter reads the parent through `RepositoryReader.readIndex`, a tree with one name twice is FAILED. Tests via `MalformedObjects` two-files and file-and-directory trees; design GDR-CORE-4 and usa |
| NEW-CORE-B-1 | medium | IN-FLIGHT |  | open at HEAD. Plan 65 (.plan/local/worktrees/65-what-a-save-and-a-finalize-take, its report line names #314) closes it: DocumentFinalization refuses a changed path whose UTF-8 bytes differ from the ra |
| CORE-B-2 | low | FIXED |  | `mergeTrees` measures base and both tips with `TreeBound.require` before the merger (git-core/src/main/java/de/cuioss/git/document/core/InCoreMerger.java, `refuseUnbounded`); TreeBound.java reads ever |
| CORE-B-3 | low | OPEN | PLAN-01 |  |
| CORE-B-5 | low | OPEN | PLAN-01 |  |
| CORE-B-10 | low | OPEN | PLAN-01 |  |
| CORE-B-9 | low | OPEN | PLAN-01 |  |
| CORE-B-12 | low | OPEN | PLAN-01 |  |
| CORE-B-11 | low | OPEN | PLAN-01 |  |
| CORE-B-14 | low | OPEN | PLAN-01 |  |
| CORE-B-6 | low | OPEN | PLAN-01 |  |
| CORE-B-7 | low | OPEN | PLAN-01 |  |
| CORE-B-8 | low | OPEN | PLAN-01 |  |
| CORE-B-13 | low | OPEN | PLAN-01 |  |
| CORE-B-15 | info | OPEN | PLAN-01 |  |
| CORE-B-16 | info | OPEN | PLAN-01 |  |
| CORE-C-1 | high | FIXED |  | WT/JGitWorktreeOperations.java:1208 puts the skip-worktree entries back (WT/SparseEntries.java), a failed staging writes the index back, a listed path outside the cone is refused (WT/ListedPaths.java) |
| CORE-C-2 | high | FIXED |  | WT/JGitWorktreeOperations.java:1580 `refuseLinkedReftable`, used by every operation; WTT/RepositoryStatesTest.java `linkedTreeOfGitRefused`, `additionRefused`; usage.adoc Limits "`reftable`". |
| CORE-C-3 | high | FIXED |  | WT/JGitWorktreeOperations.java:1540 `openRepository` requires `root/.git`, no parent search; WTT/RepositoryStatesTest.java `removedRootIsNoRepository`. |
| CORE-C-4 | medium | FIXED |  | WT/JGitWorktreeOperations.java:1133, :1213 refuse a null-id gitlink and restore the index; WTT/CommitGitEntriesTest.java `directoryWithoutACommitIsRefused`. |
| CORE-C-5 | medium | FIXED |  | WT/AbandonedAddition.java removes what a crashed addition left (WTT/CrashedAdditionTest.java). The "Left:" cases are documented limits: usage.adoc Limits "A crashed addition". |
| CORE-C-6 | medium | FIXED |  | WT/LinkedWorktrees.java:192, :209 decide `prunable` from attributes; WTT/RemovalGuardsTest.java `treeWithoutAccessIsNotPrunable`. |
| CORE-C-7 | medium | FIXED |  | WT/JGitWorktreeOperations.java:1077, :1117 `concludesMerge`; WTT/CommitConcludesMergeTest.java `mergeResolvedToOurSideIsConcluded`. |
| CORE-C-9 | medium | FIXED |  | WT/JGitWorktreeOperations.java:1018 `holdsSubmoduleRepository`; WTT/RemovalGuardsTest.java `treeWithASubmoduleIsRefused`; usage.adoc Limits "Submodules". |
| CORE-C-12 | medium | FIXED |  | WT/JGitWorktreeOperations.java:869, WT/LinkedWorktrees.java:252 `operationBranches`; WTT/CrashedAdditionTest.java `stoppedRebaseHoldsItsBranch`. |
| CORE-C-18 | medium | FIXED |  | WT/ListedPaths.java:222, :282 `isBelowGitEntry`, `PATH_REFUSED`. |
| CORE-C-23 | medium | FIXED |  | TM/HermeticGitConfigurationExtension.java:188 answers no XDG directory; TT/HermeticGitConfigurationTest.java `shouldKeepHostIgnoreFileOut`; design.adoc GDR-TEST-4 and the annotation Javadoc name the f |
| CORE-C-8 | low | OPEN | PLAN-02 |  |
| CORE-C-10 | low | OPEN | PLAN-02 |  |
| CORE-C-11 | low | OPEN | PLAN-02 |  |
| CORE-C-13 | low | OPEN | PLAN-02 |  |
| CORE-C-14 | low | FIXED |  | WT/JGitWorktreeOperations.java:1310 `unstageLinkedRoots` writes through `ListedPaths.write` (WT/ListedPaths.java:413), which throws `IOException` on `false`. |
| CORE-C-15 | low | OPEN | PLAN-02 |  |
| CORE-C-16 | low | OPEN | PLAN-02 |  |
| CORE-C-17 | low | OPEN | PLAN-02 |  |
| CORE-C-19 | low | OPEN | PLAN-02 |  |
| CORE-C-22/small/1 | low | OPEN | PLAN-02 |  |
| CORE-C-22/small/2 | low | OPEN | PLAN-02 |  |
| CORE-C-22/small/3 | low | OPEN | PLAN-02 |  |
| CORE-C-22/small/4 | low | OPEN | PLAN-02 |  |
| CORE-C-22/small/5 | low | PARTLY | PLAN-02 |  |
| CORE-C-22/small/6 | low | OPEN | PLAN-02 |  |
| CORE-C-24 | low | OPEN | PLAN-02 |  |
| CORE-C-25 | low | OPEN | PLAN-02 |  |
| CORE-C-26 | low | OPEN | PLAN-02 |  |
| CORE-C-27 | low | OPEN | PLAN-04 |  |
| CORE-C-28 | low | PARTLY | PLAN-02 |  |
| CORE-C-29 | low | OPEN | PLAN-02 |  |
| CORE-C-30/small/1 | low | OPEN | PLAN-02 |  |
| CORE-C-30/small/2 | low | OPEN | PLAN-02 |  |
| CORE-C-30/small/3 | low | OPEN | PLAN-02 |  |
| CORE-C-30/small/4 | low | OPEN | PLAN-02 |  |
| CORE-C-30/small/5 | low | OPEN | PLAN-02 |  |
| CORE-C-30/small/6 | low | OPEN | PLAN-02 |  |
| CORE-C-30/small/7 | low | OPEN | PLAN-02 |  |
| NEW-CORE-C-1 | low | OPEN | PLAN-02 |  |
| CORE-C-20 | info | OPEN | PLAN-02 |  |
| CORE-C-21 | info | PARTLY | PLAN-02 |  |
| CORE-C-31/small/1 | info | OPEN | PLAN-02 |  |
| CORE-C-31/small/2 | info | OPEN | PLAN-02 |  |
| CORE-C-31/small/3 | info | OPEN | PLAN-02 |  |
| STORE-A-1 | medium | FIXED |  | `git-store/src/main/java/de/cuioss/git/document/store/DocumentFinalization.java:555-584` asks the remote after `UNREACHABLE` and `FAILED` too; `:429-436`, `:967-985` answer the newest version again. T |
| NEW-STORE-A-1 | medium | PARTLY | PLAN-06 |  |
| STORE-A-5 | medium | FIXED |  | `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java:170-226` counts the caller's own former saves as no conflict; `LostAnswerSaveTest`; `StoreWriter.java:463-470` (Javadoc), `git-stor |
| STORE-A-4 | medium | IN-FLIGHT |  | Open at HEAD; plan 65 closes it (checks expected paths in `ExplicitSave.save`, compares expected ids for step edits, moves and binaries in `SaveAttempt.applyWithStep`, a directory reads as absent; `Sa |
| STORE-A-13 | medium | FIXED |  | `git-store/src/main/java/de/cuioss/git/document/store/SaveMessage.java:77-80` refuses the finalize subject of any document on every branch; `FinalizeVersionTest.saveWithFinalizeSubjectOfAnotherDocumen |
| STORE-A-2 | medium | IN-FLIGHT |  | Open at HEAD (`IdentityTrailers.java:450-458` refuses only lines starting `---`); plan 65 closes it together with STORE-D-2 (`IdentityTrailersTest`, `SaveInputTest`). |
| STORE-A-3 | medium | IN-FLIGHT |  | Open at HEAD; plan 65 closes it (`InCoreWriter` accepts a put that replaces a directory whose files the write all deletes; `ReplacedDirectoryTest`). |
| STORE-A-6 | low | OPEN | PLAN-01, PLAN-03 |  |
| STORE-A-7 | low | OPEN | PLAN-03 |  |
| STORE-A-9 | low | FIXED |  | #305: `doc/requirements/git-store.adoc:128-133` (GDR-STORE-6), `DocumentFinalization.java:429-436`, `FinalizeRepeatTest`. |
| STORE-A-10 | low | OPEN | PLAN-03 |  |
| STORE-A-11 | low | OPEN | PLAN-03 |  |
| STORE-A-12 | low | OPEN | PLAN-03 |  |
| STORE-A-15 | low | OPEN | PLAN-01, PLAN-03 |  |
| STORE-A-16 | low | PARTLY | PLAN-03 |  |
| save/small/1 (STORE-A-8, GIT_STORE-101) | low | OPEN | PLAN-03 |  |
| save/small/2 (STORE-A-8, GIT_STORE-106) | low | OPEN | PLAN-03 |  |
| save/small/3 (STORE-A-14, StoreOutcome person search) | low | OPEN | PLAN-03 |  |
| save/small/4 (STORE-A-14, general.adoc) | low | OPEN | PLAN-03 |  |
| save/small/5 (STORE-A-14, outcome cause lists) | low | OPEN | PLAN-03 |  |
| STORE-A-17 | info | OPEN | PLAN-03 |  |
| STORE-B-1 | medium | FIXED |  | `AuthoredWrites.java:152`, `ExplicitSave.java:443`, `AnchorVerification.java:755` use `GitIdentity.isFullCommitId`; no `ObjectId.isId` is left in git-store main. `ExpectedDraftTest:325-345` covers U+0 |
| STORE-B-2 | medium | IN-FLIGHT |  | Open at HEAD (`Binaries.java:249-271`, `CloneWrites.java:219-297` check no commit id and say nothing); plan 65 states it in the Javadoc of `Binaries.open`, `usage.adoc` (WARNING), `design.adoc` and `d |
| STORE-B-3 | medium | IN-FLIGHT |  | Open at HEAD (`StoreConfiguration.java:45`, `git-store/doc/usage.adoc:94`, `design.adoc:2831`, `StoreConfigurationTest:309` `unknownKeysIgnored`); plan 65 refuses unknown keys of the git-store section |
| STORE-B-4 | medium | FIXED |  | By documents (owner's decision of 2026-12-28): upload named as lock holder in `RepositoryGuard.java:37-40`, `:95`, `DraftExpiry.java:61-66`, `StoreWriter.java:917`, `design.adoc:1279`; `usage.adoc`, _ |
| STORE-B-5 | medium | FIXED |  | `DraftExpiry.java:553` runs the collection through `RepositoryReader.read`; `DraftExpiryFaultsTest:313`; `design.adoc:1304-1305`. |
| STORE-B-6 | medium | FIXED |  | `DraftExpiry.java:480-488` keeps and counts an unreadable draft; `DraftExpiryFaultsTest:337`, `:551`, `:600`; `usage.adoc:616-646`. That such a draft stops the garbage collection until it is removed i |
| STORE-B-7 | medium | FIXED |  | `DraftExpiry.java:330-340` answers `ExpiryReport` with `OK` once a draft was deleted; `:369` logs `GIT_STORE-4` however the deletes end; `DraftExpiryFaultsTest:381`. |
| NEW-STORE-B-1 | low | OPEN | PLAN-03 |  |
| NEW-STORE-B-2 | low | OPEN | PLAN-03 |  |
| STORE-B-8 | low | OPEN | PLAN-03 |  |
| STORE-B-9 | low | OPEN | PLAN-03 |  |
| STORE-B-10 | low | OPEN | PLAN-03 |  |
| STORE-B-11 | low | OPEN | PLAN-03 |  |
| STORE-B-12 | low | OPEN | PLAN-03 |  |
| STORE-B-13 | low | OPEN | PLAN-03 |  |
| STORE-B-20 | low | PARTLY | PLAN-03 |  |
| drafts/small/1 (STORE-B-14, BinaryRef) | low | OPEN | PLAN-03 |  |
| drafts/small/2 (STORE-B-14, design overloads) | low | OPEN | PLAN-03 |  |
| drafts/small/3 (STORE-B-15) | low | FIXED |  | `git-store/doc/design.adoc:360-363` and `doc/adr/0003-Drafts_are_per-user_references_that_are_never_pushed.adoc` (the bullet "A missing target branch starts at ...") say that the branch of a per-key c |
| drafts/small/4 (STORE-B-16, implemented list) | low | OPEN | PLAN-03 |  |
| drafts/small/5 (STORE-B-16, finders) | low | OPEN | PLAN-03 |  |
| drafts/small/6 (STORE-B-16, removed method) | low | OPEN | PLAN-03 |  |
| drafts/small/7 (STORE-B-16, duration bound) | low | OPEN | PLAN-03 |  |
| drafts/small/8 (STORE-B-16, ADR-0015) | low | OPEN | PLAN-03 |  |
| drafts/small/9 (STORE-B-16, "a path") | low | OPEN | PLAN-03 |  |
| drafts/small/10 (STORE-B-16, historical sentence) | low | OPEN | PLAN-03 |  |
| STORE-B-17 | info | OPEN | PLAN-03 |  |
| STORE-B-18 | info | OPEN | PLAN-03 |  |
| STORE-B-19 | info | OPEN | PLAN-03 |  |
| STORE-C-1 | medium | FIXED |  | #308 is there: `git-store/src/main/java/de/cuioss/git/document/store/CloneSchedules.java:153-155` refuses `fetch`, `.../CloneWrites.java:384` and `.../ExplicitSave.java:438,504` refuse finalize and sa |
| STORE-C-2 | medium | FIXED |  | #293: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java:873` lists through `RepositoryReader.references` (`git-core/.../CheckedReferences.java:383`, `Files.walkFileTree`); a failur |
| STORE-C-3 | medium | FIXED |  | #308: `StoreEvents` hands the moves to every other writer (`handOver`, `.../StoreEvents.java:424,445`; `git-store/doc/design.adoc` "Several writers"); `SeveralWritersTest`. |
| STORE-C-4 | medium | FIXED |  | #308: `.../ListenerDispatch.java:758-825` requeues an unread move, logs `GIT_STORE-127` and calls `missed`; `CommitListenerTest.unreadMoveIsDeliveredByTheNextOperation` (848). |
| STORE-C-5 | low | OPEN | PLAN-04 |  |
| STORE-C-6 | low | FIXED |  | #293: `.../ListenerDispatch.java:487-506` throws `UncheckedIOException` while the branches cannot be listed in full; `CommitListenerTest.subscriptionWithoutAStartIsRefused` (422), `subscriptionToADama |
| STORE-C-7 | low | OPEN | PLAN-04 |  |
| STORE-C-8 | low | FIXED |  | `.../CloneSchedules.java:159-167` emits through `events.emission(updates)` in try-with-resources; `TakenOutBranchTest:345` throws out of `fetchFor`. (`git-store/doc/design.adoc:1909,3671` still name o |
| STORE-C-9 | low | OPEN | PLAN-04 |  |
| STORE-C-10 | low | OPEN | PLAN-04 |  |
| STORE-C-11 | low | OPEN | PLAN-04 |  |
| STORE-C-12 | low | PARTLY | PLAN-04 |  |
| STORE-C-13 | low | OPEN | PLAN-04 |  |
| STORE-C-14 | low | OPEN | PLAN-04 |  |
| STORE-C-17 | low | OPEN | PLAN-04 |  |
| STORE-C-19 | low | PARTLY | PLAN-04 |  |
| STORE-C-15 (row 1, also small/1) | low | OPEN | PLAN-04 |  |
| STORE-C-15 (row 2, also small/2) | low | OPEN | PLAN-04 |  |
| STORE-C-16 | low | OPEN | PLAN-04 |  |
| NEW-STORE-C-1 | low | OPEN | PLAN-04 |  |
| STORE-C-18 | info | PARTLY | PLAN-04 |  |
| STORE-C-20/1 | info | OPEN | PLAN-04 |  |
| STORE-C-20/2 | info | OPEN | PLAN-04 |  |
| STORE-C-20/3 | info | OPEN | PLAN-04 |  |
| STORE-C-20/4 | info | OPEN | PLAN-04 |  |
| STORE-C-20/5 | info | OPEN | PLAN-04 |  |
| STORE-C-20/6 | info | OPEN | PLAN-04 |  |
| STORE-C-20/7 | info | NOTHING-TO-DO |  | a requeued move goes to the end of the queue (`.../ListenerDispatch.java:858-861`); observation only. |
| STORE-C-20/8 | info | NOTHING-TO-DO |  | `advanced` keeps every tip that is no ancestor (`.../ListenerDispatch.java:1003-1019`); grows by one per forced move, small in practice. ## Part: git-store-signatures.adoc |
| STORE-D-1 | high | FIXED |  | #262: `.../SignatureVerification.java:697-704` looks up the key first and `committerTime` (`:718-724`) turns an unreadable time into `OUTSIDE_VALIDITY`; `BranchHoldTest.unreadableCommitterTime` (1747) |
| NEW-STORE-D-1 | medium | FIXED |  | #297 (branch-by-branch fetch, `GIT_STORE-126`; `BranchFaultTest.unparsableCommitStopsItsBranchAlone`). The rest (a tag or notes reference at such a commit ends every fetch) is a documented limit: `git |
| STORE-D-2 | medium | IN-FLIGHT |  | open at HEAD (`.../IdentityTrailers.java:450-458` checks `---` only). 65-what-a-save-and-a-finalize-take closes it: refuses control characters but line breaks and tab, a scissors line and reserved-tra |
| STORE-D-3 | medium | IN-FLIGHT |  | 66-proofs-read-once-and-refusals-tested closes it: `SshSignaturesTest.handBuiltBlob` covers preamble, version, trailing bytes, hash name, sha256, signature type and length; `malformed` asserts the rea |
| STORE-D-4 | low | OPEN | PLAN-04 |  |
| STORE-D-5 | low | OPEN | PLAN-04 |  |
| STORE-D-6 | low | OPEN | PLAN-04 |  |
| STORE-D-7 | low | OPEN | PLAN-01, PLAN-04 |  |
| STORE-D-8 | low | OPEN | PLAN-04 |  |
| STORE-D-11 | low | OPEN | PLAN-04 |  |
| STORE-D-13 | low | PARTLY | PLAN-04 |  |
| STORE-D-14 | low | OPEN | PLAN-04 |  |
| STORE-D-15 | low | OPEN | PLAN-04 |  |
| STORE-D-16 | low | OPEN | PLAN-04 |  |
| STORE-D-17 | low | OPEN | PLAN-04 |  |
| STORE-D-20 | low | OPEN | PLAN-04 |  |
| STORE-D-9 | low | OPEN | PLAN-04 |  |
| STORE-D-10 | low | OPEN | PLAN-04 |  |
| STORE-D-12 | low | OPEN | PLAN-04 |  |
| STORE-D-18 | info | OPEN | PLAN-04 |  |
| STORE-D-19 | info | OPEN | PLAN-04 |  |
| STORE-D-21 | info | OPEN | PLAN-04 |  |
| STORE-E-1 | medium | FIXED |  | `Kind.PROOF_WITHOUT_SUBJECT` reported at `store/AnchorVerification.java:516-531`; tests `store-test/AnchorVerificationTest` `WithoutSubject` (from :434). `git-store/doc/usage.adoc:1160-1184` states wh |
| STORE-E-2 | medium | FIXED |  | `store/AnchorVerification.java:86-91`, `git-store/doc/design.adoc:2410-2418` and `usage.adoc:1207-1213` say what the fix line claims; test `WithoutSubject#replacedNewestCheckpoint`. |
| STORE-E-3 | medium | FIXED |  | `Report.times()` and `PROVEN_AGAIN` (`store/AnchorVerification.java:280-296, 427-434`), `GIT_STORE-120` (`store/FetchedAnchoring.java:88,140`); owner's decision on early or late times recorded at `des |
| STORE-E-4 | medium | FIXED |  | counts printed and exit 2 without a subject (`store/VerifyAnchors.java:162-173`); test `VerifyAnchorsTest.noSubjectExitsTwo`; mirror clone stated at `usage.adoc:1201-1205`. |
| STORE-E-5 | medium | FIXED |  | list measured before the write (`store/AnchorEngine.java:503-508`), test `CheckpointsTest.listAboveTheBoundMakesNoCheckpoint`, limit documented in `usage.adoc:1342-1346`. |
| STORE-E-6 | medium | PARTLY | PLAN-05 |  |
| STORE-E-8 | medium | FIXED |  | a checkpoint dated ahead by more than 5 minutes does not wait (`store/Checkpoints.java:276-283`, `GIT_STORE-119`); test `CheckpointsTest.newestCheckpointDatedAhead`; design and usage state the clock. |
| STORE-E-9 | medium | FIXED |  | `INCOMPLETE` with detail and `GIT_STORE-118` for both cases (`store/AnchorEngine.java:509-528`); tests `CheckpointsTest.unkeptCheckpointNotPushed`, `untaggedCheckpointIsTold`. |
| STORE-E-18 | medium | FIXED |  | `store-test/AnchorVerificationTest` `Guards`: `shallowRepository` (:850), `deletedListedTag` (:868), `listedNotesReference` (:887). |
| STORE-E-7 | low | FIXED |  | fixed as a side effect of STORE-E-8: `store/Checkpoints.java:276-277` computes `ahead` first, so `time.plus(interval)` is never evaluated for a time after the clock plus 5 minutes, and no `DateTimeExc |
| STORE-E-10 | low | OPEN | PLAN-05 |  |
| STORE-E-11 | low | OPEN | PLAN-05 |  |
| STORE-E-12 | low | OPEN | PLAN-05 |  |
| STORE-E-13 | low | OPEN | PLAN-01 |  |
| STORE-E-14 | low | IN-FLIGHT |  | at HEAD `store/AnchorVerification.java:576-586` reads the whole notes tree per notes commit. Branch 66 (commit d4ad01d9) closes it with `core/NotesChain` and `AnchorVerificationCostTest`. Rest: the br |
| STORE-E-15 | low | PARTLY | PLAN-05 |  |
| NEW-STORE-E-1 | low | FIXED |  | `git-store/doc/usage.adoc:1113-1159` "Protect the references on the Git server"; requirements GDR-STORE-17 (`doc/requirements/git-store.adoc`) demands the protection of the notes. |
| STORE-E-19 | low | OPEN | PLAN-05 |  |
| git-store-anchoring/small/1 | low | OPEN | PLAN-05 |  |
| git-store-anchoring/small/2 | low | OPEN | PLAN-05 |  |
| git-store-anchoring/small/3 | low | OPEN | PLAN-05 |  |
| git-store-anchoring/small/4 | low | OPEN | PLAN-05 |  |
| git-store-anchoring/small/5 | low | OPEN | PLAN-05 |  |
| git-store-anchoring/small/6 | low | OPEN | PLAN-05 |  |
| git-store-anchoring/small/7 | low | OPEN | PLAN-05 |  |
| STORE-E-20 | info | OPEN | PLAN-05 |  |
| STORE-E-21 | info | OPEN | PLAN-05 |  |
| TS-1 | medium | FIXED |  | `Report.times()` keeps each `genTime` (`store/AnchorVerification.java:280-296`); `git-timestamp/doc/usage.adoc:183-189` says where to read it; tests `Rfc3161AnchoringTest`, `AnchorVerificationTest.Pro |
| TS-3 | medium | FIXED |  | `ts-test/Rfc3161VerifyTest.java:521-532` `shouldRejectTokenNamingNoSignerCertificate`; rule listed in `git-timestamp/doc/design.adoc:419-422, 554-558`. |
| TS-2 | low | OPEN | PLAN-05 |  |
| TS-4 | low | OPEN | PLAN-05 |  |
| TS-5 | low | PARTLY | PLAN-05 |  |
| TS-6 | low | OPEN | PLAN-05 |  |
| TS-7 | low | OPEN | PLAN-05 |  |
| TS-8 | low | OPEN | PLAN-05 |  |
| TS-9 | low | PARTLY | PLAN-05 |  |
| TS-11 | low | PARTLY | PLAN-05 |  |
| TS-12 | low | OPEN | PLAN-05 |  |
| TS-13 | low | OPEN | PLAN-05 |  |
| TS-18 | low | OPEN | PLAN-05 |  |
| git-timestamp/small/1 (TS-14) | low | OPEN | PLAN-05 |  |
| git-timestamp/small/2 (TS-14) | low | OPEN | PLAN-05 |  |
| git-timestamp/small/3 (TS-14) | low | OPEN | PLAN-05 |  |
| git-timestamp/small/4 (TS-14) | low | OPEN | PLAN-05 |  |
| TS-10 | info | OPEN | PLAN-05 |  |
| TS-15 | info | PARTLY | PLAN-05 |  |
| TS-16 | info | OPEN | PLAN-05 |  |
| TS-17 | info | OPEN | PLAN-05 |  |
| TS-19 | info | OPEN | PLAN-05 |  |
| FORMS-B-1 | high | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/YamlReader.java:188` and `git-directory/src/main/java/de/cuioss/git/document/directory/DirectoryYaml.java:155` catch `NumberFormatException`; the  |
| FORMS-B-2 | high | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/MatchBudget.java:92` bounds a matched text at 4096; `MandatoryFields.java:185` matches names through the budget; limit stated in `git-forms/doc/us |
| NEW-FORMS-B-1 | high | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/YamlReader.java:136-139` sizes the read buffer to the text; `DirectoryYaml.java:121` does the same. |
| FORMS-B-3 | medium | FIXED |  | `CountedEvaluations` is the evaluator factory (`git-forms/src/main/java/de/cuioss/git/document/forms/SchemaValidator.java:252`); limit of 131,072 in `git-forms/doc/usage.adoc:1727-1741`. No rest named |
| FORMS-B-4 | medium | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java:173-176` refuses another `$schema` at every schema object and at enclosing objects. |
| FORMS-B-6 | medium | FIXED |  | `git-forms/doc/usage.adoc:1178-1180` and ADR-0017:85-87 state that a marked property stays in the schema; no detection of a rename, which is the documented limit. |
| FORMS-B-18 | medium | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/DistinctItems.java` evaluates `uniqueItems` with a hash set (tests `DistinctItemsTest`, `UniqueItemsTest`). |
| FORMS-B-5 | low | FIXED |  | `YamlDocumentCodec.java:152` has the package-private `encode(value, path)` returning a result, used by `DraftStaging.java:184,467`, `StageChecks.java:176`, `Attachments.java:405`, `TransitionStep.java |
| FORMS-B-7 | low | OPEN | PLAN-06 |  |
| FORMS-B-8 | low | OPEN | PLAN-06 |  |
| FORMS-B-9 | low | OPEN | PLAN-06 |  |
| FORMS-B-10 | low | OPEN | PLAN-06 |  |
| FORMS-B-11 | low | OPEN | PLAN-06 |  |
| FORMS-B-12 | low | OPEN | PLAN-06 |  |
| FORMS-B-13 | low | OPEN | PLAN-06 |  |
| FORMS-B-17 | low | OPEN | PLAN-06 |  |
| FORMS-B-14 (forms-schema/small/1) | low | PARTLY | PLAN-06 |  |
| FORMS-B-15 (forms-schema/small/2, reason of gdr-personal) | low | FIXED |  | `git-forms/doc/design.adoc:271` quotes `gdr-personal: on a schema that marks no field`, equal to `SchemaChecks.MARKS_NO_FIELD`. |
| FORMS-B-15 (forms-schema/small/3, table of reasons) | low | PARTLY | PLAN-06 |  |
| FORMS-B-15 (forms-schema/small/4, keywords followed for gdr) | low | OPEN | PLAN-06 |  |
| FORMS-B-15 (forms-schema/small/5, gdr- markers) | low | OPEN | PLAN-06 |  |
| FORMS-B-15 (forms-schema/small/6, size limit of a YAML text) | low | PARTLY | PLAN-06 |  |
| FORMS-B-15 (forms-schema/small/7, Failure analysis) | low | PARTLY | PLAN-06 |  |
| FORMS-B-16 (forms-schema/small/8, module and package Javadoc) | low | OPEN | PLAN-06 |  |
| FORMS-B-16 (forms-schema/small/9, log message sentence) | low | OPEN | PLAN-06 |  |
| FORMS-B-16 (forms-schema/small/10, counts and exponent bound) | low | OPEN | PLAN-06 |  |
| FORMS-B-19 (forms-schema/small/11, y and n) | low | OPEN | PLAN-06 |  |
| FORMS-B-19 (forms-schema/small/12, kinds of collection) | low | OPEN | PLAN-06 |  |
| FORMS-A-1 | high | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionGuards.java:366-379` (`unknownEntry`, detail at `:89`), applied per attempt; `git-forms/doc/usage.adoc:1205-1207`. |
| FORMS-A-9 | high | FIXED |  | `TransitionRunner.java:686-701` takes the entering commit and `TransitionContext.java:566-590` (`finalizeComplete`) asks whether a version holds it. PLAN-64 keeps the rule. |
| FORMS-A-2 | medium | FIXED |  | bound from the version before; the rest named in the `*Fixed:*` line is a documented limit (`git-forms/doc/usage.adoc:1808-1812`). PLAN-64 removes `distinct-from` altogether. |
| FORMS-A-3 | medium | FIXED |  | `TransitionGuards.java:58,290-295` and `Attachments.java:305` refuse an undeclared state; `UndeclaredStateTest`; `usage.adoc:1813-1820`. |
| FORMS-A-4 | medium | FIXED |  | `VerifyFourEyes.java:664-700` reads the commits between versions for every transition with the rule; the rest (saves after the highest version) is a documented limit (`usage.adoc:1805-1806`). |
| FORMS-A-7 | medium | FIXED |  | the sentence "never undoes another writer's change" is gone; `usage.adoc:500-517` shows both cases with `LoadedFileEditTest`. |
| FORMS-A-8 | medium | FIXED |  | `git-forms/src/test/java/de/cuioss/git/document/forms/UnusableCounterTest.java:72-110`, four counters. |
| NEW-forms-a-1 | medium | FIXED |  | `DraftStaging.java:439-471` takes the last edit of the stage's own part as its content; `StageOperationOwnPartTest`; `usage.adoc:675`. |
| FORMS-A-5 | low | IN-FLIGHT |  | PLAN-64, deliverable 3 removes `distinct-from` and `editors`, so no list remains. NOT yet in its diff (deliverables 1-2 only): re-check after landing. At HEAD the newest-only rule is at `TransitionGua |
| FORMS-A-6 | low | OPEN | PLAN-06 |  |
| FORMS-A-10 | low | OPEN | PLAN-06 |  |
| FORMS-A-11 | low | OPEN | PLAN-06 |  |
| FORMS-A-12 (forms-workflow/small/1, refused workflows) | low | FIXED |  | `Workflow.java` is gone (ADR-0019, #302); the rules are listed in `DocumentUnits.java:84-96`, with intermediate-save under `document.distinct-from` and the save between finalized states under `documen |
| FORMS-A-12 (forms-workflow/small/2, INVALID) | low | PARTLY | PLAN-06 |  |
| FORMS-A-12 (forms-workflow/small/3, CHANGED_SINCE_REVIEW) | low | FIXED | | #317: the Javadoc of `FormsOutcome.CHANGED_SINCE_REVIEW` describes the revision and the content |
| FORMS-A-13 (forms-workflow/small/4, diagram) | low | OPEN | PLAN-06 |  |
| FORMS-A-16/1 (`editors` as transition id) | info | NOTHING-TO-DO |  | the report asks no change; PLAN-64 removes the word. |
| FORMS-A-16/2 (bidirectional isolates) | info | PARTLY | PLAN-06 |  |
| FORMS-A-16/3 (file mode passes a completed stage) | info | OPEN | PLAN-06 |  |
| FORMS-A-16/4 (clone of another writer) | info | NOTHING-TO-DO |  | the constructor still takes `repository` beside `writer` without comparing them (`DocumentTransitions.java`, constructor; `Attachments.java:131` uses `writer.repository()`). The report asks no change. |
| FORMS-A-16/5 ("JLS 21") | info | OPEN | PLAN-06 |  |
| FORMS-C-1 | medium | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java:132-157` asks `DocumentIndex.current(...)` first and answers `UNAVAILABLE`; Javadoc, usage Limits and `DeadlinesTest` (NotCurrent,  |
| FORMS-C-2 | medium | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyOutput.java:253-258` prints `checked: <n>` and exits 2 on zero; `VerifyOutputTest#mistypedCollection`. No rest. |
| FORMS-C-3 | medium | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/OutputCheck.java:301-316` takes every directory with `document.yaml` or `report.adoc`; linked data, part or fragment is `MALFORMED` (`:346-349`, ` |
| FORMS-C-4 | medium | PARTLY | owner |  |
| FORMS-C-5 | medium | FIXED |  | `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentDefinition.java:56,202` refuses a `when` the schema cannot hold; `WhenReachabilityTest`. The rest (open schema, pointer from a list item o |
| FORMS-C-6 | low | OPEN | PLAN-07 |  |
| FORMS-C-7 | low | OPEN | PLAN-07 |  |
| FORMS-C-8 | low | OPEN | PLAN-07 |  |
| FORMS-C-9 | low | OPEN | PLAN-07 |  |
| FORMS-C-10 | low | OPEN | PLAN-07 |  |
| FORMS-C-11 | low | OPEN | PLAN-07 |  |
| FORMS-C-12 | low | OPEN | PLAN-07 |  |
| FORMS-C-13 | low | OPEN | PLAN-07 |  |
| FORMS-C-14 | low | OPEN | PLAN-07 |  |
| FORMS-C-15 | low | PARTLY | PLAN-07 |  |
| FORMS-C-16 | low | IN-FLIGHT |  | open at HEAD (`git-store/.../StoreIndex.java:793-797` drops non-regular files). Plan 66 (commit 1f89257c) tells the contributor the withheld paths; `DocumentIndex.contributor` there keeps a document w |
| FORMS-C-17 | low | OPEN | PLAN-07 |  |
| FORMS-C-18 | low | OPEN | PLAN-07 |  |
| git-forms-output/small/1 | low | OPEN | PLAN-07 |  |
| git-forms-output/small/2 | low | OPEN | PLAN-07 |  |
| git-forms-output/small/3 | low | OPEN | PLAN-07 |  |
| git-forms-output/small/4 | low | OPEN | PLAN-07 |  |
| git-forms-output/small/5 | low | OPEN | PLAN-07 |  |
| git-forms-output/small/6 | low | OPEN | PLAN-07 |  |
| FORMS-C-19 | low | OPEN | PLAN-07 |  |
| NEW-forms-c-1 | low | OPEN | PLAN-07 |  |
| NEW-forms-c-2 | low | OPEN | PLAN-07 |  |
| git-forms-output/tests-table | low | PARTLY | PLAN-07 |  |
| TEST-1 | low | OPEN | PLAN-07 |  |
| TEST-2 | medium | IN-FLIGHT |  | plan 66 closes the rest. Already covered at HEAD: other state on a save attempt (now `TransitionStep.java:390`; `StatusOnSaveTest#rivalMovedTheStateBeforeASelfLoop`), the four counter refusals (`Unusa |
| TEST-3 | low | OPEN | PLAN-01, PLAN-02, PLAN-05, PLAN-07, PLAN-09 |  |
| TEST-4 | low | OPEN | PLAN-10 |  |
| NEW-tests-1 | low | PARTLY | PLAN-05, PLAN-07 |  |
| tests/small/1 | low | OPEN | PLAN-04 |  |
| tests/small/2 | low | OPEN | PLAN-02 |  |
| DIR-A-1 | high | FIXED |  | #266. `git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java` (`holder`, `createdOnTip`, `boundOnTip`, about :1675) check `unreadableHolds` of `PersonIndex`, `GIT_DIRECT |
| DIR-A-2 | medium | FIXED |  | #259. `GitPersonDirectory.java:1196-1209` answers `UNAVAILABLE` while erasures are unreadable (`PersonIndex.java` `readErasures`, about :443); GDR-DIR-4 in `doc/requirements/git-directory.adoc`; `Unre |
| DIR-A-3 | medium | FIXED |  | #259/#268. The subject-hash link is stated in `git-directory/doc/design.adoc` (GDR-DIR-6), `usage.adoc` (about :745-758), `doc/concepts/data-protection.adoc`, `doc/concepts/git-store.adoc` (about :380 |
| DIR-A-4 | medium | FIXED |  | #259. `namesUnbound` is gone; `namesBound` (`GitPersonDirectory.java:3571-3578`) guards every write; `ErasedAuthorTest`. The rest is documented (`design.adoc` about :1046, `usage.adoc` about :530). |
| DIR-A-8 | medium | FIXED |  | #259/#275. `saveNameAndMemberships` exists; `usage.adoc` "Periodic confirmation" (about :600) and the concept "Staying Current" describe it. |
| DIR-A-5 | low | FIXED |  | #285. The repair of a wrong binding is described: CAUTION and Open Question 1 in `doc/concepts/directory-and-catalogs.adoc` (about :620-712), CAUTION at `git-directory/doc/usage.adoc:495`. |
| DIR-A-9 | low | PARTLY | PLAN-08 |  |
| DIR-A-10 | low | OPEN | PLAN-10 |  |
| DIR-A-11 | low | PARTLY | PLAN-08 |  |
| DIR-A-12 | low | OPEN | PLAN-08 |  |
| DIR-A-13 | low | OPEN | PLAN-08 |  |
| DIR-A-14 | low | OPEN | PLAN-08 |  |
| DIR-A-18 | low | OPEN | PLAN-08 |  |
| NEW-dir-a-1 | low | OPEN | PLAN-08 |  |
| DIR-A-6 | low | OPEN | PLAN-08 |  |
| DIR-A-7 | low | OPEN | PLAN-08 |  |
| DIR-A-15 | low | PARTLY | PLAN-08 |  |
| DIR-A-16 | low | PARTLY | PLAN-08 |  |
| DIR-A-17 | low | OPEN | PLAN-08 |  |
| DIR-A-19 | info | OPEN | PLAN-08 |  |
| DIR-B-1 | medium | FIXED |  | #250. Allow lists `PNG_KEPT`/`WEBP_KEPT` (`git-directory/src/main/java/de/cuioss/git/document/directory/ProfileImage.java:119-129`); what is kept is documented (`usage.adoc` about :884, GDR-DIR-17). |
| DIR-B-4 | medium | FIXED |  | #250. `CatalogSnapshot.java:150-153` `missing file`/`missing directory` make the catalog unreadable; `MissingCatalogFileTest`. Cosmetic rest: `catalogCount()` (:484), and so `GIT_DIRECTORY-1`, counts  |
| DIR-B-12 | medium | FIXED |  | #250. `ProfileImageStoredTest` (:122, bytes after `IEND`), `ProfileImagePartsTest`, `ProfileImageDecodedTest`. No stripped WebP is decoded (`javax.imageio` reads none), a limit of the JDK. |
| DIR-B-2 | low | FIXED |  | #250. `ProfileImage.java:967-989` rebuilds an animation frame from its header, `ALPH` and the bitstream; not checked by an independent decoder. |
| DIR-B-3 | low | OPEN | PLAN-08 |  |
| DIR-B-5 | low | OPEN | PLAN-08 |  |
| DIR-B-10 | low | OPEN | PLAN-08 |  |
| DIR-B-9 | low | OPEN | PLAN-08 |  |
| DIR-B-11 | low | PARTLY | PLAN-06, PLAN-08 |  |
| DIR-B-15 | low | OPEN | PLAN-08 |  |
| DIR-B-6 | low | OPEN | PLAN-08 |  |
| DIR-B-7/1 (module-info) | low | OPEN | PLAN-08 |  |
| DIR-B-7/2 (README) | low | OPEN | PLAN-08 |  |
| DIR-B-7/3 (extending) | low | OPEN | PLAN-08 |  |
| DIR-B-7/4 (package-info) | low | OPEN | PLAN-08 |  |
| DIR-B-7/5 (CatalogEntry) | low | OPEN | PLAN-08 |  |
| DIR-B-7/6 (image "not opened") | low | OPEN | PLAN-08 |  |
| DIR-B-7/7 (EasyMock) | low | OPEN | PLAN-08 |  |
| DIR-B-8 | low | PARTLY | PLAN-08 |  |
| DIR-B-14 | low | OPEN | PLAN-08 |  |
| DIR-B-13 | info | PARTLY | PLAN-08 |  |
| DIR-B-16 | info | OPEN | PLAN-08 |  |
| MSG-1 | medium | FIXED |  | #250. `Inbox.deliver(delivery, receipt)` (`git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/Inbox.java` about :294-340) saves with a `SaveReceipt` and calls `recordMade()`; `In |
| MSG-2 | medium | FIXED |  | #250. `OpenMessages.carried` refuses `TARGET_DIFFERS`, `carryOpen` refuses a second writer over the same remote as `MALFORMED`; the empty-target rule is at `git-messaging-inbox/doc/usage.adoc:163`. |
| MSG-3 | medium | FIXED |  | #250. `Inbox.open` refuses a writer whose alias is not the configured persons repository (`InboxOpenTest.java:115`); the no-key rest is stated in `usage.adoc:76` and the Javadoc. |
| MSG-4 | low | OPEN | PLAN-09 |  |
| MSG-5 | low | IN-FLIGHT |  | At HEAD a file above 16 MiB on one recipient branch leaves the source unread and every `find` `UNAVAILABLE`, against `design.adoc:170`. Plan 66 hands such a path (also a non-regular one) to the contri |
| MSG-6 | low | OPEN | PLAN-09 |  |
| MSG-7 | low | OPEN | PLAN-09 |  |
| MSG-8 | low | OPEN | PLAN-09 |  |
| MSG-9 | low | OPEN | PLAN-09 |  |
| MSG-11 | low | OPEN | PLAN-09 |  |
| MSG-13 | low | OPEN | PLAN-09 |  |
| MSG-16 | low | OPEN | PLAN-10 |  |
| MSG-17 | low | OPEN | PLAN-09 |  |
| MSG-10 | low | OPEN | PLAN-09 |  |
| MSG-12 | low | OPEN | PLAN-09 |  |
| MSG-14 | low | OPEN | PLAN-09 |  |
| MSG-15 | low | PARTLY | PLAN-09 |  |
| MSG-18 | info | OPEN | PLAN-08 |  |
| MSG-19 | info | OPEN | PLAN-09 |  |
| DOCS-1 | medium | FIXED |  | #280, git-forms/doc/usage.adoc:1011-1025 and :1821-1823. |
| DOCS-2 | medium | FIXED |  | #285, doc/duties.adoc exists and the usage guides of all modules but git-testing link it; the RefusingFS.systemReader step is at git-core/doc/usage.adoc:92. |
| DOCS-3 | medium | FIXED |  | #285, doc/requirements/general.adoc:318-322, git-store/src/main/java/de/cuioss/git/document/store/Attestation.java:46, doc/concepts/data-protection.adoc:178-180. |
| DOCS-4 | low | IN-FLIGHT |  | git-store/doc/usage.adoc:94 says unknown keys are ignored (also git-store/doc/design.adoc:2831). Branch 65 refuses an unknown key in the sections save, drafts, fetch, signing, commit, anchor, store an |
| DOCS-8 | low | OPEN | PLAN-10 |  |
| DOCS-10 | low | OPEN | PLAN-03 |  |
| DOCS-18 | low | OPEN | PLAN-10 |  |
| DOCS-22 | low | OPEN | PLAN-10 |  |
| DOCS-23 | low | PARTLY | PLAN-10 |  |
| DOCS-24 | low | OPEN | PLAN-04, PLAN-10 |  |
| DOCS-27 | low | OPEN | PLAN-10 |  |
| DOCS-28 | low | OPEN | PLAN-10 |  |
| BUILD-2 | low | OPEN | PLAN-10 |  |
| BUILD-3 | low | OPEN | PLAN-10 |  |
| DOCS-25 | info | OPEN | PLAN-04, PLAN-10 |  |
| DOCS-31 | info | FIXED |  | #296, CLAUDE.md passes ./mvnw arguments to the executor, AGENTS.md states the gate with tests, .claude/skills/release/SKILL.md:87 cites no missing rule. |
| BUILD-6 | info | OPEN | owner |  |
| DOCS-5 | low | OPEN | PLAN-10 |  |
| DOCS-6 | low | OPEN | PLAN-08 |  |
| DOCS-7 | low | OPEN | PLAN-08 |  |
| DOCS-9 | low | OPEN | PLAN-10 |  |
| DOCS-11 | low | OPEN | PLAN-03 |  |
| DOCS-12 | low | OPEN | PLAN-09 |  |
| DOCS-13 | low | OPEN | PLAN-10 |  |
| DOCS-14 | low | OPEN | PLAN-06 |  |
| DOCS-15 | low | OPEN | PLAN-10 |  |
| DOCS-16 | low | OPEN | PLAN-10 |  |
| DOCS-17 | low | OPEN | PLAN-10 |  |
| DOCS-19 | low | FIXED |  | doc/concepts/storage-engine.adoc:85-86, ADR-0001:32-33 and ADR-0003:32-33 say the per-key branch starts empty. |
| DOCS-20 | low | PARTLY | PLAN-09 |  |
| DOCS-21 | low | PARTLY | PLAN-10 |  |
| DOCS-26 | low | OPEN | PLAN-06 |  |
| NEW-DOCS-1 | low | OPEN | PLAN-06 |  |
| BUILD-1 | low | OPEN | PLAN-08 |  |
| BUILD-4 | low | OPEN | PLAN-05 |  |
| DOCS-29 | info | OPEN | PLAN-06 |  |
| DOCS-30 | info | OPEN | PLAN-01 |  |
| BUILD-5 | info | FIXED |  | git-forms/doc/usage.adoc:68 lists EasyMock and ArchUnit. |
| NEW-DOCS-2 | info | OPEN | PLAN-10 |  |
| SEC-A-1 | medium | PARTLY | owner |  |
| SEC-A-2 | medium | FIXED |  | #272, OwnDirectory and JGitRepositoryOperations.java:897-912, http.sslVerify=false ignored; ForeignDirectoryTest; the rest is documented (git-core/doc/usage.adoc "Directory of another account", doc/du |
| SEC-A-7 | medium | FIXED |  | #286, #297, LeftoverLocks; files not covered are documented (git-store/doc/usage.adoc:1403-1412, git-store/doc/design.adoc:3354-3397). |
| SEC-A-3 | low | FIXED |  | JGitRepositoryOperations.java:1253-1260 creates the cache with OwnDirectory.create (rwx------); ForeignDirectoryTest.java:290-307. |
| SEC-A-4 | low | PARTLY | PLAN-01 |  |
| SEC-A-5 | low | OPEN | PLAN-01 |  |
| SEC-A-6 | low | OPEN | PLAN-03 |  |
| SEC-A-8 | low | FIXED |  | JGitWorktreeOperations reads the index through RepositoryReader.readIndex (FAILED for a name held twice or a cut tree); JGitWorktreeOperationsTest.java:843; git-core/doc/usage.adoc "Trees no Git write |
| NEW-SEC-A-1 | low | OPEN | PLAN-01 |  |
| SEC-A-9 | low | PARTLY | PLAN-01 |  |
| SEC-A-10 | low | FIXED |  | doc/duties.adoc:527-530, :556-562 "timestamp"; git-timestamp/doc/usage.adoc:20-21 links the duties. |
| SEC-A-11/1 (origin, not path) | info | ACCEPTED |  | GDR-CORE-2 (doc/requirements/git-core.adoc:26-32) admits the https URLs of the origin's host and port. |
| SEC-A-11/2 (//host/share) | info | PARTLY | PLAN-01 |  |
| SEC-B-1 | high | FIXED |  | #249, VersionTags; NOT_A_VERSION in AnchorVerification.java:179, :465 and VerifyFourEyes.java:229, :588; ForeignVersionTagTest. |
| SEC-B-3 | high | FIXED |  | #249, SignatureVerification.java:91-97, :193-197 (SOURCE_MISSING); VerifySignaturesTest. |
| SEC-B-2 | medium | IN-FLIGHT |  | Branch 65 refuses a finalize whose branch changes paths outside the document (DocumentFinalization, FinalizedPathsTest, owner's decision 2027-01-01). Left by design: a pushed change inside the documen |
| SEC-B-4 | medium | FIXED |  | #310, VerifyFourEyes --allowed-signers and UNVERIFIED (VerifyFourEyesCompletenessTest:218-287); the run-time side is SEC-B-5. |
| SEC-B-5 | medium | PARTLY | owner |  |
| SEC-B-6 | medium | FIXED |  | #286, #293, checked listing in DraftExpiry (DraftExpiry.java:355-437), DraftExpiryFaultsTest:226; a fault during the collection is documented (doc/duties.adoc:367-381). |
| SEC-B-7 | medium | FIXED |  | #293, #297, RepositoryReader.references / reference end with ReferenceListingException; no unchecked listing is left in the main code; RepositoryReaderReferencesTest. |
| SEC-B-8 | medium | FIXED |  | #310, a shallow repository ends VerifyFourEyes with exit 2, the run prints kinds= and versions=; VerifyFourEyesCompletenessTest:111-181; partial tags are documented (doc/duties.adoc:242-254). |
| SEC-B-9 | low | FIXED |  | #249, AnchorVerification reports NOT_A_VERSION; AnchorNotesTest:507. |
| SEC-B-10 | low | FIXED |  | #249, the next number is the lowest free number above the highest version (GDR-STORE-6). |
| SEC-B-11 | low | OPEN | PLAN-04 |  |
| SEC-B-12 | low | PARTLY | PLAN-04 |  |
| SEC-B-14 | low | PARTLY | PLAN-06 |  |
| SEC-B-15 | info | OPEN | PLAN-04 |  |
| SEC-C-1 | medium | FIXED |  | #280, git-forms/doc/extending.adoc:84-86, AccessCheck.java:42-44, WorkflowTasks.java:163, git-directory/doc/usage.adoc:1068. |
| SEC-C-3 | medium | FIXED |  | #289, SchemaFields.java:145-150 counts an undeclared key below a mark; DocumentSearchTest:652; doc/duties.adoc:430 says to remove the key. |
| SEC-C-4 | medium | FIXED |  | #285, WorkflowTasks asks for PersonQuery.Binding.BOUND (:49, :192); git-messaging/doc/usage.adoc:251-257, git-messaging-inbox/doc/usage.adoc:190-193. |
| SEC-C-2 | low | PARTLY | PLAN-03, PLAN-06 |  |
| SEC-C-5 | low | PARTLY | PLAN-04, PLAN-10 |  |
| SEC-C-6 | low | OPEN | PLAN-08 |  |
| SEC-C-7 | low | OPEN | PLAN-06 |  |
| SEC-C-8 | low | OPEN | PLAN-10 |  |
| SEC-C-9/1 (Inbox.deliver) | info | OPEN | PLAN-09 |  |
| SEC-C-9/2 (hash in history) | info | FIXED |  | doc/concepts/identity-and-signing.adoc:93-98 says the history keeps the hash. ## security-input.adoc |
| SEC-D-1 | high | FIXED |  | #262, #276, bounded tree walk (TreeBoundTest, git-store/doc/usage.adoc:911). The walks left outside (note map, checkout, status, staging) are a documented limit (git-core/doc/design.adoc:1362-1364). |
| SEC-D-3 | medium | FIXED |  | #289, YamlWriter counts while it writes and stops at the limit (YamlWriter.java:96-110, :260-290); YamlWriterTest. |
| SEC-D-4 | low | OPEN | PLAN-05 |  |
| SEC-D-6 | low | OPEN | owner |  |
| SEC-D-7/1 (secret scanning) | info | OPEN | owner |  |
| SEC-D-7/2 (SBOM, provenance) | info | OPEN | owner |  |
| SEC-D-7/3 (fuzzing) | info | OPEN | PLAN-06 |  |
