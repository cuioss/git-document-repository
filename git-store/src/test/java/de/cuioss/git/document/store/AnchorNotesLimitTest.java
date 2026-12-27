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

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The anchor notes and the limit of a notes tree (GDR-STORE-17, GDR-CORE-9): the proofs of a repository with more
 * anchored subjects than a branch tree may hold entries are still read and verified, and a notes tree above the limit
 * of the notes ends the verification as a result.
 * <p>
 * The notes trees are built from a few shared objects ({@link MalformedObjects#fanOutTree} over
 * {@link MalformedObjects#noteLeafTree}); the provider accepts every proof, since the chain is not the subject here.
 * The sizes and the details are literals, being the contract.
 */
@EnableGeneratorController
@DisplayName("Anchor notes, the limit of a notes tree (GDR-STORE-17)")
class AnchorNotesLimitTest {

    /** A provider that verifies every proof and obtains none. */
    private static final class Accepting implements AnchorProvider {

        private final String id = GitGenerators.distinctTexts().next();

        @Override
        public String id() {
            return id;
        }

        @Override
        public StoreResult<byte[]> obtain(String repository, ObjectId subject, Instant commitTime, byte[] previous) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, "obtains nothing");
        }

        @Override
        public StoreResult<Instant> verify(ObjectId subject, byte[] proof, byte[] previous) {
            return StoreResult.ok(Instant.EPOCH);
        }
    }

    /** Points the notes reference of a provider at a commit of a notes tree. */
    private static void notes(Repository repository, AnchorProvider provider, ObjectId tree) throws IOException {
        RefUpdate update = repository.updateRef(StoreReferences.anchorNotes(provider.id()));
        update.setNewObjectId(MalformedObjects.commit(repository, tree, GitGenerators.distinctTexts().next()));
        update.forceUpdate();
    }

    @Test
    @DisplayName("GDR-STORE-17: the proofs of more subjects than a branch tree may hold entries are read and verified")
    void verifiesAboveTheBoundOfABranchTree(@InMemory Repository repository) throws Exception {
        var provider = new Accepting();
        notes(repository, provider, MalformedObjects.fanOutTree(repository, 4, MalformedObjects.fanOutTree(repository,
                201, MalformedObjects.noteLeafTree(repository, 250, Constants.OBJECT_ID_STRING_LENGTH - 4))));

        var result = AnchorVerification.verifyAnchors(repository, provider);

        var report = Objects.requireNonNull(result.value(), () -> "verified: " + result.detail());
        assertAll(
                () -> assertEquals(201_000, report.proofs(),
                        "every proof was read and verified, more than the 200,000 entries of a branch tree"),
                () -> assertEquals(201_000, report.times().size(), "none refused: each states its time"),
                () -> assertEquals(Set.of(AnchorVerification.Kind.PROOF_WITHOUT_SUBJECT),
                        report.findings().stream().map(AnchorVerification.Finding::kind).collect(Collectors.toSet()),
                        "the proofs of this fixture are about no version and no checkpoint, and nothing else is found"),
                () -> assertEquals(201_000, report.findings().size(), "one finding for each of them"));
    }

    @Test
    @DisplayName("GDR-STORE-17, GDR-CORE-9: a notes tree that names one subtree many times ends the verification as the passed-on FAILED")
    void notesTreeAboveItsLimit(@InMemory Repository repository) throws Exception {
        var provider = new Accepting();
        ObjectId tree = MalformedObjects.noteLeafTree(repository, 256, 2);
        for (int level = 0; level < 19; level++) {
            tree = MalformedObjects.fanOutTree(repository, 256, tree);
        }
        notes(repository, provider, tree);

        var result = AnchorVerification.verifyAnchors(repository, provider);

        assertEquals(new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                "anchors: TreeTooLargeException"), result, "the limit of the notes as a read failure");
    }
}
