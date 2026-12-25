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
package de.cuioss.git.document.forms;

import static de.cuioss.git.document.forms.DocumentTransitionsTest.ATTESTATION;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.NOW;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.VERIFY_EVERY;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.AliasDocuments;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.RepositoryRegistry;
import de.cuioss.git.document.store.StoreConfiguration;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreProviders;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TechnicalUser;
import de.cuioss.git.document.store.TypedLink;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The documents of a kind whose alias has a path (GDR-FORMS-23) and of a numbered kind whose alias rolled over to a
 * further repository (GDR-FORMS-24), through {@link DocumentTransitions} over {@code git-testing} local remotes: the
 * layout of a document lies below the path of its alias, the numbers of the later repository continue after those of
 * the earlier one, and one link form resolves an entry of either repository.
 * <p>
 * The alias, the kinds, the paths and the day of the rollover are the configuration under test and kept as literals.
 */
@EnableTestLogger
@DisplayName("Kinds of a logical alias (GDR-FORMS-23, GDR-FORMS-24)")
class AliasRolloverTest {

    private static final String ALIAS = "register";

    private static final String SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"title": {"type": "string"}, "owner": {"type": "string"},
                            "related": {"type": "string", "format": "gdr-link"}},
             "required": ["title", "owner"]}
            """;

    private static final Kind NUMBERED = new Kind("entry", ALIAS, "entries", "schemas/item.schema.json", null,
            "workflows/approval.yaml", new Numbering("R-", 3));

    private static final String TEMPLATE_FILE = "templates/item.adoc.tpl";

    private static final Kind PER_DOCUMENT = new Kind("item", ALIAS, "items", "schemas/item.schema.json",
            TEMPLATE_FILE, "workflows/approval.yaml", null);

    @TempDir
    Path temp;

    private static FormSchema schema() {
        return Objects.requireNonNull(FormSchema.parse("schemas/item.schema.json", bytes(SCHEMA)).value());
    }

    /** One repository of the alias: its entry of the registry, its writer, its bare clone and its index. */
    private record Site(StoreRepository entry, StoreWriter writer, Repository bare, StoreIndex<Boolean> index, Kind kind)
            implements AutoCloseable {

        @Override
        public void close() {
            index.close();
            bare.close();
            writer.close();
        }
    }

    private Site site(StoreRepository entry, Kind kind, String name) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", "P30D"));
        tree.put("fetch", Map.of("interval", "PT10M"));
        tree.put("signing", Map.of("key", "test-key"));
        var gitDir = temp.resolve(name + ".git");
        var writer = value(StoreWriter.open(entry, gitDir,
                new TechnicalUser("store", null, new UsernamePasswordCredentialsProvider("store", "secret")),
                value(StoreConfiguration.from(tree, RemotePolicy.localOnly())), List.of(),
                new StoreProviders(new DocumentTransitionsTest.TestSigning(Integer.MAX_VALUE), TestPersons.DIRECTORY,
                        null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), Clock.fixed(NOW, ZoneOffset.UTC)));
        try {
            Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
            var placed = kind.at(entry.path());
            StoreIndex<Boolean> index = value(StoreIndex.open(writer,
                    Map.of(placed.documentCollection(), _ -> Boolean.TRUE)));
            return new Site(entry, writer, clone, index, placed);
        } catch (IOException e) {
            writer.close();
            throw new UncheckedIOException(e);
        }
    }

    /** The link targets of the alias over the indexes of its repositories, the kind read from a {@code kinds.yaml}. */
    private LinkTargets links(RepositoryRegistry registry, Kind kind, Site... sites) {
        var kinds = kinds(registry, kind);
        Map<StoreRepository, StoreIndex<Boolean>> indexes = new LinkedHashMap<>();
        for (Site site : sites) {
            indexes.put(site.entry(), site.index());
        }
        var documents = value(AliasDocuments.of(registry, ALIAS, indexes));
        return new LinkTargets(kinds, Map.of(ALIAS, documents),
                (_, _) -> StoreResult.ok(Boolean.FALSE));
    }

    /** The kinds of a {@code kinds.yaml} that holds the one kind, placed by the registry. */
    private KindConfiguration kinds(RepositoryRegistry registry, Kind kind) {
        try {
            Path directory = Files.createDirectories(temp.resolve("configuration"));
            @Nullable Numbering numbered = kind.numbering();
            Files.writeString(directory.resolve(KindConfiguration.FILE), "kinds:\n"
                    + "  - id: " + kind.id() + "\n"
                    + "    repository: " + kind.repository() + "\n"
                    + "    collection: " + kind.collection() + "\n"
                    + "    schema: " + kind.schema() + "\n"
                    + (kind.template() == null ? "" : "    template: " + kind.template() + "\n")
                    + "    workflow: " + kind.workflow() + "\n"
                    + (numbered == null ? ""
                    : "    numbering: { prefix: \"" + numbered.prefix() + "\", digits: " + numbered.digits()
                    + " }\n"));
            var loaded = KindConfiguration.fromDirectory(directory, registry);
            return Objects.requireNonNull(loaded.value(), () -> "the kinds load: " + loaded.detail());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static DocumentTransitions transitions(Site site, LinkTargets links,
            RunningNumbers.@Nullable Earlier earlier) {
        var definition = defined(site.kind(), schema(), Workflow.defaultWorkflow(),
                site.kind().isNumbered() ? null
                        : Objects.requireNonNull(DocumentTemplate
                        .parse(TEMPLATE_FILE, bytes("= {{title}}\nOwner: {{owner}}\n")).value()));
        return new DocumentTransitions(site.writer(), site.bare(),
                earlier == null ? definition : definition.continuing(earlier), links, TestPersons.DIRECTORY,
                VERIFY_EVERY);
    }

    /** Submits a new document or entry of the kind of a site, with a link when one is given. */
    private static DocumentTransitions.Result submit(Site site, DocumentTransitions transitions,
            @Nullable String related) {
        DocumentKey draft = RunningNumbers.newKey(site.kind());
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", "Entry");
        data.put("owner", "owner");
        if (related != null) {
            data.put("related", related);
        }
        return transitions.perform(TestPersons.caller("p-author"), ATTESTATION, draft, "submit",
                DocumentTransitions.Change.of(List.of(new GitTreeEdit.Put(
                        site.kind().documentCollection().directory() + "/" + draft.id() + "/"
                                + DocumentLayout.DOCUMENT_FILE,
                        new YamlDocumentCodec(schema()).encode(data))), "Submit"));
    }

    private static DocumentKey performed(DocumentTransitions.Result result) {
        return assertInstanceOf(DocumentTransitions.Result.Performed.class, result,
                () -> "performed: " + result.outcome() + " " + result.detail()).key();
    }

    @Test
    @DisplayName("GDR-FORMS-23: a document of a kind whose alias has a path lies below that path, on its branch and "
            + "in its version")
    void layoutBelowThePath(@Remote LocalRemote remote) {
        seedMain(remote);
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "isms/register", "internal", null, null);
        var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
        try (var site = site(entry, PER_DOCUMENT, "clone")) {
            var transitions = transitions(site, links(registry, PER_DOCUMENT, site), null);

            var key = performed(submit(site, transitions, null));
            var onBranch = files(remote.repository(), StoreReferences.target(key)).keySet();
            performed(transitions.perform(TestPersons.caller("p-reviewer"), ATTESTATION, key, "approve",
                    DocumentTransitions.Change.of(List.of(), "Approve")));

            var file = "isms/register/items/" + key.id() + "/" + DocumentLayout.DOCUMENT_FILE;
            assertAll(
                    () -> assertEquals("isms/register", site.kind().path(), "the kind takes the path of its alias"),
                    () -> assertEquals("isms/register/items", site.kind().documentCollection().directory(),
                            "the directory of its collection"),
                    () -> assertEquals("refs/heads/items/" + key.id(), StoreReferences.target(key),
                            "the branch is named after the collection"),
                    () -> assertTrue(onBranch.contains(file), () -> "the document lies below the path: " + onBranch),
                    () -> assertTrue(files(remote.repository(), StoreReferences.MAIN).containsKey(file),
                            "and so does its version on main"),
                    () -> assertEquals(FormsResult.ok(Boolean.TRUE), links(registry, PER_DOCUMENT, site)
                            .exists(new TypedLink.DocumentLink(ALIAS, "item", key.id())), "a link finds it"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: after a rollover the numbers continue in the later repository, the earlier entries stay "
            + "where they are, and one link form resolves an entry of either repository")
    void numbersContinueAcrossARollover(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        seedMain(earlier);
        seedMain(later);
        var start = new StoreRepository(ALIAS, earlier.uri().toString(), "isms", "internal", null, null);
        var next = new StoreRepository(ALIAS, later.uri().toString(), "", "internal", null,
                LocalDate.parse("2026-07-01"));
        var registry = value(RepositoryRegistry.of(List.of(start, next), RemotePolicy.localOnly()));
        try (var old = site(start, NUMBERED, "earlier"); var current = site(next, NUMBERED, "later")) {
            var links = links(registry, NUMBERED, old, current);
            var oldTransitions = transitions(old, links, null);
            var first = performed(submit(old, oldTransitions, null));
            var second = performed(submit(old, oldTransitions, null));
            var currentTransitions = transitions(current, links,
                    RunningNumbers.earlier(old.bare(), old.kind()));

            var third = performed(submit(current, currentTransitions, ALIAS + "/entry/" + first.id()));
            var fourth = performed(submit(current, currentTransitions, ALIAS + "/entry/" + third.id()));
            var dangling = submit(current, currentTransitions, ALIAS + "/entry/R-009");

            assertAll("the rollover",
                    () -> assertEquals(Set.of(next), Set.of(registry.current(ALIAS, NOW).orElseThrow()),
                            "the later repository takes the new entries"),
                    () -> assertEquals(List.of("R-001", "R-002", "R-003", "R-004"),
                            List.of(first.id(), second.id(), third.id(), fourth.id()),
                            "the numbers continue after those of the earlier repository"),
                    () -> assertTrue(files(earlier.repository(), StoreReferences.target(first))
                                    .containsKey("isms/entries/R-001/" + DocumentLayout.DOCUMENT_FILE),
                            "the earlier entry stays readable in the earlier repository"),
                    () -> assertFalse(files(later.repository(), StoreReferences.target(first))
                                    .containsKey("entries/R-001/" + DocumentLayout.DOCUMENT_FILE),
                            "and is not copied into the later one"),
                    () -> assertTrue(files(later.repository(), StoreReferences.target(third))
                                    .containsKey("entries/R-003/" + DocumentLayout.DOCUMENT_FILE),
                            "the new entry lands in the later repository"),
                    () -> assertEquals("4\n", files(later.repository(), StoreReferences.target(third))
                            .get("entries/" + DocumentLayout.COUNTER_FILE), "the counter of the later repository"),
                    () -> assertEquals(FormsResult.ok(Boolean.TRUE),
                            links.exists(new TypedLink.DocumentLink(ALIAS, "entry", "R-002")),
                            "a link to an entry of the earlier repository resolves"),
                    () -> assertEquals(FormsResult.ok(Boolean.TRUE),
                            links.exists(new TypedLink.DocumentLink(ALIAS, "entry", "R-004")),
                            "and so does the same form for an entry of the later one"),
                    () -> assertEquals(new ValidationResult.Invalid(List.of(new Violation("/related",
                            TransitionStep.NO_SUCH_TARGET))), assertInstanceOf(DocumentTransitions.Result.Refused.class,
                            dangling).findings(), "an entry of neither repository is refused at its field"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: an earlier counter that cannot be read refuses the first entry of the later repository")
    void unreadableEarlierCounter(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        seedMain(earlier);
        seedMain(later);
        commit(earlier.repository(), "refs/heads/entries", Map.of("entries/.counter", bytes("many\n")));
        var start = new StoreRepository(ALIAS, earlier.uri().toString(), "", "internal", null, null);
        var next = new StoreRepository(ALIAS, later.uri().toString(), "", "internal", null,
                LocalDate.parse("2026-07-01"));
        var registry = value(RepositoryRegistry.of(List.of(start, next), RemotePolicy.localOnly()));
        try (var old = site(start, NUMBERED, "earlier"); var current = site(next, NUMBERED, "later")) {
            var links = links(registry, NUMBERED, old, current);
            var reading = RunningNumbers.earlier(old.bare(), old.kind());

            var refused = submit(current, transitions(current, links, reading), null);
            var passed = submit(current, transitions(current, links, () -> FormsResult.ok(41L)), null);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            reading.counter().outcome(), "a counter file that is no counter"),
                    () -> assertEquals(reading.counter().outcome(), refused.outcome(), "the save is refused with it"),
                    () -> assertEquals("R-042", performed(passed).id(), "a counter of the application continues too"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a repository without a counter reads as 0, and a per-document kind has no counter")
    void earlierCounterDefaults(@Remote LocalRemote remote) {
        seedMain(remote);
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        try (var site = site(entry, NUMBERED, "clone")) {
            var clone = site.bare();

            assertAll(
                    () -> assertEquals(FormsResult.ok(0L), RunningNumbers.earlier(clone, NUMBERED).counter()),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RunningNumbers.earlier(clone, PER_DOCUMENT)));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24, GDR-STORE-26: an earlier collection branch behind its fetched tip gives no counter")
    void earlierCounterBehindItsFetchedTip(@Remote LocalRemote remote) {
        seedMain(remote);
        commit(remote.repository(), "refs/heads/entries", Map.of("entries/.counter", bytes("3\n")));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        try (var site = site(entry, NUMBERED, "clone")) {
            var current = RunningNumbers.earlier(site.bare(), NUMBERED).counter();
            // what a hold leaves: the fetched tip holds a later counter than the branch of the clone
            commit(site.bare(), StoreReferences.fetched("refs/heads/entries"),
                    Map.of("entries/.counter", bytes("7\n")));

            var behind = RunningNumbers.earlier(site.bare(), NUMBERED).counter();

            assertAll(
                    () -> assertEquals(FormsResult.ok(3L), current, "the branch at its fetched tip"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), behind.outcome()),
                    () -> assertEquals("counter: the branch is behind its fetched tip", behind.detail()));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a directory at the counter path of the earlier repository is no counter of 0")
    void earlierCounterIsADirectory(@Remote LocalRemote remote) {
        seedMain(remote);
        commit(remote.repository(), "refs/heads/entries", Map.of("entries/.counter/file", bytes("1\n")));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        try (var site = site(entry, NUMBERED, "clone")) {
            var reading = RunningNumbers.earlier(site.bare(), NUMBERED).counter();

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), reading.outcome()),
                    () -> assertEquals("counter: not a file", reading.detail()));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: after several rollovers the highest earlier counter continues, and a reading that "
            + "is no counter is answered as it is")
    void highestEarlierCounter() {
        FormsResult<Long> unreadable = FormsResult.of(FormsOutcome.INVALID, "counter");
        RunningNumbers.Earlier first = () -> FormsResult.ok(7L);
        RunningNumbers.Earlier without = () -> FormsResult.ok(0L);
        RunningNumbers.Earlier negative = () -> FormsResult.ok(-1L);

        assertAll(
                () -> assertEquals(FormsResult.ok(7L), RunningNumbers.highest(List.of(first, without)).counter(),
                        "a later repository without an entry does not restart the numbers"),
                () -> assertEquals(FormsResult.ok(0L), RunningNumbers.highest(List.of()).counter(), "no reading"),
                () -> assertEquals(unreadable, RunningNumbers.highest(List.of(first, () -> unreadable)).counter(),
                        "a reading that failed"),
                () -> assertEquals(FormsResult.ok(-1L), RunningNumbers.highest(List.of(negative, first)).counter(),
                        "a negative counter, which the save then refuses"));
    }

    @Test
    @DisplayName("GDR-FORMS-8: link targets refuse the documents of an alias passed under another alias")
    void documentsUnderAnotherAlias(@Remote LocalRemote remote) {
        seedMain(remote);
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
        try (var site = site(entry, NUMBERED, "clone")) {
            var documents = Map.of("other", value(AliasDocuments.of(registry, ALIAS, Map.of(entry, site.index()))));
            var kinds = kinds(registry, NUMBERED);
            CatalogResolver catalogs = (_, _) -> StoreResult.ok(Boolean.FALSE);

            assertThrows(IllegalArgumentException.class, () -> new LinkTargets(kinds, documents, catalogs));
        }
    }
}
