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
package de.cuioss.git.document.messaging.inbox;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;


import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * GDR-GEN-1: the libraries carry no domain term. No public type of {@code git-messaging-inbox} has a fully qualified name
 * that contains one of the domain terms of the application, compared case-insensitively. An ArchUnit rule checks the
 * classes of the main output directory of the module, located through the code source of
 * {@link GitMessagingInboxLogMessages}.
 */
@DisplayName("git-messaging-inbox public types carry no domain term (GDR-GEN-1)")
class DomainTermAbsenceTest {

    /** The domain terms of GDR-GEN-1, in lower case. */
    private static final List<String> DOMAIN_TERMS = List.of("assessment", "threat", "incident", "risk");

    @Test
    @DisplayName("Should find public types of git-messaging-inbox and none of them names a domain term")
    void shouldCarryNoDomainTermInPublicTypes() throws Exception {
        var mainOutput = Path.of(GitMessagingInboxLogMessages.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI());
        var classes = new ClassFileImporter().importPath(mainOutput);

        assertTrue(classes.stream().anyMatch(type -> type.getModifiers().contains(JavaModifier.PUBLIC)),
                "The import must find at least one public type of git-messaging-inbox");
        noClasses().that().arePublic()
                .should().haveNameMatching("(?i).*(" + String.join("|", DOMAIN_TERMS) + ").*")
                .because("GDR-GEN-1: the libraries carry no domain term")
                .check(classes);
    }
}
