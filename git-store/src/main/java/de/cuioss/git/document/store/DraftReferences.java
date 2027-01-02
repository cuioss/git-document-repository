/*
 * Copyright © 2026-present CUI-OpenSource-Software (info@cuioss.de)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.cuioss.git.document.store;

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitCommitMetadata;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.GitTreeOperation;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.ReferenceListing;
import de.cuioss.git.document.core.ReferenceListingException;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.TreeTooLargeException;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The draft references of one bare clone (GDR-STORE-2): an intermediate save writes the next commit of
 * {@code refs/drafts/<pseudonym>/<collection>/<id>}, and the drafts of a user are listed from
 * {@code refs/drafts/<pseudonym>/}.
 * <p>
 * The first commit of a draft that does not exist yet has the tip of the local target branch of its document
 * ({@link StoreReferences#target(DocumentKey)}) as its parent, else the tip of {@code refs/heads/main}, else none, so
 * it holds the state the user started from; a branch of a per-key collection starts empty, so the first draft of a
 * missing one never has {@code main} as its parent ({@link StoreReferences#start(DocumentKey)}). It is written through {@link InCoreWriter} first, and only then is the
 * draft reference published by a {@link RefUpdate} that expects it to be absent (the zero id) and writes no reflog, so
 * a refused first write, for example two edits of one path, leaves no draft behind. That update's
 * {@link RefUpdate.Result#LOCK_FAILURE} means that another writer published the draft first or that its lock could not
 * be acquired (JGit 8.0.0 reports both alike): the next attempt reads the draft again and writes on top of the
 * published one, or publishes again.
 * <p>
 * Every later draft commit is written by {@link ReferenceUpdater#compareAndSwap}, unsigned and without trailers, with
 * the author and committer of {@link CommitIdentities}; its edits are applied onto the draft's current tree. A draft
 * that existed when it was read but is absent when the compare-and-swap reads it, deleted meanwhile by a save or
 * another process, is never replaced by a root commit holding only the new edits: no commit is written and the next
 * attempt writes the first commit of the draft anew on its target branch or {@code main}. After
 * {@code save.max-attempts} attempts that all lost their draft or its publication, the write ends in
 * {@link GitOutcome#CONFLICT}, which may be retried.
 * <p>
 * No draft commit drops a file unseen: a put at the path of a directory that holds a file the same write does not
 * delete, and one below such a file, is refused before the commit is written ({@link #DROPS_A_FILE}), for the first
 * commit of a draft, for every later one against the tree it is written onto, and for a restore.
 * <p>
 * A detail names a reference, never a content, a pseudonym beyond the reference or an address (GDR-NFR-3).
 */
final class DraftReferences {

    private static final CuiLogger LOGGER = new CuiLogger(DraftReferences.class);

    private final String alias;
    private final Repository repository;
    private final ReferenceUpdater updater;
    private final InCoreWriter writer = new InCoreWriter();
    private final CommitIdentities identities;
    private final Clock clock;
    private final int attempts;

    /**
     * Creates the draft references of a clone.
     *
     * @param alias      the alias of the repository, which the debug records name instead of a draft reference
     * @param repository the bare clone
     * @param updater    the compare-and-swap updater
     * @param identities the commit identities
     * @param clock      the clock of the commit times
     * @param attempts   the attempts of a compare-and-swap, at least 1
     * @throws NullPointerException if an argument is {@code null}
     */
    DraftReferences(String alias, Repository repository, ReferenceUpdater updater, CommitIdentities identities,
            Clock clock, int attempts) {
        this.alias = Objects.requireNonNull(alias, "alias");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.updater = Objects.requireNonNull(updater, "updater");
        this.identities = Objects.requireNonNull(identities, "identities");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.attempts = attempts;
    }

    /**
     * Writes an intermediate save: the next commit of the draft reference of the author for the document.
     *
     * @param author  the author, whose pseudonym names the draft reference
     * @param key     the document or entry
     * @param edits   the edits, applied onto the draft's current tree
     * @param message the commit message
     * @return {@link StoreOutcome#OK} with the full id of the new draft commit, {@link StoreOutcome#MALFORMED} for an
     *         invalid pseudonym, or the passed-on Git outcome that prevented the write (for example
     *         {@link GitOutcome#NOT_FOUND} for an invalid path, {@link GitOutcome#CONFLICT} after every attempt lost
     *         its race or its draft, or with the detail {@value #DROPS_A_FILE} for a put that would drop a file the
     *         edits do not delete, {@link GitOutcome#FAILED} for an I/O failure)
     * @throws NullPointerException if an argument is {@code null}
     */
    StoreResult<String> write(Author author, DocumentKey key, List<GitTreeEdit> edits, String message) {
        return write(author, key, edits, Map.of(), message, false);
    }

    /**
     * Writes the first commit of a draft the author does not hold yet; see {@link StoreWriter#newDraft}. An existing
     * draft, also one another writer publishes during this call, is not moved: the publication expects the reference
     * absent.
     *
     * @return the result of {@link #write}, or the passed-on {@link GitOutcome#CONFLICT} when the author holds a draft
     *         of the document
     * @throws NullPointerException if an argument is {@code null}
     */
    StoreResult<String> writeNew(Author author, DocumentKey key, List<GitTreeEdit> edits, String message) {
        return write(author, key, edits, Map.of(), message, true);
    }

    /**
     * Writes an intermediate save only onto the blobs the caller read: {@link #write(Author, DocumentKey, List,
     * String)}, with the expected blob ids compared with the tree the commit is written onto, inside the
     * compare-and-swap of the draft reference; for the first commit of a draft that tree is the one of its parent, or
     * none for a root commit.
     *
     * @param author   the author, whose pseudonym names the draft reference
     * @param key      the document or entry
     * @param edits    the edits, applied onto the draft's current tree
     * @param expected the blob id the caller read per path, the zero id for a path read as absent; empty to expect
     *                 nothing
     * @param message  the commit message
     * @return the results of {@link #write(Author, DocumentKey, List, String)}, or the passed-on
     *         {@link GitOutcome#CONFLICT} with the detail {@value Binaries#CHANGED_SINCE_READ} and nothing written
     *         when a path holds another blob than expected, or none
     * @throws NullPointerException if an argument is {@code null}
     */
    StoreResult<String> write(Author author, DocumentKey key, List<GitTreeEdit> edits, Map<String, ObjectId> expected,
            String message) {
        return write(author, key, edits, expected, message, false);
    }

    private StoreResult<String> write(Author author, DocumentKey key, List<GitTreeEdit> edits,
            Map<String, ObjectId> expected, String message, boolean onlyNew) {
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(key, "key");
        List<GitTreeEdit> copy = List.copyOf(Objects.requireNonNull(edits, "edits"));
        Map<String, ObjectId> expectations = Map.copyOf(Objects.requireNonNull(expected, "expected"));
        Objects.requireNonNull(message, "message");
        var draftRef = StoreReferences.draft(author.pseudonym(), key);
        if (!draftRef.isOk()) {
            return draftRef;
        }
        if (!copy.stream().allMatch(edit -> DocumentPaths.isWritable(key, edit.path()))) {
            return StoreResult.of(StoreOutcome.MALFORMED, DocumentPaths.OUTSIDE_KEY);
        }
        String refName = Objects.requireNonNull(draftRef.value());
        for (int attempt = 1; attempt <= attempts; attempt++) {
            Optional<StoreResult<String>> written = attempt(author, key, refName,
                    new Content(copy, expectations, message), onlyNew);
            if (written.isPresent()) {
                return written.get();
            }
            LOGGER.debug("A draft in %s vanished or its publication was lost, attempt %s of %s", alias, attempt,
                    attempts);
        }
        return StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT,
                refName + ": draft lost or not published on any attempt (" + attempts + ")"));
    }

    /**
     * The detail of a draft write with a put that would drop a file the write does not delete: a file below the path
     * of the put, or one at a parent of it.
     */
    static final String DROPS_A_FILE = "edits: a put replaces a file the write does not delete";

    /** The detail, after the reference, of a restore whose draft was written since its caller read it. */
    static final String WRITTEN_SINCE_READ = ": written since it was read";

    /** The detail, after the reference, of a restore onto a draft commit an unsettled save did not apply. */
    static final String APPLIED_ELSEWHERE = ": a save that may be published applied another commit";

    /**
     * What a restore takes back and where: the draft commit that staged the changes, and the tip its caller read.
     *
     * @param staged   the draft commit whose changes are taken back
     * @param expected the draft commit the restoring commit is written onto, {@code staged} or a later one
     */
    record Restored(ObjectId staged, ObjectId expected) {

        /**
         * @throws IllegalArgumentException if a text is no full object id
         */
        static Restored of(String staged, String expected) {
            return new Restored(ObjectId.fromString(Objects.requireNonNull(staged, "staged")),
                    ObjectId.fromString(Objects.requireNonNull(expected, "expected")));
        }
    }

    /**
     * Writes the draft commit that takes back changes of a draft, only onto the draft commit its caller read; see
     * {@link StoreWriter#restoreDraft}. The caller holds the lock of the draft ({@link RepositoryGuard#draft}), so no
     * save of the draft writes or deletes a record meanwhile, and what the unsettled saves applied is decided here,
     * under that lock: a save that applied the staged commit, or a later one, but not the expected one refuses the
     * restore. A draft write takes no such lock, which is why the reference is moved by compare-and-swap.
     * <p>
     * The commit is written first and published last: in between, every record of an unsettled save that applied the
     * expected commit is moved to the new commit ({@link AppliedDrafts#takeBack}). When a record cannot be written or
     * the draft moved meanwhile, the records are set back ({@link AppliedDrafts#giveBack}) and the draft stays where
     * it is, so the draft never holds a restore that no record covers. When setting back fails too, or the process
     * ends in between, a record names a restoring commit the draft does not hold: {@link AppliedDrafts} reads it as
     * naming the one parent of that commit, the commit its save applied.
     *
     * @param author   the author
     * @param key      the document or entry
     * @param edits    the edits that take the changes back
     * @param restored the staged commit and the draft commit the caller read
     * @param message  the commit message
     * @return {@link StoreOutcome#OK} with the full id of the new draft commit; the passed-on
     *         {@link GitOutcome#CONFLICT} when the draft does not exist, its tip is another commit or an unsettled
     *         save applied another commit that holds the staged one, or with the detail {@value #DROPS_A_FILE} when a
     *         put would drop a file of the draft the edits do not delete, nothing written; the passed-on
     *         {@link GitOutcome#FAILED} when a record or the commit cannot be written, the draft left as it is; the
     *         non-successes of a draft write for the pseudonym and the paths
     */
    StoreResult<String> restore(Author author, DocumentKey key, List<GitTreeEdit> edits, Restored restored,
            String message) {
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(key, "key");
        List<GitTreeEdit> copy = List.copyOf(Objects.requireNonNull(edits, "edits"));
        ObjectId expected = Objects.requireNonNull(restored, "restored").expected();
        Objects.requireNonNull(message, "message");
        var draftRef = StoreReferences.draft(author.pseudonym(), key);
        if (!draftRef.isOk()) {
            return draftRef;
        }
        if (!copy.stream().allMatch(edit -> DocumentPaths.isWritable(key, edit.path()))) {
            return StoreResult.of(StoreOutcome.MALFORMED, DocumentPaths.OUTSIDE_KEY);
        }
        String refName = Objects.requireNonNull(draftRef.value());
        try {
            if (!expected.equals(tip(refName).orElse(null))) {
                return StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, refName + WRITTEN_SINCE_READ));
            }
            List<String> applied = AppliedDrafts.unsettled(repository, refName, restored.staged().name());
            if (!applied.stream().allMatch(expected.name()::equals)) {
                return StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, refName + APPLIED_ELSEWHERE));
            }
            if (dropsFile(copy, treeOf(expected))) {
                return StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, DROPS_A_FILE));
            }
            GitResult<String> written = writer.write(repository, List.of(expected.name()),
                    metadata(author, message), copy);
            if (!written.isOk()) {
                return notWritten(written);
            }
            return publish(refName, expected, Objects.requireNonNull(written.value()));
        } catch (IOException e) {
            return StoreResult.passOn(failure(alias, refName, e));
        }
    }

    /** A draft commit that was not written: refused when its tree would be above the bound, else passed on. */
    private static StoreResult<String> notWritten(GitResult<String> written) {
        return BoundedTrees.refusedByBound(written.outcome(), written.detail())
                ? StoreResult.of(StoreOutcome.REFUSED, BranchHold.DRAFT_ABOVE_BOUND) : StoreResult.passOn(written);
    }

    /**
     * Moves the records of the unsettled saves and then the draft onto a restoring commit; whatever keeps the draft
     * from moving sets the records back.
     */
    private StoreResult<String> publish(String refName, ObjectId expected, String restoring) throws IOException {
        boolean published = false;
        try {
            AppliedDrafts.takeBack(repository, refName, expected.name(), restoring);
            RefUpdate publish = repository.updateRef(refName);
            publish.setExpectedOldObjectId(expected);
            publish.setNewObjectId(ObjectId.fromString(restoring));
            publish.disableRefLog();
            RefUpdate.Result result = RepositoryReader.update(repository, publish);
            published = result == RefUpdate.Result.FAST_FORWARD;
            if (published) {
                return StoreResult.ok(restoring);
            }
            LOGGER.debug("A restore of a draft in %s was not published: %s", alias, result);
            return StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, refName + WRITTEN_SINCE_READ));
        } finally {
            if (!published) {
                AppliedDrafts.giveBack(repository, refName, expected.name(), restoring);
            }
        }
    }

    /**
     * One attempt of a draft write: the next commit of an existing draft by compare-and-swap, or the first commit of a
     * missing one.
     *
     * @return the result of the write, or empty when the draft vanished before its compare-and-swap, or its creation
     *         met a held lock or a draft another writer published first, so the next attempt reads the draft again
     */
    private Optional<StoreResult<String>> attempt(Author author, DocumentKey key, String refName, Content content,
            boolean onlyNew) {
        try {
            if (RepositoryReader.reference(repository, refName).orElse(null) == null) {
                return create(author, key, refName, content);
            }
            if (onlyNew) {
                return Optional.of(StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, refName + ": a draft exists")));
            }
        } catch (IOException e) {
            return Optional.of(StoreResult.passOn(failure(alias, refName, e)));
        }
        GitTreeOperation operation = current -> {
            if (current == null) {
                // deleted since it was read, e.g. by a save: a root commit would drop the draft's base
                throw new DraftVanished();
            }
            try {
                Optional<String> conflict = conflict(ObjectId.fromString(current), content);
                if (conflict.isPresent()) {
                    throw new Unmet(GitResult.of(GitOutcome.CONFLICT, conflict.get()));
                }
            } catch (IOException e) {
                throw new Unmet(failure(alias, refName, e));
            }
            return content.edits();
        };
        try {
            GitResult<String> written = updater.compareAndSwap(repository, refName,
                    metadata(author, content.message()), operation, attempts);
            return Optional.of(written.isOk() ? StoreResult.ok(Objects.requireNonNull(written.value()))
                    : notWritten(written));
        } catch (DraftVanished _) {
            return Optional.empty();
        } catch (Unmet unmet) {
            return Optional.of(StoreResult.passOn(unmet.result));
        }
    }

    /**
     * What keeps a draft write from being written onto a tree: a put that would drop a file the write does not delete,
     * then an expected blob the tree does not hold.
     *
     * @param tree    the tree, or {@code null} for none
     * @param content the write
     * @return the detail of the conflict, or empty for none
     * @throws IOException if the tree cannot be read
     */
    private Optional<String> conflict(@Nullable ObjectId tree, Content content) throws IOException {
        if (dropsFile(content.edits(), tree)) {
            return Optional.of(DROPS_A_FILE);
        }
        return holds(tree, content) ? Optional.empty() : Optional.of(Binaries.CHANGED_SINCE_READ);
    }

    /**
     * {@link SaveTrees#dropsFile} for the tree a draft commit is written onto. A tree above the bound of a tree is left
     * to {@link InCoreWriter}, which measures it before it writes and refuses the draft ({@link #notWritten}).
     */
    private boolean dropsFile(List<GitTreeEdit> edits, @Nullable ObjectId tree) throws IOException {
        try {
            return SaveTrees.dropsFile(repository, edits, tree);
        } catch (TreeTooLargeException _) {
            return false;
        }
    }

    /** The tree of a commit. */
    private ObjectId treeOf(ObjectId commit) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return RepositoryReader.parseCommit(walk, commit).getTree().copy();
        }
    }

    /**
     * Whether a tree holds the expected blobs: per path the blob with the expected id, or nothing at a path expected
     * absent by the zero id. A directory at an expected path holds no such blob, and it counts as nothing only when the
     * write puts a file there, which then deletes every file of the directory ({@link #conflict}).
     *
     * @param tree    the tree, or {@code null} for none, which holds no path
     * @param content the write, whose expected blob ids are compared; without one the tree holds them
     * @return whether every expectation is met
     * @throws IOException if the tree cannot be read
     */
    private boolean holds(@Nullable ObjectId tree, Content content) throws IOException {
        Map<String, ObjectId> expected = content.expected();
        if (expected.isEmpty()) {
            return true;
        }
        try (ObjectReader reader = repository.newObjectReader()) {
            for (Map.Entry<String, ObjectId> expectation : expected.entrySet()) {
                Optional<ObjectId> held = tree == null ? Optional.empty()
                        : RepositoryReader.findEntry(reader, expectation.getKey(), tree)
                        .filter(entry -> !FileMode.TREE.equals(entry.rawMode())
                                || !puts(content.edits(), expectation.getKey()))
                        .map(RepositoryReader.PathEntry::objectId);
                if (!held.orElse(ObjectId.zeroId()).equals(expectation.getValue())) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether the edits put a file at a path. */
    private static boolean puts(List<GitTreeEdit> edits, String path) {
        return edits.stream().anyMatch(edit -> SaveTrees.isPut(edit) && edit.path().equals(path));
    }

    /**
     * Writes the first commit of a missing draft with the tip of the local target branch as its parent, else the tip
     * of {@code main}, unless the target branch starts empty, else as a root commit, and only then publishes the draft reference, expecting it absent. A
     * first write that is refused publishes nothing, so no draft is listed that holds no change of the user.
     *
     * @return the result of the write, or empty when the publication met a held lock or a draft another writer
     *         published first; JGit 8.0.0 reports both as {@link RefUpdate.Result#LOCK_FAILURE}
     */
    private Optional<StoreResult<String>> create(Author author, DocumentKey key, String refName, Content content)
            throws IOException {
        Optional<ObjectId> base = tip(StoreReferences.target(key));
        Optional<String> start = StoreReferences.start(key);
        if (base.isEmpty() && start.isPresent()) {
            base = tip(start.get());
        }
        Optional<String> conflict = conflict(base.isPresent() ? treeOf(base.get()) : null, content);
        if (conflict.isPresent()) {
            return Optional.of(StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, conflict.get())));
        }
        List<String> parents = base.map(id -> List.of(id.name())).orElse(List.of());
        GitResult<String> written = writer.write(repository, parents, metadata(author, content.message()),
                content.edits());
        if (!written.isOk()) {
            return Optional.of(notWritten(written));
        }
        String commit = Objects.requireNonNull(written.value());
        RefUpdate publish = repository.updateRef(refName);
        publish.setExpectedOldObjectId(ObjectId.zeroId());
        publish.setNewObjectId(ObjectId.fromString(commit));
        publish.disableRefLog();
        RefUpdate.Result result = RepositoryReader.update(repository, publish);
        return switch (result) {
            case NEW -> Optional.of(StoreResult.ok(commit));
            case LOCK_FAILURE -> {
                LOGGER.debug("The publication of a draft in %s met a held lock or another writer", alias);
                yield Optional.empty();
            }
            case IO_FAILURE -> Optional.of(StoreResult.passOn(GitResult.of(GitOutcome.FAILED, refName + ": " + result)));
            default -> Optional.of(StoreResult.passOn(GitResult.of(GitOutcome.REJECTED, refName + ": " + result)));
        };
    }

    /**
     * Discards a draft of the author: deletes the draft reference by compare-and-delete, expecting the tip read here,
     * and then its applied-draft reference ({@link StoreReferences#applied(String)}) and the records its saves wrote
     * before their push ({@link StoreReferences#applyingPrefix(String)}) the same way, so a later draft of
     * the key starts anew on its target branch or {@code main} and its save applies nothing of the discarded one. A
     * draft that does not exist is no failure. The caller holds the lock of the draft ({@link RepositoryGuard#draft}),
     * so no save of the draft runs meanwhile; a draft write takes no such lock, so one that moves the draft between the
     * read and the delete makes the delete a conflict and keeps the draft.
     * <p>
     * A conflict can also come from a later deletion, after the draft reference is deleted: a process outside the
     * store, such as an external {@code git}, that moves one of the other references or holds a lock on it. The draft is
     * gone then, and only such references are left. That is safe: the next draft of the key starts anew on
     * the tip of its target branch, which does not descend from the applied commit, so its save takes its changes from
     * the merge base and applies nothing of the discarded draft; the next discard deletes the references left, and
     * {@link DraftExpiry} deletes every one whose draft no longer exists.
     *
     * @param refName the full name of the draft reference
     * @return {@link StoreOutcome#OK} without a value once none of the references exists; the passed-on
     *         {@link GitOutcome#CONFLICT} when a write moved the draft during the call, which is kept, or when the
     *         applied-draft reference or a record of a save could not be deleted after the draft reference was; or the passed-on
     *         {@link GitOutcome#FAILED} for an I/O failure, naming the reference and the class of the error only
     */
    StoreResult<Void> discard(String refName) {
        Objects.requireNonNull(refName, "refName");
        try {
            List<String> names = new ArrayList<>(List.of(refName, StoreReferences.applied(refName)));
            ReferenceListing records = RepositoryReader.listing(repository, StoreReferences.applyingPrefix(refName));
            records.references().forEach(ref -> names.add(ref.getName()));
            names.addAll(records.damaged());
            for (String name : names) {
                GivenUp given = tipOrGivenUp(name);
                if (given.writtenMeanwhile()) {
                    // as a draft write that moves the draft during the call: the reference is kept
                    return StoreResult.passOn(GitResult.of(GitOutcome.CONFLICT, name + WRITTEN_SINCE_READ));
                }
                Optional<ObjectId> tip = given.tip();
                if (tip.isPresent()) {
                    GitResult<?> deleted = updater.compareAndDelete(repository, name, tip.get().name(), attempts);
                    if (!deleted.isOk()) {
                        return StoreResult.passOn(deleted);
                    }
                }
            }
            return new StoreResult<>(StoreOutcome.OK, null, null);
        } catch (IOException e) {
            return StoreResult.passOn(failure(alias, refName, e));
        }
    }

    /** The metadata of a draft commit, its times read from the clock now. */
    private GitCommitMetadata metadata(Author author, String message) {
        var now = clock.instant();
        return new GitCommitMetadata(identities.author(author, now), identities.committer(now), message, null);
    }

    /** The detail prefix of a search whose drafts cannot be read; the class of the exception follows it. */
    static final String UNREADABLE = "drafts: ";

    /**
     * Lists the drafts of a user in key order: by the name of the collection, then by the id.
     *
     * @param pseudonym the pseudonym of the user
     * @return {@link StoreOutcome#OK} with the drafts, possibly none, without a reference whose tip is no commit;
     *         {@link StoreOutcome#MALFORMED} for an invalid pseudonym; {@link StoreOutcome#UNAVAILABLE} for drafts that
     *         cannot be read: an I/O failure, also a draft commit JGit cannot parse or whose committer line it cannot
     *         read or whose committer time lies outside the range of {@link java.time.Instant}, read through
     *         {@link RepositoryReader} as a {@code CorruptObjectException} (detail
     *         {@code drafts: CorruptObjectException}, the class of the exception and never the pseudonym)
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    StoreResult<List<Draft>> list(String pseudonym) {
        Objects.requireNonNull(pseudonym, "pseudonym");
        if (!StoreReferences.isPseudonym(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, StoreReferences.INVALID_PSEUDONYM);
        }
        String prefix = StoreReferences.drafts(pseudonym);
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            List<Ref> refs = new ArrayList<>(RepositoryReader.references(repository, prefix));
            List<Draft> drafts = new ArrayList<>(refs.size());
            for (Ref ref : refs) {
                draft(walk, prefix, ref).ifPresent(drafts::add);
            }
            drafts.sort(Comparator.comparing(Draft::collection).thenComparing(Draft::id));
            return StoreResult.ok(List.copyOf(drafts));
        } catch (IOException e) {
            String type = e.getClass().getSimpleName();
            LOGGER.debug("I/O failure on the draft references of a user in %s: %s", alias, type);
            return StoreResult.of(StoreOutcome.UNAVAILABLE, UNREADABLE + type);
        }
    }

    /**
     * The draft a reference below the drafts of a user holds; empty for a reference that is no draft: one not of the
     * form {@code <collection>/<id>}, the id being one segment or the {@code <key>/<ulid>} of a per-key collection,
     * without a tip, or whose tip is no commit.
     *
     * @throws IOException if the tip cannot be read, a {@code CorruptObjectException} for a malformed draft commit
     */
    private Optional<Draft> draft(RevWalk walk, String prefix, Ref ref) throws IOException {
        // the limit keeps a further slash in the last segment, which is then no ULID
        String[] segments = ref.getName().substring(prefix.length()).split("/", 3);
        ObjectId id = ref.getObjectId();
        boolean perKey = segments.length == 3 && Ulid.isValid(segments[2]);
        if (segments.length != 2 && !perKey || id == null) {
            // only this class writes below refs/drafts/, always as <collection>/<id>
            LOGGER.debug("Skipped a reference in %s, which is no draft of the form <collection>/<id>", alias);
            return Optional.empty();
        }
        try {
            // a malformed draft commit or committer time is a CorruptObjectException (RepositoryReader), an IOException
            RevCommit commit = RepositoryReader.parseCommit(walk, id);
            String document = perKey ? segments[1] + "/" + segments[2] : segments[1];
            return Optional.of(new Draft(segments[0], document, id.name(),
                    RepositoryReader.committer(commit).getWhenAsInstant()));
        } catch (IncorrectObjectTypeException e) {
            // a reference of this form whose tip is no commit was not written by this class; it is no draft
            LOGGER.debug("Skipped a reference below %s whose tip is no commit: %s", StoreReferences.DRAFTS,
                    e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /**
     * The tip of a reference a discard gives up: a reference file that is no reference is removed first, since the
     * user asked for the draft to be given up and nothing can be read from it, and then the reference is read again,
     * which answers an entry of {@code packed-refs} of the name. A loose reference found then was written after the
     * removal, by a draft write that ran beside the discard: it is kept, and the discard ends as a conflict
     * ({@link #writtenMeanwhile}).
     */
    private GivenUp tipOrGivenUp(String refName) throws IOException {
        try {
            return new GivenUp(tip(refName), false);
        } catch (ReferenceListingException damaged) {
            if (!RepositoryReader.deleteDamaged(repository, refName)) {
                throw damaged;
            }
            @Nullable Ref again = RepositoryReader.reference(repository, refName).orElse(null);
            return new GivenUp(again == null ? Optional.empty() : Optional.ofNullable(again.getObjectId()),
                    writtenMeanwhile(again));
        }
    }

    /**
     * What a discard deletes of one reference.
     *
     * @param tip              the commit the reference stands at; empty for none
     * @param writtenMeanwhile whether the reference was written after its damaged file was removed
     */
    private record GivenUp(Optional<ObjectId> tip, boolean writtenMeanwhile) {
    }

    /**
     * Whether the reference read after a damaged file of its name was removed is one a write made since: the removal
     * leaves no loose file, so only an entry of {@code packed-refs} can stand there from before.
     *
     * @param again the reference read after the removal; {@code null} for none
     * @return whether it is a loose reference
     */
    static boolean writtenMeanwhile(@Nullable Ref again) {
        return again != null && again.getStorage().isLoose();
    }

    private Optional<ObjectId> tip(String refName) throws IOException {
        @Nullable Ref ref = RepositoryReader.reference(repository, refName).orElse(null);
        return ref == null ? Optional.empty() : Optional.ofNullable(ref.getObjectId());
    }

    /**
     * Builds the failure of an I/O error: the reference and the class of the error, never its message, which may
     * carry a path or a content; the debug log names the alias and the class only, no reference, which may carry a
     * document id or a pseudonym, and no exception (GDR-NFR-3).
     *
     * @param alias   the alias of the repository, named by the debug record
     * @param refName the reference or prefix named by the detail of the failure
     * @param e       the I/O error, named by its class only
     * @return the passed-on {@link GitOutcome#FAILED}
     */
    static <V> GitResult<V> failure(String alias, String refName, IOException e) {
        String type = e.getClass().getSimpleName();
        LOGGER.debug("I/O failure on a draft reference in %s: %s", alias, type);
        return GitResult.of(GitOutcome.FAILED, refName + ": " + type);
    }

    /** The edits, the expected blob ids and the message of one draft write. */
    private record Content(List<GitTreeEdit> edits, Map<String, ObjectId> expected, String message) {
    }

    /**
     * Ends a compare-and-swap whose edits conflict with the draft ({@link #conflict}), or could not be compared with
     * it, before any commit is written; carries the result of the write and no stack trace, it is control flow within
     * this class.
     */
    private static final class Unmet extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final transient GitResult<String> result;

        Unmet(GitResult<String> result) {
            super(null, null, false, false);
            this.result = result;
        }
    }

    /**
     * Ends a compare-and-swap whose draft vanished after it was read, before any commit is written; carries no stack
     * trace, it is control flow within this class.
     */
    private static final class DraftVanished extends RuntimeException {

        private static final long serialVersionUID = 1L;

        DraftVanished() {
            super(null, null, false, false);
        }
    }
}
