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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;


import de.cuioss.git.document.core.RepositoryOperations.CloneInput;
import de.cuioss.git.document.core.RepositoryOperations.FetchInput;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput;
import de.cuioss.git.document.core.RepositoryOperations.Identity;
import de.cuioss.git.document.core.RepositoryOperations.PushInput;
import de.cuioss.git.document.core.RepositoryOperations.ReadFileInput;
import de.cuioss.git.document.core.RepositoryOperations.RefUpdate;
import de.cuioss.git.document.core.RepositoryOperations.RepositoryInfo;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The builders of the value records of {@link RepositoryOperations} build the value the canonical constructor builds,
 * the records copy their lists, the constructors refuse a missing required component, and {@link GitResult} keeps a
 * value for a success and a detail for a non-success. Every value is generated;
 * the component names the refusal tests assert are contract vocabulary rather than test data.
 */
@EnableGeneratorController
@DisplayName("RepositoryOperations value records")
class RepositoryOperationsRecordsTest {

    /** The values asserted absent from a rendering: distinct by construction and found in no text by chance. */
    private final TypedGenerator<String> distinctTexts = GitGenerators.distinctTexts();

    private static String text() {
        return Generators.letterStrings(1, 20).next();
    }

    private static Path path() {
        return Path.of(text());
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0L, 1_900_000_000L).next());
    }

    private static Identity identity() {
        return new Identity(text(), text());
    }

    private static CredentialsProvider credentials() {
        var credential = GitGenerators.credentials().next();
        return new UsernamePasswordCredentialsProvider(credential.username(), credential.token());
    }

    @Test
    @DisplayName("the fetch-commit input builder builds the constructor value")
    void gitFetchCommitInput() {
        var cache = path();
        var url = text();
        var commit = text();
        var policy = RemotePolicy.httpsOrigin(URI.create("https://" + text() + ".example.invalid"));

        var credentials = credentials();

        var built = GitFetchCommitInput.builder().cache(cache).url(url).commit(commit).policy(policy).build();
        var withCredentials = GitFetchCommitInput.builder().cache(cache).url(url).commit(commit).policy(policy)
                .credentials(credentials).build();

        assertAll(
                () -> assertEquals(new GitFetchCommitInput(cache, url, commit, policy, null), built,
                        "the builder builds the same input, without credentials unless given"),
                () -> assertNull(built.credentials(), "credentials are optional"),
                () -> assertEquals(new GitFetchCommitInput(cache, url, commit, policy, credentials), withCredentials,
                        "the builder builds the same input with credentials"),
                () -> assertSame(credentials, withCredentials.credentials(), "the credentials of the call"));
    }

    @Test
    @DisplayName("GDR-NFR-3: no string form of an input that takes credentials, or of its builder, renders them or the URL's user information")
    void noStringFormRendersCredentials() {
        // distinct value: found in no other part of a rendering
        var secret = distinctTexts.next();
        var url = "https://" + secret + "@" + text().toLowerCase(Locale.ROOT) + ".example.invalid/" + text() + ".git";
        var telling = new UsernamePasswordCredentialsProvider(secret, secret) {

            @Override
            public String toString() {
                return secret;
            }
        };
        var forms = List.of(
                new FetchInput(path(), text(), List.of(), telling, false).toString(),
                FetchInput.builder().root(path()).remote(text()).refSpecs(List.of()).credentials(telling).toString(),
                new PushInput(path(), text(), text(), text(), null, telling).toString(),
                PushInput.builder().root(path()).remote(text()).credentials(telling).toString(),
                new CloneInput(path(), url, List.of(), telling, false).toString(),
                CloneInput.builder().gitDir(path()).url(url).credentials(telling).toString(),
                new GitFetchCommitInput(path(), url, text(), RemotePolicy.localOnly(), telling).toString(),
                GitFetchCommitInput.builder().cache(path()).url(url).credentials(telling).toString(),
                // a URL where the name of a remote belongs
                new FetchInput(path(), url, List.of(), null, false).toString(),
                new PushInput(path(), url, text(), text(), null, null).toString());

        assertAll(forms.stream().<Executable>map(form -> () -> assertFalse(form.contains(secret), form)));
    }

    @Test
    @DisplayName("GDR-CORE-21, GDR-NFR-3: the fetch-commit input renders neither its credentials nor whether it has any")
    void gitFetchCommitInputRendersNoCredentials() {
        // distinct value: found in no other part of the rendering
        var secret = distinctTexts.next();
        var cache = path();
        var commit = text();
        var url = "https://" + text().toLowerCase(Locale.ROOT) + ".example.invalid/" + text() + ".git";
        var telling = new UsernamePasswordCredentialsProvider(secret, secret) {

            @Override
            public String toString() {
                return secret;
            }
        };

        var rendered = new GitFetchCommitInput(cache, url, commit, RemotePolicy.localOnly(), telling).toString();

        assertAll(
                () -> assertFalse(rendered.contains(secret), "no credential is rendered"),
                () -> assertEquals(new GitFetchCommitInput(cache, url, commit, RemotePolicy.localOnly(), null)
                        .toString(), rendered, "the rendering is that of the input without credentials"));
    }

    @Test
    @DisplayName("GDR-NFR-3: the fetch-commit input renders its URL without user information and query")
    void gitFetchCommitInputRendersNoSecret() {
        var credential = GitGenerators.credentials().next();
        // distinct values: their marker occurs in no other part of the rendering, so a removed token or query cannot
        // reappear through it
        var token = distinctTexts.next();
        var query = distinctTexts.next();
        var host = text().toLowerCase(Locale.ROOT) + ".example.invalid";
        var repositoryPath = text();
        var cache = path();
        var commit = text();
        var url = "https://" + credential.username() + ":" + token + "@" + host + "/" + repositoryPath
                + ".git?access_token=" + query;
        var input = new GitFetchCommitInput(cache, url, commit, RemotePolicy.localOnly(), null);

        var rendered = input.toString();

        assertAll(
                () -> assertTrue(rendered.contains(host), "the host is rendered"),
                () -> assertTrue(rendered.contains(cache.toString()), "the cache is rendered"),
                () -> assertTrue(rendered.contains(commit), "the commit is rendered"),
                () -> assertFalse(rendered.contains(token), "no token is rendered"),
                () -> assertFalse(rendered.contains("@"), "no user information is rendered"),
                () -> assertFalse(rendered.contains(query), "no query is rendered"));
    }

    @Test
    @DisplayName("GDR-NFR-3: the fetch-commit input renders no user information of a URL with an upper-case scheme")
    void gitFetchCommitInputUpperCaseSchemeRendersNoSecret() {
        // distinct values: their marker occurs in no other part of the rendering, so neither can appear through it
        var user = distinctTexts.next();
        var token = distinctTexts.next();
        var cache = path();
        var commit = text();
        var url = "HTTPS://" + user + ":" + token + "@" + text().toLowerCase(Locale.ROOT) + ".example.invalid/"
                + text() + ".git";
        var input = new GitFetchCommitInput(cache, url, commit, RemotePolicy.localOnly(), null);

        var rendered = input.toString();

        assertAll(
                () -> assertFalse(rendered.contains(token), "no token is rendered"),
                () -> assertFalse(rendered.contains(user), "no user is rendered"),
                () -> assertFalse(rendered.contains("@"), "no user information is rendered"),
                () -> assertTrue(rendered.contains(JGitRepositoryOperations.NOT_A_URL),
                        "the URL JGit parses as a local path is rendered as not a URL"),
                () -> assertTrue(rendered.contains(cache.toString()), "the cache is rendered"),
                () -> assertTrue(rendered.contains(commit), "the commit is rendered"));
    }

    @Test
    @DisplayName("GDR-NFR-3: a local path is rendered as it is")
    void gitFetchCommitInputRendersLocalPath() {
        var local = "/" + text() + "/" + text() + ".git";
        var input = new GitFetchCommitInput(path(), local, text(), RemotePolicy.localOnly(), null);

        var rendered = input.toString();

        assertTrue(rendered.contains("url=" + local + "]"), "the local path is the rendered URL");
    }

    @Test
    @DisplayName("the fetch-commit input builder refuses a missing cache, and the read input a missing path")
    void cacheInputsRefuseMissingComponents() {
        var builder = GitFetchCommitInput.builder().url(text()).commit(text()).policy(RemotePolicy.localOnly());
        var readCache = path();
        var readCommit = text();

        assertAll(
                () -> assertEquals("cache", assertThrows(NullPointerException.class, builder::build,
                        "the builder names the missing cache").getMessage(), "the refusal names the missing cache"),
                () -> assertEquals("path", assertThrows(NullPointerException.class,
                                () -> new ReadFileInput(readCache, readCommit, null), "a read without path is refused").getMessage(),
                        "the refusal names the missing path"));
    }

    @Test
    @DisplayName("the repository info builder builds the constructor value")
    void repositoryInfo() {
        var worktreeRoot = path();
        var gitDir = path();
        var commonDir = path();
        var head = text();
        var branch = text();
        var linked = Generators.booleans().next();

        var built = RepositoryInfo.builder().worktreeRoot(worktreeRoot).gitDir(gitDir).commonDir(commonDir).head(head)
                .branch(branch).linked(linked).build();

        assertEquals(new RepositoryInfo(worktreeRoot, gitDir, commonDir, head, branch, linked), built,
                "the builder builds the same repository facts");
    }

    @Test
    @DisplayName("the commit info builder builds the constructor value and copies the parents")
    void gitCommitInfo() {
        var id = text();
        var parents = new ArrayList<>(List.of(text()));
        var author = identity();
        var authoredAt = instant();
        var committer = identity();
        var committedAt = instant();
        var message = text();

        var built = GitCommitInfo.builder().id(id).parents(parents).author(author).authoredAt(authoredAt)
                .committer(committer).committedAt(committedAt).message(message).build();
        var constructed = new GitCommitInfo(id, parents, author, authoredAt, committer, committedAt, message);
        parents.add(text());

        assertAll(
                () -> assertEquals(constructed, built, "the builder builds the same commit facts"),
                () -> assertEquals(1, built.parents().size(), "a later change of the list does not reach the record"));
    }

    @Test
    @DisplayName("the fetch input builder builds the constructor value, without pruning unless asked")
    void fetchInput() {
        var root = path();
        var remote = text();
        var refSpecs = List.of(text());
        var credentials = credentials();

        var built = FetchInput.builder().root(root).remote(remote).refSpecs(refSpecs).credentials(credentials).build();
        var pruning = FetchInput.builder().root(root).remote(remote).refSpecs(refSpecs).credentials(credentials)
                .prune(true).build();

        assertAll(
                () -> assertEquals(new FetchInput(root, remote, refSpecs, credentials, false), built,
                        "the builder builds the same input"),
                () -> assertFalse(built.prune(), "no pruning by default"),
                () -> assertEquals(new FetchInput(root, remote, refSpecs, credentials, true), pruning,
                        "the builder sets the pruning"));
    }

    @Test
    @DisplayName("the push input builder builds the constructor value")
    void pushInput() {
        var root = path();
        var remote = text();
        var localRef = text();
        var remoteRef = text();
        var expectedRemoteHead = text();
        var credentials = credentials();

        var built = PushInput.builder().root(root).remote(remote).localRef(localRef).remoteRef(remoteRef)
                .expectedRemoteHead(expectedRemoteHead).credentials(credentials).build();

        assertEquals(new PushInput(root, remote, localRef, remoteRef, expectedRemoteHead, credentials), built,
                "the builder builds the same input");
    }

    @Test
    @DisplayName("the clone input builder builds the constructor value and renders no URL")
    void cloneInput() {
        var gitDir = path();
        // two distinct values: the user of the URL and the user handed to the credentials provider
        var urlUser = distinctTexts.next();
        var providerUser = distinctTexts.next();
        var url = "https://" + urlUser + "@" + text() + ".example.invalid/" + text() + ".git";
        var pushRefSpecs = List.of(text());
        CredentialsProvider credentials = new UsernamePasswordCredentialsProvider(providerUser,
                GitGenerators.credentials().next().token());

        var built = CloneInput.builder().gitDir(gitDir).url(url).pushRefSpecs(pushRefSpecs).credentials(credentials)
                .build();

        var rendered = built.toString();
        assertAll(
                () -> assertEquals(new CloneInput(gitDir, url, pushRefSpecs, credentials, false), built,
                        "the builder builds the same input"),
                () -> assertFalse(rendered.contains(url), "the rendering carries no URL"),
                () -> assertFalse(rendered.contains(urlUser), "the rendering carries no user of the URL"),
                () -> assertFalse(rendered.contains(providerUser),
                        "the rendering carries no user of the credentials provider"));
    }

    @Test
    @DisplayName("the ref update builder builds the constructor value")
    void refUpdate() {
        var ref = text();
        var oldId = text();
        var newId = text();
        var status = text();

        var built = RefUpdate.builder().ref(ref).oldId(oldId).newId(newId).status(status).build();

        assertEquals(new RefUpdate(ref, oldId, newId, status), built, "the builder builds the same ref update");
    }

    @Test
    @DisplayName("GDR-GEN-3: a success carries no detail, with or without a value")
    void successCarriesNoDetail() {
        var value = text();
        var detail = text();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new GitResult<>(GitOutcome.OK, value, detail),
                        "a success with a value and a detail is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new GitResult<>(GitOutcome.OK, null, detail),
                        "a success without a value but with a detail is refused"),
                () -> assertTrue(new GitResult<>(GitOutcome.OK, null, null).isOk(),
                        "a success without a value and without a detail is valid"),
                () -> assertNull(GitResult.ok(value).detail(), "ok(value) builds a success without a detail"));
    }

    @Test
    @DisplayName("GDR-GEN-3: a non-success carries no value but always a detail")
    void nonSuccessCarriesNoValue() {
        var value = text();
        var detail = text();

        var result = GitResult.<String>of(GitOutcome.NOT_FOUND, detail);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new GitResult<>(GitOutcome.NOT_FOUND, value, detail),
                        "a non-success with a value is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new GitResult<>(GitOutcome.NOT_FOUND, null, " "),
                        "a non-success with a blank detail is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> GitResult.of(GitOutcome.OK, detail),
                        "of(...) builds no success"),
                () -> assertNull(result.value(), "of(...) builds a non-success without a value"),
                () -> assertEquals(detail, result.detail(), "of(...) keeps the detail"),
                () -> assertFalse(result.isOk(), "the non-success is no success"));
    }

    @Test
    @DisplayName("a missing required component is refused by name")
    void refusesMissingComponents() {
        var fetch = FetchInput.builder().remote(text()).refSpecs(List.of());
        var push = PushInput.builder().root(path()).remote(text()).remoteRef(text());
        var clone = CloneInput.builder().gitDir(path()).url(text());
        var info = RepositoryInfo.builder().gitDir(path());

        assertAll(
                () -> assertEquals("root", assertThrows(NullPointerException.class, fetch::build,
                        "a fetch without repository is refused").getMessage(), "the refusal names the root"),
                () -> assertEquals("localRef", assertThrows(NullPointerException.class, push::build,
                        "a push without local reference is refused").getMessage(), "the refusal names the local ref"),
                () -> assertEquals("pushRefSpecs", assertThrows(NullPointerException.class, clone::build,
                                "a clone without push refspecs is refused").getMessage(),
                        "the refusal names the push refspecs"),
                () -> assertEquals("commonDir", assertThrows(NullPointerException.class, info::build,
                                "repository facts without common directory are refused").getMessage(),
                        "the refusal names the common directory"));
    }
}
