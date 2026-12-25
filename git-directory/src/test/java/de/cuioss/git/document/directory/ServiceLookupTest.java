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

import static de.cuioss.git.document.directory.DirectoryFixtures.catalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.holdersOf;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;


import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-DIR-2: {@link ServiceLoader} finds the person directory {@code git} on the class path, through the file
 * {@code META-INF/services/de.cuioss.git.document.store.PersonDirectory} next to the {@code provides} directive of the
 * module, and the instance it creates is unconfigured.
 */
@EnableGeneratorController
@DisplayName("ServiceLoader lookup: GDR-DIR-2")
class ServiceLookupTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";

    @TempDir
    Path temp;

    /** The person directories {@link ServiceLoader} finds on the class path of the test. */
    private static List<PersonDirectory> loaded() {
        return ServiceLoader.load(PersonDirectory.class).stream().map(ServiceLoader.Provider::get).toList();
    }

    @Test
    @DisplayName("GDR-DIR-2: ServiceLoader on the class path finds exactly one GitPersonDirectory with the id git")
    void shouldFindGitPersonDirectory() {
        List<PersonDirectory> found = loaded().stream()
                .filter(GitPersonDirectory.class::isInstance)
                .toList();

        assertAll(
                () -> assertEquals(1, found.size(), () -> "one provider of the module: " + found),
                () -> assertEquals(GitPersonDirectory.PROVIDER_ID, found.getFirst().id(), "the id"));
    }

    @Test
    @DisplayName("GDR-DIR-2: the instance ServiceLoader creates is unconfigured: every read UNAVAILABLE, attach refused")
    void shouldCreateUnconfiguredInstance(@Remote LocalRemote remote) throws Exception {
        var persons = assertInstanceOf(GitPersonDirectory.class, loaded().stream()
                .filter(GitPersonDirectory.class::isInstance)
                .findFirst()
                .orElseThrow(), "the loaded provider");
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();

        try (var opened = open(remote, alias, tree(directory(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID), temp)) {
            var attach = persons.attach(opened.writer(), opened.repository(), catalogs(opened));

            assertAll(
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.REFUSED), attach.outcome(),
                            "attach is refused"),
                    () -> assertEquals(GitPersonDirectory.NOT_CONFIGURED, attach.detail(), "the detail"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, persons.pseudonym(AUTHORITY, word()).outcome(),
                            "pseudonym"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, persons.entry(new Pseudonyms().next()).outcome(),
                            "entry"),
                    () -> assertEquals(StoreOutcome.UNAVAILABLE, holdersOf(persons, TEAM, ROLE).outcome(), "holders"),
                    () -> assertEquals(new DirectoryResult.PassedOn(StoreOutcome.UNAVAILABLE),
                            persons.login(AUTHORITY, word()).outcome(), "login"),
                    () -> assertFalse(persons.toString().isBlank(), "a rendering"));
        }
    }
}
