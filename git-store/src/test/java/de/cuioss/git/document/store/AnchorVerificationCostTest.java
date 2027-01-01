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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;


import de.cuioss.git.document.core.GitNotes;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.AnchorVerification.Finding;
import de.cuioss.git.document.store.AnchorVerification.Kind;
import de.cuioss.git.document.store.AnchorVerification.ProvenTime;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.notes.NoteMap;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the anchor verification reads of the notes of a provider (GDR-STORE-17): the trees it reads grow with the
 * number of proofs, and the proofs and findings it reports are those of a full comparison of every notes commit with
 * its first parent.
 * <p>
 * A test that asserts no duration measures the verification of 1,000 and 3,000 proofs; it runs only when the system
 * property {@value #MEASURE} is {@code true}. Ids and proofs are generated.
 */
@EnableGeneratorController
@DisplayName("AnchorVerification: what the verification reads of the notes (GDR-STORE-17)")
class AnchorVerificationCostTest {

    /** The system property that enables the measurement. */
    static final String MEASURE = "gdr.measure.anchors";

    /** The smaller number of proofs of the counting test, above the 256 notes JGit keeps in one tree. */
    private static final int PROOFS = 300;

    private static final String PROVIDER = "recording";

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    private static ObjectId id() {
        return ObjectId.fromString(Generators.strings("0123456789abcdef", 40, 40).next());
    }

    private static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.outcome() + " " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** A handle on a bare repository that counts the trees its readers open. */
    private static final class CountingRepository extends FileRepository {

        private final AtomicLong trees = new AtomicLong();

        CountingRepository(Path gitDir) throws IOException {
            super(gitDir.toFile());
        }

        @Override
        public ObjectReader newObjectReader() {
            return counting(super.newObjectReader());
        }

        private ObjectReader counting(ObjectReader reader) {
            return new ObjectReader.Filter() {

                @Override
                protected ObjectReader delegate() {
                    return reader;
                }

                @Override
                public ObjectReader newReader() {
                    return counting(reader.newReader());
                }

                @Override
                public ObjectLoader open(AnyObjectId id) throws IOException {
                    return open(id, OBJ_ANY);
                }

                @Override
                public ObjectLoader open(AnyObjectId id, int typeHint) throws IOException {
                    ObjectLoader loader = reader.open(id, typeHint);
                    if (loader.getType() == Constants.OBJ_TREE) {
                        trees.incrementAndGet();
                    }
                    return loader;
                }
            };
        }
    }

    /** A provider that accepts every proof, which is the second it was made at, and records what it verified. */
    private static final class Recording implements AnchorProvider {

        private final List<String> verified = new ArrayList<>();

        @Override
        public String id() {
            return PROVIDER;
        }

        @Override
        public StoreResult<byte[]> obtain(String repository, ObjectId subject, Instant commitTime, byte[] previous) {
            return StoreResult.of(StoreOutcome.REFUSED, word());
        }

        @Override
        public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
            verified.add(new String(previous, US_ASCII) + ">" + subject.name() + "=" + new String(proof, US_ASCII));
            return StoreResult.ok(time(proof));
        }

        private static Instant time(byte[] proof) {
            return Instant.ofEpochSecond(Long.parseLong(new String(proof, US_ASCII)));
        }
    }

    /** A notes reference under construction: each tree becomes the next notes commit. */
    private static final class History {

        private final Repository repository;
        private final ObjectInserter inserter;
        private final List<ObjectId> commits = new ArrayList<>();
        private int proofs;

        History(Repository repository, ObjectInserter inserter) {
            this.repository = repository;
            this.inserter = inserter;
        }

        /** A new proof: the next number, as a note holds it. */
        ObjectId proof() throws IOException {
            return inserter.insert(Constants.OBJ_BLOB,
                    Base64.getEncoder().encode(Integer.toString(++proofs).getBytes(US_ASCII)));
        }

        void commit(ObjectId tree) throws IOException {
            inserter.flush();
            commits.add(MalformedObjects.commit(repository, tree, word(),
                    commits.isEmpty() ? new ObjectId[0] : new ObjectId[]{commits.getLast()}));
            MalformedObjects.writeLooseRef(repository, StoreReferences.anchorNotes(PROVIDER), commits.getLast());
        }

        /** The tree JGit writes for the notes. */
        ObjectId tree(Map<ObjectId, ObjectId> notes) throws IOException {
            NoteMap map = NoteMap.newEmptyMap();
            for (var note : notes.entrySet()) {
                map.set(note.getKey(), note.getValue());
            }
            return map.writeTree(inserter);
        }

        /** The same notes in another form: each below one directory of two hex digits. */
        ObjectId fannedOut(SortedMap<ObjectId, ObjectId> notes) throws IOException {
            SortedMap<String, TreeFormatter> directories = new TreeMap<>();
            notes.forEach((subject, note) -> directories
                    .computeIfAbsent(subject.name().substring(0, 2), _ -> new TreeFormatter())
                    .append(subject.name().substring(2), FileMode.REGULAR_FILE, note));
            var root = new TreeFormatter();
            for (var directory : directories.entrySet()) {
                root.append(directory.getKey(), FileMode.TREE, inserter.insert(directory.getValue()));
            }
            return inserter.insert(root);
        }
    }

    /** Creates a bare repository whose notes reference holds one proof per notes commit. */
    private Path proofs(int count) throws IOException {
        var gitDir = temp.resolve(word() + ".git");
        try (FileRepository repository = new FileRepository(gitDir.toFile())) {
            repository.create(true);
            try (ObjectInserter inserter = repository.getObjectDatabase().newPackInserter();
                 ObjectReader reader = inserter.newReader()) {
                List<ObjectId> trees = new ArrayList<>();
                var history = new History(repository, inserter);
                NoteMap map = NoteMap.newEmptyMap();
                for (int proof = 0; proof < count; proof++) {
                    map.set(id(), history.proof());
                    ObjectId tree = map.writeTree(inserter);
                    trees.add(tree);
                    map = NoteMap.readTree(reader, tree);
                }
                inserter.flush();
                for (ObjectId tree : trees) {
                    history.commit(tree);
                }
            }
        }
        return gitDir;
    }

    private record Read(long trees, long nanos) {
    }

    private Read verify(int count) throws IOException {
        try (var repository = new CountingRepository(proofs(count))) {
            long started = System.nanoTime();
            var report = value(AnchorVerification.verifyAnchors(repository, new Recording()));
            long nanos = System.nanoTime() - started;
            assertEquals(count, report.proofs(), "every proof is verified");
            return new Read(repository.trees.get(), nanos);
        }
    }

    @Test
    @DisplayName("GDR-STORE-17: twice the proofs read twice the trees, within the depth of the notes tree, not four times as many")
    void readsGrowWithTheProofs() throws Exception {
        var small = verify(PROOFS);
        var large = verify(2 * PROOFS);

        // JGit splits the one tree into 256 directories once, and each later commit changes the root and one of them
        int split = 256;
        int levels = 2;
        assertAll(
                () -> assertTrue(small.trees() <= split + 2L * levels * PROOFS,
                        () -> small.trees() + " trees for " + PROOFS + " proofs"),
                () -> assertTrue(large.trees() <= split + 2L * levels * 2 * PROOFS,
                        () -> large.trees() + " trees for " + 2 * PROOFS + " proofs"));
    }

    /** The proofs a full comparison of every notes commit with the one before finds, as subject and note, in order. */
    private static List<Map.Entry<ObjectId, ObjectId>> fullComparison(Repository repository, List<ObjectId> commits)
            throws IOException {
        List<Map.Entry<ObjectId, ObjectId>> proofs = new ArrayList<>();
        try (ObjectReader reader = repository.newObjectReader(); RevWalk walk = RepositoryReader.walk(reader)) {
            Map<ObjectId, ObjectId> before = Map.of();
            for (ObjectId commit : commits) {
                Map<ObjectId, ObjectId> after = GitNotes.notes(reader, RepositoryReader.parseCommit(walk, commit));
                for (var note : after.entrySet()) {
                    if (!note.getValue().equals(before.get(note.getKey()))) {
                        proofs.add(Map.entry(note.getKey(), note.getValue()));
                    }
                }
                before = after;
            }
        }
        return proofs;
    }

    private static byte[] content(Repository repository, ObjectId note) throws IOException {
        return Base64.getDecoder().decode(ExplicitSave.readBlob(repository, note));
    }

    @Test
    @DisplayName("GDR-STORE-17: notes added, changed, removed and written again and a rearranged fan-out give the proofs and findings of a full comparison")
    void reportOfAFullComparison() throws Exception {
        var gitDir = temp.resolve(word() + ".git");
        try (FileRepository repository = new FileRepository(gitDir.toFile());
             ObjectInserter inserter = repository.newObjectInserter()) {
            repository.create(true);
            ObjectId checkpoint = checkpoint(repository, inserter);
            var history = new History(repository, inserter);
            SortedMap<ObjectId, ObjectId> notes = new TreeMap<>();
            for (int proof = 0; proof < 280; proof++) {
                notes.put(id(), history.proof());
            }
            notes.put(checkpoint, history.proof());
            List<ObjectId> subjects = List.copyOf(notes.keySet());
            ObjectId changed = subjects.get(3);
            history.commit(history.tree(notes));
            notes.put(id(), history.proof());
            history.commit(history.tree(notes));
            notes.put(changed, history.proof());
            history.commit(history.tree(notes));
            ObjectId removed = subjects.get(5).equals(checkpoint) ? subjects.get(6) : subjects.get(5);
            ObjectId note = notes.remove(removed);
            history.commit(history.tree(notes));
            notes.put(removed, note);
            history.commit(history.tree(notes));
            history.commit(history.fannedOut(notes));
            notes.put(id(), history.proof());
            notes.remove(checkpoint);
            history.commit(history.fannedOut(notes));
            history.commit(history.tree(notes));
            var proofs = fullComparison(repository, history.commits);
            var provider = new Recording();

            var report = value(AnchorVerification.verifyAnchors(repository, provider));

            assertEquals(281 + 4, proofs.size(), "the first commit, two added, one changed, one written again");
            List<String> verified = new ArrayList<>();
            List<ProvenTime> times = new ArrayList<>();
            SortedMap<ObjectId, List<Instant>> bySubject = new TreeMap<>();
            @Nullable String previous = null;
            for (var proof : proofs) {
                byte[] content = content(repository, proof.getValue());
                String text = new String(content, US_ASCII);
                verified.add((previous == null ? "" : previous) + ">" + proof.getKey().name() + "=" + text);
                previous = text;
                times.add(new ProvenTime(proof.getKey().name(), Recording.time(content)));
                bySubject.computeIfAbsent(proof.getKey(), _ -> new ArrayList<>()).add(Recording.time(content));
            }
            List<Finding> findings = new ArrayList<>();
            bySubject.forEach((subject, proven) -> {
                if (proven.size() > 1) {
                    findings.add(new Finding(Kind.PROVEN_AGAIN, subject.name(), null, null, proven));
                }
            });
            assertEquals(Set.of(changed.name(), removed.name()),
                    Set.copyOf(findings.stream().map(Finding::subject).toList()), "the two proven twice");
            findings.add(new Finding(Kind.NO_PROOF, checkpoint.name(), null, null));
            Set<ObjectId> unknown = new TreeSet<>(bySubject.keySet());
            unknown.remove(checkpoint);
            unknown.forEach(subject -> findings
                    .add(new Finding(Kind.PROOF_WITHOUT_SUBJECT, subject.name(), null, null)));
            assertAll(
                    () -> assertEquals(verified, provider.verified, "the proofs, their order and their predecessors"),
                    () -> assertEquals(times, report.times(), "the times"),
                    () -> assertEquals(findings, report.findings(), "the findings"));
        }
    }

    /** Writes the first checkpoint, which lists nothing, with its tag. */
    private static ObjectId checkpoint(Repository repository, ObjectInserter inserter) throws IOException {
        var tree = new TreeFormatter();
        tree.append(Checkpoints.REFS_FILE, FileMode.REGULAR_FILE,
                inserter.insert(Constants.OBJ_BLOB, new byte[0]));
        ObjectId treeId = inserter.insert(tree);
        inserter.flush();
        ObjectId commit = MalformedObjects.commit(repository, treeId, Checkpoints.MESSAGE + 1);
        MalformedObjects.writeLooseRef(repository, StoreReferences.checkpoint(1), commit);
        return commit;
    }

    @Test
    @EnabledIfSystemProperty(named = MEASURE, matches = "true")
    @DisplayName("GDR-STORE-17: the verification of 1,000 and 3,000 proofs is measured")
    void verificationIsMeasured(TestReporter reporter) throws Exception {
        verify(PROOFS);
        Map<String, String> measured = new LinkedHashMap<>();
        for (int count : List.of(1_000, 3_000)) {
            var read = verify(count);
            measured.put(count + "-ms", Long.toString(Duration.ofNanos(read.nanos()).toMillis()));
            measured.put(count + "-trees", Long.toString(read.trees()));
        }
        reporter.publishEntry(measured);
        // surefire keeps no report entry: the build directory holds the measurement of the last run
        Files.writeString(Path.of("target", "anchor-cost.txt"), measured.toString());
        assertEquals(4, measured.size(), "both numbers of proofs were measured");
    }
}
