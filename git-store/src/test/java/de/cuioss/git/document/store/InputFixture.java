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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.test.generator.Generators;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;

/**
 * A writer of one document over a {@code git-testing} local remote, for the tests of what a save and a finalize
 * accept: {@link SaveInputTest}, {@link ReplacedDirectoryTest} and {@link FinalizedPathsTest}. It keeps what the remote
 * holds readable by path, so a test compares the published files and not only the outcome of a call.
 *
 * @param writer     the writer
 * @param operations the repository operations of the writer, which record every push
 * @param caller     the caller of every call
 * @param pseudonym  the pseudonym of the caller
 * @param key        the document
 * @param remote     the remote repository
 */
record InputFixture(StoreWriter writer, ScriptedRepositoryOperations operations, Caller caller, String pseudonym,
DocumentKey key, Repository remote) implements AutoCloseable {

    /** Opens a writer over the remote as it is. */
    static InputFixture open(LocalRemote remote, Path temp, DocumentKey key) {
        var persons = new TestPersonDirectory();
        var pseudonym = "p" + word();
        var operations = new ScriptedRepositoryOperations();
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var writer = value(CloneOpening.writer(new CloneOpening.Arguments(
                        new StoreRepository(word(), remote.uri().toString(), word(), null), temp.resolve(word() + ".git"), user,
                        BranchHoldTest.configuration(null), List.of(), operations,
                        Clock.fixed(Instant.ofEpochSecond(1_700_000_000), ZoneOffset.UTC), RecordingLeasePause.recording()),
                new StoreProviders(TestKeys.ed25519().source(), persons, null)));
        return new InputFixture(writer, operations, persons.caller(Author.of(pseudonym)), pseudonym, key,
                remote.repository());
    }

    static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    static DocumentKey key(DocumentCollection.Kind kind) {
        var id = kind == DocumentCollection.Kind.NUMBERED ? "R-" + Generators.integers(1, 99_999).next()
                : Ulid.next();
        return value(DocumentKey.of(value(DocumentCollection.of("c" + word(), kind)), id));
    }

    static GitTreeEdit put(String path, String content) {
        return new GitTreeEdit.Put(path, content.getBytes(StandardCharsets.UTF_8));
    }

    /** The path of a file below the directory of a document. */
    static String below(DocumentKey key, String name) {
        return key.collection().directory() + "/" + key.id() + "/" + name;
    }

    /** The target branch of the document. */
    String target() {
        return StoreReferences.target(key);
    }

    void draft(GitTreeEdit... edits) {
        value(writer.draft(caller, key, List.of(edits), word()));
    }

    /** Uploads a content for a draft or a step. */
    BinaryRef upload(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        return value(writer.binaries().upload(new ByteArrayInputStream(bytes), bytes.length));
    }

    SaveResult save(Map<String, String> expected, String message) {
        return writer.save(caller, Attestation.empty(), key, expected, message);
    }

    SaveResult save(Map<String, String> expected, SaveStep step) {
        return writer.save(caller, Attestation.empty(), key, expected, word(), step);
    }

    StoreResult<Version> finalizeVersion() {
        return writer.finalizeVersion(caller, Attestation.empty(), key);
    }

    /** The commit a branch of the remote points at; {@code null} without the branch. */
    @Nullable
    ObjectId tip(String ref) throws IOException {
        return BranchHoldTest.tip(remote, ref);
    }

    /** The files of a branch of the remote, path to content. */
    Map<String, String> files(String ref) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (RevWalk commits = new RevWalk(remote); TreeWalk walk = new TreeWalk(remote)) {
            walk.addTree(commits.parseCommit(Objects.requireNonNull(tip(ref), ref)).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(),
                        new String(remote.open(walk.getObjectId(0)).getBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    /** The blob id of a file of a branch of the remote, as a caller loads it. */
    String loaded(String ref, String path) throws IOException {
        try (RevWalk commits = new RevWalk(remote);
             TreeWalk walk = TreeWalk.forPath(remote, path,
                     commits.parseCommit(Objects.requireNonNull(tip(ref), ref)).getTree())) {
            return Objects.requireNonNull(walk, path).getObjectId(0).name();
        }
    }

    /** Another writer puts a file onto a branch of the remote. */
    ObjectId theirs(String ref, String path, String content) throws IOException {
        return BranchHoldTest.commit(remote, ref, null, BranchHoldTest.files(files(ref), path, content),
                Objects.requireNonNull(tip(ref), ref));
    }

    /** Asserts that no call pushed anything. */
    void assertNothingPushed() {
        assertEquals(List.of(), operations.pushes(), "nothing is pushed");
    }

    @Override
    public void close() {
        writer.close();
    }
}
