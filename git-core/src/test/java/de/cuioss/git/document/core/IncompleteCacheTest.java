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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;


import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.core.RepositoryOperations.ReadFileInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A cache that holds a commit without all of its files (GDR-CORE-8), as a transfer leaves it that stored the commit
 * object and ended before the trees and blobs: JGit 8.0.0 stores what it receives before it checks the object graph
 * and removes nothing afterwards. The source repository of the {@code git-testing} fixtures is reached over
 * {@code file://} and serves a commit by its id; it is made incomplete by removing the loose object of its one file,
 * and complete again by writing that object back.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("JGitRepositoryOperations.fetchCommit: a cached commit is complete")
class IncompleteCacheTest {

    @TempDir
    Path temp;

    private final JGitRepositoryOperations operations = new JGitRepositoryOperations(RemotePolicy.localOnly());

    private Repository source;
    private Path cache;
    private String fileName;
    private byte[] content;
    private ObjectId blob;
    private ObjectId commit;
    private ObjectId parent;

    @BeforeEach
    void repositories(@LocalRepository Repository sourceRepository) throws IOException {
        source = sourceRepository;
        fileName = TestCommits.name();
        content = Generators.letterStrings(10, 40).next().getBytes(UTF_8);
        parent = TestCommits.commit(source, null);
        try (ObjectInserter inserter = source.newObjectInserter()) {
            blob = inserter.insert(Constants.OBJ_BLOB, content);
            var tree = new TreeFormatter();
            tree.append(fileName, FileMode.REGULAR_FILE, blob);
            var ident = new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid");
            var builder = new CommitBuilder();
            builder.setTreeId(inserter.insert(tree));
            builder.setParentId(parent);
            builder.setAuthor(ident);
            builder.setCommitter(ident);
            builder.setMessage(Generators.letterStrings(3, 30).next());
            commit = inserter.insert(builder);
            inserter.flush();
        }
        TestCommits.setRef(source, GitIdentity.branchRef(TestCommits.name()), commit);
        var config = source.getConfig();
        // the configuration key by which a remote serves any commit by its id
        config.setBoolean("uploadpack", null, "allowAnySHA1InWant", true);
        config.save();
        cache = temp.resolve(TestCommits.name() + ".git");
        assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");
    }

    private Path looseObject(ObjectId id) {
        String name = id.name();
        return source.getDirectory().toPath().resolve("objects").resolve(name.substring(0, 2))
                .resolve(name.substring(2));
    }

    /** Stores the commit object alone in the cache, without its tree and its file, and without a pin. */
    private void storeCommitObjectOnly() throws IOException {
        try (Repository repository = openCache(); ObjectInserter inserter = repository.newObjectInserter()) {
            byte[] raw = source.open(commit, Constants.OBJ_COMMIT).getBytes();
            assertEquals(commit, inserter.insert(Constants.OBJ_COMMIT, raw), "the same commit object is stored");
            inserter.flush();
        }
    }

    private Repository openCache() throws IOException {
        return new FileRepositoryBuilder().setGitDir(cache.toFile()).setMustExist(true).build();
    }

    private GitResult<String> fetch() {
        return operations.fetchCommit(new GitFetchCommitInput(cache, source.getDirectory().toPath().toUri().toString(),
                commit.name(), RemotePolicy.localOnly(), null));
    }

    private GitResult<byte[]> read(ObjectId id, String path) {
        return operations.readFile(new ReadFileInput(cache, id.name(), path));
    }

    @Test
    @DisplayName("CORE-A-2: a repeated fetchCommit is not OK while the remote stays incomplete, and after OK from a complete remote the file is readable")
    void repeatedAfterAnIncompleteTransfer() throws Exception {
        Path removed = looseObject(blob);
        byte[] stored = Files.readAllBytes(removed);
        Files.delete(removed);
        var first = fetch();
        storeCommitObjectOnly();

        var second = fetch();
        boolean pinnedAfterSecond;
        try (Repository repository = openCache()) {
            pinnedAfterSecond = repository.exactRef(JGitRepositoryOperations.PINNED_REFS + commit.name()) != null;
        }
        // the file itself: an inserter of the open repository still knows the object and would write nothing
        Files.write(removed, stored);
        var third = fetch();
        var file = read(commit, fileName);

        assertAll(
                () -> assertNotEquals(GitOutcome.OK, first.outcome(), "an incomplete remote is not OK"),
                () -> assertNotEquals(GitOutcome.OK, second.outcome(),
                        "the commit object alone in the cache is not OK while the remote stays incomplete"),
                () -> assertFalse(pinnedAfterSecond, "an incomplete commit is not pinned"),
                () -> assertEquals(GitResult.ok(commit.name()), third, "a complete remote repairs the cache"),
                () -> assertEquals(GitOutcome.OK, file.outcome(),
                        "after OK the file is readable; detail: " + file.detail()),
                () -> assertArrayEquals(content, file.value(), "the file holds its content"));
    }

    @Test
    @DisplayName("CORE-A-2: the pin is the sign of a complete fetch: a pinned commit is answered without contact, one without a pin is fetched again")
    void pinDecides() throws Exception {
        assertEquals(GitOutcome.OK, fetch().outcome(), "the first fetch fills the cache");
        String pin = JGitRepositoryOperations.PINNED_REFS + commit.name();
        // an incomplete remote: contacting it for the commit would fail, so OK proves no contact
        Files.delete(looseObject(blob));

        var pinned = fetch();
        try (Repository repository = openCache()) {
            var delete = repository.updateRef(pin);
            delete.setForceUpdate(true);
            delete.delete();
            assertNull(repository.exactRef(pin), "the pin is gone, the objects stay");
        }
        var unpinned = fetch();

        try (Repository repository = openCache()) {
            var ref = repository.exactRef(pin);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, pinned.outcome(), "a pinned commit needs no remote"),
                    () -> assertEquals(GitOutcome.OK, unpinned.outcome(),
                            "the fetch finds the cache complete and pins the commit again; detail: "
                                    + unpinned.detail()),
                    () -> assertNotNull(ref, "the pin is written again"));
        }
    }

    @Test
    @DisplayName("CORE-A-10: the fetch of one commit brings its history, and readFile serves an ancestor")
    void historyComesAlong() throws Exception {
        assertEquals(GitOutcome.OK, fetch().outcome(), "the commit is fetched");

        try (Repository repository = openCache()) {
            assertAll(
                    () -> assertTrue(repository.getObjectDatabase().has(parent), "the parent is in the cache"),
                    () -> assertNull(repository.exactRef(JGitRepositoryOperations.PINNED_REFS + parent.name()),
                            "the parent has no pin of its own"),
                    () -> assertEquals(GitOutcome.PATH_NOT_FOUND, read(parent, fileName).outcome(),
                            "readFile reads the parent, which does not hold the file of its child"));
        }
    }
}
