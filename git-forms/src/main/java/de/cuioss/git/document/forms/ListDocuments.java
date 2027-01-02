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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.Snapshot;
import de.cuioss.git.document.core.RepositoryReader.SnapshotFile;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevSort;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.AndTreeFilter;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.jspecify.annotations.Nullable;

/**
 * Lists the documents and entries of a repository for a person who inspects it by hand (GDR-FORMS-16): one line per
 * document of a per-document kind and per entry of a numbered kind, with its key, its creation time, its kind, its
 * state and, on request, its name.
 * <p>
 * It is called as
 * {@code ListDocuments [--path <path>] [--clause <place>:<keyword>]... [--names] <git-dir> <configuration-dir> <alias>},
 * the options in any order. {@code <git-dir>} is the git
 * directory of the repository, a bare clone included, opened on a {@link RefusingFS}, which runs no hook and no
 * external program. {@code <configuration-dir>} holds the file {@value KindConfiguration#FILE} and the schema files and
 * the workflow units its kinds reference, a unit read in the dialect of the library
 * ({@link DocumentDialect#standard()}) with the clauses of the application the run declares, and {@code <alias>} is the value of {@code repository} of the kinds the
 * repository holds; the kinds of every other alias are not listed and their files not read. {@code <path>} is the path
 * of the alias inside the repository ({@code StoreRepository.path()}); without the option the alias is read at the
 * root, and a value that is no such path is a usage error. {@value PathOption#CLAUSE} declares a clause of the
 * application, as {@code <place>:<keyword>} with the place {@value PathOption#HEADER}, {@value PathOption#STATE} or
 * {@value PathOption#ACT}, once per clause (ADR-0016): the clause is read with any value and never interpreted. A
 * unit with a clause the run does not declare is refused as a configuration the library does not accept, so a
 * misspelled keyword is found; a value that names no such place, or a keyword the dialect does not take, is a usage
 * error that does not repeat the value. An application with a main class of its own passes its dialect instead
 * ({@link #run(String[], PrintStream, PrintStream, DocumentDialect)}). The configuration is read
 * without a repository registry, and each file bounded and never through a symbolic link below the configuration
 * directory.
 * <p>
 * The documents of a per-document kind are the directories {@code <collection>/<id>/} that hold
 * {@value DocumentLayout#DOCUMENT_FILE} at the tip of their branch {@code refs/heads/<collection>/<id>} or of
 * {@code refs/heads/main}; the entries of a numbered kind those at the tip of the collection branch
 * {@code refs/heads/<collection>} or of {@code refs/heads/main}. Each is read from its branch, and from {@code main}
 * only when the branch does not hold it; a draft, which no branch holds, is not listed. Of a document only
 * {@value DocumentLayout#DOCUMENT_FILE}, bounded at {@value OutputCheck#MAX_FILE_BYTES} bytes, and its status, the
 * file {@code status.yaml} of its reserved directory, bounded at 65536 bytes, are read, through
 * {@link RepositoryReader} of {@code git-core}. Nothing is written: no reference, no object and no index file.
 * <p>
 * A line holds five columns, separated by one tabulator, kinds in the order of the configuration, documents and
 * entries in the order of their ids:
 * <ol>
 * <li>the key, {@code <collection>/<id>}: the directory of the document or entry below the path of the alias, so
 * {@code <path>/<collection>/<id>/} in a repository read with {@value PathOption#NAME} and the directory itself at
 * the root;</li>
 * <li>the creation time in UTC, to the second, as {@code 2026-03-04T05:06:07Z}: of a document the time its ULID
 * encodes, of an entry the commit time of the oldest commit that changed its file; {@code -} for an id that is no
 * ULID;</li>
 * <li>the id of the kind;</li>
 * <li>the state the status of the document or entry names, the initial state of the workflow for one without a
 * status;</li>
 * <li>the name, the value of the name field of the kind ({@link FormSchema#titleProperty()}), printed only with
 * {@value #NAMES}; {@code -} without the option, for a kind without a name field, for a document without a name and for
 * a name field the schema marks as personal data ({@value FormSchema#PERSONAL}, GDR-FORMS-21), whose value is never
 * printed.</li>
 * </ol>
 * A name is personal data when it names a person, so it is printed only on request, to standard output only, and is
 * never logged (GDR-NFR-3); a run in CI, whose output is kept in a log, does not pass {@value #NAMES}.
 * <p>
 * A document or entry that cannot be read is left out and reported on standard error as
 * {@code MALFORMED <path>: <problem>}, never with a value of its file: a file above the bound, one that is no regular
 * file, one that cannot be decoded, one that records another kind than the kind of its collection (GDR-FORMS-15), one
 * that holds a state of its own under the reserved key, and one whose status is no regular file, is above its bound
 * or cannot be decoded. A status the unit of the kind has no place for is listed with the state it names, behind
 * {@value DocumentStatus#ELSEWHERE} where the unit declares a state of that name. The exit code is {@value #LISTED}
 * when every document and entry found is listed,
 * {@value #UNREADABLE} when one was left out, and {@value #FAILED} for a usage error, a configuration the library does
 * not accept, an alias without a kind, a directory that holds no repository and a read failure, each with one line on
 * standard error. Every printed line is one line: a backslash is printed as {@code \\}. A control character, a
 * format character, a line or a paragraph separator and an unpaired surrogate are printed as
 * {@code \}{@code uXXXX}. Standard output and standard error are written in UTF-8 and flushed per line.
 *
 * @since 0.1
 */
public final class ListDocuments {

    /** The exit code of a listing that lists every document and entry it found. */
    public static final int LISTED = 0;

    /** The exit code of a listing that left out a document or entry it could not read. */
    public static final int UNREADABLE = 1;

    /** The exit code of a usage error or a non-success. */
    public static final int FAILED = 2;

    /** The option that prints the name of every document; without it the column holds {@code -}. */
    public static final String NAMES = "--names";

    /** The usage line printed for a usage error. */
    static final String USAGE = "usage: ListDocuments [--path <path>] [--clause <place>:<keyword>]... [--names]"
            + " <git-dir> <configuration-dir> <alias>";

    /** The problem of an alias no kind of the configuration names; it does not carry the alias. */
    static final String NO_KIND = "alias: no kind of this repository";

    /** The problem of a file of a document larger than the bound. */
    static final String TOO_LARGE = "too large, more than " + OutputCheck.MAX_FILE_BYTES + " bytes";

    /** The problem of an entry at the path of the file of a document that is a symbolic link or a gitlink. */
    static final String NOT_A_FILE = "not a regular file";

    /** The column of a value a line does not carry. */
    static final String NONE = "-";

    private static final int ARGUMENTS = 3;

    private static final PathOption.Shape OPTIONS = new PathOption.Shape(USAGE, false, Set.of(), Set.of(NAMES));

    private static final String SEPARATOR = "\t";

    /** The problem of a kind whose collection is no name of a collection of the store; it does not carry the name. */
    static final String NO_COLLECTION = "collection: not a name of a collection of the store";

    /** The prefix of the branches of the listed repository. */
    private static final String HEADS = "refs/heads/";

    private ListDocuments() {
    }

    /**
     * Runs the listing and exits the virtual machine with its exit code.
     *
     * @param args {@code [--path <path>] [--clause <place>:<keyword>]... [--names] <git-dir> <configuration-dir> <alias>}
     */
    public static void main(String[] args) {
        int code;
        try (var out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, UTF_8);
             var err = new PrintStream(new FileOutputStream(FileDescriptor.err), true, UTF_8)) {
            code = run(args, out, err);
        }
        System.exit(code);
    }

    /**
     * Runs the listing.
     *
     * @param args {@code [--path <path>] [--clause <place>:<keyword>]... [--names] <git-dir> <configuration-dir> <alias>}
     * @param out  where the lines are printed, one per document or entry
     * @param err  where a usage error, a non-success and every document left out is printed, one line each
     * @return {@value #LISTED} when every document and entry found is listed, {@value #UNREADABLE} when one was left
     *         out as unreadable, {@value #FAILED} for a usage error or a non-success
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        return run(args, out, err, DocumentDialect.standard());
    }

    /**
     * Runs the listing with the dialect of an application, for an application with a main class of its own: the
     * units of the configuration directory are read in that dialect, so its clauses are read with their checks. A
     * clause the option {@value PathOption#CLAUSE} declares is added to it.
     *
     * @param args    the arguments of {@link #run(String[], PrintStream, PrintStream)}
     * @param out     where the lines are printed, one per document or entry
     * @param err     where a usage error, a non-success and every document left out is printed, one line each
     * @param dialect the dialect the units are read in
     * @return the exit code of {@link #run(String[], PrintStream, PrintStream)}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err, DocumentDialect dialect) {
        return PathOption.run(args, new PathOption.Streams(out, err), dialect, OPTIONS, ListDocuments::list);
    }

    /** Runs the listing on the arguments after the options. */
    private static int list(PathOption placed, PrintStream out, PrintStream err) {
        String[] args = placed.arguments();
        if (args.length != ARGUMENTS) {
            err.println(USAGE);
            return FAILED;
        }
        Path gitDir;
        Path configuration;
        try {
            gitDir = Path.of(args[0]);
            configuration = Path.of(args[1]);
        } catch (InvalidPathException _) {
            err.println(VerifyOutput.INVALID_PATH);
            return FAILED;
        }
        FormsResult<List<Configured>> kinds = kinds(configuration, args[2], placed);
        if (!kinds.isOk()) {
            return VerifyOutput.failed(err, kinds);
        }
        Optional<Repository> opened = LocalFiles.repository(gitDir);
        if (opened.isEmpty()) {
            err.println(VerifyOutput.NOT_A_REPOSITORY);
            return FAILED;
        }
        try (Repository repository = opened.get(); RevWalk walk = RepositoryReader.walk(repository)) {
            return new Listing(repository, walk, placed.flags().contains(NAMES), out, err)
                    .list(Objects.requireNonNull(kinds.value()));
        } catch (IOException e) {
            err.println(GitOutcome.FAILED + " read: " + e.getClass().getName());
            return FAILED;
        }
    }

    /** A kind of a repository with what a main class reads of its configuration. */
    record Configured(Kind kind, FormSchema schema, DocumentUnits workflow, StageSet stages) {
    }

    /**
     * The file of a document or entry at the tip it is read from.
     *
     * @param commit the commit of the tip
     * @param path   the path of the file
     * @param file   whether the entry at the path is a file, which a symbolic link and a gitlink are not
     * @param blob   the object of the entry
     */
    private record Source(ObjectId commit, String path, boolean file, ObjectId blob) {
    }

    /**
     * Reads the kinds of an alias with their schemas and workflows from the configuration directory.
     *
     * @param placed the options of the run: the kinds are placed at its path, and the units read in its dialect
     * @return the kinds in the order of the configuration, or the first non-success: of the configuration, an alias
     *         without a kind, a file that cannot be read, a schema or a workflow the library does not accept
     */
    static FormsResult<List<Configured>> kinds(Path configuration, String alias, PathOption placed) {
        return kinds(configuration, alias, placed.path(), kind -> {
            FormsResult<FormSchema> schema = schema(configuration, kind);
            if (!schema.isOk()) {
                return passOn(schema);
            }
            FormsResult<DocumentUnits> workflow = workflow(configuration, kind, placed.dialect());
            if (!workflow.isOk()) {
                return passOn(workflow);
            }
            FormsResult<StageSet> stages = stages(configuration, kind);
            return stages.isOk() ? FormsResult.ok(Optional.of(new Configured(kind,
                    Objects.requireNonNull(schema.value()), Objects.requireNonNull(workflow.value()),
                    Objects.requireNonNull(stages.value())))) : passOn(stages);
        });
    }

    /**
     * Reads the kinds of an alias whose workflow a caller wants, with their schemas and workflows, from the
     * configuration directory. The workflow of every kind of the alias is read; the schema only of a wanted kind, so
     * the schema of another kind is neither needed nor a reason to fail.
     *
     * @param placed the options of the run: the kinds are placed at its first path, and the units read in its dialect
     * @param wanted whether the kind of a workflow is returned
     * @return the wanted kinds in the order of the configuration, empty when the alias has kinds and none is wanted;
     *         or the first non-success: of the configuration, an alias without a kind, a file that cannot be read, a
     *         workflow or the schema of a wanted kind the library does not accept
     */
    static FormsResult<List<Configured>> kindsWith(Path configuration, String alias, PathOption placed,
            Predicate<DocumentUnits> wanted) {
        return kinds(configuration, alias, placed.path(), kind -> {
            FormsResult<DocumentUnits> workflow = workflow(configuration, kind, placed.dialect());
            if (!workflow.isOk()) {
                return passOn(workflow);
            }
            if (!wanted.test(Objects.requireNonNull(workflow.value()))) {
                return FormsResult.ok(Optional.empty());
            }
            FormsResult<FormSchema> schema = schema(configuration, kind);
            if (!schema.isOk()) {
                return passOn(schema);
            }
            FormsResult<StageSet> stages = stages(configuration, kind);
            return stages.isOk() ? FormsResult.ok(Optional.of(new Configured(kind,
                    Objects.requireNonNull(schema.value()), workflow.value(),
                    Objects.requireNonNull(stages.value())))) : passOn(stages);
        });
    }

    /** Reads the kinds of an alias, each as the reading gives it: a kind, none for a kind left out, or a non-success. */
    private static FormsResult<List<Configured>> kinds(Path configuration, String alias, String path,
            Function<Kind, FormsResult<Optional<Configured>>> reading) {
        FormsResult<KindConfiguration> loaded = KindConfiguration.fromDirectory(configuration);
        if (!loaded.isOk()) {
            return passOn(loaded);
        }
        List<Kind> ofAlias = Objects.requireNonNull(loaded.value()).kinds().stream()
                .filter(kind -> kind.repository().equals(alias)).map(kind -> kind.at(path)).toList();
        if (ofAlias.isEmpty()) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NO_KIND));
        }
        for (Kind kind : ofAlias) {
            // a name the store reserves is accepted by the configuration and refused by the collection of the kind
            StoreResult<DocumentCollection> collection = DocumentCollection.of(kind.collection(),
                    kind.isNumbered() ? DocumentCollection.Kind.NUMBERED : DocumentCollection.Kind.PER_DOCUMENT, path);
            if (!collection.isOk()) {
                return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NO_COLLECTION));
            }
        }
        List<Configured> kinds = new ArrayList<>();
        for (Kind kind : ofAlias) {
            FormsResult<Optional<Configured>> read = reading.apply(kind);
            if (!read.isOk()) {
                return passOn(read);
            }
            Objects.requireNonNull(read.value()).ifPresent(kinds::add);
        }
        return FormsResult.ok(kinds);
    }

    private static FormsResult<DocumentUnits> workflow(Path configuration, Kind kind, DocumentDialect dialect) {
        FormsResult<byte[]> content = LocalFiles.read(configuration, kind.workflow(), DocumentUnits.MAX_FILE_BYTES);
        return content.isOk() ? DocumentUnits.parse(kind.workflow(), Objects.requireNonNull(content.value()), dialect)
                : passOn(content);
    }

    /** The stages and deadlines of a kind, none for a kind that names no file of them. */
    private static FormsResult<StageSet> stages(Path configuration, Kind kind) {
        @Nullable String reference = kind.stages();
        if (reference == null) {
            return FormsResult.ok(StageSet.none());
        }
        FormsResult<byte[]> content = LocalFiles.read(configuration, reference, StageSet.MAX_FILE_BYTES);
        return content.isOk() ? StageSet.parse(reference, Objects.requireNonNull(content.value()))
                : passOn(content);
    }

    private static FormsResult<FormSchema> schema(Path configuration, Kind kind) {
        FormsResult<byte[]> content = LocalFiles.read(configuration, kind.schema(),
                DocumentTemplate.MAX_TEMPLATE_BYTES);
        return content.isOk() ? FormSchema.parse(kind.schema(), Objects.requireNonNull(content.value()))
                : passOn(content);
    }

    /** A non-success as the result of another type. */
    private static <T> FormsResult<T> passOn(FormsResult<?> result) {
        return new FormsResult<>(result.outcome(), null, result.detail());
    }

    /** One run over the repository: what it reads with, where it prints, and whether a document was left out. */
    private static final class Listing {

        private final Repository repository;
        private final RevWalk walk;
        private final boolean names;
        private final PrintStream out;
        private final PrintStream err;
        private final RepositoryReader reader = new RepositoryReader();
        private boolean leftOut;

        Listing(Repository repository, RevWalk walk, boolean names, PrintStream out, PrintStream err) {
            this.repository = repository;
            this.walk = walk;
            this.names = names;
            this.out = out;
            this.err = err;
        }

        /**
         * Lists the documents and entries of the kinds.
         *
         * @return the exit code
         * @throws IOException for an I/O failure, a missing object and an object JGit cannot parse
         */
        int list(List<Configured> kinds) throws IOException {
            for (Configured configured : kinds) {
                FormsResult<Map<String, Source>> sources = sources(configured.kind());
                if (!sources.isOk()) {
                    return VerifyOutput.failed(err, sources);
                }
                Map<ObjectId, Map<String, Instant>> histories = new HashMap<>();
                for (Map.Entry<String, Source> source : Objects.requireNonNull(sources.value()).entrySet()) {
                    FormsResult<String> line = line(configured, source.getKey(), source.getValue(), histories);
                    if (line.isOk()) {
                        out.println(line.value());
                    } else {
                        leftOut = true;
                        err.println(VerifyOutput.printable(StoreOutcome.MALFORMED + " " + line.detail()));
                    }
                }
            }
            return leftOut ? UNREADABLE : LISTED;
        }

        /**
         * The file of every document or entry of a kind, by id in the order of the ids: the file at the tip of
         * {@code main}, replaced by the one at the tip of the branch of the document or of the collection. The tip
         * of {@code main} and of a collection branch is read once; the tip of the branch of a document is read at
         * the path of its file alone, from the reference the reference database lists.
         */
        private FormsResult<Map<String, Source>> sources(Kind kind) throws IOException {
            String collection = kind.collection();
            String directory = kind.documentCollection().directory();
            Map<String, Source> sources = new TreeMap<>();
            FormsResult<Boolean> added = add(sources, StoreReferences.MAIN, directory);
            if (added.isOk() && kind.isNumbered()) {
                added = add(sources, HEADS + collection, directory);
            }
            if (!added.isOk()) {
                return passOn(added);
            }
            if (!kind.isNumbered()) {
                String prefix = HEADS + collection + "/";
                for (Ref branch : RepositoryReader.references(repository, prefix)) {
                    addBranch(sources, branch, directory, branch.getName().substring(prefix.length()));
                }
            }
            return FormsResult.ok(sources);
        }

        /**
         * Adds the files of the documents or entries of a collection at the tip of a reference, replacing those of
         * an earlier tip; a reference that does not exist adds nothing.
         */
        private FormsResult<Boolean> add(Map<String, Source> sources, String ref, String collection)
                throws IOException {
            if (RepositoryReader.reference(repository, ref).orElse(null) == null) {
                return FormsResult.ok(false);
            }
            GitResult<Snapshot> read = reader.snapshot(repository, ref, collection);
            if (!read.isOk()) {
                return FormsResult.passOn(StoreResult.passOn(read));
            }
            Snapshot snapshot = Objects.requireNonNull(read.value());
            ObjectId commit = ObjectId.fromString(snapshot.commitId());
            for (SnapshotFile file : snapshot.files()) {
                entryId(collection, file.path()).ifPresent(id -> sources.put(id,
                        new Source(commit, file.path(), file.kind().isFile(), ObjectId.fromString(file.blobId()))));
            }
            return FormsResult.ok(true);
        }

        /**
         * Adds the file of a document at the tip of its branch, replacing the one of {@code main}. A reference
         * below the collection that is not the branch of a document, one without a tip, a tip without the file and
         * a directory at its path add nothing.
         */
        private void addBranch(Map<String, Source> sources, Ref branch, String collection, String id)
                throws IOException {
            ObjectId tip = branch.getObjectId();
            if (tip == null || id.indexOf('/') >= 0) {
                return;
            }
            RevCommit commit = RepositoryReader.parseCommit(walk, tip);
            String path = path(collection, id);
            RepositoryReader.findEntry(walk.getObjectReader(), path, commit.getTree())
                    .filter(entry -> (entry.rawMode() & FileMode.TYPE_MASK) != FileMode.TYPE_TREE)
                    .ifPresent(entry -> sources.put(id, new Source(commit, path,
                            (entry.rawMode() & FileMode.TYPE_MASK) == FileMode.TYPE_FILE, entry.objectId())));
        }

        /**
         * The line of a document or entry.
         *
         * @param histories the creation times of the entries of the kind, by the commit their history is read from
         * @return the line, or the passed-on {@link StoreOutcome#MALFORMED} for a file that cannot be read as a
         *         document of the kind, its detail naming the path and the problem
         */
        private FormsResult<String> line(Configured configured, String id, Source source,
                Map<ObjectId, Map<String, Instant>> histories) throws IOException {
            String path = source.path();
            if (!source.file()) {
                return malformed(path, NOT_A_FILE);
            }
            Optional<byte[]> content = RepositoryReader.readBlob(walk.getObjectReader(), source.blob(),
                    OutputCheck.MAX_FILE_BYTES);
            if (content.isEmpty()) {
                return malformed(path, TOO_LARGE);
            }
            StoreResult<Map<String, @Nullable Object>> decoded = new YamlDocumentCodec(configured.schema())
                    .decode(content.get());
            if (!decoded.isOk()) {
                return malformed(path, String.valueOf(decoded.detail()));
            }
            Map<String, @Nullable Object> data = Objects.requireNonNull(decoded.value());
            Optional<String> refused = DocumentStatus.refusal(data, configured.kind().id());
            if (refused.isPresent()) {
                return malformed(path, refused.get());
            }
            FormsResult<String> state = state(configured, source);
            if (!state.isOk()) {
                return state;
            }
            Optional<Instant> created = created(configured.kind(), id, source, histories);
            @Nullable String name = names ? configured.schema().titleOf(data) : null;
            return FormsResult.ok(String.join(SEPARATOR,
                    VerifyOutput.printable(configured.kind().collection() + "/" + id),
                    created.map(Listing::utc).orElse(NONE),
                    configured.kind().id(),
                    VerifyOutput.printable(Objects.requireNonNull(state.value())),
                    name == null || name.isEmpty() ? NONE : VerifyOutput.printable(name)));
        }

        /**
         * The state of a document or entry, from its status at the tip its file is read from
         * ({@link DocumentStatus#stated}): the initial state of the unit without a status.
         *
         * @return the state, or the passed-on {@link StoreOutcome#MALFORMED} for a status that is no regular file,
         *         is larger than the bound of a status or cannot be decoded, its detail naming the path and the
         *         problem
         */
        private FormsResult<String> state(Configured configured, Source source) throws IOException {
            String statusPath = DocumentStatus.path(source.path());
            RevCommit commit = RepositoryReader.parseCommit(walk, source.commit());
            Optional<RepositoryReader.PathEntry> entry = RepositoryReader.findEntry(walk.getObjectReader(),
                    statusPath, commit.getTree());
            if (entry.isEmpty()) {
                return DocumentStatus.stated(Optional.empty(), statusPath, configured.workflow());
            }
            if ((entry.get().rawMode() & FileMode.TYPE_MASK) != FileMode.TYPE_FILE) {
                return malformed(statusPath, NOT_A_FILE);
            }
            Optional<byte[]> content = RepositoryReader.readBlob(walk.getObjectReader(), entry.get().objectId(),
                    DocumentStatus.MAX_BYTES);
            return content.isEmpty() ? malformed(statusPath, DocumentStatus.TOO_LARGE)
                    : DocumentStatus.stated(content, statusPath, configured.workflow());
        }

        /**
         * The creation time: of a document the time its ULID encodes, empty for an id that is no ULID; of an entry
         * the commit time of the oldest commit that changed its file, read for all entries of the kind in one walk
         * of the history of the commit the file is read at.
         */
        private Optional<Instant> created(Kind kind, String id, Source source,
                Map<ObjectId, Map<String, Instant>> histories) throws IOException {
            if (!kind.isNumbered()) {
                return Ulid.isValid(id) ? Optional.of(Ulid.time(id)) : Optional.empty();
            }
            Map<String, Instant> first = histories.get(source.commit());
            if (first == null) {
                first = firstCommits(kind.documentCollection().directory(), source.commit());
                histories.put(source.commit(), first);
            }
            return Optional.ofNullable(first.get(id));
        }

        /**
         * The commit time of the oldest commit that changed the file of an entry, by the id of the entry, for every
         * entry of a collection the history of a commit holds: one walk of the whole ancestry in which every commit
         * that changed files of entries replaces the time of those entries. The walk is topological
         * ({@code RevSort.TOPO}, JGit 8.0.0: no commit before all of its children), so the last commit it reaches
         * for a file is one no other change of the file precedes, whatever the commit times say. A commit changed a
         * file as for the history of a path of {@link RepositoryReader}: a root commit that holds it, any other
         * commit whose tree differs at its path from the tree of at least one parent.
         *
         * @throws IOException for an I/O failure, a missing object and a commit or tree JGit cannot parse
         */
        private Map<String, Instant> firstCommits(String collection, ObjectId start) throws IOException {
            Map<String, Instant> first = new HashMap<>();
            try (RevWalk history = RepositoryReader.walk(repository)) {
                history.sort(RevSort.TOPO);
                history.markStart(RepositoryReader.parseCommit(history, start));
                Optional<RevCommit> next = RepositoryReader.next(history, start);
                while (next.isPresent()) {
                    RevCommit commit = next.get();
                    Set<String> changed = changed(history, commit, collection);
                    if (!changed.isEmpty()) {
                        Instant time = RepositoryReader.committer(commit).getWhenAsInstant();
                        changed.forEach(id -> first.put(id, time));
                    }
                    next = RepositoryReader.next(history, start);
                }
            }
            return first;
        }

        /** The ids of the entries of a collection whose file a commit changed. */
        private static Set<String> changed(RevWalk history, RevCommit commit, String collection) throws IOException {
            ObjectReader objects = history.getObjectReader();
            PathFilter below = PathFilter.create(collection);
            Set<String> ids = new HashSet<>();
            if (commit.getParentCount() == 0) {
                collect(ids, objects, commit, collection, below, commit.getTree());
            }
            for (RevCommit parent : commit.getParents()) {
                collect(ids, objects, commit, collection, AndTreeFilter.create(below, TreeFilter.ANY_DIFF),
                        RepositoryReader.parseCommit(history, parent).getTree(), commit.getTree());
            }
            return ids;
        }

        /** Adds the ids of the entries whose file a recursive walk of the trees under the filter yields. */
        private static void collect(Set<String> ids, ObjectReader objects, RevCommit commit, String collection,
                TreeFilter filter, ObjectId... trees) throws IOException {
            RepositoryReader.read(commit, "tree", () -> {
                try (TreeWalk tree = RepositoryReader.treeWalk(objects)) {
                    tree.reset(trees);
                    tree.setRecursive(true);
                    tree.setFilter(filter);
                    while (tree.next()) {
                        entryId(collection, tree.getPathString()).ifPresent(ids::add);
                    }
                }
                return ids;
            });
        }

        /** The id of the document or entry of a collection whose file a path is, empty for any other path. */
        private static Optional<String> entryId(String collection, String path) {
            String prefix = collection + "/";
            if (!path.startsWith(prefix)) {
                return Optional.empty();
            }
            String[] segments = path.substring(prefix.length()).split("/", -1);
            return segments.length == 2 && DocumentLayout.DOCUMENT_FILE.equals(segments[1])
                    ? Optional.of(segments[0]) : Optional.empty();
        }

        private static String utc(Instant time) {
            return DateTimeFormatter.ISO_INSTANT.format(time.truncatedTo(ChronoUnit.SECONDS));
        }

        private static String path(String collection, String id) {
            return collection + "/" + id + "/" + DocumentLayout.DOCUMENT_FILE;
        }

        private static <T> FormsResult<T> malformed(String path, String problem) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, path + ": " + problem));
        }
    }
}
