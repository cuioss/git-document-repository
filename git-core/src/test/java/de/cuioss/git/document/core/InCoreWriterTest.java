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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Serial;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.easymock.EasyMock;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.lib.AbbreviatedObjectId;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.GpgConfig;
import org.eclipse.jgit.lib.GpgSignature;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.Signer;
import org.eclipse.jgit.lib.TagBuilder;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * In-core writing (GDR-CORE-4) against the in-memory and the local-repository fixtures of {@code git-testing}: a root
 * commit and a commit on parents are written from in-memory edits with exactly the metadata passed, a signed commit is
 * verified through {@link TestSigner}, an invalid parent or path is not found and writes nothing, a detail never
 * carries the caller's values, and a write into a bare repository on disk changes nothing outside {@code objects/}.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("InCoreWriter (GDR-CORE-4)")
class InCoreWriterTest {

    /** The directory of the object database inside a bare repository: part of git's repository layout. */
    private static final String OBJECTS = "objects";

    /** Values asserted absent from a repository or a text, or that must differ: distinct by construction. */
    private static final TypedGenerator<String> DISTINCT_CONTENTS = GitGenerators.distinctTexts();

    private final InCoreWriter writer = new InCoreWriter();

    /**
     * A signer double that fails every signing with an {@link IOException} and locates no key.
     *
     * @param message the message of the exception, so a test can check it never reaches a result
     * @return the replayed double
     * @throws Exception never; the checked exceptions of {@link Signer#sign}, whose expectation is recorded here
     */
    static Signer failingSigner(String message) throws Exception {
        var failure = new IOException(message);
        Signer signer = EasyMock.niceMock(Signer.class);
        // EasyMock mocks the default method signObject as well, which JGit 8.0.0 calls to sign an object
        signer.signObject(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject());
        EasyMock.expectLastCall().andStubThrow(failure);
        EasyMock.expect(signer.sign(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject())).andStubThrow(failure);
        EasyMock.replay(signer);
        return signer;
    }

    /**
     * Generates an identity with a whole-second time and a whole-hour offset, the precision git stores.
     *
     * @return a new identity
     */
    static PersonIdent person() {
        var when = Instant.ofEpochSecond(Generators.integers(0, Integer.MAX_VALUE).next());
        var offset = ZoneOffset.ofHours(Generators.integers(-12, 14).next());
        return new PersonIdent(TestCommits.name(), TestCommits.name() + "@example.invalid", when, offset);
    }

    /**
     * Generates file content.
     *
     * @return generated letters ended by a line feed
     */
    static String content() {
        return Generators.letterStrings(1, 40).next() + "\n";
    }

    /**
     * Generates file content that differs from every other content of this generator and from every letters-only
     * {@link #content()}, for a test that asserts the content absent from a repository or a text.
     *
     * @return a distinct value ended by a line feed
     */
    static String distinctContent() {
        return DISTINCT_CONTENTS.next() + "\n";
    }

    /**
     * Generates a commit message of a subject and a body.
     *
     * @return the message
     */
    static String message() {
        return Generators.letterStrings(3, 30).next() + "\n\n" + Generators.letterStrings(3, 60).next() + "\n";
    }

    /**
     * Generates an unsigned commit's metadata.
     *
     * @return the metadata
     */
    static GitCommitMetadata metadata() {
        return new GitCommitMetadata(person(), person(), message(), null);
    }

    static GitTreeEdit put(String path, String content) {
        return new GitTreeEdit.Put(path, content.getBytes(UTF_8));
    }

    static RevCommit parse(Repository repository, String id) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            return walk.parseCommit(ObjectId.fromString(id));
        }
    }

    /**
     * Reads every file of a commit's tree, asserting each is a regular file.
     *
     * @return the content of each file by its path
     */
    static Map<String, String> files(Repository repository, RevCommit commit) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(commit.getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                assertEquals(FileMode.REGULAR_FILE, walk.getFileMode(0), "every written file is a regular file");
                files.put(walk.getPathString(), new String(repository.open(walk.getObjectId(0)).getBytes(), UTF_8));
            }
        }
        return files;
    }

    /** The id the content has as a blob, computed without inserting it. */
    static ObjectId blobId(String content) {
        try (var formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, content.getBytes(UTF_8));
        }
    }

    static Map<String, ObjectId> refs(Repository repository) throws IOException {
        return repository.getRefDatabase().getRefs().stream()
                .filter(ref -> ref.getObjectId() != null)
                .collect(Collectors.toMap(Ref::getName, Ref::getObjectId));
    }

    private String writeRoot(Repository repository, Map<String, String> files) {
        var edits = files.entrySet().stream().map(file -> put(file.getKey(), file.getValue())).toList();
        var result = writer.write(repository, List.of(), metadata(), edits);
        assertTrue(result.isOk(), "the root commit is written");
        return Objects.requireNonNull(result.value());
    }

    @Nested
    @DisplayName("writing")
    class Writing {

        @Test
        @DisplayName("GDR-CORE-4: writes a root commit whose tree holds exactly the puts, and moves no reference")
        void rootCommit(@InMemory Repository repository) throws Exception {
            var directory = TestCommits.name();
            var expected = Map.of(directory + "/" + TestCommits.name(), content(), TestCommits.name(), content());
            var refsBefore = refs(repository);

            var result = writer.write(repository, List.of(), metadata(),
                    expected.entrySet().stream().map(file -> put(file.getKey(), file.getValue())).toList());

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the root commit is written"));
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the root commit is written"),
                    () -> assertNull(result.detail(), "a success carries no detail"),
                    () -> assertTrue(GitIdentity.isFullCommitId(result.value()), "the value is a full commit id"),
                    () -> assertEquals(0, commit.getParentCount(), "a root commit has no parent"),
                    () -> assertEquals(expected, files(repository, commit), "the tree holds exactly the puts"),
                    () -> assertEquals(refsBefore, refs(repository), "no reference moved"),
                    () -> assertNull(headCommit(repository), "HEAD stays unborn"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a commit on a parent applies a put, a replacing put and a delete to the parent's tree")
        void commitOnParent(@InMemory Repository repository) throws Exception {
            var kept = TestCommits.name();
            var replaced = TestCommits.name();
            var deleted = TestCommits.name();
            var added = TestCommits.name() + "/" + TestCommits.name();
            var keptContent = content();
            var parent = writeRoot(repository, Map.of(kept, keptContent, replaced, content(), deleted, content()));
            var replacedContent = content();
            var addedContent = content();

            var result = writer.write(repository, List.of(parent), metadata(), List.of(
                    put(replaced, replacedContent), put(added, addedContent), new GitTreeEdit.Delete(deleted)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the commit on the parent is written"),
                    () -> assertEquals(1, commit.getParentCount(), "the commit has the one parent"),
                    () -> assertEquals(parent, commit.getParent(0).name(), "the parent is the one passed"),
                    () -> assertEquals(Map.of(kept, keptContent, replaced, replacedContent, added, addedContent),
                            files(repository, commit), "the parent's tree with the edits applied"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a put writes its mode: regular by default, executable, symbolic link, and a mode change")
        void putWritesItsMode(@InMemory Repository repository) throws Exception {
            var regular = TestCommits.name();
            var executable = TestCommits.name();
            var link = TestCommits.name();
            var content = distinctContent();
            var parent = writeRoot(repository, Map.of(regular, content()));

            var result = writer.write(repository, List.of(parent), metadata(), List.of(
                    new GitTreeEdit.Put(regular, content.getBytes(UTF_8), GitTreeEdit.Mode.EXECUTABLE_FILE),
                    new GitTreeEdit.Put(executable, content.getBytes(UTF_8), GitTreeEdit.Mode.EXECUTABLE_FILE),
                    new GitTreeEdit.Put(link, regular.getBytes(UTF_8), GitTreeEdit.Mode.SYMLINK)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            Map<String, FileMode> modes = new TreeMap<>();
            try (TreeWalk walk = new TreeWalk(repository)) {
                walk.addTree(commit.getTree());
                while (walk.next()) {
                    modes.put(walk.getPathString(), walk.getFileMode(0));
                }
            }
            var put = new GitTreeEdit.Put(regular, content.getBytes(UTF_8));
            assertAll(
                    () -> assertEquals(Map.of(regular, FileMode.EXECUTABLE_FILE, executable, FileMode.EXECUTABLE_FILE,
                            link, FileMode.SYMLINK), modes, "every put with its mode, a regular file made executable"),
                    () -> assertEquals(GitTreeEdit.Mode.REGULAR_FILE, put.mode(), "a regular file by default"),
                    () -> assertNotEquals(new GitTreeEdit.Put(regular, content.getBytes(UTF_8),
                            GitTreeEdit.Mode.EXECUTABLE_FILE), put, "the mode is part of the value"),
                    () -> assertTrue(put.toString().endsWith("mode=REGULAR_FILE]"), "the mode is rendered"));
        }

        @Test
        @DisplayName("GDR-CORE-4: author, committer, message and parents are exactly as passed")
        void metadataAsPassed(@InMemory Repository repository) throws Exception {
            var first = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var second = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var metadata = metadata();

            var result = writer.write(repository, List.of(first, second), metadata, List.of());

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertAll(
                    () -> assertEquals(metadata.author(), commit.getAuthorIdent(), "the author is as passed"),
                    () -> assertEquals(metadata.author().getZoneOffset(), commit.getAuthorIdent().getZoneOffset(),
                            "the author's offset is as passed"),
                    () -> assertEquals(metadata.committer(), commit.getCommitterIdent(), "the committer is as passed"),
                    () -> assertEquals(metadata.committer().getZoneOffset(),
                            commit.getCommitterIdent().getZoneOffset(), "the committer's offset is as passed"),
                    () -> assertEquals(metadata.message(), commit.getFullMessage(), "the message is as passed"),
                    () -> assertEquals(List.of(first, second),
                            Stream.of(commit.getParents()).map(RevCommit::name).toList(),
                            "the parents are as passed, in order"),
                    () -> assertEquals(parse(repository, first).getTree(), commit.getTree(),
                            "without edits the tree is the first parent's tree"),
                    () -> assertNull(commit.getRawGpgSignature(), "an unsigned commit carries no signature"),
                    () -> assertFalse(TestSigner.verify(commit), "an unsigned commit does not verify"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a signed commit carries the signer's signature over the commit without it")
        void signedCommit(@InMemory Repository repository) throws Exception {
            var signer = TestSigner.signing();
            var plain = metadata();
            var metadata = new GitCommitMetadata(plain.author(), plain.committer(), plain.message(),
                    new GitCommitSigning(signer, TestSigner.KEY, null));

            var result = writer.write(repository, List.of(), metadata, List.of(put(TestCommits.name(), content())));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the signed commit is written"));
            assertAll(
                    () -> assertNotNull(commit.getRawGpgSignature(), "the commit carries a signature"),
                    () -> assertTrue(TestSigner.verify(commit), "the signature verifies"),
                    () -> assertEquals(1, signer.payloads().size(), "the signer is called once"),
                    () -> assertArrayEquals(TestSigner.signedPayload(commit), signer.payloads().getFirst(),
                            "the signer signed exactly the commit without its signature"),
                    () -> assertEquals(List.of(metadata.committer()), signer.committers(),
                            "the committer is the signing identity"),
                    () -> assertEquals(List.of(Optional.of(TestSigner.KEY)), signer.signingKeys(),
                            "the signing key is passed to the signer"),
                    () -> assertEquals(metadata.author(), commit.getAuthorIdent(), "signing keeps the author"),
                    () -> assertEquals(metadata.message(), commit.getFullMessage(), "signing keeps the message"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a signing failure is a failure naming the exception class, and no commit is returned")
        void signingFailure(@InMemory Repository repository) throws Exception {
            var marker = TestCommits.name();
            var plain = metadata();
            var metadata = new GitCommitMetadata(plain.author(), plain.committer(), plain.message(),
                    new GitCommitSigning(failingSigner(marker), null, null));

            var result = writer.write(repository, List.of(), metadata, List.of(put(TestCommits.name(), content())));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "a signing failure is a failure"),
                    () -> assertNull(result.value(), "a failure carries no commit"),
                    () -> assertEquals(IOException.class.getSimpleName(), result.detail(),
                            "the detail names the exception class, never its message"));
        }

        /** A signer double whose {@code signObject} sets the given signature on the object, or none. */
        private static Signer setting(@Nullable GpgSignature signature) throws Exception {
            Signer signer = EasyMock.niceMock(Signer.class);
            signer.signObject(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                    EasyMock.anyObject(), EasyMock.anyObject());
            EasyMock.expectLastCall().andStubAnswer(() -> {
                if (signature != null) {
                    ((CommitBuilder) EasyMock.getCurrentArgument(2)).setGpgSignature(signature);
                }
                return null;
            });
            EasyMock.replay(signer);
            return signer;
        }

        @Test
        @DisplayName("GDR-CORE-4: a signer that sets no signature is a failure, no unsigned commit is written")
        void signerWithoutSignature(@LocalRepository Repository repository) throws Exception {
            var plain = metadata();
            var metadata = new GitCommitMetadata(plain.author(), plain.committer(), plain.message(),
                    new GitCommitSigning(setting(null), null, null));

            var result = writer.write(repository, List.of(), metadata, List.of(put(TestCommits.name(), content())));

            assertEquals(GitResult.of(GitOutcome.FAILED, "signing: no signature"), result, "no commit is returned");
            try (ObjectReader reader = repository.newObjectReader()) {
                for (int first = 0; first < 256; first++) {
                    for (var id : reader.resolve(AbbreviatedObjectId.fromString(String.format("%02x", first)))) {
                        assertNotEquals(Constants.OBJ_COMMIT, reader.open(id).getType(), "no commit is inserted");
                    }
                }
            }
        }

        @Test
        @DisplayName("GDR-CORE-4: a signature that is not ASCII breaks the contract of a signer, JGit's exception propagates")
        void signatureThatIsNotAscii(@InMemory Repository repository) throws Exception {
            var plain = metadata();
            var metadata = new GitCommitMetadata(plain.author(), plain.committer(), plain.message(),
                    new GitCommitSigning(setting(new GpgSignature("\u00e9".getBytes(UTF_8))), null, null));
            List<String> parents = List.of();
            var edits = List.of(put(TestCommits.name(), content()));

            assertThrows(IllegalArgumentException.class, () -> writer.write(repository, parents, metadata, edits));
        }

        @Test
        @DisplayName("GDR-NFR-3: a failure of an anonymous exception class is a failure with a nonblank detail")
        void anonymousFailure(@InMemory Repository repository) {
            // a distinct value: a letters-only name could occur by chance in the binary class name of the detail
            var marker = DISTINCT_CONTENTS.next();
            var plain = metadata();
            var metadata = new GitCommitMetadata(plain.author(), plain.committer(), plain.message(),
                    new GitCommitSigning(anonymouslyFailing(marker), null, null));

            var result = writer.write(repository, List.of(), metadata, List.of(put(TestCommits.name(), content())));

            var detail = Objects.requireNonNull(result.detail(), "a failure carries a detail");
            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the signing failure is a failure"),
                    () -> assertNull(result.value(), "a failure carries no commit"),
                    () -> assertFalse(detail.isBlank(), "the detail is not blank although the simple name is empty"),
                    () -> assertFalse(detail.contains(marker), "the detail carries no message of the failure"));
        }

        @Test
        @DisplayName("a null argument or list element is rejected")
        void nullArguments(@InMemory Repository repository) {
            var metadata = metadata();
            List<String> parents = List.of();
            List<GitTreeEdit> edits = List.of();
            List<@Nullable GitTreeEdit> nullEdit = new ArrayList<>();
            nullEdit.add(null);

            assertAll(Stream.<Executable>of(
                    () -> writer.write(nullValue(), parents, metadata, edits),
                    () -> writer.write(repository, nullValue(), metadata, edits),
                    () -> writer.write(repository, parents, nullValue(), edits),
                    () -> writer.write(repository, parents, metadata, nullValue()),
                    () -> writer.write(repository, parents, metadata, nonNull(nullEdit)))
                    .<Executable>map(call -> () -> assertThrows(NullPointerException.class, call, "null is rejected")));
        }
    }

    @Nested
    @DisplayName("not found")
    class NotFound {

        @Test
        @DisplayName("GDR-CORE-4: a parent that is no commit of the repository is not found, nothing is written")
        void absentParent(@InMemory Repository repository) {
            var content = distinctContent();

            var result = writer.write(repository, List.of(ObjectId.zeroId().name()), metadata(),
                    List.of(put(TestCommits.name(), content)));

            assertNothingWritten(repository, result, "parents: not found", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: a parent that names a blob is not found, nothing is written")
        void parentIsNoCommit(@InMemory Repository repository) throws Exception {
            ObjectId blob;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                blob = inserter.insert(Constants.OBJ_BLOB, content().getBytes(UTF_8));
                inserter.flush();
            }
            var content = distinctContent();

            var result = writer.write(repository, List.of(blob.name()), metadata(),
                    List.of(put(TestCommits.name(), content)));

            assertNothingWritten(repository, result, "parents: not found", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: a parent that names an annotated tag of a commit is not found, nothing is written")
        void parentIsAnnotatedTag(@InMemory Repository repository) throws Exception {
            var tagged = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var tag = new TagBuilder();
            tag.setObjectId(ObjectId.fromString(tagged), Constants.OBJ_COMMIT);
            tag.setTag(TestCommits.name());
            tag.setTagger(person());
            tag.setMessage(message());
            ObjectId tagId;
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                tagId = inserter.insert(tag);
                inserter.flush();
            }
            var content = distinctContent();

            var result = writer.write(repository, List.of(tagId.name()), metadata(),
                    List.of(put(TestCommits.name(), content)));

            assertNothingWritten(repository, result, "parents: not found", content);
        }

        @Test
        @DisplayName("GDR-CORE-11: an abbreviated parent id is no full commit id and is not found")
        void abbreviatedParent(@InMemory Repository repository) {
            var parent = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent.substring(0, 12)), metadata(),
                    List.of(put(TestCommits.name(), content)));

            assertNothingWritten(repository, result, "parents: not a full commit id", content);
        }

        /**
         * Paths git rejects in a tree; each breaks one rule of git's path check.
         *
         * @return the invalid paths
         */
        static Stream<String> invalidPaths() {
            return Stream.of("", "/leading", "trailing/", "double//slash", ".git/config", "dot/../dot", "./dot");
        }

        @ParameterizedTest(name = "[{0}]")
        @MethodSource("invalidPaths")
        @DisplayName("GDR-CORE-4: an invalid path of a put is not found, nothing is written")
        void invalidPutPath(String path, @InMemory Repository repository) {
            var content = distinctContent();

            var result = writer.write(repository, List.of(), metadata(), List.of(put(path, content)));

            assertNothingWritten(repository, result, "edits: invalid path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: an invalid path of a delete is not found, nothing is written")
        void invalidDeletePath(@InMemory Repository repository) {
            var content = distinctContent();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(TestCommits.name(), content), new GitTreeEdit.Delete(".git/config")));

            assertNothingWritten(repository, result, "edits: invalid path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: two edits of one path are not found, nothing is written")
        void duplicatePath(@InMemory Repository repository) {
            var path = TestCommits.name();
            var content = distinctContent();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(path, content), new GitTreeEdit.Delete(path)));

            assertNothingWritten(repository, result, "edits: duplicate path", content);
        }

        @Test
        @DisplayName("GDR-NFR-3: a detail names the field and the reason, never an identity, message, content or path")
        void detailsCarryNoInput(@InMemory Repository repository) throws Exception {
            // a distinct value: a letters-only name could occur by chance in the fixed words of a detail
            var marker = DISTINCT_CONTENTS.next();
            var plain = metadata();
            var metadata = new GitCommitMetadata(new PersonIdent(marker, marker + "@example.invalid"),
                    new PersonIdent(marker, marker + "@example.invalid"), marker + "\n", null);
            var signed = new GitCommitMetadata(plain.author(), plain.committer(), plain.message(),
                    new GitCommitSigning(failingSigner(marker), marker, null));
            var markedPut = put(marker, marker);

            var results = List.of(
                    writer.write(repository, List.of(marker + "@example.invalid"), metadata, List.of(markedPut)),
                    writer.write(repository, List.of(), metadata, List.of(put(marker + "/../" + marker, marker))),
                    writer.write(repository, List.of(), metadata, List.of(markedPut, new GitTreeEdit.Delete(marker))),
                    writer.write(repository, List.of(), signed, List.of(markedPut)));

            assertAll(results.stream().<Executable>map(result -> () -> assertAll(
                    () -> assertFalse(result.isOk(), "the invalid input is not written"),
                    () -> assertFalse(Objects.requireNonNull(result.detail()).contains(marker),
                            "the detail carries no value of the input"))));
        }

        private static void assertNothingWritten(Repository repository, GitResult<String> result, String detail,
                String content) {
            assertAll(
                    () -> assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "the invalid input is not found"),
                    () -> assertNull(result.value(), "no commit is returned"),
                    () -> assertEquals(detail, result.detail(), "the detail names the field and the reason"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(content)),
                            "the content of the put is not written"));
        }
    }

    @Nested
    @DisplayName("tree source")
    class TreeSourceWriting {

        @Test
        @DisplayName("GDR-CORE-5: the tree the source returns is the commit's tree, the source receives the parent's tree")
        void treeTakenAsReturned(@InMemory Repository repository) throws Exception {
            var parent = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var path = TestCommits.name();
            var content = distinctContent();
            var source = new SingleFileSource(path, content);

            var result = writer.writeTree(repository, List.of(parent), metadata(), source);

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the commit is written"),
                    () -> assertEquals(List.of(parent), Stream.of(commit.getParents()).map(RevCommit::name).toList(),
                            "the parents are as passed"),
                    () -> assertEquals(source.written(), commit.getTree(), "the commit's tree is the returned tree"),
                    () -> assertEquals(Map.of(path, content), files(repository, commit),
                            "the tree holds exactly what the source inserted, nothing of the parent's tree"),
                    () -> assertEquals(Collections.singletonList(parse(repository, parent).getTree().name()),
                            source.parentTrees(), "the source is called once with the first parent's tree"));
        }

        @Test
        @DisplayName("GDR-CORE-5: a root commit hands the source no parent tree")
        void rootCommitWithoutParentTree(@InMemory Repository repository) throws Exception {
            var path = TestCommits.name();
            var content = distinctContent();
            var source = new SingleFileSource(path, content);
            var refsBefore = refs(repository);

            var result = writer.writeTree(repository, List.of(), metadata(), source);

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the root commit is written"));
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the root commit is written"),
                    () -> assertEquals(0, commit.getParentCount(), "a root commit has no parent"),
                    () -> assertEquals(Collections.singletonList(null), source.parentTrees(),
                            "the source is called once without a parent tree"),
                    () -> assertEquals(Map.of(path, content), files(repository, commit),
                            "the tree is the source's tree"),
                    () -> assertEquals(refsBefore, refs(repository), "no reference moved"));
        }

        @Test
        @DisplayName("GDR-NFR-3: an I/O failure of the source is a failure naming the exception class, nothing flushed")
        void sourceFailure(@InMemory Repository repository) {
            var marker = TestCommits.name();
            var content = distinctContent();

            var result = writer.writeTree(repository, List.of(), metadata(), (reader, inserter, parentTree) -> {
                inserter.insert(Constants.OBJ_BLOB, content.getBytes(UTF_8));
                throw new IOException(marker);
            });

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the source's failure is a failure"),
                    () -> assertNull(result.value(), "a failure carries no commit"),
                    () -> assertEquals(IOException.class.getSimpleName(), result.detail(),
                            "the detail names the exception class, never its message"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(content)),
                            "the object the source inserted is not flushed"));
        }

        @Test
        @DisplayName("GDR-CORE-4: an abbreviated parent is not found and the source is never called")
        void abbreviatedParent(@InMemory Repository repository) {
            var parent = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var source = new SingleFileSource(TestCommits.name(), content());

            var result = writer.writeTree(repository, List.of(parent.substring(0, 12)), metadata(), source);

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "the abbreviated parent is not found"),
                    () -> assertEquals("parents: not a full commit id", result.detail(), "the detail names the field"),
                    () -> assertTrue(source.parentTrees().isEmpty(), "the source is never called"));
        }

        @Test
        @DisplayName("a null argument is rejected")
        void nullArguments(@InMemory Repository repository) {
            var metadata = metadata();
            List<String> parents = List.of();
            var source = new SingleFileSource(TestCommits.name(), content());

            assertAll(Stream.<Executable>of(
                    () -> writer.writeTree(nullValue(), parents, metadata, source),
                    () -> writer.writeTree(repository, nullValue(), metadata, source),
                    () -> writer.writeTree(repository, parents, nullValue(), source),
                    () -> writer.writeTree(repository, parents, metadata, nullValue()))
                    .<Executable>map(call -> () -> assertThrows(NullPointerException.class, call, "null is rejected")));
        }
    }

    @Nested
    @DisplayName("one path strictness on every host")
    class PathStrictness {

        /**
         * Paths the checks for Windows or macOS refuse and the platform check of Linux accepts, so each is refused on
         * every host only because the writer applies one strictness: a Windows device name, also with an extension
         * and below a directory, a component ending in a dot or a space, a character Windows forbids, and a name HFS+
         * folds to {@code .git} (a zero-width non-joiner inside it).
         *
         * @return the paths
         */
        static Stream<String> refusedOnEveryHost() {
            return Stream.of("CON", "aux.txt", "dir/nul", "trailing.", "trailing ", "colon:name", "back\\slash",
                    "pipe|name", ".g‌it");
        }

        @ParameterizedTest(name = "[{0}]")
        @MethodSource("refusedOnEveryHost")
        @DisplayName("GDR-CORE-4: a path refused on Windows or macOS is refused on every host, nothing is written")
        void refusedOnEveryHost(String path, @InMemory Repository repository) {
            var content = distinctContent();

            var result = writer.write(repository, List.of(), metadata(), List.of(put(path, content)));

            NotFound.assertNothingWritten(repository, result, "edits: invalid path", content);
        }

        /**
         * Paths of each rule, and whether a put and a delete of them can be written.
         *
         * @return the path, the answer for a put and the answer for a delete
         */
        static Stream<Arguments> writablePaths() {
            return Stream.of(
                    Arguments.of("dir/file.txt", true, true),
                    Arguments.of("aux.txt", false, true),
                    Arguments.of("a:b", false, true),
                    Arguments.of(".git/config", false, false),
                    Arguments.of("", false, false),
                    Arguments.of("dir//file", false, false),
                    Arguments.of("a\uD800", false, false),
                    Arguments.of("\uDC00a/b", false, false),
                    Arguments.of("\uD83D\uDE00", true, true));
        }

        @ParameterizedTest(name = "[{0}]")
        @MethodSource("writablePaths")
        @DisplayName("GDR-CORE-4: the public path check answers as the write does, for a put, a put of a blob and a delete")
        void isWritablePath(String path, boolean put, boolean delete, @InMemory Repository repository) throws Exception {
            var content = content();
            var parent = commitWithTree(repository, Map.of(TestCommits.name(), content));
            var edits = Map.of(
                    put(path, content), put,
                    new GitTreeEdit.PutBlob(path, blobId(content).name()), put,
                    new GitTreeEdit.Delete(path), delete);

            assertAll(edits.entrySet().stream().<Executable>map(edit -> () -> assertAll(
                    () -> assertEquals(edit.getValue(), InCoreWriter.isWritablePath(edit.getKey()), "the check"),
                    () -> assertEquals(edit.getValue() ? null : "edits: invalid path",
                            writer.write(repository, List.of(parent.name()), metadata(), List.of(edit.getKey()))
                                    .detail(), "the write"))));
        }

        /**
         * Pairs of paths and whether they collide.
         *
         * @return the two paths and the answer
         */
        static Stream<Arguments> pathPairs() {
            return Stream.of(
                    Arguments.of("readme", "README", true),
                    Arguments.of("\u00e9", "e\u0301", true),
                    Arguments.of("Docs/a", "docs/b", true),
                    Arguments.of("Docs/a", "docs", true),
                    Arguments.of("docs/a/x", "docs/A/y", true),
                    Arguments.of("readme", "readme", false),
                    Arguments.of("docs/a", "docs/b", false),
                    Arguments.of("docs/a", "docs", false),
                    Arguments.of("a/readme", "b/README", false),
                    Arguments.of("docs", "docs2", false));
        }

        @ParameterizedTest(name = "[{0}] [{1}]")
        @MethodSource("pathPairs")
        @DisplayName("GDR-CORE-4: two paths collide when a file or a directory of both is spelled two ways, in either order")
        void collide(String one, String other, boolean collides) {
            assertAll(
                    () -> assertEquals(collides, InCoreWriter.collide(one, other), "in this order"),
                    () -> assertEquals(collides, InCoreWriter.collide(other, one), "in the other order"));
        }

        @Test
        @DisplayName("GDR-CORE-4: two paths equal without case are a duplicate, nothing is written")
        void caseFoldDuplicate(@InMemory Repository repository) {
            var path = TestCommits.name();
            var content = distinctContent();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(path, content), put(path.toUpperCase(Locale.ROOT), "upper-" + content)));

            NotFound.assertNothingWritten(repository, result, "edits: duplicate path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: the composed and the decomposed spelling of one name are a duplicate")
        void normalizedDuplicate(@InMemory Repository repository) {
            var prefix = TestCommits.name();
            // e with acute accent: one code point (NFC) and e followed by the combining acute accent (NFD)
            var composed = prefix + "é.txt";
            var decomposed = prefix + "é.txt";
            var content = distinctContent();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(composed, content), put(decomposed, "decomposed-" + content)));

            NotFound.assertNothingWritten(repository, result, "edits: duplicate path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: a directory in one spelling and a path below it in the other overlap")
        void normalizedOverlap(@InMemory Repository repository) {
            var prefix = TestCommits.name();
            var directory = prefix + "é";
            var below = prefix + "é/" + TestCommits.name();
            var content = distinctContent();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(directory, content), put(below, content)));

            NotFound.assertNothingWritten(repository, result, "edits: overlapping path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: distinct names are written, a decomposed one as the caller spelled it")
        void distinctNamesWritten(@InMemory Repository repository) throws Exception {
            var decomposed = TestCommits.name() + "é.txt";
            var nested = TestCommits.name() + "/" + TestCommits.name() + ".txt";
            var first = "first-" + content();
            var second = "second-" + content();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(decomposed, first), put(nested, second)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertEquals(Map.of(decomposed, first, nested, second), files(repository, commit),
                    "both paths are written, the decomposed name unnormalized");
        }

        @Test
        @DisplayName("GDR-CORE-4: two puts below one directory spelled two ways are a duplicate, nothing is written")
        void directoryInTwoSpellings(@InMemory Repository repository) {
            var directory = TestCommits.name();
            // e with acute accent: one code point (NFC) and e followed by the combining acute accent (NFD)
            var composed = directory + "é";
            var decomposed = directory + "é";
            var content = distinctContent();
            List<List<GitTreeEdit>> twoSpellings = List.of(
                    List.of(put(directory.toUpperCase(Locale.ROOT) + "/" + TestCommits.name(), content),
                            put(directory + "/" + TestCommits.name(), "lower-" + content)),
                    List.of(put(composed + "/" + TestCommits.name(), content),
                            put(decomposed + "/" + TestCommits.name(), "decomposed-" + content)),
                    List.of(put(directory + "/" + TestCommits.name(), content),
                            put(directory.toUpperCase(Locale.ROOT) + "/" + TestCommits.name() + "/"
                                    + TestCommits.name(), "deeper-" + content)));

            assertAll(twoSpellings.stream().<Executable>map(edits -> () -> NotFound.assertNothingWritten(repository,
                    writer.write(repository, List.of(), metadata(), edits), "edits: duplicate path", content)));
        }

        @Test
        @DisplayName("GDR-CORE-4: two puts below one directory in the same spelling are written")
        void directoryInOneSpelling(@InMemory Repository repository) throws Exception {
            var directory = TestCommits.name();
            var first = directory + "/" + TestCommits.name();
            var second = directory + "/" + TestCommits.name();
            var firstContent = "first-" + content();
            var secondContent = "second-" + content();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(first, firstContent), put(second, secondContent)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertEquals(Map.of(first, firstContent, second, secondContent), files(repository, commit),
                    "both puts are written below the one directory");
        }

        @Test
        @DisplayName("GDR-CORE-4: names that differ only in case at a final Greek capital sigma are a duplicate")
        void finalSigmaInTwoCases(@InMemory Repository repository) {
            // GREEK CAPITAL LETTER ALPHA and SIGMA against the small letters: String.toLowerCase applies the
            // context-sensitive Final_Sigma rule to the capital sigma at the end of a name only
            var upper = "ΑΣ";
            var lower = "ασ";
            var content = distinctContent();
            List<List<GitTreeEdit>> twoCases = List.of(
                    List.of(put(upper + "/x", content), put(lower + "/y", "lower-" + content)),
                    List.of(put(upper, content), put(lower, "lower-" + content)),
                    // the final small sigma is a third spelling of the same name on a case-insensitive file system
                    List.of(put(upper, content), put("ας", "final-" + content)));

            assertAll(twoCases.stream().<Executable>map(edits -> () -> NotFound.assertNothingWritten(repository,
                    writer.write(repository, List.of(), metadata(), edits), "edits: duplicate path", content)));
        }

        @Test
        @DisplayName("GDR-CORE-4: a capital I with a combining dot above and the small i with it are a duplicate")
        void dotAboveInTwoCases(@InMemory Repository repository) {
            // I and i followed by U+0307 COMBINING DOT ABOVE: NFC composes the capital pair to U+0130 only, so a key
            // that normalizes to NFC before it folds case gives the two names different keys
            var upper = "İ";
            var lower = "i̇";
            var content = distinctContent();
            List<List<GitTreeEdit>> twoCases = List.of(
                    List.of(put(upper + "/x", content), put(lower + "/y", "lower-" + content)),
                    List.of(put(upper, content), put(lower, "lower-" + content)),
                    // U+0130 LATIN CAPITAL LETTER I WITH DOT ABOVE is the composed form of the capital pair
                    List.of(put("İ", content), put(lower, "lower-" + content)));

            assertAll(twoCases.stream().<Executable>map(edits -> () -> NotFound.assertNothingWritten(repository,
                    writer.write(repository, List.of(), metadata(), edits), "edits: duplicate path", content)));
        }

        @Test
        @DisplayName("GDR-CORE-4: U+0130 and the plain small i are two distinct names and both are written")
        void dottedCapitalIAndPlainSmallIAreDistinct(@InMemory Repository repository) throws Exception {
            // U+0130 decomposes to I and U+0307, so its key keeps the combining dot and differs from the key of i
            var dotted = "İ.txt";
            var plain = "i.txt";
            var first = "first-" + content();
            var second = "second-" + content();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(dotted, first), put(plain, second)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertEquals(Map.of(dotted, first, plain, second), files(repository, commit),
                    "both paths are written: the dotted capital I is no case variant of the plain small i");
        }

        @Test
        @DisplayName("GDR-CORE-4: the dotless small i and the plain small i fold to one key and are a duplicate")
        void dotlessIFoldsOntoPlainI(@InMemory Repository repository) {
            // U+0131 LATIN SMALL LETTER DOTLESS I upper-cases to I, which lower-cases to i: the simple fold joins a
            // pair some file systems keep apart, a refusal on the safe side that this test pins
            var dotless = "ı.txt";
            var plain = "i.txt";
            var content = distinctContent();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(dotless, content), put(plain, "plain-" + content)));

            NotFound.assertNothingWritten(repository, result, "edits: duplicate path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: two puts below one directory ending in a Greek capital sigma are written")
        void finalSigmaInOneSpelling(@InMemory Repository repository) throws Exception {
            var directory = "ΑΣ";
            var first = directory + "/x";
            var second = directory + "/y";
            var firstContent = "first-" + content();
            var secondContent = "second-" + content();

            var result = writer.write(repository, List.of(), metadata(),
                    List.of(put(first, firstContent), put(second, secondContent)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertEquals(Map.of(first, firstContent, second, secondContent), files(repository, commit),
                    "both puts are written below the one directory");
        }

        @Test
        @DisplayName("GDR-CORE-4: a path that is a directory of another edit's path is refused, nothing is written")
        void overlappingPaths(@InMemory Repository repository) {
            var directory = TestCommits.name();
            var below = directory + "/" + TestCommits.name();
            var deeper = below + "/" + TestCommits.name();
            var content = distinctContent();
            List<List<GitTreeEdit>> overlapping = List.of(
                    List.of(put(directory, content), put(below, content)),
                    List.of(put(below, content), put(directory, content)),
                    List.of(put(directory, content), put(deeper, content)),
                    List.of(new GitTreeEdit.Delete(directory), new GitTreeEdit.Delete(below), put(deeper, content)),
                    List.of(put(directory.toUpperCase(Locale.ROOT), content), put(below, content)),
                    List.of(new GitTreeEdit.Delete(directory), put(directory.toUpperCase(Locale.ROOT), content),
                            put(below, content)));

            assertAll(overlapping.stream().<Executable>map(edits -> () -> NotFound.assertNothingWritten(repository,
                    writer.write(repository, List.of(), metadata(), edits), "edits: overlapping path", content)));
        }

        @Test
        @DisplayName("GDR-CORE-4: a path that only shares a prefix of characters with another is no overlap")
        void sharedPrefixIsNoOverlap(@InMemory Repository repository) throws Exception {
            var name = TestCommits.name();
            var sibling = name + "-" + TestCommits.name() + "/" + TestCommits.name();
            var first = "first-" + content();
            var second = "second-" + content();

            var result = writer.write(repository, List.of(), metadata(), List.of(put(name, first), put(sibling, second)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertEquals(Map.of(name, first, sibling, second), files(repository, commit),
                    "both paths are written, the shared characters are no directory");
        }
    }

    @Nested
    @DisplayName("deletes and the parent's tree")
    class DeletesAndParentTree {

        private final ReferenceUpdater updater = new ReferenceUpdater(writer);

        /**
         * Names valid on Linux and refused on Windows, which another tool can have left in a tree: a device name with an
         * extension, a name ending in a dot, and a name holding a colon.
         *
         * @return the names
         */
        static Stream<String> namesInvalidOnWindowsOnly() {
            return Stream.of("aux.txt", "trailing.", "a:b");
        }

        @ParameterizedTest(name = "[{0}]")
        @MethodSource("namesInvalidOnWindowsOnly")
        @DisplayName("GDR-CORE-4: a delete of a name only Windows refuses removes it from the parent's tree")
        void deleteOfWindowsInvalidName(String name, @InMemory Repository repository) throws Exception {
            var kept = TestCommits.name();
            var keptContent = content();
            var parent = commitWithTree(repository, Map.of(name, content(), kept, keptContent));

            var result = writer.write(repository, List.of(parent.name()), metadata(),
                    List.of(new GitTreeEdit.Delete(name)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the delete is written"),
                    () -> assertEquals(Map.of(kept, keptContent), files(repository, commit),
                            "the name is gone and the other file kept"));
        }

        @ParameterizedTest(name = "[{0}]")
        @MethodSource("namesInvalidOnWindowsOnly")
        @DisplayName("GDR-CORE-5: a compare-and-swap that deletes a name only Windows refuses moves the reference")
        void deleteOfWindowsInvalidNameBySwap(String name, @InMemory Repository repository) throws Exception {
            var kept = TestCommits.name();
            var keptContent = content();
            var parent = commitWithTree(repository, Map.of(name, content(), kept, keptContent));
            var refName = GitIdentity.branchRef(TestCommits.name());
            TestCommits.setRef(repository, refName, parent);

            var result = updater.compareAndSwap(repository, refName, metadata(),
                    tree -> List.of(new GitTreeEdit.Delete(name)), 1);

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the swap is written"),
                    () -> assertEquals(commit.getId(),
                            Objects.requireNonNull(repository.exactRef(refName), "the reference exists").getObjectId(),
                            "the reference points at the new commit"),
                    () -> assertEquals(parent, commit.getParent(0).getId(), "the parent is the former tip"),
                    () -> assertEquals(Map.of(kept, keptContent), files(repository, commit),
                            "the name is gone and the other file kept"));
        }

        /** JGit 8.0.0 encodes an unpaired surrogate as {@code ?}, so the delete would name the other file. */
        @Test
        @DisplayName("GDR-CORE-4: a delete of a name with an unpaired surrogate is refused, the file JGit would take for it stays")
        void deleteOfUnpairedSurrogate(@InMemory Repository repository) throws Exception {
            var refName = GitIdentity.branchRef(TestCommits.name());
            var parent = commitWithTree(repository, Map.of("a?", content()));
            TestCommits.setRef(repository, refName, parent);

            var result = updater.compareAndSwap(repository, refName, metadata(),
                    _ -> List.of(new GitTreeEdit.Delete("a\uD800")), 1);

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.NOT_FOUND, "edits: invalid path"), result, "refused"),
                    () -> assertEquals(parent, Objects.requireNonNull(repository.exactRef(refName)).getObjectId(),
                            "the file stays"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a put overwriting an existing name only Windows refuses stays refused")
        void putOverwritingWindowsInvalidName(@InMemory Repository repository) throws Exception {
            var parent = commitWithTree(repository, Map.of("aux.txt", content(), TestCommits.name(), content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent.name()), metadata(), List.of(put("aux.txt", content)));

            NotFound.assertNothingWritten(repository, result, "edits: invalid path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: a delete of a name JGit refuses on every host stays refused")
        void deleteOfNameRefusedEverywhere(@InMemory Repository repository) {
            var parent = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var content = distinctContent();

            var results = Stream.of(".GIT", "git~1", "dir/..", "")
                    .map(path -> writer.write(repository, List.of(parent), metadata(),
                            List.of(put(TestCommits.name(), content), new GitTreeEdit.Delete(path))))
                    .toList();

            assertAll(results.stream().<Executable>map(result -> () -> NotFound.assertNothingWritten(repository,
                    result, "edits: invalid path", content)));
        }

        @Test
        @DisplayName("GDR-CORE-4: a put that differs from a name of the parent's tree only in case is a duplicate")
        void putCaseFoldsOntoParentName(@InMemory Repository repository) {
            var existing = TestCommits.name();
            var existingContent = content();
            var parent = writeRoot(repository, Map.of(existing, existingContent));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(existing.toUpperCase(Locale.ROOT), content)));
            var sameSpelling = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(existing, "same-" + content)));

            assertAll(
                    () -> NotFound.assertNothingWritten(repository, result, "edits: duplicate path", content),
                    () -> assertEquals(GitOutcome.OK, sameSpelling.outcome(),
                            "a put in the parent's own spelling overwrites the file"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a put below a directory of the parent's tree spelled in another case is a duplicate")
        void putCaseFoldsOntoParentDirectory(@InMemory Repository repository) {
            var directory = TestCommits.name();
            var parent = writeRoot(repository, Map.of(directory + "/" + TestCommits.name(), content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(directory.toUpperCase(Locale.ROOT) + "/" + TestCommits.name(), content)));

            NotFound.assertNothingWritten(repository, result, "edits: duplicate path", content);
        }

        @Test
        @DisplayName("GDR-CORE-5: a compare-and-swap whose put case-folds onto the tip's tree leaves the reference")
        void putCaseFoldsOntoParentBySwap(@InMemory Repository repository) throws Exception {
            var existing = TestCommits.name();
            var refName = GitIdentity.branchRef(TestCommits.name());
            var tip = ObjectId.fromString(writeRoot(repository, Map.of(existing, content())));
            TestCommits.setRef(repository, refName, tip);
            var content = distinctContent();

            var result = updater.compareAndSwap(repository, refName, metadata(),
                    tree -> List.of(put(existing.toUpperCase(Locale.ROOT), content)), 1);

            assertAll(
                    () -> NotFound.assertNothingWritten(repository, result, "edits: duplicate path", content),
                    () -> assertEquals(tip,
                            Objects.requireNonNull(repository.exactRef(refName), "the reference exists").getObjectId(),
                            "the reference is untouched"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a delete of a file with a put below its path replaces the file by a directory")
        void deleteOfDirectoryOfPut(@InMemory Repository repository) throws Exception {
            var directory = TestCommits.name();
            var below = directory + "/" + TestCommits.name();
            var parent = writeRoot(repository, Map.of(directory, content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(),
                    List.of(new GitTreeEdit.Delete(directory), put(below, content)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the delete and the put are written"),
                    () -> assertEquals(Map.of(below, content), files(repository, commit),
                            "the tree holds the put below the deleted file only"));
        }

        @Test
        @DisplayName("GDR-CORE-4: puts below a deleted file that spell one directory two ways are a duplicate")
        void deleteOfDirectoryOfPutsInTwoSpellings(@InMemory Repository repository) {
            var file = TestCommits.name();
            var directory = TestCommits.name();
            var parent = writeRoot(repository, Map.of(file, content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(), List.of(new GitTreeEdit.Delete(file),
                    put(file + "/" + directory.toUpperCase(Locale.ROOT) + "/" + TestCommits.name(), content),
                    put(file + "/" + directory + "/" + TestCommits.name(), "lower-" + content)));

            NotFound.assertNothingWritten(repository, result, "edits: duplicate path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: puts below a deleted file in one spelling replace the file by a directory")
        void deleteOfDirectoryOfPutsInOneSpelling(@InMemory Repository repository) throws Exception {
            var file = TestCommits.name();
            var first = file + "/" + TestCommits.name();
            var second = file + "/" + TestCommits.name();
            var parent = writeRoot(repository, Map.of(file, content()));
            var firstContent = "first-" + content();
            var secondContent = "second-" + content();

            var result = writer.write(repository, List.of(parent), metadata(), List.of(new GitTreeEdit.Delete(file),
                    put(first, firstContent), put(second, secondContent)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertEquals(Map.of(first, firstContent, second, secondContent), files(repository, commit),
                    "the tree holds both puts below the deleted file");
        }

        @Test
        @DisplayName("GDR-CORE-4: a put of a file with the deletes of every file below its path replaces the directory by the file")
        void putReplacesDirectory(@InMemory Repository repository) {
            var directory = TestCommits.name();
            var first = directory + "/" + TestCommits.name();
            var second = directory + "/" + TestCommits.name() + "/" + TestCommits.name();
            // these names sort between the file and the files below the directory of its name
            var siblings = Map.of(directory + "-s", content(), directory + ".s", content(), directory + "0", content());
            Map<String, String> files = new TreeMap<>(siblings);
            files.put(first, content());
            files.put(second, content());
            var parent = writeRoot(repository, files);
            var content = distinctContent();
            Map<String, String> expected = new TreeMap<>(siblings);
            expected.put(directory, content);

            var putFirst = writer.write(repository, List.of(parent), metadata(), List.of(put(directory, content),
                    new GitTreeEdit.Delete(second), new GitTreeEdit.Delete(first)));
            var putLast = writer.write(repository, List.of(parent), metadata(), List.of(new GitTreeEdit.Delete(first),
                    new GitTreeEdit.Delete(second), put(directory, content)));

            assertAll(Stream.of(putFirst, putLast).<Executable>map(result -> () -> assertEquals(expected,
                    files(repository, parse(repository, Objects.requireNonNull(result.value(), result::detail))),
                    "the file and its siblings")));
        }

        @Test
        @DisplayName("GDR-CORE-4: a put in another case than the directory whose files are all deleted replaces it")
        void putReplacesDirectoryInAnotherCase(@InMemory Repository repository) throws Exception {
            var directory = TestCommits.name();
            var below = directory + "/" + TestCommits.name();
            var upper = directory.toUpperCase(Locale.ROOT);
            var parent = writeRoot(repository, Map.of(below, content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(upper, content), new GitTreeEdit.Delete(below)));

            assertEquals(Map.of(upper, content),
                    files(repository, parse(repository, Objects.requireNonNull(result.value(), result::detail))));
        }

        @Test
        @DisplayName("GDR-CORE-4: a delete below a put is accepted where the parent holds no file there")
        void putWithDeleteOfAbsentFile(@InMemory Repository repository) {
            var directory = TestCommits.name();
            var other = TestCommits.name();
            var otherContent = content();
            var parent = writeRoot(repository, Map.of(other, otherContent));
            var content = distinctContent();
            var edits = List.of(put(directory, content), new GitTreeEdit.Delete(directory + "/" + TestCommits.name()));

            var onParent = writer.write(repository, List.of(parent), metadata(), edits);
            var root = writer.write(repository, List.of(), metadata(), edits);

            assertAll(
                    () -> assertEquals(Map.of(directory, content, other, otherContent),
                            files(repository, parse(repository, Objects.requireNonNull(onParent.value())))),
                    () -> assertEquals(Map.of(directory, content),
                            files(repository, parse(repository, Objects.requireNonNull(root.value())))));
        }

        @Test
        @DisplayName("GDR-CORE-4: a put of a file stays refused with a put below it, and with deletes that leave a file below it")
        void putAboveKeptFileStaysRefused(@InMemory Repository repository) {
            var directory = TestCommits.name();
            var below = directory + "/a" + TestCommits.name();
            var kept = directory + "/b" + TestCommits.name() + "/" + TestCommits.name();
            var parent = writeRoot(repository, Map.of(below, content(), kept, content()));
            var content = distinctContent();

            var oneKept = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(directory, content), new GitTreeEdit.Delete(below)));
            var anotherCase = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(directory, content), new GitTreeEdit.Delete(below),
                            new GitTreeEdit.Delete(kept.toUpperCase(Locale.ROOT))));
            var upperPut = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(directory.toUpperCase(Locale.ROOT), content), new GitTreeEdit.Delete(below)));
            var withPut = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(directory, content), put(below, "below-" + content)));
            var putAndDelete = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(below, content), new GitTreeEdit.Delete(below)));

            assertAll(
                    () -> NotFound.assertNothingWritten(repository, oneKept, "edits: overlapping path", content),
                    () -> NotFound.assertNothingWritten(repository, anotherCase, "edits: overlapping path", content),
                    () -> NotFound.assertNothingWritten(repository, upperPut, "edits: overlapping path", content),
                    () -> NotFound.assertNothingWritten(repository, withPut, "edits: overlapping path", content),
                    () -> NotFound.assertNothingWritten(repository, putAndDelete, "edits: duplicate path", content));
        }

        @Test
        @DisplayName("GDR-CORE-4: a delete with a put of the same name in another case renames it in one write")
        void caseOnlyRename(@InMemory Repository repository) {
            var existing = TestCommits.name();
            var renamed = existing.toUpperCase(Locale.ROOT);
            var kept = TestCommits.name() + "-" + TestCommits.name();
            var keptContent = content();
            var parent = writeRoot(repository, Map.of(existing, content(), kept, keptContent));
            var content = distinctContent();

            var deleteFirst = writer.write(repository, List.of(parent), metadata(),
                    List.of(new GitTreeEdit.Delete(existing), put(renamed, content)));
            var putFirst = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(renamed, content), new GitTreeEdit.Delete(existing)));

            assertAll(Stream.of(deleteFirst, putFirst).<Executable>map(result -> () -> assertEquals(
                    Map.of(renamed, content, kept, keptContent),
                    files(repository, parse(repository, Objects.requireNonNull(result.value(), "the rename is written"))),
                    "the old spelling is gone, the new one holds the put, whatever the order of the edits")));
        }

        @Test
        @DisplayName("GDR-CORE-4: a delete of the composed spelling with a put of the decomposed one renames it")
        void compositionOnlyRename(@InMemory Repository repository) throws Exception {
            var prefix = TestCommits.name();
            // e with acute accent: one code point (NFC) and e followed by the combining acute accent (NFD)
            var composed = prefix + "é.txt";
            var decomposed = prefix + "é.txt";
            var parent = writeRoot(repository, Map.of(composed, content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(),
                    List.of(new GitTreeEdit.Delete(composed), put(decomposed, content)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the rename is written"));
            assertEquals(Map.of(decomposed, content), files(repository, commit),
                    "the composed name is gone, the decomposed one holds the put");
        }

        @Test
        @DisplayName("GDR-CORE-4: a tree holding two spellings of one name is repaired by deleting one and putting the other")
        void twoSpellingsRepaired(@InMemory Repository repository) throws Exception {
            var lower = TestCommits.name();
            var upper = lower.toUpperCase(Locale.ROOT);
            var parent = commitWithTree(repository, Map.of(lower, content(), upper, content()));
            var content = distinctContent();

            var putOnly = writer.write(repository, List.of(parent.name()), metadata(), List.of(put(lower, content)));
            var repaired = writer.write(repository, List.of(parent.name()), metadata(),
                    List.of(new GitTreeEdit.Delete(upper), put(lower, content)));

            var commit = parse(repository, Objects.requireNonNull(repaired.value(), "the repair is written"));
            assertAll(
                    () -> assertEquals(GitOutcome.NOT_FOUND, putOnly.outcome(),
                            "a put of either spelling alone stays refused"),
                    () -> assertEquals("edits: duplicate path", putOnly.detail(), "the put alone is a duplicate"),
                    () -> assertEquals(Map.of(lower, content), files(repository, commit),
                            "the deleted spelling is gone, the other holds the put"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a delete of a file with a put below it in another case replaces it by a directory")
        void deleteOfFileWithPutBelowInOtherCase(@InMemory Repository repository) throws Exception {
            var file = TestCommits.name();
            var below = file.toUpperCase(Locale.ROOT) + "/" + TestCommits.name();
            var parent = writeRoot(repository, Map.of(file, content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(),
                    List.of(new GitTreeEdit.Delete(file), put(below, content)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            assertEquals(Map.of(below, content), files(repository, commit),
                    "the file is gone, the directory in the other case holds the put");
        }

        @Test
        @DisplayName("GDR-CORE-4: a delete in another case than the file removes nothing and keeps it in the comparison")
        void deleteInOtherCaseRemovesNothing(@InMemory Repository repository) throws Exception {
            var file = TestCommits.name();
            var otherCase = file.toUpperCase(Locale.ROOT);
            var name = TestCommits.name();
            var parent = writeRoot(repository, Map.of(file, content()));
            var content = distinctContent();
            var belowFile = "below-" + content();

            var belowOtherCase = writer.write(repository, List.of(parent), metadata(),
                    List.of(new GitTreeEdit.Delete(otherCase), put(otherCase + "/" + name, content)));
            var belowSameCase = writer.write(repository, List.of(parent), metadata(),
                    List.of(new GitTreeEdit.Delete(otherCase), put(file + "/" + name, belowFile)));

            var commit = parse(repository, Objects.requireNonNull(belowSameCase.value(), "the commit is written"));
            assertAll(
                    () -> NotFound.assertNothingWritten(repository, belowOtherCase, "edits: duplicate path", content),
                    () -> assertEquals(Map.of(file + "/" + name, belowFile), files(repository, commit),
                            "JGit replaces the file by the directory of the put, the delete removed nothing else"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a delete of the decoded name of a path that is no UTF-8 removes nothing and keeps it in the comparison")
        void deleteOfDecodedNonUtf8NameRemovesNothing(@InMemory Repository repository) throws Exception {
            var prefix = TestCommits.name().toLowerCase(Locale.ROOT) + "x";
            // the byte 0xFF is no UTF-8: JGit 8.0.0 decodes the entry's path with the replacement character U+FFFD,
            // which a delete encodes as the three bytes EF BF BD, so it removes nothing
            var decoded = prefix + "�";
            var parent = commitWithRawName(repository, prefix.getBytes(UTF_8), (byte) 0xFF);
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent.name()), metadata(),
                    List.of(new GitTreeEdit.Delete(decoded), put(decoded.toUpperCase(Locale.ROOT), content)));

            NotFound.assertNothingWritten(repository, result, "edits: duplicate path", content);
        }

        @Test
        @DisplayName("GDR-CORE-4: a put below a name the write both deletes and puts overlaps")
        void putBelowRenamedName(@InMemory Repository repository) {
            var existing = TestCommits.name();
            var parent = writeRoot(repository, Map.of(existing, content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(), List.of(new GitTreeEdit.Delete(existing),
                    put(existing.toUpperCase(Locale.ROOT), content), put(existing + "/" + TestCommits.name(), content)));

            NotFound.assertNothingWritten(repository, result, "edits: overlapping path", content);
        }
    }

    @Nested
    @DisplayName("failures JGit raises unchecked")
    class UncheckedFailures {

        /**
         * Names JGit's path check refuses on every host, so a tree holding one can only have been written by another
         * tool, through an {@link ObjectInserter}.
         *
         * @return the names
         */
        static Stream<String> namesRefusedInATree() {
            return Stream.of(".GIT", ".Git", "git~1", "GIT~1");
        }

        @ParameterizedTest(name = "[{0}]")
        @MethodSource("namesRefusedInATree")
        @DisplayName("GDR-CORE-4: a parent tree holding a path JGit refuses is a failure naming the class only")
        void parentTreeWithRefusedPath(String name, @InMemory Repository repository) throws Exception {
            var parent = commitWithTree(repository, Map.of(name, content(), TestCommits.name(), content()));
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent.name()), metadata(),
                    List.of(put(TestCommits.name(), content)));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the refused path is a failure"),
                    () -> assertNull(result.value(), "a failure carries no commit"),
                    () -> assertEquals("InvalidPathException", result.detail(),
                            "the detail names the exception class, never the path"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(content)),
                            "the content of the put is not written"));
        }

        @ParameterizedTest
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-CORE-4: a parent whose subtree is cut off is FAILED as CorruptObjectException")
        void parentWithTruncatedSubtree(TreeCut cut, @InMemory Repository repository) throws Exception {
            // JGit 8.0.0 DirCache.read walks every subtree with a CanonicalTreeParser, which reads past the end of the
            // cut tree with ArrayIndexOutOfBoundsException; the writer reads the tree through RepositoryReader
            var parent = MalformedObjects.commit(repository,
                    MalformedObjects.truncatedDirectoryTree(repository, TestCommits.name(), TestCommits.name(), cut),
                    "m");
            var content = distinctContent();

            var result = writer.write(repository, List.of(parent.name()), metadata(),
                    List.of(put(TestCommits.name(), content)));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"), result,
                            "the cut tree is a failure, not an exception"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(content)),
                            "the content of the put is not written"));
        }

        /**
         * Two entries of one name in the tree of the parent: JGit 8.0.0 {@code DirCache.read} throws an
         * {@code IllegalStateException} for two files ({@code DirCacheBuilder.bad}, whose message holds the path) and
         * its subclass {@code DirCacheNameConflictException} for a file and a directory
         * ({@code BaseDirCacheEditor.checkNameConflicts}).
         */
        @ParameterizedTest(name = "[a file and a directory: {0}]")
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-CORE-4: a parent tree holding one name twice is a failure naming the class only")
        void parentTreeWithOneNameTwice(boolean directory, @InMemory Repository repository) throws Exception {
            var name = TestCommits.name();
            var parent = MalformedObjects.commit(repository, directory
                    ? MalformedObjects.fileAndDirectoryOfOneNameTree(repository, name, TestCommits.name())
                    : MalformedObjects.twoFilesOfOneNameTree(repository, name), "m");
            var content = distinctContent();
            var before = refs(repository);

            var result = writer.write(repository, List.of(parent.name()), metadata(),
                    List.of(put(TestCommits.name(), content)));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED,
                                    directory ? "DirCacheNameConflictException" : "IllegalStateException"), result,
                            "the tree is a failure, the detail naming the exception class, never the path"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(content)),
                            "the content of the put is not written"),
                    () -> assertEquals(before, refs(repository), "no reference moved"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a parent JGit cannot parse is FAILED as CorruptObjectException")
        void malformedParent(@InMemory Repository repository) throws Exception {
            var tree = MalformedObjects.emptyTree(repository);

            assertAll(Stream.of(MalformedObjects.invalidTreeIdCommit(repository),
                    MalformedObjects.endsAfterTreeLineCommit(repository, tree),
                    MalformedObjects.parentIsItsTreeCommit(repository, tree)).<Executable>map(parent -> () ->
                    assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"),
                            writer.write(repository, List.of(parent.name()), metadata(),
                                    List.of(put(TestCommits.name(), content()))), "a malformed parent")));
        }

        @Test
        @DisplayName("GDR-CORE-4: an invalid gpg.format of a signed commit is a failure, and the signer is not called")
        void invalidGpgFormat(@InMemory Repository repository) {
            repository.getConfig().setString(ConfigConstants.CONFIG_GPG_SECTION, null,
                    ConfigConstants.CONFIG_KEY_FORMAT, "bogus-" + TestCommits.name());
            var signer = TestSigner.signing();
            var plain = metadata();
            var signed = new GitCommitMetadata(plain.author(), plain.committer(), plain.message(),
                    new GitCommitSigning(signer, TestSigner.KEY, null));
            var content = distinctContent();

            var result = writer.write(repository, List.of(), signed, List.of(put(TestCommits.name(), content)));
            var unsigned = writer.write(repository, List.of(), metadata(),
                    List.of(put(TestCommits.name(), distinctContent())));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the invalid format is a failure"),
                    () -> assertNull(result.value(), "a failure carries no commit"),
                    () -> assertEquals(IllegalArgumentException.class.getSimpleName(), result.detail(),
                            "the detail names the exception class, never the value"),
                    () -> assertTrue(signer.payloads().isEmpty(), "the signer is not called"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(content)),
                            "the content of the put is not written"),
                    () -> assertEquals(GitOutcome.OK, unsigned.outcome(),
                            "an unsigned commit does not read gpg.format and is written"));
        }

        @Test
        @DisplayName("GDR-CORE-4: an unchecked exception of the caller's signer propagates unchanged")
        void signerExceptionPropagates(@InMemory Repository repository) {
            var failure = new IllegalStateException(TestCommits.name());
            var plain = metadata();
            var signed = new GitCommitMetadata(plain.author(), plain.committer(), plain.message(),
                    new GitCommitSigning(throwing(failure), null, null));
            var content = distinctContent();
            var edits = List.of(put(TestCommits.name(), content));
            List<String> parents = List.of();

            var thrown = assertThrows(IllegalStateException.class, () -> writer.write(repository, parents, signed,
                    edits), "the signer's exception is not mapped to an outcome");

            assertAll(
                    () -> assertSame(failure, thrown, "the very exception of the signer propagates"),
                    () -> assertFalse(repository.getObjectDatabase().has(blobId(content)),
                            "nothing is flushed"));
        }

        @Test
        @DisplayName("GDR-CORE-4: a tree of the source too large to be read in one piece is a failure naming the class")
        void largeTreeOfTheSource(@InMemory Repository repository) {
            var result = writer.writeTree(repository, List.of(), metadata(), (reader, inserter, parentTree) -> {
                throw new LargeObjectException();
            });

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the large tree is a failure"),
                    () -> assertNull(result.value(), "a failure carries no commit"),
                    () -> assertEquals(LargeObjectException.class.getSimpleName(), result.detail(),
                            "the detail names the exception class"));
        }

        @Test
        @DisplayName("GDR-CORE-4: any other unchecked exception of the source propagates unchanged")
        void otherSourceExceptionPropagates(@InMemory Repository repository) {
            var failure = new IllegalStateException(TestCommits.name());
            var metadata = metadata();
            List<String> parents = List.of();

            var thrown = assertThrows(IllegalStateException.class,
                    () -> writer.writeTree(repository, parents, metadata, (reader, inserter, parentTree) -> {
                        throw failure;
                    }), "the source's exception is not mapped to an outcome");

            assertSame(failure, thrown, "the very exception of the source propagates");
        }
    }

    /**
     * Writes a commit whose tree holds exactly the regular files, through a {@link TreeFormatter}, so no path check of
     * JGit runs: the way another tool could have written a tree JGit refuses to read into a {@code DirCache}.
     *
     * @param repository the repository receiving the commit
     * @param files      the content of each file by its name, a single path component each
     * @param parents    the parents of the commit
     * @return the id of the commit
     * @throws IOException if an object cannot be inserted
     */
    static ObjectId commitWithTree(Repository repository, Map<String, String> files, ObjectId... parents)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            for (var file : new TreeMap<>(files).entrySet()) {
                tree.append(file.getKey(), FileMode.REGULAR_FILE,
                        inserter.insert(Constants.OBJ_BLOB, file.getValue().getBytes(UTF_8)));
            }
            var commit = new CommitBuilder();
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(person());
            commit.setCommitter(person());
            commit.setMessage(message());
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes a commit whose tree holds one regular file named by the bytes {@code prefix} followed by {@code last},
     * through a {@link TreeFormatter}, so a name that is no UTF-8 reaches the tree.
     *
     * @param repository the repository receiving the commit
     * @param prefix     the first bytes of the name
     * @param last       the last byte of the name
     * @return the id of the commit
     * @throws IOException if an object cannot be inserted
     */
    static ObjectId commitWithRawName(Repository repository, byte[] prefix, byte last) throws IOException {
        var name = Arrays.copyOf(prefix, prefix.length + 1);
        name[prefix.length] = last;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(name, 0, name.length, FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, content().getBytes(UTF_8)));
            var commit = new CommitBuilder();
            commit.setTreeId(inserter.insert(tree));
            commit.setAuthor(person());
            commit.setCommitter(person());
            commit.setMessage(message());
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /** A signer that throws the given unchecked exception from every signing. */
    private static Signer throwing(RuntimeException failure) {
        return new Signer() {

            @Override
            public GpgSignature sign(Repository repository, GpgConfig config, byte[] data, PersonIdent committer,
                    @Nullable String signingKey, @Nullable CredentialsProvider credentialsProvider) {
                throw failure;
            }

            @Override
            public boolean canLocateSigningKey(Repository repository, GpgConfig config, PersonIdent committer,
                    @Nullable String signingKey, @Nullable CredentialsProvider credentialsProvider) {
                return true;
            }
        };
    }

    /**
     * A tree source that inserts a tree of one regular file and records the parent trees it is called with.
     */
    static final class SingleFileSource implements InCoreWriter.GitTreeSource {

        private final String path;
        private final String content;
        private final List<@Nullable String> parentTrees = new ArrayList<>();
        private @Nullable ObjectId written;

        SingleFileSource(String path, String content) {
            this.path = path;
            this.content = content;
        }

        @Override
        public ObjectId write(ObjectReader reader, ObjectInserter inserter, @Nullable ObjectId firstParentTree)
                throws IOException {
            parentTrees.add(firstParentTree == null ? null : firstParentTree.name());
            var tree = new TreeFormatter();
            tree.append(path, FileMode.REGULAR_FILE, inserter.insert(Constants.OBJ_BLOB, content.getBytes(UTF_8)));
            var id = inserter.insert(tree);
            written = id;
            return id;
        }

        /** The parent trees of the calls, in order; {@code null} for a root commit. */
        List<@Nullable String> parentTrees() {
            return new ArrayList<>(parentTrees);
        }

        /** The tree of the last call. */
        ObjectId written() {
            return Objects.requireNonNull(written, "the source was called");
        }
    }

    @Test
    @DisplayName("GDR-CORE-4: writing into a bare repository on disk changes no file outside objects/ and no reference")
    void onlyObjectsChange(@LocalRepository Repository repository) throws Exception {
        var parent = TestCommits.commitOn(repository, GitIdentity.branchRef(TestCommits.name()));
        var root = repository.getDirectory().toPath();
        var filesBefore = snapshot(root);
        var refsBefore = refs(repository);
        var content = distinctContent();
        var path = TestCommits.name();

        var result = writer.write(repository, List.of(parent.name()), metadata(), List.of(put(path, content)));

        var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
        assertAll(
                () -> assertFalse(filesBefore.isEmpty(), "the repository holds files outside objects/"),
                () -> assertEquals(filesBefore, snapshot(root), "no file outside objects/ changed"),
                () -> assertEquals(refsBefore, refs(repository), "no reference changed"),
                () -> assertTrue(repository.getObjectDatabase().has(commit), "the commit is in the object database"),
                () -> assertEquals(content, files(repository, commit).get(path), "the commit holds the put"));
    }

    /** The content of every regular file below the repository directory outside {@code objects/}, by its path. */
    private static Map<String, String> snapshot(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            List<Path> files = paths.filter(Files::isRegularFile)
                    .filter(file -> !root.relativize(file).startsWith(OBJECTS))
                    .toList();
            Map<String, String> snapshot = new TreeMap<>();
            for (Path file : files) {
                snapshot.put(root.relativize(file).toString(), HexFormat.of().formatHex(Files.readAllBytes(file)));
            }
            return snapshot;
        }
    }

    /** The commit {@code HEAD} points at; {@code null} while it is unborn. */
    private static @Nullable ObjectId headCommit(Repository repository) throws IOException {
        Ref head = repository.exactRef(Constants.HEAD);
        return head == null ? null : head.getObjectId();
    }

    /**
     * A signer that fails every signing with an instance of an anonymous {@link IOException} subclass, whose simple
     * class name is empty.
     *
     * @param message the message of the exception, so a test can check it never reaches a result
     */
    private static Signer anonymouslyFailing(String message) {
        return new Signer() {

            @Override
            public GpgSignature sign(Repository repository, GpgConfig config, byte[] data, PersonIdent committer,
                    @Nullable String signingKey, @Nullable CredentialsProvider credentialsProvider) throws IOException {
                throw new IOException(message) {

                    @Serial
                    private static final long serialVersionUID = 1L;
                };
            }

            @Override
            public boolean canLocateSigningKey(Repository repository, GpgConfig config, PersonIdent committer,
                    @Nullable String signingKey, @Nullable CredentialsProvider credentialsProvider) {
                return true;
            }
        };
    }

    /** Inserts content as a blob and flushes it, as an upload through {@link BlobStreams} leaves it. */
    private static String insertBlob(Repository repository, String content) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId id = inserter.insert(Constants.OBJ_BLOB, content.getBytes(UTF_8));
            inserter.flush();
            return id.name();
        }
    }

    @Nested
    @DisplayName("a put of an existing blob by its id")
    class PutBlobWriting {

        @Test
        @DisplayName("GDR-CORE-16: a put of a blob by id references the existing blob with its length and its mode")
        void existingBlobReferenced(@InMemory Repository repository) throws Exception {
            var parent = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var regular = TestCommits.name();
            var executable = TestCommits.name();
            var content = distinctContent();
            var blob = insertBlob(repository, content);

            var result = writer.write(repository, List.of(parent), metadata(), List.of(
                    new GitTreeEdit.PutBlob(regular, blob),
                    new GitTreeEdit.PutBlob(executable, blob.toUpperCase(Locale.ROOT),
                            GitTreeEdit.Mode.EXECUTABLE_FILE)));

            var commit = parse(repository, Objects.requireNonNull(result.value(), "the commit is written"));
            Map<String, FileMode> modes = new TreeMap<>();
            Map<String, ObjectId> ids = new TreeMap<>();
            try (TreeWalk walk = new TreeWalk(repository)) {
                walk.addTree(commit.getTree());
                while (walk.next()) {
                    modes.put(walk.getPathString(), walk.getFileMode(0));
                    ids.put(walk.getPathString(), walk.getObjectId(0));
                }
            }
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the commit is written"),
                    () -> assertEquals(ObjectId.fromString(blob), ids.get(regular), "the existing blob is referenced"),
                    () -> assertEquals(ObjectId.fromString(blob), ids.get(executable),
                            "an id in upper case names the same blob"),
                    () -> assertEquals(FileMode.REGULAR_FILE, modes.get(regular), "a regular file by default"),
                    () -> assertEquals(FileMode.EXECUTABLE_FILE, modes.get(executable), "the mode as passed"),
                    () -> assertEquals(content, new String(repository.open(ids.get(regular)).getBytes(), UTF_8),
                            "the file reads the blob's content"));
        }

        @Test
        @DisplayName("GDR-CORE-16: a put of a blob the repository does not hold is not found, nothing is written")
        void missingBlob(@InMemory Repository repository) {
            var parent = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var putContent = distinctContent();

            var result = writer.write(repository, List.of(parent), metadata(), List.of(
                    put(TestCommits.name(), putContent),
                    new GitTreeEdit.PutBlob(TestCommits.name(), blobId(distinctContent()).name())));

            NotFound.assertNothingWritten(repository, result, "edits: blob not found", putContent);
        }

        @Test
        @DisplayName("GDR-CORE-16: a put by the id of a tree or a commit is not found, nothing is written")
        void objectThatIsNoBlob(@InMemory Repository repository) throws Exception {
            var parent = writeRoot(repository, Map.of(TestCommits.name(), content()));
            var treeId = parse(repository, parent).getTree().name();
            var putContent = distinctContent();

            var byTree = writer.write(repository, List.of(parent), metadata(), List.of(
                    put(TestCommits.name(), putContent), new GitTreeEdit.PutBlob(TestCommits.name(), treeId)));
            var byCommit = writer.write(repository, List.of(parent), metadata(), List.of(
                    put(TestCommits.name(), putContent), new GitTreeEdit.PutBlob(TestCommits.name(), parent)));

            assertAll(
                    () -> NotFound.assertNothingWritten(repository, byTree, "edits: blob not found", putContent),
                    () -> NotFound.assertNothingWritten(repository, byCommit, "edits: blob not found", putContent));
        }

        @Test
        @DisplayName("GDR-CORE-16: a blob id that is no full object id is refused before anything is read")
        void abbreviatedBlobId(@InMemory Repository repository) throws Exception {
            var blob = insertBlob(repository, distinctContent());
            var putContent = distinctContent();

            var result = writer.write(repository, List.of(), metadata(), List.of(
                    put(TestCommits.name(), putContent),
                    new GitTreeEdit.PutBlob(TestCommits.name(), blob.substring(0, 12))));

            NotFound.assertNothingWritten(repository, result, "edits: not a full blob id", putContent);
        }

        @Test
        @DisplayName("GDR-CORE-16: a put of a blob by id is checked as a put: invalid path, duplicate, onto the parent")
        void pathChecksSharedWithPut(@InMemory Repository repository) throws Exception {
            var existing = TestCommits.name();
            var parent = writeRoot(repository, Map.of(existing, content()));
            var blob = insertBlob(repository, distinctContent());
            var path = TestCommits.name();
            var putContent = distinctContent();

            var invalid = writer.write(repository, List.of(parent), metadata(),
                    List.of(put(TestCommits.name(), putContent), new GitTreeEdit.PutBlob("aux.txt", blob)));
            var duplicate = writer.write(repository, List.of(parent), metadata(), List.of(
                    put(path, putContent), new GitTreeEdit.PutBlob(path.toUpperCase(Locale.ROOT), blob)));
            var ontoParent = writer.write(repository, List.of(parent), metadata(), List.of(
                    put(TestCommits.name(), putContent),
                    new GitTreeEdit.PutBlob(existing.toUpperCase(Locale.ROOT), blob)));
            var overlapping = writer.write(repository, List.of(parent), metadata(), List.of(
                    put(path, putContent), new GitTreeEdit.PutBlob(path + "/" + TestCommits.name(), blob)));

            assertAll(
                    () -> NotFound.assertNothingWritten(repository, invalid, "edits: invalid path", putContent),
                    () -> NotFound.assertNothingWritten(repository, duplicate, "edits: duplicate path", putContent),
                    () -> NotFound.assertNothingWritten(repository, ontoParent, "edits: duplicate path", putContent),
                    () -> NotFound.assertNothingWritten(repository, overlapping, "edits: overlapping path",
                            putContent));
        }

        @Test
        @DisplayName("GDR-CORE-16: a put of a blob by id is rendered with its path, id and mode and checks its components")
        void recordContract() {
            var path = TestCommits.name();
            var blob = blobId(content()).name();
            var putBlob = new GitTreeEdit.PutBlob(path, blob);
            String noText = nullValue();
            GitTreeEdit.Mode noMode = nullValue();

            assertAll(
                    () -> assertEquals(GitTreeEdit.Mode.REGULAR_FILE, putBlob.mode(), "a regular file by default"),
                    () -> assertEquals(new GitTreeEdit.PutBlob(path, blob, GitTreeEdit.Mode.REGULAR_FILE), putBlob,
                            "equal by value"),
                    () -> assertTrue(putBlob.toString().contains(blob), "the id is rendered"),
                    () -> assertThrows(NullPointerException.class, () -> new GitTreeEdit.PutBlob(noText, blob)),
                    () -> assertThrows(NullPointerException.class, () -> new GitTreeEdit.PutBlob(path, noText)),
                    () -> assertThrows(NullPointerException.class, () -> new GitTreeEdit.PutBlob(path, blob, noMode)));
        }
    }

    /** Passes {@code null} where the signature forbids it, to exercise the null checks. */
    private static <T> T nullValue() {
        return nonNull(null);
    }

    /** Hands a value past the null-marked signature unchecked, to exercise the null checks. */
    @SuppressWarnings("unchecked")
    private static <T> T nonNull(@Nullable Object value) {
        return (T) value;
    }
}
