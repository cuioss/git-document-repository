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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.SSLContext;


import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.core.RepositoryOperations.RefUpdate;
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
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.PacketLineOut;
import org.eclipse.jgit.transport.ReceivePack;
import org.eclipse.jgit.transport.RefAdvertiser;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A lost race of a leased push on a server built on JGit, over HTTPS (GDR-CORE-7). The CUI MockWebServer drives a
 * JGit 8.0.0 {@link ReceivePack} as {@code ReceivePackServlet} of {@code org.eclipse.jgit.http.server} does: one
 * request advertises the references ({@code sendAdvertisedRefs}), a second one receives the push on a new
 * {@code ReceivePack} without a bidirectional pipe ({@code setBiDirectionalPipe(false)}), which reads the references
 * again. The test changes the served reference between the two requests, as another client does that pushes first.
 * <p>
 * JGit 8.0.0 {@code ReceivePack.validateCommands} then answers the update of the stale old id with
 * {@code invalid old id sent} for a moved reference, {@code already exists} for one created meanwhile and
 * {@code no such ref} for one deleted meanwhile ({@code JGitText.invalidOldIdSent}, {@code refAlreadyExists},
 * {@code noSuchRef}).
 */
@HermeticGitConfiguration
@EnableGeneratorController
@EnableMockWebServer(useHttps = true)
@ModuleDispatcher
@DisplayName("JGitRepositoryOperations.push: a lost race on a JGit server over HTTPS")
class LostRaceOverHttpsTest {

    private static final String ADMITTED_HOST = "localhost";

    private static final String ORIGIN = "origin";

    private static final String RECEIVE_PACK = "git-receive-pack";

    @TempDir
    Path temp;

    private Repository served;

    /** What another client does to the served repository after the advertisement; {@code null} for nothing. */
    private @Nullable ServedChange betweenRequests;

    private @Nullable TrustedServerCertificate trusted;

    /** A change of the served repository. */
    @FunctionalInterface
    private interface ServedChange {

        void apply(Repository repository) throws IOException;
    }

    @BeforeEach
    void serve(MockWebServer server, SSLContext context) throws IOException {
        served = new FileRepositoryBuilder().setGitDir(temp.resolve(TestCommits.name() + ".git").toFile()).setBare()
                .build();
        served.create(true);
        // last, so that a failure above leaves the trust of the JVM as it was
        trusted = TrustedServerCertificate.trust(server, context);
    }

    @AfterEach
    void close() {
        // first, so that nothing below keeps the trust of the JVM from being restored
        if (trusted != null) {
            trusted.close();
        }
        served.close();
    }

    /**
     * Serves the smart HTTP protocol of a push: the advertisement of {@code info/refs} and the service
     * {@value #RECEIVE_PACK}.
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
                var out = new ByteArrayOutputStream();
                try {
                    var lines = new PacketLineOut(out);
                    lines.writeString("# service=" + RECEIVE_PACK + "\n");
                    lines.end();
                    new ReceivePack(served).sendAdvertisedRefs(new RefAdvertiser.PacketLineOutRefAdvertiser(lines));
                    if (betweenRequests != null) {
                        betweenRequests.apply(served);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return Optional.of(response(out, "application/x-" + RECEIVE_PACK + "-advertisement"));
            }

            @Override
            public Optional<MockResponse> handlePost(RecordedRequest request) {
                var out = new ByteArrayOutputStream();
                try (InputStream body = body(request)) {
                    var receive = new ReceivePack(served);
                    receive.setBiDirectionalPipe(false);
                    receive.receive(body, out, null);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return Optional.of(response(out, "application/x-" + RECEIVE_PACK + "-result"));
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET, HttpMethodMapper.POST);
            }
        };
    }

    private static InputStream body(RecordedRequest request) throws IOException {
        var raw = new ByteArrayInputStream(request.getBody() == null ? new byte[0] : request.getBody().toByteArray());
        return "gzip".equals(request.getHeaders().get("Content-Encoding")) ? new GZIPInputStream(raw) : raw;
    }

    private static MockResponse response(ByteArrayOutputStream body, String contentType) {
        return new MockResponse.Builder().code(200).addHeader("Content-Type", contentType)
                .body(new Buffer().write(body.toByteArray())).build();
    }

    private static JGitRepositoryOperations operations(MockWebServer server) {
        return new JGitRepositoryOperations(
                RemotePolicy.httpsOrigin(URI.create("https://" + ADMITTED_HOST + ":" + server.getPort())));
    }

    private static String url(MockWebServer server) {
        return "https://" + ADMITTED_HOST + ":" + server.getPort() + "/" + TestCommits.name() + ".git";
    }

    private static GitResult<RefUpdate> push(MockWebServer server, Repository client, String ref,
            @Nullable String lease) {
        return operations(server).push(PushInput.builder().root(client.getDirectory().toPath()).remote(ORIGIN)
                .localRef(ref).remoteRef(ref).expectedRemoteHead(lease).build());
    }

    /** Copies a commit of the client with its tree and file into the served repository, as an earlier push did. */
    private ObjectId servedCommit(Repository client, String ref) throws Exception {
        ObjectId commit = TestCommits.commitOn(client, ref);
        try (var walk = new RevWalk(client); var inserter = served.newObjectInserter();
             var reader = client.newObjectReader()) {
            var parsed = walk.parseCommit(commit);
            try (var tree = new TreeWalk(reader)) {
                tree.addTree(parsed.getTree());
                tree.setRecursive(true);
                while (tree.next()) {
                    inserter.insert(Constants.OBJ_BLOB, reader.open(tree.getObjectId(0)).getBytes());
                }
            }
            inserter.insert(Constants.OBJ_TREE, reader.open(parsed.getTree()).getBytes());
            inserter.insert(Constants.OBJ_COMMIT, reader.open(commit).getBytes());
            inserter.flush();
        }
        TestCommits.setRef(served, ref, commit);
        return commit;
    }

    @Test
    @DisplayName("CORE-A-8: a leased push whose reference another client moved after the advertisement is LEASE_REFUSED, and accepted without the race")
    void referenceMoved(MockWebServer server, @LocalRepository Repository client) throws Exception {
        TestCommits.addRemote(client, ORIGIN, url(server));
        String ref = Constants.R_HEADS + TestCommits.name();
        ObjectId remoteHead = servedCommit(client, ref);
        ObjectId next = TestCommits.commitOn(client, ref);
        ObjectId other = TestCommits.commit(served, remoteHead);
        betweenRequests = repository -> TestCommits.setRef(repository, ref, other);

        var raced = push(server, client, ref, remoteHead.name());
        betweenRequests = null;
        TestCommits.setRef(served, ref, remoteHead);
        var retried = push(server, client, ref, remoteHead.name());

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.LEASE_REFUSED, ref), raced,
                        "the moved reference is a lost race"),
                () -> assertEquals(GitOutcome.OK, retried.outcome(),
                        "without the race the push is accepted; detail: " + retried.detail()),
                () -> assertEquals(next, served.exactRef(ref).getObjectId(), "the served reference moved"));
    }

    @Test
    @DisplayName("CORE-A-8: a leased push whose reference another client deleted after the advertisement is LEASE_REFUSED")
    void referenceDeleted(MockWebServer server, @LocalRepository Repository client) throws Exception {
        TestCommits.addRemote(client, ORIGIN, url(server));
        String ref = Constants.R_HEADS + TestCommits.name();
        ObjectId remoteHead = servedCommit(client, ref);
        TestCommits.commitOn(client, ref);
        betweenRequests = repository -> {
            var delete = repository.updateRef(ref);
            delete.setForceUpdate(true);
            delete.delete();
        };

        var raced = push(server, client, ref, remoteHead.name());

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.LEASE_REFUSED, ref), raced,
                        "the deleted reference is a lost race"),
                () -> assertNull(served.exactRef(ref), "the served reference stays deleted"));
    }

    @Test
    @DisplayName("CORE-A-8: a leased push of a new reference another client created after the advertisement is LEASE_REFUSED")
    void referenceCreated(MockWebServer server, @LocalRepository Repository client) throws Exception {
        TestCommits.addRemote(client, ORIGIN, url(server));
        String ref = Constants.R_HEADS + TestCommits.name();
        TestCommits.commitOn(client, ref);
        ObjectId other = TestCommits.commit(served, null);
        betweenRequests = repository -> TestCommits.setRef(repository, ref, other);

        var raced = push(server, client, ref, ObjectId.zeroId().name());

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.LEASE_REFUSED, ref), raced,
                        "the created reference is a lost race"),
                () -> assertEquals(other, served.exactRef(ref).getObjectId(),
                        "the served reference stays where the other client put it"));
    }

    @Test
    @DisplayName("CORE-A-8: a plain push that loses the same race stays REJECTED")
    void plainPushStaysRejected(MockWebServer server, @LocalRepository Repository client) throws Exception {
        TestCommits.addRemote(client, ORIGIN, url(server));
        String ref = Constants.R_HEADS + TestCommits.name();
        ObjectId remoteHead = servedCommit(client, ref);
        TestCommits.commitOn(client, ref);
        ObjectId other = TestCommits.commit(served, remoteHead);
        betweenRequests = repository -> TestCommits.setRef(repository, ref, other);

        var raced = push(server, client, ref, null);

        assertAll(
                () -> assertEquals(GitOutcome.REJECTED, raced.outcome(), "a plain push carries no lease"),
                () -> assertEquals(other, served.exactRef(ref).getObjectId(), "the served reference is unchanged"));
    }
}
