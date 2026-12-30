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
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.AliasDocuments;
import de.cuioss.git.document.store.Caller;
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
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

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

    /** The day the alias rolls over; {@code NOW} of the fixtures lies after it. */
    private static final LocalDate ROLLOVER = LocalDate.parse("2026-07-01");

    private static final Caller CLOSER = TestPersons.caller("p-author");

    private static final String ENTRIES = "refs/heads/entries";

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
        return wired(site, links, definition -> earlier == null ? definition : definition.continuing(earlier));
    }

    /** The transitions of a site over its definition as a test wires it. */
    private static DocumentTransitions wired(Site site, LinkTargets links,
            UnaryOperator<DocumentTransitions.Definition> wiring) {
        return new DocumentTransitions(site.writer(), site.bare(), wiring.apply(definition(site.kind())), links,
                TestPersons.DIRECTORY, VERIFY_EVERY);
    }

    private static DocumentTransitions.Definition definition(Kind kind) {
        return defined(kind, schema(), Workflow.defaultWorkflow(),
                kind.isNumbered() ? null
                        : Objects.requireNonNull(DocumentTemplate
                        .parse(TEMPLATE_FILE, bytes("= {{title}}\nOwner: {{owner}}\n")).value()));
    }

    /** Closes the running numbers of the kind of a site, as an application does when its alias rolls over. */
    private static FormsResult<Long> close(Site site) {
        return close(site, UnaryOperator.identity());
    }

    /** Closes the running numbers of the kind of a site over its definition as a test wires it. */
    private static FormsResult<Long> close(Site site, UnaryOperator<DocumentTransitions.Definition> wiring) {
        return RunningNumbers.close(site.writer(), wiring.apply(definition(site.kind())), CLOSER, ATTESTATION);
    }

    /** The two entries of an alias that rolled over, the earlier one below a path. */
    private record Rolled(StoreRepository start, StoreRepository next, RepositoryRegistry registry) {

        static Rolled of(LocalRemote earlier, LocalRemote later, String earlierPath) {
            seedMain(earlier);
            seedMain(later);
            var start = new StoreRepository(ALIAS, earlier.uri().toString(), earlierPath, "internal", null, null);
            var next = new StoreRepository(ALIAS, later.uri().toString(), "", "internal", null, ROLLOVER);
            return new Rolled(start, next, value(RepositoryRegistry.of(List.of(start, next),
                    RemotePolicy.localOnly())));
        }
    }

    /** A clock that answers its instants in turn and the last one from then on. */
    private static Clock stepping(Instant... instants) {
        var remaining = new ArrayDeque<>(List.of(instants));
        return new Clock() {

            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return remaining.size() > 1 ? remaining.remove() : remaining.element();
            }
        };
    }

    /** Every reference of a repository with the object it points at. */
    private static Map<String, String> references(Repository repository) throws IOException {
        Map<String, String> references = new TreeMap<>();
        for (Ref reference : repository.getRefDatabase().getRefs()) {
            references.put(reference.getName(), String.valueOf(reference.getObjectId()));
        }
        return references;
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
            var closedAt = close(old);
            var currentTransitions = transitions(current, links,
                    RunningNumbers.earlier(old.bare(), old.kind()));
            var approved = oldTransitions.perform(TestPersons.caller("p-reviewer"), ATTESTATION, first, "approve",
                    DocumentTransitions.Change.of(List.of(), "Approve"));

            var third = performed(submit(current, currentTransitions, ALIAS + "/entry/" + first.id()));
            var fourth = performed(submit(current, currentTransitions, ALIAS + "/entry/" + third.id()));
            var dangling = submit(current, currentTransitions, ALIAS + "/entry/R-009");

            assertAll("the rollover",
                    () -> assertEquals(Set.of(next), Set.of(registry.current(ALIAS, NOW).orElseThrow()),
                            "the later repository takes the new entries"),
                    () -> assertEquals(FormsResult.ok(2L), closedAt, "the earlier repository is closed at its counter"),
                    () -> assertEquals("2\n", files(earlier.repository(), ENTRIES)
                            .get("isms/entries/" + DocumentLayout.CLOSED_FILE), "which its collection branch records"),
                    () -> assertEquals(first, performed(approved),
                            "an entry of the closed repository keeps its transitions"),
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
    @DisplayName("GDR-FORMS-24: once the later repository allocated its first number, a first transition of a draft "
            + "in the earlier one is refused, nothing is written and no number exists twice")
    void earlierRepositoryAllocatesNoNumberAfterTheLaterOne(@Remote LocalRemote earlier, @Remote LocalRemote later)
            throws Exception {
        var rolled = Rolled.of(earlier, later, "isms");
        try (var old = site(rolled.start(), NUMBERED, "earlier"); var current = site(rolled.next(), NUMBERED, "later")) {
            var links = links(rolled.registry(), NUMBERED, old, current);
            // the earlier instance is wired as before the rollover: no registry, no restart
            var oldTransitions = transitions(old, links, null);
            var first = performed(submit(old, oldTransitions, null));
            var closedAt = close(old);
            var second = performed(submit(current,
                    transitions(current, links, RunningNumbers.earlier(old.bare(), old.kind())), null));
            var branchBefore = tip(earlier.repository(), ENTRIES);
            var referencesBefore = references(earlier.repository());
            var cloneBefore = references(old.bare());

            var late = submit(old, oldTransitions, null);

            assertAll(
                    () -> assertEquals(FormsResult.ok(1L), closedAt, "the earlier repository is closed at its counter"),
                    () -> assertEquals(List.of("R-001", "R-002"), List.of(first.id(), second.id()),
                            "the later repository continues after the earlier one"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), late.outcome(),
                            "the earlier repository allocates no number"),
                    () -> assertEquals(Optional.of("isms/entries/.counter" + TransitionStep.CLOSED), late.detail(),
                            "the detail names the counter and the rule"),
                    () -> assertEquals(branchBefore, tip(earlier.repository(), ENTRIES),
                            "nothing is written to the collection branch of the earlier repository"),
                    () -> assertEquals(referencesBefore, references(earlier.repository()),
                            "nor to another reference of it"),
                    () -> assertEquals(cloneBefore, references(old.bare()),
                            "and the clone of the instance keeps its references: no draft of the refused entry"),
                    () -> assertFalse(files(earlier.repository(), ENTRIES)
                                    .containsKey("isms/entries/R-002/" + DocumentLayout.DOCUMENT_FILE),
                            "the number of the later repository is not given a second time"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: an earlier counter read from a clone that was not fetched since the earlier "
            + "repository went on refuses the first entry of the later repository")
    void earlierCounterOfACloneNotFetched(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "");
        // two clones of the earlier repository: one writes, the later repository reads the counter from the other
        try (var old = site(rolled.start(), NUMBERED, "earlier");
             var unfetched = site(rolled.start(), NUMBERED, "unfetched");
             var current = site(rolled.next(), NUMBERED, "later")) {
            var links = links(rolled.registry(), NUMBERED, old, current);
            var reading = RunningNumbers.earlier(unfetched.bare(), unfetched.kind());
            var currentTransitions = transitions(current, links, reading);
            var first = performed(submit(old, transitions(old, links, null), null));
            // the clone the later repository reads holds the counter 1 and no closing record
            value(unfetched.writer().fetch());

            var notClosed = submit(current, currentTransitions, null);
            var went = performed(submit(old, transitions(old, links, null), null));
            var closedAt = close(old);
            var stale = reading.counter();
            var notFetched = submit(current, currentTransitions, null);
            var unwritten = tip(later.repository(), ENTRIES);
            value(unfetched.writer().fetch());
            var third = submit(current, currentTransitions, null);

            assertAll(
                    () -> assertEquals(List.of("R-001", "R-002"), List.of(first.id(), went.id()),
                            "the earlier repository went on after the clone was fetched"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), notClosed.outcome(),
                            () -> "while the earlier repository is not closed the first entry is refused: "
                                    + notClosed.detail()),
                    () -> assertEquals(FormsResult.ok(2L), closedAt, "the earlier repository is closed"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), stale.outcome(),
                            "the clone that was not fetched since gives no counter, not the 1 it holds"),
                    () -> assertEquals(RunningNumbers.NOT_CLOSED, stale.detail()),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), notFetched.outcome(),
                            () -> "so the first entry is refused: " + notFetched.detail()),
                    () -> assertNull(unwritten, "nothing is written to the later repository"),
                    () -> assertEquals("R-003", performed(third).id(),
                            "the fetched clone answers the counter the repository was closed at"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: with the registry, a repository allocates a number only while it is the one its alias "
            + "writes new documents to")
    void registryDecidesWhichRepositoryAllocates(@Remote LocalRemote earlier, @Remote LocalRemote later)
            throws Exception {
        var rolled = Rolled.of(earlier, later, "isms");
        var before = Clock.fixed(ROLLOVER.atStartOfDay(ZoneOffset.UTC).toInstant().minusSeconds(1), ZoneOffset.UTC);
        var after = Clock.fixed(NOW, ZoneOffset.UTC);
        try (var old = site(rolled.start(), NUMBERED, "earlier"); var current = site(rolled.next(), NUMBERED, "later")) {
            var links = links(rolled.registry(), NUMBERED, old, current);

            var early = submit(current, wired(current, links, definition -> definition
                    .within(rolled.registry(), rolled.next(), before).continuing(() -> FormsResult.ok(0L))), null);
            var first = submit(old, wired(old, links,
                    definition -> definition.within(rolled.registry(), rolled.start(), before)), null);
            var branchBefore = tip(earlier.repository(), ENTRIES);
            var cloneBefore = references(old.bare());
            var late = submit(old, wired(old, links,
                    definition -> definition.within(rolled.registry(), rolled.start(), after)), null);
            var restarted = submit(current, wired(current, links,
                    definition -> definition.within(rolled.registry(), rolled.next(), after)), null);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), early.outcome(),
                            "before the day of the rollover the later repository allocates nothing"),
                    () -> assertEquals(Optional.of("entries/.counter" + TransitionStep.NOT_CURRENT), early.detail()),
                    () -> assertEquals("R-001", performed(first).id(), "and the earlier one does"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), late.outcome(),
                            "from that day on the earlier repository allocates nothing"),
                    () -> assertEquals(Optional.of("isms/entries/.counter" + TransitionStep.NOT_CURRENT),
                            late.detail()),
                    () -> assertEquals(branchBefore, tip(earlier.repository(), ENTRIES), "and writes nothing"),
                    () -> assertEquals(cloneBefore, references(old.bare()), "no draft either"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), restarted.outcome(),
                            "a later repository that was given no earlier counter does not start at 1 again"),
                    () -> assertEquals(Optional.of("entries/.counter" + TransitionStep.NO_EARLIER),
                            restarted.detail()),
                    () -> assertNull(tip(later.repository(), ENTRIES), "nothing is written to the later repository"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a definition is used within the entry of the registry its kind lies in, with the "
            + "writer of that entry")
    void definitionWithinAnotherEntry(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "isms");
        var elsewhere = new StoreRepository("other", later.uri().toString(), "isms", "internal", null, null);
        var unlisted = new StoreRepository(ALIAS, later.uri().toString(), "isms", "internal", null, null);
        var registry = rolled.registry();
        try (var old = site(rolled.start(), NUMBERED, "earlier"); var current = site(rolled.next(), NUMBERED, "later")) {
            var links = links(registry, NUMBERED, old, current);
            var placed = definition(old.kind());
            var perDocument = definition(PER_DOCUMENT);
            var start = rolled.start();
            var next = rolled.next();
            UnaryOperator<DocumentTransitions.Definition> withinStart = definition -> definition.within(registry,
                    start);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> perDocument.within(registry, start),
                            "a per-document kind has no running numbers"),
                    () -> assertThrows(IllegalArgumentException.class, () -> placed.within(registry, elsewhere),
                            "an entry of another alias"),
                    () -> assertThrows(IllegalArgumentException.class, () -> placed.within(registry, next),
                            "an entry of another path"),
                    () -> assertThrows(IllegalArgumentException.class, () -> placed.within(registry, unlisted),
                            "an entry the registry does not hold"),
                    () -> assertThrows(IllegalArgumentException.class, () -> wired(current, links, _ -> placed
                            .within(registry, start)), "a writer of another entry than the definition's"),
                    () -> assertNotNull(wired(old, links, withinStart), "the writer of the entry"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: two repositories of an alias at one path are told apart: a definition is not used "
            + "with the writer of the other one, for a transition or for the closing")
    void definitionWithinTheOtherRepositoryOfThePath(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "");
        var registry = rolled.registry();
        try (var old = site(rolled.start(), NUMBERED, "earlier"); var current = site(rolled.next(), NUMBERED, "later")) {
            var links = links(registry, NUMBERED, old, current);
            var ofTheEarlier = definition(old.kind()).within(registry, rolled.start());
            var ofTheLater = definition(current.kind()).within(registry, rolled.next());
            var earlierWriter = old.writer();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> wired(old, links, _ -> ofTheLater),
                            "the writer of the earlier repository with the entry of the later one"),
                    () -> assertThrows(IllegalArgumentException.class, () -> wired(current, links, _ -> ofTheEarlier),
                            "the writer of the later repository with the entry of the earlier one"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RunningNumbers.close(earlierWriter, ofTheLater, CLOSER, ATTESTATION),
                            "a closing with the entry of the other repository"),
                    () -> assertNull(tip(earlier.repository(), ENTRIES), "which writes nothing"),
                    () -> assertNotNull(wired(old, links, _ -> ofTheEarlier), "each writer with its own entry"),
                    () -> assertNotNull(wired(current, links, _ -> ofTheLater)));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: after two rollovers the numbers continue after the highest one of the alias, also "
            + "when the repository in between allocated none: it is closed at the counter it continued")
    void numbersContinueAcrossTwoRollovers(@Remote LocalRemote first, @Remote LocalRemote second,
            @Remote LocalRemote third) {
        seedMain(first);
        seedMain(second);
        seedMain(third);
        var start = new StoreRepository(ALIAS, first.uri().toString(), "", "internal", null, null);
        var middle = new StoreRepository(ALIAS, second.uri().toString(), "", "internal", null, ROLLOVER);
        var last = new StoreRepository(ALIAS, third.uri().toString(), "", "internal", null, ROLLOVER.plusMonths(1));
        var registry = value(RepositoryRegistry.of(List.of(start, middle, last), RemotePolicy.localOnly()));
        var now = Clock.fixed(NOW, ZoneOffset.UTC);
        try (var old = site(start, NUMBERED, "first"); var between = site(middle, NUMBERED, "second");
             var current = site(last, NUMBERED, "third")) {
            var links = links(registry, NUMBERED, old, between, current);
            performed(submit(old, transitions(old, links, null), null));
            performed(submit(old, transitions(old, links, null), null));
            var ofTheFirst = RunningNumbers.earlier(old.bare(), old.kind());
            var ofTheSecond = RunningNumbers.earlier(between.bare(), between.kind());

            var beforeTheFirstIsClosed = close(between,
                    definition -> definition.within(registry, middle, now).continuing(ofTheFirst));
            var closedFirst = close(old, definition -> definition.within(registry, start, now));
            var withoutTheEarlier = close(between, definition -> definition.within(registry, middle, now));
            var unwritten = tip(second.repository(), ENTRIES);
            var closedSecond = close(between,
                    definition -> definition.within(registry, middle, now).continuing(ofTheFirst));
            var entry = submit(current, wired(current, links,
                    definition -> definition.within(registry, last, now).continuing(ofTheSecond)), null);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), beforeTheFirstIsClosed.outcome(),
                            "a repository is not closed while the counter it continues cannot be read"),
                    () -> assertEquals("entries/.counter" + RunningNumbers.UNREADABLE_EARLIER,
                            beforeTheFirstIsClosed.detail()),
                    () -> assertEquals(FormsResult.ok(2L), closedFirst, "the first repository is closed at 2"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), withoutTheEarlier.outcome(),
                            "a repository that continues an earlier one is not closed without its counter"),
                    () -> assertEquals("entries/.counter" + TransitionStep.NO_EARLIER, withoutTheEarlier.detail()),
                    () -> assertNull(unwritten, "and nothing is written"),
                    () -> assertEquals(FormsResult.ok(2L), closedSecond,
                            "the repository in between allocated none and is closed at the counter of the alias"),
                    () -> assertEquals(FormsResult.ok(2L), ofTheSecond.counter(), "which a later one reads"),
                    () -> assertEquals("R-003", performed(entry).id(), "so no number is given a second time"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a closing that was not saved and whose draft cannot be discarded says so in the log "
            + "and names no path, pseudonym or value")
    void closingDraftThatIsNotDiscarded(@Remote LocalRemote remote) {
        seedMain(remote);
        var counted = commit(remote.repository(), ENTRIES, Map.of("entries/.counter", bytes("3\n")));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        var closer = TestPersons.caller("p-closer");
        try (var behind = site(entry, NUMBERED, "behind")) {
            commit(remote.repository(), ENTRIES, Map.of("entries/.counter", bytes("many\n")), counted);
            // the draft and the save resolve the caller; the discard is then answered a text that is no pseudonym
            TestPersons.switchAfter(closer, 2, "no pseudonym");

            var closed = RunningNumbers.close(behind.writer(), definition(behind.kind()), closer, ATTESTATION);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), closed.outcome(),
                            "the call ends as the save did"),
                    () -> assertEquals(1,
                            behind.bare().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS).size(),
                            "the draft is left to the draft expiry"));
            LogAsserts.assertSingleLogMessagePresent(TestLogLevel.WARN,
                    GitFormsLogMessages.WARN.CLOSING_DRAFT_KEPT.format("MALFORMED"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "p-closer");
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, "entries/");
        } finally {
            TestPersons.forget(closer);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: with the registry, the repository that takes the new entries of its alias is not "
            + "closed")
    void closingTheCurrentRepository(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "");
        var registry = rolled.registry();
        var before = Clock.fixed(ROLLOVER.atStartOfDay(ZoneOffset.UTC).toInstant().minusSeconds(1), ZoneOffset.UTC);
        var after = Clock.fixed(NOW, ZoneOffset.UTC);
        try (var old = site(rolled.start(), NUMBERED, "earlier"); var current = site(rolled.next(), NUMBERED, "later")) {
            var tooEarly = close(old, definition -> definition.within(registry, rolled.start(), before));
            var theLater = close(current, definition -> definition.within(registry, rolled.next(), after)
                    .continuing(() -> FormsResult.ok(0L)));
            var unwritten = tip(earlier.repository(), ENTRIES);
            var closed = close(old, definition -> definition.within(registry, rolled.start(), after));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), tooEarly.outcome(),
                            "before the day of the rollover the earlier repository takes the new entries"),
                    () -> assertEquals(RunningNumbers.STILL_CURRENT, tooEarly.detail()),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), theLater.outcome(),
                            "from that day on the later one does"),
                    () -> assertEquals(RunningNumbers.STILL_CURRENT, theLater.detail()),
                    () -> assertNull(unwritten, "nothing is written to the earlier repository"),
                    () -> assertNull(tip(later.repository(), ENTRIES), "nor to the later one"),
                    () -> assertEquals(FormsResult.ok(0L), closed, "the earlier repository is closed after the day"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a closing asks on every attempt whether its repository takes the new entries: one "
            + "that reaches the day of the rollover between its check and its save writes nothing")
    void closingAcrossTheDayOfTheRollover(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "");
        var registry = rolled.registry();
        var day = ROLLOVER.atStartOfDay(ZoneOffset.UTC).toInstant();
        // the first reading is the check before the save, every later one an attempt of the save
        var crossing = stepping(day.minusSeconds(1), day);
        try (var current = site(rolled.next(), NUMBERED, "later")) {
            var closed = close(current, definition -> definition.within(registry, rolled.next(), crossing)
                    .continuing(() -> FormsResult.ok(0L)));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), closed.outcome(),
                            "the attempt meets the repository that takes the new entries"),
                    () -> assertEquals(RunningNumbers.STILL_CURRENT, closed.detail()),
                    () -> assertNull(tip(later.repository(), ENTRIES), "nothing is written"),
                    () -> assertEquals(List.of(),
                            current.bare().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS),
                            "and no draft of the closing is left"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a transition asks on every attempt whether its repository takes the new entries: one "
            + "that reaches the day of the rollover between its check and its save is refused and writes nothing to "
            + "the repository")
    void transitionAcrossTheDayOfTheRollover(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "");
        var day = ROLLOVER.atStartOfDay(ZoneOffset.UTC).toInstant();
        // the first reading is the check before the draft, every later one an attempt of the save
        var crossing = stepping(day.minusSeconds(1), day);
        try (var old = site(rolled.start(), NUMBERED, "earlier");
             var current = site(rolled.next(), NUMBERED, "later")) {
            var transitions = wired(old, links(rolled.registry(), NUMBERED, old, current),
                    definition -> definition.within(rolled.registry(), rolled.start(), crossing));

            var refused = submit(old, transitions, null);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the attempt meets a repository that no longer takes the new entries"),
                    () -> assertEquals(Optional.of("entries/.counter" + TransitionStep.NOT_CURRENT), refused.detail()),
                    () -> assertEquals(1, old.bare().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS).size(),
                            "the check before the draft let the transition through"),
                    () -> assertNull(tip(earlier.repository(), ENTRIES), "nothing is written to the repository"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a repository without a counter file is not closed by a definition that has neither "
            + "the registry nor an earlier counter: whether an earlier repository gave numbers is not known")
    void closingWithoutAKnownCounter(@Remote LocalRemote remote) {
        seedMain(remote);
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        try (var site = site(entry, NUMBERED, "clone")) {
            var closed = close(site);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), closed.outcome()),
                    () -> assertEquals("entries/.counter: missing file, and the definition has neither the registry "
                            + "nor an earlier counter", closed.detail(), "the detail names the counter and the rule"),
                    () -> assertNull(tip(remote.repository(), ENTRIES), "no closing record is written"),
                    () -> assertEquals(List.of(), site.bare().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS),
                            "and no draft of the closing is left"));
        }
    }

    @ParameterizedTest(name = "counter {0}")
    @ValueSource(longs = {0, 3})
    @DisplayName("GDR-FORMS-24: a repository that holds an entry with the next number of its counter is not closed: "
            + "the numbers went on beside the counter")
    void closingBehindTheEntries(long counter, @Remote LocalRemote earlier, @Remote LocalRemote later) {
        seedMain(earlier);
        var held = new LinkedHashMap<String, byte[]>();
        held.put("entries/R-00" + (counter + 1) + "/document.yaml", bytes("title: x\n"));
        if (counter > 0) {
            held.put("entries/.counter", bytes(counter + "\n"));
        }
        var written = commit(earlier.repository(), ENTRIES, held);
        var rolled = Rolled.of(earlier, later, "");
        try (var old = site(rolled.start(), NUMBERED, "earlier")) {
            var closed = close(old, definition -> definition.within(rolled.registry(), rolled.start(),
                    Clock.fixed(NOW, ZoneOffset.UTC)));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), closed.outcome()),
                    () -> assertEquals("entries/.counter: behind the entries of the collection", closed.detail()),
                    () -> assertEquals(written, tip(earlier.repository(), ENTRIES), "nothing is written"));
        }
    }

    static Stream<Arguments> closingsOfTheSecond() {
        return Stream.of(
                Arguments.of("neither", false, false, StoreOutcome.MALFORMED),
                Arguments.of("the registry", true, false, StoreOutcome.MALFORMED),
                Arguments.of("the earlier counter", false, true, null),
                Arguments.of("both", true, true, null));
    }

    @ParameterizedTest(name = "a definition with {0}")
    @MethodSource("closingsOfTheSecond")
    @DisplayName("GDR-FORMS-24: after two rollovers with no number in the second repository no number is given twice, "
            + "whatever definition closes the second one")
    void noNumberTwiceWhateverClosesTheSecond(String label, boolean withRegistry, boolean withEarlier,
            @Nullable StoreOutcome refusal, @Remote LocalRemote first, @Remote LocalRemote second,
            @Remote LocalRemote third) {
        seedMain(first);
        seedMain(second);
        seedMain(third);
        var start = new StoreRepository(ALIAS, first.uri().toString(), "", "internal", null, null);
        var middle = new StoreRepository(ALIAS, second.uri().toString(), "", "internal", null, ROLLOVER);
        var last = new StoreRepository(ALIAS, third.uri().toString(), "", "internal", null, ROLLOVER.plusMonths(1));
        var registry = value(RepositoryRegistry.of(List.of(start, middle, last), RemotePolicy.localOnly()));
        var now = Clock.fixed(NOW, ZoneOffset.UTC);
        try (var old = site(start, NUMBERED, "first"); var between = site(middle, NUMBERED, "second");
             var current = site(last, NUMBERED, "third")) {
            var links = links(registry, NUMBERED, old, between, current);
            var given = List.of(performed(submit(old, transitions(old, links, null), null)).id(),
                    performed(submit(old, transitions(old, links, null), null)).id());
            close(old);
            var ofTheFirst = RunningNumbers.earlier(old.bare(), old.kind());

            var closed = close(between, definition -> {
                var placed = withRegistry ? definition.within(registry, middle, now) : definition;
                return withEarlier ? placed.continuing(ofTheFirst) : placed;
            });
            var closingRecord = tip(second.repository(), ENTRIES);
            var entry = submit(current, transitions(current, links,
                    RunningNumbers.earlier(between.bare(), between.kind())), null);

            assertAll(label,
                    () -> assertEquals(List.of("R-001", "R-002"), given, "the numbers of the first repository"),
                    () -> assertEquals(refusal == null ? FormsOutcome.OK : new FormsResult.PassedOn(refusal),
                            closed.outcome(), () -> "the closing: " + closed.detail()),
                    () -> assertEquals(refusal == null, closingRecord != null,
                            "the second repository holds a closing record only when it was closed"),
                    () -> assertEquals(refusal == null ? "R-003" : null,
                            entry instanceof DocumentTransitions.Result.Performed performed ? performed.key().id()
                                    : null, () -> "the first entry of the third repository: " + entry.detail()));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a kind that lies at another path than the writer closes nothing, also without the "
            + "registry")
    void closingWithAKindOfAnotherPath(@Remote LocalRemote remote) {
        seedMain(remote);
        var counted = commit(remote.repository(), ENTRIES, Map.of("isms/entries/.counter", bytes("3\n")));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "isms", "internal", null, null);
        try (var site = site(entry, NUMBERED, "clone")) {
            var writer = site.writer();
            var atTheRoot = definition(NUMBERED);
            var cloneBefore = references(site.bare());

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RunningNumbers.close(writer, atTheRoot, CLOSER, ATTESTATION)),
                    () -> assertEquals(counted, tip(remote.repository(), ENTRIES), "nothing is written"),
                    () -> assertEquals(cloneBefore, references(site.bare()), "and no draft is left"),
                    () -> assertEquals(FormsResult.ok(3L), close(site), "the kind at the path of the writer closes"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: an instance whose clone predates the first entry of the later repository and that "
            + "reads no earlier counter is given the number the repository gives")
    void clonePredatesTheFirstEntry(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "");
        var now = Clock.fixed(NOW, ZoneOffset.UTC);
        RunningNumbers.Earlier unreadable = () -> FormsResult.of(FormsOutcome.INVALID, "counter");
        try (var old = site(rolled.start(), NUMBERED, "earlier"); var current = site(rolled.next(), NUMBERED, "later");
             var behind = site(rolled.next(), NUMBERED, "behind"); var other = site(rolled.next(), NUMBERED, "other")) {
            var links = links(rolled.registry(), NUMBERED, old, current);
            var notYet = submit(behind, transitions(behind, links, unreadable), null);
            var first = performed(submit(current, transitions(current, links, () -> FormsResult.ok(4L)), null));

            var second = submit(behind, transitions(behind, links, unreadable), null);
            var third = submit(other, wired(other, links,
                    definition -> definition.within(rolled.registry(), rolled.next(), now)), null);

            assertAll(
                    () -> assertEquals(FormsOutcome.INVALID, notYet.outcome(),
                            "before the first entry the counter is needed"),
                    () -> assertEquals("R-005", first.id(), "the first entry of the later repository"),
                    () -> assertEquals("R-006", performed(second).id(), "an unreadable earlier counter"),
                    () -> assertEquals("R-007", performed(third).id(), "no earlier counter"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: an I/O failure an earlier counter throws ends the first entry as the passed-on FAILED "
            + "without its message, and is no failure once the repository has a counter of its own")
    void earlierCounterThatThrows(@Remote LocalRemote earlier, @Remote LocalRemote later) throws Exception {
        var rolled = Rolled.of(earlier, later, "");
        RunningNumbers.Earlier throwing = () -> {
            throw new UncheckedIOException(new IOException("a secret"));
        };
        try (var old = site(rolled.start(), NUMBERED, "earlier"); var current = site(rolled.next(), NUMBERED, "later");
             var behind = site(rolled.next(), NUMBERED, "behind")) {
            var links = links(rolled.registry(), NUMBERED, old, current);

            var failed = submit(behind, transitions(behind, links, throwing), null);
            var drafts = behind.bare().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS);
            performed(submit(current, transitions(current, links, () -> FormsResult.ok(4L)), null));
            var second = submit(behind, transitions(behind, links, throwing), null);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                            failed.outcome()),
                    () -> assertEquals(Optional.of(ENTRIES + ": step: java.io.UncheckedIOException"), failed.detail()),
                    () -> assertEquals(List.of(), drafts, "no draft is written"),
                    () -> assertEquals("R-006", performed(second).id(), "decided again after a fetch"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a first entry whose earlier counter is missing ends as the fetch that is to decide it "
            + "when the remote cannot be reached, and writes no draft")
    void firstEntryWithoutTheRemote(@Remote LocalRemote earlier, @Remote LocalRemote later) throws Exception {
        var rolled = Rolled.of(earlier, later, "");
        try (var old = site(rolled.start(), NUMBERED, "earlier");
             var current = site(rolled.next(), NUMBERED, "later")) {
            var transitions = transitions(current, links(rolled.registry(), NUMBERED, old, current),
                    () -> FormsResult.of(FormsOutcome.INVALID, "counter"));
            var remote = later.repository().getDirectory().toPath();
            var away = remote.resolveSibling(remote.getFileName() + "-away");
            Files.move(remote, away);
            try {
                var fetched = current.writer().fetch();

                var refused = submit(current, transitions, null);

                assertAll(
                        () -> assertFalse(fetched.isOk(), "the remote is gone"),
                        () -> assertEquals(new FormsResult.PassedOn(fetched.outcome()), refused.outcome()),
                        () -> assertEquals(List.of(),
                                current.bare().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS)));
            } finally {
                Files.move(away, remote);
            }
        }
    }

    @Test
    @DisplayName("GDR-STORE-31, GDR-FORMS-11: the listing for the retention names the collection of a directory "
            + "without its document file, which the index entry of the kind leaves out")
    void listingOfADirectoryWithoutItsDocument(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = RunningNumbers.newKey(PER_DOCUMENT);
        commit(remote.repository(), StoreReferences.target(key),
                Map.of("items/" + key.id() + "/narrative/scope.adoc", bytes("text\n")));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
        try (var site = site(entry, PER_DOCUMENT, "clone");
             var index = value(StoreIndex.open(site.writer(), Map.of(PER_DOCUMENT.documentCollection(),
                     DocumentIndex.contributor(definition(PER_DOCUMENT)))))) {
            var listed = value(value(AliasDocuments.of(registry, ALIAS, Map.of(entry, index))).documents());

            assertEquals(List.of(new AliasDocuments.RepositoryDocuments(entry, null, List.of(), List.of("items"))),
                    listed);
        }
    }

    static Stream<Arguments> directories() {
        return Stream.of(
                Arguments.of("the counter", Map.of("entries/.counter/file", "3\n"), RunningNumbers.NO_COUNTER_FILE),
                Arguments.of("the closing record", Map.of("entries/.counter", "3\n", "entries/.closed/file", "3\n"),
                        RunningNumbers.NO_CLOSING_RECORD));
    }

    @ParameterizedTest(name = "a directory at the path of {0}")
    @MethodSource("directories")
    @DisplayName("GDR-FORMS-24, GDR-FORMS-9: a directory at the path of the counter or of the closing record is no "
            + "missing file: no number is allocated, the repository is not closed and nothing is written")
    void directoryWhereAFileBelongs(String label, Map<String, String> files, String detail,
            @Remote LocalRemote remote) throws Exception {
        seedMain(remote);
        Map<String, byte[]> content = new LinkedHashMap<>();
        files.forEach((path, text) -> content.put(path, bytes(text)));
        var held = commit(remote.repository(), ENTRIES, content);
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
        try (var site = site(entry, NUMBERED, "clone")) {
            var cloneBefore = references(site.bare());

            var submitted = submit(site, transitions(site, links(registry, NUMBERED, site), null), null);
            var closed = close(site);

            assertAll(label,
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), submitted.outcome(),
                            "no number is allocated"),
                    () -> assertEquals(Optional.of(detail), submitted.detail(), "the detail names the rule"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), closed.outcome(),
                            "the repository is not closed"),
                    () -> assertEquals(detail, closed.detail()),
                    () -> assertEquals(held, tip(remote.repository(), ENTRIES), "nothing is written"),
                    () -> assertEquals(cloneBefore, references(site.bare()), "and no draft is left"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a closing that cannot write its record ends as a result and leaves no draft: a "
            + "caller the directory does not know, a directory at the path of the record")
    void closingThatWritesNothing(@Remote LocalRemote remote) {
        seedMain(remote);
        var counted = commit(remote.repository(), ENTRIES, Map.of("entries/.counter", bytes("3\n")));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        try (var behind = site(entry, NUMBERED, "behind")) {
            var writer = behind.writer();
            var definition = definition(behind.kind());
            var stranger = Caller.of("another-authority", "nobody");

            var unknown = RunningNumbers.close(writer, definition, stranger, ATTESTATION);
            // the remote moves on after the clone was made: the attempt meets a directory where the record goes
            var moved = commit(remote.repository(), ENTRIES, Map.of("entries/.counter", bytes("3\n"),
                    "entries/.closed/file", bytes("3\n")), counted);
            var conflicting = close(behind);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.UNAVAILABLE), unknown.outcome(),
                            "a caller the directory resolves no pseudonym for closes nothing"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), conflicting.outcome(),
                            "a directory at the path of the closing record is no record"),
                    () -> assertEquals(RunningNumbers.NO_CLOSING_RECORD, conflicting.detail()),
                    () -> assertEquals(moved, tip(remote.repository(), ENTRIES), "nothing is written"),
                    () -> assertEquals(List.of(),
                            behind.bare().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS),
                            "and no draft of a closing is left"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: closing writes one commit; a second call and one from a clone that was not fetched "
            + "answer the counter the repository was closed at and write nothing")
    void closingIsRepeatable(@Remote LocalRemote remote) {
        seedMain(remote);
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
        try (var site = site(entry, NUMBERED, "clone"); var other = site(entry, NUMBERED, "other");
             var stale = site(entry, NUMBERED, "stale")) {
            var transitions = transitions(site, links(registry, NUMBERED, site), null);
            var staleTransitions = transitions(stale, links(registry, NUMBERED, stale), null);
            performed(submit(site, transitions, null));
            var tipBefore = tip(remote.repository(), ENTRIES);
            var filesBefore = files(remote.repository(), ENTRIES);

            var closed = close(site);
            var tipClosed = tip(remote.repository(), ENTRIES);
            var filesClosed = files(remote.repository(), ENTRIES);
            var again = close(site);
            var fromAnotherClone = close(other);
            var refused = submit(site, transitions, null);
            var fromAStaleClone = submit(stale, staleTransitions, null);

            assertAll(
                    () -> assertEquals(FormsResult.ok(1L), closed, "the counter the repository is closed at"),
                    () -> assertNotEquals(tipBefore, tipClosed, "one commit on the collection branch"),
                    () -> assertEquals(Map.of("entries/" + DocumentLayout.CLOSED_FILE, "1\n"),
                            changed(filesBefore, filesClosed), "which writes the closing record alone"),
                    () -> assertEquals(FormsResult.ok(1L), again, "a second call answers it"),
                    () -> assertEquals(FormsResult.ok(1L), fromAnotherClone,
                            "and so does a call from a clone that was not fetched since"),
                    () -> assertEquals(tipClosed, tip(remote.repository(), ENTRIES), "neither writes a commit"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), refused.outcome(),
                            "the closed repository allocates no number"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), fromAStaleClone.outcome(),
                            "nor does an instance whose clone was not fetched since: the attempt of its save, which "
                                    + "meets the closing record, is refused"),
                    () -> assertEquals(Optional.of("entries/.counter" + TransitionStep.CLOSED),
                            fromAStaleClone.detail()),
                    () -> assertEquals(FormsResult.ok(1L), RunningNumbers.earlier(site.bare(), NUMBERED).counter(),
                            "and its counter is the one a later repository continues after"));
        }
    }

    /** The files of a tree that another tree does not hold with the same content, by path. */
    private static Map<String, String> changed(Map<String, String> before, Map<String, String> after) {
        Map<String, String> changed = new LinkedHashMap<>(after);
        changed.entrySet().removeIf(file -> file.getValue().equals(before.get(file.getKey())));
        return changed;
    }

    @Test
    @DisplayName("GDR-FORMS-24: the repository an alias starts with is closed at 0 when it allocated no number, and a "
            + "per-document kind has no running numbers to close or to read")
    void closingDefaults(@Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "");
        try (var site = site(rolled.start(), NUMBERED, "clone")) {
            var clone = site.bare();
            var writer = site.writer();
            var perDocument = definition(PER_DOCUMENT);
            var notClosed = RunningNumbers.earlier(clone, NUMBERED).counter();

            var closed = close(site, definition -> definition.within(rolled.registry(), rolled.start(),
                    Clock.fixed(NOW, ZoneOffset.UTC)));

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), notClosed.outcome(),
                            "a repository that is not closed gives no counter"),
                    () -> assertEquals(RunningNumbers.NOT_CLOSED, notClosed.detail()),
                    () -> assertEquals(FormsResult.ok(0L), closed),
                    () -> assertEquals(FormsResult.ok(0L), RunningNumbers.earlier(clone, NUMBERED).counter(),
                            "a closed repository without a counter reads as 0"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RunningNumbers.close(writer, perDocument, CLOSER, ATTESTATION)),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RunningNumbers.earlier(clone, PER_DOCUMENT)));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24: a counter that is none is not closed, neither one the clone holds nor one the "
            + "repository received since")
    void closingAnUnreadableCounter(@Remote LocalRemote remote) {
        seedMain(remote);
        var counted = commit(remote.repository(), ENTRIES, Map.of("entries/.counter", bytes("3\n")));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        try (var behind = site(entry, NUMBERED, "behind")) {
            // the remote moves on after the first clone was made: its closing reads the counter on its attempt
            var moved = commit(remote.repository(), ENTRIES, Map.of("entries/.counter", bytes("many\n")), counted);
            FormsResult<Long> inTheClone;
            try (var site = site(entry, NUMBERED, "clone")) {
                inTheClone = close(site);
            }
            var onTheAttempt = close(behind);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), inTheClone.outcome(),
                            "a counter the clone holds that is none"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), onTheAttempt.outcome(),
                            "a counter the attempt fetches that is none"),
                    () -> assertNotNull(onTheAttempt.detail(), "the rule of the counter file"),
                    () -> assertEquals(inTheClone.detail(), onTheAttempt.detail(), "the same for both"),
                    () -> assertEquals(moved, tip(remote.repository(), ENTRIES), "nothing is written"),
                    () -> assertEquals(List.of(),
                            behind.bare().getRefDatabase().getRefsByPrefix(StoreReferences.DRAFTS),
                            "and no draft of the closing is left"));
        }
    }

    static Stream<Arguments> unreadableEarlier() {
        return Stream.of(
                Arguments.of("a counter file that is no counter", Map.of("entries/.counter", "many\n",
                        "entries/.closed", "3\n"), null),
                Arguments.of("a directory at the counter path", Map.of("entries/.counter/file", "1\n",
                        "entries/.closed", "1\n"), RunningNumbers.NO_COUNTER_FILE),
                Arguments.of("a closing record that is no counter", Map.of("entries/.counter", "3\n",
                        "entries/.closed", "many\n"), RunningNumbers.NO_CLOSING_RECORD),
                Arguments.of("a directory at the path of the closing record", Map.of("entries/.counter", "3\n",
                        "entries/.closed/file", "3\n"), RunningNumbers.NO_CLOSING_RECORD),
                Arguments.of("a counter beyond the one the repository was closed at", Map.of("entries/.counter",
                        "4\n", "entries/.closed", "3\n"), RunningNumbers.DIFFERS));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadableEarlier")
    @DisplayName("GDR-FORMS-24: an earlier counter that cannot be read refuses the first entry of the later repository")
    void unreadableEarlierCounter(String label, Map<String, String> files, @Nullable String detail,
            @Remote LocalRemote earlier, @Remote LocalRemote later) {
        var rolled = Rolled.of(earlier, later, "");
        Map<String, byte[]> content = new LinkedHashMap<>();
        files.forEach((path, text) -> content.put(path, bytes(text)));
        commit(earlier.repository(), ENTRIES, content);
        try (var old = site(rolled.start(), NUMBERED, "earlier"); var current = site(rolled.next(), NUMBERED, "later")) {
            var links = links(rolled.registry(), NUMBERED, old, current);
            var reading = RunningNumbers.earlier(old.bare(), old.kind());

            var refused = submit(current, transitions(current, links, reading), null);
            var passed = submit(current, transitions(current, links, () -> FormsResult.ok(41L)), null);

            assertAll(label,
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED),
                            reading.counter().outcome()),
                    () -> assertEquals(detail == null ? reading.counter().detail() : detail,
                            reading.counter().detail(), "the detail names the rule"),
                    () -> assertEquals(reading.counter().outcome(), refused.outcome(), "the save is refused with it"),
                    () -> assertEquals("R-042", performed(passed).id(), "a counter of the application continues too"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-24, GDR-STORE-26: an earlier collection branch behind its fetched tip gives no counter")
    void earlierCounterBehindItsFetchedTip(@Remote LocalRemote remote) {
        seedMain(remote);
        commit(remote.repository(), ENTRIES, Map.of("entries/.counter", bytes("3\n"), "entries/.closed",
                bytes("3\n")));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), "", "internal", null, null);
        try (var site = site(entry, NUMBERED, "clone")) {
            var current = RunningNumbers.earlier(site.bare(), NUMBERED).counter();
            // what a hold leaves: the fetched tip holds a later counter than the branch of the clone
            commit(site.bare(), StoreReferences.fetched(ENTRIES),
                    Map.of("entries/.counter", bytes("7\n")));

            var behind = RunningNumbers.earlier(site.bare(), NUMBERED).counter();

            assertAll(
                    () -> assertEquals(FormsResult.ok(3L), current, "the branch at its fetched tip"),
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), behind.outcome()),
                    () -> assertEquals("counter: the branch is behind its fetched tip", behind.detail()));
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

    /**
     * A first entry that the later repository refuses for its earlier counter fetches before it answers. Without the
     * fetch for named branches that fetch ended at the fault of a branch the entry never reads.
     */
    @Test
    @DisplayName("GDR-STORE-26: the fetch before a refused first entry ends at a fault of the branches of the entry, "
            + "naming it, and at no fault of another branch")
    void fetchForTheEarlierCounterEndsAtItsOwnBranches(@Remote LocalRemote earlier, @Remote LocalRemote later)
            throws Exception {
        var rolled = Rolled.of(earlier, later, "");
        try (var old = site(rolled.start(), NUMBERED, "earlier");
             var current = site(rolled.next(), NUMBERED, "later")) {
            var links = links(rolled.registry(), NUMBERED, old, current);
            var currentTransitions = transitions(current, links, RunningNumbers.earlier(old.bare(), old.kind()));
            performed(submit(old, transitions(old, links, null), null));
            var heads = current.writer().repository().getDirectory().toPath().resolve("refs/fetched/heads");
            var other = "x" + Ulid.next().toLowerCase(Locale.ROOT);
            var without = submit(current, currentTransitions, null);
            Files.createDirectories(heads);
            Files.writeString(heads.resolve(other), "");

            var fetched = current.writer().fetch();
            var besideTheFault = submit(current, currentTransitions, null);
            Files.writeString(heads.resolve("entries"), "");
            var atTheFault = submit(current, currentTransitions, null);

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.REFUSED), without.outcome(),
                            () -> "the control: the earlier repository is not closed: " + without.detail()),
                    () -> assertTrue(String.valueOf(fetched.detail()).startsWith("refs/heads/" + other + ": "),
                            () -> "the control: the fetch of every branch ends at the other branch: " + fetched),
                    () -> assertEquals(List.of(without.outcome(), without.detail()),
                            List.of(besideTheFault.outcome(), besideTheFault.detail()),
                            "the entry ends as without the fault"),
                    () -> assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(GitOutcome.FAILED)),
                            atTheFault.outcome(), () -> "a fault of the collection branch ends it: " + atTheFault),
                    () -> assertTrue(atTheFault.detail().orElse("").startsWith(ENTRIES + ": "),
                            () -> "naming the branch: " + atTheFault.detail()));
        }
    }
}
