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

import static de.cuioss.git.document.directory.DirectoryFixtures.COMMUNICATION_TYPES;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;


import org.jspecify.annotations.Nullable;

/**
 * The tag catalogs of the tests of GDR-DIR-9 to GDR-DIR-14: the configuration that declares them and the catalog files
 * of a repository that holds them. The files are literals, being the contract the tests read: a tag catalog
 * {@code company} of the cardinality {@code one} with its own texts, a declared order, texts per language and display
 * attributes; a tag catalog {@code skill} of the cardinality {@code many} without an order; a tag catalog
 * {@code topic} that applies to documents only; the application catalog {@code site}, which is no tag catalog; and
 * the teams of three levels the search over sub-teams walks.
 */
final class TagFixtures {

    /** The tag catalog of the cardinality {@code one} that applies to persons, documents and entries. */
    static final String COMPANY = "company";

    /** The tag catalog of the cardinality {@code many} that applies to persons. */
    static final String SKILL = "skill";

    /** The tag catalog that applies to documents only. */
    static final String TOPIC = "topic";

    /** The application catalog that is no tag catalog. */
    static final String SITE = "site";

    static final String COMPANIES_FILE = "catalog/companies.yaml";
    static final String SKILLS_FILE = "catalog/skills.yaml";
    static final String TOPICS_FILE = "catalog/topics.yaml";
    static final String SITES_FILE = "catalog/sites.yaml";
    static final String SCHEMA_FILE = "schemas/tag.json";

    /**
     * The schema of every catalog of the fixture. It allows no further key, so a text per language or a display
     * attribute reaches no entry through it: those are typed keys the catalogs check themselves.
     */
    static final String SCHEMA = """
            {"type": "object",
             "properties": {"id": {"type": "string"}, "name": {"type": "string"},
                            "description": {"type": "string"}, "retired": {"type": "boolean"}},
             "required": ["id", "name"],
             "additionalProperties": false}
            """;

    /** The companies: an order that names two of the four entries, texts in two languages, one retired entry. */
    static final String COMPANIES = """
            name: Company
            names:
              de: Unternehmen
              en-GB: Company
            description: The company a person works for
            descriptions:
              de: Das Unternehmen einer Person
              fr: L'entreprise d'une personne
            order: [gip, acme]
            entries:
            - id: acme
              name: Acme
            - id: gip
              name: GIP
              names:
                de: GIP mbH
                fr: GIP SARL
              description: Employees and contractors of GIP
              descriptions:
                de: Beschäftigte und Auftragnehmer der GIP
                fr: Salariés et prestataires de GIP
              color: '#0969da'
              icon: building
            - id: former
              name: Former company
              retired: true
            - id: beta
              name: Bêta Zürich
            """;

    /** The skills, without an order: their ids decide it. */
    static final String SKILLS = """
            entries:
            - id: java
              name: Java
            - id: audit
              name: Audit
            - id: cobol
              name: COBOL
              retired: true
            """;

    static final String TOPICS = """
            entries:
            - id: privacy
              name: Privacy
            """;

    static final String SITES = """
            entries:
            - id: berlin
              name: Berlin
            """;

    static final String ROLES = """
            entries:
            - id: champion
              name: Champion
            - id: lead
              name: Lead
            """;

    /** The teams: engineering above payments above payments-api, and billing beside them. */
    static final String TEAMS = """
            entries:
            - id: engineering
              name: Engineering
            - id: payments
              name: Payments
              parent: catalogs/team/engineering
            - id: payments-api
              name: Payments API
              parent: catalogs/team/payments
            - id: billing
              name: Billing
            """;

    private TagFixtures() {
        // static helpers only
    }

    /**
     * The section {@code directory} of a repository that holds the persons and the catalogs, with the four
     * application catalogs, three of them tag catalogs.
     *
     * @param alias the alias of the repository
     * @return the section
     */
    static Map<String, Object> section(String alias) {
        Map<String, Object> section = directory(alias);
        section.put("catalogs", APPLICATION_CATALOGS.stream().map(Application::item).toList());
        return section;
    }

    /**
     * One application catalog of the fixture: the one definition its item of the configuration and its file of the
     * repository come from, so a configured catalog is never without its file.
     */
    private record Application(String name, String file, String content, @Nullable Map<String, Object> tag) {

        Map<String, Object> item() {
            Map<String, Object> catalog = new LinkedHashMap<>();
            catalog.put("name", name);
            catalog.put("file", file);
            catalog.put("schema", SCHEMA_FILE);
            if (tag != null) {
                catalog.put("tag", tag);
            }
            return catalog;
        }
    }

    private static final List<Application> APPLICATION_CATALOGS = List.of(
            new Application(COMPANY, COMPANIES_FILE, COMPANIES,
                    Map.of("applies-to", List.of("persons", "documents", "entries"), "cardinality", "one")),
            new Application(SKILL, SKILLS_FILE, SKILLS, Map.of("applies-to", List.of("persons"), "cardinality", "many")),
            new Application(TOPIC, TOPICS_FILE, TOPICS,
                    Map.of("applies-to", List.of("documents"), "cardinality", "many")),
            new Application(SITE, SITES_FILE, SITES, null));

    /**
     * The files of a repository that holds every catalog of the fixture, the communication types included.
     *
     * @return the files by their path, to change before the commit
     */
    static Map<String, String> files() {
        Map<String, String> files = new TreeMap<>();
        files.put(CatalogSnapshot.ROLES, ROLES);
        files.put(CatalogSnapshot.TEAMS, TEAMS);
        files.put(CatalogSnapshot.COMMUNICATION_TYPES, COMMUNICATION_TYPES);
        files.put(SCHEMA_FILE, SCHEMA);
        APPLICATION_CATALOGS.forEach(catalog -> files.put(catalog.file(), catalog.content()));
        return files;
    }
}
