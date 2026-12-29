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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.RepositoryOperations.CloneInput;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The two calls a caller fetches reference by reference with, after the fetch of every reference failed:
 * {@link RepositoryOperations#advertised(FetchInput)}, the references a remote advertises that a fetch would ask
 * for, and a clone created without its fetch ({@link CloneInput#unfetched()}). Against the {@code git-testing} local
 * remote: the listing names the branches without writing anything, a clone without its fetch holds its remote and no
 * reference, and one branch is then fetched alone.
 * <p>
 * Names are generated; the reference prefixes and the specifications are the vocabulary of Git and kept as literals.
 */
@EnableGeneratorController
@HermeticGitConfiguration
@DisplayName("RepositoryOperations: advertised references and a clone without its fetch")
class AdvertisedReferencesTest {

    private static final String ORIGIN = "origin";

    private static final String HEADS_SPEC = "+refs/heads/*:refs/fetched/heads/*";

    @TempDir
    Path temp;

    private final JGitRepositoryOperations operations = new JGitRepositoryOperations(RemotePolicy.localOnly());

    private static Repository open(Path gitDir) throws IOException {
        return new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
    }

    private static FetchInput fetch(Path gitDir, String... refSpecs) {
        return FetchInput.builder().root(gitDir).remote(ORIGIN).refSpecs(List.of(refSpecs)).build();
    }

    @Test
    @DisplayName("the references a fetch would ask for are listed by name with their id, and nothing is written")
    void listsWhatAFetchWouldAskFor(@Remote LocalRemote remote, @LocalRepository Repository client)
            throws Exception {
        var source = remote.repository();
        var first = Constants.R_HEADS + "a" + TestCommits.name();
        var second = Constants.R_HEADS + "b" + TestCommits.name();
        var tag = Constants.R_TAGS + TestCommits.name();
        var firstId = TestCommits.commitOn(source, first);
        var secondId = TestCommits.commitOn(source, second);
        TestCommits.setRef(source, tag, firstId);
        TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
        var gitDir = client.getDirectory().toPath();
        var before = client.getRefDatabase().getRefs().stream().map(Ref::getName).toList();

        var heads = operations.advertised(fetch(gitDir, HEADS_SPEC));
        var one = operations.advertised(fetch(gitDir, "+" + second + ":" + second));
        var none = operations.advertised(fetch(gitDir, "+refs/notes/*:refs/notes/*"));
        var unknown = operations.advertised(FetchInput.builder().root(gitDir).remote(TestCommits.name())
                .refSpecs(List.of(HEADS_SPEC)).build());
        var plain = operations.advertised(fetch(temp, HEADS_SPEC));
        var without = operations.advertised(fetch(gitDir, HEADS_SPEC, "^" + first));
        var configured = operations.advertised(fetch(gitDir));

        assertAll(
                () -> assertEquals(Map.of(first, firstId.name(), second, secondId.name()), heads.value(),
                        "the branches, without the tag and without HEAD"),
                () -> assertEquals(List.of(first, second),
                        List.copyOf(Objects.requireNonNull(heads.value()).keySet()), "sorted by name"),
                () -> assertEquals(Map.of(second, secondId.name()), one.value(), "one named reference"),
                () -> assertEquals(Map.of(), none.value(), "none for a specification no reference matches"),
                () -> assertEquals(Map.of(second, secondId.name()), without.value(),
                        "a branch a negative specification names is left out, as a fetch leaves it out"),
                () -> assertEquals(Map.of(first, firstId.name(), second, secondId.name()), configured.value(),
                        "no specification of the call: the branches the remote is configured to fetch"),
                () -> assertEquals(GitOutcome.OK, none.outcome(), "which is a success"),
                () -> assertEquals(GitOutcome.NOT_FOUND, unknown.outcome(), "an unknown remote, as for a fetch"),
                () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, plain.outcome(), "a plain directory, as for a fetch"),
                () -> assertEquals(before, client.getRefDatabase().getRefs().stream().map(Ref::getName).toList(),
                        "nothing was written"));
    }

    @Test
    @DisplayName("a clone without its fetch is configured and holds no reference, and each branch is then fetched alone")
    void cloneWithoutFetchThenBranchByBranch(@Remote LocalRemote remote) throws Exception {
        var source = remote.repository();
        var first = Constants.R_HEADS + "a" + TestCommits.name();
        var second = Constants.R_HEADS + "b" + TestCommits.name();
        var firstId = TestCommits.commitOn(source, first);
        var secondId = TestCommits.commitOn(source, second);
        var gitDir = temp.resolve(TestCommits.name() + ".git");

        var unfetched = operations.cloneIfMissing(CloneInput.builder().gitDir(gitDir).url(remote.uri().toString())
                .pushRefSpecs(List.of()).unfetched(true).build());
        List<String> created;
        boolean marked;
        try (Repository clone = open(gitDir)) {
            created = clone.getRefDatabase().getRefsByPrefix(Constants.R_REFS).stream().map(Ref::getName).toList();
            marked = clone.getConfig().getBoolean(CloneInput.UNFETCHED_SECTION, CloneInput.UNFETCHED_KEY, false);
        }
        var advertised = operations.advertised(fetch(gitDir, HEADS_SPEC));
        var ofFirst = operations.fetch(fetch(gitDir, "+" + first + ":refs/fetched/heads/x"));

        try (Repository clone = open(gitDir)) {
            assertAll(
                    () -> assertEquals(GitOutcome.OK, unfetched.outcome(),
                            () -> "the clone without its fetch is created: " + unfetched.detail()),
                    () -> assertEquals(List.of(), created, "without a reference"),
                    () -> assertTrue(marked, "and its configuration tells that it was not fetched"),
                    () -> assertEquals(Map.of(first, firstId.name(), second, secondId.name()), advertised.value(),
                            "its remote is configured, and both branches are advertised"),
                    () -> assertEquals(GitOutcome.OK, ofFirst.outcome(),
                            () -> "one branch is fetched alone: " + ofFirst.detail()),
                    () -> assertEquals(firstId, clone.exactRef("refs/fetched/heads/x").getObjectId(),
                            "to its commit"),
                    () -> assertNull(clone.exactRef(second), "and the other one is not fetched"),
                    () -> assertTrue(Files.isDirectory(gitDir), "the clone stays"));
        }
    }
}
