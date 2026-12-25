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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;


import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The {@code remoteRef} of a push (GDR-CORE-7). JGit 8.0.0 {@code Transport.findRemoteRefUpdatesFor} completes a
 * destination that does not start with {@code refs/} ({@code main} becomes {@code refs/heads/main}) and then looks the
 * lease up under the completed name, while the lease was stored under the name the caller gave: the push would run
 * without its lease. So a {@code remoteRef} that is no valid reference name below {@code refs/} is refused before the
 * transport.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("JGitRepositoryOperations.push: the remote reference")
class PushRemoteRefTest {

    private static final String ORIGIN = "origin";

    /** The detail of the refusal: the field and the rule, never the value (GDR-NFR-3). */
    private static final String REFUSED = "remoteRef: not a valid reference name below refs/";

    private final JGitRepositoryOperations operations = new JGitRepositoryOperations(RemotePolicy.localOnly());

    private static Path dir(Repository repository) {
        return repository.getDirectory().toPath();
    }

    private static @Nullable ObjectId refId(Repository repository, String ref) throws Exception {
        var found = repository.exactRef(ref);
        return found == null ? null : found.getObjectId();
    }

    private static PushInput push(Repository client, String localRef, String remoteRef, @Nullable String lease) {
        return PushInput.builder().root(dir(client)).remote(ORIGIN).localRef(localRef).remoteRef(remoteRef)
                .expectedRemoteHead(lease).build();
    }

    @Test
    @DisplayName("CORE-A-1: a leased push to a short remoteRef whose lease does not hold is refused naming the field, and the remote is unchanged")
    void shortNameWithStaleLease(@Remote LocalRemote remote, @LocalRepository Repository client) throws Exception {
        TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
        String branch = TestCommits.name();
        String ref = Constants.R_HEADS + branch;
        ObjectId remoteHead = TestCommits.commitOn(remote.repository(), ref);
        assertTrue(operations.fetch(FetchInput.builder().root(dir(client)).remote(ORIGIN).refSpecs(List.of()).build())
                .isOk(), "the client fetches the remote head");
        TestCommits.setRef(client, ref, remoteHead);
        TestCommits.commitOn(client, ref);
        ObjectId stale = TestCommits.commit(client, null);

        var withFullName = operations.push(push(client, ref, ref, stale.name()));
        var withShortName = operations.push(push(client, ref, branch, stale.name()));
        var plainShortName = operations.push(push(client, ref, branch, null));

        assertAll(
                () -> assertEquals(GitOutcome.LEASE_REFUSED, withFullName.outcome(),
                        "the lease does not hold under the full name"),
                () -> assertEquals(GitResult.of(GitOutcome.REFUSED_BY_POLICY, REFUSED), withShortName,
                        "the short name is refused naming the field"),
                () -> assertEquals(GitResult.of(GitOutcome.REFUSED_BY_POLICY, REFUSED), plainShortName,
                        "a plain push to a short name is refused as well"),
                () -> assertEquals(remoteHead, refId(remote.repository(), ref), "the remote is unchanged"));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", " ", "HEAD", "heads/topic", "refs/", "refs/heads/", "refs/heads/..", "refs/../topic",
            "refs/heads/a..b", "refs/heads/topic.lock", "refs/heads/with space", "/refs/heads/topic",
            "refs/heads/topic/", "Refs/heads/topic"})
    @DisplayName("CORE-A-1: a remoteRef that is no valid reference name below refs/ is refused before the transport, never naming the value")
    void invalidNames(String remoteRef, @Remote LocalRemote remote, @LocalRepository Repository client)
            throws Exception {
        TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
        String ref = Constants.R_HEADS + TestCommits.name();
        TestCommits.commitOn(client, ref);

        var result = operations.push(push(client, ref, remoteRef, null));

        assertAll(
                () -> assertEquals(GitResult.of(GitOutcome.REFUSED_BY_POLICY, REFUSED), result,
                        "the name is refused naming the field"),
                // the detail is the constant rule, so it carries no value: of the values here it holds "refs/" alone,
                // which is the prefix the rule names
                () -> assertFalse(!remoteRef.isBlank() && !"refs/".equals(remoteRef)
                        && Objects.requireNonNull(result.detail()).contains(remoteRef),
                        "the detail does not carry the value"),
                () -> assertEquals(List.of(), remote.repository().getRefDatabase().getRefs(),
                        "the remote received no reference"));
    }

    @Test
    @DisplayName("CORE-A-1: a full name below refs/ outside refs/heads/ is pushed")
    void fullNameOutsideHeads(@Remote LocalRemote remote, @LocalRepository Repository client) throws Exception {
        TestCommits.addRemote(client, ORIGIN, remote.uri().toString());
        String ref = Constants.R_HEADS + TestCommits.name();
        ObjectId commit = TestCommits.commitOn(client, ref);
        String remoteRef = "refs/drafts/" + TestCommits.name();

        var result = operations.push(push(client, ref, remoteRef, null));

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the push succeeds; detail: " + result.detail()),
                () -> assertEquals(commit, refId(remote.repository(), remoteRef), "the remote holds the reference"),
                () -> assertNull(refId(remote.repository(), ref), "no other reference was written"));
    }
}
