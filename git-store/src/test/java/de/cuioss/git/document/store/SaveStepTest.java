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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.LogRecord;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The per-attempt step of an explicit save against a {@code git-testing} local remote (GDR-STORE-3): the step runs on
 * every attempt and sees the new tip on a re-application, its edits land in the one signed, trailer-carrying save
 * commit (GDR-STORE-12, GDR-STORE-13), its refusal pushes
 * nothing, and a step that throws ends the save after one attempt with the class name only. A draft holding a gitlink
 * is refused before the step runs. With every log record
 * captured down to trace, no path, content or pseudonym reaches a log record or a detail (GDR-NFR-3).
 * {@link ScriptedRepositoryOperations} moves the remote between fetch and push, so the first attempt loses its lease.
 * <p>
 * Names, ids, pseudonyms, paths and contents are generated, long enough to appear nowhere by chance; the details are
 * the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("SaveStep (GDR-STORE-3)")
class SaveStepTest {

    /** The attempts of every test: enough for one lost lease. */
    private static final int ATTEMPTS = 3;

    /** The fixed attestation of every save. */
    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    /** A path segment long enough to appear in no log text by chance. */
    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    /** A content long enough to appear in no log text by chance. */
    private static String content() {
        return Generators.letterStrings(24, 40).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey key() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    private static StoreConfiguration configuration() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", ATTEMPTS));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        tree.put("signing", Map.of("key", word()));
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static @Nullable String text(Optional<byte[]> content) {
        return content.map(found -> new String(found, StandardCharsets.UTF_8)).orElse(null);
    }

    private static List<GitTreeEdit> puts(Map<String, String> files) {
        return files.entrySet().stream()
                .<GitTreeEdit>map(file -> new GitTreeEdit.Put(file.getKey(), bytes(file.getValue())))
                .toList();
    }

    /** Writes a commit holding exactly the files, nested paths included, onto a reference, forcing the reference. */
    private static ObjectId commit(Repository repository, String ref, Map<String, String> files,
            ObjectId... parents) {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, String> file : files.entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, bytes(file.getValue())));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static @Nullable ObjectId tip(Repository repository, String ref) throws IOException {
        Ref found = repository.exactRef(ref);
        return found == null ? null : found.getObjectId();
    }

    private static RevCommit parse(Repository repository, ObjectId id) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit commit = walk.parseCommit(id);
            walk.parseBody(commit);
            return commit;
        }
    }

    /** The files of a commit, path to content. */
    private static Map<String, String> tree(Repository repository, ObjectId id) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, id).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(), new String(repository.open(walk.getObjectId(0)).getBytes(),
                        StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    /** The log records of the save, the class that runs the step. */
    private static List<LogRecord> saveRecords() {
        return TestLoggerFactory.getTestHandler().getRecords().stream()
                .filter(logRecord -> ExplicitSave.class.getName().equals(logRecord.getLoggerName())).toList();
    }

    /** Every text a captured log record carries: message, parameters and the chain of its throwable. */
    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : TestLoggerFactory.getTestHandler().getRecords()) {
            texts.add(String.valueOf(logRecord.getMessage()));
            Object[] parameters = logRecord.getParameters();
            if (parameters != null) {
                for (Object parameter : parameters) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown));
            }
        }
        return texts;
    }

    /** Asserts that no log text and no detail carries one of the secrets. */
    private static void assertNothingLeaks(String detail, List<String> secrets) {
        List<String> texts = new ArrayList<>(logTexts());
        texts.add(detail);
        for (String secret : secrets) {
            assertTrue(texts.stream().noneMatch(text -> text.contains(secret)),
                    () -> "a log record or the detail carries a path, a content or a pseudonym");
        }
    }

    /** The writer under test with its clone, its transport double and its person directory. */
    private record Fixture(StoreWriter writer, Path gitDir, ScriptedRepositoryOperations operations,
    TestPersonDirectory persons) implements AutoCloseable {

        /** The caller the directory of the writer resolves to the author. */
        Caller caller(Author author) {
            return persons.caller(author);
        }

        @Nullable
        ObjectId localTip(String ref) throws IOException {
            try (Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true)
                         .build()) {
                return tip(clone, ref);
            }
        }

        String draft(Author author, DocumentKey key, List<GitTreeEdit> edits) {
            return value(writer.draft(caller(author), key, edits, word()));
        }

        SaveResult save(Author author, DocumentKey key, SaveStep step) {
            return writer.save(caller(author), ATTESTATION, key, Map.of(), word(), step);
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var gitDir = temp.resolve(word() + ".git");
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var operations = new ScriptedRepositoryOperations();
        var now = Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next());
        var persons = new TestPersonDirectory();
        var writer = value(StoreWriter.open(storeRepository, gitDir, user, configuration(), List.of(),
                new StoreProviders(TestKeys.ed25519().source(), persons, null), operations,
                Clock.fixed(now, ZoneOffset.UTC)));
        return new Fixture(writer, gitDir, operations, persons);
    }

    @Test
    @DisplayName("GDR-STORE-3: the step runs on every attempt and sees the new tip on a re-application")
    void runsOnEveryAttemptAndSeesTheNewTip(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        var path = word();
        var start = commit(remote.repository(), target, Map.of(path, content()));
        var concurrent = content();
        var author = Author.of(pseudonym());
        List<String> tips = new ArrayList<>();
        List<String> tipContents = new ArrayList<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word() + "x", content())));
            ObjectId[] moved = new ObjectId[1];
            fixture.operations().beforeNextPush(() -> moved[0] = commit(remote.repository(), target,
                    Map.of(path, concurrent), start));

            var saved = assertInstanceOf(SaveResult.Saved.class, fixture.save(author, key, attempt -> {
                tips.add(attempt.tip());
                tipContents.add(text(attempt.tipContent(path)));
                return new SaveStep.Edits(List.of());
            }));

            assertAll(
                    () -> assertEquals(List.of(start.name(), moved[0].name()), tips,
                            "the step sees the tip of each attempt"),
                    () -> assertEquals(concurrent, tipContents.getLast(), "the re-application reads the new tip"),
                    () -> assertEquals(2, fixture.operations().pushes().size(), "two attempts"),
                    () -> assertEquals(List.of(moved[0]),
                            List.of(parse(remote.repository(), ObjectId.fromString(saved.commitId())).getParents()),
                            "the save commit is on the new tip"));
        }
    }

    /**
     * A gitlink (mode {@code 160000}) a foreign tool wrote into a draft, saved with a step: the gitlink is refused
     * before the blobs of the draft are read, which is before the step would run, so the step is never called. The
     * draft tree is rewritten with {@link TreeFormatter}, whose entries are appended in name order as it requires for
     * flat names (JGit 8.0.0).
     */
    @Test
    @DisplayName("GDR-STORE-3: a draft holding a gitlink saved with a step is MALFORMED; the step never runs")
    void gitlinkWithStepIsMalformed(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var tipId = commit(remote.repository(), target, Map.of(word() + "b", content()));
        var gitlink = word() + "g";
        var author = Author.of(pseudonym());
        var draftRef = value(StoreReferences.draft(author.pseudonym(), key));
        List<String> stepCalls = new ArrayList<>();

        try (var fixture = open(remote)) {
            var drafted = ObjectId.fromString(fixture.draft(author, key, puts(Map.of(word() + "d", content()))));
            ObjectId withGitlink;
            try (Repository clone = new FileRepositoryBuilder().setGitDir(fixture.gitDir().toFile())
                         .setMustExist(true).build(); ObjectInserter inserter = clone.newObjectInserter()) {
                Map<String, FileMode> modes = new TreeMap<>();
                Map<String, ObjectId> ids = new TreeMap<>();
                try (TreeWalk walk = new TreeWalk(clone)) {
                    walk.addTree(parse(clone, drafted).getTree());
                    while (walk.next()) {
                        modes.put(walk.getPathString(), walk.getFileMode(0));
                        ids.put(walk.getPathString(), walk.getObjectId(0));
                    }
                }
                modes.put(gitlink, FileMode.GITLINK);
                // a gitlink names a commit of another repository, which the clone does not hold
                ids.put(gitlink, new ObjectInserter.Formatter().idFor(Constants.OBJ_COMMIT, bytes(content())));
                var tree = new TreeFormatter();
                modes.forEach((name, mode) -> tree.append(name, mode, ids.get(name)));
                var commit = new CommitBuilder();
                var ident = new PersonIdent(pseudonym(), "");
                commit.setTreeId(inserter.insert(tree));
                commit.setParentId(drafted);
                commit.setAuthor(ident);
                commit.setCommitter(ident);
                commit.setMessage(word());
                withGitlink = inserter.insert(commit);
                inserter.flush();
                RefUpdate update = clone.updateRef(draftRef);
                update.setNewObjectId(withGitlink);
                update.setForceUpdate(true);
                update.disableRefLog();
                var written = update.update();
                assertTrue(written == RefUpdate.Result.FAST_FORWARD || written == RefUpdate.Result.FORCED,
                        () -> "the draft holding the gitlink is written: " + written);
            }

            var result = fixture.save(author, key, attempt -> {
                stepCalls.add(attempt.tip());
                return new SaveStep.Edits(List.of());
            });

            var draftTip = withGitlink;
            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED,
                            "draft: a gitlink path cannot be saved"), result, "malformed, naming the class of path"),
                    () -> assertEquals(List.of(), stepCalls, "the step is never called"),
                    () -> assertFalse(String.valueOf(result).contains(gitlink), "the detail names no path"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), "the remote target unchanged"),
                    () -> assertEquals(draftTip, fixture.localTip(draftRef), "the draft is kept"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the step's edits land in the one save commit whose only parent is the tip")
    void editsLandInTheSaveCommit(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var kept = word() + "a";
        var replaced = word() + "b";
        var added = word() + "c";
        var stepped = word() + "d/" + word();
        var keptContent = content();
        var tipId = commit(remote.repository(), target, Map.of(kept, keptContent, replaced, content()));
        var draftAdded = content();
        var stepReplaced = content();
        var stepAdded = content();
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(replaced, content(), added, draftAdded)));

            var saved = assertInstanceOf(SaveResult.Saved.class, fixture.save(author, key,
                    attempt -> new SaveStep.Edits(List.of(new GitTreeEdit.Put(replaced, bytes(stepReplaced)),
                            new GitTreeEdit.Put(stepped, bytes(stepAdded))))));

            var commit = ObjectId.fromString(saved.commitId());
            var written = parse(remote.repository(), commit);
            assertAll(
                    () -> assertEquals(commit, tip(remote.repository(), target), "the remote target moved"),
                    () -> assertEquals(List.of(tipId), List.of(written.getParents()), "the only parent is the tip"),
                    () -> assertTrue(new String(Objects.requireNonNull(written.getRawGpgSignature(),
                            "the commit carrying the step's edits is signed"), StandardCharsets.US_ASCII)
                            .startsWith("-----BEGIN SSH SIGNATURE-----"), "an SSH signature"),
                    () -> assertTrue(written.getFullMessage().contains("\n\nActor: " + author.pseudonym() + "\n"),
                            "the commit carrying the step's edits carries the identity trailers"),
                    () -> assertEquals(Map.of(kept, keptContent, replaced, stepReplaced, added, draftAdded, stepped,
                                    stepAdded), tree(remote.repository(), commit),
                            "the step's edit replaces the draft's edit of the same path, beside the draft's edits"),
                    () -> assertEquals(1, fixture.operations().pushes().size(), "one push of one commit"),
                    () -> assertNull(fixture.localTip(value(StoreReferences.draft(author.pseudonym(), key))),
                            "the draft is deleted"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a step's moves put a file of the tip and of the draft at another path by its blob id, "
            + "with its mode")
    void movesLandByBlobIdWithTheirMode(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var ofTip = word() + "a";
        var ofDraft = word() + "b";
        var executable = word() + "c";
        var kept = word() + "d";
        var movedTip = word() + "e/" + word();
        var movedDraft = word() + "f/" + word();
        var movedExecutable = word() + "g";
        var tipContent = content();
        var keptContent = content();
        var draftContent = content();
        var executableContent = content();
        var tipId = commit(remote.repository(), target, Map.of(ofTip, tipContent, kept, keptContent));
        var before = blobIds(remote.repository(), tipId);
        var author = Author.of(pseudonym());
        Map<String, String> moves = new LinkedHashMap<>();
        moves.put(ofTip, movedTip);
        moves.put(ofDraft, movedDraft);
        moves.put(executable, movedExecutable);

        try (var fixture = open(remote)) {
            fixture.draft(author, key, List.of(new GitTreeEdit.Put(ofDraft, bytes(draftContent)),
                    new GitTreeEdit.Put(executable, bytes(executableContent), GitTreeEdit.Mode.EXECUTABLE_FILE)));

            var saved = assertInstanceOf(SaveResult.Saved.class, fixture.save(author, key,
                    attempt -> new SaveStep.Edits(List.of(), Map.of(), moves)));

            var commit = ObjectId.fromString(saved.commitId());
            assertAll(
                    () -> assertEquals(Map.of(kept, keptContent, movedTip, tipContent, movedDraft, draftContent,
                                    movedExecutable, executableContent), tree(remote.repository(), commit),
                            "every moved file is at its destination and gone at its source"),
                    () -> assertEquals(before.get(ofTip), blobIds(remote.repository(), commit).get(movedTip),
                            "the file of the tip keeps its blob"),
                    () -> assertEquals(FileMode.EXECUTABLE_FILE, modes(remote.repository(), commit).get(movedExecutable),
                            "a moved file keeps its mode"),
                    () -> assertEquals(FileMode.REGULAR_FILE, modes(remote.repository(), commit).get(movedTip),
                            "a regular file stays regular"),
                    () -> assertEquals(1, fixture.operations().pushes().size(), "one push of one commit"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a move of a path that holds no file ends the save as MALFORMED, nothing pushed")
    void moveOfAMissingFileIsMalformed(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var directory = word() + "a";
        var deleted = word() + "b";
        var tipId = commit(remote.repository(), target,
                Map.of(directory + "/" + word(), content(), deleted, content()));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            fixture.draft(author, key, List.of(new GitTreeEdit.Delete(deleted),
                    new GitTreeEdit.Put(word() + "c", bytes(content()))));

            for (String source : List.of(word() + "missing", directory, deleted)) {
                var result = fixture.save(author, key,
                        attempt -> new SaveStep.Edits(List.of(), Map.of(), Map.of(source, word() + "z")));

                var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result, "not saved");
                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, notSaved.outcome(), "refused"),
                        () -> assertEquals(SaveAttempt.MOVE_NO_FILE, notSaved.reason(), "naming the field only"),
                        () -> assertEquals(tipId, tip(remote.repository(), target), "nothing pushed"),
                        () -> assertEquals(0, fixture.operations().pushes().size(), "no push"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a move that shares a path with an edit or another move ends the save as MALFORMED")
    void moveNamingAPathTwiceIsMalformed(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var first = word() + "a";
        var second = word() + "b";
        var free = word() + "c";
        var tipId = commit(remote.repository(), target, Map.of(first, content(), second, content()));
        var author = Author.of(pseudonym());
        Map<String, String> sameDestination = new LinkedHashMap<>();
        sameDestination.put(first, free);
        sameDestination.put(second, free);
        Map<String, String> chained = new LinkedHashMap<>();
        chained.put(first, second);
        chained.put(second, free);
        List<SaveStep.Edits> named = List.of(
                new SaveStep.Edits(List.of(new GitTreeEdit.Put(free, bytes(content()))), Map.of(),
                        Map.of(first, free)),
                new SaveStep.Edits(List.of(new GitTreeEdit.Delete(first)), Map.of(), Map.of(first, free)),
                new SaveStep.Edits(List.of(), Map.of(), sameDestination),
                new SaveStep.Edits(List.of(), Map.of(), chained),
                new SaveStep.Edits(List.of(), Map.of(), Map.of(first, first)));

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word() + "d", content())));

            for (SaveStep.Edits edits : named) {
                var result = fixture.save(author, key, attempt -> edits);

                var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result, "not saved");
                assertAll(
                        () -> assertEquals(StoreOutcome.MALFORMED, notSaved.outcome(), "refused"),
                        () -> assertEquals(SaveAttempt.MOVE_TWICE, notSaved.reason(), "naming the field only"),
                        () -> assertEquals(tipId, tip(remote.repository(), target), "nothing pushed"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the edits of a step refuse a move without a source or a destination")
    void editsRefuseANullMove() {
        Map<String, String> withoutDestination = new HashMap<>();
        withoutDestination.put(word(), null);
        Map<String, String> withoutSource = new HashMap<>();
        withoutSource.put(null, word());
        List<GitTreeEdit> none = List.of();
        Map<String, BinaryRef> noBinaries = Map.of();

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new SaveStep.Edits(none, noBinaries, null),
                        "no moves"),
                () -> assertThrows(NullPointerException.class,
                        () -> new SaveStep.Edits(none, noBinaries, withoutDestination), "no destination"),
                () -> assertThrows(NullPointerException.class,
                        () -> new SaveStep.Edits(none, noBinaries, withoutSource), "no source"),
                () -> assertEquals(Map.of(), new SaveStep.Edits(none, noBinaries).moves(), "no moves by default"),
                () -> assertEquals(Map.of(), new SaveStep.Edits(none).moves(), "no moves by default"));
    }

    @Test
    @DisplayName("GDR-STORE-5: a step put that replaces a directory of the tip is a conflict; nothing is pushed")
    void stepPutReplacingADirectoryConflicts(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        var directory = word() + "d";
        var keep = directory + "/" + word();
        var changed = word() + "x";
        var tipFiles = Map.of(keep, content(), changed, content());
        var tipId = commit(remote.repository(), target, tipFiles);
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            var draft = fixture.draft(author, key, puts(Map.of(changed, content())));

            var result = fixture.save(author, key,
                    attempt -> new SaveStep.Edits(List.of(new GitTreeEdit.Put(directory, bytes(content())))));

            assertAll(
                    () -> assertEquals(new SaveResult.Conflicting(List.of(directory)), result,
                            "the step's path conflicts"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), "the remote is unchanged"),
                    () -> assertEquals(tipFiles, tree(remote.repository(), tipId), "the directory keeps its file"),
                    () -> assertEquals(ObjectId.fromString(draft),
                            fixture.localTip(value(StoreReferences.draft(author.pseudonym(), key))),
                            "the draft is unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-5: a step put that turns a file of the tip into a directory is a conflict")
    void stepPutBelowAFileConflicts(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        var file = word() + "f";
        var changed = word() + "x";
        var below = file + "/" + word();
        var tipId = commit(remote.repository(), target, Map.of(file, content(), changed, content()));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(changed, content())));

            var result = fixture.save(author, key,
                    attempt -> new SaveStep.Edits(List.of(new GitTreeEdit.Put(below, bytes(content())))));

            assertAll(
                    () -> assertEquals(new SaveResult.Conflicting(List.of(below)), result, "the step's path conflicts"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), "the remote is unchanged"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-5: a step edit disjoint from the tip's files, such as a counter, still saves")
    void disjointStepEditSaves(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var directory = word() + "d";
        var keep = directory + "/" + word();
        var counter = directory + "/" + DocumentPaths.COUNTER;
        var changed = word() + "x";
        var keepContent = content();
        var changedContent = content();
        var counterContent = content();
        commit(remote.repository(), target, Map.of(keep, keepContent, changed, content()));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(changed, changedContent)));

            var saved = assertInstanceOf(SaveResult.Saved.class, fixture.save(author, key,
                    attempt -> new SaveStep.Edits(List.of(new GitTreeEdit.Put(counter, bytes(counterContent))))));

            assertEquals(Map.of(keep, keepContent, changed, changedContent, counter, counterContent),
                    tree(remote.repository(), ObjectId.fromString(saved.commitId())),
                    "the counter beside the directory's file and the draft's change");
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the step reads the tip and the tree the draft's changes produce on it")
    void readsTipAndProducedTree(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        var directory = word() + "d";
        var kept = directory + "/" + word() + "a";
        var modified = directory + "/" + word() + "b";
        var deleted = word() + "c";
        var added = directory + "/" + word() + "e";
        var outside = word() + "f";
        var keptContent = content();
        var baseModified = content();
        var draftModified = content();
        var deletedContent = content();
        var addedContent = content();
        var tipId = commit(remote.repository(), target, Map.of(kept, keptContent, modified, baseModified, deleted,
                deletedContent, outside, content()));
        var author = Author.of(pseudonym());
        Map<String, Object> seen = new LinkedHashMap<>();

        try (var fixture = open(remote)) {
            List<GitTreeEdit> draftEdits = new ArrayList<>(puts(Map.of(modified, draftModified, added, addedContent)));
            draftEdits.add(new GitTreeEdit.Delete(deleted));
            fixture.draft(author, key, draftEdits);

            assertInstanceOf(SaveResult.Saved.class, fixture.save(author, key, attempt -> {
                seen.put("tip", attempt.tip());
                seen.put("tip modified", text(attempt.tipContent(modified)));
                seen.put("tip deleted", text(attempt.tipContent(deleted)));
                seen.put("tip added", text(attempt.tipContent(added)));
                seen.put("kept", text(attempt.content(kept)));
                seen.put("modified", text(attempt.content(modified)));
                seen.put("deleted", text(attempt.content(deleted)));
                seen.put("added", text(attempt.content(added)));
                seen.put("directory", attempt.paths(directory));
                seen.put("whole", attempt.paths(""));
                return new SaveStep.Edits(List.of());
            }));

            assertAll(
                    () -> assertEquals(tipId.name(), seen.get("tip"), "the tip"),
                    () -> assertEquals(baseModified, seen.get("tip modified"), "the tip holds the base content"),
                    () -> assertEquals(deletedContent, seen.get("tip deleted"), "the tip holds the deleted file"),
                    () -> assertNull(seen.get("tip added"), "the tip lacks the added file"),
                    () -> assertEquals(keptContent, seen.get("kept"), "an unchanged file of the produced tree"),
                    () -> assertEquals(draftModified, seen.get("modified"), "the draft's content"),
                    () -> assertNull(seen.get("deleted"), "the deleted file is absent from the produced tree"),
                    () -> assertEquals(addedContent, seen.get("added"), "the added file"),
                    () -> assertEquals(List.of(kept, modified, added).stream().sorted().toList(),
                            seen.get("directory"), "the files below the directory"),
                    () -> assertEquals(List.of(kept, modified, added, outside).stream().sorted().toList(),
                            seen.get("whole"), "every file of the produced tree"));
        }
    }

    /** The blob ids of the files of a commit, path to full id, without a gitlink. */
    private static Map<String, String> blobIds(Repository repository, ObjectId id) throws IOException {
        Map<String, String> ids = new TreeMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, id).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                if (!FileMode.GITLINK.equals(walk.getRawMode(0))) {
                    ids.put(walk.getPathString(), walk.getObjectId(0).name());
                }
            }
        }
        return ids;
    }

    /** The entries of a map whose path lies below a directory. */
    private static <V> Map<String, V> below(Map<String, V> ids, String directory) {
        Map<String, V> found = new TreeMap<>();
        ids.forEach((path, id) -> {
            if (path.startsWith(directory + "/")) {
                found.put(path, id);
            }
        });
        return found;
    }

    @Test
    @DisplayName("GDR-STORE-3: the view gives the blob ids of the tip and those the pushed save commit then holds")
    void blobIdsOfTipAndProducedTree(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var directory = word() + "d";
        var kept = directory + "/" + word() + "a";
        var modified = directory + "/" + word() + "b";
        var added = directory + "/" + word() + "e";
        var deleted = word() + "c";
        var outside = word() + "f";
        var tipId = commit(remote.repository(), target, Map.of(kept, content(), modified, content(), deleted,
                content(), outside, content()));
        var author = Author.of(pseudonym());
        Map<String, Object> seen = new LinkedHashMap<>();

        try (var fixture = open(remote)) {
            List<GitTreeEdit> draftEdits = new ArrayList<>();
            draftEdits.add(new GitTreeEdit.Delete(deleted));
            draftEdits.addAll(puts(Map.of(modified, content(), added, content())));
            fixture.draft(author, key, draftEdits);

            var result = fixture.save(author, key, attempt -> {
                seen.put("tip", attempt.tipBlobIds(""));
                seen.put("tip directory", attempt.tipBlobIds(directory));
                seen.put("produced", attempt.blobIds(""));
                seen.put("produced directory", attempt.blobIds(directory));
                seen.put("paths", attempt.paths(""));
                seen.put("directory paths", attempt.paths(directory));
                return new SaveStep.Edits(List.of());
            });

            var saved = assertInstanceOf(SaveResult.Saved.class, result, () -> "saved: " + result);
            var tipIds = blobIds(remote.repository(), tipId);
            var savedIds = blobIds(remote.repository(), ObjectId.fromString(saved.commitId()));
            @SuppressWarnings("unchecked")
            var produced = (Map<String, String>) seen.get("produced");
            @SuppressWarnings("unchecked")
            var producedDirectory = (Map<String, String>) seen.get("produced directory");
            assertAll(
                    () -> assertEquals(tipIds, seen.get("tip"), "the blob ids of the fetched tip's tree"),
                    () -> assertEquals(below(tipIds, directory), seen.get("tip directory"),
                            "the tip's blob ids below the directory"),
                    () -> assertEquals(savedIds, produced, "the ids the pushed save commit's tree holds"),
                    () -> assertEquals(savedIds.get(added), produced.get(added),
                            "a draft put has the id the save commit holds at its path"),
                    () -> assertEquals(below(savedIds, directory), producedDirectory,
                            "the produced blob ids below the directory"),
                    () -> assertFalse(produced.containsKey(deleted), "a deleted path is absent"),
                    () -> assertEquals(seen.get("paths"), List.copyOf(produced.keySet()),
                            "the keys are the paths, in path order"),
                    () -> assertEquals(seen.get("directory paths"), List.copyOf(producedDirectory.keySet()),
                            "the keys below the directory are its paths"),
                    () -> assertTrue(produced.values().stream().allMatch(id -> id.matches("[0-9a-f]{40}")),
                            "full lowercase ids"));
        }
    }

    /**
     * A draft whose second commit puts a file where its first deleted the only file of a directory of the tip: the
     * view of the attempt lists the file in place of the directory. The step refuses, since the in-core writer of
     * {@code git-core} refuses a delete and a put of a parent in one write.
     */
    @Test
    @DisplayName("GDR-STORE-3: a directory a draft put replaced leaves the produced blob ids, its file stays on the tip")
    void blobIdsLeaveAReplacedDirectory(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var replaced = word() + "r";
        var replacedFile = replaced + "/" + word();
        var other = word() + "o";
        var tipId = commit(remote.repository(), target, Map.of(replacedFile, content(), other, content()));
        var putContent = content();
        var author = Author.of(pseudonym());
        Map<String, Object> seen = new LinkedHashMap<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, List.of(new GitTreeEdit.Delete(replacedFile)));
            fixture.draft(author, key, puts(Map.of(replaced, putContent)));

            var result = fixture.save(author, key, attempt -> {
                seen.put("tip", attempt.tipBlobIds(""));
                seen.put("produced", attempt.blobIds(""));
                seen.put("paths", attempt.paths(""));
                return new SaveStep.Refusal();
            });

            var tipIds = blobIds(remote.repository(), tipId);
            var putId = new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, bytes(putContent)).name();
            @SuppressWarnings("unchecked")
            var produced = (Map<String, String>) seen.get("produced");
            assertAll(
                    () -> assertInstanceOf(SaveResult.NotSaved.class, result, () -> "the step refused: " + result),
                    () -> assertEquals(tipIds, seen.get("tip"), "the tip keeps the directory's file"),
                    () -> assertEquals(new TreeMap<>(Map.of(replaced, putId, other, tipIds.get(other))), produced,
                            "the put replaces the directory, the other file keeps the tip's id"),
                    () -> assertEquals(seen.get("paths"), List.copyOf(produced.keySet()), "the keys are the paths"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a gitlink of the tip is listed by neither blob-id map")
    void blobIdsListNoGitlink(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var gitlink = word() + "g";
        var file = word() + "f";
        var tipId = commitWithModes(remote.repository(), target,
                Map.of(gitlink, FileMode.GITLINK, file, FileMode.REGULAR_FILE));
        var fileId = blobIds(remote.repository(), tipId).get(file);
        var put = word() + "p";
        var putContent = content();
        var author = Author.of(pseudonym());
        Map<String, Object> seen = new LinkedHashMap<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(put, putContent)));

            var result = fixture.save(author, key, attempt -> {
                seen.put("tip", attempt.tipBlobIds(""));
                seen.put("produced", attempt.blobIds(""));
                seen.put("paths", attempt.paths(""));
                return new SaveStep.Refusal();
            });

            var putId = new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, bytes(putContent)).name();
            List<String> pathsWithoutGitlink = new ArrayList<>((List<?>) seen.get("paths")).stream()
                    .map(String::valueOf).filter(path -> !gitlink.equals(path)).toList();
            @SuppressWarnings("unchecked")
            var produced = (Map<String, String>) seen.get("produced");
            assertAll(
                    () -> assertInstanceOf(SaveResult.NotSaved.class, result, "the step refused"),
                    () -> assertEquals(Map.of(file, fileId), seen.get("tip"), "the tip without the gitlink"),
                    () -> assertEquals(new TreeMap<>(Map.of(file, fileId, put, putId)), produced,
                            "the produced tree without the gitlink, the put by the id of its content"),
                    () -> assertEquals(pathsWithoutGitlink, List.copyOf(produced.keySet()),
                            "the keys are the paths, the gitlink of the tip excepted"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: without a tip the tip's blob ids are empty")
    void blobIdsWithoutTip(@Remote LocalRemote remote) {
        var key = key();
        var put = word() + "p";
        var putContent = content();
        var absent = word() + "n";
        var author = Author.of(pseudonym());
        Map<String, Object> seen = new LinkedHashMap<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(put, putContent)));

            var result = fixture.save(author, key, attempt -> {
                seen.put("tip commit", String.valueOf(attempt.tip()));
                seen.put("tip", attempt.tipBlobIds(""));
                seen.put("tip directory", attempt.tipBlobIds(absent));
                seen.put("produced", attempt.blobIds(""));
                seen.put("produced directory", attempt.blobIds(absent));
                return new SaveStep.Refusal();
            });

            var putId = new ObjectInserter.Formatter().idFor(Constants.OBJ_BLOB, bytes(putContent)).name();
            assertAll(
                    () -> assertInstanceOf(SaveResult.NotSaved.class, result, "the step refused"),
                    () -> assertEquals("null", seen.get("tip commit"), "the save commit would be a root commit"),
                    () -> assertEquals(Map.of(), seen.get("tip"), "no blob id without a tip"),
                    () -> assertEquals(Map.of(), seen.get("tip directory"), "nor below a directory"),
                    () -> assertEquals(Map.of(put, putId), seen.get("produced"), "only the draft's put"),
                    () -> assertEquals(Map.of(), seen.get("produced directory"),
                            "nothing below a directory without files"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a refusal pushes nothing and leaves draft and branch unchanged, outcome REFUSED")
    void refusalChangesNothing(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        var path = word();
        var baseContent = content();
        var draftContent = content();
        var tipId = commit(remote.repository(), target, Map.of(path, baseContent));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            var draft = fixture.draft(author, key, puts(Map.of(path, draftContent)));

            var result = fixture.save(author, key, attempt -> new SaveStep.Refusal());

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result);
            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.REFUSED, target + ": step: refused"),
                            result, "refused, the detail names the target only"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), "the remote is unchanged"),
                    () -> assertEquals(tipId, fixture.localTip(target), "the local target is the fetched tip"),
                    () -> assertEquals(ObjectId.fromString(draft),
                            fixture.localTip(value(StoreReferences.draft(author.pseudonym(), key))),
                            "the draft is unchanged"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            GitStoreLogMessages.WARN.SAVE_NOT_COMPLETED.resolveIdentifierString()),
                    () -> assertNothingLeaks(notSaved.reason(),
                            List.of(path, baseContent, draftContent, author.pseudonym())));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a refusal carrying MALFORMED ends the save as MALFORMED with the fixed detail")
    void refusalCarriesItsOutcome(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        var path = word();
        var baseContent = content();
        var draftContent = content();
        var tipId = commit(remote.repository(), target, Map.of(path, baseContent));
        var author = Author.of(pseudonym());

        try (var fixture = open(remote)) {
            var draft = fixture.draft(author, key, puts(Map.of(path, draftContent)));

            var result = fixture.save(author, key, attempt -> new SaveStep.Refusal(StoreOutcome.MALFORMED));

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result);
            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(StoreOutcome.MALFORMED, target + ": step: refused"),
                            result, "the carried outcome, the detail names the target only"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), "the remote is unchanged"),
                    () -> assertEquals(ObjectId.fromString(draft),
                            fixture.localTip(value(StoreReferences.draft(author.pseudonym(), key))),
                            "the draft is unchanged"),
                    () -> assertNothingLeaks(notSaved.reason(),
                            List.of(path, baseContent, draftContent, author.pseudonym())));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the default refusal carries REFUSED")
    void defaultRefusalIsRefused() {
        assertEquals(StoreOutcome.REFUSED, new SaveStep.Refusal().outcome());
    }

    @ParameterizedTest
    @EnumSource(value = StoreOutcome.class, names = {"REFUSED", "UNAVAILABLE", "MALFORMED"})
    @DisplayName("GDR-STORE-3: a refusal carries an outcome a save may report")
    void refusalCarriesListedOutcome(StoreOutcome outcome) {
        assertEquals(outcome, new SaveStep.Refusal(outcome).outcome());
    }

    @ParameterizedTest
    @EnumSource(value = StoreOutcome.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"REFUSED", "UNAVAILABLE", "MALFORMED"})
    @DisplayName("GDR-STORE-3: a refusal cannot carry an outcome a save does not report, OK included")
    void refusalRejectsUnlistedOutcome(StoreOutcome outcome) {
        assertThrows(IllegalArgumentException.class, () -> new SaveStep.Refusal(outcome));
    }

    @Test
    @DisplayName("GDR-STORE-3: a refusal requires an outcome")
    void refusalRejectsNull() {
        assertThrows(NullPointerException.class, () -> new SaveStep.Refusal(null));
    }

    /** The modes of the files of a commit, path to mode. */
    private static Map<String, FileMode> modes(Repository repository, ObjectId id) throws IOException {
        Map<String, FileMode> modes = new TreeMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, id).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                modes.put(walk.getPathString(), walk.getFileMode(0));
            }
        }
        return modes;
    }

    @Test
    @DisplayName("GDR-STORE-3: the step sees the mode of an executable file and a symbolic link the draft puts")
    void stepSeesTheDraftModes(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var regular = word();
        commit(remote.repository(), target, Map.of(regular, content()));
        var executable = word() + ".sh";
        var link = word() + "l";
        var script = content();
        var linkTarget = word();
        var author = Author.of(pseudonym());
        Map<String, Optional<GitTreeEdit.Mode>> seen = new TreeMap<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, List.of(
                    new GitTreeEdit.Put(executable, bytes(script), GitTreeEdit.Mode.EXECUTABLE_FILE),
                    new GitTreeEdit.Put(link, bytes(linkTarget), GitTreeEdit.Mode.SYMLINK)));

            var saved = assertInstanceOf(SaveResult.Saved.class, fixture.save(author, key, attempt -> {
                seen.put(executable, attempt.mode(executable));
                seen.put(link, attempt.mode(link));
                seen.put(regular, attempt.mode(regular));
                seen.put(word() + "absent", attempt.mode(word() + "absent"));
                return new SaveStep.Edits(List.of());
            }));

            var commit = ObjectId.fromString(saved.commitId());
            var modes = modes(remote.repository(), commit);
            var files = tree(remote.repository(), commit);
            assertAll(
                    () -> assertEquals(Optional.of(GitTreeEdit.Mode.EXECUTABLE_FILE), seen.get(executable),
                            "the step sees the executable"),
                    () -> assertEquals(Optional.of(GitTreeEdit.Mode.SYMLINK), seen.get(link), "and the link"),
                    () -> assertEquals(Optional.of(GitTreeEdit.Mode.REGULAR_FILE), seen.get(regular),
                            "and the regular file of the tip"),
                    () -> assertEquals(4, seen.size(), "four paths asked"),
                    () -> assertEquals(1, seen.values().stream().filter(Optional::isEmpty).count(), "an absent path has no mode"),
                    () -> assertEquals(FileMode.EXECUTABLE_FILE, modes.get(executable), "saved executable"),
                    () -> assertEquals(FileMode.SYMLINK, modes.get(link), "saved as a link"),
                    () -> assertEquals(script, files.get(executable), "the script content"),
                    () -> assertEquals(linkTarget, files.get(link), "the link target"));
        }
    }

    /** The modes of the files of a commit as the view names them, path to mode, without a gitlink. */
    private static Map<String, GitTreeEdit.Mode> viewModes(Repository repository, ObjectId id) throws IOException {
        Map<String, GitTreeEdit.Mode> modes = new TreeMap<>();
        modes(repository, id).forEach((path, mode) -> {
            if (FileMode.SYMLINK.equals(mode)) {
                modes.put(path, GitTreeEdit.Mode.SYMLINK);
            } else if (FileMode.EXECUTABLE_FILE.equals(mode)) {
                modes.put(path, GitTreeEdit.Mode.EXECUTABLE_FILE);
            } else if (!FileMode.GITLINK.equals(mode)) {
                modes.put(path, GitTreeEdit.Mode.REGULAR_FILE);
            }
        });
        return modes;
    }

    /** Writes a commit of the files, each with its mode, as the new branch {@code target} of a repository. */
    private static ObjectId commitWithModes(Repository repository, String target, Map<String, FileMode> files)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, FileMode> file : new TreeMap<>(files).entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(file.getValue());
                // a gitlink names a commit of another repository, which this repository does not hold
                entry.setObjectId(FileMode.GITLINK.equals(file.getValue())
                        ? new ObjectInserter.Formatter().idFor(Constants.OBJ_COMMIT, bytes(content()))
                        : inserter.insert(Constants.OBJ_BLOB, bytes(content())));
                builder.add(entry);
            }
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(target);
            update.setNewObjectId(id);
            assertEquals(RefUpdate.Result.NEW, update.update(), "the fixture branch is written");
            return id;
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the view gives the modes of the tip and those the pushed save commit then holds")
    void modesOfTipAndProducedTree(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var directory = word() + "d";
        var regular = directory + "/" + word() + "a";
        var link = directory + "/" + word() + "b";
        var executable = directory + "/" + word() + "c";
        var added = directory + "/" + word() + "e";
        var outside = word() + "f";
        var tipId = commitWithModes(remote.repository(), target, Map.of(regular, FileMode.REGULAR_FILE, link,
                FileMode.SYMLINK, executable, FileMode.EXECUTABLE_FILE, outside, FileMode.SYMLINK));
        var author = Author.of(pseudonym());
        Map<String, Object> seen = new LinkedHashMap<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, List.of(new GitTreeEdit.Put(link, bytes(content())),
                    new GitTreeEdit.Put(added, bytes(word()), GitTreeEdit.Mode.SYMLINK),
                    new GitTreeEdit.Delete(executable)));

            var result = fixture.save(author, key, attempt -> {
                seen.put("tip", attempt.tipModes(""));
                seen.put("tip directory", attempt.tipModes(directory));
                seen.put("produced", attempt.modes(""));
                seen.put("produced directory", attempt.modes(directory));
                seen.put("produced ids", attempt.blobIds(""));
                seen.put("link", attempt.mode(link));
                return new SaveStep.Edits(List.of());
            });

            var saved = assertInstanceOf(SaveResult.Saved.class, result, () -> "saved: " + result);
            var tipModes = viewModes(remote.repository(), tipId);
            var savedModes = viewModes(remote.repository(), ObjectId.fromString(saved.commitId()));
            @SuppressWarnings("unchecked")
            var produced = (Map<String, GitTreeEdit.Mode>) seen.get("produced");
            @SuppressWarnings("unchecked")
            var producedIds = (Map<String, String>) seen.get("produced ids");
            assertAll(
                    () -> assertEquals(tipModes, seen.get("tip"), "the modes of the fetched tip's tree"),
                    () -> assertEquals(GitTreeEdit.Mode.SYMLINK, tipModes.get(link), "the tip holds the link"),
                    () -> assertEquals(below(tipModes, directory), seen.get("tip directory"),
                            "the tip's modes below the directory"),
                    () -> assertEquals(savedModes, produced, "the modes the pushed save commit's tree holds"),
                    () -> assertEquals(GitTreeEdit.Mode.REGULAR_FILE, produced.get(link),
                            "a regular put replaces the link"),
                    () -> assertEquals(GitTreeEdit.Mode.SYMLINK, produced.get(added), "a put link is a link"),
                    () -> assertEquals(GitTreeEdit.Mode.SYMLINK, produced.get(outside),
                            "a link the draft left keeps its mode"),
                    () -> assertFalse(produced.containsKey(executable), "a deleted path is absent"),
                    () -> assertEquals(Optional.of(produced.get(link)), seen.get("link"),
                            "the mode equals that of mode(String)"),
                    () -> assertEquals(producedIds.keySet(), produced.keySet(), "the keys are those of the blob ids"),
                    () -> assertEquals(below(savedModes, directory), seen.get("produced directory"),
                            "the produced modes below the directory"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: without a tip the tip's modes are empty")
    void modesWithoutTip(@Remote LocalRemote remote) {
        var key = key();
        var put = word() + "p";
        var author = Author.of(pseudonym());
        Map<String, Object> seen = new LinkedHashMap<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, List.of(new GitTreeEdit.Put(put, bytes(content()),
                    GitTreeEdit.Mode.EXECUTABLE_FILE)));

            var result = fixture.save(author, key, attempt -> {
                seen.put("tip", attempt.tipModes(""));
                seen.put("produced", attempt.modes(""));
                return new SaveStep.Refusal();
            });

            assertAll(
                    () -> assertInstanceOf(SaveResult.NotSaved.class, result, "the step refused"),
                    () -> assertEquals(Map.of(), seen.get("tip"), "no mode without a tip"),
                    () -> assertEquals(Map.of(put, GitTreeEdit.Mode.EXECUTABLE_FILE), seen.get("produced"),
                            "only the draft's put, with its mode"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a step calling expireDrafts gets REFUSED within a deadline instead of a deadlock")
    void stepReenteringExpiryIsRefused(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        commit(remote.repository(), target, Map.of(word(), content()));
        var author = Author.of(pseudonym());
        List<StoreResult<List<String>>> expiries = new ArrayList<>();
        var executor = Executors.newSingleThreadExecutor();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word(), content())));
            var future = executor.submit(() -> fixture.save(author, key, attempt -> {
                expiries.add(fixture.writer().expireDrafts(Instant.now()));
                return new SaveStep.Edits(List.of());
            }));

            var result = future.get(30, TimeUnit.SECONDS);

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, result, "the save itself completes"),
                    () -> assertEquals(List.of(StoreResult.of(StoreOutcome.REFUSED,
                                    "maintenance: re-entered from a callback that holds the shared lock")), expiries,
                            "the re-entered expiry is refused"),
                    () -> assertEquals(RepositoryGuard.REENTERED, expiries.getFirst().detail(), "the guard's detail"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS), "the save ended");
        }
    }

    @Test
    @DisplayName("GDR-STORE-16: a step closing the writer is refused, the writer stays open and closes afterwards")
    void stepClosingWriterIsRefused(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        commit(remote.repository(), target, Map.of(word(), content()));
        var author = Author.of(pseudonym());
        var executor = Executors.newSingleThreadExecutor();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word(), content())));
            var future = executor.submit(() -> fixture.save(author, key, attempt -> {
                fixture.writer().close();
                return new SaveStep.Edits(List.of());
            }));

            var result = future.get(30, TimeUnit.SECONDS);
            fixture.draft(author, key, puts(Map.of(word(), content())));
            var again = fixture.save(author, key, attempt -> new SaveStep.Edits(List.of()));
            var openAnchor = fixture.writer().anchor();
            fixture.writer().close();
            var closedAnchor = fixture.writer().anchor();

            assertAll(
                    () -> assertInstanceOf(SaveResult.Saved.class, result, "the save with the step completes"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            GitStoreLogMessages.WARN.CLOSE_REFUSED.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            RepositoryGuard.CLOSE_IN_CALLBACK),
                    () -> assertInstanceOf(SaveResult.Saved.class, again, "the writer stays usable"),
                    () -> assertTrue(openAnchor.isOk(), "the writer is not closed by the refused close"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, "anchor: the writer is closed"),
                            closedAnchor, "a close after the step closes the writer"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS), "the save ended");
        }
    }

    @Test
    @DisplayName("GDR-STORE-16: a listener runs after every lock is released, so its close closes the writer")
    void listenerClosingWriterCloses(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        commit(remote.repository(), target, Map.of(word(), content()));
        var author = Author.of(pseudonym());
        List<String> delivered = new ArrayList<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word(), content())));
            try (var _ = fixture.writer().subscribe(target, (branch, commitId) -> {
                     delivered.add(commitId);
                     fixture.writer().close();
                 })) {
                var result = fixture.save(author, key, attempt -> new SaveStep.Edits(List.of()));
                var afterwards = fixture.writer().anchor();

                assertAll(
                        () -> assertInstanceOf(SaveResult.Saved.class, result, "the save completes"),
                        () -> assertEquals(1, delivered.size(), "the listener is called with the saved commit"),
                        () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, "anchor: the writer is closed"),
                                afterwards, "the close from the listener closed the writer"));
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: a step throwing an anonymous UncheckedIOException class is named by its full class name")
    void anonymousExceptionIsNamed(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        commit(remote.repository(), target, Map.of(word(), content()));
        var author = Author.of(pseudonym());
        var secret = content();
        UncheckedIOException anonymous = new UncheckedIOException(secret, new IOException(secret)) {
        };

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word(), content())));

            var result = fixture.save(author, key, attempt -> {
                throw anonymous;
            });

            assertAll(
                    () -> assertEquals("", anonymous.getClass().getSimpleName(), "the class has no simple name"),
                    () -> assertEquals(new SaveResult.NotSaved(new StoreResult.PassedOn(GitOutcome.FAILED),
                            target + ": step: " + anonymous.getClass().getName()), result, "named by getName()"),
                    () -> assertNothingLeaks(String.valueOf(result), List.of(secret)));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: an Error of a step propagates unchanged, nothing pushed, the locks released")
    void errorOfStepPropagates(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var tipId = commit(remote.repository(), target, Map.of(word(), content()));
        var author = Author.of(pseudonym());
        var thrown = new AssertionError(content());

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word(), content())));

            var failure = assertThrows(AssertionError.class, () -> fixture.save(author, key, attempt -> {
                throw thrown;
            }), "the error of the step is not caught");
            var tipAfterFailure = tip(remote.repository(), target);
            List<?> pushes = List.copyOf(fixture.operations().pushes());
            var again = fixture.save(author, key, attempt -> new SaveStep.Edits(List.of()));

            assertAll(
                    () -> assertSame(thrown, failure, "the same error"),
                    () -> assertEquals(List.of(), pushes, "nothing is pushed"),
                    () -> assertEquals(tipId, tipAfterFailure, "the remote is unchanged"),
                    () -> assertInstanceOf(SaveResult.Saved.class, again, "a second save of the writer succeeds"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the view reports no mode for a gitlink of the tip, and the executable and link modes")
    void viewReportsNoModeForGitlink(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var gitlink = word();
        var executable = word();
        var link = word();
        try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            var submodule = new DirCacheEntry(gitlink);
            submodule.setFileMode(FileMode.GITLINK);
            // a gitlink names a commit of another repository, which this repository does not hold
            submodule.setObjectId(new ObjectInserter.Formatter().idFor(Constants.OBJ_COMMIT, bytes(content())));
            builder.add(submodule);
            var script = new DirCacheEntry(executable);
            script.setFileMode(FileMode.EXECUTABLE_FILE);
            script.setObjectId(inserter.insert(Constants.OBJ_BLOB, bytes(content())));
            builder.add(script);
            var symlink = new DirCacheEntry(link);
            symlink.setFileMode(FileMode.SYMLINK);
            symlink.setObjectId(inserter.insert(Constants.OBJ_BLOB, bytes(word())));
            builder.add(symlink);
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = remote.repository().updateRef(target);
            update.setNewObjectId(id);
            assertEquals(RefUpdate.Result.NEW, update.update(), "the fixture branch is written");
        }
        var author = Author.of(pseudonym());
        Map<String, Optional<GitTreeEdit.Mode>> modes = new TreeMap<>();

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word(), content())));

            var result = fixture.save(author, key, attempt -> {
                modes.put(gitlink, attempt.mode(gitlink));
                modes.put(executable, attempt.mode(executable));
                modes.put(link, attempt.mode(link));
                return new SaveStep.Refusal();
            });

            assertAll(
                    () -> assertInstanceOf(SaveResult.NotSaved.class, result, "the step refused"),
                    () -> assertEquals(Optional.empty(), modes.get(gitlink), "a gitlink has no file mode"),
                    () -> assertEquals(Optional.of(GitTreeEdit.Mode.EXECUTABLE_FILE), modes.get(executable),
                            "an executable file stays executable"),
                    () -> assertEquals(Optional.of(GitTreeEdit.Mode.SYMLINK), modes.get(link),
                            "a symbolic link stays one"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: an unexpected exception of a step propagates after one attempt, nothing pushed")
    void unexpectedExceptionOfStepPropagates(@Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var tipId = commit(remote.repository(), target, Map.of(word(), content()));
        var author = Author.of(pseudonym());
        var thrown = new IllegalStateException(content());
        int[] calls = new int[1];

        try (var fixture = open(remote)) {
            var draft = fixture.draft(author, key, puts(Map.of(word(), content())));

            var failure = assertThrows(IllegalStateException.class, () -> fixture.save(author, key, attempt -> {
                calls[0]++;
                throw thrown;
            }), "the exception of the step is not caught");
            List<?> pushes = List.copyOf(fixture.operations().pushes());
            var draftAfterFailure = fixture.localTip(value(StoreReferences.draft(author.pseudonym(), key)));

            assertAll(
                    () -> assertSame(thrown, failure, "the same exception"),
                    () -> assertEquals(1, calls[0], "the step ran once"),
                    () -> assertEquals(1, fixture.operations().fetches().size(), "exactly one attempt"),
                    () -> assertEquals(List.of(), pushes, "nothing is pushed"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), "the remote is unchanged"),
                    () -> assertEquals(ObjectId.fromString(draft), draftAfterFailure, "the draft is unchanged"),
                    () -> assertInstanceOf(SaveResult.Saved.class,
                            fixture.save(author, key, attempt -> new SaveStep.Edits(List.of())),
                            "the locks of the save were released: a second save succeeds"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TreeCut.class)
    @DisplayName("GDR-STORE-3: a tree of the tip that ends inside an entry ends a save whose step reads it as FAILED")
    void brokenTreeOfTheTipFailsTheReadOfTheStep(TreeCut shape, @Remote LocalRemote remote) throws Exception {
        var key = key();
        var target = StoreReferences.target(key);
        var directory = word();
        var name = word();
        var path = directory + "/" + name;
        var start = commit(remote.repository(), target, Map.of(word(), content()));
        var author = Author.of(pseudonym());
        List<Consumer<SaveStep.Attempt>> reads = new ArrayList<>(List.of(
                attempt -> attempt.paths(directory),
                attempt -> attempt.tipBlobIds(directory),
                attempt -> attempt.blobIds(directory),
                attempt -> attempt.tipModes(directory),
                attempt -> attempt.modes(directory),
                attempt -> attempt.tipContent(path)));
        // the mode of an entry cut inside its object id still reads; cut inside its name, the entry does not
        if (shape == TreeCut.IN_NAME) {
            reads.add(attempt -> attempt.mode(path));
        }

        try (var fixture = open(remote)) {
            fixture.draft(author, key, puts(Map.of(word() + "x", content())));
            // the fetch of JGit 8.0.0 refuses such a tree itself, so it is written into the clone and not fetched
            try (Repository clone = new FileRepositoryBuilder().setGitDir(fixture.gitDir().toFile()).setMustExist(true)
                         .build()) {
                FixtureRefs.truncatedDirectoryCommit(clone, target, directory, name, shape, start);
                // as a fetch writes it: the hold moves the branch of the clone to its fetched tip (GDR-STORE-26)
                RefUpdate fetched = clone.updateRef(StoreReferences.FETCHED_HEADS
                        + target.substring(StoreReferences.HEADS.length()));
                fetched.setNewObjectId(clone.exactRef(target).getObjectId());
                fetched.setForceUpdate(true);
                fetched.update();
            }
            fixture.operations().unchangedFetches(reads.size());

            for (Consumer<SaveStep.Attempt> read : reads) {
                var result = fixture.save(author, key, attempt -> {
                    read.accept(attempt);
                    return new SaveStep.Edits(List.of());
                });

                var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result);
                assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), notSaved.outcome(), "the read failed");
                assertNothingLeaks(notSaved.reason(), List.of(directory, name));
            }
            assertEquals(List.of(), fixture.operations().pushes(), "nothing was pushed");
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: an UncheckedIOException of a step ends FAILED after one attempt, naming the class only")
    void throwingStepFailsAfterOneAttempt(@Remote LocalRemote remote) {
        var key = key();
        var target = StoreReferences.target(key);
        var path = word();
        var baseContent = content();
        var draftContent = content();
        var tipId = commit(remote.repository(), target, Map.of(path, baseContent));
        var author = Author.of(pseudonym());
        var message = path + " " + draftContent + " " + author.pseudonym();
        int[] calls = new int[1];

        try (var fixture = open(remote)) {
            var draft = fixture.draft(author, key, puts(Map.of(path, draftContent)));

            var result = fixture.save(author, key, attempt -> {
                calls[0]++;
                throw new StepBrokeException(message);
            });

            var notSaved = assertInstanceOf(SaveResult.NotSaved.class, result);
            assertAll(
                    () -> assertEquals(new SaveResult.NotSaved(new StoreResult.PassedOn(GitOutcome.FAILED),
                                    target + ": step: " + StepBrokeException.class.getName()), result,
                            "failed, naming the class only"),
                    () -> assertEquals(1, calls[0], "the step ran once"),
                    () -> assertEquals(1, fixture.operations().fetches().size(), "exactly one attempt"),
                    () -> assertEquals(List.of(), fixture.operations().pushes(), "nothing is pushed"),
                    () -> assertEquals(tipId, tip(remote.repository(), target), "the remote is unchanged"),
                    () -> assertEquals(ObjectId.fromString(draft),
                            fixture.localTip(value(StoreReferences.draft(author.pseudonym(), key))),
                            "the draft is unchanged"),
                    () -> assertFalse(saveRecords().isEmpty(), "the save was logged"),
                    () -> assertTrue(saveRecords().stream().allMatch(logRecord -> logRecord.getThrown() == null),
                            "no log record carries a throwable"),
                    () -> assertNothingLeaks(notSaved.reason(),
                            List.of(path, baseContent, draftContent, author.pseudonym())));
        }
    }

    @Test
    @DisplayName("GDR-STORE-3: the edits of a step are copied and reject a missing edit")
    void editsRejectMissingEdit() {
        List<GitTreeEdit> edits = Arrays.asList(new GitTreeEdit.Delete(word()), null);

        assertThrows(NullPointerException.class, () -> new SaveStep.Edits(edits));
    }

    /**
     * The I/O failure of a step that breaks, whose message carries a path, a content and a pseudonym: the one exception
     * of a step the save turns into a result.
     */
    private static final class StepBrokeException extends UncheckedIOException {

        private static final long serialVersionUID = 1L;

        StepBrokeException(String message) {
            super(message, new IOException(message));
        }
    }
}
