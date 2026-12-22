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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.Snapshot;
import de.cuioss.git.document.core.RepositoryReader.SnapshotFile;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * Lists the documents and entries of a repository for a person who inspects it by hand (GDR-FORMS-16): one line per
 * document of a per-document kind and per entry of a numbered kind, with its key, its creation time, its kind, its
 * state and, on request, its name.
 * <p>
 * It is called as {@code ListDocuments [--names] <git-dir> <configuration-dir> <alias>}. {@code <git-dir>} is the git
 * directory of the repository, a bare clone included, opened on a {@link RefusingFS}, which runs no hook and no
 * external program. {@code <configuration-dir>} holds the file {@value KindConfiguration#FILE} and the schema and
 * workflow files its kinds reference, and {@code <alias>} is the value of {@code repository} of the kinds the
 * repository holds; the kinds of every other alias are not listed and their files not read. The configuration is read
 * without a repository registry, and each file bounded and never through a symbolic link below the configuration
 * directory.
 * <p>
 * The documents of a per-document kind are the directories {@code <collection>/<id>/} that hold
 * {@value DocumentLayout#DOCUMENT_FILE} at the tip of their branch {@code refs/heads/<collection>/<id>} or of
 * {@code refs/heads/main}; the entries of a numbered kind those at the tip of the collection branch
 * {@code refs/heads/<collection>} or of {@code refs/heads/main}. Each is read from its branch, and from {@code main}
 * only when the branch does not hold it; a draft, which no branch holds, is not listed. Of a document only
 * {@value DocumentLayout#DOCUMENT_FILE} is read, bounded at {@value OutputCheck#MAX_FILE_BYTES} bytes, through
 * {@link RepositoryReader} of {@code git-core}. Nothing is written: no reference, no object and no index file.
 * <p>
 * A line holds five columns, separated by one tabulator, kinds in the order of the configuration, documents and
 * entries in the order of their ids:
 * <ol>
 * <li>the key, {@code <collection>/<id>}, which is the directory of the document or entry;</li>
 * <li>the creation time in UTC, to the second, as {@code 2026-03-04T05:06:07Z}: of a document the time its ULID
 * encodes, of an entry the commit time of the oldest commit that changed its file; {@code -} for an id that is no
 * ULID;</li>
 * <li>the id of the kind;</li>
 * <li>the state, {@code gdr.state}, the initial state of the workflow for a file without one;</li>
 * <li>the name, the value of the name field of the kind ({@link FormSchema#titleProperty()}), printed only with
 * {@value #NAMES}; {@code -} without the option, for a kind without a name field and for a document without a
 * name.</li>
 * </ol>
 * A name is personal data when it names a person, so it is printed only on request, to standard output only, and is
 * never logged (GDR-NFR-3); a run in CI, whose output is kept in a log, does not pass {@value #NAMES}.
 * <p>
 * A document or entry that cannot be read is left out and reported on standard error as
 * {@code MALFORMED <path>: <problem>}, never with a value of its file: a file above the bound, one that is no regular
 * file, one that cannot be decoded, one that records another kind than the kind of its collection (GDR-FORMS-15), and
 * one whose state is no string. The exit code is {@value #LISTED} when every document and entry found is listed,
 * {@value #UNREADABLE} when one was left out, and {@value #FAILED} for a usage error, a configuration the library does
 * not accept, an alias without a kind, a directory that holds no repository and a read failure, each with one line on
 * standard error. Every printed line is one line: a backslash is printed as {@code \\}, a control character, a line or
 * a paragraph separator as {@code \}{@code uXXXX}. Standard output and standard error are written in UTF-8 and flushed
 * per line.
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
    static final String USAGE = "usage: ListDocuments [--names] <git-dir> <configuration-dir> <alias>";

    /** The diagnostic of an alias no kind of the configuration names; it does not carry the alias. */
    static final String NO_KIND = StoreOutcome.MALFORMED + " alias: no kind of this repository";

    /** The problem of a file of a document larger than the bound. */
    static final String TOO_LARGE = "too large, more than " + OutputCheck.MAX_FILE_BYTES + " bytes";

    /** The problem of an entry at the path of the file of a document that is a symbolic link or a gitlink. */
    static final String NOT_A_FILE = "not a regular file";

    /** The column of a value a line does not carry. */
    static final String NONE = "-";

    private static final int ARGUMENTS = 3;

    private static final String SEPARATOR = "\t";

    /** The prefix of the branches of the listed repository. */
    private static final String HEADS = "refs/heads/";

    private ListDocuments() {
    }

    /**
     * Runs the listing and exits the virtual machine with its exit code.
     *
     * @param args {@code [--names] <git-dir> <configuration-dir> <alias>}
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
     * @param args {@code [--names] <git-dir> <configuration-dir> <alias>}
     * @param out  where the lines are printed, one per document or entry
     * @param err  where a usage error, a non-success and every document left out is printed, one line each
     * @return {@value #LISTED} when every document and entry found is listed, {@value #UNREADABLE} when one was left
     *         out as unreadable, {@value #FAILED} for a usage error or a non-success
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(err, "err");
        boolean names = args.length == ARGUMENTS + 1 && NAMES.equals(args[0]);
        int first = names ? 1 : 0;
        if (args.length != first + ARGUMENTS) {
            err.println(USAGE);
            return FAILED;
        }
        Path gitDir;
        Path configuration;
        try {
            gitDir = Path.of(args[first]);
            configuration = Path.of(args[first + 1]);
        } catch (InvalidPathException _) {
            err.println(VerifyOutput.INVALID_PATH);
            return FAILED;
        }
        FormsResult<List<Listed>> kinds = kinds(configuration, args[first + 2]);
        if (!kinds.isOk()) {
            return VerifyOutput.failed(err, kinds);
        }
        Optional<Repository> opened = LocalFiles.repository(gitDir);
        if (opened.isEmpty()) {
            err.println(VerifyOutput.NOT_A_REPOSITORY);
            return FAILED;
        }
        try (Repository repository = opened.get(); RevWalk walk = RepositoryReader.walk(repository)) {
            return new Listing(repository, walk, names, out, err).list(Objects.requireNonNull(kinds.value()));
        } catch (IOException e) {
            err.println(GitOutcome.FAILED + " read: " + e.getClass().getName());
            return FAILED;
        }
    }

    /** A kind of the listed repository with what the listing reads of its configuration. */
    private record Listed(Kind kind, FormSchema schema, Workflow workflow) {
    }

    /**
     * The file of a document or entry at the tip it is read from.
     *
     * @param commitId the full id of the commit
     * @param file     the entry of the file in the tree of the commit
     */
    private record Source(String commitId, SnapshotFile file) {
    }

    /**
     * A reference whose tip is read for the files of documents or entries.
     *
     * @param ref      the full name of the reference
     * @param selected the path below which its entries are read: the collection, or the file of one document
     */
    private record Tip(String ref, String selected) {
    }

    /**
     * Reads the kinds of an alias with their schemas and workflows from the configuration directory.
     *
     * @return the kinds in the order of the configuration, or the first non-success: of the configuration, an alias
     *         without a kind, a file that cannot be read, a schema or a workflow the library does not accept
     */
    private static FormsResult<List<Listed>> kinds(Path configuration, String alias) {
        FormsResult<KindConfiguration> loaded = KindConfiguration.fromDirectory(configuration);
        if (!loaded.isOk()) {
            return passOn(loaded);
        }
        List<Listed> kinds = new ArrayList<>();
        for (Kind kind : Objects.requireNonNull(loaded.value()).kinds()) {
            if (!kind.repository().equals(alias)) {
                continue;
            }
            FormsResult<Listed> listed = listed(configuration, kind);
            if (!listed.isOk()) {
                return passOn(listed);
            }
            kinds.add(Objects.requireNonNull(listed.value()));
        }
        if (kinds.isEmpty()) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, "alias: no kind of this repository"));
        }
        return FormsResult.ok(kinds);
    }

    private static FormsResult<Listed> listed(Path configuration, Kind kind) {
        FormsResult<byte[]> schemaContent = LocalFiles.read(configuration, kind.schema(),
                DocumentTemplate.MAX_TEMPLATE_BYTES);
        if (!schemaContent.isOk()) {
            return passOn(schemaContent);
        }
        FormsResult<FormSchema> schema = FormSchema.parse(kind.schema(), Objects.requireNonNull(schemaContent.value()));
        if (!schema.isOk()) {
            return passOn(schema);
        }
        FormsResult<byte[]> workflowContent = LocalFiles.read(configuration, kind.workflow(), Workflow.MAX_FILE_BYTES);
        if (!workflowContent.isOk()) {
            return passOn(workflowContent);
        }
        FormsResult<Workflow> workflow = Workflow.parse(kind.workflow(),
                Objects.requireNonNull(workflowContent.value()));
        if (!workflow.isOk()) {
            return passOn(workflow);
        }
        return FormsResult.ok(new Listed(kind, Objects.requireNonNull(schema.value()),
                Objects.requireNonNull(workflow.value())));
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
         * @throws IOException for an I/O failure while reading a reference or a blob
         */
        int list(List<Listed> kinds) throws IOException {
            for (Listed listed : kinds) {
                FormsResult<Map<String, Source>> sources = sources(listed.kind());
                if (!sources.isOk()) {
                    return VerifyOutput.failed(err, sources);
                }
                for (Map.Entry<String, Source> source : Objects.requireNonNull(sources.value()).entrySet()) {
                    FormsResult<String> line = line(listed, source.getKey(), source.getValue());
                    if (line.isOk()) {
                        out.println(line.value());
                    } else if (line.outcome().equals(new FormsResult.PassedOn(StoreOutcome.MALFORMED))) {
                        leftOut = true;
                        err.println(VerifyOutput.printable(StoreOutcome.MALFORMED + " " + line.detail()));
                    } else {
                        return VerifyOutput.failed(err, line);
                    }
                }
            }
            return leftOut ? UNREADABLE : LISTED;
        }

        /**
         * The file of every document or entry of a kind, by id in the order of the ids: the file at the tip of
         * {@code main}, replaced by the one at the tip of the branch of the document or of the collection.
         */
        private FormsResult<Map<String, Source>> sources(Kind kind) throws IOException {
            String collection = kind.collection();
            Map<String, Source> sources = new TreeMap<>();
            List<Tip> tips = new ArrayList<>();
            tips.add(new Tip(StoreReferences.MAIN, collection));
            if (kind.isNumbered()) {
                tips.add(new Tip(HEADS + collection, collection));
            } else {
                String prefix = HEADS + collection + "/";
                for (Ref branch : repository.getRefDatabase().getRefsByPrefix(prefix)) {
                    String id = branch.getName().substring(prefix.length());
                    if (id.indexOf('/') < 0) {
                        tips.add(new Tip(branch.getName(), path(collection, id)));
                    }
                }
            }
            for (Tip tip : tips) {
                FormsResult<Boolean> added = add(sources, tip, collection);
                if (!added.isOk()) {
                    return passOn(added);
                }
            }
            return FormsResult.ok(sources);
        }

        /**
         * Adds the files of the documents or entries of a collection at a tip, replacing those of an earlier tip; a
         * reference that does not exist adds nothing.
         */
        private FormsResult<Boolean> add(Map<String, Source> sources, Tip tip, String collection) throws IOException {
            if (repository.exactRef(tip.ref()) == null) {
                return FormsResult.ok(false);
            }
            GitResult<Snapshot> read = reader.snapshot(repository, tip.ref(), tip.selected());
            if (!read.isOk()) {
                return FormsResult.passOn(StoreResult.passOn(read));
            }
            Snapshot snapshot = Objects.requireNonNull(read.value());
            for (SnapshotFile file : snapshot.files()) {
                String[] segments = file.path().split("/", -1);
                if (segments.length == 3 && segments[0].equals(collection)
                        && DocumentLayout.DOCUMENT_FILE.equals(segments[2])) {
                    sources.put(segments[1], new Source(snapshot.commitId(), file));
                }
            }
            return FormsResult.ok(true);
        }

        /**
         * The line of a document or entry.
         *
         * @return the line; the passed-on {@link StoreOutcome#MALFORMED} for a file that cannot be read as a document
         *         of the kind, its detail naming the path and the problem; the passed-on outcome of a history that
         *         cannot be read
         */
        private FormsResult<String> line(Listed listed, String id, Source source) throws IOException {
            String path = source.file().path();
            if (!source.file().kind().isFile()) {
                return malformed(path, NOT_A_FILE);
            }
            Optional<byte[]> content = RepositoryReader.readBlob(walk.getObjectReader(),
                    ObjectId.fromString(source.file().blobId()), OutputCheck.MAX_FILE_BYTES);
            if (content.isEmpty()) {
                return malformed(path, TOO_LARGE);
            }
            StoreResult<Map<String, @Nullable Object>> decoded = new YamlDocumentCodec(listed.schema())
                    .decode(content.get());
            if (!decoded.isOk()) {
                return malformed(path, String.valueOf(decoded.detail()));
            }
            Map<String, @Nullable Object> data = Objects.requireNonNull(decoded.value());
            FormsResult<String> state = TransitionStep.stateOf(data, path, listed.kind().id(),
                    listed.workflow().initialState());
            if (!state.isOk()) {
                return state;
            }
            FormsResult<Optional<Instant>> created = created(listed.kind(), id, source);
            if (!created.isOk()) {
                return passOn(created);
            }
            @Nullable String name = names ? listed.schema().titleOf(data) : null;
            return FormsResult.ok(String.join(SEPARATOR,
                    VerifyOutput.printable(listed.kind().collection() + "/" + id),
                    Objects.requireNonNull(created.value()).map(Listing::utc).orElse(NONE),
                    listed.kind().id(),
                    VerifyOutput.printable(Objects.requireNonNull(state.value())),
                    name == null || name.isEmpty() ? NONE : VerifyOutput.printable(name)));
        }

        /**
         * The creation time: of a document the time its ULID encodes, empty for an id that is no ULID; of an entry
         * the commit time of the oldest commit that changed its file, read in pages of {@value Deadlines#FIRST_PAGE}
         * commits that double while the history goes on.
         */
        private FormsResult<Optional<Instant>> created(Kind kind, String id, Source source) {
            if (!kind.isNumbered()) {
                return FormsResult.ok(Ulid.isValid(id) ? Optional.of(Ulid.time(id)) : Optional.empty());
            }
            int limit = Deadlines.FIRST_PAGE;
            while (true) {
                GitResult<List<GitCommitInfo>> history = reader.history(repository, source.commitId(),
                        source.file().path(), limit);
                if (!history.isOk()) {
                    return FormsResult.passOn(StoreResult.passOn(history));
                }
                List<GitCommitInfo> commits = Objects.requireNonNull(history.value());
                if (commits.size() < limit || limit > Integer.MAX_VALUE / 2) {
                    return FormsResult.ok(commits.isEmpty() ? Optional.empty()
                            : Optional.of(commits.getLast().committedAt()));
                }
                limit *= 2;
            }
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
