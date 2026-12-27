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
package de.cuioss.git.document.directory;

import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * GDR-DIR-3: the view of the tip of one attempt of a person save reuses what the published index parsed
 * by blob id, so it reads and sizes only the entry files that changed, and it reads each by the blob id the listing of
 * the attempt gave, never through {@code tipContent}, which finds every file with a {@code TreeWalk} of its own. The
 * attempt is a hand-written {@link SaveStep.Attempt} over a commit of a {@code git-testing} remote that counts its
 * {@code tipContent} calls; the objects of the clone count the sizes asked and the blobs read.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("TipView: GDR-DIR-3, the person-save step reads only changed entries")
class TipViewTest {

    private static final String AUTHORITY = "https://idp.example";

    @Test
    @DisplayName("GDR-DIR-3: with every entry parsed by the published index, the holder checks read no content and ask no size")
    void shouldReadNothingWhenIndexParsedEveryEntry(@Remote LocalRemote remote) throws Exception {
        var people = People.of(remote.repository());
        var index = value(PersonIndex.read(value(MainTip.read(remote.repository(), PersonIndex.SCOPE)), word(),
                null));

        try (ObjectReader reader = remote.repository().newObjectReader()) {
            var attempt = new CountingAttempt(remote.repository(), people.tip());
            var objects = new CountingObjects(PersonSave.TipObjects.of(reader));
            var view = PersonSave.TipView.of(attempt, index, objects);

            var holder = view.holderOf(people.secondHash());
            var others = view.holdersOtherThan(people.firstHash(), people.first());

            assertAll(
                    () -> assertEquals(Optional.of(people.second()), holder, "the holder is found"),
                    () -> assertEquals(List.of(), others, "no other entry holds the first subject hash"),
                    () -> assertEquals(List.of(), attempt.reads(), "no file is read through tipContent"),
                    () -> assertEquals(List.of(), objects.reads(), "no entry file is read"),
                    () -> assertEquals(0, objects.sizes(), "no size is asked"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: after one entry changes, only that entry is read, by its blob id, and sized")
    void shouldReadOnlyTheChangedEntry(@Remote LocalRemote remote) throws Exception {
        var people = People.of(remote.repository());
        var index = value(PersonIndex.read(value(MainTip.read(remote.repository(), PersonIndex.SCOPE)), word(),
                null));
        var changed = people.withSecondRenamed(remote.repository());

        try (ObjectReader reader = remote.repository().newObjectReader()) {
            var attempt = new CountingAttempt(remote.repository(), changed);
            var objects = new CountingObjects(PersonSave.TipObjects.of(reader));
            var view = PersonSave.TipView.of(attempt, index, objects);

            var holder = view.holderOf(people.secondHash());

            assertAll(
                    () -> assertEquals(Optional.of(people.second()), holder, "the changed entry still holds the hash"),
                    () -> assertEquals(List.of(), attempt.reads(), "no file is read through tipContent"),
                    () -> assertEquals(List.of(attempt.blobId(PersonSave.path(people.second()))), objects.reads(),
                            "only the changed entry file is read, by its blob id"),
                    () -> assertEquals(1, objects.sizes(), "only the changed entry file is sized"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: the entry file an edit reads is read by its blob id, unchanged or not, and holds the tip's content")
    void shouldReadEditedEntryByBlobId(@Remote LocalRemote remote) throws Exception {
        var people = People.of(remote.repository());
        var index = value(PersonIndex.read(value(MainTip.read(remote.repository(), PersonIndex.SCOPE)), word(),
                null));
        String path = PersonSave.path(people.first());

        try (ObjectReader reader = remote.repository().newObjectReader()) {
            var attempt = new CountingAttempt(remote.repository(), people.tip());
            var objects = new CountingObjects(PersonSave.TipObjects.of(reader));
            var view = PersonSave.TipView.of(attempt, index, objects);
            byte[] expected = attempt.content(path).orElseThrow();

            var content = view.content(path);
            var missing = view.content(PersonSave.path(new Pseudonyms().next()));

            assertAll(
                    () -> assertArrayEquals(expected, content.orElseThrow(), "the content is that of the tip"),
                    () -> assertEquals(Optional.empty(), missing, "a file the tip lacks is empty"),
                    () -> assertEquals(List.of(), attempt.reads(), "no file is read through tipContent"),
                    () -> assertEquals(List.of(attempt.blobId(path)), objects.reads(),
                            "the edited entry file is read once, by its blob id"),
                    () -> assertEquals(0, objects.sizes(), "the edited entry file is read without its size asked"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: the answers equal those of a view without an index, which reads every entry")
    void shouldAnswerAsViewWithoutIndex(@Remote LocalRemote remote) throws Exception {
        var people = People.of(remote.repository());
        var index = value(PersonIndex.read(value(MainTip.read(remote.repository(), PersonIndex.SCOPE)), word(),
                null));
        var changed = people.withSecondRenamed(remote.repository());

        try (ObjectReader reader = remote.repository().newObjectReader()) {
            var objects = PersonSave.TipObjects.of(reader);
            var reused = PersonSave.TipView.of(new CountingAttempt(remote.repository(), changed), index, objects);
            var parsed = PersonSave.TipView.of(new CountingAttempt(remote.repository(), changed), null, objects);
            var unindexed = new CountingObjects(objects);
            PersonSave.TipView.of(new CountingAttempt(remote.repository(), changed), null, unindexed)
                    .holdersOtherThan(people.secondHash(), new Pseudonyms().next());

            assertAll(
                    () -> assertEquals(parsed.holderOf(people.firstHash()), reused.holderOf(people.firstHash()),
                            "the holder of the first hash"),
                    () -> assertEquals(parsed.holderOf(people.secondHash()), reused.holderOf(people.secondHash()),
                            "the holder of the second hash"),
                    () -> assertEquals(parsed.holdersOtherThan(people.secondHash(), people.first()),
                            reused.holdersOtherThan(people.secondHash(), people.first()), "the other holders"),
                    () -> assertEquals(parsed.entry(people.second()), reused.entry(people.second()),
                            "the changed entry"),
                    () -> assertEquals(parsed.entry(people.broken()), reused.entry(people.broken()),
                            "the entry the reading leaves out"),
                    () -> assertEquals(parsed.entryFileCount(), reused.entryFileCount(), "the entry files"),
                    () -> assertEquals(3, unindexed.reads().size(),
                            "a view without an index reads every entry file once"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-3: the objects of the clone read a blob of the read limit whole and refuse one byte more")
    void shouldBoundContentAtReadLimit(@Remote LocalRemote remote) throws Exception {
        int limit = PersonSave.TipObjects.READ_LIMIT;
        byte[] atLimit = new byte[limit];
        Arrays.fill(atLimit, (byte) 'a');
        byte[] aboveLimit = new byte[limit + 1];
        Arrays.fill(aboveLimit, (byte) 'b');
        String atLimitId;
        String aboveLimitId;
        try (ObjectInserter inserter = remote.repository().newObjectInserter()) {
            atLimitId = inserter.insert(Constants.OBJ_BLOB, atLimit).name();
            aboveLimitId = inserter.insert(Constants.OBJ_BLOB, aboveLimit).name();
            inserter.flush();
        }

        try (ObjectReader reader = remote.repository().newObjectReader()) {
            var objects = PersonSave.TipObjects.of(reader);

            byte[] read = objects.content(atLimitId);
            var refused = assertThrows(UncheckedIOException.class, () -> objects.content(aboveLimitId),
                    "a blob above the read limit is not read");

            assertAll(
                    () -> assertArrayEquals(atLimit, read, "a blob of the read limit is read whole"),
                    () -> assertEquals("blob larger than " + limit + " bytes", refused.getCause().getMessage(),
                            "the failure names the limit, never the content"));
        }
    }

    @Test
    @DisplayName("GDR-DIR-6: with a directory at the path of erasures.yaml the view of main cannot tell whether a pseudonym was erased")
    void shouldReadDirectoryAtErasuresAsUnreadable(@Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        commitOnMain(remote.repository(), Map.of(PersonIndex.ERASURES + "/a.yaml", "[]\n"));

        var view = PersonSave.TipView.of(value(MainTip.read(remote.repository(), PersonIndex.SCOPE)), null);

        assertEquals(PersonIndex.Erasure.UNREADABLE, view.erasure(pseudonym), "no statement that none is recorded");
    }

    @Test
    @DisplayName("GDR-DIR-18: an entry file the tip of an attempt holds as a symbolic link holds no entry, subject hash or initials, and is neither read nor sized")
    void shouldLeaveOutSymbolicLinkEntry(@Remote LocalRemote remote) throws Exception {
        String linked = new Pseudonyms().next();
        String path = PersonSave.path(linked);
        String subjectHash = value(SubjectHash.of(AUTHORITY, word()));
        var tip = commitOnMain(remote.repository(), Map.of(path, withInitials(subjectHash)), Set.of(path));
        var index = value(PersonIndex.read(value(MainTip.read(remote.repository(), PersonIndex.SCOPE)), word(),
                null));
        String other = new Pseudonyms().next();

        try (ObjectReader reader = remote.repository().newObjectReader()) {
            var attempt = new CountingAttempt(remote.repository(), tip);
            var objects = new CountingObjects(PersonSave.TipObjects.of(reader));
            var view = PersonSave.TipView.of(attempt, index, objects);

            var entry = view.entry(linked);
            var holders = view.holdersOtherThan(subjectHash, other);
            var initials = view.initialsOtherThan(other);

            assertAll(
                    () -> assertEquals(Optional.empty(), entry, "the link holds no entry"),
                    () -> assertEquals(List.of(), holders, "no holder of its subject hash"),
                    () -> assertEquals(Set.of(), initials, "and no initials"),
                    () -> assertEquals(List.of(), objects.reads(), "the blob of the link is not read"),
                    () -> assertEquals(0, objects.sizes(), "nor sized"),
                    () -> assertEquals(1, attempt.modeListings(), "the modes are listed once per attempt"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(GitTreeEdit.Mode.class)
    @DisplayName("GDR-DIR-18: the view of an attempt reads an entry file the tip holds as a regular or an executable file and leaves out a symbolic link, also one the published index parsed")
    void shouldReadEntryFileByItsMode(GitTreeEdit.Mode mode, @Remote LocalRemote remote) throws Exception {
        String pseudonym = new Pseudonyms().next();
        String path = PersonSave.path(pseudonym);
        String subjectHash = value(SubjectHash.of(AUTHORITY, word()));
        var tip = commitOnMain(remote.repository(), Map.of(path, withInitials(subjectHash)));
        var index = value(PersonIndex.read(value(MainTip.read(remote.repository(), PersonIndex.SCOPE)), word(),
                null));
        String other = new Pseudonyms().next();
        boolean read = mode != GitTreeEdit.Mode.SYMLINK;

        try (ObjectReader reader = remote.repository().newObjectReader()) {
            var objects = new CountingObjects(PersonSave.TipObjects.of(reader));
            var view = PersonSave.TipView.of(new CountingAttempt(remote.repository(), tip, Map.of(path, mode)), index,
                    objects);

            var entry = view.entry(pseudonym);
            var holders = view.holdersOtherThan(subjectHash, other).stream()
                    .map(found -> found.member().pseudonym()).toList();
            var initials = view.initialsOtherThan(other);
            int counted = view.entryFileCount();

            assertAll(
                    () -> assertEquals(read, entry.isPresent(), "the entry is read by its mode"),
                    () -> assertEquals(read ? List.of(pseudonym) : List.of(), holders, "the holder of the hash"),
                    () -> assertEquals(read ? Set.of("AB") : Set.of(), initials, "the initials it holds"),
                    () -> assertEquals(read ? 1 : 0, counted,
                            "the file counts against the limit of entry files as the reading counts it"),
                    () -> assertEquals(List.of(), objects.reads(), "the published index answers, nothing is read"),
                    () -> assertEquals(0, objects.sizes(), "nothing is sized"));
        }
    }

    /** The content of a bound entry file holding a subject hash, a generated name and the initials {@code AB}. */
    private static String withInitials(String subjectHash) {
        return "subject-hash: " + subjectHash + "\nconfirmed: 2026-11-18\nname: " + word()
                + "\nmemberships: []\ninitials: AB\nsince: 2026-11-17\n";
    }

    /**
     * Three entry files on {@code main}: two bound entries and one the reading leaves out, and the subject hashes of
     * the bound ones.
     */
    private record People(ObjectId tip, String first, String second, String broken, String firstHash,
    String secondHash) {

        static People of(Repository repository) throws IOException {
            var pseudonyms = new Pseudonyms();
            String first = pseudonyms.next();
            String second = pseudonyms.next();
            String broken = pseudonyms.next();
            String firstHash = value(SubjectHash.of(AUTHORITY, word()));
            String secondHash = value(SubjectHash.of(AUTHORITY, word()));
            var tip = commitOnMain(repository, files(first, second, broken, firstHash, secondHash, word()));
            return new People(tip, first, second, broken, firstHash, secondHash);
        }

        /** A commit on {@code main} in which only the entry file of the second entry changed. */
        ObjectId withSecondRenamed(Repository repository) throws IOException {
            return commitOnMain(repository, files(first, second, broken, firstHash, secondHash, word()));
        }

        private static Map<String, String> files(String first, String second, String broken, String firstHash,
                String secondHash, String secondName) {
            Map<String, String> files = new TreeMap<>();
            files.put(PersonSave.path(first), GitPersonDirectoryTest.bound(firstHash, "First"));
            files.put(PersonSave.path(second), GitPersonDirectoryTest.bound(secondHash, secondName));
            files.put(PersonSave.path(broken), "name: [unclosed\n");
            return files;
        }

    }

    /**
     * The objects of the clone, counting the sizes asked and recording the blob id of every blob read. It stays
     * written by hand: it passes every call to the real objects of the clone and only counts, so a mock would have to
     * answer each method with that same delegation, and the tests assert the count, also a count of zero, rather than
     * a scripted sequence of calls.
     */
    private static final class CountingObjects implements PersonSave.TipObjects {

        private final PersonSave.TipObjects objects;
        private final AtomicInteger sizes = new AtomicInteger();
        private final List<String> reads = new ArrayList<>();

        CountingObjects(PersonSave.TipObjects objects) {
            this.objects = objects;
        }

        @Override
        public long size(String blobId) {
            sizes.incrementAndGet();
            return objects.size(blobId);
        }

        @Override
        public byte[] content(String blobId) {
            reads.add(blobId);
            return objects.content(blobId);
        }

        @Override
        public @Nullable String blobId(String commitId, String path) {
            return objects.blobId(commitId, path);
        }

        @Override
        public GitTreeEdit.@Nullable Mode mode(String commitId, String path) {
            return objects.mode(commitId, path);
        }

        @Override
        public boolean holdsNoFileAt(String commitId, String path) {
            return objects.holdsNoFileAt(commitId, path);
        }

        int sizes() {
            return sizes.get();
        }

        List<String> reads() {
            return List.copyOf(reads);
        }
    }

    /**
     * An attempt without draft edits over a commit: the produced tree is the tip. It records every path whose tip
     * content is read and counts the listings of the tip's modes, which are those the commit holds its files in unless
     * a test gives another mode for a path, so it reads one file as a regular file, an executable file and a symbolic
     * link. It stays written by hand: it answers from the real objects of a commit, which a scripted answer would have
     * to restate file by file.
     */
    private static final class CountingAttempt implements SaveStep.Attempt {

        private final Repository repository;
        private final String tip;
        private final Map<String, String> files = new TreeMap<>();
        private final Map<String, GitTreeEdit.Mode> fileModes = new TreeMap<>();
        private final List<String> reads = new ArrayList<>();
        private final AtomicInteger modeListings = new AtomicInteger();

        CountingAttempt(Repository repository, ObjectId tip) throws IOException {
            this(repository, tip, Map.of());
        }

        CountingAttempt(Repository repository, ObjectId tip, Map<String, GitTreeEdit.Mode> givenModes)
                throws IOException {
            this.repository = repository;
            this.tip = tip.name();
            try (var commits = new RevWalk(repository); var walk = new TreeWalk(repository)) {
                walk.addTree(commits.parseCommit(tip).getTree());
                walk.setRecursive(true);
                while (walk.next()) {
                    files.put(walk.getPathString(), walk.getObjectId(0).name());
                    fileModes.put(walk.getPathString(), mode(walk.getRawMode(0)));
                }
            }
            fileModes.putAll(givenModes);
        }

        /** The mode of a file of the bits of its tree entry. */
        private static GitTreeEdit.Mode mode(int bits) {
            if (FileMode.SYMLINK.equals(bits)) {
                return GitTreeEdit.Mode.SYMLINK;
            }
            return FileMode.EXECUTABLE_FILE.equals(bits) ? GitTreeEdit.Mode.EXECUTABLE_FILE
                    : GitTreeEdit.Mode.REGULAR_FILE;
        }

        @Override
        public String tip() {
            return tip;
        }

        @Override
        public Optional<byte[]> tipContent(String path) {
            reads.add(Objects.requireNonNull(path));
            return read(path);
        }

        @Override
        public Optional<byte[]> content(String path) {
            return read(Objects.requireNonNull(path));
        }

        @Override
        public Optional<GitTreeEdit.Mode> mode(String path) {
            return files.containsKey(Objects.requireNonNull(path)) ? Optional.of(GitTreeEdit.Mode.REGULAR_FILE)
                    : Optional.empty();
        }

        @Override
        public List<String> paths(String directory) {
            return List.copyOf(tipBlobIds(directory).keySet());
        }

        @Override
        public Map<String, String> tipBlobIds(String directory) {
            String prefix = Objects.requireNonNull(directory).isEmpty() ? "" : directory + "/";
            Map<String, String> below = new TreeMap<>();
            files.forEach((path, blobId) -> {
                if (path.startsWith(prefix)) {
                    below.put(path, blobId);
                }
            });
            return below;
        }

        @Override
        public Map<String, String> blobIds(String directory) {
            return tipBlobIds(directory);
        }

        @Override
        public Map<String, GitTreeEdit.Mode> tipModes(String directory) {
            modeListings.incrementAndGet();
            Map<String, GitTreeEdit.Mode> modes = new TreeMap<>();
            tipBlobIds(directory).keySet().forEach(path -> modes.put(path, fileModes.get(path)));
            return modes;
        }

        @Override
        public Map<String, GitTreeEdit.Mode> modes(String directory) {
            return tipModes(directory);
        }

        List<String> reads() {
            return List.copyOf(reads);
        }

        /** How often the modes of the tip were listed. */
        int modeListings() {
            return modeListings.get();
        }

        /** The blob id of a file of the tip. */
        String blobId(String path) {
            return Objects.requireNonNull(files.get(path));
        }

        private Optional<byte[]> read(String path) {
            String blobId = files.get(path);
            if (blobId == null) {
                return Optional.empty();
            }
            try {
                return Optional.of(repository.open(ObjectId.fromString(blobId)).getBytes());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
