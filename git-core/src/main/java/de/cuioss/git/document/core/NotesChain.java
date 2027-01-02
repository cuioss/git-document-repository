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
import java.util.SortedMap;
import java.util.TreeMap;


import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.jspecify.annotations.Nullable;

/**
 * Reads the notes commits of a chain one after the other, each by what its tree changed against the one before
 * (GDR-CORE-10; checked against JGit 8.0.0).
 * <p>
 * {@link GitNotes#notes} reads every tree of a notes commit, so reading a whole chain with it costs the square of its
 * length. {@link #advance} compares the tree of a commit with the tree of the commit before, entry by entry, and reads
 * only the fan-out directories that differ: a directory with the same object id at the same path holds the notes it
 * held before. The result is that of a comparison of {@link GitNotes#notes} of both commits. A note that a rearranged
 * fan-out moved to another path is told by its annotated object and its blob, so it counts as unchanged.
 * <p>
 * A notes tree of another writer can name one object at several paths, as with the hex digits in both cases; the last
 * of them in the order of the walk counts ({@link GitNotes#notes}). Which one that is cannot be told from the
 * difference, so a commit is read in full while its tree, or the one before it, holds such a pair.
 * <p>
 * The limit of a notes tree ({@link GitNotes#MAX_NOTES}) is applied to every commit, as {@link GitNotes#notes} applies
 * it, and a malformed tree is refused the same way. The chain holds the ids of the notes of the commit it stands at
 * and never the content of a note. An instance belongs to one thread.
 *
 * @since 0.1
 */
public final class NotesChain {

    private final ObjectReader reader;

    /** The notes of the commit the chain stands at, by annotated object. */
    private SortedMap<ObjectId, ObjectId> notes = new TreeMap<>();

    /** The entries of the tree of that commit. */
    private GitNotes.Counted counted = new GitNotes.Counted();

    /** The tree of that commit; {@code null} before the first one. */
    private @Nullable ObjectId tree;

    /**
     * Creates a chain that stands before its first notes commit, where no object has a note.
     *
     * @param reader the caller's reader, which the chain reads through and never closes
     * @throws NullPointerException if {@code reader} is {@code null}
     */
    public NotesChain(ObjectReader reader) {
        this.reader = Objects.requireNonNull(reader, "reader");
    }

    /**
     * Moves to the next notes commit and returns the notes it added or changed: those whose annotated object had no
     * note at the commit before, or one with another blob. A commit that only removes notes, or moves them to another
     * path, returns none. An advance that throws leaves the chain at the commit before.
     *
     * @param notesCommit the parsed notes commit; any commit, a descendant of the one before or not
     * @return the id of the note's blob by the annotated object, in the order of the object ids; a caller's own copy
     * @throws TreeTooLargeException                          if the tree holds more than {@link GitNotes#MAX_NOTES}
     *                                                        notes or more than as many entries that are no note
     * @throws org.eclipse.jgit.errors.CorruptObjectException if JGit cannot parse a tree of the notes, named by the
     *                                                        notes commit, with the JGit exception as its cause
     * @throws IOException                                    if a tree is missing or cannot be read
     * @throws NullPointerException                           if {@code notesCommit} is {@code null}
     */
    public SortedMap<ObjectId, ObjectId> advance(RevCommit notesCommit) throws IOException {
        Objects.requireNonNull(notesCommit, "notesCommit");
        ObjectId next = notesCommit.getTree().copy();
        @Nullable ObjectId before = tree;
        if (next.equals(before)) {
            return new TreeMap<>();
        }
        Difference difference = new Difference();
        boolean known = counted.notes() == notes.size();
        if (known) {
            RepositoryReader.read(notesCommit, "notes tree", () -> {
                if (before == null) {
                    GitNotes.walkLevel(reader, next, "", difference.more, difference.added::put);
                } else {
                    compare(before, next, "", difference);
                }
                return difference;
            });
        }
        SortedMap<ObjectId, ObjectId> changed = known && difference.isUnambiguous(notes)
                ? apply(difference) : readInFull(notesCommit, next);
        tree = next;
        return changed;
    }

    /**
     * Returns the note of an object at the notes commit the chain stands at.
     *
     * @param annotated the annotated object
     * @return the id of the note's blob; {@code null} for an object without a note
     * @throws NullPointerException if {@code annotated} is {@code null}
     */
    public @Nullable ObjectId note(ObjectId annotated) {
        return notes.get(Objects.requireNonNull(annotated, "annotated"));
    }

    /** Takes the difference of the next tree over, in which every object is named by one path. */
    private SortedMap<ObjectId, ObjectId> apply(Difference difference) throws TreeTooLargeException {
        counted = counted.changed(difference.less, difference.more);
        SortedMap<ObjectId, ObjectId> changed = changes(difference.added);
        difference.removed.keySet().forEach(notes::remove);
        notes.putAll(difference.added);
        return changed;
    }

    /** Reads every note of the next tree. */
    private SortedMap<ObjectId, ObjectId> readInFull(RevCommit notesCommit, ObjectId next) throws IOException {
        SortedMap<ObjectId, ObjectId> read = new TreeMap<>();
        GitNotes.Counted entries = new GitNotes.Counted();
        RepositoryReader.read(notesCommit, "notes tree", () -> {
            GitNotes.walkLevel(reader, next, "", entries, read::put);
            return entries;
        });
        SortedMap<ObjectId, ObjectId> changed = changes(read);
        notes = read;
        counted = entries;
        return changed;
    }

    /** The notes among those of the next tree that the current one lacks or holds with another blob. */
    private SortedMap<ObjectId, ObjectId> changes(SortedMap<ObjectId, ObjectId> read) {
        SortedMap<ObjectId, ObjectId> changed = new TreeMap<>(read);
        changed.entrySet().removeIf(note -> note.getValue().equals(notes.get(note.getKey())));
        return changed;
    }

    /**
     * Compares two trees at the same path. Both are read side by side in the order of their entries (JGit 8.0.0
     * {@code AbstractTreeIterator.pathCompare}); every entry is met once, so entries of a malformed tree that are out
     * of order count as removed and as added again, which changes no result.
     */
    private void compare(ObjectId before, ObjectId after, String prefix, Difference difference) throws IOException {
        var old = new CanonicalTreeParser(null, reader, before);
        var now = new CanonicalTreeParser(null, reader, after);
        while (!old.eof() || !now.eof()) {
            int order = order(old, now);
            if (order == 0) {
                compareEntry(old, now, prefix, difference);
            } else if (order < 0) {
                removed(old, prefix, difference);
            } else {
                added(now, prefix, difference);
            }
            if (order <= 0) {
                old.next(1);
            }
            if (order >= 0) {
                now.next(1);
            }
        }
    }

    /** Which of two entries comes first; one behind the end of its tree comes last. */
    private static int order(CanonicalTreeParser old, CanonicalTreeParser now) {
        if (old.eof()) {
            return 1;
        }
        return now.eof() ? -1 : old.pathCompare(now);
    }

    /**
     * Compares two entries at the same place of the order. They have one name only when their names are of one length:
     * JGit 8.0.0 {@code Paths.compare} reads the end of the name of a directory as a slash, so {@code ab} and the
     * malformed {@code ab/x} are equal to it.
     */
    private void compareEntry(CanonicalTreeParser old, CanonicalTreeParser now, String prefix, Difference difference)
            throws IOException {
        boolean sameName = old.getNameLength() == now.getNameLength();
        if (sameName && old.getEntryRawMode() == now.getEntryRawMode() && old.idEqual(now)) {
            return;
        }
        if (sameName && GitNotes.isEntered(old, prefix) && GitNotes.isEntered(now, prefix)) {
            compare(old.getEntryObjectId(), now.getEntryObjectId(), prefix + now.getEntryPathString(), difference);
        } else {
            removed(old, prefix, difference);
            added(now, prefix, difference);
        }
    }

    private void removed(CanonicalTreeParser entry, String prefix, Difference difference) throws IOException {
        GitNotes.walkEntry(reader, entry, prefix, difference.less, difference.removed::put);
    }

    private void added(CanonicalTreeParser entry, String prefix, Difference difference) throws IOException {
        GitNotes.walkEntry(reader, entry, prefix, difference.more, difference.added::put);
    }

    /** What one tree of the notes lacks and holds against another, by path. */
    private static final class Difference {

        private final SortedMap<ObjectId, ObjectId> removed = new TreeMap<>();
        private final SortedMap<ObjectId, ObjectId> added = new TreeMap<>();
        private final GitNotes.Counted less = new GitNotes.Counted();
        private final GitNotes.Counted more = new GitNotes.Counted();

        /** Whether the next tree names every object by one path, given that the current one, with these notes, does. */
        boolean isUnambiguous(SortedMap<ObjectId, ObjectId> notes) {
            return more.notes() == added.size()
                    && added.keySet().stream().allMatch(subject -> removed.containsKey(subject)
                    || !notes.containsKey(subject));
        }
    }
}
