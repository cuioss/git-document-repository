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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link CommitGraphs} puts a repository on disk into the state its Javadoc names: a walk of JGit
 * 8.0.0.202612020050-r alone, without retained bodies, fills a commit the file lists from the file and does not read
 * its object. A JGit that stops reading the file this way turns this test red. Names are generated.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("CommitGraphs: a repository that reads its commits through a commit-graph file")
class CommitGraphsTest {

    private static String word() {
        return Generators.letterStrings(3, 16).next();
    }

    /** A walk of JGit alone that retains no bodies: the walk that reads a listed commit from the file only. */
    private static RevWalk withoutBodies(Repository repository) {
        var walk = new RevWalk(repository);
        walk.setRetainBody(false);
        return walk;
    }

    @Test
    @DisplayName("Should make JGit answer a listed commit from the file after its object was removed")
    void shouldAnswerFromTheFile(@LocalRepository Repository repository) throws Exception {
        var tree = MalformedObjects.emptyTree(repository);
        var below = MalformedObjects.commit(repository, tree, word());
        var victim = MalformedObjects.commit(repository, tree, word(), below);
        var tip = MalformedObjects.commit(repository, tree, word(), victim);

        CommitGraphs.enable(repository, tip);
        CommitGraphs.removeLoose(repository, victim);

        try (var walk = withoutBodies(repository)) {
            RevCommit parent = walk.parseCommit(tip).getParent(0);
            assertDoesNotThrow(() -> walk.parseHeaders(parent), "the file answers for the removed commit");
            assertAll(
                    () -> assertTrue(repository.getConfig().getBoolean(ConfigConstants.CONFIG_CORE_SECTION,
                            ConfigConstants.CONFIG_COMMIT_GRAPH, false), "core.commitGraph is set"),
                    () -> assertThrows(MissingObjectException.class, () -> {
                        try (var bodies = new RevWalk(repository)) {
                            bodies.parseCommit(victim);
                        }
                    }, "a walk that retains bodies reads the object, which is removed"),
                    () -> assertEquals(victim, parent.getId(), "the parent of the tip"),
                    () -> assertEquals(tree, parent.getTree().getId(), "the tree the file names"),
                    () -> assertEquals(List.of(below), List.of(parent.getParents()), "the parents the file names"));
        }
    }

    @Test
    @DisplayName("Should list a commit JGit cannot parse with the tree and the parents of its stand-in")
    void shouldListAStandIn(@LocalRepository Repository repository) throws Exception {
        var tree = MalformedObjects.emptyTree(repository);
        var below = MalformedObjects.commit(repository, tree, word());
        var victim = MalformedObjects.endsAfterTreeLineCommit(repository, tree);
        var tip = MalformedObjects.commit(repository, tree, word(), victim);
        try (var walk = withoutBodies(repository)) {
            assertThrows(ArrayIndexOutOfBoundsException.class, () -> walk.parseCommit(victim),
                    "without the file JGit parses the object and fails on it");
        }

        CommitGraphs.enable(repository, Map.of(victim, CommitGraphs.standIn(tree, below)), tip);

        try (var walk = withoutBodies(repository)) {
            RevCommit parent = walk.parseCommit(tip).getParent(0);
            assertDoesNotThrow(() -> walk.parseHeaders(parent), "the file answers for the malformed commit");
            assertAll(
                    () -> assertTrue(repository.getObjectDatabase().has(victim), "the object stays as it is stored"),
                    () -> assertEquals(victim, parent.getId(), "the id of the malformed commit"),
                    () -> assertEquals(tree, parent.getTree().getId(), "the tree of the stand-in"),
                    () -> assertEquals(List.of(below), List.of(parent.getParents()), "the parents of the stand-in"));
        }
    }

    @Test
    @DisplayName("Should refuse a call without a tip, without a repository or for an object that is not stored loose")
    void shouldRefuseUnusableArguments(@LocalRepository Repository repository) throws Exception {
        var tree = MalformedObjects.emptyTree(repository);
        var commit = MalformedObjects.commit(repository, tree, word());
        ObjectId absent = ObjectId.fromString("1".repeat(40));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> CommitGraphs.enable(repository),
                        "no tip"),
                () -> assertThrows(NullPointerException.class, () -> CommitGraphs.enable(null, commit),
                        "no repository"),
                () -> assertThrows(NullPointerException.class, () -> CommitGraphs.standIn(null), "no tree"),
                () -> assertThrows(NoSuchFileException.class, () -> CommitGraphs.removeLoose(repository, absent),
                        "an object the repository does not hold loose"));
    }

    @Test
    @DisplayName("Should leave the repository as it was when a tip cannot be read, and count a repeated tip once")
    void shouldWalkBeforeItWrites(@LocalRepository Repository repository) throws Exception {
        var tree = MalformedObjects.emptyTree(repository);
        var commit = MalformedObjects.commit(repository, tree, word());
        ObjectId absent = ObjectId.fromString("1".repeat(40));
        Path file = repository.getDirectory().toPath().resolve(Constants.OBJECTS).resolve(Constants.INFO_COMMIT_GRAPH);

        assertThrows(MissingObjectException.class, () -> CommitGraphs.enable(repository, commit, absent),
                "a tip the repository does not hold");

        assertAll(
                () -> assertFalse(Files.exists(file), "no commit-graph file is left"),
                () -> assertFalse(repository.getConfig().getBoolean(ConfigConstants.CONFIG_CORE_SECTION,
                        ConfigConstants.CONFIG_COMMIT_GRAPH, false), "core.commitGraph is not set"),
                () -> assertFalse(Files.readString(repository.getDirectory().toPath().resolve(Constants.CONFIG))
                        .contains(ConfigConstants.CONFIG_COMMIT_GRAPH), "nor written to the configuration file"));

        CommitGraphs.enable(repository, commit, commit);

        try (ObjectReader reader = repository.newObjectReader()) {
            assertTrue(reader.getCommitGraph().orElseThrow().findGraphPosition(commit) >= 0,
                    "the file lists the commit given twice");
        }
    }
}
