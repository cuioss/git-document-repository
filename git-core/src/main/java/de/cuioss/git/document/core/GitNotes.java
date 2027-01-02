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
package de.cuioss.git.document.core;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BiConsumer;


import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.notes.NoteMap;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes git notes on commits (GDR-CORE-10; checked against JGit 8.0.0).
 * <p>
 * A note is attached to a commit under a notes reference the caller names, below {@code refs/notes/}; the library
 * reserves no notes reference of its own. The notes reference points at a commit whose tree is the note map: JGit
 * 8.0.0 {@link NoteMap} reads it ({@code NoteMap.read(ObjectReader, RevCommit)} and
 * {@code NoteMap.readTree(ObjectReader, ObjectId)}), looks a note up ({@code NoteMap.get(AnyObjectId)}, the id of the
 * note's blob), sets one ({@code NoteMap.set(AnyObjectId, ObjectId)}) and writes the map back as a tree
 * ({@code NoteMap.writeTree(ObjectInserter)}). The map decides its own fan-out (JGit 8.0.0 {@code LeafBucket.set}
 * splits a bucket that already holds 256 notes into a fan-out subtree before it adds another), so the note tree is
 * never expressed as {@link GitTreeEdit}s and a note exists at exactly one path.
 * <p>
 * A write is a compare-and-swap of the notes reference (GDR-CORE-5) through the tree-level variant of
 * {@link ReferenceUpdater}: each attempt reads the notes tree the reference currently points at, sets the note on it
 * and commits the resulting tree, with the reference's commit as the only parent. A lost race re-reads the notes tree
 * the concurrent writer left and sets the note on that tree again, so the other writer's notes are kept. The update
 * replaces a symbolic notes reference instead of moving the reference it points at. A notes reference whose name
 * conflicts with an existing reference is decided by the updater before the note is set and reaches the caller as
 * {@link GitOutcome#REJECTED}, not as a lost race.
 * <p>
 * A notes tree has a limit of its own, which fits its form (GDR-CORE-9): {@value #MAX_NOTES} notes, and as many
 * entries that are no note, the fan-out directories among them. The bound of a branch tree ({@link TreeBound}) is not
 * applied to it, since a notes tree grows by one entry with every annotated commit. {@link #notes} reads all notes of
 * a notes commit within that limit, and {@link #write} measures the tree it writes against it before the reference
 * moves, so no write of this class makes the notes of a reference unreadable for {@link #notes}. A caller that reads
 * the notes commits of a chain one after the other reads them through {@link NotesChain}, which reads what differs.
 * <p>
 * A commit is addressed by its full id and must be a commit itself: it is parsed as it is ({@code RevWalk.parseAny}),
 * so neither a tree, a blob nor an annotated tag, not even one that points at a commit, receives a note. A detail names
 * the field and the reason, never a note's content (GDR-NFR-3); a failure detail names the exception class only.
 *
 * @since 0.1
 */
public final class GitNotes {

    /**
     * The most notes of a notes tree, and the most entries of it that are no note, fan-out directories and every
     * other entry counted together.
     */
    public static final int MAX_NOTES = 1_000_000;

    /** The start of the message of a notes tree above the limit. */
    static final String MORE_THAN = "notes tree: more than " + MAX_NOTES;

    /** The hex digits of an object id. */
    private static final int ID_LENGTH = Constants.OBJECT_ID_STRING_LENGTH;

    /** The input field of the notes reference. */
    private static final String NOTES_REF = "notesRef";

    /** The input field of the commit. */
    private static final String COMMIT = "commit";

    /** What a read of the notes names in the exception it converts. */
    static final String NOTES_TREE = "notes tree";

    /** The detail of a note larger than {@link JGitRepositoryOperations#READ_FILE_LIMIT_BYTES}. */
    static final String LARGER_THAN_LIMIT = "note: larger than the limit of 16 MiB";

    /** The reason of a detail that names an input field no object answers to. */
    private static final String NOT_FOUND_REASON = ": not found";

    private final ReferenceUpdater updater;

    /**
     * Creates the notes access.
     *
     * @param updater the updater that moves the notes reference by compare-and-swap; stateless, so one may serve
     *                several instances
     * @throws NullPointerException if {@code updater} is {@code null}
     */
    public GitNotes(ReferenceUpdater updater) {
        this.updater = Objects.requireNonNull(updater, "updater");
    }

    /**
     * Reads the note of a commit.
     * <p>
     * The notes reference is read exactly ({@link RepositoryReader#reference(Repository, String)}), a symbolic one
     * resolved to the commit
     * it points at, and the note map of that commit is searched for the commit.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the value is the note's content, a copy owned by the caller;</li>
     * <li>{@link GitOutcome#REFUSED_BY_POLICY}: {@code notesRef} is not below {@code refs/notes/} or no valid
     * reference name; the detail names the field only. Or the note is larger than the 16 MiB of
     * {@link JGitRepositoryOperations#READ_FILE_LIMIT_BYTES}, asked before its content is read (detail
     * {@code note: larger than the limit of 16 MiB});</li>
     * <li>{@link GitOutcome#NOT_FOUND}: {@code commitId} is no full commit id or no commit of the repository
     * (detail {@code commit: not a full commit id} or {@code commit: not found}), the notes reference does not exist
     * ({@code notesRef: not found}), or the commit has no note under it ({@code note: not found});</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure, a notes reference that points at no commit included; or a commit,
     * a notes commit or a notes tree JGit cannot parse, a tree that ends inside an entry and one too large to be read
     * in one piece included ({@code CorruptObjectException} of {@link RepositoryReader}, with the JGit exception as its
     * cause); the detail names the exception class.</li>
     * </ul>
     * The lookup reads the trees on the way to the one note only. A second entry for the same commit at another path is
     * therefore not seen here; {@link #notes}, which reads the whole tree, refuses such a tree.
     *
     * @param repository the repository
     * @param notesRef   the full name of the notes reference, e.g. {@code refs/notes/commits}
     * @param commitId   the full id of the commit whose note is read
     * @return the note's content, or the outcome that prevented reading it
     * @throws NullPointerException if an argument is {@code null}
     */
    public GitResult<byte[]> read(Repository repository, String notesRef, String commitId) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(notesRef, NOTES_REF);
        Objects.requireNonNull(commitId, COMMIT);
        if (!isNotesRef(notesRef)) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, NOTES_REF + ": not a valid notes reference");
        }
        if (!GitIdentity.isFullCommitId(commitId)) {
            return GitResult.of(GitOutcome.NOT_FOUND, COMMIT + ": not a full commit id");
        }
        try (ObjectReader reader = repository.newObjectReader();
             RevWalk walk = RepositoryReader.walk(reader)) {
            Optional<RevCommit> commit = JGitRepositoryOperations.parseCommit(walk, commitId);
            if (commit.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, COMMIT + NOT_FOUND_REASON);
            }
            @Nullable Ref ref = RepositoryReader.reference(repository, notesRef).orElse(null);
            @Nullable ObjectId notesCommit = ref == null ? null : ref.getObjectId();
            if (notesCommit == null) {
                return GitResult.of(GitOutcome.NOT_FOUND, NOTES_REF + NOT_FOUND_REASON);
            }
            RevCommit notes = RepositoryReader.parseCommit(walk, notesCommit);
            // JGit 8.0.0 NoteMap reads the root in read() and a fan-out directory in get()
            @Nullable ObjectId note = RepositoryReader.<@Nullable ObjectId>read(notes, NOTES_TREE,
                    () -> NoteMap.read(reader, notes).get(commit.get()));
            if (note == null) {
                return GitResult.of(GitOutcome.NOT_FOUND, "note: not found");
            }
            int limit = Math.toIntExact(JGitRepositoryOperations.READ_FILE_LIMIT_BYTES);
            return RepositoryReader.readBlob(reader, note, limit)
                    .map(GitResult::ok)
                    .orElseGet(() -> GitResult.of(GitOutcome.REFUSED_BY_POLICY, LARGER_THAN_LIMIT));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * Writes the note of a commit, replacing a note the commit already has under the notes reference, and moves the
     * notes reference to the new notes commit by compare-and-swap.
     * <p>
     * The note is copied on entry, so a later change of the caller's array changes nothing written. Every attempt
     * reads the notes tree of the reference's current commit ({@code NoteMap.readTree}; an empty map,
     * {@code NoteMap.newEmptyMap()}, for a reference that does not exist yet), inserts the note as a blob, sets it for
     * the commit and writes the map as the tree of the next notes commit. The size of the note is not checked: one
     * above 16 MiB is written, and {@link #read} refuses it.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the note was written; the value is the full id of the new notes commit, which the
     * notes reference now points at;</li>
     * <li>{@link GitOutcome#REFUSED_BY_POLICY}: {@code notesRef} is not below {@code refs/notes/} or no valid
     * reference name; the detail names the field only. Nothing is read or written;</li>
     * <li>{@link GitOutcome#NOT_FOUND}: {@code commitId} is no full commit id or no commit of the repository; the
     * detail names the field. Nothing is written;</li>
     * <li>{@link GitOutcome#CONFLICT}: every attempt lost its race against another writer of the notes reference;
     * the reference is left as the other writers left it;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O or a signing failure, a notes tree JGit cannot parse, one that ends inside
     * an entry, one too large to be read in one piece, one that holds two notes of one object and one whose rewrite
     * would lose a note included ({@code CorruptObjectException}), or an invalid {@code gpg.format} when the notes
     * commit is signed; the detail names the exception class. A notes tree that would be above the limit of the notes
     * with this note ({@link #MAX_NOTES}) is such a failure too ({@link TreeTooLargeException}): the tree is measured
     * before the notes commit is written, and the reference is left as it was;</li>
     * <li>{@link GitOutcome#REJECTED}: the notes reference does not exist and its name conflicts with an existing
     * reference, e.g. {@code refs/notes/a/b} while {@code refs/notes/a} exists (detail {@code refName: name conflict},
     * decided before the note is set, never retried as a lost race), the notes reference points at no commit, or the
     * reference update ended in any other result; the detail names it.</li>
     * </ul>
     *
     * @param repository the repository
     * @param notesRef   the full name of the notes reference, e.g. {@code refs/notes/commits}
     * @param commitId   the full id of the commit the note is attached to
     * @param note       the content of the note
     * @param metadata   author, committer, message and signing of the notes commit
     * @param attempts   the total number of tries of the compare-and-swap, at least 1
     * @return the full id of the new notes commit, or the outcome that prevented it
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if {@code attempts} is less than 1
     */
    public GitResult<String> write(Repository repository, String notesRef, String commitId, byte[] note,
            GitCommitMetadata metadata, int attempts) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(notesRef, NOTES_REF);
        Objects.requireNonNull(commitId, COMMIT);
        byte[] content = Objects.requireNonNull(note, "note").clone();
        Objects.requireNonNull(metadata, "metadata");
        if (attempts < 1) {
            throw new IllegalArgumentException("attempts must be at least 1, was " + attempts);
        }
        if (!isNotesRef(notesRef)) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, NOTES_REF + ": not a valid notes reference");
        }
        if (!GitIdentity.isFullCommitId(commitId)) {
            return GitResult.of(GitOutcome.NOT_FOUND, COMMIT + ": not a full commit id");
        }
        RevCommit commit;
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            Optional<RevCommit> parsed = JGitRepositoryOperations.parseCommit(walk, commitId);
            if (parsed.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, COMMIT + NOT_FOUND_REASON);
            }
            commit = parsed.get();
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
        return updater.compareAndSwapTree(repository, notesRef, metadata, (reader, inserter, notesTree) -> {
            ObjectId blob = inserter.insert(Constants.OBJ_BLOB, content);
            SortedMap<ObjectId, ObjectId> expected = notesTree == null ? new TreeMap<>()
                    : notes(reader, notesTree, notesTree);
            expected.put(commit.copy(), blob);
            ObjectId written = RepositoryReader.read(notesTree == null ? commit : notesTree, NOTES_TREE, () -> {
                NoteMap notes = notesTree == null ? NoteMap.newEmptyMap() : NoteMap.readTree(reader, notesTree);
                notes.set(commit, blob);
                return notes.writeTree(inserter);
            });
            // read before the commit is written, so the reference never moves to a tree notes() refuses
            try (ObjectReader ofInserter = inserter.newReader()) {
                if (!notes(ofInserter, written, written).equals(expected)) {
                    // JGit 8.0.0 NoteParser keeps one of two fan-out directories whose names differ in case only
                    throw new CorruptObjectException(notesTree == null ? written : notesTree,
                            NOTES_TREE + ": a note would be lost");
                }
            }
            return written;
        }, attempts);
    }

    /**
     * Reads the notes of a notes commit: every blob of its tree whose path, without the fan-out directories of two hex
     * digits each, is a full object id is the note on that object.
     * <p>
     * The tree is walked by its form. A directory is entered only when its name is two hex digits and every directory
     * above it is such a one, while the path leaves room for the rest of an id; no other directory can hold a note, so
     * none is read. Every entry the walk meets counts, a note as a note and every other entry, an entered directory
     * included, as one that is none, and the walk ends with a {@link TreeTooLargeException} above {@value #MAX_NOTES}
     * of either. A tree may name one subtree under many names, on every level again: such a tree is refused after at
     * most {@value #MAX_NOTES} trees were read, one for each entered directory, and the root.
     * <p>
     * JGit 8.0.0 {@code NoteMap} is not iterated: its iterator ({@code NoteMap.iterator}, {@code FanoutBucket}) wraps
     * an {@link IOException} of a lazily loaded fan-out bucket in a raw {@link RuntimeException} and knows no limit.
     * A notes tree may come from a remote and be malformed; JGit 8.0.0 {@code CanonicalTreeParser} reads a tree that
     * ends inside an entry past its end, which {@link RepositoryReader#read} converts. A tree with a second note for
     * one object, at another path or under its hex digits in the other case, is malformed as well. Nothing tells which
     * of the two counts.
     *
     * @param reader      the caller's reader
     * @param notesCommit the parsed notes commit
     * @return the id of the note's blob by the annotated object, in the order of the object ids; a caller's own copy.
     *         The map is ordered and no hash map: the ids of a notes tree are chosen by whoever wrote it, and JGit
     *         8.0.0 {@code AnyObjectId.hashCode()} reads four bytes of an id, so ids that agree in those would make
     *         a hash map of them slow
     * @throws TreeTooLargeException                          if the tree holds more than {@value #MAX_NOTES} notes or
     *                                                        more than as many entries that are no note
     * @throws org.eclipse.jgit.errors.CorruptObjectException if JGit cannot parse a tree of the notes, with the JGit
     *                                                        exception as its cause, or the tree holds two notes of
     *                                                        one object; named by the notes commit
     * @throws IOException                                    if a tree is missing or cannot be read
     * @throws NullPointerException                           if an argument is {@code null}
     */
    public static SortedMap<ObjectId, ObjectId> notes(ObjectReader reader, RevCommit notesCommit)
            throws IOException {
        Objects.requireNonNull(reader, "reader");
        Objects.requireNonNull(notesCommit, "notesCommit");
        return notes(reader, notesCommit, notesCommit.getTree());
    }

    /**
     * Reads a notes tree within the limit.
     *
     * @param named the object a malformed tree is named by: its commit, or the tree when it belongs to no commit yet
     */
    private static SortedMap<ObjectId, ObjectId> notes(ObjectReader reader, AnyObjectId named, ObjectId tree)
            throws IOException {
        SortedMap<ObjectId, ObjectId> notes = new TreeMap<>();
        Counted counted = new Counted();
        RepositoryReader.read(named, NOTES_TREE, () -> {
            walkLevel(reader, tree, "", counted, notes::put);
            return counted;
        });
        if (counted.notes() != notes.size()) {
            throw twoNotesOfOneObject(named);
        }
        return notes;
    }

    /** The failure of a notes tree that names one object by two paths. */
    static CorruptObjectException twoNotesOfOneObject(AnyObjectId named) {
        return new CorruptObjectException(named, NOTES_TREE + ": two notes of one object");
    }

    /** Walks the entries of one tree of the notes: the root, or a fan-out directory below fan-out directories. */
    static void walkLevel(ObjectReader reader, ObjectId tree, String prefix, Counted counted,
            BiConsumer<ObjectId, ObjectId> note) throws IOException {
        for (var entry = new CanonicalTreeParser(null, reader, tree); !entry.eof(); entry.next(1)) {
            walkEntry(reader, entry, prefix, counted, note);
        }
    }

    /** Takes one entry of a tree of the notes: counts it, hands on a note, and walks a fan-out directory. */
    static void walkEntry(ObjectReader reader, CanonicalTreeParser entry, String prefix, Counted counted,
            BiConsumer<ObjectId, ObjectId> note) throws IOException {
        // a name is read as text only once its bytes are hex digits, so of ASCII, whatever the charset
        if (entry.getNameLength() == ID_LENGTH - prefix.length() && isBlob(entry) && isHexName(entry)) {
            counted.note();
            note.accept(ObjectId.fromString(prefix + entry.getEntryPathString()), entry.getEntryObjectId());
        } else {
            counted.other();
            if (isEntered(entry, prefix)) {
                walkLevel(reader, entry.getEntryObjectId(), prefix + entry.getEntryPathString(), counted, note);
            }
        }
    }

    /** Whether a walk enters an entry: a fan-out directory whose path leaves room for the rest of an id. */
    static boolean isEntered(CanonicalTreeParser entry, String prefix) {
        return ID_LENGTH - prefix.length() > 2 && isFanOut(entry);
    }

    /** Whether an entry holds content, as a note does: a file, an executable one or a symbolic link. */
    private static boolean isBlob(CanonicalTreeParser entry) {
        return FileMode.fromBits(entry.getEntryRawMode()).getObjectType() == Constants.OBJ_BLOB;
    }

    /** Whether an entry is a directory whose name is two hex digits, in either case. */
    private static boolean isFanOut(CanonicalTreeParser entry) {
        return entry.getNameLength() == 2 && FileMode.TREE.equals(entry.getEntryRawMode()) && isHexName(entry);
    }

    /** Whether every byte of the name of an entry is one of the hex digits {@code 0-9}, {@code a-f} and {@code A-F}. */
    private static boolean isHexName(CanonicalTreeParser entry) {
        // JGit 8.0.0 AbstractTreeIterator: the name is the last getNameLength() bytes of the path buffer in use
        byte[] path = entry.getEntryPathBuffer();
        int end = entry.getEntryPathLength();
        for (int at = end - entry.getNameLength(); at < end; at++) {
            if (path[at] < 0 || Character.digit(path[at], 16) < 0) {
                return false;
            }
        }
        return true;
    }

    /** The entries a walk of a notes tree met so far. */
    static final class Counted {

        private int notes;
        private int others;

        /** The number of notes, one per path. */
        int notes() {
            return notes;
        }

        /**
         * The entries of a tree that differs from the counted one.
         *
         * @param less the entries of the counted tree the other one lacks
         * @param more the entries of the other tree the counted one lacks
         * @return the entries of the other tree
         * @throws TreeTooLargeException if they are above the limit
         */
        Counted changed(Counted less, Counted more) throws TreeTooLargeException {
            Counted changed = new Counted();
            changed.notes = notes - less.notes + more.notes;
            changed.others = others - less.others + more.others;
            changed.check();
            return changed;
        }

        private void check() throws TreeTooLargeException {
            if (notes > MAX_NOTES) {
                throw new TreeTooLargeException(MORE_THAN + " notes");
            }
            if (others > MAX_NOTES) {
                throw new TreeTooLargeException(MORE_THAN + " entries that are no note");
            }
        }

        void note() throws TreeTooLargeException {
            notes++;
            check();
        }

        void other() throws TreeTooLargeException {
            others++;
            check();
        }
    }

    /** Whether the name is a valid reference name below {@code refs/notes/}. */
    private static boolean isNotesRef(String notesRef) {
        return notesRef.startsWith(Constants.R_NOTES) && notesRef.length() > Constants.R_NOTES.length()
                && Repository.isValidRefName(notesRef);
    }
}
