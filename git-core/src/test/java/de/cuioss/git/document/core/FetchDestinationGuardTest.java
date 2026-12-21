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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;


import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryOperations.RefUpdate;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteConfig;
import org.eclipse.jgit.transport.Transport;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The guard of {@link JGitRepositoryOperations#fetch(FetchInput)} on explicit fetch destinations (GDR-CORE-7). JGit
 * 8.0.0 {@code FetchProcess} checks a destination only where it expands a wildcard ({@code expandWildcard}) or follows
 * a tag ({@code wantTag}); {@code expandSingle} passes an explicit one to {@code want} unchecked, and
 * {@code RefDirectory.fileFor} resolves the name as it is. So a destination that climbs out of {@code refs/} is
 * written beside it, and the destination {@code HEAD} moves the branch {@code HEAD} points to; the nested class
 * {@code JGitAlone} shows both with JGit's own fetch. Names and contents are generated; reference prefixes and the
 * names of git's own files are git's vocabulary and kept as literals.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("JGitRepositoryOperations: the guard on explicit fetch destinations")
class FetchDestinationGuardTest {

    /** The remote name the operations and the fixtures use: git's own default. */
    private static final String ORIGIN = "origin";

    /** The detail of a refused destination of the input. */
    private static final String REFUSED_INPUT = "refSpecs: not a fetch to a valid reference below refs/";

    /** The detail of a refused destination of the remote's configuration. */
    private static final String REFUSED_CONFIGURED = "configured refSpecs: not a fetch to a valid reference below refs/";

    private JGitRepositoryOperations operations;

    @BeforeEach
    void createOperations() {
        operations = new JGitRepositoryOperations(RemotePolicy.localOnly());
    }

    private static Path dir(Repository repository) {
        return repository.getDirectory().toPath();
    }

    private static FetchInput fetch(Repository client, List<String> refSpecs) {
        return FetchInput.builder().root(dir(client)).remote(ORIGIN).refSpecs(refSpecs).build();
    }

    /** Every regular file below the git directory with its content, by its path relative to that directory. */
    private static Map<String, String> files(Repository repository) throws IOException {
        Path gitDir = dir(repository);
        var files = new TreeMap<String, String>();
        try (Stream<Path> walk = Files.walk(gitDir)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(gitDir.relativize(file).toString(), HexFormat.of().formatHex(Files.readAllBytes(file)));
            }
        }
        return files;
    }

    /** Whether the calling thread is inside JGit's {@code Transport.open}, of any of its signatures. */
    private static boolean openingTransport() {
        return StackWalker.getInstance().walk(frames -> frames.anyMatch(frame ->
                Transport.class.getName().equals(frame.getClassName()) && "open".equals(frame.getMethodName())));
    }

    /** Replaces the fetch reference specifications of the remote with the given ones. */
    private static void configureFetch(Repository client, String... specs) throws IOException, URISyntaxException {
        StoredConfig config = client.getConfig();
        var remote = new RemoteConfig(config, ORIGIN);
        remote.setFetchRefSpecs(Stream.of(specs).map(RefSpec::new).toList());
        remote.update(config);
        config.save();
    }

    /**
     * The destinations no fetch may write: each climbs out of {@code refs/}, names a file of the git directory, or is
     * no valid reference name. {@code {n}} stands for a generated name.
     */
    static Stream<String> hostileDestinations() {
        return Stream.of("refs/../{n}", "refs/heads/../../{n}", "refs/heads/../../../{n}", "config", "HEAD",
                "FETCH_HEAD", "packed-refs", "{n}", "objects/{n}", "refs/heads/{n}.lock", "refs/heads/{n}..{n}",
                "refs/heads/.{n}");
    }

    @Nested
    @DisplayName("the premise: JGit's own fetch writes an explicit destination it does not check")
    class JGitAlone {

        @Test
        @DisplayName("JGit 8.0.0 alone writes a destination that climbs out of refs/ beside it")
        void climbingDestinationWritten(@Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            ObjectId commit = TestCommits.commitOn(remote.repository(), branch);
            var escaped = TestCommits.name();

            try (Git git = Git.wrap(client)) {
                git.fetch().setRemote(ORIGIN).setRefSpecs(branch + ":refs/../" + escaped).call();
            }

            Path written = dir(client).resolve(escaped);
            assertAll(
                    () -> assertTrue(Files.isRegularFile(written), "the file beside refs/ is written"),
                    () -> assertEquals(commit.name(), Files.readString(written).strip(),
                            "it holds the id the remote advertised"));
        }

        @Test
        @DisplayName("JGit 8.0.0 alone writes the destination HEAD to the branch HEAD points to")
        void headDestinationWritten(@Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            ObjectId commit = TestCommits.commitOn(remote.repository(), branch);
            var headTarget = Objects.requireNonNull(client.exactRef(Constants.HEAD)).getTarget().getName();
            assertNull(client.exactRef(headTarget), "the branch HEAD points to does not exist yet");

            try (Git git = Git.wrap(client)) {
                git.fetch().setRemote(ORIGIN).setRefSpecs("+" + branch + ":" + Constants.HEAD).call();
            }

            assertEquals(commit, Objects.requireNonNull(client.exactRef(headTarget)).getObjectId(),
                    "the branch HEAD points to holds the remote's commit");
        }
    }

    @Nested
    @DisplayName("a hostile explicit destination")
    class Hostile {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.cuioss.git.document.core.FetchDestinationGuardTest#hostileDestinations")
        @DisplayName("GDR-CORE-7: an explicit destination of the input outside refs/ or of no valid name is refused and writes nothing")
        void refusedFromInput(String shape, @Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            TestCommits.commitOn(remote.repository(), branch);
            var destination = shape.replace("{n}", TestCommits.name());
            var before = files(client);

            var plain = operations.fetch(fetch(client, List.of(branch + ":" + destination)));
            var forced = operations.fetch(fetch(client, List.of("+" + branch + ":" + destination)));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, plain.outcome(), "the fetch is refused"),
                    () -> assertEquals(REFUSED_INPUT, plain.detail(), "the detail names the field, not the value"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, forced.outcome(), "the forced fetch is refused"),
                    () -> assertEquals(REFUSED_INPUT, forced.detail(), "the detail names the field, not the value"),
                    () -> assertEquals(before, files(client), "no file of the git directory is written or changed"));
        }

        @Test
        @DisplayName("GDR-CORE-7: a destination that climbs out of refs/ writes no file beside the git directory's own")
        void climbingDestinationWritesNothing(@Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            TestCommits.commitOn(remote.repository(), branch);
            var escaped = TestCommits.name();

            var fetched = operations.fetch(fetch(client, List.of(branch + ":refs/../" + escaped)));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetched.outcome(), "the fetch is refused"),
                    () -> assertFalse(Files.exists(dir(client).resolve(escaped)),
                            "nothing is written beside refs/, where the destination resolves to"),
                    () -> assertFalse(Files.exists(dir(client).resolve(Constants.FETCH_HEAD)),
                            "the refusal precedes the transport, so no FETCH_HEAD is written"));
        }

        @Test
        @DisplayName("GDR-CORE-7: HEAD as a destination is refused, and neither HEAD nor its branch is written")
        void headRefused(@Remote LocalRemote remote, @LocalRepository Repository client) throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            TestCommits.commitOn(remote.repository(), branch);
            var headTarget = Objects.requireNonNull(client.exactRef(Constants.HEAD)).getTarget().getName();
            var before = files(client);

            var fetched = operations.fetch(fetch(client, List.of("+" + branch + ":" + Constants.HEAD)));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetched.outcome(), "the fetch is refused"),
                    () -> assertEquals(REFUSED_INPUT, fetched.detail(), "the detail names the field"),
                    // JGit 8.0.0 would write the fetched commit to the branch the symbolic HEAD points to
                    () -> assertNull(client.exactRef(headTarget), "the branch HEAD points to is not created"),
                    () -> assertEquals(before, files(client), "no file of the git directory is written or changed"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.cuioss.git.document.core.FetchDestinationGuardTest#hostileDestinations")
        @DisplayName("GDR-CORE-7: with no specification in the input, a hostile configured destination is refused and writes nothing")
        void refusedFromConfiguration(String shape, @Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            TestCommits.commitOn(remote.repository(), branch);
            configureFetch(client, "+" + Constants.R_HEADS + "*:" + Constants.R_REMOTES + ORIGIN + "/*",
                    "+" + branch + ":" + shape.replace("{n}", TestCommits.name()));
            var before = files(client);

            var fetched = operations.fetch(fetch(client, List.of()));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetched.outcome(), "the fetch is refused"),
                    () -> assertEquals(REFUSED_CONFIGURED, fetched.detail(),
                            "the detail names the configuration, not the value"),
                    () -> assertEquals(before, files(client), "no file of the git directory is written or changed"));
        }

        @Test
        @DisplayName("GDR-CORE-7: a hostile configured destination JGit would add to a requested source is refused")
        void refusedWhenAddedToRequested(@Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            TestCommits.commitOn(remote.repository(), branch);
            // JGit 8.0.0 Transport.fetch adds, for a requested specification, the first configured one with a
            // destination whose source equals the requested one's
            configureFetch(client, branch + ":refs/../" + TestCommits.name());
            var before = files(client);

            var fetched = operations.fetch(fetch(client, List.of(branch)));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetched.outcome(), "the fetch is refused"),
                    () -> assertEquals(REFUSED_CONFIGURED, fetched.detail(), "the detail names the configuration"),
                    () -> assertEquals(before, files(client), "no file of the git directory is written or changed"));
        }

        @Test
        @DisplayName("GDR-CORE-7: a hostile destination saved to the configuration after the check, while JGit opens the transport, is not written")
        void configuredAfterTheCheck(@Remote LocalRemote remote, @LocalRepository Repository client) throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            var commit = TestCommits.commitOn(remote.repository(), branch);
            var checked = "+" + Constants.R_HEADS + "*:" + Constants.R_REMOTES + ORIGIN + "/*";
            var tracking = Constants.R_REMOTES + ORIGIN + "/" + Repository.shortenRefName(branch);
            configureFetch(client, checked);
            var outside = TestCommits.name();
            var saved = new AtomicBoolean();
            var previous = SystemReader.getInstance();
            // JGit 8.0.0 Transport.open(Repository, String) reads the remote from FileRepository.getConfig(), which asks
            // the SystemReader for the user configuration and then reloads a repository configuration saved since its
            // last read. The specification saved here is the first, so the reference would be written through it.
            SystemReader.setInstance(new SystemReader.Delegate(previous) {

                @Override
                public StoredConfig getUserConfig() throws ConfigInvalidException, IOException {
                    if (openingTransport() && saved.compareAndSet(false, true)) {
                        try {
                            configureFetch(client, "+" + branch + ":refs/../" + outside, checked);
                        } catch (URISyntaxException e) {
                            throw new IOException(e);
                        }
                    }
                    return super.getUserConfig();
                }
            });

            GitResult<List<RefUpdate>> fetched;
            try {
                fetched = operations.fetch(fetch(client, List.of()));
            } finally {
                SystemReader.setInstance(previous);
            }

            assertAll(
                    () -> assertTrue(saved.get(), "the configuration was saved while JGit opened the transport"),
                    () -> assertEquals(GitOutcome.OK, fetched.outcome(), "the fetch runs on the checked configuration"),
                    () -> assertFalse(Files.exists(dir(client).resolve(outside)),
                            "the destination saved after the check is not written"),
                    () -> assertEquals(commit, Objects.requireNonNull(client.exactRef(tracking)).getObjectId(),
                            "the reference is written through the checked specification"));
        }

        @Test
        @DisplayName("GDR-CORE-7: of the configured specifications of a requested source, the first with a destination is checked")
        void firstConfiguredWithADestinationRefused(@Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            TestCommits.commitOn(remote.repository(), branch);
            // JGit 8.0.0 Transport.fetch passes over a configured specification without a destination
            configureFetch(client, branch, branch + ":refs/../" + TestCommits.name(),
                    branch + ":refs/remotes/origin/" + TestCommits.name());
            var before = files(client);

            var fetched = operations.fetch(fetch(client, List.of(branch + ":refs/drafts/" + TestCommits.name())));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetched.outcome(), "the fetch is refused"),
                    () -> assertEquals(REFUSED_CONFIGURED, fetched.detail(), "the detail names the configuration"),
                    () -> assertEquals(before, files(client), "no file of the git directory is written or changed"));
        }
    }

    @Nested
    @DisplayName("every other specification behaves as before")
    class Unchanged {

        @Test
        @DisplayName("an explicit destination below refs/ of a valid name is written")
        void explicitValidDestination(@Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            ObjectId commit = TestCommits.commitOn(remote.repository(), branch);
            var destination = "refs/drafts/" + TestCommits.name();

            var fetched = operations.fetch(fetch(client, List.of(branch + ":" + destination)));

            var updates = Objects.requireNonNull(fetched.value(), "the fetch succeeds");
            assertAll(
                    () -> assertEquals(List.of(destination), updates.stream().map(RefUpdate::ref).toList(),
                            "the destination is the one update"),
                    () -> assertEquals(commit, Objects.requireNonNull(client.exactRef(destination)).getObjectId(),
                            "the destination holds the remote's commit"));
        }

        @Test
        @DisplayName("a wildcard specification is fetched, and a negative one leaves its source out")
        void wildcardAndNegative(@Remote LocalRemote remote, @LocalRepository Repository client) throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var kept = TestCommits.name();
            var skipped = TestCommits.name();
            ObjectId commit = TestCommits.commitOn(remote.repository(), GitIdentity.branchRef(kept));
            TestCommits.commitOn(remote.repository(), GitIdentity.branchRef(skipped));
            var namespace = "refs/mirrored/";

            var fetched = operations.fetch(fetch(client,
                    List.of("+" + Constants.R_HEADS + "*:" + namespace + "*", "^" + GitIdentity.branchRef(skipped))));

            var updates = Objects.requireNonNull(fetched.value(), "the fetch succeeds");
            assertAll(
                    () -> assertEquals(List.of(namespace + kept), updates.stream().map(RefUpdate::ref).toList(),
                            "only the source the negative specification does not match is fetched"),
                    () -> assertEquals(commit, Objects.requireNonNull(client.exactRef(namespace + kept)).getObjectId(),
                            "the wildcard destination holds the remote's commit"),
                    () -> assertNull(client.exactRef(namespace + skipped), "the negative source is not written"));
        }

        @Test
        @DisplayName("a wildcard destination that climbs out of refs/ is left to JGit, which drops each expanded one")
        void hostileWildcardDropped(@Remote LocalRemote remote, @LocalRepository Repository client) throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var name = TestCommits.name();
            TestCommits.commitOn(remote.repository(), GitIdentity.branchRef(name));

            // JGit 8.0.0 FetchProcess.expandWildcard drops an expanded destination that is no valid reference name
            // below refs/ ("Ignoring funny ref") and goes on; Transport.fetch adds the remote's configured
            // specification for the requested source, so its tracking reference is the one update
            var fetched = operations.fetch(fetch(client, List.of("+" + Constants.R_HEADS + "*:refs/../*")));

            var updates = Objects.requireNonNull(fetched.value(), "the fetch is not refused");
            assertAll(
                    () -> assertEquals(GitOutcome.OK, fetched.outcome(), "the fetch is not refused"),
                    () -> assertEquals(List.of(Constants.R_REMOTES + ORIGIN + "/" + name),
                            updates.stream().map(RefUpdate::ref).toList(),
                            "only the configured tracking reference is updated, none for the hostile destination"),
                    () -> assertFalse(Files.exists(dir(client).resolve(name)),
                            "nothing is written beside refs/, where the expanded destination resolves to"));
        }

        @Test
        @DisplayName("a source-only specification fetches the objects and writes no reference")
        void sourceOnly(@Remote LocalRemote remote, @LocalRepository Repository client) throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            ObjectId commit = TestCommits.commitOn(remote.repository(), branch);

            var fetched = operations.fetch(fetch(client, List.of(branch)));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, fetched.outcome(), "the fetch succeeds"),
                    () -> assertEquals(List.of(), fetched.value(), "no reference is updated"),
                    () -> assertTrue(client.getObjectDatabase().has(commit), "the commit is fetched"),
                    () -> assertNull(client.exactRef(branch), "no reference of the source's name is created"));
        }

        @Test
        @DisplayName("a hostile configured destination the fetch does not use does not refuse it")
        void unusedConfiguredDestination(@Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            var other = GitIdentity.branchRef(TestCommits.name());
            ObjectId commit = TestCommits.commitOn(remote.repository(), branch);
            TestCommits.commitOn(remote.repository(), other);
            var escaped = TestCommits.name();
            configureFetch(client, other + ":refs/../" + escaped);
            var destination = "refs/drafts/" + TestCommits.name();

            var fetched = operations.fetch(fetch(client, List.of(branch + ":" + destination)));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, fetched.outcome(),
                            "JGit adds a configured specification only for a requested source, so this one is unused"),
                    () -> assertNotNull(client.exactRef(destination), "the requested destination is written"),
                    () -> assertEquals(commit, Objects.requireNonNull(client.exactRef(destination)).getObjectId(),
                            "the destination holds the remote's commit"),
                    () -> assertFalse(Files.exists(dir(client).resolve(escaped)),
                            "the unused configured destination is not written"));
        }

        @Test
        @DisplayName("a hostile configured destination behind the one JGit adds does not refuse the fetch")
        void laterConfiguredDestinationUnused(@Remote LocalRemote remote, @LocalRepository Repository client)
                throws Exception {
            TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
            var branch = GitIdentity.branchRef(TestCommits.name());
            ObjectId commit = TestCommits.commitOn(remote.repository(), branch);
            var tracking = "refs/remotes/origin/" + TestCommits.name();
            var escaped = TestCommits.name();
            // JGit 8.0.0 Transport.fetch adds the first configured specification of the requested source and stops
            configureFetch(client, branch + ":" + tracking, branch + ":refs/../" + escaped);
            var destination = "refs/drafts/" + TestCommits.name();

            var fetched = operations.fetch(fetch(client, List.of(branch + ":" + destination)));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, fetched.outcome(), "the second configured one is never used"),
                    () -> assertEquals(commit, Objects.requireNonNull(client.exactRef(destination),
                                    "the requested destination is written").getObjectId(),
                            "the requested destination holds the remote's commit"),
                    // JGit 8.0.0 FetchProcess gives a remote reference to the first specification that matches it
                    () -> assertNull(client.exactRef(tracking),
                            "the requested specification takes the reference before the configured one JGit adds"),
                    () -> assertFalse(Files.exists(dir(client).resolve(escaped)),
                            "the second configured destination is not written"));
        }
    }
}
