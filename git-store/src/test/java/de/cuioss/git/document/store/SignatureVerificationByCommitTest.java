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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.SignatureVerification.Reason;
import de.cuioss.git.document.store.SignatureVerification.UnverifiedCommit;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TagBuilder;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The signature verification by commit id (GDR-STORE-14): the walk, the findings and the limits of the verification by
 * reference, started at a commit the caller names, so a verification is bound to the commit a pinned finalize takes
 * whatever a branch does meanwhile.
 */
@EnableGeneratorController
@DisplayName("SignatureVerification by commit id (GDR-STORE-14)")
class SignatureVerificationByCommitTest {

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private AllowedSigners allowed(TestKeys.Ed25519 key) throws IOException {
        var file = temp.resolve(word() + ".allowed");
        Files.writeString(file, word() + "@example.org " + key.publicKeyLine() + "\n");
        return value(AllowedSigners.read(file));
    }

    private static ObjectId commit(Repository repository, String ref, TestKeys.@Nullable Ed25519 key,
            ObjectId... parents)
            throws IOException {
        return BranchHoldTest.commit(repository, ref, key, Map.of(word(), word()), parents);
    }

    @Test
    @DisplayName("GDR-STORE-14: the verification by commit id finds what the one by reference finds at the same commit")
    void findsWhatTheReferenceFinds(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = TestKeys.ed25519();
        var signers = allowed(key);
        var branch = "refs/heads/" + word();
        var signed = commit(repository, branch, key);
        var unsigned = commit(repository, branch, null, signed);
        var unknown = commit(repository, branch, TestKeys.ed25519(), unsigned);
        var tip = commit(repository, branch, key, unknown);

        var byReference = SignatureVerification.verify(repository, branch, signers);
        var byCommit = SignatureVerification.verifyCommit(repository, tip.name(), signers);

        assertAll(
                () -> assertEquals(byReference, byCommit, "the same result"),
                () -> assertEquals(Set.of(new UnverifiedCommit(unknown.name(), Reason.UNKNOWN_KEY),
                                new UnverifiedCommit(unsigned.name(), Reason.UNSIGNED)), Set.copyOf(value(byCommit)),
                        "both findings below the commit"));
    }

    @Test
    @DisplayName("GDR-STORE-14: the verification by commit id does not follow the branch when it moves")
    void doesNotFollowTheBranch(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = TestKeys.ed25519();
        var signers = allowed(key);
        var branch = "refs/heads/" + word();
        var verified = commit(repository, branch, key, commit(repository, branch, key));
        var before = SignatureVerification.verifyCommit(repository, verified.name(), signers);
        var later = commit(repository, branch, null, verified);

        var after = SignatureVerification.verifyCommit(repository, verified.name(), signers);

        assertAll(
                () -> assertEquals(StoreResult.ok(List.of()), before, "every commit below the commit is valid"),
                () -> assertEquals(before, after, "the moved branch changes nothing"),
                () -> assertEquals(StoreResult.ok(List.of(new UnverifiedCommit(later.name(), Reason.UNSIGNED))),
                        SignatureVerification.verify(repository, branch, signers), "the reference names the later one"),
                () -> assertEquals(StoreResult.ok(List.of(new UnverifiedCommit(later.name(), Reason.UNSIGNED))),
                        SignatureVerification.verifyCommit(repository, later.name(), signers),
                        "and so does its commit id"));
    }

    @Test
    @DisplayName("GDR-STORE-14: the verification by commit id follows Source-Commit as the one by reference does")
    void followsTheSourceCommit(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = TestKeys.ed25519();
        var signers = allowed(key);
        var source = commit(repository, "refs/heads/" + word(), null);
        ObjectId version;
        try (ObjectInserter inserter = repository.newObjectInserter(); RevWalk walk = new RevWalk(repository)) {
            var builder = new CommitBuilder();
            var ident = new PersonIdent(word(), "");
            builder.setTreeId(walk.parseCommit(source).getTree());
            builder.setAuthor(ident);
            builder.setCommitter(ident);
            builder.setMessage(word() + "\n\nSource-Commit: " + source.name() + "\n");
            version = inserter.insert(builder);
            inserter.flush();
        }

        var found = value(SignatureVerification.verifyCommit(repository, version.name(), signers));

        assertEquals(List.of(version.name(), source.name()).stream().sorted().toList(),
                found.stream().map(UnverifiedCommit::commitId).sorted().toList(),
                "the commit and the source commit it names, both unsigned");
    }

    @Test
    @DisplayName("GDR-STORE-14: a commit the clone does not hold, and an id that names no commit, is the passed-on NOT_FOUND")
    void unknownCommitIsNotFound(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var signers = allowed(TestKeys.ed25519());
        var commit = commit(repository, "refs/heads/" + word(), null);
        var missing = "0123456789".repeat(4);
        ObjectId blob;
        ObjectId tag;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            blob = inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8));
            var builder = new TagBuilder();
            builder.setTag(word());
            builder.setObjectId(commit, Constants.OBJ_COMMIT);
            builder.setTagger(new PersonIdent(word(), ""));
            builder.setMessage(word());
            tag = inserter.insert(builder);
            inserter.flush();
        }

        assertAll(
                () -> assertEquals(notFound(missing), SignatureVerification.verifyCommit(repository, missing, signers),
                        "a commit the clone lacks"),
                () -> assertEquals(notFound(blob.name()),
                        SignatureVerification.verifyCommit(repository, blob.name(), signers), "a blob"),
                () -> assertEquals(notFound(tag.name()),
                        SignatureVerification.verifyCommit(repository, tag.name(), signers),
                        "an annotated tag is no commit id"));
    }

    private static StoreResult<List<UnverifiedCommit>> notFound(String commitId) {
        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), null, commitId + ": not found");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "refs/heads/main", "0123456789abcdef", "0123456789ABCDEF0123456789ABCDEF01234567",
            "0123456789abcdef0123456789abcdef012345678", " 0123456789abcdef0123456789abcdef01234567"})
    @DisplayName("GDR-STORE-14: a text that is no full commit id is MALFORMED, and no detail repeats it")
    void noFullCommitIdIsMalformed(String text, @Remote LocalRemote remote) throws Exception {
        var signers = allowed(TestKeys.ed25519());

        var result = SignatureVerification.verifyCommit(remote.repository(), text, signers);

        assertEquals(StoreResult.of(StoreOutcome.MALFORMED, "commitId: not a full commit id"), result);
    }

    @Test
    @DisplayName("GDR-STORE-14: a null argument is refused")
    void nullArguments(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var signers = allowed(TestKeys.ed25519());
        var id = "0123456789".repeat(4);

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> SignatureVerification.verifyCommit(null, id, signers)),
                () -> assertThrows(NullPointerException.class,
                        () -> SignatureVerification.verifyCommit(repository, null, signers)),
                () -> assertThrows(NullPointerException.class,
                        () -> SignatureVerification.verifyCommit(repository, id, null)));
    }
}
