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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.net.ssl.SSLContext;


import de.cuioss.git.document.core.JGitRepositoryOperations.ForeignDirectories;
import de.cuioss.git.document.core.RepositoryOperations.CloneInput;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import okio.Buffer;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * A transfer over HTTP takes a server of the smart protocol only (GDR-CORE-7): the JGit 8.0.0 HTTP transport talks to
 * a CUI MockWebServer over HTTPS that serves the files of a bare repository as a plain web server does, the listing of
 * {@code info/refs} as {@code text/plain}. JGit 8.0.0 {@code TransportHttp.getConnection} answers such a server by
 * walking its objects ({@code WalkFetchConnection}); the operations refuse it at the reply to the first request, before
 * an object is asked for.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@EnableMockWebServer(useHttps = true)
@ModuleDispatcher
@Timeout(60)
@DisplayName("JGitRepositoryOperations: an HTTP server that does not speak the smart protocol")
class SmartHttpOnlyEndToEndTest {

    private static final String ADMITTED_HOST = "localhost";

    private static final String ORIGIN = "origin";

    private static final String INFO_REFS = "/info/refs";

    /** A repository path the server redirects from, to {@link #REDIRECT_TARGET}. */
    private static final String REDIRECTING = "/redirecting.git";

    /**
     * Where the server redirects to: JGit 8.0.0 {@code TransportHttp.redirect} takes the part before
     * {@code info/refs} as the new URL of the transport, so the next request names the service of a push in its path.
     */
    private static final String REDIRECT_TARGET = "/service=git-receive-pack/info/refs?service=git-upload-pack";

    @TempDir
    Path temp;

    private Repository served;

    private ObjectId servedCommit;

    private String branch;

    private TrustedServerCertificate trusted;

    /** The paths the server was asked for, below the repository. */
    private final List<String> asked = new CopyOnWriteArrayList<>();

    @BeforeEach
    void serve(MockWebServer server, SSLContext context) throws IOException {
        served = new FileRepositoryBuilder().setGitDir(temp.resolve(TestCommits.name() + ".git").toFile()).setBare()
                .build();
        served.create(true);
        branch = Constants.R_HEADS + TestCommits.name();
        servedCommit = TestCommits.commitOn(served, branch);
        // last, so that a failure above leaves the trust of the JVM as it was
        trusted = TrustedServerCertificate.trust(server, context);
    }

    @AfterEach
    void close() {
        if (trusted != null) {
            trusted.close();
        }
        served.close();
    }

    /**
     * Serves the repository as files: the listing of its references for {@code info/refs}, as
     * {@code git update-server-info} writes it, and every other path from the repository directory, 404 for a file it
     * does not hold.
     *
     * @return the dispatcher of the mock server
     */
    ModuleDispatcherElement getModuleDispatcher() {
        return new ModuleDispatcherElement() {

            @Override
            public String getBaseUrl() {
                return "/";
            }

            @Override
            public Optional<MockResponse> handleGet(RecordedRequest request) {
                String path = request.getUrl().encodedPath();
                String below = path.substring(path.indexOf('/', 1));
                asked.add(below);
                if (path.startsWith(REDIRECTING + "/")) {
                    return Optional.of(new MockResponse.Builder().code(301)
                            .addHeader("Location", String.valueOf(request.getUrl().resolve(REDIRECT_TARGET))).build());
                }
                try {
                    if (INFO_REFS.equals(below)) {
                        return Optional.of(file("text/plain", listing()));
                    }
                    Path file = served.getDirectory().toPath().resolve(below.substring(1));
                    return Optional.of(Files.isRegularFile(file)
                            ? file("application/octet-stream", Files.readAllBytes(file))
                            : new MockResponse.Builder().code(404).build());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET);
            }
        };
    }

    private static MockResponse file(String type, byte[] content) {
        return new MockResponse.Builder().code(200).addHeader("Content-Type", type)
                .body(new Buffer().write(content)).build();
    }

    /** One line per reference: its id, a tab and its name. */
    private byte[] listing() throws IOException {
        var lines = new StringBuilder();
        for (Ref ref : served.getRefDatabase().getRefsByPrefix(Constants.R_REFS)) {
            lines.append(ref.getObjectId().name()).append('\t').append(ref.getName()).append('\n');
        }
        return lines.toString().getBytes(UTF_8);
    }

    private static RemotePolicy policy(MockWebServer server) {
        return RemotePolicy.httpsOrigin(URI.create("https://" + ADMITTED_HOST + ":" + server.getPort()));
    }

    private static JGitRepositoryOperations operations(MockWebServer server) {
        Duration deadline = Duration.ofMinutes(5);
        return new JGitRepositoryOperations(policy(server), ForeignDirectories.REFUSED, OwnDirectory.FILE_SYSTEM,
                deadline, deadline);
    }

    private static String url(MockWebServer server) {
        return "https://" + ADMITTED_HOST + ":" + server.getPort() + "/" + TestCommits.name() + ".git";
    }

    private void assertRefused(GitResult<?> result, String url) {
        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.REFUSED_BY_POLICY,
                                url + JGitRepositoryOperations.NOT_SMART_HTTP), result,
                        "the server is refused, the detail naming the URL of the transport and the rule"),
                () -> assertEquals(List.of(INFO_REFS), List.copyOf(asked),
                        "the server was asked for its references and for no object"));
    }

    @Test
    @DisplayName("GDR-CORE-7: a fetch is refused also after a redirect to a path that names the service of a push")
    void fetchAfterARedirectIsRefused(MockWebServer server, @LocalRepository Repository client) throws Exception {
        String url = "https://" + ADMITTED_HOST + ":" + server.getPort() + REDIRECTING;
        TestCommits.addRemote(client, ORIGIN, url);

        var result = operations(server).fetch(FetchInput.builder().root(client.getDirectory().toPath())
                .remote(ORIGIN).refSpecs(JGitRepositoryOperations.MIRROR_FETCH_REF_SPECS).build());

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.REFUSED_BY_POLICY,
                                url + JGitRepositoryOperations.NOT_SMART_HTTP), result,
                        "the server is refused, the detail naming the URL of the transport and the rule"),
                () -> assertEquals(List.of(INFO_REFS, INFO_REFS), List.copyOf(asked),
                        "the server was asked for its references at both paths and for no object"),
                () -> assertNull(client.exactRef(branch), "nothing was fetched"));
    }

    @Test
    @DisplayName("GDR-CORE-7: a fetch from a server without the smart protocol is refused before an object is read")
    void fetchIsRefused(MockWebServer server, @LocalRepository Repository client) throws Exception {
        String url = url(server);
        TestCommits.addRemote(client, ORIGIN, url);

        var result = operations(server).fetch(FetchInput.builder().root(client.getDirectory().toPath())
                .remote(ORIGIN).refSpecs(JGitRepositoryOperations.MIRROR_FETCH_REF_SPECS).build());

        assertRefused(result, url);
        assertNull(client.exactRef(branch), "no reference was written");
    }

    @Test
    @DisplayName("GDR-CORE-8: a clone from a server without the smart protocol is refused and leaves no directory")
    void cloneIsRefused(MockWebServer server) throws Exception {
        String url = url(server);
        Path parent = Files.createDirectory(temp.resolve(TestCommits.name()));
        Path gitDir = parent.resolve(TestCommits.name() + ".git");

        var result = operations(server).cloneIfMissing(
                CloneInput.builder().gitDir(gitDir).url(url).pushRefSpecs(List.of()).build());

        assertRefused(result, url);
        try (var entries = Files.list(parent)) {
            assertEquals(List.of(), entries.toList(), "neither the clone nor its staging directory exists");
        }
    }

    @Test
    @DisplayName("GDR-CORE-3: a fetchCommit from a server without the smart protocol is refused and leaves no pin")
    void fetchCommitIsRefused(MockWebServer server) throws Exception {
        String url = url(server);
        Path cache = temp.resolve(TestCommits.name() + ".git");
        var operations = operations(server);
        assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");

        var result = operations.fetchCommit(GitFetchCommitInput.builder().cache(cache).url(url)
                .commit(servedCommit.name()).policy(policy(server)).build());

        assertRefused(result, url);
        try (Repository cached = new FileRepositoryBuilder().setGitDir(cache.toFile()).setMustExist(true).build()) {
            assertAll(
                    () -> assertNull(cached.exactRef(JGitRepositoryOperations.PINNED_REFS + servedCommit.name()),
                            "the commit has no pin"),
                    () -> assertFalse(cached.getObjectDatabase().has(servedCommit),
                            "the commit was not fetched"));
        }
    }
}
