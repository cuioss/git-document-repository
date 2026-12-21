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
package de.cuioss.git.document.testing;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.eclipse.jgit.internal.storage.commitgraph.CommitGraph;
import org.eclipse.jgit.internal.storage.commitgraph.CommitGraphWriter;
import org.eclipse.jgit.internal.storage.commitgraph.GraphCommits;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.NullProgressMonitor;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevWalk;

/**
 * A repository on disk that reads its commits through a commit-graph file: the state in which JGit answers the tree,
 * the parents and the commit time of a commit from the file instead of from the commit object.
 * <p>
 * Checked against JGit 8.0.0.202612020050-r: {@code ObjectDirectory.getCommitGraph} gives the graph only while
 * {@code core.commitGraph} is {@code true} (default {@code false}) and reads it from
 * {@code objects/info/commit-graph}; {@code RevWalk.createCommit} gives a commit the file lists its position in it;
 * and {@code RevCommit.parseHeaders} and {@code RevCommit.parseCanonical} then fill the commit from the file
 * ({@code parseInGraph}) and do not parse its object. {@code parseHeaders} reads the commit object only when the walk
 * retains bodies, so a walk with {@code setRetainBody(false)} does not notice that the object is gone.
 * <p>
 * The file is written as {@code GC.writeCommitGraph} writes it, with {@code CommitGraphWriter} over
 * {@code GraphCommits.fromWalk}. That walk parses every commit from its object, so JGit cannot write a file that
 * lists a commit it cannot parse. The file is not JGit's alone to write, though, and the parsers differ: Git 2.52.0
 * {@code parse_commit_buffer} ({@code commit.c}, tag {@code v2.52.0}) takes a line after the tree line as a parent only
 * when it starts with {@code parent}, while JGit 8.0.0 {@code RevCommit.parseFromObject} takes every such line that
 * starts with {@code p} as one and raises on a line that names no object id.
 * {@link #enable(Repository, Map, ObjectId...)} therefore writes the file through a reader that answers a commit JGit
 * cannot parse with a stand-in it can parse, which gives the state of a file that lists such a commit: its id, with
 * the tree and the parents of the stand-in.
 *
 * @since 0.1
 */
public final class CommitGraphs {

    /** The file of the commit graph below the object directory, as JGit names it. */
    private static final String FILE = Constants.INFO_COMMIT_GRAPH;

    private CommitGraphs() {
        // static fixture methods only
    }

    /**
     * Sets {@code core.commitGraph} in the repository's configuration file and writes the commit-graph file for every
     * commit reachable from the tips. The objects stay as they are stored.
     *
     * @param repository a repository on disk
     * @param tips       the commits whose history the file lists; at least one, a repeated one counts once
     * @throws IOException              if the configuration or the file cannot be written, or a commit cannot be read;
     *                                  a commit that cannot be read leaves the repository as it was, since the history
     *                                  is walked before the file and then the configuration are written
     * @throws IllegalArgumentException if no tip is given
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static void enable(Repository repository, ObjectId... tips) throws IOException {
        enable(repository, Map.of(), tips);
    }

    /**
     * Sets {@code core.commitGraph} in the repository's configuration file and writes the commit-graph file for every
     * commit reachable from the tips, reading each commit of {@code standIns} as the raw commit given for it instead
     * of as its object. The file then lists the id of such a commit with the tree and the parents of its stand-in.
     * The objects stay as they are stored.
     *
     * @param repository a repository on disk
     * @param standIns   for the id of a commit JGit cannot parse, a raw commit it can parse, naming the same tree and
     *                   parents
     * @param tips       the commits whose history the file lists; at least one, a repeated one counts once
     * @throws IOException              if the configuration or the file cannot be written, or a commit cannot be read;
     *                                  a commit that cannot be read leaves the repository as it was, since the history
     *                                  is walked before the file and then the configuration are written
     * @throws IllegalArgumentException if no tip is given
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static void enable(Repository repository, Map<ObjectId, byte[]> standIns, ObjectId... tips)
            throws IOException {
        Objects.requireNonNull(repository, "repository");
        Map<ObjectId, byte[]> replaced = Map.copyOf(standIns);
        Set<ObjectId> wants = Set.copyOf(List.of(tips));
        if (wants.isEmpty()) {
            throw new IllegalArgumentException("at least one tip");
        }
        Path file = repository.getDirectory().toPath().resolve(Constants.OBJECTS).resolve(FILE);
        try (ObjectReader objects = repository.newObjectReader();
             RevWalk walk = new RevWalk(new StandIns(objects, replaced))) {
            GraphCommits commits = GraphCommits.fromWalk(NullProgressMonitor.INSTANCE, wants, walk);
            Files.createDirectories(Objects.requireNonNull(file.getParent(), "the commit-graph file has a directory"));
            try (OutputStream out = Files.newOutputStream(file)) {
                new CommitGraphWriter(commits).write(NullProgressMonitor.INSTANCE, out);
            }
        }
        StoredConfig config = repository.getConfig();
        config.setBoolean(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_COMMIT_GRAPH, true);
        config.save();
    }

    /**
     * A raw commit JGit can parse, for {@link #enable(Repository, Map, ObjectId...)}: the given tree and parents, with
     * the author and the committer of {@link MalformedObjects#builtAt(String)} and an empty message.
     *
     * @param tree    the tree of the stand-in
     * @param parents the parents of the stand-in
     * @return the raw commit
     * @throws NullPointerException if an argument is {@code null}
     */
    public static byte[] standIn(ObjectId tree, ObjectId... parents) {
        var commit = new CommitBuilder();
        var ident = MalformedObjects.builtAt("a");
        commit.setTreeId(Objects.requireNonNull(tree, "tree"));
        commit.setParentIds(parents);
        commit.setAuthor(ident);
        commit.setCommitter(ident);
        commit.setMessage("");
        try {
            return commit.build();
        } catch (UnsupportedEncodingException e) {
            // CommitBuilder.build declares it for an encoding it does not know; the builder keeps its default, UTF-8
            throw new IllegalStateException(e);
        }
    }

    /**
     * Deletes the loose object file of an object, so the repository no longer holds it while the commit-graph file
     * still lists it.
     *
     * @param repository a repository on disk
     * @param id         an object stored loose
     * @throws IOException          if the file does not exist or cannot be deleted
     * @throws NullPointerException if an argument is {@code null}
     */
    public static void removeLoose(Repository repository, AnyObjectId id) throws IOException {
        Objects.requireNonNull(repository, "repository");
        String name = Objects.requireNonNull(id, "id").name();
        Files.delete(repository.getDirectory().toPath().resolve(Constants.OBJECTS).resolve(name.substring(0, 2))
                .resolve(name.substring(2)));
    }

    /**
     * A reader that answers the commits of the stand-ins with their raw commit and every other object as the
     * repository holds it. JGit 8.0.0 {@code ObjectReader.Filter.open(AnyObjectId)} calls the delegate directly, so
     * both {@code open} methods are overridden.
     */
    private static final class StandIns extends ObjectReader.Filter {

        private final ObjectReader objects;
        private final Map<ObjectId, byte[]> replaced;

        StandIns(ObjectReader objects, Map<ObjectId, byte[]> replaced) {
            this.objects = objects;
            this.replaced = replaced;
        }

        @Override
        protected ObjectReader delegate() {
            return objects;
        }

        /** The walk that writes the file reads no earlier file, so a stand-in is read also when one exists. */
        @Override
        public Optional<CommitGraph> getCommitGraph() {
            return Optional.empty();
        }

        @Override
        public ObjectLoader open(AnyObjectId id) throws IOException {
            return open(id, ObjectReader.OBJ_ANY);
        }

        @Override
        public ObjectLoader open(AnyObjectId id, int typeHint) throws IOException {
            byte[] standIn = replaced.get(id.toObjectId());
            return standIn == null ? objects.open(id, typeHint)
                    : new ObjectLoader.SmallObject(Constants.OBJ_COMMIT, standIn);
        }
    }
}
