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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;


import de.cuioss.git.document.core.RepositoryOperations.CloneInput;
import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.core.RepositoryOperations.ReadFileInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * An invalid Git configuration under the operations that create or open a repository themselves (GDR-CORE-1,
 * GDR-CORE-3, GDR-CORE-8): {@code init}, {@code cloneIfMissing}, {@code initCache}, {@code fetchCommit} and
 * {@code readFile}. JGit 8.0.0 {@code Config} reads a value when it is asked for and throws
 * {@link IllegalArgumentException} for one outside its type or range; a {@code config} file it cannot parse fails the
 * opening of the repository. Each ends {@link GitOutcome#FAILED}, never as an exception, and names no value.
 * <p>
 * The names of git's files, sections and keys are git's vocabulary and kept as literals.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("JGitRepositoryOperations: an invalid Git configuration ends in a result")
class GitConfigurationFailuresTest {

    /** What is wrong with the {@code config} file of the repository. */
    enum Damage {

        /** {@code core.bare} holds a value that is no boolean. */
        INVALID_BOOLEAN("[core]\n\trepositoryformatversion = 0\n\tbare = maybe\n"),

        /** {@code core.repositoryformatversion} holds a value that is no number. */
        INVALID_NUMBER("[core]\n\trepositoryformatversion = none\n\tbare = true\n"),

        /** {@code http.postBuffer} holds a value beyond the range of an {@code int}: read by a transport only. */
        OUT_OF_RANGE("[core]\n\trepositoryformatversion = 0\n\tbare = true\n[http]\n\tpostBuffer = 4g\n"),

        /** The file as a whole is no configuration: a section header that never ends. */
        NO_CONFIGURATION("[core\n\tbare = true\n");

        private final String content;

        Damage(String content) {
            this.content = content;
        }
    }

    @TempDir
    Path temp;

    private final JGitRepositoryOperations operations = new JGitRepositoryOperations(RemotePolicy.localOnly());

    /** Creates a bare repository with one commit and then replaces its {@code config} file. */
    private Path damagedBare(Damage damage) throws IOException {
        return damagedBareWithCommit(damage).gitDir();
    }

    private Damaged damagedBareWithCommit(Damage damage) throws IOException {
        Path gitDir = temp.resolve(TestCommits.name() + ".git");
        ObjectId commit;
        try (Repository repository = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setBare().build()) {
            repository.create(true);
            commit = TestCommits.commitOn(repository, Constants.R_HEADS + TestCommits.name());
        }
        Files.writeString(gitDir.resolve(Constants.CONFIG), damage.content);
        return new Damaged(gitDir, commit);
    }

    private record Damaged(Path gitDir, ObjectId commit) {
    }

    private static void assertFailed(GitResult<?> result, String operation) {
        assertEquals(GitOutcome.FAILED, result.outcome(), operation + " ends FAILED; detail: " + result.detail());
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Damage.class, names = {"INVALID_NUMBER", "NO_CONFIGURATION"})
    @DisplayName("CORE-A-3: init of a root whose repository has an invalid configuration is FAILED")
    void init(Damage damage) throws Exception {
        Path root = temp.resolve(TestCommits.name());
        try (Repository repository = new FileRepositoryBuilder().setWorkTree(root.toFile()).build()) {
            repository.create(false);
        }
        Files.writeString(root.resolve(Constants.DOT_GIT).resolve(Constants.CONFIG),
                damage.content.replace("bare = true", "bare = false"));

        var result = assertDoesNotThrow(() -> operations.init(root, TestCommits.name()), "init returns a result");

        assertFailed(result, "init");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Damage.class, names = {"INVALID_BOOLEAN", "INVALID_NUMBER", "NO_CONFIGURATION"})
    @DisplayName("CORE-A-3: cloneIfMissing onto a clone with an invalid configuration is FAILED")
    void cloneIfMissing(Damage damage) throws Exception {
        Path gitDir = damagedBare(damage);
        var input = CloneInput.builder().gitDir(gitDir).url(temp.resolve(TestCommits.name()).toString())
                .pushRefSpecs(List.of()).build();

        var result = assertDoesNotThrow(() -> operations.cloneIfMissing(input), "cloneIfMissing returns a result");

        assertFailed(result, "cloneIfMissing");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Damage.class, names = {"INVALID_BOOLEAN", "INVALID_NUMBER", "NO_CONFIGURATION"})
    @DisplayName("CORE-A-3: initCache of a cache with an invalid configuration is FAILED")
    void initCache(Damage damage) throws Exception {
        Path cache = damagedBare(damage);

        var result = assertDoesNotThrow(() -> operations.initCache(cache), "initCache returns a result");

        assertFailed(result, "initCache");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Damage.class)
    @DisplayName("CORE-A-3: fetchCommit into a cache with an invalid configuration is FAILED")
    void fetchCommit(Damage damage) throws Exception {
        Path cache = damagedBare(damage);
        // never contacted: the configuration fails before a connection is opened
        var policy = RemotePolicy.httpsOrigin(URI.create("https://example.invalid"));
        var input = new GitFetchCommitInput(cache, "https://example.invalid/" + TestCommits.name() + ".git",
                Generators.strings("0123456789abcdef", 40, 40).next(), policy, null);

        var result = assertDoesNotThrow(() -> operations.fetchCommit(input), "fetchCommit returns a result");

        assertFailed(result, "fetchCommit");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Damage.class, names = {"INVALID_NUMBER", "NO_CONFIGURATION"})
    @DisplayName("CORE-A-4: readFile of a cache with an invalid configuration is FAILED, not an invalid path")
    void readFileOfDamagedCache(Damage damage) throws Exception {
        var damaged = damagedBareWithCommit(damage);
        var input = new ReadFileInput(damaged.gitDir(), damaged.commit().name(), TestCommits.name());

        var result = assertDoesNotThrow(() -> operations.readFile(input), "readFile returns a result");

        assertFailed(result, "readFile");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", " ", "/leading", "trailing/", "double//slash", "./current", "parent/../sibling", ".."})
    @DisplayName("CORE-A-4: readFile of an invalid path is NOT_FOUND naming the field, in a sound and in a damaged cache alike")
    void readFileOfInvalidPath(String path) throws Exception {
        Path sound = temp.resolve(TestCommits.name() + ".git");
        assertTrue(operations.initCache(sound).isOk(), "the cache repository is initialised");
        Path damaged = damagedBare(Damage.NO_CONFIGURATION);
        String commit = Generators.strings("0123456789abcdef", 40, 40).next();
        var expected = GitResult.<byte[]>of(GitOutcome.NOT_FOUND, "path: not a valid path");

        var inSound = operations.readFile(new ReadFileInput(sound, commit, path));
        var inDamaged = operations.readFile(new ReadFileInput(damaged, commit, path));

        assertAll(
                () -> assertEquals(expected, inSound, "the path is refused in a sound cache"),
                () -> assertEquals(expected, inDamaged, "the path is refused before the repository is opened"));
    }
}
