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
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.MalformedObjects.TreeCut;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * GDR-DIR-2: {@link MainTip#read(org.eclipse.jgit.lib.Repository, MainTip.Scope)} walks only the scope of its reader,
 * bounded per directory, over {@code git-testing} repositories.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.INFO)
@DisplayName("MainTip: GDR-DIR-2, the scoped and bounded read of the tip")
class MainTipTest {

    /** How many files the tests put outside the scope. */
    private static final int OUTSIDE = 50;

    @Test
    @DisplayName("GDR-DIR-2: files outside the persons' scope and nested below persons/ are never collected")
    void shouldCollectOnlyTheScope(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String first = PersonSave.path(pseudonyms.next());
        String second = PersonSave.path(pseudonyms.next());
        Map<String, String> files = new TreeMap<>();
        files.put(first, GitPersonDirectoryTest.unbound(word()));
        files.put(second, GitPersonDirectoryTest.unbound(word()));
        files.put(PersonIndex.ERASURES, "[]\n");
        for (int index = 0; index < OUTSIDE; index++) {
            files.put("documents/" + index + "/data.yaml", word());
            files.put(PersonIndex.PERSONS + "archive/" + index + ".yaml", word());
        }
        files.put(PersonIndex.PERSONS + "README.md", word());
        files.put("persons.yaml", word());
        files.put(CatalogSnapshot.ROLES, "[]\n");
        var commit = commitOnMain(remote.repository(), files);

        var tip = value(MainTip.read(remote.repository(), PersonIndex.SCOPE));

        assertAll(
                () -> assertEquals(commit.name(), tip.commitId(), "the tip commit"),
                () -> assertEquals(Set.of(first, second, PersonIndex.ERASURES), tip.files().keySet(),
                        "only the entry files directly below persons/ and erasures.yaml are collected"),
                () -> assertTrue(tip.has(first), "an entry file is held"),
                () -> assertTrue(tip.blobIds("documents").isEmpty(), "no file outside the scope"));
    }

    @Test
    @DisplayName("GDR-DIR-2: persons and catalogs sharing one repository each collect only their own files")
    void shouldCollectEachScopeOfASharedRepository(@Remote LocalRemote remote) throws Exception {
        String entry = PersonSave.path(new Pseudonyms().next());
        Map<String, String> files = new TreeMap<>();
        files.put(entry, GitPersonDirectoryTest.unbound(word()));
        files.put(CatalogSnapshot.ROLES, "[]\n");
        files.put(CatalogSnapshot.TEAMS, "[]\n");
        files.put("catalog/standards/iso.yaml", word());
        files.put("catalog/standards/nested/deep.yaml", word());
        files.put("catalog/standard.schema.json", "{}");
        files.put("catalog/other.yaml", word());
        for (int index = 0; index < OUTSIDE; index++) {
            files.put("documents/" + index + ".yaml", word());
        }
        commitOnMain(remote.repository(), files);
        String alias = word();
        Map<String, Object> section = new LinkedHashMap<>(directory(alias));
        section.put("catalogs", List.of(Map.of("name", "standard", "directory", "catalog/standards", "schema",
                "catalog/standard.schema.json")));
        var configuration = value(DirectoryConfiguration.from(tree(section, DirectoryFixtures.EMPTY_DIRECTORY_ID)));

        var persons = value(MainTip.read(remote.repository(), PersonIndex.SCOPE));
        var catalogs = value(MainTip.read(remote.repository(), CatalogSnapshot.scope(configuration)));

        assertAll(
                () -> assertEquals(Set.of(entry), persons.files().keySet(), "the persons' read"),
                () -> assertEquals(Set.of(CatalogSnapshot.ROLES, CatalogSnapshot.TEAMS, "catalog/standards/iso.yaml",
                                "catalog/standard.schema.json"), catalogs.files().keySet(),
                        "the catalogs' read: list files, the direct entry files of the directory and the schema"));
    }

    @Test
    @DisplayName("GDR-DIR-9: the reserved file of a directory catalog is collected whatever the number of entry files the walk meets before it")
    void shouldCollectAFileTheScopeNamesBeyondTheBoundOfItsDirectory(@Remote LocalRemote remote) throws Exception {
        String directory = "catalog/standards";
        String meta = directory + "/" + CatalogSnapshot.META_FILE;
        Map<String, String> files = new TreeMap<>();
        // one content, so the many files share one blob; their names sort before the reserved file
        String content = "name: " + word() + "\n";
        for (int index = 0; index < CatalogSnapshot.MAX_ENTRY_FILES + OUTSIDE; index++) {
            files.put(directory + "/a-" + index + ".yaml", content);
        }
        files.put(meta, "name: Standards\n");
        commitOnMain(remote.repository(), files);
        Map<String, Object> section = new LinkedHashMap<>(directory(word()));
        section.put("catalogs", List.of(Map.of("name", "standard", "directory", directory, "schema",
                "catalog/standard.schema.json")));
        var configuration = value(DirectoryConfiguration.from(tree(section, DirectoryFixtures.EMPTY_DIRECTORY_ID)));

        var tip = value(MainTip.read(remote.repository(), CatalogSnapshot.scope(configuration)));

        assertAll(
                () -> assertTrue(files.keySet().stream().filter(path -> !path.equals(meta))
                        .allMatch(path -> path.compareTo(meta) < 0), "the fixture: every entry file sorts before it"),
                () -> assertTrue(tip.has(meta), "the reserved file is collected"),
                () -> assertEquals(CatalogSnapshot.MAX_ENTRY_FILES + 2, tip.files().size(),
                        "beside the bound of entry files plus one, which it does not count against"));
    }

    @Test
    @DisplayName("GDR-DIR-2: more than MAX_ENTRY_FILES entry files are still TOO_MANY_ENTRIES, collecting at most one beyond the bound")
    void shouldStopCollectingOneBeyondTheBound(@Remote LocalRemote remote) throws Exception {
        Map<String, String> files = new TreeMap<>();
        // one content, so the many files share one blob
        String content = GitPersonDirectoryTest.unbound(word());
        for (int index = 0; index < PersonIndex.MAX_ENTRY_FILES + OUTSIDE; index++) {
            files.put(PersonIndex.PERSONS + "entry-" + index + ".yaml", content);
        }
        commitOnMain(remote.repository(), files);

        var tip = value(MainTip.read(remote.repository(), PersonIndex.SCOPE));
        var index = PersonIndex.read(tip, word(), null);

        assertAll(
                () -> assertEquals(PersonIndex.MAX_ENTRY_FILES + 1, tip.files().size(),
                        "the walk collected the bound plus one"),
                () -> assertEquals(StoreOutcome.MALFORMED, index.outcome(), "the read still fails"),
                () -> assertEquals(PersonIndex.TOO_MANY_ENTRIES, index.detail(), "as too many entries"));
    }

    /**
     * The malformed commit shapes of {@link MalformedObjects} a repository on disk can hold: a tip commit of each makes
     * JGit 8.0.0 raise an unchecked exception in the commit parse, which {@code RepositoryReader} of {@code git-core}
     * converts.
     */
    enum CommitShape {

        /** A tree line that is no object id. */
        INVALID_TREE_ID,

        /** A parent line that is no object id. */
        INVALID_PARENT_ID,

        /** A commit that ends right after its tree line. */
        ENDS_AFTER_TREE_LINE,

        /** A parent line naming its own tree, which JGit 8.0.0 {@code RevWalk.lookupCommit} casts. */
        PARENT_IS_ITS_TREE;

        /** Writes the shape into the repository and returns its id. */
        ObjectId write(Repository repository) throws IOException {
            return switch (this) {
                case INVALID_TREE_ID -> MalformedObjects.invalidTreeIdCommit(repository);
                case INVALID_PARENT_ID -> MalformedObjects.invalidParentIdCommit(repository,
                        MalformedObjects.emptyTree(repository));
                case ENDS_AFTER_TREE_LINE -> MalformedObjects.endsAfterTreeLineCommit(repository,
                        MalformedObjects.emptyTree(repository));
                case PARENT_IS_ITS_TREE -> MalformedObjects.parentIsItsTreeCommit(repository,
                        MalformedObjects.emptyTree(repository));
            };
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(CommitShape.class)
    @DisplayName("GDR-DIR-2: a tip commit JGit cannot parse is FAILED, naming the converted class only")
    void shouldFailOnMalformedTipCommit(CommitShape shape, @Remote LocalRemote remote) throws Exception {
        MalformedObjects.writeLooseRef(remote.repository(), MainTip.MAIN, shape.write(remote.repository()));

        var result = MainTip.read(remote.repository(), PersonIndex.SCOPE);

        assertAll(
                () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), result.outcome(), "failed"),
                () -> assertEquals(MainTip.MAIN + ": " + CorruptObjectException.class.getSimpleName(),
                        result.detail(), "naming the converted class"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TreeCut.class)
    @DisplayName("GDR-DIR-2: a tree of the scope that ends inside an entry is FAILED, naming the converted class only")
    void shouldFailOnTruncatedTreeOfTheScope(TreeCut cut, @Remote LocalRemote remote) throws Exception {
        String persons = PersonIndex.PERSONS.substring(0, PersonIndex.PERSONS.length() - 1);
        var tree = MalformedObjects.truncatedDirectoryTree(remote.repository(), persons, word() + ".yaml", cut);
        MalformedObjects.writeLooseRef(remote.repository(), MainTip.MAIN,
                MalformedObjects.commit(remote.repository(), tree, word()));

        var result = MainTip.read(remote.repository(), PersonIndex.SCOPE);

        assertAll(
                () -> assertEquals(new StoreResult.PassedOn(GitOutcome.FAILED), result.outcome(), "failed"),
                () -> assertEquals(MainTip.MAIN + ": " + CorruptObjectException.class.getSimpleName(),
                        result.detail(), "naming the converted class, not the name of the entry"));
    }

    @Test
    @DisplayName("GDR-DIR-2: a clone without main reads as an empty tip")
    void shouldReadCloneWithoutMainAsEmptyTip(@Remote LocalRemote remote) {
        var tip = value(MainTip.read(remote.repository(), PersonIndex.SCOPE));

        assertAll(
                () -> assertNull(tip.commitId(), "no commit"),
                () -> assertTrue(tip.files().isEmpty(), "no file"));
    }
}
