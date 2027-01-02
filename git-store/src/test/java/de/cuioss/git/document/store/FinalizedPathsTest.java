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

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.Map;


import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The names and the paths a finalize takes (GDR-STORE-6): only names that are UTF-8, and for a document with a branch
 * of its own only the paths of the document. A commit pushed to the working branch past the application cannot bring
 * another path onto {@code main}.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("Finalize: the names and the paths of the document (GDR-STORE-6)")
class FinalizedPathsTest {

    /** A name with a letter whose ISO-8859-1 byte is no UTF-8. */
    private static final String UMLAUT = "Pr\u00fcfung.adoc";

    @TempDir
    Path temp;

    private static String word() {
        return InputFixture.word();
    }

    /** Writes a commit that holds one file of a document, its name in the charset, onto the target branch. */
    private static ObjectId named(Repository repository, DocumentKey key, Charset charset, ObjectId... parents)
            throws IOException {
        ObjectId root;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var file = new TreeFormatter();
            file.append(UMLAUT.getBytes(charset), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(UTF_8)));
            var document = new TreeFormatter();
            document.append(key.id(), FileMode.TREE, inserter.insert(file));
            var collection = new TreeFormatter();
            collection.append(key.collection().directory(), FileMode.TREE, inserter.insert(document));
            root = inserter.insert(collection);
            inserter.flush();
        }
        var commit = MalformedObjects.commit(repository, root, word(), parents);
        return FixtureRefs.force(repository, StoreReferences.target(key), commit);
    }

    private static void assertRefused(StoreResult<Version> expected, StoreResult<Version> result,
            InputFixture fixture, @Nullable ObjectId main) {
        assertAll(
                () -> assertEquals(expected, result, "the detail names no path"),
                fixture::assertNothingPushed,
                () -> assertEquals(main, fixture.tip(StoreReferences.MAIN), "main is unchanged"),
                () -> assertNull(BranchHoldTest.tip(fixture.writer().repository(),
                        StoreReferences.version(fixture.key(), 1)), "no local version reference"));
    }

    @ParameterizedTest
    @EnumSource(value = Kind.class, names = {"PER_DOCUMENT", "NUMBERED"})
    @DisplayName("GDR-STORE-6: a changed name that is not UTF-8 is MALFORMED, nothing written")
    void nameInAnotherCharset(Kind kind, @Remote LocalRemote remote) throws Exception {
        var key = InputFixture.key(kind);
        var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of());
        named(remote.repository(), key, ISO_8859_1, main);
        try (var fixture = InputFixture.open(remote, temp, key)) {
            assertRefused(StoreResult.of(StoreOutcome.MALFORMED, DocumentFinalization.NOT_UTF_8),
                    fixture.finalizeVersion(), fixture, main);
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: the first version onto an absent main refuses a name that is not UTF-8 as well")
    void nameInAnotherCharsetOntoAbsentMain(@Remote LocalRemote remote) throws Exception {
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        named(remote.repository(), key, ISO_8859_1);
        try (var fixture = InputFixture.open(remote, temp, key)) {
            assertRefused(StoreResult.of(StoreOutcome.MALFORMED, DocumentFinalization.NOT_UTF_8),
                    fixture.finalizeVersion(), fixture, null);
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: a name main holds that is not UTF-8 is not deleted in silence")
    void deletedNameInAnotherCharset(@Remote LocalRemote remote) throws Exception {
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        var main = named(remote.repository(), key, ISO_8859_1);
        FixtureRefs.force(remote.repository(), StoreReferences.MAIN, main);
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of(InputFixture.below(key, word()), word()), main);
        try (var fixture = InputFixture.open(remote, temp, key)) {
            assertRefused(StoreResult.of(StoreOutcome.MALFORMED, DocumentFinalization.NOT_UTF_8),
                    fixture.finalizeVersion(), fixture, main);
        }
    }

    @ParameterizedTest(name = "main exists: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("GDR-STORE-6: the same name in UTF-8 is finalized")
    void nameInUtf8(boolean mainExists, @Remote LocalRemote remote) throws Exception {
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        if (mainExists) {
            named(remote.repository(), key, UTF_8,
                    BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, Map.of()));
        } else {
            named(remote.repository(), key, UTF_8);
        }
        try (var fixture = InputFixture.open(remote, temp, key)) {
            var version = InputFixture.value(fixture.finalizeVersion());

            assertAll(
                    () -> assertEquals(1, version.number()),
                    () -> assertEquals(fixture.files(fixture.target()), fixture.files(StoreReferences.MAIN),
                            "main holds the name of the branch"));
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: a pushed branch that changes, adds and deletes paths outside the document is REFUSED with their number")
    void foreignPaths(@Remote LocalRemote remote) throws Exception {
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        var workflow = "workflows/" + word();
        var removed = "schemas/" + word();
        var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null,
                Map.of(workflow, word(), removed, word()));
        // a sibling whose id starts with the id of the document is another document
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of(workflow, word(), key.collection().directory() + "/" + key.id() + "0/" + word(), word(),
                        InputFixture.below(key, word()), word()), main);
        try (var fixture = InputFixture.open(remote, temp, key)) {
            assertRefused(StoreResult.of(StoreOutcome.REFUSED,
                            fixture.target() + ": 3 changed paths outside the document"),
                    fixture.finalizeVersion(), fixture, main);
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: the first version onto an absent main refuses a tree with a path outside the document")
    void foreignPathOntoAbsentMain(@Remote LocalRemote remote) throws Exception {
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of("workflows/" + word(), word(), InputFixture.below(key, word()), word()));
        try (var fixture = InputFixture.open(remote, temp, key)) {
            assertRefused(StoreResult.of(StoreOutcome.REFUSED,
                            fixture.target() + ": 1 changed paths outside the document"),
                    fixture.finalizeVersion(), fixture, null);
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: what the branch of a numbered collection changed outside the entry stays there and refuses nothing")
    void foreignPathOnASharedBranch(@Remote LocalRemote remote) throws Exception {
        var key = InputFixture.key(Kind.NUMBERED);
        var onMain = Map.of("workflows/" + word(), word());
        var main = BranchHoldTest.commit(remote.repository(), StoreReferences.MAIN, null, onMain);
        var path = InputFixture.below(key, word());
        var content = word();
        BranchHoldTest.commit(remote.repository(), StoreReferences.target(key), null,
                Map.of(onMain.keySet().iterator().next(), word(), "schemas/" + word(), word(), path, content), main);
        try (var fixture = InputFixture.open(remote, temp, key)) {
            InputFixture.value(fixture.finalizeVersion());

            assertEquals(BranchHoldTest.files(onMain, path, content), fixture.files(StoreReferences.MAIN),
                    "the entry, and what main held");
        }
    }

    @Test
    @DisplayName("GDR-STORE-6: a path outside the document that the branch took back and one main changed since do not count")
    void restoredPathAndChangeOfMain(@Remote LocalRemote remote) throws Exception {
        var key = InputFixture.key(Kind.PER_DOCUMENT);
        var workflow = "workflows/" + word();
        var schema = "schemas/" + word();
        var base = Map.of(workflow, word(), schema, word());
        var repository = remote.repository();
        var start = BranchHoldTest.commit(repository, StoreReferences.MAIN, null, base);
        var target = StoreReferences.target(key);
        var foreign = BranchHoldTest.commit(repository, target, null,
                BranchHoldTest.files(base, workflow, word()), start);
        var path = InputFixture.below(key, word());
        var content = word();
        BranchHoldTest.commit(repository, target, null, BranchHoldTest.files(base, path, content), foreign);
        var later = BranchHoldTest.files(base, schema, word());
        BranchHoldTest.commit(repository, StoreReferences.MAIN, null, later, start);
        try (var fixture = InputFixture.open(remote, temp, key)) {
            InputFixture.value(fixture.finalizeVersion());

            assertEquals(BranchHoldTest.files(later, path, content), fixture.files(StoreReferences.MAIN),
                    "the document, and what main held");
        }
    }
}
