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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.InMemory;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The check of the generated output (GDR-FORMS-4) against in-memory repositories of {@code git-testing}: a committed
 * output that matches its data and fragments is {@link FormsOutcome#OK}, an edited output, edited data or a missing
 * output is {@link FormsOutcome#MISMATCH} naming the output path only, a numbered kind without a template checks
 * nothing, and data that cannot be read or a revision that cannot be resolved is passed on; no detail carries data
 * (GDR-NFR-3).
 * <p>
 * The template and the expected output are literals, being the contract; ULIDs, numbers and the strings of the data
 * are generated, from letters only, so that none can occur in the fixed text of a detail.
 */
@EnableGeneratorController
@DisplayName("OutputCheck (GDR-FORMS-4)")
class OutputCheckTest {

    /** The branch the test commits are written to. */
    static final String BRANCH = "refs/heads/main";

    /** The template of the test kinds. */
    static final String TEMPLATE = """
            = {{title}}
            Owner: {{owner}}
            Reason: {{details.reason}}
            {{>summary}}
            """;

    /** The collection of the test kinds. */
    static final String COLLECTION = "items";

    private static final TypedGenerator<String> WORDS =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20));

    static String word() {
        return WORDS.next();
    }

    static FormSchema schema() {
        return SchemaValidatorTest.schema(SchemaValidatorTest.SCHEMA);
    }

    static Kind perDocument() {
        return new Kind("item", "register", COLLECTION, "schemas/item.schema.json", "templates/item.adoc.tpl",
                "workflows/approval.yaml", null);
    }

    static Kind numbered(boolean withTemplate) {
        return new Kind("entry", "register", COLLECTION, "schemas/item.schema.json",
                withTemplate ? "templates/item.adoc.tpl" : null, "workflows/approval.yaml", new Numbering("R-", 3));
    }

    /** A document of a per-document kind: its data, part, fragment and the output these give. */
    record Document(String ulid, String title, String owner, String reason, String summary) {

        static Document generate() {
            return new Document(word(), word(), word(), word(), word());
        }

        String directory() {
            return COLLECTION + "/" + ulid + "/";
        }

        String outputPath() {
            return directory() + DocumentLayout.OUTPUT_FILE;
        }

        String output() {
            return "= " + title + "\nOwner: " + owner + "\nReason: " + reason + "\n" + summary + "\n";
        }

        /** The committed files: document, split part, fragment and, if given, the output. */
        Map<String, byte[]> files(@Nullable String output) {
            var codec = new YamlDocumentCodec(schema());
            Map<String, @Nullable Object> document = new LinkedHashMap<>();
            document.put("title", title);
            document.put("owner", owner);
            Map<String, @Nullable Object> details = new LinkedHashMap<>();
            details.put("reason", reason);
            Map<String, byte[]> files = new TreeMap<>();
            files.put(directory() + DocumentLayout.DOCUMENT_FILE, codec.encode(document));
            files.put(directory() + "parts/details.yaml", codec.part("details").encode(details));
            files.put(directory() + "narrative/summary.adoc", (summary + "\n").getBytes(StandardCharsets.UTF_8));
            if (output != null) {
                files.put(outputPath(), output.getBytes(StandardCharsets.UTF_8));
            }
            return files;
        }
    }

    /** Commits the files as the only commit of {@link #BRANCH} and returns its id. */
    static ObjectId commit(Repository repository, Map<String, byte[]> files) throws IOException {
        return commit(repository, files, Set.of());
    }

    /** As {@link #commit(Repository, Map)}, the named paths committed as symbolic links. */
    static ObjectId commit(Repository repository, Map<String, byte[]> files, Set<String> links)
            throws IOException {
        return commit(repository, files, links, Map.of());
    }

    /** As {@link #commit(Repository, Map, Set)}, with further paths that name a blob by its id, written or not. */
    private static ObjectId commit(Repository repository, Map<String, byte[]> files, Set<String> links,
            Map<String, ObjectId> named) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(links.contains(file.getKey()) ? FileMode.SYMLINK : FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, file.getValue()));
                builder.add(entry);
            }
            named.forEach((path, blob) -> {
                var entry = new DirCacheEntry(path);
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(blob);
                builder.add(entry);
            });
            builder.finish();
            var commit = new CommitBuilder();
            var ident = new PersonIdent("test", "");
            commit.setTreeId(index.writeTree(inserter));
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage("test");
            ObjectId id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(BRANCH);
            update.setNewObjectId(id);
            update.forceUpdate();
            return id;
        }
    }

    private static OutputCheck check(Kind kind) {
        @Nullable DocumentTemplate template = kind.template() == null ? null : DocumentTemplateTest.template(TEMPLATE);
        return new OutputCheck(kind, schema(), TestWorkflow.defaults().units(), template);
    }

    @Test
    @DisplayName("GDR-FORMS-4: a committed output that matches its data and fragments is OK")
    void matching(@InMemory Repository repository) throws Exception {
        var first = Document.generate();
        var second = Document.generate();
        Map<String, byte[]> files = new TreeMap<>(first.files(first.output()));
        files.putAll(second.files(second.output()));
        commit(repository, files);

        var result = check(perDocument()).check(repository, BRANCH);

        assertEquals(FormsResult.ok(List.of(first.outputPath(), second.outputPath()).stream().sorted().toList()),
                result, "both outputs checked and matching");
    }

    @Test
    @DisplayName("GDR-FORMS-4: an edited output is MISMATCH, naming the output path only")
    void editedOutput(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        commit(repository, document.files(document.output() + word() + "\n"));

        var result = check(perDocument()).check(repository, BRANCH);

        assertMismatch(document, result);
    }

    @Test
    @DisplayName("GDR-FORMS-4: edited data under an unchanged output is MISMATCH")
    void editedData(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        var edited = new Document(document.ulid(), word(), document.owner(), document.reason(), document.summary());
        commit(repository, edited.files(document.output()));

        var result = check(perDocument()).check(repository, BRANCH);

        assertMismatch(edited, result);
        assertFalse(Objects.requireNonNull(result.detail()).contains(document.title()), "no data in the detail");
    }

    @Test
    @DisplayName("GDR-FORMS-4: an output committed as a symbolic link is no output: it mismatches whatever the link holds")
    void outputAsSymbolicLink(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        commit(repository, document.files(document.output()), Set.of(document.outputPath()));

        var comparison = check(perDocument()).compare(repository, BRANCH);

        assertEquals(FormsResult.ok(new OutputCheck.Comparison(List.of(document.outputPath()),
                List.of(document.outputPath()))), comparison, "checked and mismatching");
    }

    @Test
    @DisplayName("GDR-FORMS-4: a missing output is checked and mismatches")
    void missingOutput(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        commit(repository, document.files(null));

        var comparison = check(perDocument()).compare(repository, BRANCH);

        assertEquals(FormsResult.ok(new OutputCheck.Comparison(List.of(document.outputPath()),
                List.of(document.outputPath()))), comparison, "checked and mismatching");
    }

    @Test
    @DisplayName("GDR-FORMS-4: a numbered kind without a template generates and checks nothing")
    void numberedWithoutTemplate(@InMemory Repository repository) {
        var result = check(numbered(false)).check(repository, BRANCH);

        assertEquals(FormsResult.ok(List.of()), result, "nothing checked, not even the revision");
    }

    @Test
    @DisplayName("GDR-FORMS-4: a numbered kind with a template checks <collection>/<number>/report.adoc, not the counter")
    void numberedWithTemplate(@InMemory Repository repository) throws Exception {
        var codec = new YamlDocumentCodec(schema());
        var title = word();
        var owner = word();
        Map<String, @Nullable Object> entry = new LinkedHashMap<>();
        entry.put("title", title);
        entry.put("owner", owner);
        Map<String, byte[]> files = new TreeMap<>();
        files.put(COLLECTION + "/R-001/document.yaml", codec.encode(entry));
        files.put(COLLECTION + "/R-001/report.adoc", ("= " + title + "\nOwner: " + owner + "\nReason: \n")
                .getBytes(StandardCharsets.UTF_8));
        files.put(COLLECTION + "/R-002/document.yaml", codec.encode(entry));
        files.put(COLLECTION + "/.counter", "2\n".getBytes(StandardCharsets.UTF_8));
        commit(repository, files);

        var comparison = check(numbered(true)).compare(repository, BRANCH);

        assertEquals(FormsResult.ok(new OutputCheck.Comparison(
                List.of(COLLECTION + "/R-001/report.adoc", COLLECTION + "/R-002/report.adoc"),
                List.of(COLLECTION + "/R-002/report.adoc"))), comparison, "the matching and the missing output");
    }

    @Test
    @DisplayName("GDR-FORMS-4: data that cannot be read is MALFORMED, naming the path, never data")
    void unreadableData(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        Map<String, byte[]> files = new TreeMap<>(document.files(document.output()));
        files.put(document.directory() + DocumentLayout.DOCUMENT_FILE,
                ("title: [" + document.title()).getBytes(StandardCharsets.UTF_8));
        commit(repository, files);

        var result = check(perDocument()).check(repository, BRANCH);

        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(), "malformed"),
                () -> assertTrue(Objects.requireNonNull(result.detail())
                        .startsWith(document.directory() + DocumentLayout.DOCUMENT_FILE + ": "), "the path"),
                () -> assertFalse(Objects.requireNonNull(result.detail()).contains(document.title()), "no data"));
    }

    @Test
    @DisplayName("GDR-FORMS-4: a part nested at the limit, one level deeper once joined, is MALFORMED, not thrown")
    void partNestedAtTheLimit(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        Map<String, byte[]> files = new TreeMap<>(document.files(document.output()));
        files.put(document.directory() + "parts/details.yaml", nestedYaml(DataNode.MAX_DEPTH));
        commit(repository, files);

        var result = check(perDocument()).check(repository, BRANCH);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        "document.yaml: nested deeper than 128 levels, joined with its parts")), result,
                "the join refuses the data as a result");
    }

    /** A YAML mapping of {@code depth} nested flow mappings, the outermost counting 1, within the reader's bound. */
    static byte[] nestedYaml(int depth) {
        return ("{reason: ".repeat(depth) + "x" + "}".repeat(depth) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("GDR-FORMS-4: a fragment that is not UTF-8 is MALFORMED, naming the path")
    void fragmentNotUtf8(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        Map<String, byte[]> files = new TreeMap<>(document.files(document.output()));
        files.put(document.directory() + "narrative/summary.adoc", new byte[]{(byte) 0xC3, (byte) 0x28});
        commit(repository, files);

        var result = check(perDocument()).check(repository, BRANCH);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                document.directory() + "narrative/summary.adoc: not UTF-8")), result, "the fragment");
    }

    @Test
    @DisplayName("GDR-FORMS-4: a committed file above 16 MiB is MALFORMED, naming the path and the bound")
    void committedFileTooLarge(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        var fragment = document.directory() + "narrative/summary.adoc";
        Map<String, byte[]> files = new TreeMap<>(document.files(document.output()));
        files.put(fragment, new byte[OutputCheck.MAX_FILE_BYTES + 1]);
        commit(repository, files);

        var result = check(perDocument()).check(repository, BRANCH);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                fragment + ": too large, more than " + OutputCheck.MAX_FILE_BYTES + " bytes")), result, "refused");
    }

    @Test
    @DisplayName("GDR-FORMS-4: a fragment whose blob the repository lacks is FAILED, naming the class of the exception")
    void missingBlob(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        Map<String, byte[]> files = new TreeMap<>(document.files(document.output()));
        files.remove(document.directory() + "narrative/summary.adoc");
        commit(repository, files, Set.of(), Map.of(document.directory() + "narrative/summary.adoc",
                ObjectId.fromString("1".repeat(Constants.OBJECT_ID_STRING_LENGTH))));

        var result = check(perDocument()).check(repository, BRANCH);

        assertEquals(FormsResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.FAILED,
                "read: " + MissingObjectException.class.getName()))), result, "no mismatch and no exception");
    }

    @Test
    @DisplayName("GDR-FORMS-4: a revision that cannot be resolved is passed on")
    void unknownRevision(@InMemory Repository repository) {
        var result = check(perDocument()).check(repository, "refs/heads/" + word());

        assertEquals(new FormsResult.PassedOn(new StoreResult.PassedOn(
                GitOutcome.NOT_FOUND)), result.outcome(), "the Git outcome of the snapshot");
    }

    @Test
    @DisplayName("GDR-FORMS-4: the fragments of a unit end at its directory, also for units whose names are prefixes")
    void prefixUnits(@InMemory Repository repository) throws Exception {
        Map<String, byte[]> files = new TreeMap<>();
        List<String> outputs = new ArrayList<>();
        for (String ulid : List.of("a", "a-b", "a0")) {
            var document = new Document(ulid, word(), word(), word(), word());
            files.putAll(document.files(document.output()));
            outputs.add(document.outputPath());
        }
        commit(repository, files);

        var result = check(perDocument()).check(repository, BRANCH);

        assertEquals(FormsResult.ok(outputs.stream().sorted().toList()), result,
                "each output generated from its own fragment only");
    }

    @Test
    @DisplayName("GDR-FORMS-4: a generated output larger than the file bound is MALFORMED, naming the path and bound")
    void outputTooLarge() {
        // A fragment of 1 MiB in UTF-8 but half as many characters, so the byte bound is reached first.
        var large = "é".repeat(512 * 1024);
        var document = new Document(word(), word(), word(), word(), large);
        var oversized = generate(document, 20);
        var smaller = generate(document, 10);

        assertAll(
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, document.outputPath()
                                + ": too large, more than " + OutputCheck.MAX_FILE_BYTES + " bytes")), oversized,
                        "the output path and the bound"),
                () -> assertTrue(smaller.isOk(), "a smaller expansion still generates"));
    }

    /** Generates the output of a document whose template inserts its fragment a number of times. */
    private static FormsResult<byte[]> generate(Document document, int copies) {
        var template = DocumentTemplateTest.template("= {{title}}\n" + "{{>summary}}\n".repeat(copies));
        Map<String, byte[]> files = document.files(null);
        OutputCheck.DocumentFiles view = new OutputCheck.DocumentFiles() {

            @Override
            public Optional<byte[]> content(String path) {
                return Optional.ofNullable(files.get(path));
            }

            @Override
            public List<String> paths(String directory) {
                return files.keySet().stream().filter(path -> path.startsWith(directory + "/")).sorted().toList();
            }
        };
        return new OutputCheck(perDocument(), schema(), TestWorkflow.defaults().units(), template).generate(view,
                document.ulid());
    }

    @Test
    @DisplayName("GDR-GEN-3: a template must be given exactly when the kind declares one")
    void templatePresence() {
        var schema = schema();
        var units = TestWorkflow.defaults().units();
        var template = DocumentTemplateTest.template(TEMPLATE);
        var perDocument = perDocument();
        var numbered = numbered(false);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new OutputCheck(perDocument, schema, units, null)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new OutputCheck(numbered, schema, units, template)));
    }

    /** A per-document kind of the test collection with a generated id. */
    private static Kind kindOf(String id) {
        return new Kind(id, "register", COLLECTION, "schemas/item.schema.json", "templates/item.adoc.tpl",
                "workflows/approval.yaml", null);
    }

    /** The committed files of a document whose file records a kind under the reserved key. */
    private static Map<String, byte[]> recording(Document document, String recorded) {
        Map<String, byte[]> files = new TreeMap<>(document.files(document.output()));
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", document.title());
        data.put("owner", document.owner());
        Map<String, @Nullable Object> block = new LinkedHashMap<>();
        block.put(Reserved.KIND_KEY, recorded);
        data.put(Reserved.KEY, block);
        files.put(document.directory() + DocumentLayout.DOCUMENT_FILE, new YamlDocumentCodec(schema()).encode(data));
        return files;
    }

    @Test
    @DisplayName("GDR-FORMS-15: a document that records another kind is MALFORMED, naming neither kind")
    void otherKindRecorded(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        String kind = word();
        String recorded = word();
        commit(repository, recording(document, recorded));

        var result = check(kindOf(kind)).check(repository, BRANCH);

        String detail = String.valueOf(result.detail());
        assertAll(
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                                document.directory() + DocumentLayout.DOCUMENT_FILE + ": gdr.kind: not the kind of the collection")),
                        result, "refused at the path of the file, with the rule"),
                () -> assertFalse(detail.contains(kind), "not the kind of the collection"),
                () -> assertFalse(detail.contains(recorded), "not the recorded kind"));
    }

    @Test
    @DisplayName("GDR-FORMS-15: a document that records the kind of its collection is checked")
    void sameKindRecorded(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        String kind = word();
        commit(repository, recording(document, kind));

        var result = check(kindOf(kind)).check(repository, BRANCH);

        assertEquals(FormsResult.ok(List.of(document.outputPath())), result, "the output checked and matching");
    }

    @Test
    @DisplayName("GDR-FORMS-15: a document without a recorded kind is checked as a document of its collection")
    void noKindRecorded(@InMemory Repository repository) throws Exception {
        var matching = Document.generate();
        var edited = Document.generate();
        Map<String, byte[]> files = new TreeMap<>(matching.files(matching.output()));
        files.putAll(edited.files(edited.output() + word()));
        commit(repository, files);

        var result = check(kindOf(word())).check(repository, BRANCH);

        assertMismatch(edited, result);
    }

    /** A template that prints the state of the document, which only its status holds. */
    private static final String STATE_TEMPLATE = """
            = {{title}}
            State: {{gdr.state}}
            """;

    private static OutputCheck stateCheck() {
        return new OutputCheck(perDocument(), schema(), TestWorkflow.defaults().units(),
                DocumentTemplateTest.template(STATE_TEMPLATE));
    }

    /** The committed files of a document whose output prints a state, with the status given, if any. */
    private static Map<String, byte[]> stated(Document document, String printed, byte @Nullable [] status) {
        Map<String, byte[]> files = new TreeMap<>(
                document.files("= " + document.title() + "\nState: " + printed + "\n"));
        if (status != null) {
            files.put(statusPath(document), status);
        }
        return files;
    }

    private static String statusPath(Document document) {
        return TestWorkflow.statusPath(document.directory() + DocumentLayout.DOCUMENT_FILE);
    }

    @Test
    @DisplayName("GDR-FORMS-4: a template prints gdr.state from the status, the initial state without one")
    void statePrintedFromTheStatus(@InMemory Repository repository) throws Exception {
        var inReview = Document.generate();
        var withoutStatus = Document.generate();
        Map<String, byte[]> files = stated(inReview, "review", TestWorkflow.status("review"));
        files.putAll(stated(withoutStatus, "draft", null));
        commit(repository, files);

        var result = stateCheck().check(repository, BRANCH);

        assertEquals(FormsResult.ok(List.of(inReview.outputPath(), withoutStatus.outputPath()).stream().sorted()
                .toList()), result, "each output prints the state its status names");
    }

    @Test
    @DisplayName("GDR-FORMS-4: an output that prints another state than the status names is MISMATCH")
    void statePrintedAgainstTheStatus(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        commit(repository, stated(document, "review", TestWorkflow.status("approved")));

        var result = stateCheck().check(repository, BRANCH);

        assertMismatch(document, result);
    }

    @Test
    @DisplayName("GDR-FORMS-4: a file of a document that holds a state of its own is MALFORMED, the state not read")
    void stateInTheFileOfTheDocument(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        Map<String, byte[]> files = stated(document, "review", null);
        Map<String, @Nullable Object> data = new LinkedHashMap<>();
        data.put("title", document.title());
        data.put(Reserved.KEY, Map.of(Reserved.STATE_KEY, "review"));
        files.put(document.directory() + DocumentLayout.DOCUMENT_FILE, new YamlDocumentCodec(schema()).encode(data));
        commit(repository, files);

        var result = stateCheck().check(repository, BRANCH);

        assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        document.directory() + DocumentLayout.DOCUMENT_FILE + ": " + DocumentStatus.NO_STATE)),
                result, "refused at the path of the file, with the rule");
    }

    @Test
    @DisplayName("GDR-FORMS-4: a status that cannot be decoded, is too large or is a link is MALFORMED, naming its path")
    void unreadableStatus(@InMemory Repository repository) throws Exception {
        var document = Document.generate();
        commit(repository, stated(document, "review", "state: [\n".getBytes(StandardCharsets.UTF_8)));
        var undecodable = stateCheck().check(repository, BRANCH);
        byte[] large = ("unit: default@1\nstate: review\n" + "#".repeat(DocumentStatus.MAX_BYTES))
                .getBytes(StandardCharsets.UTF_8);
        commit(repository, stated(document, "review", large));
        var tooLarge = stateCheck().check(repository, BRANCH);
        commit(repository, stated(document, "review", TestWorkflow.status("review")), Set.of(statusPath(document)));

        var linked = stateCheck().check(repository, BRANCH);

        assertAll(
                () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), undecodable.outcome(),
                        "an undecodable status"),
                () -> assertTrue(Objects.requireNonNull(undecodable.detail()).startsWith(statusPath(document) + ": "),
                        "the path of the status"),
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, statusPath(document)
                                + ": too large, more than " + DocumentStatus.MAX_BYTES + " bytes")), tooLarge,
                        "a status above its bound"),
                () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                        statusPath(document) + ": " + OutputCheck.NOT_A_FILE)), linked, "a status that is a link"));
    }

    private static void assertMismatch(Document document, FormsResult<List<String>> result) {
        assertAll(
                () -> assertEquals(FormsResult.of(FormsOutcome.MISMATCH, "output mismatch: " + document.outputPath()),
                        result, "the output path only"),
                () -> assertFalse(Objects.requireNonNull(result.detail()).contains(document.title()), "no data"));
    }
}
