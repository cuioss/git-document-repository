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

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.lang.module.ModuleDescriptor;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;


import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * GDR-GEN-1: the libraries carry no domain term. No public type of {@code git-core}, in its packages
 * {@code de.cuioss.git.document.core} and {@code de.cuioss.git.document.core.worktrees}, has a fully qualified name
 * that contains one of the domain terms of the application, compared case-insensitively. An ArchUnit rule checks the
 * classes of the main output directory of the module, located through the code source of {@link GitResult}. Every
 * package the compiled {@code module-info.class} of that directory exports must hold at least one of the public types
 * imported, so an exported package the import does not reach fails the test instead of passing it unexamined.
 */
@DisplayName("git-core public types carry no domain term (GDR-GEN-1)")
class DomainTermAbsenceTest {

    /** The domain terms of GDR-GEN-1, in lower case. */
    private static final List<String> DOMAIN_TERMS = List.of("assessment", "threat", "incident", "risk");

    @Test
    @DisplayName("Should find public types and none of them names a domain term")
    void shouldCarryNoDomainTermInPublicTypes() throws Exception {
        var root = mainOutput();
        var classes = new ClassFileImporter().importPath(root);
        var publicTypes = classes.stream()
                .filter(type -> type.getModifiers().contains(JavaModifier.PUBLIC))
                .toList();
        var exportedPackages = exportedPackagesOf(root);
        var importedPackages = publicTypes.stream().map(JavaClass::getPackageName).collect(Collectors.toSet());
        var unimportedExports = new TreeSet<>(exportedPackages);
        unimportedExports.removeAll(importedPackages);

        assertFalse(publicTypes.isEmpty(), "The import must find at least one public type of git-core");
        assertFalse(exportedPackages.isEmpty(), "The module descriptor of git-core must export at least one package");
        assertEquals(Set.of(), unimportedExports,
                "Every package git-core exports must hold a public type of the import");
        noClasses().that().arePublic()
                .should().haveNameMatching("(?i).*(" + String.join("|", DOMAIN_TERMS) + ").*")
                .because("GDR-GEN-1: the libraries carry no domain term")
                .check(classes);
    }

    /**
     * The main output directory of the module, located through the code source of {@link GitResult}.
     *
     * @return the main output directory, never {@code null}
     */
    private static Path mainOutput() throws URISyntaxException {
        return Path.of(GitResult.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    /**
     * Reads the packages the compiled module descriptor of the main output directory exports.
     *
     * @param root the main output directory
     * @return the exported packages, never {@code null}
     */
    private static Set<String> exportedPackagesOf(Path root) throws IOException {
        try (InputStream descriptor = Files.newInputStream(root.resolve("module-info.class"))) {
            return ModuleDescriptor.read(descriptor).exports().stream()
                    .map(ModuleDescriptor.Exports::source)
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }
}
