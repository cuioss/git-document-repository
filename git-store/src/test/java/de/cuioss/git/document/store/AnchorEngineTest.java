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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TagBuilder;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.notes.Note;
import org.eclipse.jgit.notes.NoteMap;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The anchoring engine through {@link StoreWriter} against a {@code git-testing} local remote (GDR-STORE-15,
 * GDR-STORE-16): without an active provider nothing is anchored; the commit of every version reference is a subject unless
 * {@code anchor.versions} is {@code false}; a checkpoint is due only once {@code anchor.checkpoint-interval} has passed
 * and a listed reference changed, and checkpoint tags and anchor notes never make one due; a failing, refusing or
 * blocking provider leaves every save, finalize and fetch successful; the exception of a throwing provider propagates to
 * the caller of {@link StoreWriter#anchor()}, leaves the subject pending and ends a periodic schedule; and a due check
 * runs after a save, a finalize and a fetch and on the retry schedule of {@link StoreSchedules#anchorPeriodically}.
 * <p>
 * {@link ScriptedAnchorProvider} records every request; {@link ScriptedRepositoryOperations} records every fetch and
 * push. Names, ids, pseudonyms, paths and contents are generated; the reference layout, the configuration keys and the
 * outcomes are the specified vocabulary and kept as literals.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Anchoring engine (GDR-STORE-15, GDR-STORE-16)")
class AnchorEngineTest {

    /** The checkpoint interval of every test. */
    private static final Duration INTERVAL = Duration.ofHours(1);

    /** The retry interval of every test that does not test the schedule: longer than any test runs. */
    private static final Duration NO_RETRY = Duration.ofHours(12);

    /** The deadline of a wait for a due check handed to an executor. */
    private static final Duration WAIT = Duration.ofSeconds(30);

    /** The fixed attestation of every save and finalize. */
    private static final Attestation ATTESTATION = Attestation.empty();

    @TempDir
    Path temp;

    /** The person directory of the writers, which knows the pseudonym of every caller the test creates. */
    private final TestPersonDirectory persons = new TestPersonDirectory();

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    private static DocumentKey document() {
        var collection = value(DocumentCollection.of("c" + word(), Kind.PER_DOCUMENT));
        return value(DocumentKey.of(collection, Ulid.next()));
    }

    private static StoreConfiguration configuration(@Nullable String provider, @Nullable Boolean versions,
            Duration retry) {
        return configuration(provider, versions, retry, null);
    }

    private static StoreConfiguration configuration(@Nullable String provider, @Nullable Boolean versions,
            Duration retry, @Nullable Path allowedSigners) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", Period.ofDays(Generators.integers(1, 90).next()).toString()));
        tree.put("fetch", Map.of("interval", Duration.ofMinutes(Generators.integers(1, 60).next()).toString()));
        Map<String, Object> signing = new LinkedHashMap<>();
        signing.put("key", word());
        if (allowedSigners != null) {
            signing.put("allowed-signers", allowedSigners.toString());
        }
        tree.put("signing", signing);
        Map<String, Object> anchor = new LinkedHashMap<>();
        if (provider != null) {
            anchor.put("provider", provider);
        }
        anchor.put("checkpoint-interval", INTERVAL.toString());
        anchor.put("retry-interval", retry.toString());
        if (versions != null) {
            anchor.put("versions", versions);
        }
        tree.put("anchor", anchor);
        return value(StoreConfiguration.from(tree, RemotePolicy.localOnly()));
    }

    /** A clock that stands still until a test moves it. */
    private static final class MovableClock extends Clock {

        private volatile Instant now;

        MovableClock(Instant start) {
            now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** The writer under test with its doubles. */
    private record Fixture(StoreWriter writer, ScriptedRepositoryOperations operations,
    @Nullable ScriptedAnchorProvider provider, MovableClock clock) implements AutoCloseable {

        ScriptedAnchorProvider anchors() {
            return Objects.requireNonNull(provider, "the fixture has a provider");
        }

        StoreWriter.Anchoring anchor() {
            return value(writer.anchor());
        }

        @Override
        public void close() {
            writer.close();
        }
    }

    private Fixture open(LocalRemote remote, @Nullable ScriptedAnchorProvider provider, @Nullable Boolean versions,
            Duration retry) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var operations = new ScriptedRepositoryOperations();
        var clock = new MovableClock(Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next()));
        var providers = new StoreProviders(TestKeys.ed25519().source(), persons, provider);
        var writer = value(StoreWriter.open(storeRepository, temp.resolve(word() + ".git"), user,
                configuration(provider == null ? null : provider.id(), versions, retry), List.of(), providers,
                operations, clock));
        return new Fixture(writer, operations, provider, clock);
    }

    private Fixture open(LocalRemote remote) {
        return open(remote, new ScriptedAnchorProvider("a" + word()), null, NO_RETRY);
    }

    /** A writer whose configuration names an allowed-signers file and which signs with the key of the source. */
    private Fixture open(LocalRemote remote, ScriptedAnchorProvider provider, Path allowedSigners,
            TestKeys.Source source) {
        var storeRepository = new StoreRepository(word(), remote.uri().toString(), word(), null);
        var user = new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word()));
        var operations = new ScriptedRepositoryOperations();
        var clock = new MovableClock(Instant.ofEpochSecond(Generators.integers(1_000_000_000, 2_000_000_000).next()));
        var writer = value(StoreWriter.open(storeRepository, temp.resolve(word() + ".git"), user,
                configuration(provider.id(), null, NO_RETRY, allowedSigners), List.of(),
                new StoreProviders(source, persons, provider), operations, clock));
        return new Fixture(writer, operations, provider, clock);
    }

    /** Writes a commit holding one generated file onto a reference of a repository, forcing the reference. */
    private static ObjectId commit(Repository repository, String ref, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "");
            commit.setTreeId(inserter.insert(tree));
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
        }
    }

    /** A per-document repository whose working branch forked from {@code main}, ready to finalize and to save. */
    private static DocumentKey forked(Repository remote) throws IOException {
        var key = document();
        var base = Map.of(word(), word());
        var main = BranchHoldTest.commit(remote, StoreReferences.MAIN, null, base);
        BranchHoldTest.commit(remote, StoreReferences.target(key), null,
                BranchHoldTest.files(base, InputFixture.below(key, word()), word()), main);
        return key;
    }

    private SaveResult.Saved save(StoreWriter writer, DocumentKey key) {
        var author = persons.caller(pseudonym());
        value(writer.draft(author, key,
                List.of(InputFixture.put(InputFixture.below(key, word()), word())), word()));
        return assertInstanceOf(SaveResult.Saved.class, writer.save(author, ATTESTATION, key, Map.of(), word()),
                "the save is saved");
    }

    private static Map<String, ObjectId> refs(Repository repository, String prefix) throws IOException {
        Map<String, ObjectId> refs = new LinkedHashMap<>();
        for (Ref ref : repository.getRefDatabase().getRefsByPrefix(prefix)) {
            refs.put(ref.getName(), ref.getObjectId());
        }
        return refs;
    }

    /** The annotated commits of a notes reference with their decoded note. */
    private static Map<ObjectId, String> notes(Repository repository, String notesRef) throws IOException {
        Map<ObjectId, String> notes = new LinkedHashMap<>();
        Ref ref = repository.exactRef(notesRef);
        if (ref == null) {
            return notes;
        }
        try (ObjectReader reader = repository.newObjectReader(); RevWalk walk = new RevWalk(reader)) {
            for (Note note : NoteMap.read(reader, walk.parseCommit(ref.getObjectId()))) {
                notes.put(note.copy(), new String(reader.open(note.getData()).getBytes(), StandardCharsets.US_ASCII));
            }
        }
        return notes;
    }

    private static List<ObjectId> parents(Repository repository, ObjectId id) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit commit = walk.parseCommit(id);
            return List.of(commit.getParents());
        }
    }

    private static ObjectId checkpoint(Repository repository, int number) throws IOException {
        Ref ref = repository.exactRef(StoreReferences.checkpoint(number));
        assertNotNull(ref, () -> "checkpoint " + number + " exists");
        return ref.getObjectId();
    }

    /** An observer of the events of a clone that records every call. */
    private static final class RecordingObserver implements StoreEvents.Observer {

        private final List<List<StoreEvents.Update>> moved = new CopyOnWriteArrayList<>();
        private final AtomicInteger unchanged = new AtomicInteger();

        @Override
        public void moved(List<StoreEvents.Update> updates) {
            moved.add(List.copyOf(updates));
        }

        @Override
        public void unchanged() {
            unchanged.incrementAndGet();
        }

        List<List<StoreEvents.Update>> moved() {
            return List.copyOf(moved);
        }

        int unchangedCalls() {
            return unchanged.get();
        }
    }

    /** Registers a recording observer on the events of the writer's clone. */
    private static RecordingObserver observe(StoreWriter writer) {
        var observer = new RecordingObserver();
        writer.binaries().storeClone().events().register(observer);
        return observer;
    }

    private static ScheduledExecutorService executor() {
        return Executors.newSingleThreadScheduledExecutor();
    }

    /**
     * A single-thread executor that counts the one-shot tasks handed to {@link #execute(Runnable)}; the periodic task
     * of {@link StoreSchedules#anchorPeriodically} goes through {@code scheduleWithFixedDelay} and is not counted.
     */
    private static final class CountingExecutor extends ScheduledThreadPoolExecutor {

        private final AtomicInteger executeCalls = new AtomicInteger();

        CountingExecutor() {
            super(1);
        }

        @Override
        public void execute(Runnable command) {
            executeCalls.incrementAndGet();
            super.execute(command);
        }

        int executeCalls() {
            return executeCalls.get();
        }
    }

    /** The number of captured log records whose message carries a log identifier. */
    private static long records(String identifier) {
        return List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                .filter(logRecord -> String.valueOf(logRecord.getMessage()).contains(identifier)).count();
    }

    private static void stop(ScheduledExecutorService executor) throws InterruptedException {
        executor.shutdownNow();
        assertTrue(executor.awaitTermination(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor ends");
    }

    @Test
    @DisplayName("GDR-STORE-16: a provider closing the writer is refused, the due check completes, a later close closes")
    void providerClosingWriterIsRefused(@Remote LocalRemote remote) throws Exception {
        var key = forked(remote.repository());
        try (var fixture = open(remote)) {
            save(fixture.writer(), key);
            fixture.clock().advance(INTERVAL.plusMinutes(1));
            fixture.anchors().beforeNextObtain(() -> fixture.writer().close());

            var anchoring = fixture.anchor();
            var open = fixture.writer().anchor();
            fixture.writer().close();
            var closed = fixture.writer().anchor();

            assertAll(
                    () -> assertFalse(fixture.anchors().calls().isEmpty(), "the provider was asked for a proof"),
                    () -> assertFalse(anchoring.anchored().isEmpty(), "the due check completes and pushes its note"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            GitStoreLogMessages.WARN.CLOSE_REFUSED.resolveIdentifierString()),
                    () -> assertTrue(open.isOk(), () -> "the writer stays open: " + open.detail()),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, "anchor: the writer is closed"), closed,
                            "a close after the due check closes the writer"));
        }
    }

    @Nested
    @DisplayName("Held branches (GDR-STORE-26)")
    class Held {

        @Test
        @DisplayName("GDR-STORE-26: a version above the commit main is held before is anchored")
        void versionAboveAHeldMainIsAnchored(@Remote LocalRemote remote) throws Exception {
            var keys = BranchHoldTest.Keys.generate();
            var paths = BranchHoldTest.Paths.generate();
            Map<String, String> base = new LinkedHashMap<>();
            base.put(paths.inside(), word());
            base.put(paths.outside(), word());
            var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, keys.unrestricted(), base);
            var file = temp.resolve(word() + ".allowed");
            Files.writeString(file, String.join("\n", keys.lines(paths)) + "\n");

            try (var fixture = open(remote, new ScriptedAnchorProvider("a" + word()), file, keys.writer())) {
                var offending = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, keys.restricted(),
                        BranchHoldTest.files(base, paths.outside(), word()), main);
                var version = FixtureRefs.versionCommit(remote.repository(),
                        StoreReferences.version(document(), 1), fixture.clock().instant());
                value(fixture.writer().fetch());

                var whileHeld = fixture.anchor();

                assertAll(
                        () -> assertEquals(List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, main.name(),
                                offending.name())), fixture.writer().heldBranches(), "main is held"),
                        () -> assertEquals(List.of(version.name()), whileHeld.anchored(),
                                "the version above the held tip is anchored"),
                        () -> assertEquals(List.of(), value(AnchorVerification.verifyAnchors(
                                        fixture.writer().repository(), fixture.anchors())).findings(),
                                "and the clone verifies clean: its proof belongs to a version, its tag is one"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-26: no checkpoint while a branch is held, a version is anchored, the checkpoint follows")
        void noCheckpointWhileHeld(@Remote LocalRemote remote) throws Exception {
            var keys = BranchHoldTest.Keys.generate();
            var paths = BranchHoldTest.Paths.generate();
            Map<String, String> base = new LinkedHashMap<>();
            base.put(paths.inside(), word());
            base.put(paths.outside(), word());
            var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, keys.unrestricted(), base);
            var key = document();
            BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), keys.unrestricted(),
                    BranchHoldTest.files(base, InputFixture.below(key, word()), word()), main);
            var heldBranch = StoreReferences.HEADS + "c" + word();
            var offending = BranchHoldTest.commit(remote.repository(), heldBranch, keys.restricted(),
                    BranchHoldTest.files(base, paths.outside(), word()), main);
            var file = temp.resolve(word() + ".allowed");
            Files.writeString(file, String.join("\n", keys.lines(paths)) + "\n");

            try (var fixture = open(remote, new ScriptedAnchorProvider("a" + word()), file, keys.writer())) {
                var version = value(fixture.writer().finalizeVersion(persons.caller(pseudonym()), ATTESTATION, key));
                var whileHeld = fixture.anchor();
                var checkpointsWhileHeld = refs(remote.repository(), StoreReferences.CHECKPOINTS);
                var held = fixture.writer().heldBranches();
                BranchHoldTest.commit(remote.repository(), heldBranch, keys.unrestricted(), base, offending);
                fixture.clock().advance(INTERVAL.plusMinutes(1));

                var afterRelease = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1);
                assertAll(
                        () -> assertEquals(List.of(new StoreWriter.HeldBranch(heldBranch, main.name(),
                                offending.name())), held, "the branch was held"),
                        () -> assertEquals(List.of(version.commitId()), whileHeld.anchored(),
                                "the version commit is anchored while the branch is held"),
                        () -> assertTrue(checkpointsWhileHeld.isEmpty(), "no checkpoint tag while held"),
                        () -> assertEquals(List.of(), fixture.writer().heldBranches(), "released"),
                        () -> assertEquals(List.of(checkpoint.name()), afterRelease.anchored(),
                                "the checkpoint is created after the release"));
            }
        }
    }

    @Nested
    @DisplayName("Activation (GDR-STORE-15)")
    class Activation {

        @Test
        @DisplayName("GDR-STORE-15: without an active provider nothing is anchored, fetched or pushed")
        void nothingAnchoredWithoutProvider(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());

            try (var fixture = open(remote, null, null, NO_RETRY)) {
                save(fixture.writer(), key);
                int fetches = fixture.operations().fetches().size();
                int pushes = fixture.operations().pushes().size();

                var anchoring = fixture.anchor();

                assertAll(
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(), List.of()), anchoring,
                                "nothing anchored, nothing pending"),
                        () -> assertEquals(fetches, fixture.operations().fetches().size(), "no fetch"),
                        () -> assertEquals(pushes, fixture.operations().pushes().size(), "no push"),
                        () -> assertTrue(refs(remote.repository(), StoreReferences.CHECKPOINTS).isEmpty(),
                                "no checkpoint tag"),
                        () -> assertTrue(refs(remote.repository(), StoreReferences.ANCHOR_NOTES).isEmpty(),
                                "no anchor notes"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: the commit of a version reference is anchored together with the first checkpoint")
        void finalizeCommitsAnchored(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());

            try (var fixture = open(remote)) {
                var version = value(fixture.writer().finalizeVersion(persons.caller(pseudonym()), ATTESTATION, key));
                var finalizeCommit = ObjectId.fromString(version.commitId());

                var anchoring = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1);
                var notesRef = StoreReferences.anchorNotes(fixture.anchors().id());
                var notes = notes(remote.repository(), notesRef);
                assertAll(
                        () -> assertEquals(Set.of(finalizeCommit.name(), checkpoint.name()),
                                Set.copyOf(anchoring.anchored()), "the version commit and the checkpoint"),
                        () -> assertEquals(List.of(), anchoring.pending(), "nothing pending"),
                        () -> assertEquals(Set.of(finalizeCommit, checkpoint), Set.copyOf(fixture.anchors().subjects()),
                                "the provider was asked for both"),
                        () -> assertEquals(2, fixture.anchors().calls().size(), "once each"),
                        () -> assertEquals(Set.of(finalizeCommit, checkpoint), notes.keySet(),
                                "both carry a note on the remote"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: with anchor.versions false the commit of a version reference is no subject")
        void versionsFalseAnchorsCheckpointsOnly(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var provider = new ScriptedAnchorProvider("a" + word());

            try (var fixture = open(remote, provider, false, NO_RETRY)) {
                var version = value(fixture.writer().finalizeVersion(persons.caller(pseudonym()), ATTESTATION, key));

                var anchoring = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1);
                var notes = notes(remote.repository(), StoreReferences.anchorNotes(provider.id()));
                assertAll(
                        () -> assertEquals(List.of(checkpoint.name()), anchoring.anchored(), "the checkpoint only"),
                        () -> assertEquals(List.of(checkpoint), provider.subjects(), "the version commit was not asked for"),
                        () -> assertFalse(notes.containsKey(ObjectId.fromString(version.commitId())),
                                "the version commit carries no note"));
            }
        }
    }

    @Nested
    @DisplayName("Checkpoints due (GDR-STORE-16)")
    class Due {

        @Test
        @DisplayName("GDR-STORE-16: a checkpoint is due only once the interval has passed and a listed reference changed")
        void dueOnlyAfterIntervalAndChange(@Remote LocalRemote remote) throws Exception {
            var main = commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                var first = fixture.anchor();
                var one = checkpoint(remote.repository(), 1);
                commit(remote.repository(), StoreReferences.MAIN, main);

                var changedEarly = fixture.anchor();
                fixture.clock().advance(INTERVAL.minusSeconds(1));
                var changedJustBefore = fixture.anchor();
                var countBefore = refs(remote.repository(), StoreReferences.CHECKPOINTS).size();
                fixture.clock().advance(Duration.ofSeconds(1));
                var changedAtInterval = fixture.anchor();
                var two = checkpoint(remote.repository(), 2);
                fixture.clock().advance(INTERVAL.multipliedBy(3));
                var unchanged = fixture.anchor();

                assertAll(
                        () -> assertEquals(List.of(one.name()), first.anchored(), "the first checkpoint, at once"),
                        () -> assertEquals(List.of(), changedEarly.anchored(), "changed, but within the interval"),
                        () -> assertEquals(List.of(), changedJustBefore.anchored(), "one second before the interval"),
                        () -> assertEquals(1, countBefore, "still one checkpoint"),
                        () -> assertEquals(List.of(two.name()), changedAtInterval.anchored(),
                                "due once the interval has passed"),
                        () -> assertEquals(List.of(one), parents(remote.repository(), two),
                                "the second checkpoint follows the first"),
                        () -> assertEquals(List.of(), unchanged.anchored(), "the interval passed, nothing changed"),
                        () -> assertEquals(2, refs(remote.repository(), StoreReferences.CHECKPOINTS).size(),
                                "two checkpoints"),
                        () -> assertEquals(List.of(one, two), fixture.anchors().subjects(), "each asked for once"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-16: checkpoint tags and anchor notes never make a checkpoint due, another notes reference does")
        void checkpointTagsAndAnchorNotesNeverMakeOneDue(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                fixture.anchor();
                assertEquals(1, notes(remote.repository(), StoreReferences.anchorNotes(fixture.anchors().id())).size(),
                        "the first checkpoint carries its note");
                fixture.clock().advance(INTERVAL.multipliedBy(2));

                var afterOwnReferences = fixture.anchor();
                commit(remote.repository(), "refs/notes/" + word());
                var afterOtherNotes = fixture.anchor();

                assertAll(
                        () -> assertEquals(List.of(), afterOwnReferences.anchored(),
                                "the checkpoint tag and the anchor note made nothing due"),
                        () -> assertEquals(1, afterOtherNotes.anchored().size(), "a listed notes reference did"),
                        () -> assertEquals(2, refs(remote.repository(), StoreReferences.CHECKPOINTS).size(),
                                "two checkpoints"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-16: a newest checkpoint tag that points at no commit makes no checkpoint and ends the due check incomplete")
        void untargetedCheckpointMakesNone(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);
            ObjectId blob;
            try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
                blob = inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8));
                inserter.flush();
            }
            RefUpdate update = remote.repository().updateRef(StoreReferences.checkpoint(1));
            update.setNewObjectId(blob);
            assertEquals(RefUpdate.Result.NEW, update.update(), "the fixture tag is written");

            try (var fixture = open(remote)) {
                var anchoring = fixture.writer().anchor();

                assertAll(
                        () -> assertEquals(StoreOutcome.INCOMPLETE, anchoring.outcome(),
                                "the due check ends incomplete"),
                        () -> assertEquals(Set.of(StoreReferences.checkpoint(1)),
                                refs(remote.repository(), StoreReferences.CHECKPOINTS).keySet(),
                                "no checkpoint 2 was made"),
                        () -> assertEquals(List.of(), fixture.anchors().calls(), "the provider was not asked"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.DEBUG,
                                "The newest checkpoint tag points at no commit; no checkpoint is made"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-16: without any checkpoint tag the first checkpoint is made without a parent")
        void firstCheckpointHasNoParent(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                var anchoring = fixture.anchor();

                var one = checkpoint(remote.repository(), 1);
                assertAll(
                        () -> assertEquals(List.of(one.name()), anchoring.anchored(), "checkpoint 1 is anchored"),
                        () -> assertEquals(List.of(), parents(remote.repository(), one), "it has no parent"));
            }
        }
    }

    @Nested
    @DisplayName("A failing provider (GDR-STORE-15)")
    class Failing {

        @Test
        @DisplayName("GDR-STORE-15: with the provider unavailable a save, a finalize and a fetch succeed; the subjects stay pending")
        void unavailableProviderLeavesOperationsSuccessful(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var executor = executor();
            try (var fixture = open(remote)) {
                fixture.anchors().always(StoreOutcome.UNAVAILABLE);
                var schedule = fixture.writer().schedules().anchorPeriodically(executor);

                var saved = save(fixture.writer(), key);
                var finalized = fixture.writer().finalizeVersion(persons.caller(pseudonym()), ATTESTATION, key);
                var fetched = fixture.writer().fetch();
                assertTrue(fixture.anchors().awaitCalls(1, WAIT), "a due check ran after the operations");
                // no handed-over due check may run once the provider recovers: only the due checks below count
                schedule.cancel();
                executor.shutdown();
                assertTrue(executor.awaitTermination(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor ends");
                var pending = fixture.anchor();
                var notesRef = StoreReferences.anchorNotes(fixture.anchors().id());
                var noteBefore = remote.repository().exactRef(notesRef);
                fixture.anchors().recover();
                var retried = fixture.anchor();

                var finalizeCommit = Objects.requireNonNull(finalized.value(), "the finalize").commitId();
                assertAll(
                        () -> assertFalse(saved.commitId().isEmpty(), "the save is saved"),
                        () -> assertTrue(finalized.isOk(), "the finalize succeeds"),
                        () -> assertTrue(fetched.isOk(), "the fetch succeeds"),
                        () -> assertEquals(List.of(), pending.anchored(), "nothing anchored"),
                        () -> assertTrue(pending.pending().contains(finalizeCommit), "the version commit is pending"),
                        () -> assertNull(noteBefore, "no note on the remote"),
                        () -> assertEquals(Set.copyOf(pending.pending()), Set.copyOf(retried.anchored()),
                                "the next due check anchors every pending subject"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.ANCHORING_PENDING.resolveIdentifierString()));
            } finally {
                stop(executor);
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: a throwing provider propagates, a refusing one leaves the subject pending")
        void throwingProviderPropagatesRefusingLeavesPending(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                fixture.anchors().throwNext().fail(StoreOutcome.REFUSED);
                var writer = fixture.writer();

                var thrown = assertThrows(IllegalStateException.class, writer::anchor,
                        "the exception of the provider reaches the caller of anchor()");
                var notesAfterThrow = remote.repository().exactRef(StoreReferences.anchorNotes(fixture.anchors().id()));
                var refused = fixture.anchor();
                var anchored = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1).name();
                assertAll(
                        () -> assertNotNull(thrown, "the provider's exception"),
                        () -> assertNull(notesAfterThrow, "the throwing due check published no note"),
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(), List.of(checkpoint),
                                        "REFUSED: " + AnchorEngine.NO_REASON), refused,
                                "the subject stayed pending; a refusing provider leaves it pending, with the outcome"),
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(checkpoint), List.of()), anchored,
                                "the third due check, under the released anchoring lock, anchors it"),
                        () -> assertEquals(3, fixture.anchors().calls().size(), "asked three times"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: an Error of the provider propagates unchanged; the next due check anchors")
        void errorOfProviderPropagates(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                var error = new AssertionError(word());
                fixture.anchors().errorNext(error).errorNext(new StackOverflowError());
                var writer = fixture.writer();

                var failed = assertThrows(AssertionError.class, writer::anchor, "the error is not caught");
                var exhausted = assertThrows(StackOverflowError.class, writer::anchor, "neither is a JVM error");
                var anchored = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1).name();
                assertAll(
                        () -> assertEquals(error, failed, "the same error"),
                        () -> assertInstanceOf(VirtualMachineError.class, exhausted, "a JVM error"),
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(checkpoint), List.of()), anchored,
                                "the subject stayed pending and the next due check anchors it"));
            }
        }

        /** An executor that runs every fixed-delay schedule at once and every few milliseconds. */
        private static final class FastExecutor extends ScheduledThreadPoolExecutor {

            private final AtomicReference<@Nullable ScheduledFuture<?>> scheduled = new AtomicReference<>();

            FastExecutor() {
                super(1);
            }

            @Override
            public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, long initial, long between,
                    TimeUnit timeUnit) {
                var future = super.scheduleWithFixedDelay(task, 0, 5, TimeUnit.MILLISECONDS);
                scheduled.set(future);
                return future;
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: a periodic due check whose provider throws ends its schedule")
        void throwingProviderEndsThePeriodicAnchoring(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);
            var executor = new FastExecutor();

            try (var fixture = open(remote)) {
                fixture.anchors().throwNext();

                var schedule = fixture.writer().schedules().anchorPeriodically(executor);
                var future = Objects.requireNonNull(executor.scheduled.get(), "scheduled");
                var failure = assertThrows(ExecutionException.class,
                        () -> future.get(WAIT.toSeconds(), TimeUnit.SECONDS), "the run threw");

                assertAll(
                        () -> assertInstanceOf(IllegalStateException.class, failure.getCause(),
                                "the exception of the provider reached the executor"),
                        () -> assertTrue(schedule.isDone(), "the schedule ended"),
                        () -> assertFalse(future.isCancelled(), "ended by the exception, not cancelled"),
                        () -> assertEquals(1, fixture.anchors().calls().size(), "no further due check ran"));
            } finally {
                stop(executor);
            }
        }

        /**
         * Writes a commit JGit 8.0.0 cannot parse into a repository, a shape of {@link MalformedObjects}, and points a
         * reference at it through an annotated tag: a tree line that is no object id ({@code InvalidObjectIdException}
         * of {@code RevCommit.parseCanonical}), a commit that ends after its tree line
         * ({@code ArrayIndexOutOfBoundsException}), or a parent line naming the id of the tree line, which the walk
         * pooled as a tree ({@code ClassCastException}). A reference update parses its new target, so the malformed
         * commit is reached through a tag object, which the update parses alone.
         */
        private static void malformedBehind(Repository repository, String reference, String shape)
                throws IOException {
            ObjectId tree = ObjectId.zeroId();
            ObjectId malformed;
            if (shape.startsWith("tree id")) {
                malformed = MalformedObjects.invalidTreeIdCommit(repository);
            } else if (shape.startsWith("parent line")) {
                malformed = MalformedObjects.parentIsItsTreeCommit(repository, tree);
            } else {
                malformed = MalformedObjects.endsAfterTreeLineCommit(repository, tree);
            }
            try (ObjectInserter inserter = repository.newObjectInserter()) {
                var annotated = new TagBuilder();
                annotated.setObjectId(malformed, Constants.OBJ_COMMIT);
                annotated.setTag(word());
                annotated.setTagger(new PersonIdent(pseudonym(), ""));
                annotated.setMessage(word());
                var tagObject = inserter.insert(annotated);
                inserter.flush();
                RefUpdate update = repository.updateRef(reference);
                update.setNewObjectId(tagObject);
                assertEquals(RefUpdate.Result.NEW, update.update(), "the fixture reference is written");
            }
        }

        /**
         * A malformed commit in the clone ends phase one of a due check as {@code INCOMPLETE}. JGit's transport does
         * not send such a commit (its upload pack parses every commit it packs, and a clone of a remote that holds one
         * fails as {@code transport failed}), so the commit is placed in the clone itself, behind the local-only
         * reference of a kept checkpoint, which phase one parses ({@code Checkpoints.repair}) as it parses every
         * fetched checkpoint, finalize and notes commit.
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"tree id that is no object id", "commit that ends after its tree line",
                "parent line that names its own tree"})
        @DisplayName("GDR-STORE-15: a malformed commit ends the due check INCOMPLETE; the periodic anchoring goes on")
        void malformedCommitEndsIncomplete(String shape, @Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);
            var executor = new FastExecutor();

            try (var fixture = open(remote)) {
                Repository clone = fixture.writer().binaries().storeClone().repository();
                String kept = StoreReferences.retainedCheckpoints() + 1;
                malformedBehind(clone, kept, shape);

                var incomplete = fixture.writer().anchor();
                int fetches = fixture.operations().fetches().size();
                var schedule = fixture.writer().schedules().anchorPeriodically(executor);
                var future = Objects.requireNonNull(executor.scheduled.get(), "scheduled");
                boolean ranAgain = fixture.operations().awaitFetches(fetches + 2, WAIT);
                boolean runningAfterIncomplete = !future.isDone();
                RefUpdate delete = clone.updateRef(kept);
                delete.setForceUpdate(true);
                assertEquals(RefUpdate.Result.FORCED, delete.delete(), "the fixture reference is deleted");
                boolean anchoredLater = fixture.anchors().awaitCalls(1, WAIT);
                schedule.cancel();

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE, "anchor: CorruptObjectException"),
                                incomplete, "the corrupt commit ends the due check as a result, no exception"),
                        () -> assertTrue(ranAgain, "the periodic anchoring ran further due checks"),
                        () -> assertTrue(runningAfterIncomplete, "no incomplete due check ended the schedule"),
                        () -> assertTrue(anchoredLater,
                                "once the commit is out of reach, a later periodic due check asks the provider"));
            } finally {
                stop(executor);
            }
        }

        /**
         * A notes tree that ends inside an entry ends phase one of a due check as {@code INCOMPLETE}: JGit 8.0.0
         * {@code CanonicalTreeParser} reads past its end ({@code ArrayIndexOutOfBoundsException}), which
         * {@code AnchorNotes.notes} converts into a {@code CorruptObjectException}. JGit's transport walks every tree it
         * packs, so the notes commit is written into the clone itself, and the fetch of the due check is scripted to
         * leave the clone unchanged, as a fetch that found the remote unchanged does.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-15: a truncated notes tree ends the due check INCOMPLETE, no exception")
        void truncatedNotesTreeEndsIncomplete(TreeCut shape, @Remote LocalRemote remote) throws Exception {
            var main = commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                Repository clone = fixture.writer().binaries().storeClone().repository();
                FixtureRefs.truncatedTreeCommit(clone, StoreReferences.anchorNotes(fixture.anchors().id()), main,
                        shape);
                fixture.operations().unchangedFetches(1);

                var incomplete = fixture.writer().anchor();

                assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE, "anchor: CorruptObjectException"), incomplete,
                        "the truncated notes tree ends the due check as a result, no exception");
            }
        }

        /**
         * The notes of the provider hold the most notes a notes tree may hold: 16 fan-out directories over 250 over
         * 250 notes, from three tree objects. The notes commit is written into the clone itself and the fetches are
         * scripted to leave the clone unchanged, as for a truncated notes tree.
         */
        @Test
        @DisplayName("GDR-STORE-17: with the most notes in the notes tree a due check anchors nothing, asks the provider for no proof and says so")
        void notesAtTheirLimit(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                Repository clone = fixture.writer().binaries().storeClone().repository();
                String notesRef = StoreReferences.anchorNotes(fixture.anchors().id());
                ObjectId full = MalformedObjects.commit(clone, MalformedObjects.fanOutTree(clone, 16,
                        MalformedObjects.fanOutTree(clone, 250, MalformedObjects.noteLeafTree(clone, 250,
                                Constants.OBJECT_ID_STRING_LENGTH - 4))), word());
                RefUpdate update = clone.updateRef(notesRef);
                update.setNewObjectId(full);
                update.forceUpdate();
                fixture.operations().unchangedFetches(2);

                var first = fixture.writer().anchor();
                var second = fixture.writer().anchor();

                var refused = StoreResult.of(StoreOutcome.REFUSED,
                        notesRef + ": 1000000 notes, the most of a notes tree, nothing is anchored");
                assertAll(
                        () -> assertEquals(refused, first, "the due check names the limit"),
                        () -> assertEquals(refused, second, "and so does the next one"),
                        () -> assertEquals(List.of(), fixture.anchors().calls(), "no proof was asked for"),
                        () -> assertEquals(Map.of(), refs(clone, StoreReferences.retainedProofs(fixture.anchors().id())),
                                "no proof is kept"),
                        () -> assertEquals(full, clone.exactRef(notesRef).getObjectId(), "the notes are as they were"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-17: a due check at the limit of the notes still drops a kept proof that extends another tip")
        void keptProofOfAnotherTipDroppedAtTheLimit(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                Repository clone = fixture.writer().binaries().storeClone().repository();
                String notesRef = StoreReferences.anchorNotes(fixture.anchors().id());
                String keptPrefix = StoreReferences.retainedProofs(fixture.anchors().id());
                fixture.operations().failPushTo(notesRef, GitOutcome.UNREACHABLE);
                fixture.anchor();
                assertEquals(1, refs(clone, keptPrefix).size(), "the proof whose push failed is kept");
                // another writer filled the notes meanwhile: the kept proof extends a tip that is not the current one
                RefUpdate update = clone.updateRef(notesRef);
                update.setNewObjectId(MalformedObjects.commit(clone, MalformedObjects.fanOutTree(clone, 16,
                        MalformedObjects.fanOutTree(clone, 250, MalformedObjects.noteLeafTree(clone, 250,
                                Constants.OBJECT_ID_STRING_LENGTH - 4))), word()));
                update.forceUpdate();
                fixture.operations().unchangedFetches(1);

                var refused = fixture.writer().anchor();

                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED,
                                notesRef + ": 1000000 notes, the most of a notes tree, nothing is anchored"), refused),
                        () -> assertEquals(Map.of(), refs(clone, keptPrefix), "the proof of the other tip is dropped"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-17: a notes tree above the limit of the notes ends the due check INCOMPLETE, no exception")
        void notesAboveTheirLimit(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                Repository clone = fixture.writer().binaries().storeClone().repository();
                // 17 fan-out directories over 250 over 250 notes: 1,062,500 notes, which the store never writes
                RefUpdate update = clone.updateRef(StoreReferences.anchorNotes(fixture.anchors().id()));
                update.setNewObjectId(MalformedObjects.commit(clone, MalformedObjects.fanOutTree(clone, 17,
                        MalformedObjects.fanOutTree(clone, 250, MalformedObjects.noteLeafTree(clone, 250,
                                Constants.OBJECT_ID_STRING_LENGTH - 4))), word()));
                update.forceUpdate();
                fixture.operations().unchangedFetches(1);

                var incomplete = fixture.writer().anchor();

                assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE, "anchor: TreeTooLargeException"), incomplete,
                        "the notes tree above its limit ends the due check as a result");
            }
        }

        /**
         * A newest checkpoint whose tree ends inside its one entry {@code refs} ends phase one of a due check as
         * {@code INCOMPLETE}: JGit 8.0.0 {@code CanonicalTreeParser} reads past its end
         * ({@code ArrayIndexOutOfBoundsException}), which {@code Checkpoints.refsFileBlob} converts into a
         * {@code CorruptObjectException}. JGit's transport walks every tree it packs, so the checkpoint is written into
         * the clone itself, and the fetch of the due check is scripted to leave the clone unchanged.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(TreeCut.class)
        @DisplayName("GDR-STORE-16: a truncated checkpoint tree ends the due check INCOMPLETE, no exception")
        void truncatedCheckpointTreeEndsIncomplete(TreeCut shape, @Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                Repository clone = fixture.writer().binaries().storeClone().repository();
                FixtureRefs.truncatedTreeCommit(clone, StoreReferences.checkpoint(1), Checkpoints.REFS_FILE,
                        Checkpoints.MESSAGE + 1, shape);
                fixture.operations().unchangedFetches(1);
                // past the interval after the commit time of the checkpoint, so the due check reads its tree
                fixture.clock().advance(Duration.ofDays(36_500));

                var incomplete = fixture.writer().anchor();

                assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE, "anchor: CorruptObjectException"), incomplete,
                        "the truncated checkpoint tree ends the due check as a result, no exception");
            }
        }

        /**
         * A version commit whose committer time lies beyond {@link Instant#MAX} ends phase one of a due check as
         * {@code INCOMPLETE}: JGit 8.0.0 {@code RawParseUtils.parsePersonIdent} hands the seconds to
         * {@code Instant.ofEpochSecond} ({@code DateTimeException}), which {@code RepositoryReader.committer} converts
         * into a {@code CorruptObjectException}. JGit's transport does not read the committer line, so the commit
         * reaches the clone through the fetch.
         */
        @Test
        @DisplayName("GDR-STORE-15: a subject whose committer time lies beyond Instant.MAX ends the due check INCOMPLETE")
        void committerOutOfRangeEndsIncomplete(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);
            FixtureRefs.committerOutOfRangeVersion(remote.repository(), StoreReferences.version(document(), 1));

            try (var fixture = open(remote)) {
                var incomplete = fixture.writer().anchor();

                assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE, "anchor: CorruptObjectException"), incomplete,
                        "the committer time out of range ends the due check as a result, no exception");
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: a proof whose base64 note exceeds the blob bound is refused, never kept or published")
        void oversizedProofIsRefused(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                fixture.anchors().sizedNext(AnchorEngine.PROOF_LIMIT + 1);
                var notesRef = StoreReferences.anchorNotes(fixture.anchors().id());

                var refused = fixture.anchor();
                var noteAfterRefusal = remote.repository().exactRef(notesRef);
                var anchored = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1).name();
                assertAll(
                        () -> assertEquals(ExplicitSave.BLOB_LIMIT,
                                Base64.getEncoder().encode(new byte[AnchorEngine.PROOF_LIMIT]).length,
                                "the largest accepted proof fills the blob bound with its base64 form"),
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(), List.of(checkpoint),
                                        "REFUSED: " + AnchorEngine.PROOF_TOO_LARGE), refused,
                                "the oversized proof leaves the subject pending"),
                        () -> assertNull(noteAfterRefusal, "no note was published"),
                        () -> assertEquals(2, fixture.anchors().calls().size(),
                                "nothing was kept: the next due check asks the provider again"),
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(checkpoint), List.of()), anchored,
                                "the next due check anchors the subject with a proof of a fitting size"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: anchor() of a closed writer without a provider is REFUSED, of an open one empty")
        void closedWriterWithoutProviderRefuses(@Remote LocalRemote remote) {
            var fixture = open(remote, null, null, NO_RETRY);

            var open = fixture.writer().anchor();
            fixture.close();
            var closed = fixture.writer().anchor();

            assertAll(
                    () -> assertEquals(new StoreWriter.Anchoring(List.of(), List.of()), value(open),
                            "an open writer without a provider anchors nothing"),
                    () -> assertEquals(StoreOutcome.REFUSED, closed.outcome(), "a closed writer refuses"),
                    () -> assertEquals(AnchorEngine.CLOSED, closed.detail(), "naming the close"));
        }

        @Test
        @DisplayName("GDR-STORE-15: a provider that blocks delays no save, finalize or fetch")
        void blockingProviderDelaysNothing(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var executor = executor();
            var release = new CountDownLatch(1);
            // the provider waits on the executor thread; what its wait ended with is asserted on the JUnit thread
            var awaited = new AtomicReference<@Nullable Boolean>();
            try (var fixture = open(remote)) {
                fixture.anchors().beforeNextObtain(() -> {
                    try {
                        awaited.set(release.await(WAIT.toSeconds(), TimeUnit.SECONDS));
                    } catch (InterruptedException _) {
                        awaited.set(false);
                        Thread.currentThread().interrupt();
                    }
                });
                var schedule = fixture.writer().schedules().anchorPeriodically(executor);

                var saved = save(fixture.writer(), key);
                assertTrue(fixture.anchors().awaitCalls(1, WAIT), "the due check after the save asks the provider");
                var finalized = fixture.writer().finalizeVersion(persons.caller(pseudonym()), ATTESTATION, key);
                var fetched = fixture.writer().fetch();
                var savedAgain = save(fixture.writer(), key);
                var notesWhileBlocked = remote.repository()
                        .exactRef(StoreReferences.anchorNotes(fixture.anchors().id()));
                int callsWhileBlocked = fixture.anchors().calls().size();
                boolean providerStillWaiting = awaited.get() == null;
                release.countDown();
                // the anchoring lock lets this due check start only once the blocked one ended
                var anchoring = fixture.anchor();
                schedule.cancel();

                assertAll(
                        () -> assertTrue(providerStillWaiting,
                                "the save, version, fetch and second save finished before the provider wait ended"),
                        () -> assertEquals(Boolean.TRUE, awaited.get(),
                                "the provider was released by the test, not by the end of its wait"),
                        () -> assertFalse(saved.commitId().isEmpty(), "the first save is saved"),
                        () -> assertTrue(finalized.isOk(), "the finalize returns while the provider blocks"),
                        () -> assertTrue(fetched.isOk(), "the fetch returns while the provider blocks"),
                        () -> assertFalse(savedAgain.commitId().isEmpty(), "the second save is saved"),
                        () -> assertNull(notesWhileBlocked, "the blocked due check had published nothing"),
                        () -> assertEquals(1, callsWhileBlocked, "the provider was still blocked in its first call"),
                        () -> assertEquals(List.of(), anchoring.pending(), "afterwards nothing is pending"));
            } finally {
                release.countDown();
                stop(executor);
            }
        }
    }

    @Nested
    @DisplayName("Outcomes of a due check (GDR-STORE-15, GDR-STORE-17)")
    class Outcomes {

        @Test
        @DisplayName("GDR-STORE-15: the updates a due check fetched reach the listeners before an exception propagates")
        void fetchedUpdatesEmittedAfterRuntimeException(@Remote LocalRemote remote) throws Exception {
            var repository = remote.repository();
            var main = commit(repository, StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                List<String> received = new CopyOnWriteArrayList<>();
                var observer = observe(fixture.writer());
                try (var _ = fixture.writer().subscribe(StoreReferences.MAIN,
                             (branch, commitId) -> received.add(commitId))) {
                    var moved = commit(repository, StoreReferences.MAIN, main);
                    var thrown = new IllegalStateException(word());
                    fixture.operations().beforeNextPush(() -> {
                        throw thrown;
                    });
                    var writer = fixture.writer();

                    var failure = assertThrows(IllegalStateException.class, writer::anchor,
                            "an unexpected exception of the due check propagates");

                    assertAll(
                            () -> assertEquals(thrown, failure, "the same exception"),
                            () -> assertEquals(List.of(moved.name()), received,
                                    "the commit the due check fetched is delivered all the same"),
                            () -> assertEquals(1, observer.moved().size(), "the observer is told once"),
                            () -> assertTrue(observer.moved().getFirst().stream()
                                            .anyMatch(update -> moved.name().equals(update.newId())),
                                    "of the commit the due check fetched"),
                            () -> assertEquals(0, observer.unchangedCalls(), "not as an operation that moved nothing"),
                            () -> assertEquals(List.of(), fixture.anchors().calls(), "the provider was not asked"));
                }
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: a due check of a closed writer, with or without a provider, reaches no observer")
        void closedDueCheckEmitsNothing(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);
            var withProvider = open(remote);
            var withoutProvider = open(remote, null, null, NO_RETRY);
            var observedWith = observe(withProvider.writer());
            var observedWithout = observe(withoutProvider.writer());
            withProvider.close();
            withoutProvider.close();

            var refusedWith = withProvider.writer().anchor();
            var refusedWithout = withoutProvider.writer().anchor();

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, AnchorEngine.CLOSED), refusedWith,
                            "refused with a provider, naming the close"),
                    () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, AnchorEngine.CLOSED), refusedWithout,
                            "refused without a provider, naming the close"),
                    () -> assertEquals(List.of(), observedWith.moved(), "no moved call with a provider"),
                    () -> assertEquals(0, observedWith.unchangedCalls(), "no unchanged call with a provider"),
                    () -> assertEquals(List.of(), observedWithout.moved(), "no moved call without a provider"),
                    () -> assertEquals(0, observedWithout.unchangedCalls(), "no unchanged call without a provider"),
                    () -> assertEquals(List.of(), withProvider.anchors().calls(), "the provider was not asked"));
        }

        @Test
        @DisplayName("GDR-STORE-15: a due check of an open writer that moved nothing tells the observers once")
        void openDueCheckThatMovedNothingCallsUnchangedOnce(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote, null, null, NO_RETRY)) {
                var observer = observe(fixture.writer());

                var anchoring = fixture.anchor();

                assertAll(
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(), List.of()), anchoring,
                                "nothing anchored without a provider"),
                        () -> assertEquals(List.of(), observer.moved(), "no moved call"),
                        () -> assertEquals(1, observer.unchangedCalls(), "one unchanged call"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: an empty proof is refused like none, and the subject stays pending")
        void emptyProofRefused(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                fixture.anchors().emptyNext();

                var refused = fixture.anchor();
                var notesAfterRefusal = refs(remote.repository(), StoreReferences.ANCHOR_NOTES);
                var anchored = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1).name();
                assertAll(
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(), List.of(checkpoint),
                                        "REFUSED: anchor: provider returned no proof"), refused,
                                "the empty proof leaves the subject pending"),
                        () -> assertTrue(notesAfterRefusal.isEmpty(), "no empty note was published"),
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(checkpoint), List.of()), anchored,
                                "the next due check anchors it"),
                        () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.ANCHORING_PENDING.resolveIdentifierString()));
            }
        }

        @Test
        @DisplayName("GDR-STORE-15: a detail the provider declares reaches the caller and the log, another one neither")
        void declaredDetailIsPassedOn(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                fixture.anchors().fail(StoreOutcome.REFUSED, StoreOutcome.UNAVAILABLE);

                var undeclared = fixture.anchor();
                fixture.anchors().declareDetail();
                var declared = fixture.anchor();

                String passedOn = "UNAVAILABLE: " + ScriptedAnchorProvider.SCRIPTED;
                assertAll(
                        () -> assertEquals("REFUSED: " + AnchorEngine.NO_REASON, undeclared.reason(),
                                "the outcome alone: the detail is not among those the provider declares"),
                        () -> assertEquals(passedOn, declared.reason(), "the declared detail after the outcome"),
                        () -> assertEquals(1, List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                                        .map(logRecord -> String.valueOf(logRecord.getMessage()))
                                        .filter(message -> message.contains(GitStoreLogMessages.WARN.ANCHORING_PENDING
                                                .resolveIdentifierString()) && message.endsWith(passedOn)).count(),
                                "and GIT_STORE-111 names it"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-17: a failed push of a note is logged once, as GIT_STORE-112 only")
        void oneWarnPerFailedPush(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                fixture.operations().failPushTo(StoreReferences.anchorNotes(fixture.anchors().id()),
                        GitOutcome.UNREACHABLE);

                var anchoring = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1).name();
                assertAll(
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(), List.of(checkpoint),
                                        "INCOMPLETE: " + StoreReferences.anchorNotes(fixture.anchors().id())
                                                + ": not pushed (UNREACHABLE)"), anchoring,
                                "the subject stays pending"),
                        () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                                GitStoreLogMessages.WARN.ANCHOR_PUSH_INCOMPLETE.resolveIdentifierString()),
                        () -> assertEquals(List.of(), List.copyOf(TestLoggerFactory.getTestHandler().getRecords()).stream()
                                .map(logRecord -> String.valueOf(logRecord.getMessage()))
                                .filter(message -> message.contains(GitStoreLogMessages.WARN.ANCHORING_PENDING
                                        .resolveIdentifierString()))
                                .toList(), "no second record of the same failure"));
            }
        }

        /**
         * The retry of a kept proof fails before its push: the kept reference cannot be updated, held by a lock file.
         * Without the publication result kept through {@code pushKept}, the detail read as a failed push and the
         * warning {@code GIT_STORE-111} was suppressed, so the failure was logged by nobody.
         */
        @Test
        @DisplayName("GDR-STORE-17: a kept proof whose retry fails before the push is logged as GIT_STORE-111")
        void keptProofFailingBeforePushIsLogged(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                var notesRef = StoreReferences.anchorNotes(fixture.anchors().id());
                fixture.operations().failPushTo(notesRef, GitOutcome.UNREACHABLE);
                fixture.anchor();
                var subject = checkpoint(remote.repository(), 1).name();
                Repository clone = fixture.writer().binaries().storeClone().repository();
                var kept = refs(clone, StoreReferences.ANCHORING).keySet().stream()
                        .filter(name -> name.endsWith(subject)).toList();
                assertEquals(1, kept.size(), "the proof whose push failed is kept");
                Path lock = clone.getDirectory().toPath().resolve(kept.getFirst() + ".lock");
                Files.createFile(lock);
                StoreResult<StoreWriter.Anchoring> retry;
                try {
                    retry = fixture.writer().anchor();
                } finally {
                    Files.deleteIfExists(lock);
                }

                var stillKept = refs(clone, StoreReferences.ANCHORING).keySet();
                assertAll(
                        () -> assertEquals(": a kept proof was not published", AnchorEngine.KEPT_NOT_PUBLISHED),
                        () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE,
                                        notesRef + AnchorEngine.KEPT_NOT_PUBLISHED), retry,
                                "the retry ends incomplete, naming the notes reference"),
                        () -> assertEquals(1, records(
                                GitStoreLogMessages.WARN.ANCHORING_PENDING.resolveIdentifierString()),
                                "the failure before the push is logged once as GIT_STORE-111"),
                        () -> assertEquals(1, records(
                                GitStoreLogMessages.WARN.ANCHOR_PUSH_INCOMPLETE.resolveIdentifierString()),
                                "no GIT_STORE-112 beyond the failed push of the first due check"),
                        () -> assertTrue(stillKept.contains(kept.getFirst()), "the proof stays kept"));
            }
        }

        @Test
        @DisplayName("GDR-STORE-17: a kept proof whose push fails again is logged as GIT_STORE-112 only")
        void keptProofPushFailingAgainIsLoggedOnce(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                var notesRef = StoreReferences.anchorNotes(fixture.anchors().id());
                fixture.operations().failPushTo(notesRef, GitOutcome.UNREACHABLE, GitOutcome.UNREACHABLE);
                fixture.anchor();

                var retry = fixture.writer().anchor();

                assertAll(
                        () -> assertEquals(": a kept proof was not pushed", AnchorEngine.KEPT_NOT_PUSHED),
                        () -> assertEquals(StoreResult.of(StoreOutcome.INCOMPLETE,
                                notesRef + AnchorEngine.KEPT_NOT_PUSHED), retry, "the retry ends incomplete"),
                        () -> assertEquals(2, records(
                                GitStoreLogMessages.WARN.ANCHOR_PUSH_INCOMPLETE.resolveIdentifierString()),
                                "each failed push is logged once, as GIT_STORE-112"),
                        () -> assertEquals(0, records(
                                GitStoreLogMessages.WARN.ANCHORING_PENDING.resolveIdentifierString()),
                                "no GIT_STORE-111 for a failed push"));
            }
        }

        /**
         * Without the refusal at the top of the due check, the nested {@code anchor()} ran a whole due check inside
         * the step and emitted its updates to the observers from a thread that holds the locks of the save.
         */
        @Test
        @DisplayName("GDR-STORE-15: anchor() inside a save step is refused, reaches no observer, the save completes")
        void anchorInsideSaveStepIsRefused(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());

            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                var inStep = new AtomicBoolean();
                var calledInStep = new AtomicInteger();
                writer.binaries().storeClone().events().register(new StoreEvents.Observer() {

                    @Override
                    public void moved(List<StoreEvents.Update> updates) {
                        if (inStep.get()) {
                            calledInStep.incrementAndGet();
                        }
                    }

                    @Override
                    public void unchanged() {
                        if (inStep.get()) {
                            calledInStep.incrementAndGet();
                        }
                    }
                });
                AtomicReference<@Nullable StoreResult<StoreWriter.Anchoring>> nested = new AtomicReference<>();
                var author = persons.caller(pseudonym());
                value(writer.draft(author, key,
                        List.of(new GitTreeEdit.Put(word(), word().getBytes(StandardCharsets.UTF_8))), word()));

                var saved = writer.save(author, ATTESTATION, key, Map.of(), word(), attempt -> {
                    inStep.set(true);
                    try {
                        nested.set(writer.anchor());
                    } finally {
                        inStep.set(false);
                    }
                    return new SaveStep.Edits(List.of());
                });
                int providerCalls = fixture.anchors().calls().size();
                var outside = fixture.anchor();

                assertAll(
                        () -> assertEquals("anchor: refused inside a callback that holds a lock of the clone",
                                AnchorEngine.ANCHOR_IN_CALLBACK),
                        () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, AnchorEngine.ANCHOR_IN_CALLBACK),
                                nested.get(), "the anchor() of the step is refused"),
                        () -> assertInstanceOf(SaveResult.Saved.class, saved, "the save completes"),
                        () -> assertEquals(0, calledInStep.get(), "no observer is called from inside the step"),
                        () -> assertEquals(0, providerCalls, "the refused due check asked the provider nothing"),
                        () -> assertFalse(outside.anchored().isEmpty(),
                                "an anchor() from outside every callback runs its due check"));
            }
        }

        /**
         * Without the refusal, the nested {@code anchor()} re-entered the reentrant anchoring lock and ran a second due
         * check inside the provider call of the first.
         */
        @Test
        @DisplayName("GDR-STORE-15: anchor() inside an anchor provider call is refused, the outer due check anchors")
        void anchorInsideProviderIsRefused(@Remote LocalRemote remote) throws Exception {
            commit(remote.repository(), StoreReferences.MAIN);

            try (var fixture = open(remote)) {
                AtomicReference<@Nullable StoreResult<StoreWriter.Anchoring>> nested = new AtomicReference<>();
                fixture.anchors().beforeNextObtain(() -> nested.set(fixture.writer().anchor()));

                var anchoring = fixture.anchor();

                var checkpoint = checkpoint(remote.repository(), 1).name();
                assertAll(
                        () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, AnchorEngine.ANCHOR_IN_CALLBACK),
                                nested.get(), "the nested anchor() is refused"),
                        () -> assertEquals(new StoreWriter.Anchoring(List.of(checkpoint), List.of()), anchoring,
                                "the outer due check anchors its subject"),
                        () -> assertEquals(1, fixture.anchors().calls().size(), "the provider was asked once"));
            }
        }

        /**
         * The save must hand one due check to the occupied executor before the close: without that count the test
         * would also pass for a save that never submits a due check, which looks the same as a queued due check that
         * correctly does nothing after the close.
         */
        @Test
        @DisplayName("GDR-STORE-15: a closed writer runs no due check, neither asked for nor handed to an executor")
        void noDueCheckAfterClose(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var executor = new CountingExecutor();
            var busy = new CountDownLatch(1);
            var occupied = new CountDownLatch(1);
            try {
                var fixture = open(remote);
                fixture.writer().schedules().anchorPeriodically(executor);
                executor.execute(() -> {
                    occupied.countDown();
                    try {
                        assertTrue(busy.await(WAIT.toSeconds(), TimeUnit.SECONDS), "the test frees the executor");
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                    }
                });
                assertTrue(occupied.await(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor is occupied");
                int beforeSave = executor.executeCalls();
                save(fixture.writer(), key);
                assertEquals(1, executor.executeCalls() - beforeSave,
                        "the save handed one due check to the occupied executor before the close");
                fixture.close();
                busy.countDown();
                executor.shutdown();
                assertTrue(executor.awaitTermination(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor ends");

                var afterClose = fixture.writer().anchor();

                assertAll(
                        () -> assertEquals(List.of(), fixture.anchors().calls(),
                                "the due check handed over before the close did nothing"),
                        () -> assertEquals(StoreResult.of(StoreOutcome.REFUSED, AnchorEngine.CLOSED), afterClose,
                                "a due check asked for after the close is refused"),
                        () -> assertTrue(refs(remote.repository(), StoreReferences.CHECKPOINTS).isEmpty(),
                                "no checkpoint was made"));
            } finally {
                busy.countDown();
                stop(executor);
            }
        }
    }

    @Nested
    @DisplayName("When a due check runs (GDR-STORE-16)")
    class Triggers {

        @Test
        @DisplayName("GDR-STORE-16: a due check runs after the push of a save and a finalize and after a fetch")
        void dueCheckAfterPushAndFetch(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var executor = executor();
            try (var fixture = open(remote)) {
                var provider = fixture.anchors();
                save(fixture.writer(), key);
                assertEquals(0, provider.calls().size(), "without a registered executor no due check is handed over");
                var schedule = fixture.writer().schedules().anchorPeriodically(executor);

                save(fixture.writer(), key);
                assertTrue(provider.awaitCalls(1, WAIT), "a due check after the save");
                fixture.anchor();
                var one = checkpoint(remote.repository(), 1);

                commit(remote.repository(), StoreReferences.MAIN, refs(remote.repository(), StoreReferences.MAIN)
                        .get(StoreReferences.MAIN));
                fixture.clock().advance(INTERVAL);
                value(fixture.writer().fetch());
                assertTrue(provider.awaitCalls(2, WAIT), "a due check after the fetch");
                fixture.anchor();
                var two = checkpoint(remote.repository(), 2);

                var version = value(fixture.writer().finalizeVersion(persons.caller(pseudonym()), ATTESTATION, key));
                assertTrue(provider.awaitCalls(3, WAIT), "a due check after the finalize");
                var last = fixture.anchor();
                schedule.cancel();

                assertAll(
                        () -> assertEquals(List.of(one, two, ObjectId.fromString(version.commitId())),
                                provider.subjects(), "the checkpoints and the version commit, in turn"),
                        () -> assertEquals(List.of(), last.pending(), "nothing pending"));
            } finally {
                stop(executor);
            }
        }

        @Test
        @DisplayName("GDR-STORE-16: a due check runs on the retry schedule, and no longer once it is cancelled")
        void dueCheckOnRetrySchedule(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var provider = new ScriptedAnchorProvider("a" + word());
            var executor = executor();
            try (var fixture = open(remote, provider, null, Duration.ofSeconds(1))) {
                var schedule = fixture.writer().schedules().anchorPeriodically(executor);

                assertTrue(provider.awaitCalls(1, WAIT), "the schedule ran a due check");
                fixture.anchor();
                boolean cancelled = schedule.cancel();
                fixture.clock().advance(INTERVAL.multipliedBy(2));
                save(fixture.writer(), key);
                executor.shutdown();
                assertTrue(executor.awaitTermination(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor ends");

                var subjects = new ArrayList<>(provider.subjects());
                assertAll(
                        () -> assertTrue(cancelled, "the schedule was running"),
                        () -> assertTrue(schedule.isDone(), "the schedule ended"),
                        () -> assertEquals(List.of(checkpoint(remote.repository(), 1)), subjects,
                                "the first checkpoint only: no due check after the cancel"));
            } finally {
                stop(executor);
            }
        }

        @Test
        @DisplayName("GDR-STORE-16: cancelling an earlier schedule again leaves a later one on the same executor in place")
        void earlierScheduleCancelLeavesLaterOne(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var executor = executor();
            try (var fixture = open(remote)) {
                var first = fixture.writer().schedules().anchorPeriodically(executor);
                first.cancel();
                var second = fixture.writer().schedules().anchorPeriodically(executor);
                first.cancel();

                save(fixture.writer(), key);
                boolean ran = fixture.anchors().awaitCalls(1, WAIT);
                second.cancel();

                assertTrue(ran, "the later schedule still hands the due check after the save to its executor");
            } finally {
                stop(executor);
            }
        }

        @Test
        @DisplayName("GDR-STORE-16: a due check handed over and not started when the schedule is cancelled does not run")
        void queuedDueCheckRejectedAfterCancel(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var executor = executor();
            var busy = new CountDownLatch(1);
            var occupied = new CountDownLatch(1);
            try (var fixture = open(remote)) {
                var schedule = fixture.writer().schedules().anchorPeriodically(executor);
                executor.execute(() -> {
                    occupied.countDown();
                    try {
                        assertTrue(busy.await(WAIT.toSeconds(), TimeUnit.SECONDS), "the test frees the executor");
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                    }
                });
                assertTrue(occupied.await(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor is occupied");

                save(fixture.writer(), key);
                schedule.cancel();
                busy.countDown();
                executor.shutdown();
                assertTrue(executor.awaitTermination(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor ends");

                assertEquals(List.of(), fixture.anchors().calls(), "the queued due check did not run");
            } finally {
                busy.countDown();
                stop(executor);
            }
        }

        @Test
        @DisplayName("GDR-STORE-16: a later schedule whose executor refuses it leaves the earlier schedule in effect")
        void refusedScheduleLeavesEarlierOne(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var executor = executor();
            var refusing = executor();
            refusing.shutdown();
            try (var fixture = open(remote)) {
                var writer = fixture.writer();
                var schedules = writer.schedules();
                var first = schedules.anchorPeriodically(executor);

                assertThrows(RejectedExecutionException.class, () -> schedules.anchorPeriodically(refusing),
                        "the refusal of the executor propagates");
                save(writer, key);
                boolean ran = fixture.anchors().awaitCalls(1, WAIT);
                first.cancel();

                assertTrue(ran, "the earlier schedule still hands the due check after the save to its executor");
            } finally {
                stop(executor);
                stop(refusing);
            }
        }

        @Test
        @DisplayName("GDR-STORE-16: a due check its executor discarded holds back no due check of a later schedule")
        void discardedDueCheckHoldsBackNoLaterSchedule(@Remote LocalRemote remote) throws Exception {
            var key = forked(remote.repository());
            var discarding = executor();
            var executor = executor();
            var occupied = new CountDownLatch(1);
            try (var fixture = open(remote)) {
                var first = fixture.writer().schedules().anchorPeriodically(discarding);
                discarding.execute(() -> {
                    occupied.countDown();
                    try {
                        // ends when shutdownNow interrupts it
                        new CountDownLatch(1).await(WAIT.toSeconds(), TimeUnit.SECONDS);
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                    }
                });
                assertTrue(occupied.await(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor is occupied");
                save(fixture.writer(), key);
                first.cancel();
                var discarded = discarding.shutdownNow();
                assertTrue(discarding.awaitTermination(WAIT.toSeconds(), TimeUnit.SECONDS), "the executor ends");
                int callsBefore = fixture.anchors().calls().size();

                var second = fixture.writer().schedules().anchorPeriodically(executor);
                save(fixture.writer(), key);
                boolean ran = fixture.anchors().awaitCalls(1, WAIT);
                second.cancel();

                assertAll(
                        () -> assertFalse(discarded.isEmpty(), "the handed-over due check was discarded unstarted"),
                        () -> assertEquals(0, callsBefore, "the discarded due check never ran"),
                        () -> assertTrue(ran, "the later schedule hands the due check after the save to its executor"));
            } finally {
                stop(discarding);
                stop(executor);
            }
        }
    }
}
