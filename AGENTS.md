# AGENTS.md

Guidance for AI coding agents working in this repository. `CLAUDE.md` imports this file and adds the Claude Code
specifics.

## Project

`git-document-repository` holds base libraries for _Git as the Persistence of Versioned Documents_. An application
keeps users' versioned documents in a server-side Git repository, reached through JGit in memory, without working trees.

- Start at the documentation index [`doc/README.adoc`](doc/README.adoc). It lists the concepts (`doc/concepts/`), the
  decisions (`doc/adr/`) and the requirements (`doc/requirements/`). Each module's design is in
  `<module>/doc/design.adoc` (see _Documentation_).
- Read the concepts before changing the architecture.
- Every statement about an external product, standard or law cites the source it was checked against. Do not add
  unverified statements.

The application built on these libraries, Audit-Notary, lives in its own repository,
[`cuioss/Audit-Notary`](https://github.com/cuioss/Audit-Notary), with its documentation (until 2026-11-20 it was
`doc/app/` here). Do not document the application here: only the index [`doc/README.adoc`](doc/README.adoc) names it.
Its documentation links into this one, to concepts, requirements and module design documents only, so keep their
addresses stable.

All modules are built as one Maven multi-module project (group `de.cuioss`, parent `cui-java-parent`). They are
released together and consumed separately.

| Module | Purpose | Depends on |
|---|---|---|
| `git-core` | Hardened repositories, remote policy, commit and reference identity, results, transport, reading (snapshot, history, changes, merge base, blame), cache repository, in-core writing, compare-and-swap, in-core merge, notes; linked working trees, commit from a working tree of every change or of listed paths, working-tree status (package `worktrees`) | - |
| `git-testing` | Generators and fixtures: local and in-memory repositories, a local remote | - |
| `git-store` | Repository registry with logical aliases (a path per alias, rollover by date), typed configuration, codec interface, outcome list and result, service interfaces with provider selection, the search contract (`Finder`, tag criteria, person query, draft query); write path: reference layout, drafts, explicit save with lease and per-attempt step, conflicts and change detection, finalize into a version, draft expiry; read side: in-memory index with contributors, fetch and snapshots, post-commit listeners; signing and its verification; anchoring: checkpoints, proofs as notes, the provider `signed`, anchor verification | `git-core` |
| `git-forms` | Schema-driven documents: outcome list and result, log messages, kinds of documents as configuration, schema validation, data layout, YAML codec, template and generated output with its check, workflow with its transitions over the store mechanisms, stages within a document, one condition language, deadlines per state, identity verification per transition, typed links in a path form, running numbers, kinds below the path of their alias and across its rollover, tag fields, link fields restricted to named catalogs, fields marked as personal data, calls restricted to the files of their document, the library index entry and the document search | `git-store` |
| `git-timestamp` | The RFC 3161 anchor provider `rfc3161`: obtaining timestamp tokens from an external authority and verifying them against `timestamp.trust`, on an own DER/CMS reader and writer (optional) | `git-store` |
| `git-directory` | Catalogs of roles, teams, communication types and application entries with texts per language, a declared order and display attributes, tag catalogs, tags on catalog entries, the catalog search; the person directory `git` with first login, contacts, profile image, unique initials, tags, periodic confirmation, erasure and prefilled entries, reference resolution and the person search (optional) | `git-forms` |
| `git-messaging` | Message model, the call `send` with one report per recipient and type, channel SPI, mapping of communication types to channels, fallback along `messaging.fallback`, link from `messaging.link-template` (optional) | `git-store` |
| `git-messaging-inbox` | The channel `INTERNAL`: inbox per recipient in `persons`, done, retention, erase operation, carrying the open messages of a rotation, tasks and due notifications of a workflow (optional) | `git-messaging`, `git-forms` |

## Current state

One paragraph per module: its package, its entry types and where the rest is. The module's `README.adoc` introduces
its packages and entry types; its `doc/design.adoc` holds the behaviour. The tests of the other modules run on the
class path against the `git-testing` fixtures.

### `git-core`

Package `de.cuioss.git.document.core`, copied from `pm-provider-git`: `RefusingFS`, `CapabilityRefusedException`,
`RemotePolicy`, `GitIdentity`, `GitResult` with `GitOutcome`, and `RepositoryOperations` with
`JGitRepositoryOperations` (open, init, clone, log, fetch, leased push, cache repository, `readFile` of any git
directory bounded at 16 MiB). `fetchCommit` takes optional credentials per call, sent over `https` and to the host of
the URL only: another scheme with credentials and a redirect to another host are `REFUSED_BY_POLICY`. A commit is
answered from the cache only with its pin `refs/pinned/<id>`, the sign of a complete fetch, and is fetched again
without it; the fetch brings the history along and bounds no volume. A transport whose URL carries user information,
also added through `insteadOf`, is `REFUSED_BY_POLICY` before it connects in `fetch`, `push`, a clone and
`fetchCommit`. Every HTTPS connection verifies the certificate of its server: `http.sslVerify` is ignored and the
credentials provider is never asked to trust one (`CallCredentials`). Beside the timeout of 60 seconds per read, a
`fetch`, a `push` and `fetchCommit` end at a deadline of 10 minutes for the whole transfer and the fetch of a clone at
60 (package-private `TransferDeadline`): `UNREACHABLE` naming the deadline and the remote, WARN `GIT_CORE-107`, no
half clone and no pin, also through an HTTP proxy that never completes `CONNECT`. A `fetch`, a clone and `fetchCommit`
over HTTP take a server of the smart protocol only: another one is `REFUSED_BY_POLICY` before an object is asked for,
so no fetch the deadline ends leaves a reference on objects the repository lacks. `cloneIfMissing`, `initCache` and `fetchCommit` refuse an existing directory of another account
or one its group or others may write to (`REFUSED_BY_POLICY` before its configuration is read, package-private
`OwnDirectory`), unless the operations are created with `ForeignDirectories.ALLOWED`. `init`, a clone and a cache read no Git variable
of the environment that names a directory, and a configuration JGit cannot use ends `init`, `cloneIfMissing`,
`initCache`, `fetchCommit` and `readFile` as `FAILED`; `readFile` checks its path with `isRepositoryPath` before it
opens the repository.
A leased push is `LEASE_REFUSED` when the advertised reference differs from the lease or the refusal is worded as in
`LOST_RACE_MESSAGES`; any other refusal is `REJECTED`. A push whose `remoteRef` is no valid reference name below
`refs/` is `REFUSED_BY_POLICY` before the transport. A fetch with an explicit destination outside `refs/` or of no
valid reference name is `REFUSED_BY_POLICY` before the transport, and every repository the operations create has the
`files` reference format whatever the host sets. In core: `InCoreWriter`, `ReferenceUpdater` (compare-and-swap),
`InCoreMerger`, `RepositoryReader`, `GitNotes`. `GitNotes.notes` reads all notes of a notes commit by the form of a
notes tree, with a limit of its own (`MAX_NOTES`: 1,000,000 notes and as many entries that are no note) and not the
bound of a tree, and `write` refuses a note that would pass it before the reference moves (`FAILED`,
`TreeTooLargeException`). `RepositoryReader` is the one reader of the commits, objects, blobs and
paths every module reads itself (static members on the caller's `RevWalk` or `ObjectReader`; its `walk` gives the one
walk every module walks with, which reads every commit from its object and never from a commit-graph file, and the
members that take a walk refuse another one whose reader has such a file in use; its `update` and `delete` run a
reference update on that walk, as every reference update of the main sources runs, and a forced deletion reads
nothing of the object the reference stands on, so it deletes a reference also at an object JGit cannot parse or read
or the repository lacks and `ReferenceUpdater.compareAndDelete` is `OK` there; `JGitRepositoryOperations`
reads `log` and `readFile` through it, `log` also the author and committer of every listed commit through `author` and
`committer`, so a listed commit without an author or committer line, with one that is no identity or with a time beyond
`Instant` ends `log` as `FAILED`) and holds the one conversion of JGit's unchecked parse failures,
`LargeObjectException` included, into `CorruptObjectException` with the JGit exception as its cause. Its `readBlob`
asks the size before it opens a blob. Its `treeWalk` is the one walk over trees: it ends with a `TreeTooLargeException`
above the bound of a tree (`TreeBound`: 200,000 entries, 64 levels, no setting), and `InCoreWriter` and `InCoreMerger`
measure a tree before JGit reads it, and the tree they write. Its `mergeBases` and `mergeBase` are the one merge-base read of every module
(no base is an ancestor of another, whatever the commit times; several bases: newest commit time, then lowest id;
none: `NO_COMMON_ANCESTOR`), its `readIndex` reads a tree into an in-core index and answers one that holds a name
twice as `FAILED` naming the class of JGit's `IllegalStateException`, for `InCoreWriter.write` and `worktreeAdd`, its `blame` follows renames while
its rename search stays within the bound of a tree and follows none otherwise (`BINARY_FILE`, `RANGE_REFUSED`), its `history` ends as `FAILED` at a commit whose comparison passes the bound, its `snapshot` lists every entry that is no directory with its `FileKind`
(`isFile()` for the two that hold content) and takes a literal path prefix, and `isRepositoryPath` is the one path
rule. Its `references(repository, prefix)` and `references(repository)` are the one listing of references of every
module, and its `reference(repository, name)` the one lookup of a reference by its full name (GDR-CORE-23,
package-private `CheckedReferences`; no main source calls `getRefsByPrefix` or `getRefs` beside it, nor `exactRef`
but for `HEAD`): where JGit leaves out a loose reference without an error, in a directory below `refs/` it cannot list or with a
file it cannot read or that is empty, cut off or without an object id, also above an entry of `packed-refs`, the
listing ends with a `ReferenceListingException` (an `IOException` without a cause, naming no reference or path), and
the lookup ends so for the file of the asked name alone, so a damaged file ends no question about another name.
`GitIdentity` resolves a name, a full commit id included, with the lookup, over the names its argument can have,
and lists nothing. A `packed-refs` that is empty, cut off or without its header line ends both, a
repository without the file is healthy, and a file whose name can be no reference name, as `.DS_Store`, is no fault.
`listing(repository, prefix)` answers a `ReferenceListing`, the references with the names of the damaged files, for
a caller that holds each reference for itself, and `deleteDamaged` removes a file that is no reference, under the
lock of its reference, for a caller a person asked to give it up. `RepositoryOperations.advertised` lists the
references a fetch would ask for and writes nothing, and `CloneInput.unfetched` creates a clone with its remote and
without its fetch. The listing
asks every file itself whether it can be read (`Files.isReadable`), since JGit 8.0.0 answers a file it read before
from its memory while the file's snapshot is unchanged. A
lock file or lock directory, also one that cannot be opened, a packed reference, a symbolic reference without a
target and a reference created, deleted or packed while it reads, also below a directory a reference took the place
of, are no fault, damage outside the directory of the prefix does not end it, and an in-memory repository and
one in the `reftable` format (`core.repositoryFormatVersion` at least 1 and `extensions.refStorage=reftable`, the rule
of JGit 8.0.0 `FileRepository`) keep the answer of JGit. Reads JGit makes inside an API the reader cannot wrap stay outside it; their
catches of `LargeObjectException` are the other ones in main sources, result mappings in `git-core`: `GitNotes` (note
map and note blob), `InCoreMerger` (`merge`, and `attempt`, which reads a tree too large for the merger as a refusal,
and the walk of conflicting paths; its `mergedFiles` answers the states a merge may give named files and writes no
object), `InCoreWriter` (a `GitTreeSource`) and `JGitWorktreeOperations` (`DirCacheCheckout`).
`BlobStreams` writes a blob from a stream of a declared length as a one-object pack through JGit's public pack parser
and opens or copies one as a stream after asking its size (`RepositoryReader.openBlob`, `findBlobSize`);
`GitTreeEdit.PutBlob` puts a blob the repository holds by its id. Package `de.cuioss.git.document.core.worktrees`: `WorktreeOperations`
with `JGitWorktreeOperations` and `WorktreeStatus` (five sets: `conflicting` and, on request, `ignored` share no path
with another set). Every operation takes the root of a working tree and requires its `.git` entry: no parent
directory is searched, so a root without it, a bare repository and the root of a removed working tree included, is
`NOT_A_REPOSITORY`, and one that cannot be inspected is `FAILED`. A linked working tree of a `reftable` repository is
`REFUSED_BY_POLICY` for every operation, its addition included. A commit of every change keeps the entries outside a
sparse checkout (package-private `SparseEntries`), and a listed path outside it is refused; a commit of every change whose
staging fails writes the index back as it was, and a registration of a linked working tree whose directory is gone
keeps nothing out of the commit. A commit of every change refuses a directory whose `.git` entry gives no commit
(`PATH_REFUSED`, the index as it was), unless a registered linked working tree lies there, and concludes a merge
resolved to the content of `HEAD` with the parents of the merge. `commit` takes listed paths in `GitCommitInput.paths` (empty: every change); the package-private
`ListedPaths` refuses a listed path, an untracked one an ignore rule excludes and one below a directory with a `.git`
entry included, before anything is staged, with
a detail naming its place in the list, and a call
that finds nothing to commit writes the index back as it was. `worktreeAdd` is `BRANCH_CHECKED_OUT` also for a branch a
rebase or a bisect of a working tree holds. A linked working tree is prunable only when its `.git` file is missing or
lies below a file; one that cannot be inspected ends `worktreeList` and `worktreeRemove` as `FAILED`, and
`worktreeRemove` refuses one that holds the repository of a submodule (`PATH_REFUSED`). An addition records its target
in the reservation of its branch, and `releaseBranchReservation` removes with the reservation what a crashed addition
left (package-private `AbandonedAddition`), the partial `.git` file of its target included, refusing by the rule of
`worktreeRemove` a working tree that holds the repository of a submodule, and one without an index that holds a
directory with a `.git` entry. The only `LogRecord` holder is `GitCoreLogMessages`. Details:
[`git-core/README.adoc`](git-core/README.adoc).

### `git-testing`

Package `de.cuioss.git.document.testing`. Generators: `GitCredentialGenerator` and `DistinctTextGenerator`, both
reached through `GitGenerators`. `GitGenerators.distinctTexts()` gives a value asserted absent from a text, or two
values that must differ. Fixtures: `@LocalRepository`, `@InMemory` and `@Remote`, and `MalformedObjects`, the one set
of malformed commit and tree shapes every module's tests use, each named with the JGit 8.0.0 exception it raises.
`CommitGraphs` makes a repository on disk read its commits through a commit-graph file, also one that lists a commit
JGit cannot parse. `@LocalRepository` and `@Remote` create their repository in the `files` reference format whatever
the host sets. `@HermeticGitConfiguration` with
`HermeticGitConfigurationExtension` isolates a test from the host's Git configuration, from its global ignore file
and from its `GIT_DEFAULT_REF_FORMAT`; it does not support tests that run concurrently in one JVM. Details: [`git-testing/README.adoc`](git-testing/README.adoc).

### `git-store`

Package `de.cuioss.git.document.store`. Foundation: `StoreOutcome`, `StoreResult`, `Codec`, `RepositoryRegistry`,
`StoreConfiguration` (over the package-private `ConfigurationTree`), the services `SigningKeySource`, `AnchorProvider`
and `PersonDirectory`, selected by `StoreProviders`. Paths: `StoreWriter` (drafts, save, finalize, expiry, fetch,
listeners, `repository()` for its bare clone) and `StoreIndex` with `IndexContributor`. `StoreWriter.draftFinder()` is
the `Finder` of a user's drafts (`DraftFinder`) over `DraftQuery` (the pseudonym), in key order; a closed writer and a draft that
cannot be read are `UNAVAILABLE` (GDR-STORE-25). `StoreIndex.isStale()` tells a finder built on the index that its
last refresh did not publish every source, that it holds a document whose contributor threw, or that it is closed;
`StoreIndex.view()` is the published index as a whole, which a finder reads all its sources from. Every draft, save and finalize
takes a `Caller` (authority, subject); the writer resolves the author pseudonym through the active `PersonDirectory`,
which creates none and answers no pair without an entry but for the save that writes it, and `Author` is
package-private. `PersonDirectory` reads
pseudonyms, entries and `image(pseudonym)` (a `BinaryContent`) and is the `Finder` of its members: `find(PersonQuery)`
answers the holders of a role in a team, the unbound entries and the entries due for confirmation, in pseudonym order,
and a provider answers a criterion it cannot evaluate as `NOT_SUPPORTED`. `Finder<T, Q>` is the search contract of the
modules above the store (one `find` over a query record; a refused criterion is `MALFORMED` naming its position, never
its value; a stale or unreadable source is `UNAVAILABLE`); `TagCriteria` (`allOf`, `anyOf`, `noneOf`) and `TagCatalog`
(name, carriers, cardinality) are its tag parts. A `PersonEntry.Member` carries contacts,
initials, an image reference and tags. With `Caller.expecting` a pseudonym, an operation of several
writes refuses a write the directory answers differently for (`CONFLICT`, `Caller.IDENTITY_CHANGED`). Save and
version commits are SSH-signed and carry an `Attestation`'s trailers, a version commit also `Source-Commit`; an
attestation holds no subject and no other personal data, a duty of the application the store cannot check (GDR-NFR-3,
owner's decision of 2026-12-28); `VerifySignatures` checks them in CI
and follows `Source-Commit` to the commits a version was made from, a named commit the repository lacks being
`SOURCE_MISSING`. `VersionTags` is the one rule of what a version is (GDR-STORE-6): a tag
`refs/tags/<collection>/<id>/v<n>` that points at the version commit of that document and number on `main`; every other
tag of that name form is foreign, gives the next finalize no number but its taken name (the next number is the lowest
free one above the highest version), is not anchored and is reported by `VerifyAnchors` (`NOT_A_VERSION`). Only a
finalize writes a version commit: a save whose message carries the finalize subject of any document is `MALFORMED`
on every branch, also while `main` does not exist. A key of
`signing.allowed-signers` may be restricted with `paths`; a commit outside them is `OUTSIDE_PATHS`, and the
package-private `BranchHold` holds its branch before it on every open and fetch (`heldBranches()`), refusing saves and
finalizes onto it; while a key is restricted it holds a commit above 16 MiB the same way. With and without a restricted
key it holds a branch whose tree is above the bound of a tree or cannot be read (package-private `BoundedTrees`), and no
branch stops another (owner's decision of 2026-12-29): a branch that cannot be checked, with a commit that cannot be
read, a reference file in the clone that is no reference, a fetch of its own that fails or a move that is lost, is
recorded as a fault (`StoreWriter.branchFaults()`, WARN `GIT_STORE-126` with their number), takes no save and no
finalize, with `main` no finalize at all, and lets no checkpoint be made, while the other branches are fetched, held
and written and a writer opens, after its open took every branch it could not check out of the clone (the next hold
that can check it brings it back) and unless the move of a branch was lost; `fetch()` then ends as `FAILED` naming the
first such branch, and while the file of a fetched tip is damaged the fetch goes branch by branch and leaves it
unwritten. A fetch of every
reference that ends as `FAILED`, as at a branch tip JGit cannot parse, is made again branch by branch, and a missing
clone whose fetch ends so is created without its fetch and filled the same way, and every open fetches it until one
succeeded (`gdr.unfetched` in the configuration of the clone); a tag or a notes reference at such a
commit still ends every fetch. A fetch that ends as a failure still logs `GIT_STORE-120` for the anchoring
references it moved. A commit of a
listed key whose time cannot be read is `OUTSIDE_VALIDITY`, one of an unlisted key `UNKNOWN_KEY`. It keeps one state per judged
commit (package-private `HoldStates`) and verifies only commits without one, until the listed lines change. A save
records the draft commit it applies before its push (clone-only `refs/applying/`), so no later save applies it again;
`AppliedDrafts` is the one rule that reads the applied commit, also for `git-forms`. `StoreWriter.restoreDraft` writes
a draft commit that takes back staged changes only onto the draft commit its caller read (`CONFLICT` otherwise) and
moves the record of an unsettled save before the draft, so no save takes back what was published. Binaries, reached through
`writer.binaries()` (`Binaries`): `upload` streams content of a declared length into the clone under the clone-only
`refs/uploads/<ulid>`, holding the maintenance lock while it reads the stream unless it has a transform, and returns a `BinaryRef`, which its `draft` or `newDraft` or a save step consumes once; a `draft`
given expected blob ids writes only onto the files its caller read (`CONFLICT` otherwise, nothing written); `open` returns a
`BinaryContent` stream; `upload` and `open` are bounded by
`store.binaries.max-size` (default 16 MiB), a use may lower it and add a `BinaryCheck`; save and finalize copy every
file by blob id. Anchoring:
`anchor()`, `SignedAnchorProvider`, `VerifyAnchors`; the proofs are read with the limit of a notes tree (`GitNotes.notes` of `git-core`), and a due check that finds the most notes and a pending subject is `REFUSED` before a proof is asked for, so one more anchor never makes them unreadable.
`StoreWriter.Anchoring.reason()` and `GIT_STORE-111` tell why a subject got no proof; a detail of a provider is passed
on only when it declares that text (`AnchorProvider.refusalDetails()`). A due checkpoint that is not made stops no
version: a list of references above 16 MiB makes none (`GIT_STORE-118`), one not kept or not tagged ends the due check
as `INCOMPLETE` after the proofs of the pending versions were asked for, and a newest checkpoint dated after the clock does not make the next
one wait (`GIT_STORE-119`). The verification report holds the time of every proof (`Report.times()`) and the findings
`PROOF_WITHOUT_SUBJECT`, a stored proof whose commit is no version commit and no checkpoint, and `PROVEN_AGAIN`;
`VerifyAnchors` prints its counts first and exits `2` for a repository without a subject and without a finding; a fetch that removes or sets
back a checkpoint tag or the notes of a provider is logged (`GIT_STORE-120`, package-private `FetchedAnchoring`). `TypedLink` (`DocumentLink`, `CatalogLink`, `parse`, `text`) is the link
value of the modules above the store, a path of segments (ADR 0018): `<alias>/<kind>/<id>` with further pairs
`/<name>/<id>` (`TypedLink.Part`) for a thing inside a document, and `catalogs/<catalog>/<id>`, which is also the form
of a tag (`TagCriteria.reference`); a text with a colon is `MALFORMED`, and the alias `catalogs` is reserved;
`git-forms`, `git-directory`, `git-messaging` and `git-messaging-inbox` use it. An alias is a logical name
(GDR-STORE-30): a `StoreRepository` maps it to a remote and a `path`, several aliases share one repository
(`physical()`) with paths that do not overlap, and `RepositoryRegistry.of` refuses an overlap, a second entry and an
invalid path as `MALFORMED` naming the position of the entry, never a value. A `DocumentCollection` carries the path
(`directory()` is `<path>/<name>`); reference names carry none, so a collection name is unique in a repository, and a
writer refuses collections of another path than its entry's. An alias rolls over with a further entry and the day
`from` (GDR-STORE-31): `repositories(alias)` and `current(alias, now)` (UTC day) answer its entries, and
`AliasDocuments` over one index per entry answers where a document lies (`locate`) and lists the documents per
repository for the retention (`documents()`, `UNAVAILABLE` while an index is stale, `REFUSED` while a branch of a clone is behind its fetched tip, as a held one is; `StoreReferences.fetched`); nothing is moved or deleted.
`AliasDocuments.of` refuses an index whose collections lie at another path than its entry's, and one opened over the
writer of another entry (`StoreWriter.entry()`), as `MALFORMED` naming the
position of the entry, as it does an index opened for a collection with another kind than its writer declares, and
`RepositoryDocuments.unread` names the collections a repository holds below that path whose content the keys do not
show in full: one no contributor reads, and one with a document its contributor leaves out, read from the branches of
the clone without the contributors (package-private `UnreadCollections`). A
`DocumentCollection` of the kind `PER_KEY` keeps one branch per readable key, `refs/heads/<collection>/<key>`, which
starts empty and not at `main` (GDR-STORE-29). A `SaveStep` returns edits, binaries and
moves (`SaveStep.Edits`); a move puts a file at another path by its blob id. `StoreWriter.saveFromStep` is the save
whose commit holds the edits of the step alone (GDR-STORE-3): it needs no draft, leaves a draft of its caller and
the records of its saves as they are, takes no expected blob ids and creates no branch (`NOT_FOUND`). An `IndexContributor` may leave a file
unread (`reads(path)`), which the index then never opens. `PersonDirectory.entry` answers the
passed-on `NOT_FOUND` for a pseudonym without an entry and `MALFORMED` for a text outside the provider's form; every
other non-success says nothing about the pseudonym. From the exception handling: every read of a commit, object, blob
or path goes through `RepositoryReader` of `git-core`, which turns JGit's unchecked parse failures and its
`LargeObjectException` into `CorruptObjectException`; the commit reads of
`SignatureVerification` run through its `read`, the tree reads of the hold through its `findEntries` and
`InCoreMerger.mergedFiles`, and the reference updates of the hold and of the checkpoints through its `update` and
`delete`, so `git-store` keeps no conversion of its own and no catch of
`ArrayIndexOutOfBoundsException` or `LargeObjectException` (a tree too large for the merger of an offending merge is the
refusal `InCoreMerger` maps), and `StoreIndex.snapshot` of a malformed commit or
truncated tree is the passed-on `FAILED`; `StoreEvents.Emission`
emits an operation's updates however it ends. A callback exception still propagates, but its effects are contained:
`SaveReceipt`, passed to an overload of `save` and `finalizeVersion`, holds the commit and the version a call wrote
even when a contributor or listener throws; an index holds a contributor failure, of `contribute` or of `reads`, to
its document, skips that document while its files and the commit of its source are unchanged (WARN `GIT_STORE-117`)
and retries it once with every new commit of the source, also when an earlier refresh ended at another document; a thread that holds the lock of the indexes never waits for the lock of a
subscription, so a contributor and a listener that both call the writer cannot deadlock; a listener left
uncalled receives the commit with a later save, finalize or fetch that moves a reference, also one made from within
another listener's call, each other listener whose call an exception leaves and each newly failing document delaying it by at
most one such operation, and neither a listener nor a document that keeps failing keeps it from its commits: an
operation whose refresh ends at a document the index already holds a failure of calls the listeners before that
exception reaches its caller; an exception of a listener
reached by an operation made from within another listener's call also leaves that call, unless that listener handles it;
a schedule that ends logs `GIT_STORE-116` and `FetchSchedule.failure()` /
`AnchorSchedule.failure()` return the exception. `expireDrafts` answers an `ExpiryReport` (the deleted drafts, the
number of unreadable ones, the steps left undone), `OK` once a draft was deleted or the run is complete: it deletes and
collects nothing while its first listing, the checked listing of every reference, fails, a directory below `refs/`
that cannot be listed or a reference file that cannot be read or is damaged (`FAILED`, `refs/: <exception class>`,
`ReferenceListingException` for such a fault, `GIT_STORE-122`); a listing of a later step that fails ends the run
there, what was deleted before stays deleted and nothing is collected. It
keeps and counts a draft it cannot read, never deletes it and goes on with the other drafts, the records and the
uploads unless a later step ends the run (`GIT_STORE-121`), and its collection ends as `FAILED` at a commit JGit cannot parse: a kept draft whose
commit cannot be parsed or is missing is a root of the collection and ends it at every run
(`gc: <class>, refs/drafts/: <n> unreadable, kept, a possible cause`, `GIT_STORE-125`) until its user discards it
(`StoreWriter.discardDraft`) or an operator removes its reference. A draft whose reference file is no reference
takes no write, opens again once its id is written back, and is given up by `discardDraft`, which removes the file. Every list of references the store decides from is
the checked listing of `git-core`, and every question about one name its checked lookup: a failed listing marks an
index stale, makes the draft search `UNAVAILABLE`, ends a finalize as `FAILED`, makes no checkpoint and ends
`VerifyAnchors` with `2`, and a damaged file stops the calls that name it and no save, finalize or snapshot of
another user. An index
that is current lists the branches also for a save, finalize or fetch that moved no reference and is stale when that
listing fails, one more listing of `refs/heads/` per such operation and index, so a fetch that ends at the hold still
makes the finders `UNAVAILABLE`; `StoreWriter.subscribe` to a branch the clone does not answer throws
`UncheckedIOException` (cause `ReferenceListingException`) and registers no listener while the branches cannot be
listed in full. The
opening of the first writer of a clone in the JVM removes the lock files of references a process that ended left
(package-private `LeftoverLocks`: `packed-refs.lock` and `*.lock` below `refs/`, WARN `GIT_STORE-123`). A text read as
an object id is checked with `GitIdentity.isFullCommitId`, never `ObjectId.isId`. Log messages: `GitStoreLogMessages`. Details:
[`git-store/README.adoc`](git-store/README.adoc).

### `git-forms`

Package `de.cuioss.git.document.forms`. Results: `FormsOutcome`, `FormsResult`, log messages `GitFormsLogMessages`.
Kinds and data: `KindConfiguration` (reads `kinds.yaml`), `FormSchema`, `SchemaValidator`, `DocumentLayout`,
`YamlDocumentCodec` and `CounterCodec`. A document and an entry of a numbered kind are one directory each,
`<collection>/<id>/` with `document.yaml`, `parts/<property>.yaml`, `narrative/<name>.adoc`, `files/<ulid>.<ext>` and
`report.adoc`; the first save of a new entry moves the directory of its draft's ULID to that of its number. The
directory `gdr/` of a document or entry is reserved to the library (`DocumentLayout.RESERVED_DIRECTORY`, `reserved`,
the one rule `isReserved`; GDR-FORMS-3, ADR 0019) and holds no file: no call writes below it (`MALFORMED` naming no
path, at the three points of `OwnFiles`), a file below it is no content (for the right of a state, a reviewed commit
of a numbered entry, `distinct-from: editors` and `VerifyFourEyes`), the index does not read it, and a new entry
takes it along to its number. The
library writes into the data only under the reserved key `gdr` (`kind`, `state`, `files`, in a part `completion`),
which a schema may not declare (`MALFORMED`) and the validator never sees. Every save records the id of the kind as
`gdr.kind`; a file that records another kind than the kind of its collection is `MALFORMED`, naming neither
(GDR-FORMS-15). The schema keyword `gdr-title` marks one top-level string property as the name field of a kind
(`FormSchema.titleProperty()`, `DocumentEntry.name()`; a second mark, one elsewhere or a non-boolean is `MALFORMED`);
no path, reference, commit message, log record or detail carries a name (GDR-FORMS-14). The keyword `gdr-personal`
marks a field at any depth, with everything below it, as personal data (GDR-FORMS-21): `FormSchema.personalLocations()`
answers the marks, `personalFields(data)` the fields of a document that hold a value; a key the schema does not
declare counts as a value where a mark covers it, also with an empty value. A marked name is in no listing and
no index entry, a finding in a marked field names no key the schema does not declare, and `Definition.of` refuses a mark
on a deadline field or a tag field. The package-private `SchemaFields` finds marked fields and tag fields from the
structure of the schema, without a validation; where only a validation tells whether a schema applies, the value
counts. `Attachments` with
`Attachment` attaches a file of
any type through `Binaries` of `git-store`, bounded by `store.binaries.max-size` or the lower `attachments.max-size`
of the kind; its name, media type and size are `gdr.files.<ulid>`, and every save checks that entry and file belong
together. Output: `DocumentTemplate`, `OutputCheck` and the main class `VerifyOutput`. `OutputCheck` takes every
directory that holds `document.yaml` or `report.adoc` for a document: a report without a data file, and a data file, a
part or a fragment that is a symbolic link or a gitlink, is `MALFORMED`. `VerifyOutput` prints the number of outputs it checked (`checked: <n>`) once the
comparison is complete, not after a failure that ends it, and exits `2` when it checked none. The main class
`ListDocuments [--path <path>] [--names] <git-dir> <configuration-dir> <alias>` lists the documents and entries of a repository, one
tab-separated line each (key, creation time in UTC, kind, state, name); it writes nothing and prints a name only with
`--names` (GDR-FORMS-16). The main classes read their files through the package-private `LocalFiles`. In
`kinds.yaml` a key starting with `x-` is the application's at every mapping level and every other unknown key is
`MALFORMED`; the `id` of a kind is fixed once a document is saved under it. In a schema the prefix `gdr-` is
reserved: an unknown keyword or `format` value starting with it is `MALFORMED`. A match of a schema's pattern is bounded
(package-private `MatchBudget`, put into the validator by `BoundedPatterns`): a text above 4,096 characters or a match
above the budget of the check is `INVALID` at the field and the only finding of that check, in the validation and in
the check of mandatory fields (`required`, a stage completion included), each naming the field from the root of the data.
One check evaluates at most 131,072 keywords of a schema and 32 more for each value of the data (`MatchBudget`, counted
by `CountedEvaluations`): beyond that it is `INVALID` with the one finding that names the limit, at the document, and
the check of mandatory fields applies a schema to a value once. `uniqueItems` looks at each item once (`DistinctItems`).
A `$schema` other than Draft 2020-12 is `MALFORMED` at every schema object of a file. `YamlWriter` stops at the length
the reader takes, and a transition, a stage operation or an attached file whose data file would be longer is the
passed-on `MALFORMED` naming the file; the public `encode` throws.
Tags and search: a field of the format `gdr-tag` (a string, or an array with the format on it or on its items) holds a
tag; every save checks it through `CatalogResolver` (`tagCatalog`, `resolve`, `retired`): no reference, a catalog that
is no tag catalog applying to `documents`, an unknown entry, a further tag of a catalog of the cardinality `one`
(counted across the tag fields) and a newly assigned retired tag are `INVALID` at the field, never naming the value,
and a catalog that cannot be read is passed on (GDR-FORMS-10). The keyword `gdr-catalogs` beside `gdr-link` restricts
a link field to entries of the named catalogs, with the same rule for a retired target (GDR-FORMS-12). Each of the
three formats may stand on an array or on its items; every string item is then a field, an error at its pointer.
`DocumentEntry` is the one library index entry (state, name, stage status, deadline fields, tags, pointers of the
fields that hold personal data), built by
`DocumentIndex.contributor(definition)`; `DocumentIndex` is the `Finder` of the documents of one repository over
`DocumentQuery` (kind, state, `TagCriteria`, `dueAtOrBefore`, open stages, `withPersonalData()`), in key order, or by earliest due instant
and then key with each due deadline named. It answers from an index known to be current (`DocumentIndex.current`): a
stale index, one a refresh changed while the search asked, an unreadable tag catalog and an unreadable state history
are `UNAVAILABLE`; a malformed or unknown criterion is `MALFORMED` naming its position, and a document that cannot be
decoded fails the whole search as `MALFORMED` naming its key; one that no longer matches its schema stays searchable
(GDR-FORMS-11).
Workflow: `Workflow`, `Condition`, `Deadlines`, `Stages`, `IdentityVerifier`, `AccessCheck`, `LinkTargets` and
`CatalogResolver` for the link fields (each a `TypedLink` of `git-store`; a text of neither form is `INVALID` at its
field; `LinkTargets` takes the `AliasDocuments` of every alias a link may name and checks the document of a link,
never the pairs after it), and `RunningNumbers`. A kind carries the path of its alias (`Kind.path()`, `at`,
`documentCollection()`), and its layout lies below `<path>/<collection>/` (GDR-FORMS-23); after a rollover the numbers
of a numbered kind continue in the later repository when its definition is given the earlier counter
(`Definition.continuing(RunningNumbers.earlier(clone, kind))`, GDR-FORMS-24), and search, deadlines and transitions
answer per repository. The library refuses what would give a number twice: `RunningNumbers.close(writer, definition, ...)`
records the counter the alias reached in an earlier repository in `<collection>/.closed` (for a repository that
allocated none, the counter its definition continues, or 0 when the registry names it the first of its alias; with
neither it is not closed, `MALFORMED`; a kind at another path than the writer is an `IllegalArgumentException`), a
closed repository allocates no number, `RunningNumbers.earlier` answers the counter of a closed repository only, and a
definition given the registry (`Definition.within`) allocates only in the repository `RepositoryRegistry.current`
answers, refuses a first entry without the earlier counter, is not closed while it is the current one and is used with
the writer of its entry only (`StoreWriter.entry()`); each is checked before the draft of the transition is written (a
missing counter again after a fetch) and on every attempt of its save, a directory at the path of the counter or of the
closing record allocates and closes nothing (`MALFORMED`), and the entries a repository holds keep their saves and
transitions. Closing the earlier repository and wiring the definitions is the application's. The main classes take the path of an alias as the option `--path <path>` (package-private `PathOption`) and read the root without it. One workflow file serves the library and the application (ADR 0016): a transition has an
`id` (one starting with `gdr-` is `MALFORMED`), `initial` names the initial state, `step-up` requires identity
verification, a transition without `mechanism` is a `finalize` into a state marked `finalized: true` and a `save`
otherwise, a state may carry `notify: <team>/<role>` (`Workflow.notify`, never interpreted; team and role each a name or a
catalog reference), a key starting with `x-`
is the application's and every other unknown key is `MALFORMED`. A `right` on a transition, a stage operation or a
state is a name the application's `AccessCheck` decides, asked before the verifier and before anything is written
(`ACCESS_DENIED`; `UNAVAILABLE` passed on; a workflow with a right is refused without a check); the right of a state
is asked for a call that changes the content, with its edits or from the caller's draft, and by `Attachments.attach`
and `detach`. Rules for every writer, each off unless declared and checked on every attempt of a save: a state marked
`frozen: true` refuses every transition, stage operation and attached file (`DOCUMENT_FROZEN`, GDR-FORMS-17);
`reopen-on-save: <state>` adds the transition `gdr-reopen` (`Workflow.REOPEN_ID`) for the first save of a finalized
document (GDR-FORMS-18); `Change.reviewed(commitId)` binds a call to the commit its reviewer saw
(`CHANGED_SINCE_REVIEW`, GDR-FORMS-19); `distinct-from` on a transition lists transitions and `editors` whose
performers may not perform it (`SAME_PERSON`, GDR-FORMS-20), counted since the last version and, for a transition that
leaves a finalized state, since the version before it, a listed transition on `save` that changes nothing is
refused (`NOTHING_RECORDED`), and the main class
`VerifyFourEyes [--path <path>]... [--since <commit>] <git-dir> <configuration-dir> <alias>` reports the versions that break it, in
their version commit or in a commit between two versions that names a transition with the rule, by the
workflow as configured when it runs; it takes `--path` once per path of the alias in the repository, as after a
rollover to a further path, and checks a version at the one path its version commit holds its document below; it also
reports every tag of the name of a version that is none (`NOT_A_VERSION`)
and every version whose version commit holds no file of its document at a path of the run, or holds it below several
of them, and exits `1` for each. A tag or a branch whose reference file is no reference ends `VerifyFourEyes` and
`ListDocuments` with `2` (`FAILED read` or `FAILED repository not readable`, the checked listing of `git-core`), as
does a `main` whose reference file is no reference, by the checked lookup.
What a version is, the rule and the check read from `VersionTags` of `git-store`. A document whose state the workflow
does not declare is written by nothing: every transition, stage operation and attached file is `MALFORMED`
(`TransitionGuards.UNDECLARED`), before anything is written and on every attempt, and `possible` offers nothing. A
stage operation writes an edit of the part of its own stage as that part. A call accepts changes only to files in the directory of the document or entry it
names: an edit or a changed draft file outside it is `MALFORMED` naming no path, checked before anything is written and on
every attempt of a save (package-private `OwnFiles`, GDR-FORMS-22). A deadline may be `field` with `offset` and carry `met-by`, each naming a
top-level property or, with a JSON Pointer, a field at any depth, also in a part (package-private `DataField`); an earlier
version that cannot be decoded neither ends nor dates the time in a state;
`Deadlines.statuses` computes `OPEN`, `MET` or `MISSED` over the library index entry (GDR-FORMS-6), from an index
known to be current only (`UNAVAILABLE` otherwise, as the search); the documents
with a due deadline are a search. A finalize left unfinished is resumed only by
the transition its entering commit names in the trailer `Transition`; a finalize is complete when a version holds
that entering commit, and a completed one is not performed again after a save within the finalized state
(`TRANSITION_REFUSED`). A key of a numbered kind that is no ULID and names no entry, neither on the tip of the
collection branch nor on `main`, is refused as the passed-on `NOT_FOUND` before anything is written and on every attempt
(GDR-FORMS-9). `DocumentTransitions` runs a transition or a
stage operation over `StoreWriter`, on a `Definition` built by `Definition.of`, which returns a stage that does not
match the schema or the template as `MALFORMED`, as it does a `when` of a stage or a deadline that can never hold, since it needs a field the
structure of the schema rules out (`Condition.canHold`, `SchemaFields.reaches`; an object that permits further properties rules out none of its own); its `possible(caller, key)` answers the transitions of the current
state with whether the caller holds their rights (`PossibleTransitions`), and its save and version commits carry the
trailer `Transition: <id>` or `Stage: <stage> complete|reopen` after `Actor`, both keys reserved by `git-store`.
`OutputCheck.check` of a kind with a template refuses a document that records another kind (`MALFORMED`); a kind
without a template is checked for nothing, and `VerifyOutput` is the one read that does not compare the kind. Every save checks a newly entered field of the format `gdr-person` for a current member of the
`PersonDirectory` the transitions take (GDR-FORMS-13). `perform`, `complete` and `reopen` each have an overload taking
a `SaveReceipt`, which holds the commit, the version of a completed finalize and the key of an allocated running
number also when a callback throws after the push; a callback that throws on the save before a finalize leaves the
commit of that save and no version. The package-private `CloneReader` reads the clone through `RepositoryReader` of `git-core` and
keeps no conversion of its own. Package-private helpers include `SchemaResources`, `SchemaFields`, `EvaluatedLocations`, `LinkFields`,
`CatalogReferences`, `HeldFields`, `DocumentEntries`,
`DataField`, `OwnFiles`, `StateMerge`, `TransitionCall`, `TransitionGuards`, `VersionHistory`, `ContentChange` and `TransitionOutcomes`. Details: [`git-forms/README.adoc`](git-forms/README.adoc).

### `git-timestamp`

Package `de.cuioss.git.document.timestamp`. `Rfc3161AnchorProvider` (id `rfc3161`) is built by
`Rfc3161AnchorProvider.from` from the section `timestamp` of the shared configuration and passed to
`StoreProviders.select`. The instance `ServiceLoader` creates is unconfigured and never reaches the network. Log
messages: `GitTimestampLogMessages`. RFC 3161 is the module's own DER/CMS code; its one third-party dependency beyond
`cui-java-tools` is `de.cuioss:cui-http` 3.2 for HTTPS (owner's decision of 2026-11-30). Details:
[`git-timestamp/README.adoc`](git-timestamp/README.adoc).

### `git-directory`

Package `de.cuioss.git.document.directory`. Results: `DirectoryOutcome`, `DirectoryResult`, log messages
`GitDirectoryLogMessages`. `Catalogs` with `CatalogEntry` is the `CatalogResolver` of `git-forms`, with `retired(catalog, id)` and
`tagCatalog(catalog)` for its tag fields and restricted link fields; `Catalogs.saveStep()`
is the `SaveStep` that refuses a catalog save as `MALFORMED` when the read would refuse or leave out an entry or an
entry is deleted. The root of a catalog list file is a mapping with the sequence `entries` and the catalog's own
`name`, `description`, `names`, `descriptions` (texts per BCP 47 language tag; the module chooses no language) and
`order`; a directory catalog keeps them in `catalog.meta.yaml`. An entry carries `names`, `descriptions` and the
display attributes `color` and `icon` (`CatalogEntry.Display`), which the schema of an application catalog is not
shown. `Catalogs` is the `Finder` of entries over `CatalogQuery` (catalog, retired entries on request, a text, tag
criteria over the entry's own tags), in the declared order; an unreadable catalog is `UNAVAILABLE` there and
`MALFORMED` for a resolution. An application catalog with the mapping `tag` (`applies-to`, `cardinality`) is a tag
catalog (`Catalogs.tagCatalogs()`). An entry of every other catalog may hold `tags` of the tag catalogs that apply to
`entries` (`CatalogEntry.tags()`), a typed key the schema is not shown and `fields` does not hold; an invalid tag
(malformed, unknown, of a catalog not applying to `entries`, above the cardinality, or any in a tag catalog) makes
its catalog unreadable, logged with the position and never the tag; the catalog check keeps the entries of a catalog
held back for such a tag from deletion. Whether a tag names an entry is decided across
the catalogs on every read; while a tag catalog cannot be read the catalogs carrying its tags stay readable, the tags
unchecked, and a search naming one is `UNAVAILABLE`. A configured catalog whose file or directory is missing is
unreadable the same way (`GIT_DIRECTORY-101`, `missing file` or `missing directory`), a built-in one is empty, and an
empty catalog is written `entries: []`.
`GitPersonDirectory` is the default `PersonDirectory` of `git-store`: first login, prefilled entries, contacts checked
against the catalog `communication-type`, a profile image (PNG, JPEG or WebP, stored with the parts of an allowlist only: image data, palette, transparency, colour and animation, a JPEG also keeping its colour segments and orientation, every other part dropped, 256 KiB) beside the
entry, initials unique among the members, periodic confirmation and erasure, each write taking an `Attestation`.
`saveNameAndMemberships` sets the name and the memberships of a bound entry in one commit, by the person (then a
confirmation, `confirmed` today) or an administrator (`confirmed` kept), with at least one membership, optionally with
the tags, onto the entry of the tip of every attempt; it returns the date of the last confirmation and keeps the value of every
other key, so the pseudonym, the subject hash, `since`, contacts, initials and image. The directory's
`find(PersonQuery)` is the person search (memberships with the teams below on request, tags, a text of at most 128
characters over name and initials ignoring case and diacritics, binding, `confirmedBefore` with
`confirmationDueBefore()`); a text with an unpaired surrogate is `MALFORMED` in both searches, and `withSubTeams()`
without a membership changes nothing. A person holds `tags` of the tag catalogs
that apply to `persons`: set by `saveUnbound`, `save`, the confirmation with tags, `saveNameAndMemberships` with tags and `saveTags`, the write of the
tags of a bound entry alone, by the person or an administrator, which leaves `confirmed` and every other field
(initials are assigned to an entry written by hand without them, as by every attested write);
each writes exactly the list it is given and is checked before the save and on
every attempt (`MALFORMED` naming position and rule, `UNAVAILABLE` while the tag catalog cannot be read); `create`
takes none, `bind` keeps them, a write without tags leaves the field as stored; a stored invalid tag is ignored, one
whose catalog cannot be read is returned unchecked; an erasure drops them. No detail, log line or commit message
carries a tag of a person or the text of a query. Its
`pseudonym` refuses a pair without an entry on every thread, also during its first login, except to the save of that
pair's own `create` or `bind` on its thread, so a new user writes nothing before `create` or `bind`. While
`erasures.yaml` or one of its items does not read, or a link or a directory lies at its path, `entry` of a pseudonym without an entry is `UNAVAILABLE` with a
detail naming the rule (`ERASURES_UNREADABLE_DETAIL`, `ERASURE_ITEM_UNREADABLE_DETAIL`), the members and the former
members of the readable items still answered. An entry file that does not read is no missing entry: `entry` and `image` of its
pseudonym are `UNAVAILABLE` and every write of the entry is `MALFORMED` (`ENTRY_UNREADABLE_DETAIL`), and `login`, `create`,
`bind` and `erase` of the pair whose subject hash it holds are `MALFORMED` (`PAIR_UNREADABLE_DETAIL`), before the save and on
the tip of every attempt; it blocks nobody else, and one that does not tell whose it is is logged as `GIT_DIRECTORY-104` and
blocks nobody. Every attested write other than a first login, `erase`, `saveUnbound`,
`save` and every `confirm` included, refuses an author whose pseudonym names no bound entry (`REFUSED`,
`AUTHOR_NOT_BOUND_DETAIL`), before the save and on the tip of every attempt, so no write of the person directory is
authored by an erased pseudonym, also on an instance that has not fetched the erasure. A write discards
the draft a failed write of the same entry and author left, also one whose reference file is no reference, so it
commits only its own changes. Both are built by `from` from the shared configuration (read by the package-private
`DirectoryConfiguration`) and attached to a writer, the person directory with the `Catalogs` it reads the
communication types from. They answer from memory and reread
on every new commit of `main`. A reread that fails, as a result or by an unchecked exception, marks them stale (fail
closed): every read answers `UNAVAILABLE` until the next commit of `main` is read. Every read of a commit, tree or
blob goes through `RepositoryReader` of `git-core`; the module keeps no conversion of its own. An entry holds the
`SubjectHash` (SHA-256), never authority or subject. `GitPersonDirectory` is provided to `ServiceLoader`. Details: [`git-directory/README.adoc`](git-directory/README.adoc).

### `git-messaging`

Package `de.cuioss.git.document.messaging`. Results: `MessagingOutcome`, `MessagingResult`, log messages
`GitMessagingLogMessages`. `Messaging.open` reads the section `messaging` (`link-template`, `fallback`, `channels`,
through the package-private `MessagingConfiguration` and `LinkTemplate`), takes the active `PersonDirectory` and the
candidate channels, or loads them through `ServiceLoader`, and refuses a mapped channel id that no candidate or more
than one carries as `MALFORMED`. `Messaging.send(sender, attestation, recipients, body, types...)` checks the
`MessageBody` (a one-line subject, a text, together at most 64 KiB, and a `TypedLink.DocumentLink`), resolves the
sender and every recipient through the directory and returns one `DeliveryReport` per recipient and
`CommunicationType` (`INTERNAL`, `EMAIL`, or an id of the catalog). The package-private `Dispatch` serves a recipient
in two passes: the direct deliveries, then the fallback along `messaging.fallback` (default `email`, `internal`; an
empty list turns it off). A recipient receives at most one delivery per channel; a second one is `DROPPED`. A failed
channel never falls back, and nothing is retried. The SPI is `MessageChannel` (`id`, `deliver`): it receives the
sealed `Delivery`, an `Internal` with the sender's `Caller` and the `Attestation` for the type `internal`, an
`External` with pseudonyms and one address for every other type, and returns a `ChannelResult` (`DELIVERED`, `FAILED`,
`UNAVAILABLE` or a store outcome passed on). `send` catches nothing: an exception of a channel propagates, and a
`SendReceipt`, passed to an overload of `send`, holds the reports known by then. `send` calls
`deliver(Delivery, DeliveryReceipt)`, whose default calls `deliver(Delivery)`: a channel that may throw after its
delivery is made records it there (`DeliveryReceipt.recordMade()`), and the `SendReceipt` then reports that delivery
beside the exception. The module ships no channel; the
channel of `internal` is the `Inbox` of `git-messaging-inbox`. No detail, log message or rendering carries a subject, a
text or an address. Details: [`git-messaging/README.adoc`](git-messaging/README.adoc).

### `git-messaging-inbox`

Package `de.cuioss.git.document.messaging.inbox`. No outcome list of its own: every call returns a `StoreResult`,
`deliver` a `ChannelResult`; log messages `GitMessagingInboxLogMessages`. `Inbox` (channel id `inbox`) is opened over
the writer of the `persons` repository and passed to `Messaging.open` as an instance (it is not provided to
`ServiceLoader`). `Inbox.open` refuses a writer whose alias is not the one `directory.persons.repository` names, by
default `directory.repository`, as `MALFORMED`; a configuration with neither key leaves the choice to the application.
A message is the file `inbox/<recipient>/<ulid>.yaml` on the branch `refs/heads/inbox/<recipient>`,
which starts empty; the collection `inbox` is of the kind `PER_KEY`. Every write goes through the package-private
`InboxWrites`, which gives it a draft of its own under a new ULID and discards it unless the save succeeded, so no write
carries what a failed one left. A delivery saves with a `SaveReceipt`: when a listener or an index contributor throws
after the save, the `Inbox` records the delivery as made and the `SendReceipt` of the send reports it. `Inbox` is the `Finder` of messages over `InboxQuery` (recipient, status, received after
and before), oldest first, from a `StoreIndex` it owns: a stale index, or one a refresh changed while the search asked, is `UNAVAILABLE`, as it is while the reference file of an inbox is no reference, a file that is no message fails
the searches of its recipient as `MALFORMED` naming its id. `markDone` takes the blob id the caller read, serves the
caller's own inbox only, and is `OK` without a write for a message already done. `expire(caller, attestation, now)`
(`messaging.inbox.retention`, default `P90D`, counted from done; one save per inbox, open messages and unreadable files
kept), `erase(caller, attestation, recipient)` and `carryOpen(caller, attestation, target)` (a rotation: one signed root
commit per recipient with its open messages, repeatable, refused as a whole while a file cannot be read; an inbox the
target already holds must hold exactly the open messages of its recipient, by message id, else the call is `REFUSED`
naming no recipient, an inbox of either repository whose reference file is no reference ends the call as `FAILED`,
and a second writer over the remote of the inbox is `MALFORMED`) are the
application's to call; the module schedules nothing. The removals decide on every attempt from the files at the tip
(package-private `Removal`). `WorkflowTasks` finds the documents whose state names a role with `notify`, with the holders
of that role, over `TaskQuery`; `holders(kind, state)` gives the recipients of a request to finalize. A holder is a
person who has logged in: both ask the directory for the bound entries (`PersonQuery.Binding.BOUND`), so a prefilled
entry is none, and a role only such entries hold gives a task without holders until one is bound. `DueNotifications`
finds over `DueQuery` (`since` excluded, `until` included) the unmet deadlines of the current state that became due in
the window: at the due instant, or at the commit since which the deadline applies when that is later (package-private
`DocumentHistory`, read in pages); a review interval at its latest occurrence. Both compute on every call and store
nothing. No commit message, detail, log line or rendering carries a subject, a text or a link; the details and log lines
of `git-store` name the branch, and with it the pseudonym of the recipient. Details: [`git-messaging-inbox/README.adoc`](git-messaging-inbox/README.adoc).

## Build checks

The full description is in [`git-core/doc/design.adoc`](git-core/doc/design.adoc).

- **Layering (GDR-GEN-1).** The `maven-enforcer-plugin` that `cui-parent-pom` binds runs three executions:
  - `module-layering` (root `pom.xml`) bans every dependency between modules outside the module graph. Each module
    appends its own edges: `git-store` → `git-core`; `git-forms`, `git-timestamp` and `git-messaging` → `git-store`;
    `git-directory` → `git-forms`; `git-messaging-inbox` → `git-messaging` and `git-forms`.
  - `consumer-isolation` (`git-core/pom.xml`) bans every compile or runtime artifact outside what a consumer of
    `git-core` alone receives. It filters optional dependencies.
  - `direct-dependency-isolation` (`git-core/pom.xml`) bans every declared compile or runtime dependency other than
    JSpecify, JGit and `cui-java-tools`, optional or not.
- **Domain terms.** `DomainTermAbsenceTest` in every module asserts with an ArchUnit rule that no public type carries a
  domain term.
- **Native image (GDR-NFR-4).**

| Module | Metadata in `META-INF/native-image` |
|---|---|
| `git-core` | `reflect-config.json` and `resource-config.json` for `JGitText` and its bundle, worktrees included; checked by `NativeImageMetadataTest` |
| `git-store` | none; relies on `git-core` |
| `git-forms` | `resource-config.json` only, for the bundle and meta-schema its JSON Schema validator loads |
| `git-timestamp` | none: no reflection or resources of its own; cui-http 3.2 ships none and its package `de.cuioss.http.client.handler` needs none |
| `git-directory` | none: no reflection or resources of its own; its schema resources are covered by `git-forms` |
| `git-messaging` | none: no reflection or resources of its own; it provides no channel to `ServiceLoader` |
| `git-messaging-inbox` | none: no reflection or resources of its own; its channel is passed as an instance |

- **Exports.** Add an `exports` directive with the first public class of a package: javac rejects exporting a package
  that contains only `package-info.java`.

## Documentation

Requirements on top, design in the module. [`doc/README.adoc`](doc/README.adoc) records the layout and the writing
rules.

| File | Holds |
|---|---|
| `doc/requirements/<name>.adoc` | `general.adoc` and one document per module. A requirement is a section `[#GDR-X-n]` titled `GDR-X-n: Title` with its "must" statements, no design text. Ids are numbered per group from 1 without gaps; a new requirement takes the next number. |
| `<module>/doc/design.adoc` | A section with the same anchor `[#GDR-X-n]`, linking back to the requirement: realisation, behaviour, tests, decisions. The design shared by all modules (build checks, platform modules, logging, test approach, native-image layout) is in `git-core/doc/design.adoc`. |
| `<module>/doc/usage.adoc` | How a consumer uses the module: setup, configuration keys, wiring order, tasks with examples, outcomes, limits, known gaps. |
| `<module>/doc/extending.adoc` | Where a consumer plugs in its own code: each extension point with contract, implementation, registration and failure behaviour, and what is not an extension point. |
| `<module>/README.adoc` | The module's entry point. |
| `doc/duties.adoc` | The duties of the application and of the operator, for all modules: one row per duty with who has it, what fails without it and the one place that describes it. A guide states a duty of its module and links the page from its setup. |
| `doc/resources/diagrams/` | The diagrams of all documents. |

- A worked example names its source: a test, a class or its documentation. Dependency and module declarations are not
  worked examples.
- A link to a requirement targets `doc/requirements/<name>.adoc#GDR-X-n`; a link to design text targets the module
  design document.
- No unit test reads or verifies a document of this repository, and none may be added (owner's decision of
  2026-12-04): such tests are unstable and cost more than they benefit. Documentation is checked by review, with no
  build step and no CI integration.

## Build

```bash
./mvnw clean verify                       # build and test everything
./mvnw test -Dtest=ClassName              # one test class
./mvnw test -Dtest=ClassName#methodName   # one test method
./mvnw -pl git-core -am verify            # one module with what it depends on

# Pre-commit auto-fix: license headers and every configured OpenRewrite recipe (modernisation, not only
# formatting). Review every resulting diff and commit it.
./mvnw -Ppre-commit clean verify -DskipTests
```

Build and test through Maven and JUnit only: do not call `javac` directly, and add no ad-hoc debug or verification
classes outside JUnit. CI builds on Java 25 and 27; the compile target is Java 25, which JGit 8.0.0 requires.

## Conventions

These follow the foundation code that moves here from its first client (see
[`doc/clients/pm-mcp-core.adoc`](doc/clients/pm-mcp-core.adoc)), so it can move without rewriting.

- **Modules.** Every module has a `module-info.java`; the automatic module name in the pom is
  `de.cuioss.git.document.<suffix>`.
- **Null safety.** JSpecify: `@NullMarked` per package, `@Nullable` where needed.
- **Results.** Expected outcomes are returned as results, not thrown as exceptions.
- **No broad catch or throw.** The owner's rule of 2026-12-07: "Catching / throwing a throwable / Exception /
  RuntimeException is always a bug if not in framework code. The plan needs to understand what can go wrong and
  document the corresponding exception."
  - It targets the raw types `Throwable`, `Exception`, `RuntimeException` and `Error` only. A specific type such as
    `IllegalStateException`, also as a wrapper of a checked exception, is not a broad throw.
  - Catch an expected failure by its specific type and return it as the module's result. Let every other exception
    propagate and document it.
  - The only framework exemption is `LocalRepositoryExtension` of `git-testing` (owner's decision of 2026-12-07).
  - A test method may declare `throws Exception` (owner's decision of 2026-12-16): the quality gate's OpenRewrite recipe
    `SimplifyTestThrows` rewrites a narrower clause back to it. This covers the `throws` clause of a test method only; a
    `catch` or a `throw` of a broad type in a test stays a bug.
- **Logging.** `CuiLogger` and one `LogRecord` holder per module.
- **Tests.** JUnit 5, `cui-test-generator` for test data and value ranges, EasyMock for doubles of simple functional
  contracts, ArchUnit (`com.tngtech.archunit:archunit`, test scope, plain JUnit 5 tests) for the rule on domain terms.
  A test that reads the records of the test log handler (`TestLoggerFactory.getTestHandler().getRecords()`) while
  another thread may still log, such as a thread of a mock server, reads a copy (`List.copyOf`): the list of
  `cui-test-juli-logger` 2.1.4 is a `Collections.synchronizedList`, which guards a copy and not an iteration.
- **Dependencies.**
  - Third-party dependencies stay out of the lower modules: a consumer of `git-core` alone pulls none of the
    dependencies of `git-store`, `git-forms`, `git-timestamp`, `git-directory`, `git-messaging` or
    `git-messaging-inbox`.
  - **Never add a dependency without the owner's approval**, JGit included.
  - A new module adds its allowed edges to the `module-layering` rule in its own POM, one `<include>` per edge (see
    `git-store/pom.xml`).
  - A new compile dependency of `git-core` goes into the `consumer-isolation` and `direct-dependency-isolation` rules of
    `git-core/pom.xml` only after the owner's approval; until then the build fails.
- **Documentation.** AsciiDoc; Javadoc on every public type and method.
- **License header.** Every source file carries it; `-Ppre-commit` maintains it. `inceptionYear` in the root pom must
  stay set, otherwise every run restamps all headers.

## Git Workflow

`main` is protected: direct pushes are never allowed, and the required check is `build / conclusion`.

1. Create a branch with a CI-recognised prefix: `git checkout -b feature/<name>` (or `fix/`, `chore/`).
2. Commit, then `git push -u origin <branch>`.
3. Open the PR: `gh pr create --repo cuioss/git-document-repository --head <branch> --base main --title "<title>" --body "<body>"`.
   Add the label `skip-bot-review` only when the review bots are not wanted.
4. Wait for the checks: `gh pr checks --watch`.
5. Handle every review comment. Fetch every page of both the inline comments and the review bodies, with
   `gh api --paginate repos/cuioss/git-document-repository/pulls/<n>/comments` and `.../pulls/<n>/reviews`; a finding
   in a review body counts as a comment.
   - Clearly valid and fixable: fix, commit, push, reply with the fix, resolve.
   - Disagree or out of scope: reply with the reason, resolve.
   - Not 100% sure: ask the user first. A plan run (step 6) decides instead, replies with its reason and reports it,
     unless the point is one of the real problems listed there.
   - Every comment gets a reply and is resolved.
6. Do not enable auto-merge. A plan run runs on its own until its pull request has landed (owner's decision of
   2026-12-20). That is a plan-marshall run, a runbook-lane run, or a session the user started to implement one staged
   orchestrator spec. It does not ask before merging: once the checks are green and every review comment is handled, it
   merges through the merge queue (`gh pr merge <n> --squash`, never with `--delete-branch` or `--admin`) and confirms
   that the pull request reads as merged. The review gate must allow the merge of the very head it enqueues, so it runs
   again after every change of the head and before a second enqueue: the pre-merge barrier of `branch-cleanup` in
   plan-marshall, `plan-marshall:runbook-lane:runbook_lane review-gate --pr-number <n>` in the other two. It pauses only for a real problem: a criterion it cannot meet as written, a
   rule that would have to bend, a decision that is the user's (a new dependency, a release setting, the dismissal of a
   Sonar finding), a required review it cannot obtain, or a failure it cannot fix. This never covers a pull request
   that changes `release.current-version` in `.github/project.yml`: merging it is a Maven Central release (see
   _Releases_) and goes through the release runbook only. Outside a plan run, merge only when the user says so.
7. Afterwards: `git checkout main && git pull`.

## Releases

Merging a change of `release.current-version` in `.github/project.yml` **is** a Maven Central release. The central
version-changed guard of `reusable-maven-release.yml` publishes whenever the value differs from the merge commit's
first parent and no tag exists. Maven Central releases cannot be withdrawn.

- Never change `release.current-version` or `release.next-version` in an ordinary PR.
- Never dispatch the Release workflow outside the runbook: `workflow_dispatch` publishes unconditionally.
- Releases go through the runbook `.claude/skills/release/SKILL.md`. The first release (`0.1.0`) is a deliberate
  dispatch from `main`, only once the modules contain code.
- Do not rewrite the `cuioss/cui-java-module-template` literal in `.github/workflows/release.yml`; it only excludes the
  template repository.
- `maven-build.enable-snapshot-deploy` is `true`: every push to `main` deploys the SNAPSHOT modules to the Sonatype
  snapshot repository. That is not a release.
- There is no Maven site and no GitHub Pages (`pages.deploy-at-release: false`); do not add either back without the
  owner's decision.
- Any PR that touches `.github/project.yml` starts the Release workflow on merge. The guard must skip it: check the run
  afterwards.

## Temporary Files

Use `.plan/temp/` for all temporary and generated files.
