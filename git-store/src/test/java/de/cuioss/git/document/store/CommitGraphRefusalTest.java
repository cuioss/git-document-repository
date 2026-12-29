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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.BranchHoldTest.Keys;
import de.cuioss.git.document.store.BranchHoldTest.Paths;
import de.cuioss.git.document.store.SignatureVerification.Reason;
import de.cuioss.git.document.store.SignatureVerification.UnverifiedCommit;
import de.cuioss.git.document.testing.CommitGraphs;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The signature verification (GDR-STORE-14) and the branch hold (GDR-STORE-26) over a repository that reads its
 * commits through a commit-graph file. JGit 8.0.0 fills a commit the file lists from the file
 * ({@code RevCommit.parseInGraph}) and does not parse its object, and {@code RevCommit.parseHeaders} reads the object
 * only when the walk retains bodies; both walk without retained bodies. Their walks are those of
 * {@code RepositoryReader.walk}, which read every commit from its object, so a missing and a malformed commit end as
 * they end without the file. Each test first shows, with a walk of JGit alone, that the file answers for the damaged
 * commit. An oversized commit is refused by its size, which the verification asks of the object database before it
 * reads the commit, so that case does not depend on the walk: it guards that the file changes nothing there.
 */
@EnableGeneratorController
@DisplayName("Signature verification and branch hold over a commit-graph file")
class CommitGraphRefusalTest {

    private static final String FETCHED_MAIN = StoreReferences.FETCHED_HEADS + "main";

    @TempDir
    Path temp;

    /** What is wrong with the commit the file lists. */
    enum Damage {

        /** The commit object was removed after the file was written. */
        MISSING("MissingObjectException"),

        /** The commit is above the read bound of {@link ExplicitSave#BLOB_LIMIT}. */
        OVERSIZED(null),

        /** JGit 8.0.0 {@code RevCommit.parseFromObject}: {@code ArrayIndexOutOfBoundsException}. */
        ENDS_AFTER_TREE_LINE("CorruptObjectException"),

        /** JGit 8.0.0 {@code RevCommit.parseFromObject}: {@code InvalidObjectIdException}. */
        INVALID_PARENT_ID("CorruptObjectException"),

        /** JGit 8.0.0 {@code RevCommit.parseFromObject}: {@code ClassCastException}. */
        PARENT_IS_ITS_TREE("CorruptObjectException");

        /** The exception a failed read is reported with; {@code null} where the read does not fail. */
        private final String failure;

        Damage(String failure) {
            this.failure = failure;
        }

        boolean unparseable() {
            return this != MISSING && this != OVERSIZED;
        }
    }

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    /** A commit JGit cannot parse, of the given shape. */
    private static ObjectId unparseable(Repository repository, Damage damage, ObjectId tree) throws IOException {
        return switch (damage) {
            case ENDS_AFTER_TREE_LINE -> MalformedObjects.endsAfterTreeLineCommit(repository, tree);
            case INVALID_PARENT_ID -> MalformedObjects.invalidParentIdCommit(repository, tree);
            case PARENT_IS_ITS_TREE -> MalformedObjects.parentIsItsTreeCommit(repository, tree);
            default -> throw new IllegalArgumentException(damage.name());
        };
    }

    /** Writes the commit-graph file for the history of the tip and damages the victim where the damage comes after it. */
    private static void graph(Repository repository, Damage damage, ObjectId tree, ObjectId below, ObjectId victim,
            ObjectId tip) throws IOException {
        if (damage.unparseable()) {
            CommitGraphs.enable(repository, Map.of(victim, CommitGraphs.standIn(tree, below)), tip);
        } else {
            CommitGraphs.enable(repository, tip);
        }
        if (damage == Damage.MISSING) {
            CommitGraphs.removeLoose(repository, victim);
        }
    }

    /** With JGit alone, the file answers for the damaged commit: a walk without bodies fills it without its object. */
    private static void assertAnsweredFromTheFile(Repository repository, ObjectId tip, ObjectId below)
            throws IOException {
        try (RevWalk jgitAlone = new RevWalk(repository)) {
            jgitAlone.setRetainBody(false);
            RevCommit parent = jgitAlone.parseCommit(tip).getParent(0);
            assertDoesNotThrow(() -> jgitAlone.parseHeaders(parent),
                    "JGit alone fills the damaged commit from the file, without reading its object");
            assertEquals(List.of(below), List.of(parent.getParents()),
                    "the parents of the damaged commit are those of the file");
        }
    }

    @Nested
    @DisplayName("Signature verification")
    class Verification {

        @ParameterizedTest
        @EnumSource(Damage.class)
        @DisplayName("GDR-STORE-14: a missing or malformed commit the file lists ends the verification, an oversized one is MALFORMED")
        void damagedCommit(Damage damage, @LocalRepository Repository repository) throws Exception {
            ObjectId tree = MalformedObjects.emptyTree(repository);
            ObjectId below = MalformedObjects.commit(repository, tree, word());
            ObjectId victim = switch (damage) {
                case MISSING -> MalformedObjects.commit(repository, tree, word(), below);
                case OVERSIZED -> MalformedObjects.commit(repository, tree, "x".repeat(ExplicitSave.BLOB_LIMIT + 1),
                        below);
                default -> unparseable(repository, damage, tree);
            };
            ObjectId tip = MalformedObjects.commit(repository, tree, word(), victim);
            MalformedObjects.writeLooseRef(repository, StoreReferences.MAIN, tip);
            graph(repository, damage, tree, below, victim, tip);
            assertAnsweredFromTheFile(repository, tip, below);
            var noSigners = AllowedSigners.read(Files.writeString(temp.resolve(word()), "# no signer\n"));
            assertTrue(noSigners.isOk(), "an empty allowed signers list is valid");

            var result = SignatureVerification.verify(repository, StoreReferences.MAIN,
                    Objects.requireNonNull(noSigners.value()));

            if (damage.failure == null) {
                assertAll(
                        () -> assertTrue(result.isOk(), () -> "the verification ends with a report: " + result.detail()),
                        () -> assertEquals(Set.of(new UnverifiedCommit(tip.name(), Reason.UNSIGNED),
                                        new UnverifiedCommit(victim.name(), Reason.MALFORMED),
                                        new UnverifiedCommit(below.name(), Reason.UNSIGNED)),
                                Set.copyOf(Objects.requireNonNull(result.value())),
                                "the oversized commit is one finding, and the commit behind it is verified"));
            } else {
                assertAll(
                        () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), result.outcome(), "a failure"),
                        () -> assertEquals(StoreReferences.MAIN + ": " + damage.failure, result.detail(),
                                "the detail names the exception of the read"),
                        () -> assertNull(result.value(), "no report"));
            }
        }
    }

    @Nested
    @DisplayName("Branch hold")
    class Hold {

        @ParameterizedTest
        @EnumSource(Damage.class)
        @DisplayName("GDR-STORE-26: a missing or malformed commit the file lists is a fault of its branch, an oversized one holds its branch")
        void damagedCommit(Damage damage, @LocalRepository Repository repository) throws Exception {
            var keys = Keys.generate();
            var paths = Paths.generate();
            Map<String, String> root = new LinkedHashMap<>();
            root.put(paths.inside(), word());
            root.put(paths.outside(), word());
            var first = BranchHoldTest.commit(repository, StoreReferences.MAIN, keys.unrestricted(), root);
            var inside = BranchHoldTest.files(root, paths.inside(), word());
            var second = BranchHoldTest.commit(repository, StoreReferences.MAIN, keys.restricted(), inside, first);
            ObjectId tree = treeOf(repository, second);
            var changed = BranchHoldTest.files(inside, paths.inside(), word());
            // every commit above the checked tip is written onto a reference of its own, so no reference update of the
            // fixture walks through the damaged commit; the fetched tip is then written as a loose reference
            ObjectId victim = switch (damage) {
                case MISSING -> BranchHoldTest.commit(repository, Constants.R_TAGS + word(), keys.restricted(), changed,
                        second);
                case OVERSIZED -> BranchHoldTest.oversized(repository, Constants.R_TAGS + word(), keys.restricted(),
                        changed, second);
                default -> unparseable(repository, damage, tree);
            };
            var tip = BranchHoldTest.commit(repository, Constants.R_TAGS + word(), keys.restricted(),
                    BranchHoldTest.files(changed, paths.inside(), word()), victim);
            MalformedObjects.writeLooseRef(repository, FETCHED_MAIN, tip);
            graph(repository, damage, tree, second, victim, tip);
            assertAnsweredFromTheFile(repository, tip, second);
            var file = Files.writeString(temp.resolve(word() + ".allowed"), String.join("\n", keys.lines(paths)) + "\n");
            var alias = word();
            // built over the repository directly, as the opening of a writer builds it: no transport carries a commit
            // JGit cannot parse
            var hold = new BranchHold(
                    new ExplicitSave.Clone(alias, "", repository, repository.getDirectory().toPath(), new RepositoryGuard(),
                            new AtomicBoolean()),
                    new JGitRepositoryOperations(RemotePolicy.localOnly()),
                    new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                    BranchHoldTest.configuration(file));

            var opened = hold.open(new ArrayList<>());

            if (damage.failure == null) {
                assertAll(
                        () -> assertTrue(opened.isOk(), () -> "the hold ends with a decision: " + opened.detail()),
                        () -> assertEquals(List.of(new StoreWriter.HeldBranch(StoreReferences.MAIN, second.name(),
                                victim.name())), hold.heldBranches(), "held before the oversized commit"),
                        () -> assertEquals(second, tip(repository), "the branch stays before it"));
            } else {
                assertAll(
                        () -> assertTrue(opened.isOk(), () -> "the open goes on beside the branch: " + opened.detail()),
                        () -> assertEquals(Optional.of(StoreReferences.MAIN + ": hold: " + damage.failure),
                                hold.fault(StoreReferences.MAIN),
                                "the fault names the branch and the exception of the read"),
                        () -> assertNull(repository.exactRef(StoreReferences.MAIN),
                                "the branch this open could not check is taken out of the clone"));
            }
        }

        private static ObjectId treeOf(Repository repository, ObjectId commit) throws IOException {
            try (RevWalk walk = new RevWalk(repository)) {
                return walk.parseCommit(commit).getTree().copy();
            }
        }

        private static ObjectId tip(Repository repository) throws IOException {
            Ref found = repository.exactRef(StoreReferences.MAIN);
            return Objects.requireNonNull(found, "the branch exists").getObjectId();
        }
    }
}
