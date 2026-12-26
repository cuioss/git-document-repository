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
package de.cuioss.git.document.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The main class of the signature verification (GDR-STORE-14) through {@link VerifySignatures#run}: exit code
 * {@code 0} for a reference whose commits all verify, {@code 1} with one line {@code <commit id> <reason>} per
 * unverified commit, {@code 2} for a usage error, an argument that is no valid path, an unreadable allowed-signers file,
 * an unknown reference, a directory that is no repository and a history behind a shallow boundary; nothing printed
 * carries key text, a principal or a path. A commit outside the paths of its key (GDR-STORE-26) is printed as
 * {@code OUTSIDE_PATHS} like any other unverified commit.
 * <p>
 * Principals, paths, contents and pseudonyms are generated; the exit codes, the reasons and the printed details are the
 * specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@DisplayName("VerifySignatures (GDR-STORE-14)")
class VerifySignaturesTest {

    /** The attestation of every save. */
    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** What a run printed and returned. */
    private record Ran(int code, String out, String err) {
    }

    private static Ran run(String... args) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int code;
        try (var outStream = new PrintStream(out, true, StandardCharsets.UTF_8);
             var errStream = new PrintStream(err, true, StandardCharsets.UTF_8)) {
            code = VerifySignatures.run(args, outStream, errStream);
        }
        return new Ran(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    /** Saves one signed commit onto {@code main} of the remote and returns the signing key. */
    private TestKeys.Ed25519 saveSigned(LocalRemote remote) {
        var source = TestKeys.ed25519().source();
        var persons = new TestPersonDirectory();
        try (var writer = open(remote, source, persons)) {
            var key = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.MAIN)), "R-" + word()));
            var author = persons.caller("p-" + word());
            value(writer.draft(author, key,
                    List.of(new GitTreeEdit.Put(word(), word().getBytes(StandardCharsets.UTF_8))), word()));
            assertInstanceOf(SaveResult.Saved.class, writer.save(author, ATTESTATION, key, Map.of(), word()));
        }
        return source.key();
    }

    /** Opens a writer over the remote that signs with the given source. */
    private StoreWriter open(LocalRemote remote, SigningKeySource source, TestPersonDirectory persons) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", Period.ofDays(30).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(5).toString()));
        tree.put("signing", Map.of("key", word()));
        var configuration = value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
        return value(StoreWriter.open(new StoreRepository(word(), remote.uri().toString(), word(), null),
                temp.resolve(word() + ".git"),
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                configuration, List.of(), new StoreProviders(source, persons, null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()),
                Clock.fixed(Instant.ofEpochSecond(1_800_000_000L), ZoneOffset.UTC)));
    }

    /** Writes an unsigned commit onto {@code main} of the remote, on top of its tip. */
    private static ObjectId unsignedOnTop(LocalRemote remote) throws IOException {
        return unsignedOnTop(remote, StoreReferences.MAIN, word(), word());
    }

    /**
     * Writes an unsigned commit with one file and a message onto a branch of the remote, on top of the tip of
     * {@code main}.
     */
    private static ObjectId unsignedOnTop(LocalRemote remote, String branch, String path, String message)
            throws IOException {
        var repository = remote.repository();
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var blob = inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8));
            String[] segments = path.split("/");
            ObjectId entry = blob;
            for (int at = segments.length - 1; at >= 0; at--) {
                var tree = new TreeFormatter();
                tree.append(segments[at], at == segments.length - 1 ? FileMode.REGULAR_FILE : FileMode.TREE, entry);
                entry = inserter.insert(tree);
            }
            var commit = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            commit.setTreeId(entry);
            commit.setParentId(Objects.requireNonNull(repository.exactRef(StoreReferences.MAIN)).getObjectId());
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(message);
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(branch);
            update.setNewObjectId(id);
            var moved = update.update();
            assertTrue(moved == RefUpdate.Result.FAST_FORWARD || moved == RefUpdate.Result.NEW,
                    () -> "the branch moves: " + moved);
            return id;
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: the commit behind the version of a numbered entry is checked, and a source that is"
            + " gone is reported")
    void sourceOfAVersionIsChecked(@Remote LocalRemote remote) throws Exception {
        var source = TestKeys.ed25519().source();
        var persons = new TestPersonDirectory();
        var entry = value(DocumentKey.of(value(DocumentCollection.of("c" + word(), Kind.NUMBERED)), "R-" + word()));
        var gone = "0123456789abcdef0123456789abcdef01234567";
        ObjectId unsignedSource;
        try (var writer = open(remote, source, persons)) {
            var first = value(DocumentKey.of(value(DocumentCollection.of("m" + word(), Kind.MAIN)), "R-" + word()));
            var author = persons.caller("p-" + word());
            value(writer.draft(author, first,
                    List.of(new GitTreeEdit.Put(word(), word().getBytes(StandardCharsets.UTF_8))), word()));
            assertInstanceOf(SaveResult.Saved.class, writer.save(author, ATTESTATION, first, Map.of(), word()));
            unsignedSource = unsignedOnTop(remote, StoreReferences.target(entry),
                    entry.collection().name() + "/" + entry.id() + "/" + word(), word());
            value(writer.fetch());
            value(writer.finalizeVersion(author, ATTESTATION, entry));
        }
        var allowed = allowed(word() + "@example.org", source.key());
        var verifiedButForTheSource = run(gitDir(remote), allowed.toString(), StoreReferences.MAIN);
        var naming = unsignedOnTop(remote, StoreReferences.MAIN, word(), word() + "\n\nSource-Commit: " + gone + "\n");

        var withMissing = run(gitDir(remote), allowed.toString(), StoreReferences.MAIN);

        assertAll(
                () -> assertEquals(new Ran(VerifySignatures.UNVERIFIED, unsignedSource.name() + " UNSIGNED"
                                + System.lineSeparator(), ""), verifiedButForTheSource,
                        "the unsigned commit the version was made from, which main does not reach by a parent"),
                () -> assertEquals(VerifySignatures.UNVERIFIED, withMissing.code(), "unverified"),
                () -> assertTrue(withMissing.out().lines().toList().containsAll(List.of(
                                naming.name() + " UNSIGNED", gone + " SOURCE_MISSING",
                                unsignedSource.name() + " UNSIGNED")),
                        () -> "the source that is gone is reported: " + withMissing.out()));
    }

    private Path allowed(String principal, TestKeys.Ed25519 key) throws IOException {
        return Files.writeString(temp.resolve(word() + ".allowed"), principal + " " + key.publicKeyLine() + "\n");
    }

    private static String gitDir(LocalRemote remote) {
        return remote.repository().getDirectory().toString();
    }

    private static void assertNoSecret(Ran ran, String principal, TestKeys.Ed25519 key, Path allowed) {
        String keyText = key.publicKeyLine().split(" ")[1];
        for (String text : List.of(ran.out(), ran.err())) {
            assertAll(
                    () -> assertFalse(text.contains(keyText), "no key text"),
                    () -> assertFalse(text.contains(principal), "no principal"),
                    () -> assertFalse(text.contains(allowed.toString()), "no path"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-14: a reference whose commits all verify exits 0 and prints nothing")
    void allVerified(@Remote LocalRemote remote) throws Exception {
        var key = saveSigned(remote);
        var principal = word() + "@example.org";
        var allowed = allowed(principal, key);

        var ran = run(gitDir(remote), allowed.toString(), StoreReferences.MAIN);

        assertAll(
                () -> assertEquals(new Ran(VerifySignatures.VERIFIED, "", ""), ran, "verified"),
                () -> assertNoSecret(ran, principal, key, allowed));
    }

    @Test
    @DisplayName("GDR-STORE-14: an unverified commit exits 1 and prints its id and its reason")
    void unverifiedCommit(@Remote LocalRemote remote) throws Exception {
        var key = saveSigned(remote);
        var unsigned = unsignedOnTop(remote);
        var principal = word() + "@example.org";
        var allowed = allowed(principal, key);

        var ran = run(gitDir(remote), allowed.toString(), StoreReferences.MAIN);

        assertAll(
                () -> assertEquals(VerifySignatures.UNVERIFIED, ran.code(), "unverified"),
                () -> assertEquals(unsigned.name() + " UNSIGNED" + System.lineSeparator(), ran.out(), "one line"),
                () -> assertEquals("", ran.err(), "no error"),
                () -> assertNoSecret(ran, principal, key, allowed));
    }

    @Test
    @DisplayName("GDR-STORE-26: a commit outside the paths of its key exits 1 like any unverified commit, naming no path")
    void outsidePaths(@Remote LocalRemote remote) throws Exception {
        var key = saveSigned(remote);
        var tip = Objects.requireNonNull(remote.repository().exactRef(StoreReferences.MAIN)).getObjectId();
        var principal = word() + "@example.org";
        var scope = GitGenerators.distinctTexts().next() + "/";
        var allowed = Files.writeString(temp.resolve(word() + ".allowed"),
                principal + " paths=\"" + scope + "\" " + key.publicKeyLine() + "\n");

        var ran = run(gitDir(remote), allowed.toString(), StoreReferences.MAIN);

        assertAll(
                () -> assertEquals(new Ran(VerifySignatures.UNVERIFIED,
                                tip.name() + " OUTSIDE_PATHS" + System.lineSeparator(), ""), ran,
                        "the saved commit changed files outside the paths"),
                () -> assertFalse(ran.out().contains(scope), "no listed path"),
                () -> assertNoSecret(ran, principal, key, allowed));
    }

    @Test
    @DisplayName("GDR-STORE-14: a usage error exits 2 and prints the usage")
    void usageError() {
        var ran = run(word(), word());

        assertEquals(new Ran(VerifySignatures.FAILED, "", VerifySignatures.USAGE + System.lineSeparator()), ran,
                "usage");
    }

    @Test
    @DisplayName("GDR-STORE-14: an argument that is no valid path exits 2 with a fixed diagnostic naming no input")
    void invalidPath() {
        var invalid = word() + "\0" + word();
        var valid = temp.resolve(word()).toString();

        var badGitDir = run(invalid, valid, StoreReferences.MAIN);
        var badAllowedSigners = run(valid, invalid, StoreReferences.MAIN);

        var expected = new Ran(VerifySignatures.FAILED, "", VerifySignatures.INVALID_PATH + System.lineSeparator());
        assertAll(
                () -> assertEquals(expected, badGitDir, "the git-dir"),
                () -> assertEquals(expected, badAllowedSigners, "the allowed-signers file"),
                () -> assertFalse(badAllowedSigners.err().contains(invalid.substring(0, 8)), "no input"));
    }

    @Test
    @DisplayName("GDR-STORE-14: a history behind a shallow boundary exits 2 with INCOMPLETE, never 0")
    void shallowHistory(@Remote LocalRemote remote) throws Exception {
        var key = saveSigned(remote);
        var allowed = allowed(word() + "@example.org", key);
        var tip = Objects.requireNonNull(remote.repository().exactRef(StoreReferences.MAIN)).getObjectId();
        remote.repository().getObjectDatabase().setShallowCommits(Set.of(tip));

        var ran = run(gitDir(remote), allowed.toString(), StoreReferences.MAIN);

        assertEquals(new Ran(VerifySignatures.FAILED, "", "INCOMPLETE " + StoreReferences.MAIN + ": "
                + SignatureVerification.SHALLOW + System.lineSeparator()), ran, "incomplete");
    }

    @Test
    @DisplayName("GDR-STORE-14: a failure after the repository opened is the verification's result, never 'not a repository'")
    void failureAfterOpenIsNotLabelledNoRepository(@Remote LocalRemote remote) throws Exception {
        var key = saveSigned(remote);
        var allowed = allowed(word() + "@example.org", key);
        var corrupt = unsignedOnTop(remote).name();
        var loose = remote.repository().getDirectory().toPath().resolve("objects").resolve(corrupt.substring(0, 2))
                .resolve(corrupt.substring(2));
        assertTrue(Files.exists(loose), "the fixture commit is a loose object");
        Files.delete(loose);
        Files.write(loose, word().getBytes(StandardCharsets.UTF_8));

        var ran = run(gitDir(remote), allowed.toString(), StoreReferences.MAIN);

        assertAll(
                () -> assertEquals(VerifySignatures.FAILED, ran.code(), "failed"),
                () -> assertEquals("", ran.out(), "no finding printed"),
                () -> assertTrue(ran.err().startsWith("FAILED " + StoreReferences.MAIN + ": "),
                        () -> "the verification names the reference and the failure: " + ran.err()),
                () -> assertFalse(ran.err().contains(VerifySignatures.NOT_A_REPOSITORY),
                        "the repository label is reserved for a git directory that cannot be opened"));
    }

    @Test
    @DisplayName("GDR-STORE-14: an unreadable allowed-signers file, an unknown reference and no repository exit 2")
    void failures(@Remote LocalRemote remote) throws Exception {
        var key = saveSigned(remote);
        var principal = word() + "@example.org";
        var allowed = allowed(principal, key);
        var reference = "refs/heads/" + word();
        var missing = temp.resolve(word());

        var unreadable = run(gitDir(remote), missing.toString(), StoreReferences.MAIN);
        var unknown = run(gitDir(remote), allowed.toString(), reference);
        var noRepository = run(Files.createDirectory(temp.resolve(word())).toString(), allowed.toString(),
                StoreReferences.MAIN);

        assertAll(
                () -> assertEquals(new Ran(VerifySignatures.FAILED, "",
                                "UNAVAILABLE signing.allowed-signers: not readable" + System.lineSeparator()), unreadable,
                        "unreadable"),
                () -> assertFalse(unreadable.err().contains(missing.toString()), "no path"),
                () -> assertEquals(new Ran(VerifySignatures.FAILED, "",
                        "NOT_FOUND " + reference + ": not found" + System.lineSeparator()), unknown, "unknown"),
                () -> assertEquals(new Ran(VerifySignatures.FAILED, "",
                                "NOT_A_REPOSITORY git-dir: not a repository" + System.lineSeparator()), noRepository,
                        "no repository"),
                () -> assertNoSecret(unknown, principal, key, allowed));
    }
}
