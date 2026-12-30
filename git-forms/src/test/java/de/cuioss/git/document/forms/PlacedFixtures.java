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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.NOW;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.template;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToIntBiFunction;


import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.AliasDocuments;
import de.cuioss.git.document.store.RepositoryRegistry;
import de.cuioss.git.document.store.StoreConfiguration;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreProviders;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TechnicalUser;
import de.cuioss.git.document.testing.LocalRemote;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;

/**
 * What the tests of the versions of an alias with a path share (GDR-STORE-6, GDR-FORMS-20, GDR-FORMS-23): a writer
 * and the transitions of a kind below the path of its alias, the configuration directory of a main class, a run of a
 * main class, and a tag pushed onto the remote by another writer than the store.
 */
final class PlacedFixtures {

    /** The alias of the repository of the fixtures. */
    static final String ALIAS = "register";

    /** The path of the alias inside its repository. */
    static final String PATH = "isms";

    private PlacedFixtures() {
    }

    /** What a run of a main class printed and returned. */
    record Ran(int code, List<String> out, List<String> err) {
    }

    /** Runs a main class over its arguments and collects what it printed. */
    static Ran run(ToIntBiFunction<PrintStream, PrintStream> main) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int code;
        try (var outStream = new PrintStream(out, true, StandardCharsets.UTF_8);
             var errStream = new PrintStream(err, true, StandardCharsets.UTF_8)) {
            code = main.applyAsInt(outStream, errStream);
        }
        return new Ran(code, out.toString(StandardCharsets.UTF_8).lines().toList(),
                err.toString(StandardCharsets.UTF_8).lines().toList());
    }

    /**
     * Runs {@link VerifyFourEyes} and returns what it found: its findings without the line of its counts, and its
     * diagnostics without the note of a run that read no signature. A run that got as far as its counts printed both,
     * which is asserted here; {@link VerifyFourEyesCompletenessTest} holds the two lines themselves.
     */
    static Ran fourEyes(String... args) {
        return findings(run((out, err) -> VerifyFourEyes.run(args, out, err)));
    }

    /** What a run of {@link VerifyFourEyes} found, without the line of its counts and the note on signatures. */
    static Ran findings(Ran ran) {
        if (ran.out().isEmpty() || !ran.out().getFirst().matches("kinds=\\d+ versions=\\d+( left-out=\\d+)?")) {
            return ran;
        }
        List<String> diagnostics = new ArrayList<>(ran.err());
        assertTrue(diagnostics.remove(VerifyFourEyes.SIGNATURES_NOT_READ),
                () -> "a run without allowed signers says that it read no signature: " + ran.err());
        return new Ran(ran.code(), ran.out().subList(1, ran.out().size()), List.copyOf(diagnostics));
    }

    /** The kind of the fixtures of {@link DocumentTransitionsTest}, numbered or per document, below {@link #PATH}. */
    static Kind placed(boolean numbered) {
        return (numbered ? DocumentTransitionsTest.numbered() : DocumentTransitionsTest.perDocument()).at(PATH);
    }

    /** Opens the writer and the transitions of a kind below the path of its alias. */
    static Fixture open(Path temp, LocalRemote remote, Kind kind, TestWorkflow workflow) {
        return open(temp, remote, kind, workflow, new JGitRepositoryOperations(RemotePolicy.localOnly()));
    }

    /** Opens the writer and the transitions of a kind below the path of its alias over given operations. */
    static Fixture open(Path temp, LocalRemote remote, Kind kind, TestWorkflow workflow,
            RepositoryOperations operations) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 3));
        tree.put("drafts", Map.of("expiry", "P30D"));
        tree.put("fetch", Map.of("interval", "PT10M"));
        tree.put("signing", Map.of("key", "test-key"));
        var entry = new StoreRepository(ALIAS, remote.uri().toString(), kind.path(), "internal", null, null);
        var gitDir = temp.resolve("placed.git");
        var writer = value(StoreWriter.open(entry, gitDir,
                new TechnicalUser("store", null, new UsernamePasswordCredentialsProvider("store", "secret")),
                value(StoreConfiguration.from(tree, RemotePolicy.localOnly())), List.of(),
                new StoreProviders(new TestSigning(Integer.MAX_VALUE), TestPersons.DIRECTORY, null), operations,
                Clock.fixed(NOW, ZoneOffset.UTC)));
        try {
            Repository clone = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setMustExist(true).build();
            StoreIndex<Boolean> index = value(StoreIndex.open(writer,
                    Map.of(kind.documentCollection(), _ -> Boolean.TRUE)));
            var registry = value(RepositoryRegistry.of(List.of(entry), RemotePolicy.localOnly()));
            Path directory = Path.of(configuration(temp, "links", kind, IntegrityFixtures.WORKFLOW));
            var kinds = Objects.requireNonNull(KindConfiguration.fromDirectory(directory, registry).value());
            var documents = value(AliasDocuments.of(registry, ALIAS, Map.of(entry, index)));
            var links = new LinkTargets(kinds, Map.of(ALIAS, documents), DocumentTransitionsTest.CATALOG);
            var definition = defined(kind, schema(), workflow, kind.isNumbered() ? null : template());
            return new Fixture(writer, clone, new DocumentTransitions(writer, clone, definition, links,
                    TestPersons.DIRECTORY, DocumentTransitionsTest.VERIFY_EVERY), index);
        } catch (IOException e) {
            writer.close();
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Writes a configuration directory of a name with the one kind, its schema and a workflow, below the real path of
     * the directory.
     *
     * @param workflow the body of the unit of the workflow ({@link TestWorkflow#text})
     * @return the directory
     */
    static String configuration(Path temp, String name, Kind kind, String workflow) {
        try {
            Path directory = temp.toRealPath().resolve(name);
            Files.createDirectories(directory.resolve("schemas"));
            Files.createDirectories(directory.resolve("workflows"));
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
            Files.writeString(directory.resolve("schemas/item.schema.json"), DocumentTransitionsTest.SCHEMA);
            Files.writeString(directory.resolve("workflows/approval.yaml"), TestWorkflow.text(workflow));
            return directory.toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Writes a reference of the remote as a writer outside the store does, a pushed tag for example. */
    static void pushed(LocalRemote remote, String reference, String commitId) {
        try {
            RefUpdate update = remote.repository().updateRef(reference);
            update.setNewObjectId(ObjectId.fromString(commitId));
            update.setForceUpdate(true);
            update.update();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The git directory of the remote, as a main class takes it. */
    static String gitDir(LocalRemote remote) {
        return remote.repository().getDirectory().toString();
    }
}
