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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;


import de.cuioss.git.document.testing.CommitGraphs;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The reads of {@link RepositoryReader} over a repository that reads its commits through a commit-graph file
 * (GDR-CORE-9). JGit 8.0.0 fills a commit the file lists from the file ({@code RevCommit.parseInGraph}) and does not
 * parse its object; {@code RevCommit.parseHeaders} reads the object only when the walk retains bodies. The walk of
 * {@link RepositoryReader#walk(Repository)} reads every commit from its object. Each test first shows, with a walk of
 * JGit alone, that the file answers for the damaged commit, so the refusal it then asserts is the reader's. The history
 * is {@code below <- victim <- tip}, the file lists all three, and the victim is missing, above the walk's load limit,
 * or a commit JGit cannot parse.
 */
@HermeticGitConfiguration
@DisplayName("RepositoryReader over a commit-graph file")
class RepositoryReaderCommitGraphTest {

    /** The threshold above which the reader of a test streams an object: below the size of the oversized commit. */
    private static final int STREAMED_ABOVE = 1024 * 1024;

    /** What is wrong with the commit the file lists. */
    enum Damage {

        /** The commit object was removed after the file was written. */
        MISSING(MissingObjectException.class, null),

        /** The commit is above the walk's load limit and the reader streams it. */
        OVERSIZED(CorruptObjectException.class, LargeObjectException.class),

        /** JGit 8.0.0 {@code RevCommit.parseFromObject}: {@code ArrayIndexOutOfBoundsException}. */
        ENDS_AFTER_TREE_LINE(CorruptObjectException.class, ArrayIndexOutOfBoundsException.class),

        /** JGit 8.0.0 {@code RevCommit.parseFromObject}: {@code InvalidObjectIdException}. */
        INVALID_PARENT_ID(CorruptObjectException.class, InvalidObjectIdException.class),

        /** JGit 8.0.0 {@code RevCommit.parseFromObject}: {@code ClassCastException}. */
        PARENT_IS_ITS_TREE(CorruptObjectException.class, ClassCastException.class);

        private final Class<? extends IOException> refusal;
        private final Class<? extends RuntimeException> cause;

        Damage(Class<? extends IOException> refusal, Class<? extends RuntimeException> cause) {
            this.refusal = refusal;
            this.cause = cause;
        }
    }

    /** Every damage, read by a walk that retains bodies and by one that does not. */
    static Stream<Arguments> damagesAndRetention() {
        return Stream.of(Damage.values())
                .flatMap(damage -> Stream.of(true, false).map(retain -> Arguments.of(damage, retain)));
    }

    /**
     * A history whose commit-graph file lists a damaged commit.
     *
     * @param below  a commit the walk reaches behind the victim, or beside it when the victim names no parent
     * @param victim the damaged commit
     * @param tip    the commit above the victim
     */
    private record History(ObjectId below, ObjectId victim, ObjectId tip) {
    }

    private static History history(Repository repository, Damage damage) throws IOException {
        ObjectId tree = MalformedObjects.emptyTree(repository);
        ObjectId below = MalformedObjects.commit(repository, tree, "below");
        ObjectId victim = switch (damage) {
            case MISSING -> MalformedObjects.commit(repository, tree, "victim", below);
            case OVERSIZED -> MalformedObjects.commit(repository, tree,
                    "x".repeat(MalformedObjects.WALK_LOAD_LIMIT + 1), below);
            case ENDS_AFTER_TREE_LINE -> MalformedObjects.endsAfterTreeLineCommit(repository, tree);
            case INVALID_PARENT_ID -> MalformedObjects.invalidParentIdCommit(repository, tree);
            case PARENT_IS_ITS_TREE -> MalformedObjects.parentIsItsTreeCommit(repository, tree);
        };
        ObjectId tip = MalformedObjects.commit(repository, tree, "tip", victim);
        switch (damage) {
            case MISSING -> {
                CommitGraphs.enable(repository, tip);
                CommitGraphs.removeLoose(repository, victim);
            }
            case OVERSIZED -> CommitGraphs.enable(repository, tip);
            default -> CommitGraphs.enable(repository, Map.of(victim, CommitGraphs.standIn(tree, below)), tip);
        }
        return new History(below, victim, tip);
    }

    /** A walk of JGit alone, which reads through the file; it streams what is above {@link #STREAMED_ABOVE}. */
    private static RevWalk jgitWalk(Repository repository, boolean retainBody) {
        return configure(new RevWalk(repository), retainBody);
    }

    /** The walk of the reader, set up as a caller sets it up. */
    private static RevWalk readerWalk(Repository repository, boolean retainBody) {
        return configure(RepositoryReader.walk(repository), retainBody);
    }

    private static RevWalk configure(RevWalk walk, boolean retainBody) {
        walk.setRetainBody(retainBody);
        walk.getObjectReader().setStreamFileThreshold(STREAMED_ABOVE);
        return walk;
    }

    private static void assertRefused(Damage damage, String read, Executable call) {
        IOException thrown = assertThrows(damage.refusal, call, read);
        if (damage.cause != null) {
            assertInstanceOf(damage.cause, thrown.getCause(), read + ": the cause is the JGit exception");
        }
    }

    /** Drains a walk through the reader and returns what it gave before it ended or refused. */
    private static List<ObjectId> drain(RevWalk walk, ObjectId start, List<ObjectId> seen) throws IOException {
        Optional<RevCommit> next = RepositoryReader.next(walk, start);
        while (next.isPresent()) {
            seen.add(next.get().copy());
            next = RepositoryReader.next(walk, start);
        }
        return seen;
    }

    @ParameterizedTest(name = "{0}, retainBody={1}")
    @MethodSource("damagesAndRetention")
    @DisplayName("GDR-CORE-9: a damaged commit the file lists is refused by every read that reaches it")
    void refusedWhereReached(Damage damage, boolean retainBody, @LocalRepository Repository repository)
            throws Exception {
        History history = history(repository, damage);
        try (RevWalk jgitAlone = jgitWalk(repository, false)) {
            RevCommit parent = jgitAlone.parseCommit(history.tip()).getParent(0);
            assertDoesNotThrow(() -> jgitAlone.parseHeaders(parent),
                    "JGit alone fills the damaged commit from the file, without reading its object");
            assertEquals(List.of(history.below()), List.of(parent.getParents()),
                    "the parents of the damaged commit are those of the file");
        }

        assertAll(
                () -> {
                    try (RevWalk walk = readerWalk(repository, retainBody)) {
                        assertRefused(damage, "parseCommit", () -> RepositoryReader.parseCommit(walk, history.victim()));
                    }
                },
                () -> {
                    try (RevWalk walk = readerWalk(repository, retainBody)) {
                        assertRefused(damage, "parseAny", () -> RepositoryReader.parseAny(walk, history.victim()));
                    }
                },
                () -> {
                    try (RevWalk walk = readerWalk(repository, retainBody)) {
                        RevCommit parent = RepositoryReader.parseCommit(walk, history.tip()).getParent(0);
                        assertRefused(damage, "parseCommit of a pooled parent",
                                () -> RepositoryReader.parseCommit(walk, parent));
                    }
                },
                () -> {
                    try (RevWalk walk = readerWalk(repository, retainBody)) {
                        walk.markStart(RepositoryReader.parseCommit(walk, history.tip()));
                        var seen = new ArrayList<ObjectId>();
                        assertRefused(damage, "next", () -> drain(walk, history.tip(), seen));
                        assertFalse(seen.contains(history.victim()), "the walk never gives the damaged commit");
                    }
                },
                () -> {
                    try (RevWalk walk = readerWalk(repository, retainBody)) {
                        RevCommit tip = RepositoryReader.parseCommit(walk, history.tip());
                        RevCommit below = RepositoryReader.parseCommit(walk, history.below());
                        assertRefused(damage, "isMergedInto", () -> RepositoryReader.isMergedInto(walk, below, tip));
                    }
                });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unparseable")
    @DisplayName("GDR-CORE-9: the raw bytes of a commit JGit cannot parse are refused although the file lists the commit")
    void rawRefused(Damage damage, @LocalRepository Repository repository) throws Exception {
        History history = history(repository, damage);
        byte[] raw = repository.open(history.victim(), Constants.OBJ_COMMIT).getBytes();
        try (RevWalk jgitAlone = jgitWalk(repository, false)) {
            assertDoesNotThrow(() -> RevCommit.parse(jgitAlone, raw),
                    "JGit alone fills the commit from the file and does not parse the raw bytes");
        }

        try (RevWalk walk = readerWalk(repository, false)) {
            assertRefused(damage, "parseRaw", () -> RepositoryReader.parseRaw(walk, history.victim(), raw));
        }
    }

    static Stream<Damage> unparseable() {
        return Stream.of(Damage.ENDS_AFTER_TREE_LINE, Damage.INVALID_PARENT_ID, Damage.PARENT_IS_ITS_TREE);
    }

    @Test
    @DisplayName("GDR-CORE-9: a commit is read from its object where the file names another parent")
    void objectWinsOverTheFile(@LocalRepository Repository repository) throws Exception {
        ObjectId tree = MalformedObjects.emptyTree(repository);
        ObjectId below = MalformedObjects.commit(repository, tree, "below");
        ObjectId other = MalformedObjects.commit(repository, tree, "other");
        ObjectId victim = MalformedObjects.commit(repository, tree, "victim", below);
        ObjectId tip = MalformedObjects.commit(repository, tree, "tip", victim);
        CommitGraphs.enable(repository, Map.of(victim, CommitGraphs.standIn(tree, other)), tip);
        try (RevWalk jgitAlone = jgitWalk(repository, true)) {
            assertEquals(List.of(other), List.of(jgitAlone.parseCommit(victim).getParents()),
                    "JGit alone answers the parent the file names");
        }

        try (RevWalk walk = readerWalk(repository, true)) {
            RevCommit parsedTip = RepositoryReader.parseCommit(walk, tip);
            walk.markStart(parsedTip);
            assertAll(
                    () -> assertEquals(List.of(below),
                            List.of(RepositoryReader.parseCommit(walk, victim).getParents()),
                            "the parent is the one the commit object names"),
                    () -> assertEquals(List.of(tip, victim, below), drain(walk, tip, new ArrayList<>()),
                            "the walk follows the commit objects"),
                    () -> assertFalse(
                            RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, other), parsedTip),
                            "the parent only the file names is not merged into the tip"));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: a reference update through the reader decides the fast-forward on the commit objects")
    void updateDecidesOnTheObjects(@LocalRepository Repository repository) throws Exception {
        ObjectId tree = MalformedObjects.emptyTree(repository);
        ObjectId below = MalformedObjects.commit(repository, tree, "below");
        ObjectId other = MalformedObjects.commit(repository, tree, "other");
        ObjectId victim = MalformedObjects.commit(repository, tree, "victim", below);
        ObjectId tip = MalformedObjects.commit(repository, tree, "tip", victim);
        CommitGraphs.enable(repository, Map.of(victim, CommitGraphs.standIn(tree, other)), tip);
        String jgitAlone = Constants.R_HEADS + "jgit-alone";
        String throughReader = Constants.R_HEADS + "through-reader";
        for (String branch : List.of(jgitAlone, throughReader)) {
            RefUpdate create = repository.updateRef(branch);
            create.setNewObjectId(other);
            assertEquals(RefUpdate.Result.NEW, create.update(), "the branch starts at the parent only the file names");
        }
        RefUpdate plain = repository.updateRef(jgitAlone);
        plain.setNewObjectId(tip);
        assertEquals(RefUpdate.Result.FAST_FORWARD, plain.update(),
                "JGit alone follows the file and takes the update for a fast-forward");

        RefUpdate update = repository.updateRef(throughReader);
        update.setNewObjectId(tip);
        RefUpdate.Result result = RepositoryReader.update(repository, update);

        assertAll(
                () -> assertEquals(RefUpdate.Result.REJECTED, result,
                        "by the commit objects the tip does not descend from the branch"),
                () -> assertEquals(other, repository.exactRef(throughReader).getObjectId(),
                        "the branch stays where it was"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unparseable")
    @DisplayName("GDR-CORE-9: a reference update through the reader refuses a commit JGit cannot parse")
    void updateRefusesAnUnparseableCommit(Damage damage, @LocalRepository Repository repository) throws Exception {
        History history = history(repository, damage);
        String jgitAlone = Constants.R_HEADS + "jgit-alone";
        String onVictim = Constants.R_HEADS + "on-victim";
        String absent = Constants.R_HEADS + "absent";
        for (String branch : List.of(jgitAlone, onVictim)) {
            RefUpdate create = repository.updateRef(branch);
            create.setNewObjectId(history.victim());
            assertEquals(RefUpdate.Result.NEW, create.update(), "JGit alone takes the new commit from the file");
        }
        RefUpdate plain = repository.updateRef(jgitAlone);
        plain.setNewObjectId(history.tip());
        assertEquals(RefUpdate.Result.FAST_FORWARD, plain.update(),
                "JGit alone takes the commit the branch stands on from the file");

        RefUpdate move = repository.updateRef(onVictim);
        move.setNewObjectId(history.tip());
        RefUpdate create = repository.updateRef(absent);
        create.setNewObjectId(history.victim());
        // not forced: a forced deletion asks the commit for nothing and deletes the reference
        RefUpdate delete = repository.updateRef(onVictim);

        assertAll(
                () -> assertRefused(damage, "the commit the reference stands on",
                        () -> RepositoryReader.update(repository, move)),
                () -> assertRefused(damage, "the new commit", () -> RepositoryReader.update(repository, create)),
                () -> assertRefused(damage, "the commit of the reference to delete",
                        () -> RepositoryReader.delete(repository, delete)),
                () -> assertEquals(history.victim(), repository.exactRef(onVictim).getObjectId(),
                        "the reference stays where it was"),
                () -> assertNull(repository.exactRef(absent), "no reference is created"));
    }

    @Test
    @DisplayName("GDR-CORE-9: a deletion through the reader deletes the reference")
    void deleteThroughTheReader(@LocalRepository Repository repository) throws Exception {
        ObjectId tree = MalformedObjects.emptyTree(repository);
        ObjectId tip = MalformedObjects.commit(repository, tree, "tip");
        CommitGraphs.enable(repository, tip);
        String branch = Constants.R_HEADS + "to-delete";
        RefUpdate create = repository.updateRef(branch);
        create.setNewObjectId(tip);
        assertEquals(RefUpdate.Result.NEW, create.update(), "the branch exists");

        RefUpdate delete = repository.updateRef(branch);
        delete.setForceUpdate(true);
        RefUpdate.Result result = RepositoryReader.delete(repository, delete);

        assertAll(
                () -> assertEquals(RefUpdate.Result.FORCED, result, "the deletion is JGit's forced one"),
                () -> assertNull(repository.exactRef(branch), "the branch is gone"),
                () -> assertThrows(NullPointerException.class, () -> RepositoryReader.update(repository, null),
                        "an update is required"),
                () -> assertThrows(NullPointerException.class, () -> RepositoryReader.delete((Repository) null, delete),
                        "a repository is required"),
                () -> assertThrows(NullPointerException.class,
                        () -> RepositoryReader.update((ObjectReader) null, delete), "a reader is required"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unparseable")
    @DisplayName("GDR-CORE-11: a revision that names a commit JGit cannot parse is refused where it is resolved")
    void revisionRefusedWhereResolved(Damage damage, @LocalRepository Repository repository) throws Exception {
        History history = history(repository, damage);
        assertEquals(history.victim(), repository.resolve(history.victim().name() + "^{commit}"),
                "JGit alone resolves the commit from the file, without parsing its object");

        assertRefused(damage, "resolveRevision", () -> JGitRepositoryOperations.resolveRevision(repository,
                history.victim().name(), "revision"));
    }

    @ParameterizedTest(name = "retainBody={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-CORE-9: a walk that reads through the file is refused by every read that takes a walk")
    void foreignWalkRefused(boolean retainBody, @LocalRepository Repository repository) throws Exception {
        ObjectId tree = MalformedObjects.emptyTree(repository);
        ObjectId below = MalformedObjects.commit(repository, tree, "below");
        ObjectId tip = MalformedObjects.commit(repository, tree, "tip", below);
        byte[] raw = repository.open(tip, Constants.OBJ_COMMIT).getBytes();
        try (RevWalk before = jgitWalk(repository, retainBody)) {
            assertEquals(tip, RepositoryReader.parseCommit(before, tip),
                    "without a commit-graph file a walk of JGit alone is read as before");
        }
        CommitGraphs.enable(repository, tip);

        try (RevWalk walk = jgitWalk(repository, retainBody)) {
            RevCommit parsedTip = walk.parseCommit(tip);
            RevCommit parsedBelow = walk.parseCommit(below);
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> RepositoryReader.parseCommit(walk, tip)),
                    () -> assertThrows(IllegalArgumentException.class, () -> RepositoryReader.parseAny(walk, tip)),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RepositoryReader.parseRaw(walk, tip, raw)),
                    () -> assertThrows(IllegalArgumentException.class, () -> RepositoryReader.next(walk, tip)),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RepositoryReader.isMergedInto(walk, parsedBelow, parsedTip)));
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: the walk over a caller's reader reads from the objects and leaves the reader open")
    void walkOverCallersReader(@LocalRepository Repository repository) throws Exception {
        History history = history(repository, Damage.MISSING);

        var closed = new AtomicBoolean();
        try (ObjectReader objects = repository.newObjectReader()) {
            var reader = new ObjectReader.Filter() {

                @Override
                protected ObjectReader delegate() {
                    return objects;
                }

                @Override
                public void close() {
                    closed.set(true);
                }
            };
            try (RevWalk walk = RepositoryReader.walk(reader)) {
                walk.setRetainBody(false);
                RevCommit parent = RepositoryReader.parseCommit(walk, history.tip()).getParent(0);
                assertAll(
                        () -> assertSame(reader, walk.getObjectReader(), "the walk reads through the caller's reader"),
                        () -> assertThrows(MissingObjectException.class,
                                () -> RepositoryReader.parseCommit(walk, parent),
                                "the missing commit is refused although the file lists it"));
            }
            assertFalse(closed.get(), "the reader is still open after the walk is closed");
        }
    }

    @Test
    @DisplayName("GDR-CORE-9: an intact history is read through the file as without it")
    void intactHistory(@LocalRepository Repository repository) throws Exception {
        ObjectId tree = MalformedObjects.emptyTree(repository);
        ObjectId below = MalformedObjects.commit(repository, tree, "below");
        ObjectId middle = MalformedObjects.commit(repository, tree, "middle", below);
        ObjectId tip = MalformedObjects.commit(repository, tree, "tip", middle);
        CommitGraphs.enable(repository, tip);

        try (RevWalk walk = readerWalk(repository, false)) {
            assertTrue(walk.getObjectReader().getCommitGraph().isPresent(), "the repository has the file in use");
            RevCommit parsedTip = RepositoryReader.parseCommit(walk, tip);
            RevCommit parsedBelow = RepositoryReader.parseCommit(walk, below);
            walk.markStart(parsedTip);
            assertAll(
                    () -> assertEquals(List.of(middle), List.of(parsedTip.getParents()), "the parent of the tip"),
                    () -> assertEquals(tree, parsedTip.getTree(), "the tree of the tip"),
                    () -> assertEquals(Optional.of(tip), RepositoryReader.next(walk, tip).map(RevCommit::copy)),
                    () -> assertEquals(Optional.of(middle), RepositoryReader.next(walk, tip).map(RevCommit::copy)),
                    () -> assertEquals(Optional.of(below), RepositoryReader.next(walk, tip).map(RevCommit::copy)),
                    () -> assertEquals(Optional.empty(), RepositoryReader.next(walk, tip)),
                    () -> assertTrue(RepositoryReader.isMergedInto(walk, parsedBelow, parsedTip),
                            "the commit below is merged into the tip"),
                    () -> assertTrue(RepositoryReader.isMergedInto(walk, parsedTip, parsedTip),
                            "a commit is merged into itself"),
                    () -> assertFalse(RepositoryReader.isMergedInto(walk, parsedTip, parsedBelow),
                            "the tip is not merged into the commit below"));
        }
    }
}
