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

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.CredentialItem;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.HttpConfig;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The certificate check of a transport end to end (GDR-CORE-2, GDR-CORE-21): the JGit 8.0.0 HTTP transport talks to a
 * CUI MockWebServer over HTTPS whose generated certificate the JVM does not trust, under the host
 * {@value #ADMITTED_HOST} the policy admits. The server asks every request for HTTP Basic authentication, so a
 * transport that accepted the certificate would send the credentials of the call.
 * <p>
 * JGit 8.0.0 switches the check off in two ways: {@code http.sslVerify=false} of the Git configuration
 * ({@code HttpConfig.isSslVerify}), and a {@link CredentialsProvider} that answers its question to trust the
 * certificate with yes ({@code TransportHttp.trustInsecureSslConnection}), an answer it may write into the
 * configuration of the repository or of the user. The tests assert that neither reaches the server with a request, and
 * that no configuration is written.
 * <p>
 * The class installs a reader with a user configuration file of its own on top of the hermetic one, so a written user
 * configuration is seen; it runs isolated because the reader is global.
 */
@Isolated
@HermeticGitConfiguration
@EnableGeneratorController
@EnableMockWebServer(useHttps = true)
@ModuleDispatcher
@DisplayName("JGitRepositoryOperations: the certificate check of a transport end to end")
class CertificateCheckEndToEndTest {

    /** The host the policy admits: the mock server's own name. */
    private static final String ADMITTED_HOST = "localhost";

    private static final String ORIGIN = "origin";

    private static final TypedGenerator<String> DISTINCT = GitGenerators.distinctTexts();

    /** The answers JGit 8.0.0 offers a provider that is asked to trust a certificate. */
    enum Trust {

        /** For this operation only. */
        NOW,

        /** For the repository: written into its configuration. */
        FOR_REPOSITORY,

        /** Always: written into the user configuration. */
        ALWAYS
    }

    @TempDir
    Path temp;

    private SystemReader previous;
    private Path userConfiguration;

    @BeforeEach
    void installUserConfiguration() throws IOException {
        userConfiguration = Files.createFile(temp.resolve(TestCommits.name() + ".gitconfig"));
        previous = SystemReader.getInstance();
        SystemReader.setInstance(new SystemReader.Delegate(previous) {

            @Override
            public FileBasedConfig openUserConfig(Config parent, FS fs) {
                return new FileBasedConfig(parent, userConfiguration.toFile(), fs);
            }
        });
    }

    @AfterEach
    void restoreReader() {
        SystemReader.setInstance(previous);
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

    /**
     * A provider that holds credentials and answers every question to trust a certificate with the given answer, as
     * an implementation that confirms whatever it is asked does.
     */
    private static final class TrustingProvider extends CredentialsProvider {

        private final Trust trust;
        private final String user = DISTINCT.next();
        private final String password = DISTINCT.next();
        private boolean askedToTrust;

        TrustingProvider(Trust trust) {
            this.trust = trust;
        }

        @Override
        public boolean isInteractive() {
            return false;
        }

        @Override
        public boolean supports(CredentialItem... items) {
            return true;
        }

        @Override
        public boolean get(URIish uri, CredentialItem... items) {
            // JGit 8.0.0 TransportHttp.constructSslTrustItems asks in this order: now, for the repository, always
            int question = 0;
            for (CredentialItem item : items) {
                switch (item) {
                    case CredentialItem.YesNoType answer -> {
                        askedToTrust = true;
                        answer.setValue(question == trust.ordinal());
                        question++;
                    }
                    case CredentialItem.Username name -> name.setValue(user);
                    case CredentialItem.Password secret -> secret.setValue(password.toCharArray());
                    default -> {
                        // an informational message carries no answer
                    }
                }
            }
            return true;
        }
    }

    private static String repositoryUrl(MockWebServer server) {
        return "https://" + ADMITTED_HOST + ":" + server.getPort() + "/" + TestCommits.name() + ".git";
    }

    private static RemotePolicy policy(MockWebServer server) {
        return RemotePolicy.httpsOrigin(URI.create("https://" + ADMITTED_HOST + ":" + server.getPort()));
    }

    private static void switchCheckOff(Repository repository) throws IOException {
        var config = repository.getConfig();
        config.setBoolean(HttpConfig.HTTP, null, HttpConfig.SSL_VERIFY_KEY, false);
        config.save();
    }

    private static Repository open(Path gitDir) throws IOException {
        return new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
    }

    private Path cache(JGitRepositoryOperations operations) {
        Path cache = temp.resolve(TestCommits.name() + ".git");
        assertTrue(operations.initCache(cache).isOk(), "the cache repository is initialised");
        return cache;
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

    private static void assertNothingSent(GitResult<?> result, MockWebServer server) throws InterruptedException {
        List<String> authorizations = authorizations(server);
        assertAll(
                () -> assertEquals(List.of(), authorizations,
                        "no request carries credentials to a server whose certificate is not trusted"),
                () -> assertEquals(GitOutcome.UNREACHABLE, result.outcome(),
                        "the transport fails at the certificate; detail: " + result.detail()));
    }

    private static String commitId() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    @Test
    @DisplayName("CORE-A-7: fetchCommit verifies the certificate although the configuration of the cache sets http.sslVerify=false")
    void fetchCommitIgnoresConfiguration(MockWebServer server) throws Exception {
        var operations = new JGitRepositoryOperations(RemotePolicy.localOnly());
        Path cache = cache(operations);
        try (Repository repository = open(cache)) {
            switchCheckOff(repository);
        }
        var credentials = new UsernamePasswordCredentialsProvider(DISTINCT.next(), DISTINCT.next());

        var result = operations.fetchCommit(
                new GitFetchCommitInput(cache, repositoryUrl(server), commitId(), policy(server), credentials));

        assertNothingSent(result, server);
    }

    @Test
    @DisplayName("CORE-A-7: fetchCommit verifies the certificate although the user configuration sets http.sslVerify=false")
    void fetchCommitIgnoresUserConfiguration(MockWebServer server) throws Exception {
        Files.writeString(userConfiguration, "[http]\n\tsslVerify = false\n");
        var operations = new JGitRepositoryOperations(RemotePolicy.localOnly());
        Path cache = cache(operations);
        var credentials = new UsernamePasswordCredentialsProvider(DISTINCT.next(), DISTINCT.next());

        var result = operations.fetchCommit(
                new GitFetchCommitInput(cache, repositoryUrl(server), commitId(), policy(server), credentials));

        assertNothingSent(result, server);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Trust.class)
    @DisplayName("CORE-A-7: a provider that would trust the certificate is not asked, and no configuration is written")
    void providerIsNotAskedToTrust(Trust trust, MockWebServer server) throws Exception {
        var operations = new JGitRepositoryOperations(RemotePolicy.localOnly());
        Path cache = cache(operations);
        String repositoryConfiguration = Files.readString(cache.resolve(Constants.CONFIG));
        var provider = new TrustingProvider(trust);

        var result = operations.fetchCommit(
                new GitFetchCommitInput(cache, repositoryUrl(server), commitId(), policy(server), provider));

        assertNothingSent(result, server);
        assertAll(
                () -> assertFalse(provider.askedToTrust, "the provider is not asked to trust a certificate"),
                () -> assertEquals(repositoryConfiguration, Files.readString(cache.resolve(Constants.CONFIG)),
                        "the configuration of the repository is unchanged"),
                () -> assertEquals("", Files.readString(userConfiguration), "the user configuration is unchanged"));
    }

    @Test
    @DisplayName("CORE-A-7: fetch and push of a named remote verify the certificate although the repository sets http.sslVerify=false")
    void namedRemoteIgnoresConfiguration(MockWebServer server) throws Exception {
        var operations = new JGitRepositoryOperations(policy(server));
        Path root = temp.resolve(TestCommits.name());
        String branch = TestCommits.name();
        assertTrue(operations.init(root, branch).isOk(), "the repository is initialised");
        String ref = Constants.R_HEADS + branch;
        try (Repository repository = new FileRepositoryBuilder().setWorkTree(root.toFile()).setMustExist(true)
                     .build()) {
            TestCommits.commitOn(repository, ref);
            TestCommits.addRemote(repository, ORIGIN, repositoryUrl(server));
            switchCheckOff(repository);
        }

        var fetched = operations.fetch(FetchInput.builder().root(root).remote(ORIGIN).refSpecs(List.of())
                .credentials(new TrustingProvider(Trust.NOW)).build());
        var pushed = operations.push(PushInput.builder().root(root).remote(ORIGIN).localRef(ref).remoteRef(ref)
                .credentials(new TrustingProvider(Trust.NOW)).build());

        List<String> authorizations = authorizations(server);
        assertAll(
                () -> assertEquals(List.of(), authorizations, "no request carries credentials"),
                () -> assertEquals(GitOutcome.UNREACHABLE, fetched.outcome(),
                        "the fetch fails at the certificate; detail: " + fetched.detail()),
                () -> assertEquals(GitOutcome.UNREACHABLE, pushed.outcome(),
                        "the push fails at the certificate; detail: " + pushed.detail()));
    }
}
