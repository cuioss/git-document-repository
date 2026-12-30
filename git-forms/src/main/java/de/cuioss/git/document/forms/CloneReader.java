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
package de.cuioss.git.document.forms;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;


import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.PathChange;
import de.cuioss.git.document.store.AppliedDrafts;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.VersionTags;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.jspecify.annotations.Nullable;

/**
 * The read side of the bare clone of a writer for {@link DocumentTransitions} (GDR-FORMS-5): whether a reference
 * exists and the commit it points at, a file of that commit, also with its mode, or of a commit given by its id, the
 * versions of a document and its highest version, whether a commit is in the history of another, the
 * file the draft started from, and a saved commit read as the attempt of a save, whose
 * {@link SaveStep.Attempt#mode(String)} reports the mode of a regular, executable or symbolic-link file and no mode for
 * a directory or a gitlink, as the view of the store does. It only reads the clone; an I/O failure, and a file larger
 * than {@link OutputCheck#MAX_FILE_BYTES}, is a {@link ReadFailure}. So is a fetched commit or tree that JGit cannot
 * parse: every read of a commit, a commit walk, a tree, a path or a blob goes through {@link RepositoryReader} of
 * {@code git-core}, which converts JGit's unchecked parse failure into a
 * {@link org.eclipse.jgit.errors.CorruptObjectException} with that failure as its cause, an {@link IOException} the
 * reader turns into a {@link ReadFailure} like any other. A reader serves the thread of one transition.
 */
final class CloneReader {

    /** The reader of the changes between two commits, stateless. */
    private static final RepositoryReader READER = new RepositoryReader();

    private final Repository repository;

    /** How many times this reader read a commit: once per commit a walk reached and per commit read by its id. */
    private long commitsRead;

    /** How many times this reader listed the files of a directory of a commit. */
    private long directoriesListed;

    /**
     * Creates the reader of a clone.
     *
     * @param repository the bare clone of the writer
     * @throws NullPointerException if {@code repository} is {@code null}
     */
    CloneReader(Repository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    /**
     * How many times this reader read a commit so far: once for every commit a walk of a history reached, and once
     * for every commit read by its id for its trailers, its parents or its place in the history of another. A check
     * that reads a history once reads a number of commits that grows with the length of that history, not with its
     * square.
     *
     * @return the number of commits read
     */
    long commitsRead() {
        return commitsRead;
    }

    /**
     * How many times this reader listed the files of a directory of a commit so far.
     *
     * @return the number of listings
     */
    long directoriesListed() {
        return directoriesListed;
    }

    /**
     * The blob id of a content as it was read, which a draft write expects at its path
     * ({@link de.cuioss.git.document.store.Binaries#draft(de.cuioss.git.document.store.Caller, DocumentKey,
     * java.util.List, java.util.Map, java.util.Map, String)}): computed from the bytes, so it names exactly what the
     * caller read, whatever the reference holds by now.
     *
     * @param content the content read, empty for a path that held no file
     * @return the full blob id, or the zero id for no file
     */
    static String blobId(Optional<byte[]> content) {
        if (content.isEmpty()) {
            return ObjectId.zeroId().name();
        }
        try (ObjectInserter.Formatter formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, content.get()).name();
        }
    }

    /**
     * Whether a reference exists and points at an object.
     *
     * @param ref the full name of the reference
     * @return whether it exists
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    boolean exists(String ref) {
        try {
            @Nullable Ref found = RepositoryReader.reference(repository, ref).orElse(null);
            return found != null && found.getObjectId() != null;
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The commit a reference points at.
     *
     * @param ref the full name of the reference
     * @return the full id of the object the reference points at, or empty when the reference is absent
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<String> tip(String ref) {
        try {
            @Nullable Ref found = RepositoryReader.reference(repository, ref).orElse(null);
            ObjectId id = found == null ? null : found.getObjectId();
            return id == null ? Optional.empty() : Optional.of(id.name());
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The version commits of a document or entry in the clone, as the last fetch mirrored them: the commit of every
     * reference below {@link StoreReferences#versions(DocumentKey)} that is a version ({@link VersionTags}). A
     * reference of that name form that is none, a tag another writer pushed onto a save commit for example, is left
     * out.
     *
     * @param key the document or entry
     * @return the full commit ids, in the order of the version numbers
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    List<String> versionTargets(DocumentKey key) {
        try {
            return VersionTags.of(repository, key).versions().stream().map(version -> version.commit().name())
                    .toList();
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The versions of every document or entry of a collection ({@link VersionTags}): the version commit of each, by
     * the id of the document or entry and the number of the version.
     *
     * @param collection the name of the collection
     * @return the full commit ids by id and version number, both in ascending order
     * @throws ReadFailure for an I/O failure while reading the references
     */
    Map<String, TreeMap<Integer, String>> versions(String collection) {
        String prefix = StoreReferences.GIT_TAGS + collection + "/";
        Map<String, TreeMap<Integer, String>> versions = new TreeMap<>();
        try {
            for (VersionTags.VersionTag version : VersionTags.ofCollection(repository, collection).versions()) {
                String name = version.reference();
                versions.computeIfAbsent(name.substring(prefix.length(), name.lastIndexOf('/')), _ -> new TreeMap<>())
                        .put(version.number(), version.commit().name());
            }
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
        return versions;
    }

    /**
     * The references of a collection that have the name form of a version and are none ({@link VersionTags}).
     *
     * @param collection the name of the collection
     * @return the references, in the order of their names
     * @throws ReadFailure for an I/O failure while reading the references
     */
    List<VersionTags.ForeignTag> foreignVersions(String collection) {
        try {
            return VersionTags.ofCollection(repository, collection).foreign();
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The commit of the highest version of a document or entry in the clone, as the last fetch mirrored it
     * ({@link VersionTags#latest()}).
     *
     * @param key the document or entry
     * @return the full commit id, or empty when the key has no version
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<String> latestVersionTarget(DocumentKey key) {
        try {
            return Optional.ofNullable(VersionTags.of(repository, key).latest())
                    .map(version -> version.commit().name());
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * Whether a commit is a given commit or one of its ancestors: {@link RevWalk#isMergedInto} of JGit 8.0.0 (checked
     * against its source), which peels an annotated tag to its commit and answers {@code true} for the commit itself.
     *
     * @param tipCommitId the full id of the commit whose history is searched, or of an annotated tag of it
     * @param commitId    the full id of the commit looked for
     * @return whether {@code commitId} is {@code tipCommitId} or reachable from it
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    boolean contains(String tipCommitId, String commitId) {
        ObjectId tipId = ObjectId.fromString(tipCommitId);
        ObjectId id = ObjectId.fromString(commitId);
        commitsRead++;
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit tip = RepositoryReader.parseCommit(walk, tipId);
            RevCommit commit = RepositoryReader.parseCommit(walk, id);
            return RepositoryReader.isMergedInto(walk, commit, tip);
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The commits in the history of a tip, outside the history of given commits, that changed a path: a root commit
     * when its tree holds the path, any other commit when the object at the path differs from that of at least one
     * parent. The given commits are marked uninteresting on the walk ({@code RevWalk.markUninteresting} of JGit 8.0.0,
     * the method checked in its class file and the behaviour by {@code VersionHistoryTest}), which leaves out them
     * and their history, so a commit outside it is listed wherever the order of the commit times places it, also
     * behind a newer commit of that history that a merge brings in.
     *
     * @param tipCommitId the full id of the commit whose history is read
     * @param holding     the full ids of the commits whose history is left out, each a commit or an annotated tag of
     *                    one; empty for the whole history of the tip
     * @param path        the repository-relative path, of a file or a directory
     * @return the full ids of the commits in the order of the walk, newest commit time first
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    List<String> changedOutside(String tipCommitId, List<String> holding, String path) {
        ObjectId tipId = ObjectId.fromString(tipCommitId);
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            walk.markStart(RepositoryReader.parseCommit(walk, tipId));
            for (String held : holding) {
                walk.markUninteresting(RepositoryReader.parseCommit(walk, ObjectId.fromString(held)));
            }
            List<String> commits = new ArrayList<>();
            Optional<RevCommit> next = RepositoryReader.next(walk, tipId);
            while (next.isPresent()) {
                commitsRead++;
                if (changes(walk, next.get(), path)) {
                    commits.add(next.get().name());
                }
                next = RepositoryReader.next(walk, tipId);
            }
            return List.copyOf(commits);
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The commits in the history of a tip, outside the history of given commits, that changed the content of the
     * directory of a document or entry: as {@link #changedOutside}, without the commits that changed nothing but
     * files of its reserved directory other than its status ({@link #changesContent}). The files of the directory are
     * listed once per commit, also for a commit that is the parent of several.
     *
     * @param tipCommitId the full id of the commit whose history is read
     * @param holding     the full ids of the commits whose history is left out; empty for the whole history of the tip
     * @param directory   the directory of the document or entry, without a trailing {@code /}
     * @return the full ids of the commits in the order of the walk, newest commit time first
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    List<String> changedContentOutside(String tipCommitId, List<String> holding, String directory) {
        return walkedOutside(tipCommitId, holding, directory).stream().filter(Walked::changed).map(Walked::commitId)
                .toList();
    }

    /**
     * A commit a walk of a history reached.
     *
     * @param commitId    the full id of the commit
     * @param parents     the full ids of its parents, in their order
     * @param time        its commit time in seconds, by which the walk orders the commits
     * @param changed     whether it changed the content of the directory the walk was asked for
     * @param actors      the values of its trailer {@value VersionHistory#ACTOR}; empty for a commit that changed
     *                    nothing of the directory, whose trailers are not read
     * @param transitions the values of its trailer {@code Transition}; empty as {@code actors}
     */
    record Walked(String commitId, List<String> parents, int time, boolean changed, List<String> actors,
    List<String> transitions) {
    }

    /**
     * Every commit in the history of a tip outside the history of given commits, in one walk: each with its parents,
     * its commit time, whether it changed the content of the directory of a document or entry (as
     * {@link #changedOutside} and {@link #changesContent} tell it) and, when it did, the persons and the transitions
     * its trailers name. Each commit is read once, and the files of the directory are listed once per commit that
     * changed it or is the parent of one.
     *
     * @param tipCommitId the full id of the commit whose history is read
     * @param holding     the full ids of the commits whose history is left out; empty for the whole history of the tip
     * @param directory   the directory of the document or entry, without a trailing {@code /}
     * @return the commits in the order of the walk, newest commit time first
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    List<Walked> walkedOutside(String tipCommitId, List<String> holding, String directory) {
        ObjectId tipId = ObjectId.fromString(tipCommitId);
        Map<String, Map<String, String>> listed = new HashMap<>();
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            walk.markStart(RepositoryReader.parseCommit(walk, tipId));
            for (String held : holding) {
                walk.markUninteresting(RepositoryReader.parseCommit(walk, ObjectId.fromString(held)));
            }
            List<Walked> commits = new ArrayList<>();
            Optional<RevCommit> next = RepositoryReader.next(walk, tipId);
            while (next.isPresent()) {
                commitsRead++;
                commits.add(walked(walk, next.get(), directory, listed));
                next = RepositoryReader.next(walk, tipId);
            }
            return List.copyOf(commits);
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /** One commit of a walk, with what {@link #walkedOutside} reads of it. */
    private Walked walked(RevWalk walk, RevCommit commit, String directory, Map<String, Map<String, String>> listed)
            throws IOException {
        List<String> parents = Arrays.stream(commit.getParents()).map(RevCommit::name).toList();
        boolean changed = changes(walk, commit, directory) && changesContent(commit.name(), parents, directory, listed);
        // JGit 8.0.0 RevCommit.getFooterLines reads the message the walk retained with the commit
        List<String> actors = changed ? RepositoryReader.read(commit, "commit",
                () -> List.copyOf(commit.getFooterLines(VersionHistory.ACTOR))) : List.of();
        List<String> transitions = changed ? RepositoryReader.read(commit, "commit",
                () -> List.copyOf(commit.getFooterLines(Attestation.TRANSITION))) : List.of();
        return new Walked(commit.name(), parents, commit.getCommitTime(), changed, actors, transitions);
    }

    /**
     * The newest commit in the history of a commit that changed the content of the directory of a document or entry,
     * in the order of the walk, newest commit time first: a commit that changed nothing but files of its reserved
     * directory other than its status ({@link #changesContent}) is passed over. The walk is one and ends at that
     * commit, so it
     * parses no commit beyond it and the author and committer line of none.
     *
     * @param commitId  the full id of the commit whose history is read
     * @param directory the directory of the document or entry, without a trailing {@code /}
     * @return the full id of that commit; empty when no commit of the history changed the content of the directory
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    Optional<String> newestContentChange(String commitId, String directory) {
        ObjectId id = ObjectId.fromString(commitId);
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            walk.markStart(RepositoryReader.parseCommit(walk, id));
            Optional<RevCommit> next = RepositoryReader.next(walk, id);
            while (next.isPresent()) {
                commitsRead++;
                RevCommit commit = next.get();
                if (changes(walk, commit, directory) && changesContent(commit.name(), directory)) {
                    return Optional.of(commit.name());
                }
                next = RepositoryReader.next(walk, id);
            }
            return Optional.empty();
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * Whether a commit that changed the directory of a document or entry changed a file of it outside its reserved
     * directory, or its status ({@link DocumentStatus}): a root commit when it holds such a file, any other commit
     * when the blob id or the mode of such a file differs from that of at least one parent. A transition is such a
     * commit also when it changed the status alone, so the rules that read who performed what find it.
     *
     * @param commitId  the full id of the commit
     * @param directory the directory of the document or entry, without a trailing {@code /}
     * @return whether the commit changed the content of the directory or the status
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    boolean changesContent(String commitId, String directory) {
        return changesContent(commitId, parents(commitId), directory, new HashMap<>());
    }

    /**
     * {@link #changesContent(String, String)} for a commit whose parents are read, over the listings of the commits
     * read so far, to which those of the commit and of its parents are added.
     */
    private boolean changesContent(String commitId, List<String> parents, String directory,
            Map<String, Map<String, String>> listed) {
        Map<String, String> own = recorded(commitId, directory, listed);
        if (parents.isEmpty()) {
            return !own.isEmpty();
        }
        return parents.stream().anyMatch(parent -> !own.equals(recorded(parent, directory, listed)));
    }

    /**
     * The files of a directory of a commit whose change a commit records ({@link DocumentLayout#recorded}), each
     * with its blob id and its mode, listed once per commit.
     */
    private Map<String, String> recorded(String commitId, String directory, Map<String, Map<String, String>> listed) {
        return listed.computeIfAbsent(commitId,
                id -> DocumentLayout.recorded(new SavedCommit(id).entries(directory), directory));
    }

    /** Whether the object at a path of a commit differs from that of at least one parent, or of no tree at all. */
    private static boolean changes(RevWalk walk, RevCommit commit, String path) throws IOException {
        ObjectReader objects = walk.getObjectReader();
        Optional<ObjectId> own = RepositoryReader.findObjectId(objects, path, commit.getTree());
        if (commit.getParentCount() == 0) {
            return own.isPresent();
        }
        for (RevCommit parent : commit.getParents()) {
            RevCommit parsed = RepositoryReader.parseCommit(walk, parent);
            if (!own.equals(RepositoryReader.findObjectId(objects, path, parsed.getTree()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reads a file of the commit a reference points at.
     *
     * @param ref  the full name of the reference
     * @param path the repository-relative path of the file
     * @return the content, or empty when the reference, the commit or the file is absent
     * @throws ReadFailure for an I/O failure, and for a file larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<byte[]> read(String ref, String path) {
        ObjectId commit = commitOf(ref);
        return commit == null ? Optional.empty() : read(commit, path);
    }

    /**
     * Tells whether a path of the commit a reference points at is a directory.
     *
     * @param ref  the full name of the reference
     * @param path the repository-relative path
     * @return whether the path holds a directory; {@code false} when the reference, the commit or the path is absent
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    boolean isDirectory(String ref, String path) {
        ObjectId commit = commitOf(ref);
        return commit != null && isDirectory(commit, path);
    }

    /**
     * Tells whether a path of a commit is a directory.
     *
     * @param commitId the full id of the commit
     * @param path     the repository-relative path
     * @return whether the path holds a directory; {@code false} when the path is absent
     * @throws ReadFailure for an I/O failure while reading the clone, a commit the clone lacks included
     */
    boolean isDirectoryAt(String commitId, String path) {
        return isDirectory(ObjectId.fromString(commitId), path);
    }

    private boolean isDirectory(ObjectId commit, String path) {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevTree tree = RepositoryReader.parseCommit(walk, commit).getTree();
            return RepositoryReader.findMode(walk.getObjectReader(), path, tree).filter(FileMode.TREE::equals)
                    .isPresent();
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The object a reference points at, {@code null} when the reference is absent.
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private @Nullable ObjectId commitOf(String ref) {
        try {
            @Nullable Ref found = RepositoryReader.reference(repository, ref).orElse(null);
            return found == null ? null : found.getObjectId();
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * Reads a file of the commit a reference points at together with its mode, as the edit that puts it back: a
     * regular, executable or symbolic-link file, with the mode {@link SaveStep.Attempt#mode(String)} reports for it.
     *
     * @param ref  the full name of the reference
     * @param path the repository-relative path of the file
     * @return the file as a put of its content with its mode, or empty when the reference, the commit or the file is
     *         absent or the path is a directory
     * @throws ReadFailure for an I/O failure, for a gitlink at the path, and for a file larger than
     *                     {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<GitTreeEdit.Put> file(String ref, String path) {
        ObjectId commit = commitOf(ref);
        return commit == null ? Optional.empty() : file(commit, path);
    }

    /**
     * Reads a file of a commit given by its id together with its mode, as {@link #file(String, String)} does for the
     * commit of a reference.
     *
     * @param commitId the full id of the commit
     * @param path     the repository-relative path of the file
     * @return the file as a put of its content with its mode, or empty when the file is absent or the path is a
     *         directory
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included, for a gitlink at the path, and
     *                     for a file larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<GitTreeEdit.Put> fileAt(String commitId, String path) {
        return file(ObjectId.fromString(commitId), path);
    }

    /**
     * The values of a trailer of a commit: {@link RevCommit#getFooterLines(String)} of JGit 8.0.0 (checked against its
     * source), which reads the footer lines of the last paragraph of the message and compares the key without regard
     * to case, as Git compares trailer keys; {@link RevWalk#parseCommit} peels an annotated tag to its commit.
     *
     * @param commitId the full id of the commit, or of an annotated tag of it
     * @param key      the key of the trailer
     * @return the values in the order of the message, empty when the commit carries no such trailer
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    List<String> trailerValues(String commitId, String key) {
        ObjectId id = ObjectId.fromString(commitId);
        commitsRead++;
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return List.copyOf(RepositoryReader.parseCommit(walk, id).getFooterLines(key));
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The commits a trailer of a commit names: the values of {@link #trailerValues(String, String)}, each of which
     * must be a full commit id ({@code ObjectId.isId} of JGit 8.0.0).
     *
     * @param commitId the full id of the commit, or of an annotated tag of it
     * @param key      the key of the trailer
     * @return the full ids in the order of the message, empty when the commit carries no such trailer
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included, and, with a
     *                     {@link CorruptObjectException} as its cause, for a value that is no full id
     */
    List<String> trailerIds(String commitId, String key) {
        List<String> values = trailerValues(commitId, key);
        if (!values.stream().allMatch(ObjectId::isId)) {
            throw new ReadFailure(new CorruptObjectException(ObjectId.fromString(commitId), "trailer"));
        }
        return values;
    }

    /**
     * The first parent of a commit.
     *
     * @param commitId the full id of the commit
     * @return the full id of its first parent, or empty for a root commit
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included
     */
    Optional<String> firstParent(String commitId) {
        ObjectId id = ObjectId.fromString(commitId);
        commitsRead++;
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit commit = RepositoryReader.parseCommit(walk, id);
            return commit.getParentCount() == 0 ? Optional.empty() : Optional.of(commit.getParent(0).name());
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /** The full ids of the parents of a commit, in their order; empty for a root commit. */
    private List<String> parents(String commitId) {
        ObjectId id = ObjectId.fromString(commitId);
        commitsRead++;
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            List<String> parents = new ArrayList<>();
            for (RevCommit parent : RepositoryReader.parseCommit(walk, id).getParents()) {
                parents.add(parent.name());
            }
            return List.copyOf(parents);
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * Reads a file of a commit together with its mode.
     *
     * @throws ReadFailure for an I/O failure, for a gitlink at the path, and for a file larger than
     *                     {@link OutputCheck#MAX_FILE_BYTES}
     */
    private Optional<GitTreeEdit.Put> file(ObjectId commit, String path) {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevTree tree = RepositoryReader.parseCommit(walk, commit).getTree();
            ObjectReader objects = walk.getObjectReader();
            Optional<FileMode> found = RepositoryReader.findMode(objects, path, tree);
            if (found.isEmpty() || FileMode.TREE.equals(found.get())) {
                return Optional.empty();
            }
            Optional<GitTreeEdit.Mode> mode = modeOf(found.get().getBits());
            if (mode.isEmpty()) {
                throw new ReadFailure(new IOException("not a file"));
            }
            return Optional.of(new GitTreeEdit.Put(path, load(objects, blobAt(objects, path, tree)), mode.get()));
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The object id at a path of a tree whose mode was found there.
     *
     * @throws IOException for an I/O failure, and when the tree holds nothing at the path any longer
     */
    private static ObjectId blobAt(ObjectReader objects, String path, RevTree tree) throws IOException {
        return RepositoryReader.findObjectId(objects, path, tree)
                .orElseThrow(() -> new IOException("no entry at the path"));
    }

    /**
     * Reads a file of a commit given by its id.
     *
     * @param commitId the full id of the commit
     * @param path     the repository-relative path of the file
     * @return the content, or empty when the file is absent
     * @throws ReadFailure for an I/O failure, a commit the clone does not hold included, and for a file larger than
     *                     {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<byte[]> readAt(String commitId, String path) {
        return read(ObjectId.fromString(commitId), path);
    }

    /**
     * Reads the file the draft started from: the file at the commit {@link #startCommit} answers, so that a draft that
     * does not exist yet has changed nothing and one that shares no commit with the branch has written every value.
     *
     * @param draft  the full name of the draft reference
     * @param branch the full name of the branch of the key
     * @param path   the repository-relative path of the file
     * @return the content, or empty when there is no file
     * @throws ReadFailure for an I/O failure, and for a file larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    Optional<byte[]> startedFrom(String draft, String branch, String path) {
        return startCommit(draft, branch).flatMap(start -> readAt(start, path));
    }

    /**
     * Whether the clone holds a commit of an id (GDR-FORMS-19): {@code ObjectDatabase.has} of JGit 8.0.0 (checked
     * against its class file), then the type of the object. An id a caller took from outside is looked up here before
     * a walk parses it, since a walk fails for an object the clone does not hold.
     *
     * @param commitId a full object id, 40 hexadecimal digits
     * @return whether the clone holds an object of that id that is a commit
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    boolean holdsCommit(String commitId) {
        ObjectId id = ObjectId.fromString(commitId);
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return repository.getObjectDatabase().has(id) && RepositoryReader.parseAny(walk, id) instanceof RevCommit;
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The newest draft commit a save applied, of those the draft descends from ({@link AppliedDrafts#newest} of
     * {@code git-store}), also one of a save that could not write the applied-draft reference.
     *
     * @param draft  the full name of the draft reference
     * @param branch the full name of the branch of the key
     * @return the full id of the draft commit, or empty when there is no draft or no save applied a commit of it
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<String> applied(String draft, String branch) {
        try {
            return AppliedDrafts.newest(repository, draft, branch);
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The draft commits the unsettled saves of a draft applied that carry a draft commit: saves that do not know
     * whether the remote took their push ({@link AppliedDrafts#unsettled}).
     *
     * @param draft    the full name of the draft reference
     * @param commitId the full id of the draft commit
     * @return the full ids of the applied draft commits, the given one or later ones that have it in their history;
     *         empty when no such save may be on the branch
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    List<String> unsettled(String draft, String commitId) {
        try {
            return AppliedDrafts.unsettled(repository, draft, commitId);
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * The commit the changes of a draft count from, as the save of the store counts them: the draft commit a former
     * save applied ({@link #applied}); else the merge base of the draft and the branch
     * ({@code RepositoryReader.mergeBases} of {@code git-core}). For a draft that does not exist it is the tip of the
     * branch. A draft that shares no commit with the branch has no such commit: nothing tells what it started from, so
     * every file of it is a change, as for the store. A save keeps a draft its author wrote again meanwhile, and what it
     * applied is no change of that draft any more, while a value the author took back is one.
     *
     * @param draft  the full name of the draft reference
     * @param branch the full name of the branch of the key
     * @return the full id of the commit, or empty when the draft and the branch have no common commit, and when neither
     *         exists
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<String> startCommit(String draft, String branch) {
        return tip(draft).map(written -> startCommit(draft, written, branch)).orElseGet(() -> tip(branch));
    }

    /**
     * The commit the changes of a draft count from, as {@link #startCommit(String, String)}, for a draft whose tip the
     * caller has read. A commit a save applied meanwhile counts only when that tip descends from it, so the answer is
     * always that tip or a commit before it, also when the draft was deleted or written again.
     *
     * @param draft   the full name of the draft reference
     * @param written the full id of the draft commit
     * @param branch  the full name of the branch of the key
     * @return the full id of the commit, or empty when the draft commit and the branch have no common commit
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    Optional<String> startCommit(String draft, String written, String branch) {
        // the read of the applied commit reads the draft again, which may have moved past the given tip
        Optional<String> applied = applied(draft, branch).filter(commit -> contains(written, commit));
        if (applied.isPresent()) {
            return applied;
        }
        return Optional.ofNullable(mergeBase(ObjectId.fromString(written), branch)).map(ObjectId::name);
    }

    /**
     * The files that differ between two commits, for example those a draft changed since {@link #startCommit}
     * ({@code RepositoryReader.changes} of {@code git-core}).
     *
     * @param from the full id of the older commit
     * @param to   the full id of the newer commit
     * @return the changed paths, in the order of the trees
     * @throws ReadFailure for an I/O failure while reading the clone, a commit it does not hold included
     */
    List<PathChange> changes(String from, String to) {
        GitResult<List<PathChange>> changes = READER.changes(repository, from, to);
        if (!changes.isOk()) {
            throw new ReadFailure(new IOException(changes.detail()));
        }
        return Objects.requireNonNull(changes.value());
    }

    /**
     * A saved commit read as the attempt of a save: its tip and its produced tree are both the commit, so the checks of
     * a step apply to what the commit holds, {@link SaveStep.Attempt#tipBlobIds(String)} and
     * {@link SaveStep.Attempt#blobIds(String)} both give the blob ids of the commit, and
     * {@link SaveStep.Attempt#tipModes(String)} and {@link SaveStep.Attempt#modes(String)} both its modes. Its methods
     * throw {@link ReadFailure} for an I/O failure.
     *
     * @param commitId the full id of the commit
     * @return the attempt over the commit
     */
    SaveStep.Attempt savedCommit(String commitId) {
        return new SavedCommit(commitId);
    }

    /**
     * The merge base of a commit and a reference, or {@code null} when the reference is absent or they have no common
     * commit.
     *
     * @throws ReadFailure for an I/O failure while reading the clone
     */
    private @Nullable ObjectId mergeBase(ObjectId commit, String branch) {
        try (ObjectReader reader = repository.newObjectReader()) {
            @Nullable Ref ref = RepositoryReader.reference(repository, branch).orElse(null);
            @Nullable ObjectId tip = ref == null ? null : ref.getObjectId();
            if (tip == null) {
                return null;
            }
            // a CorruptObjectException for a commit on the way JGit cannot parse is an IOException
            List<ObjectId> bases = RepositoryReader.mergeBases(reader, commit, tip);
            return bases.isEmpty() ? null : bases.getFirst();
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * Reads a file of a commit.
     *
     * @return the content, or empty when the file is absent
     * @throws ReadFailure for an I/O failure, and for a file larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    private Optional<byte[]> read(ObjectId commit, String path) {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevTree tree = RepositoryReader.parseCommit(walk, commit).getTree();
            ObjectReader objects = walk.getObjectReader();
            Optional<FileMode> mode = RepositoryReader.findMode(objects, path, tree);
            if (mode.isEmpty() || FileMode.TREE.equals(mode.get())) {
                return Optional.empty();
            }
            return Optional.of(load(objects, blobAt(objects, path, tree)));
        } catch (IOException e) {
            throw new ReadFailure(e);
        }
    }

    /**
     * Loads a blob through {@link RepositoryReader#readBlob}, which asks its size before reading it.
     *
     * @throws IOException for an I/O failure, and for a blob larger than {@link OutputCheck#MAX_FILE_BYTES}
     */
    private static byte[] load(ObjectReader objects, ObjectId blob) throws IOException {
        return RepositoryReader.readBlob(objects, blob, OutputCheck.MAX_FILE_BYTES)
                .orElseThrow(() -> new IOException("too large"));
    }

    /**
     * The mode of a tree entry that is a file: a regular, executable or symbolic-link file; empty for a directory and
     * a gitlink, as the view of the store reports them.
     */
    private static Optional<GitTreeEdit.Mode> modeOf(int rawMode) {
        if (FileMode.TREE.equals(rawMode) || FileMode.GITLINK.equals(rawMode)) {
            return Optional.empty();
        }
        if (FileMode.EXECUTABLE_FILE.equals(rawMode)) {
            return Optional.of(GitTreeEdit.Mode.EXECUTABLE_FILE);
        }
        if (FileMode.SYMLINK.equals(rawMode)) {
            return Optional.of(GitTreeEdit.Mode.SYMLINK);
        }
        return Optional.of(GitTreeEdit.Mode.REGULAR_FILE);
    }

    /** A saved commit read as the attempt of a save. */
    private final class SavedCommit implements SaveStep.Attempt {

        private final String commitId;

        SavedCommit(String commitId) {
            this.commitId = commitId;
        }

        @Override
        public String tip() {
            return commitId;
        }

        @Override
        public Optional<byte[]> tipContent(String path) {
            return read(ObjectId.fromString(commitId), path);
        }

        @Override
        public Optional<byte[]> content(String path) {
            return tipContent(path);
        }

        @Override
        public Optional<GitTreeEdit.Mode> mode(String path) {
            Objects.requireNonNull(path, "path");
            ObjectId id = ObjectId.fromString(commitId);
            try (RevWalk walk = RepositoryReader.walk(repository)) {
                RevTree tree = RepositoryReader.parseCommit(walk, id).getTree();
                return RepositoryReader.findMode(walk.getObjectReader(), path, tree)
                        .flatMap(found -> modeOf(found.getBits()));
            } catch (IOException e) {
                throw new ReadFailure(e);
            }
        }

        @Override
        public List<String> paths(String directory) {
            String prefix = directory.isEmpty() ? "" : directory + "/";
            List<String> paths = new ArrayList<>();
            ObjectId id = ObjectId.fromString(commitId);
            try (RevWalk walk = RepositoryReader.walk(repository); TreeWalk tree = RepositoryReader.treeWalk(repository)) {
                RevTree root = RepositoryReader.parseCommit(walk, id).getTree();
                RepositoryReader.read(root, "tree", () -> {
                    tree.addTree(root);
                    tree.setRecursive(true);
                    while (tree.next()) {
                        if (tree.getPathString().startsWith(prefix)) {
                            paths.add(tree.getPathString());
                        }
                    }
                    return null;
                });
            } catch (IOException e) {
                throw new ReadFailure(e);
            }
            return paths.stream().sorted().toList();
        }

        @Override
        public Map<String, String> tipBlobIds(String directory) {
            return files(directory, tree -> tree.getObjectId(0).name());
        }

        @Override
        public Map<String, String> blobIds(String directory) {
            return tipBlobIds(directory);
        }

        @Override
        public Map<String, GitTreeEdit.Mode> tipModes(String directory) {
            // every entry the walk lists is a file, neither a directory nor a gitlink, so it has a mode
            return files(directory, tree -> modeOf(tree.getRawMode(0)).orElseThrow());
        }

        @Override
        public Map<String, GitTreeEdit.Mode> modes(String directory) {
            return tipModes(directory);
        }

        /** The blob id and the mode of every file below a directory, as one text per file, in one listing. */
        Map<String, String> entries(String directory) {
            return files(directory, tree -> tree.getObjectId(0).name() + " " + modeOf(tree.getRawMode(0)).orElseThrow());
        }

        /**
         * What one walk of the commit's trees reads of every file below a directory, by path in path order; a gitlink
         * is not listed.
         */
        private <V> Map<String, V> files(String directory, Function<TreeWalk, V> read) {
            Objects.requireNonNull(directory, "directory");
            String prefix = directory.isEmpty() ? "" : directory + "/";
            Map<String, V> files = new TreeMap<>();
            ObjectId id = ObjectId.fromString(commitId);
            directoriesListed++;
            try (RevWalk walk = RepositoryReader.walk(repository); TreeWalk tree = RepositoryReader.treeWalk(repository)) {
                RevTree root = RepositoryReader.parseCommit(walk, id).getTree();
                RepositoryReader.read(root, "tree", () -> {
                    tree.addTree(root);
                    tree.setRecursive(true);
                    if (!directory.isEmpty()) {
                        // JGit 8.0.0 PathFilter.create matches the directory and every path below it
                        tree.setFilter(PathFilter.create(directory));
                    }
                    while (tree.next()) {
                        String path = tree.getPathString();
                        // JGit 8.0.0 FileMode.GITLINK: a submodule entry, a commit of another repository and no file
                        if (path.startsWith(prefix) && !FileMode.GITLINK.equals(tree.getRawMode(0))) {
                            files.put(path, read.apply(tree));
                        }
                    }
                    return null;
                });
            } catch (IOException e) {
                throw new ReadFailure(e);
            }
            return Collections.unmodifiableMap(files);
        }
    }

    /** An I/O failure while reading the clone; its message is unused, its cause names the kind of failure. */
    static final class ReadFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        ReadFailure(IOException cause) {
            super(null, cause, false, false);
        }
    }
}
