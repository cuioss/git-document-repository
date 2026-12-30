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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import org.jspecify.annotations.Nullable;

/**
 * The optional per-attempt step of an explicit save (GDR-STORE-3): a caller-supplied function that adds edits to, or
 * refuses, every attempt of the save.
 * <p>
 * The store calls the step on every attempt of a save, the first and each re-application onto a new tip, after the
 * conflict check and before the save commit is written. The step sees the attempt through a read-only
 * {@link Attempt}: the tip the attempt commits on and the tree the draft's changes produce on it. It returns
 * {@link Edits}, which are written into the same single save commit, or a {@link Refusal}, which ends the save with
 * the outcome it carries, {@link StoreOutcome#REFUSED} by default, and a fixed detail naming the target only: nothing
 * is pushed, and the draft and the target branch on the remote stay unchanged;
 * the fetch of the attempt, which ran before the step, may have moved the local mirror of the target. An
 * {@link java.io.UncheckedIOException}, thrown by the store's own {@link Attempt} view when a blob of the attempt cannot
 * be read or by the step for an I/O failure of its own, ends the save with the passed-on
 * {@link de.cuioss.git.document.core.GitOutcome#FAILED}, whose detail names the target and the class of the exception
 * ({@link Class#getName()}) only, and is not retried. Every other exception of the step, a {@code null} returned
 * included, is not caught: it propagates unchanged to the caller of {@link StoreWriter#save}, with nothing pushed, the
 * draft and the target branch on the remote unchanged and the locks of the save released (GDR-STORE-3). A draft
 * without changes writes no commit, so its save calls no step, except a draft a former save applied as a whole
 * and could not settle, for which the step runs over the tip alone. A step is still called for a save that then writes no
 * commit because the draft's changes and the step's edits together leave the tip of the target branch as it is.
 * <p>
 * The step runs under the locks of the save: the shared side of the clone's maintenance lock, the lock of the draft and
 * the transport lock. Every other save, finalize and fetch of the clone waits while it runs, so a step is expected to
 * return within milliseconds, reading the view only and calling no remote service. It must not call the writer it
 * belongs to: {@link StoreWriter#save}, {@link StoreWriter#finalizeVersion}, {@link StoreWriter#fetch()} and
 * {@link StoreWriter#fetchFor} from a step are {@link StoreOutcome#REFUSED} before anything is read or written, since
 * such a call would end under the transport lock of the save and wait there for the lock of an index or of a
 * subscription, whose holder may wait for the transport lock. {@link StoreWriter#expireDrafts} is refused as well: it
 * would need the exclusive side of the maintenance lock the step's thread already holds shared.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface SaveStep {

    /**
     * Decides about one attempt of a save.
     *
     * @param attempt the read-only view of the attempt, valid only during this call
     * @return {@link Edits} to add to the save commit, possibly none, or a {@link Refusal}; never {@code null}
     */
    Outcome apply(Attempt attempt);

    /**
     * The read-only view of one attempt of a save (GDR-STORE-3): the tip the attempt commits on and the tree the
     * draft's changes produce on that tip.
     * <p>
     * The view is the tip's tree overlaid with the draft's edits; it writes no object and gives the step no repository
     * and no credential. Every path is repository-relative, its segments separated by {@code /}, without a leading or
     * trailing {@code /}. Contents are copies: changing a returned array changes nothing the save writes.
     * <p>
     * A step that parses the files of a directory on every attempt reuses what it parsed by the blob ids of
     * {@link #tipBlobIds(String)} and {@link #blobIds(String)}: a file whose id it has seen needs no read, so a
     * re-application onto a new tip reads only the files that changed. The ids are read from the trees, never from a
     * blob. A read failure of the store's view is an {@link java.io.UncheckedIOException}.
     *
     * @since 0.1
     */
    interface Attempt {

        /**
         * The full id of the tip the attempt commits on, the only parent of the save commit.
         *
         * @return the full commit id, or {@code null} when the save commit is a root commit
         */
        @Nullable
        String tip();

        /**
         * The content of a file on the tip.
         *
         * @param path the repository-relative path
         * @return the content, or empty when the tip is absent or holds no file at the path
         * @throws NullPointerException if {@code path} is {@code null}
         */
        Optional<byte[]> tipContent(String path);

        /**
         * The content of a file in the tree the draft's changes produce on the tip.
         *
         * @param path the repository-relative path
         * @return the content, or empty when the produced tree holds no file at the path
         * @throws NullPointerException if {@code path} is {@code null}
         */
        Optional<byte[]> content(String path);

        /**
         * The mode of a file in the tree the draft's changes produce on the tip: the mode the draft or the tip holds
         * the path in, so the step sees an executable file or a symbolic link as the save writes it. The modes are
         * those of {@link GitTreeEdit.Mode}: a regular file, an executable file and a symbolic link. A gitlink of the tip,
         * the entry of a submodule, names a commit of another repository and is no file, so it has no mode here; a
         * directory has none either.
         *
         * @param path the repository-relative path
         * @return the mode, or empty when the produced tree holds no file at the path, also for a directory and a
         *         gitlink
         * @throws NullPointerException if {@code path} is {@code null}
         */
        Optional<GitTreeEdit.Mode> mode(String path);

        /**
         * The paths of every file below a directory of the tree the draft's changes produce on the tip, at any depth.
         *
         * @param directory the repository-relative directory; the empty string for the whole tree
         * @return the file paths, sorted and distinct, possibly none
         * @throws NullPointerException if {@code directory} is {@code null}
         */
        List<String> paths(String directory);

        /**
         * The blob ids of every file below a directory of the tip, at any depth: the ids the tip holds, so a step can
         * reuse what it parsed of a file whose id is unchanged and read only the others. A regular file, an executable
         * file and a symbolic link count; a gitlink, which names a commit of another repository and is no file, is not
         * listed. No blob is read.
         *
         * @param directory the repository-relative directory; the empty string for the whole tree
         * @return the full lowercase hexadecimal blob id by repository-relative path, in path order, possibly none;
         *         empty when the tip is absent
         * @throws NullPointerException          if {@code directory} is {@code null}
         * @throws java.io.UncheckedIOException if the store's view cannot read a tree of the tip
         */
        Map<String, String> tipBlobIds(String directory);

        /**
         * The blob ids of every file below a directory of the tree the draft's changes produce on the tip, at any
         * depth: the id the tip holds for a file the draft left as it is, and the id of the content the draft puts for
         * every other, computed without writing an object. A step compares them with {@link #tipBlobIds(String)} to
         * find the files the attempt changes. A regular file, an executable file and a symbolic link count; a gitlink
         * of the tip is not listed. No blob is read. The keys are those of {@link #paths(String)} for the same
         * directory, a gitlink of the tip excepted.
         *
         * @param directory the repository-relative directory; the empty string for the whole tree
         * @return the full lowercase hexadecimal blob id by repository-relative path, in path order, possibly none
         * @throws NullPointerException          if {@code directory} is {@code null}
         * @throws java.io.UncheckedIOException if the store's view cannot read a tree of the tip
         */
        Map<String, String> blobIds(String directory);

        /**
         * The mode of every file below a directory of the tip, at any depth, by one walk of its trees: the files of
         * {@link #tipBlobIds(String)} for the same directory with the modes the tip holds them in, so a step that reads
         * only regular or executable files, as a reader of a tree that skips symbolic links does, can leave out a
         * symbolic link without asking {@link #mode(String)} for every path. A gitlink is not listed. No blob is read.
         *
         * @param directory the repository-relative directory; the empty string for the whole tree
         * @return the mode by repository-relative path, in path order, possibly none; empty when the tip is absent
         * @throws NullPointerException          if {@code directory} is {@code null}
         * @throws java.io.UncheckedIOException if the store's view cannot read a tree of the tip
         */
        Map<String, GitTreeEdit.Mode> tipModes(String directory);

        /**
         * The mode of every file below a directory of the tree the draft's changes produce on the tip, at any depth:
         * the mode the tip holds a file in that the draft left as it is, and the mode of the draft's put for every
         * other, each as {@link #mode(String)} answers it. The keys are those of {@link #blobIds(String)} for the same
         * directory. No blob is read.
         *
         * @param directory the repository-relative directory; the empty string for the whole tree
         * @return the mode by repository-relative path, in path order, possibly none
         * @throws NullPointerException          if {@code directory} is {@code null}
         * @throws java.io.UncheckedIOException if the store's view cannot read a tree of the tip
         */
        Map<String, GitTreeEdit.Mode> modes(String directory);

        /**
         * The paths below a directory that the draft's changes delete, at any depth, whether the tip holds a file
         * there or not. {@link #paths(String)} does not tell a deleted file from one that never was, and a step that
         * writes the files of a directory to another place needs the difference: a file deleted here is deleted there.
         *
         * @param directory the repository-relative directory; the empty string for the whole tree
         * @return the deleted paths, sorted and distinct, possibly none
         * @throws NullPointerException if {@code directory} is {@code null}
         */
        default List<String> deleted(String directory) {
            Objects.requireNonNull(directory, "directory");
            return List.of();
        }

        /**
         * The former save of the draft that the target branch holds although the save could not settle the draft: the
         * remote took its push and the answer was lost, so the caller got
         * {@link de.cuioss.git.document.core.GitOutcome#UNREACHABLE} or
         * {@link de.cuioss.git.document.core.GitOutcome#FAILED} and calls again, or the push was answered and the
         * draft could not be deleted. With it a step tells such a repeat from the first save of a draft: what the
         * former save wrote, a number it allocated for example, is on the tip already and is not made a second time.
         * The store reads it from what it recorded in the clone before that push and from the fetched target branch,
         * never from a time or from equal content: a commit of another draft or of another person is never answered. A
         * repeat through another clone, or after the clone was made anew, has no record and learns nothing.
         *
         * @return the save commit and the paths it wrote; empty for the first save of a draft, for a draft whose
         *         former save was settled or published nothing, and for a save from the step alone
         */
        default Optional<FormerSave> formerSave() {
            return Optional.empty();
        }
    }

    /**
     * A former save of a draft that the target branch holds and that did not settle the draft
     * ({@link Attempt#formerSave()}).
     *
     * @param commitId the full id of the save commit, a commit in the history of the tip of the attempt
     * @param paths    the repository-relative paths the save commit changed against its parent, added, changed and
     *                 deleted ones, sorted
     * @since 0.1
     */
    record FormerSave(String commitId, List<String> paths) {

        /**
         * Copies the paths.
         *
         * @param commitId the full id of the save commit
         * @param paths    the paths the save commit changed
         * @throws NullPointerException if {@code commitId}, {@code paths} or one of the paths is {@code null}
         */
        public FormerSave {
            Objects.requireNonNull(commitId, "commitId");
            paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
        }
    }

    /**
     * The decision of a step about one attempt.
     *
     * @since 0.1
     */
    sealed interface Outcome permits Edits, Refusal {
    }

    /**
     * Edits to add to the save commit of the attempt. They are applied after the draft's edits; an edit on a path the
     * draft also changed replaces the draft's edit of that path.
     * <p>
     * The binaries put uploads of the writer ({@link Binaries#upload}) at paths, each as a regular file referencing
     * the uploaded blob by its id; they are applied with the edits, and like an edit a binary replaces the draft's edit
     * of its path. A path both an edit and a binary name, a {@link GitTreeEdit.PutBlob} among the edits, a handle of
     * another writer and one whose upload a draft or save already consumed end the save as
     * {@link StoreOutcome#MALFORMED} with a fixed detail naming the field, nothing pushed. The upload references of the binaries are deleted once the save is pushed.
     * <p>
     * The moves put a file the produced tree of the attempt holds at another path and delete it at its own: the file
     * keeps its mode, and the store references its blob by id, so a move reads no content and holds no file in memory
     * (GDR-STORE-27). A step moves the files of a document whose directory it renames, as the first save of a numbered
     * entry does. A destination at which the produced tree already holds a file is replaced, as by a put. A move
     * whose source the produced tree holds no file at ends the save as
     * {@link StoreOutcome#MALFORMED} with the detail {@code moves: no file to move}; a path that a move names and that
     * an edit, a binary or another move names as well, as source or as destination, ends it as
     * {@link StoreOutcome#MALFORMED} with the detail {@code moves: a path is named twice}; nothing is pushed.
     *
     * @param edits    the edits, possibly none
     * @param binaries the upload per path, possibly none
     * @param moves    the destination path per source path, possibly none, in the order given
     * @since 0.1
     */
    record Edits(List<GitTreeEdit> edits, Map<String, BinaryRef> binaries, Map<String, String> moves)
            implements Outcome {

        /**
         * Copies the edits, the binaries and the moves.
         *
         * @param edits    the edits
         * @param binaries the upload per path
         * @param moves    the destination path per source path
         * @throws NullPointerException if {@code edits}, {@code binaries}, {@code moves} or one of their elements, keys
         *                              or values is {@code null}
         */
        public Edits {
            edits = List.copyOf(Objects.requireNonNull(edits, "edits"));
            binaries = Map.copyOf(Objects.requireNonNull(binaries, "binaries"));
            Map<String, String> copied = new LinkedHashMap<>();
            Objects.requireNonNull(moves, "moves").forEach((from, to) -> copied.put(
                    Objects.requireNonNull(from, "moves: source"), Objects.requireNonNull(to, "moves: destination")));
            moves = Collections.unmodifiableMap(copied);
        }

        /**
         * Edits and binaries without moves.
         *
         * @param edits    the edits, possibly none
         * @param binaries the upload per path, possibly none
         * @throws NullPointerException if {@code edits}, {@code binaries} or one of their elements, keys or values is
         *                              {@code null}
         */
        public Edits(List<GitTreeEdit> edits, Map<String, BinaryRef> binaries) {
            this(edits, binaries, Map.of());
        }

        /**
         * Edits without binaries and moves.
         *
         * @param edits the edits, possibly none
         * @throws NullPointerException if {@code edits} or one of its elements is {@code null}
         */
        public Edits(List<GitTreeEdit> edits) {
            this(edits, Map.of(), Map.of());
        }
    }

    /**
     * The refusal of the attempt: the save ends with the outcome the refusal carries, {@link StoreOutcome#REFUSED} by
     * default, and a fixed detail naming the target only. Nothing is pushed, and the draft and the target branch on the
     * remote stay unchanged. A refusal carries no text of the caller, only an outcome of the closed list, so nothing
     * GDR-NFR-3 forbids can reach a detail or a log.
     *
     * @param outcome the outcome the save ends with: {@link StoreOutcome#REFUSED}, {@link StoreOutcome#UNAVAILABLE} or
     *        {@link StoreOutcome#MALFORMED}, the constants a save may report (GDR-STORE-3)
     * @since 0.1
     */
    record Refusal(StoreOutcome outcome) implements Outcome {

        /**
         * Checks the outcome.
         *
         * @param outcome the outcome the save ends with
         * @throws NullPointerException if {@code outcome} is {@code null}
         * @throws IllegalArgumentException if {@code outcome} is none of {@link StoreOutcome#REFUSED},
         *         {@link StoreOutcome#UNAVAILABLE} and {@link StoreOutcome#MALFORMED}
         */
        public Refusal {
            Objects.requireNonNull(outcome, "outcome");
            if (outcome != StoreOutcome.REFUSED && outcome != StoreOutcome.UNAVAILABLE
                    && outcome != StoreOutcome.MALFORMED) {
                throw new IllegalArgumentException("A save does not report " + outcome + " for a refusal");
            }
        }

        /**
         * The default refusal: the save ends with {@link StoreOutcome#REFUSED}.
         */
        public Refusal() {
            this(StoreOutcome.REFUSED);
        }
    }
}
