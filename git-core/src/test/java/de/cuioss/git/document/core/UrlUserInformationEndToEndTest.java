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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.net.ssl.SSLContext;


import de.cuioss.git.document.core.RepositoryOperations.CloneInput;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.util.SystemReader;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * User information in the URL of a transport end to end (GDR-CORE-7, GDR-CORE-3): the JGit 8.0.0 HTTP transport talks
 * to a CUI MockWebServer over HTTPS whose certificate the JVM trusts, under the host {@value #ADMITTED_HOST} the policy
 * admits. The server asks every request for HTTP Basic authentication.
 * <p>
 * JGit 8.0.0 {@code TransportHttp.connect} starts with {@code authFromUri(currentUri)}: a URL with a user and a
 * password is sent as HTTP Basic authentication with the first request, before the provider of the call is asked. So a
 * fetch without credentials would be authenticated, and a push with the credentials of one user would be sent as
 * another. The tests assert that no request reaches the server at all.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@EnableMockWebServer(useHttps = true)
@ModuleDispatcher
@DisplayName("JGitRepositoryOperations: user information in the URL of a transport end to end")
class UrlUserInformationEndToEndTest {

    /** The host the policy admits: the mock server's own name. */
    private static final String ADMITTED_HOST = "localhost";

    /** The section of Git's URL rewriting, and its key: Git's vocabulary. */
    private static final String URL_SECTION = "url";

    private static final String INSTEAD_OF = "insteadOf";

    private static final String ORIGIN = "origin";

    /** The values asserted absent from details: distinct by construction. */
    private static final TypedGenerator<String> DISTINCT = GitGenerators.distinctTexts();

    /** Where the user information of the transport URL comes from. */
    enum Source {

        /** The URL of the remote in the configuration of the repository carries it. */
        CONFIGURED,

        /** A rewrite {@code url.<base>.insteadOf} adds it to a URL without one. */
        INSTEAD_OF
    }

    @TempDir
    Path temp;

    private final String urlUser = DISTINCT.next();
    private final String urlPassword = DISTINCT.next();

    private @Nullable TrustedServerCertificate trusted;

    @BeforeEach
    void trustServer(MockWebServer server, SSLContext context) {
        trusted = TrustedServerCertificate.trust(server, context);
    }

    @AfterEach
    void restoreTrust() {
        if (trusted != null) {
            trusted.close();
        }
    }

    /**
     * Asks every request for HTTP Basic authentication.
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
                return Optional.of(new MockResponse.Builder().code(401)
                        .addHeader("WWW-Authenticate", "Basic realm=\"git\"").build());
            }

            @Override
            public Optional<MockResponse> handlePost(RecordedRequest request) {
                return handleGet(request);
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET, HttpMethodMapper.POST);
            }
        };
    }

    private static String origin(MockWebServer server) {
        return "https://" + ADMITTED_HOST + ":" + server.getPort() + "/";
    }

    private String originWithUser(MockWebServer server) {
        return "https://" + urlUser + ":" + urlPassword + "@" + ADMITTED_HOST + ":" + server.getPort() + "/";
    }

    private static JGitRepositoryOperations operations(MockWebServer server) {
        return new JGitRepositoryOperations(
                RemotePolicy.httpsOrigin(URI.create("https://" + ADMITTED_HOST + ":" + server.getPort())));
    }

    /**
     * Creates a repository with one commit on a generated branch and the remote {@value #ORIGIN}, whose transport URL
     * carries user information from the given source.
     *
     * @return the root of the repository and the full name of its branch
     */
    private Fixture repository(MockWebServer server, Source source) throws Exception {
        Path root = temp.resolve(TestCommits.name());
        String branch = TestCommits.name();
        assertTrue(operations(server).init(root, branch).isOk(), "the repository is initialised");
        String ref = Constants.R_HEADS + branch;
        try (Repository repository = new FileRepositoryBuilder().setWorkTree(root.toFile()).setMustExist(true)
                     .build()) {
            TestCommits.commitOn(repository, ref);
            String path = TestCommits.name() + ".git";
            if (source == Source.CONFIGURED) {
                TestCommits.addRemote(repository, ORIGIN, originWithUser(server) + path);
            } else {
                TestCommits.addRemote(repository, ORIGIN, origin(server) + path);
                StoredConfig config = repository.getConfig();
                config.setString(URL_SECTION, originWithUser(server), INSTEAD_OF, origin(server));
                config.save();
            }
        }
        return new Fixture(root, ref);
    }

    private record Fixture(Path root, String ref) {
    }

    private static List<String> authorizations(MockWebServer server) throws InterruptedException {
        List<String> headers = new ArrayList<>();
        for (int index = 0; index < server.getRequestCount(); index++) {
            String header = server.takeRequest().getHeaders().get("Authorization");
            if (header != null) {
                headers.add(header);
            }
        }
        return headers;
    }

    private void assertRefusedBeforeContact(GitResult<?> result, MockWebServer server) throws InterruptedException {
        int requests = server.getRequestCount();
        List<String> authorizations = authorizations(server);
        String detail = Objects.requireNonNull(result.detail(), "a refusal carries a detail");
        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a transport URL with user information is refused; detail: " + detail),
                () -> assertEquals(List.of(), authorizations, "no request carries credentials"),
                () -> assertEquals(0, requests, "the refusal comes before the transport connects"),
                () -> assertTrue(detail.endsWith(": user information in the URL of the transport"),
                        "the detail names the rule: " + detail),
                () -> assertFalse(detail.contains(urlUser) || detail.contains(urlPassword),
                        "the detail carries no user information"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Source.class)
    @DisplayName("CORE-A-5: a fetch without credentials is not authenticated by the user information of the remote URL")
    void fetch(Source source, MockWebServer server) throws Exception {
        var fixture = repository(server, source);

        var result = operations(server).fetch(
                FetchInput.builder().root(fixture.root()).remote(ORIGIN).refSpecs(List.of()).build());

        assertRefusedBeforeContact(result, server);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Source.class)
    @DisplayName("CORE-A-5: a push with the credentials of the call is not sent as the user of the remote URL")
    void push(Source source, MockWebServer server) throws Exception {
        var fixture = repository(server, source);
        var credentials = new UsernamePasswordCredentialsProvider(DISTINCT.next(), DISTINCT.next());

        var result = operations(server).push(PushInput.builder().root(fixture.root()).remote(ORIGIN)
                .localRef(fixture.ref()).remoteRef(fixture.ref()).credentials(credentials).build());

        assertRefusedBeforeContact(result, server);
    }

    @ParameterizedTest(name = "credentials of the call: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("CORE-A-5: the fetch of a clone is not authenticated by user information a rewrite of the user configuration adds")
    void cloneIfMissing(boolean withCredentials, MockWebServer server) throws Exception {
        SystemReader.getInstance().getUserConfig().setString(URL_SECTION, originWithUser(server), INSTEAD_OF,
                origin(server));
        Path gitDir = temp.resolve(TestCommits.name() + ".git");
        var credentials = withCredentials
                ? new UsernamePasswordCredentialsProvider(DISTINCT.next(), DISTINCT.next()) : null;

        var result = operations(server).cloneIfMissing(CloneInput.builder().gitDir(gitDir)
                .url(origin(server) + TestCommits.name() + ".git").pushRefSpecs(List.of()).credentials(credentials)
                .build());

        assertRefusedBeforeContact(result, server);
        assertFalse(Files.exists(gitDir), "no clone is published");
    }
}
