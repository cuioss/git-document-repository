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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.ListDocuments.Configured;
import de.cuioss.git.document.forms.VersionHistory.Saved;
import de.cuioss.git.document.store.AllowedSigners;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.SignatureVerification;
import de.cuioss.git.document.store.SignatureVerification.UnverifiedCommit;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.VersionTags;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * Checks the versions of a repository against the review their workflow asks (GDR-FORMS-20), for a run in CI beside
 * the check of the signatures: every version of a kind that asks approvals is reported whose commits do not bear out
 * the persons, the verdicts and the revision its review rests on.
 * <p>
 * It is called as
 * {@code VerifyFourEyes [--path <path>]... [--clause <place>:<keyword>]... [--since <commit>]
 * [--allowed-signers <file>] <git-dir> <configuration-dir> <alias>}, the options in any order. {@code <path>}
 * is a path of the alias inside the repository ({@code StoreRepository.path()}); without the option the alias is read
 * at the root, and a value that is no such path is a usage error. The option is given once for every path the alias
 * has in the repository: after a rollover to a further path in the same repository (GDR-STORE-31) the run names the
 * path of every entry of the alias that lies in it, and a version is checked at the one of them below which its
 * version commit holds the directory of its document or entry; a version whose version commit holds that directory
 * below none of them, or below several, is reported as not checked. {@code <git-dir>}
 * is the git directory of the repository, a bare clone included, opened on a {@link RefusingFS}, which runs no hook
 * and no external program. {@code <configuration-dir>} holds the file {@value KindConfiguration#FILE} and the schema
 * files and the workflow units its kinds reference, read in the dialect of the library
 * ({@link DocumentDialect#standard()}) with the clauses of the application the run declares, and {@code <alias>} is the value of {@code repository} of the kinds the
 * repository holds, read as {@link ListDocuments} reads them. Nothing is written: no reference, no object and no
 * index file.
 * <p>
 * {@value PathOption#CLAUSE} declares a clause of the application, as {@code <place>:<keyword>} with the place
 * {@value PathOption#HEADER}, {@value PathOption#STATE} or {@value PathOption#ACT}, once per clause (ADR-0016): the
 * clause is read with any value and never interpreted. A unit with a clause the run does not declare is refused as a
 * configuration the library does not accept, so a misspelled keyword is found; a value that names no such place, or
 * a keyword the dialect does not take, is a usage error that does not repeat the value. An application with a main
 * class of its own passes its dialect instead ({@link #run(String[], PrintStream, PrintStream, DocumentDialect)}).
 * <p>
 * <strong>A run passes only what it saw.</strong> The check needs the whole history and every tag. A repository with
 * a shallow boundary (JGit 8.0.0 {@code ObjectDatabase.getShallowCommits}) ends the run with {@value #FAILED} and the
 * line {@value #SHALLOW}, since the commits behind the boundary cannot be read. Before any finding the run prints on
 * standard output what it checks, as {@code kinds=<n> versions=<n>}: the kinds of the alias whose workflow asks
 * approvals, and their versions; with {@value #SINCE} the versions the option leaves out follow as
 * {@code left-out=<n>}. A kind that asks approvals and has no version is named on standard error as
 * {@code INCOMPLETE <kind>}{@value #KIND_WITHOUT_VERSION}, which changes no exit code. A run over kinds with the rule
 * that finds no version of any of them, as on a clone made without its
 * tags, prints {@value #NO_VERSION} on standard error and ends with {@value #FAILED}, or with {@value #SAME_PERSON}
 * when it has a finding; versions that {@value #SINCE} leaves out are no such case. An alias of which no kind
 * asks approvals ends with {@value #DISTINCT} and {@code kinds=0 versions=0}.
 * <p>
 * <strong>The rule reads trailers, and only a signature says who wrote them.</strong> With
 * {@value #ALLOWED_SIGNERS} the run verifies the commits of {@code refs/heads/main} once
 * ({@link SignatureVerification#verify}, which follows every parent and every source commit a version names), and
 * a version whose check read a commit without a valid signature, the version commit included, is printed on standard
 * output as {@code <reference> <version commit> }{@value #UNVERIFIED}{@code  <transition>} and ends the run with
 * {@value #SAME_PERSON}: such a commit may name any performer. A version that breaks the rule is printed as breaking it
 * whatever its signatures say. A key restricted to paths counts as the verification of the signatures counts it
 * (GDR-STORE-26). The file must come from the trusted CI configuration (a secret, a pinned file or the protected base
 * branch), never from the checkout of the repository being verified: this class does not check where the path points,
 * and a file taken from that checkout would let a change of the repository add a trusted key. A file that cannot be
 * read, and signatures that cannot be verified, end the run with {@value #FAILED}. Without the option the run applies
 * the rule to the trailers as they are and prints {@value #SIGNATURES_NOT_READ} on standard error.
 * <p>
 * The check reads the versions of every kind whose workflow calls the review of the library and asks at least one
 * approval ({@link DocumentUnits#reviewApprovals()}). The
 * workflow of every kind of the alias is read; of a kind without the rule neither the schema nor a version is. A
 * version is a reference {@code refs/tags/<collection>/<id>/v<n>} that points at the version commit of that document
 * and number on {@code main} ({@link VersionTags}). Its tree holds the status with the list of the persons who saved
 * content and the records of the verdicts, which the library decided by when it finalized; the commits are what those
 * files are held against, since whoever may push can write a file:
 * <ul>
 * <li>every {@value VersionHistory#ACTOR} of a commit that changed content since the version before must be in the
 * list, else the version is {@value #EDITOR_MISSING}, and so is one with such a commit that names nobody;</li>
 * <li>every record must have been brought in by a commit whose {@value VersionHistory#ACTOR} is the person it names,
 * and since the version before neither by another person nor after a commit removed it, else the version is {@value
 * #REVIEWER_UNKNOWN};</li>
 * <li>the approvals of persons who changed no content, by the list and by the commits, on the revision the version
 * holds must be as many as the workflow asks, and nobody may ask for changes of it, a request that was removed past
 * the library included: else the version is {@code APPROVALS_MISSING} or {@code CHANGES_REQUESTED};</li>
 * <li>a status or a record the library cannot read makes the version {@value #UNREADABLE}.</li>
 * </ul>
 * What counts as content is decided as for a save ({@link ContentChange}), and the revision is that of
 * {@link DocumentTransitions#revision}, with the stages and the template of the configuration directory. The commits
 * after the highest version of a document belong to no version yet and are checked with the version that will hold
 * them.
 * <p>
 * <strong>The check applies the workflow of the configuration directory, not the workflow that was in force when a
 * version was finalized.</strong> A version finalized before the workflow asked approvals, or fewer, is judged by what
 * it asks now. {@value #SINCE} with the full id of a commit leaves out every version whose
 * version commit is that commit or one of its ancestors, so a repository that asks approvals later passes the
 * commit of {@code main} from which the rule holds; without the option every version is checked. The same holds for the
 * stages: a part enters the revision by its data where a stage names it and by its bytes where none does, so a stage
 * declared or removed for a part that exists changes the revision, and an approval of a version finalized before counts
 * no longer.
 * <p>
 * A version that breaks the rule is printed on standard output as
 * {@code <reference> <version commit> <problem> <transition>}, one line per problem, kinds in the order of the
 * configuration, documents and entries in the order of their ids, versions in the order of their numbers. The
 * transition is the one the version commit names in its trailer {@value Attestation#TRANSITION}, {@code -} when it
 * names none of the workflow.
 * <p>
 * Three things the run did not check are reported and end it with {@value #SAME_PERSON}, so no run passes over a
 * version it never read. A version whose version commit holds no directory of its document or entry at a path of the
 * run is printed on standard error as {@code <reference> <version commit> }{@value #NO_DIRECTORY}: its document lies
 * below another path than {@code --path} names, so a run without the option, or with another path, on an alias that
 * has one reports every version, and after a rollover to a further path in one repository a run that names one of
 * the two paths reports the versions of the other. A version whose version commit holds that directory below more
 * than one path of the run is printed there as {@code <reference> <version commit> }{@value #SEVERAL_DIRECTORIES}:
 * the run cannot tell at which path the version was made; a run over one of these paths checks it there. A reference
 * of the collection of a checked kind that has the name of a version and is none, a tag pushed onto a save commit for
 * example, is printed on standard output as {@code <reference> <object id> }{@value #NOT_A_VERSION}: no finalize
 * wrote it, and the rule was applied to nothing behind it.
 * <p>
 * No
 * line names a person, a key, a principal or an argument that was refused (GDR-NFR-3). The exit code is
 * {@value #DISTINCT} when no checked version breaks the rule, none was decided by a commit without a valid signature
 * and nothing is left unchecked in one of these three ways,
 * {@value #SAME_PERSON} otherwise, and {@value #FAILED} for a usage error, a configuration the library does not
 * accept, an alias without a kind, a {@value #SINCE} that is not the full id of a commit of the repository, a
 * directory that holds no repository, a repository with a shallow boundary, a run that found no version to check, a
 * file of allowed signers that cannot be read and a read failure, each with one line on standard error. Standard output and
 * standard error are written in UTF-8 and flushed per line.
 *
 * @since 0.1
 */
public final class VerifyFourEyes {

    /** The exit code of a check in which no checked version breaks the rule. */
    public static final int DISTINCT = 0;

    /**
     * The exit code of a check that found a version its commits do not bear out, a version whose rule a commit
     * without a valid signature decided, a version it could not read at exactly one path of the run, or a reference
     * that has the name of a version and is none.
     */
    public static final int SAME_PERSON = 1;

    /** The exit code of a usage error, a non-success and a run that could not see the whole repository. */
    public static final int FAILED = 2;

    /** The option that names the commit from which the rule holds: its versions and those before it are left out. */
    public static final String SINCE = "--since";

    /** The option that names the file of the allowed signers the commits of a version are verified against. */
    public static final String ALLOWED_SIGNERS = "--allowed-signers";

    /** The usage line printed for a usage error. */
    static final String USAGE = "usage: VerifyFourEyes [--path <path>]... [--clause <place>:<keyword>]..."
            + " [--since <commit>] [--allowed-signers <file>] <git-dir> <configuration-dir> <alias>"
            + " (allowed-signers from the trusted CI configuration, never from the checkout under verification)";

    /** The line of a {@value #SINCE} that names no commit of the repository; it does not carry the argument. */
    static final String NOT_A_COMMIT = "MALFORMED since: not the full id of a commit of the repository";

    /** The line of a run without {@value #ALLOWED_SIGNERS}: what its exit code does not say. */
    static final String SIGNATURES_NOT_READ = "signatures: not read, the rule is applied to commits nobody verified"
            + " (--allowed-signers)";

    /** The line of a run over kinds with the rule that found no version of any of them, as a clone without tags gives. */
    static final String NO_VERSION = "INCOMPLETE versions: no version to check";

    /** The line of a repository with a shallow boundary, behind which no commit can be read. */
    static final String SHALLOW = "INCOMPLETE git-dir: history is shallow";

    /** What is printed for a version whose rule a commit without a valid signature decided. */
    static final String UNVERIFIED = "UNVERIFIED";

    /** The end of the line of a kind that asks approvals and has no version. */
    static final String KIND_WITHOUT_VERSION = ": no version to check";

    /** What is printed for a version whose list leaves out a person who changed content. */
    static final String EDITOR_MISSING = "EDITOR_MISSING";

    /** What is printed for a version with a record of a person whose commit did not bring it in. */
    static final String REVIEWER_UNKNOWN = "REVIEWER_UNKNOWN";

    /** What is printed for a version whose status or whose records cannot be read. */
    static final String UNREADABLE = "UNREADABLE";

    /** What stands for the transition of a version commit that names none of the workflow. */
    private static final String NO_TRANSITION = "-";

    /**
     * The reason of a version whose version commit holds no directory of its document or entry at a path of the
     * run: the run read the alias at other paths than the one the document lies below.
     */
    static final String NO_DIRECTORY = "not checked: the version commit holds no file of the document at a path of"
            + " the run";

    /**
     * The reason of a version whose version commit holds the directory of its document or entry below more than one
     * path of the run: the run cannot tell which one the version was made at.
     */
    static final String SEVERAL_DIRECTORIES = "not checked: the version commit holds the document at several paths of"
            + " the run";

    /** What is printed for a reference that has the name of a version and is none. */
    static final String NOT_A_VERSION = "NOT_A_VERSION";

    private static final int ARGUMENTS = 3;

    private static final PathOption.Shape OPTIONS = new PathOption.Shape(USAGE, true, Set.of(SINCE, ALLOWED_SIGNERS),
            Set.of());

    private VerifyFourEyes() {
    }

    /**
     * Runs the check and exits the virtual machine with its exit code.
     *
     * @param args {@code [--path <path>]... [--clause <place>:<keyword>]... [--since <commit>]
     *             [--allowed-signers <file>] <git-dir> <configuration-dir> <alias>}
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
     * Runs the check.
     *
     * @param args {@code [--path <path>]... [--clause <place>:<keyword>]... [--since <commit>]
     *             [--allowed-signers <file>] <git-dir> <configuration-dir> <alias>}
     * @param out  where the counts and then every finding are printed, one line each
     * @param err  where a usage error, a non-success, every version that cannot be checked and the note of a run
     *             that read no signature are printed, one line each
     * @return {@value #DISTINCT} when no checked version breaks the rule, every version was read at a path of the
     *         run and, with {@value #ALLOWED_SIGNERS}, by verified commits; {@value #SAME_PERSON} when one breaks
     *         it, was decided by a commit without a valid signature or was not read there, or a reference with the
     *         name of a version is none; {@value #FAILED} for a usage error, a non-success, a repository with a
     *         shallow boundary and a run that found no version of a kind with the rule
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        return run(args, out, err, DocumentDialect.standard());
    }

    /**
     * Runs the check with the dialect of an application, for an application with a main class of its own: the units
     * of the configuration directory are read in that dialect, so its clauses are read with their checks. A clause
     * the option {@value PathOption#CLAUSE} declares is added to it.
     *
     * @param args    the arguments of {@link #run(String[], PrintStream, PrintStream)}
     * @param out     where the counts and then every finding are printed, one line each
     * @param err     where a usage error, a non-success and every version that cannot be checked is printed, one
     *                line each
     * @param dialect the dialect the units are read in
     * @return the exit code of {@link #run(String[], PrintStream, PrintStream)}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err, DocumentDialect dialect) {
        return run(args, out, err, dialect, CloneReader::new);
    }

    /** Runs the check with a given reader of the repository, which a test counts the reads of. */
    static int run(String[] args, PrintStream out, PrintStream err, DocumentDialect dialect,
            Function<Repository, CloneReader> reader) {
        return PathOption.run(args, new PathOption.Streams(out, err), dialect, OPTIONS,
                (placed, standardOut, standardErr) -> check(placed, standardOut, standardErr, reader));
    }

    /**
     * The arguments of a run, read.
     *
     * @param gitDir        the git directory
     * @param configuration the configuration directory
     * @param alias         the alias
     * @param signers       the allowed signers, or {@code null} for a run that reads no signature
     */
    private record Arguments(Path gitDir, Path configuration, String alias, @Nullable AllowedSigners signers) {
    }

    /** Reads the arguments after the options; empty, one line printed, for a usage error or a file not read. */
    private static Optional<Arguments> arguments(PathOption placed, PrintStream err) {
        String[] args = placed.arguments();
        if (args.length != ARGUMENTS) {
            err.println(USAGE);
            return Optional.empty();
        }
        @Nullable String signersFile = placed.value(ALLOWED_SIGNERS);
        Path gitDir;
        Path configuration;
        @Nullable Path signersPath;
        try {
            gitDir = Path.of(args[0]);
            configuration = Path.of(args[1]);
            signersPath = signersFile == null ? null : Path.of(signersFile);
        } catch (InvalidPathException _) {
            err.println(VerifyOutput.INVALID_PATH);
            return Optional.empty();
        }
        if (signersPath == null) {
            return Optional.of(new Arguments(gitDir, configuration, args[2], null));
        }
        StoreResult<AllowedSigners> signers = AllowedSigners.read(signersPath);
        if (!signers.isOk()) {
            // no detail of the read names the path (AllowedSigners.read)
            VerifyOutput.failed(err, FormsResult.passOn(signers));
            return Optional.empty();
        }
        return Optional.of(new Arguments(gitDir, configuration, args[2], signers.value()));
    }

    /** Runs the check on the arguments after the options. */
    private static int check(PathOption placed, PrintStream out, PrintStream err,
            Function<Repository, CloneReader> reader) {
        Optional<Arguments> read = arguments(placed, err);
        if (read.isEmpty()) {
            return FAILED;
        }
        Arguments arguments = read.get();
        // every path is one the option accepted, so a kind the first path places is placed at the others as well
        FormsResult<List<Configured>> kinds = ListDocuments.kindsWith(arguments.configuration(), arguments.alias(),
                placed,
                workflow -> workflow.reviewApprovals().orElse(0) > 0);
        if (!kinds.isOk()) {
            return VerifyOutput.failed(err, kinds);
        }
        Optional<Repository> opened = LocalFiles.repository(arguments.gitDir());
        if (opened.isEmpty()) {
            err.println(VerifyOutput.NOT_A_REPOSITORY);
            return FAILED;
        }
        try (Repository repository = opened.get()) {
            // JGit 8.0.0 ObjectDatabase.getShallowCommits: the commits whose parents the repository lacks
            if (!repository.getObjectDatabase().getShallowCommits().isEmpty()) {
                err.println(SHALLOW);
                return FAILED;
            }
            CloneReader clone = reader.apply(repository);
            @Nullable String since = placed.value(SINCE);
            if (since != null && !(TransitionGuards.isCommitId(since) && clone.holdsCommit(since))) {
                err.println(NOT_A_COMMIT);
                return FAILED;
            }
            return new Check(new Source(repository, clone, new VersionHistory(clone), since, arguments.signers()),
                    out, err).run(Objects.requireNonNull(kinds.value()), placed.paths());
        } catch (ReadFailure e) {
            err.println(GitOutcome.FAILED + " read: " + e.getCause().getClass().getName());
            return FAILED;
        } catch (IOException e) {
            err.println(GitOutcome.FAILED + " read: " + e.getClass().getName());
            return FAILED;
        }
    }

    /**
     * What a run reads the repository with.
     *
     * @param repository the repository
     * @param files      the reader of the repository
     * @param history    the reader of the commits between two versions
     * @param since      the full id of the commit from which the rule holds, or {@code null} for the whole history
     * @param signers    the allowed signers, or {@code null} for a run that reads no signature
     */
    private record Source(Repository repository, CloneReader files, VersionHistory history, @Nullable String since,
    @Nullable AllowedSigners signers) {
    }

    /**
     * One version of a document or entry.
     *
     * @param reference the full name of its reference
     * @param commitId  the full id of its version commit
     * @param id        the id of the document or entry, a name segment of a directory
     * @param before    the full id of the version commit of the version before it, or {@code null} for the first one
     */
    private record Version(String reference, String commitId, String id, @Nullable String before) {
    }

    /**
     * A kind at one path of the run.
     *
     * @param layout the layout of the kind below the path
     * @param rules  the rule of the workflow over that layout
     */
    private record Placed(DocumentLayout layout, TransitionGuards rules) {

        /** The directory of a document or entry of the kind below the path. */
        String directory(Version version) {
            return Objects.requireNonNull(layout.directory(version.id()).value(),
                    "a checked version has an id that names a directory");
        }
    }

    /**
     * The versions of one kind a run found.
     *
     * @param configured the kind
     * @param placements the kind at every path of the run
     * @param versions   the versions the run checks
     * @param undirected the lines of the versions of an id that names no directory of the kind
     * @param leftOut    the number of versions {@value #SINCE} leaves out
     */
    private record Found(Configured configured, List<Placed> placements, List<Version> versions,
    List<String> undirected, int leftOut) {
    }

    /** One run over the repository: what it reads with, where it prints, and what it found. */
    private static final class Check {

        private final Source source;
        private final PrintStream out;
        private final PrintStream err;
        private Set<String> unverifiedCommits = Set.of();
        private boolean finding;

        Check(Source source, PrintStream out, PrintStream err) {
            this.source = source;
            this.out = out;
            this.err = err;
        }

        /**
         * Prints what the run checks, then checks the versions of the kinds whose workflow declares the rule, each
         * at the one path of the run below which its version commit holds the directory of its document or entry; a
         * version with no such path or with several is printed as not checked.
         *
         * @param kinds the kinds, placed at the first path
         * @param paths the paths of the run, at least one
         * @return the exit code
         * @throws ReadFailure for an I/O failure while reading the repository
         */
        int run(List<Configured> kinds, List<String> paths) {
            List<Found> found = kinds.stream().map(configured -> found(configured, paths)).toList();
            int versions = found.stream().mapToInt(kind -> kind.versions().size() + kind.undirected().size()).sum();
            int leftOut = found.stream().mapToInt(Found::leftOut).sum();
            out.println("kinds=" + kinds.size() + " versions=" + versions
                    + (source.since() == null ? "" : " left-out=" + leftOut));
            found.stream().filter(kind -> kind.versions().isEmpty() && kind.undirected().isEmpty()
                    && kind.leftOut() == 0).forEach(kind -> err.println(VerifyOutput.printable("INCOMPLETE "
                    + kind.configured().kind().id() + KIND_WITHOUT_VERSION)));
            @Nullable AllowedSigners signers = source.signers();
            if (signers == null) {
                err.println(SIGNATURES_NOT_READ);
            } else if (versions > 0 && !signaturesRead(signers)) {
                return FAILED;
            }
            found.forEach(this::check);
            if (!kinds.isEmpty() && versions + leftOut == 0) {
                // nothing to check is never a passed check; a finding keeps its exit code
                err.println(NO_VERSION);
                return finding ? SAME_PERSON : FAILED;
            }
            return finding ? SAME_PERSON : DISTINCT;
        }

        /**
         * Reads the commits of {@code main} without a valid signature, once for the run: every version commit is on
         * the first-parent chain of {@code main} ({@link VersionTags}), and the verification follows every parent and
         * every source commit a version names, so it reaches every commit a rule reads.
         *
         * @return whether the signatures were read; {@code false}, one line printed, for a non-success
         */
        private boolean signaturesRead(AllowedSigners signers) {
            StoreResult<List<UnverifiedCommit>> verified = SignatureVerification.verify(source.repository(),
                    StoreReferences.MAIN, signers);
            if (!verified.isOk()) {
                VerifyOutput.failed(err, FormsResult.passOn(verified));
                return false;
            }
            unverifiedCommits = Objects.requireNonNull(verified.value()).stream().map(UnverifiedCommit::commitId)
                    .collect(Collectors.toUnmodifiableSet());
            return true;
        }

        /** The versions of a kind at the paths of the run. */
        private Found found(Configured configured, List<String> paths) {
            Kind kind = configured.kind();
            List<Placed> placements = paths.stream().map(path -> placed(configured, path)).toList();
            DocumentLayout layout = placements.getFirst().layout();
            List<Version> versions = new ArrayList<>();
            List<String> undirected = new ArrayList<>();
            int leftOut = 0;
            for (Map.Entry<String, TreeMap<Integer, String>> stored : source.files().versions(kind.collection())
                    .entrySet()) {
                String prefix = StoreReferences.GIT_TAGS + kind.collection() + "/" + stored.getKey() + "/v";
                if (layout.directory(stored.getKey()).isOk()) {
                    leftOut += versions(versions, prefix, stored.getKey(), stored.getValue());
                } else {
                    // an id that names no directory of the kind: none of its versions is checked
                    stored.getValue().forEach((number, commitId) -> undirected.add(
                            prefix + number + " " + commitId + " " + NO_DIRECTORY));
                }
            }
            return new Found(configured, placements, versions, undirected, leftOut);
        }

        /**
         * Adds the versions of one document or entry the run checks: all but those whose version commit the commit
         * of {@value #SINCE} holds.
         *
         * @return the number of versions left out
         */
        private int versions(List<Version> versions, String prefix, String id, TreeMap<Integer, String> numbered) {
            @Nullable String since = source.since();
            @Nullable String before = null;
            int leftOut = 0;
            for (Map.Entry<Integer, String> version : numbered.entrySet()) {
                String commitId = version.getValue();
                if (since == null || !source.files().contains(since, commitId)) {
                    versions.add(new Version(prefix + version.getKey(), commitId, id, before));
                } else {
                    leftOut++;
                }
                before = commitId;
            }
            return leftOut;
        }

        /** Checks the versions of a kind and reports its references that have the name of a version and are none. */
        private void check(Found found) {
            for (String line : found.undirected()) {
                finding = true;
                err.println(VerifyOutput.printable(line));
            }
            for (Version version : found.versions()) {
                List<Placed> holding = found.placements().stream().filter(placement -> source.files()
                        .isDirectoryAt(version.commitId(), placement.directory(version))).toList();
                if (holding.size() == 1) {
                    new Judged(holding.getFirst(), found.configured().workflow(), version).print();
                } else {
                    finding = true;
                    err.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " "
                            + (holding.isEmpty() ? NO_DIRECTORY : SEVERAL_DIRECTORIES)));
                }
            }
            foreign(found.configured().kind());
        }

        /** A kind of the configuration at one path of the run, with the rule of its workflow over that layout. */
        private Placed placed(Configured configured, String path) {
            Kind kind = configured.kind().at(path);
            var layout = new DocumentLayout(kind, configured.schema());
            return new Placed(layout, new TransitionGuards(configured.workflow(), configured.stages().stages(),
                    source.history(), source.files(), layout, kind.isNumbered(), kind.template() != null));
        }

        /**
         * Reports every reference of the collection of a kind that has the name of a version and is none
         * ({@link VersionTags}): the rule was applied to no commit behind it.
         */
        private void foreign(Kind kind) {
            for (VersionTags.ForeignTag tag : source.files().foreignVersions(kind.collection())) {
                finding = true;
                @Nullable ObjectId target = tag.target();
                out.println(VerifyOutput.printable(tag.reference() + " " + (target == null ? "-" : target.name()) + " "
                        + NOT_A_VERSION));
            }
        }

        /** One version, its list, its records and its revision held against its commits. */
        private final class Judged {

            private final Placed placement;
            private final DocumentUnits workflow;
            private final Version version;
            private final String directory;
            private final List<String> tips;
            private final Set<String> problems = new LinkedHashSet<>();
            private final Set<String> read = new HashSet<>();

            Judged(Placed placement, DocumentUnits workflow, Version version) {
                this.placement = placement;
                this.workflow = workflow;
                this.version = version;
                this.directory = placement.directory(version);
                List<String> sources = source.files().trailerIds(version.commitId(), TransitionContext.SOURCE_COMMIT);
                // a version commit without the trailer is read from itself
                this.tips = sources.isEmpty() ? List.of(version.commitId()) : sources;
            }

            /**
             * Judges the version and prints it once per problem, or as not verified when its check read a commit
             * without a valid signature.
             *
             * @throws ReadFailure for an I/O failure while reading the repository
             */
            void print() {
                judge();
                read.add(version.commitId());
                read.addAll(tips);
                if (problems.isEmpty() && read.stream().anyMatch(unverifiedCommits::contains)) {
                    problems.add(UNVERIFIED);
                }
                String transition = source.files().trailerValues(version.commitId(), Attestation.TRANSITION).stream()
                        .filter(id -> workflow.transition(id).isPresent()).findFirst().orElse(NO_TRANSITION);
                problems.forEach(problem -> {
                    finding = true;
                    out.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " " + problem
                            + " " + transition));
                });
            }

            private void judge() {
                SaveStep.Attempt held = source.files().savedCommit(version.commitId());
                String statusPath = DocumentStatus.inDirectory(directory);
                FormsResult<List<String>> listed = held.content(statusPath)
                        .map(content -> editors(DocumentStatus.decode(content, statusPath)))
                        .orElseGet(() -> FormsResult.ok(List.of()));
                FormsResult<List<ReviewRecord>> records = ReviewRecords.read(held, directory);
                if (!listed.isOk() || !records.isOk()) {
                    problems.add(UNREADABLE);
                    return;
                }
                Set<String> editors = new LinkedHashSet<>(Objects.requireNonNull(listed.value()));
                if (!listsEveryEditor(editors)) {
                    problems.add(EDITOR_MISSING);
                }
                Map<String, String> blobIds = held.blobIds(ReviewRecords.inDirectory(directory));
                List<CloneReader.FileChanges> sinceBefore = changes(holding(version.before()));
                List<CloneReader.Introduced> introduced = introduced(sinceBefore);
                Set<String> removed = new HashSet<>();
                sinceBefore.forEach(changes -> removed.addAll(changes.removed()));
                List<ReviewRecord> verdicts = new ArrayList<>(borneOut(Objects.requireNonNull(records.value()),
                        blobIds, introduced, removed));
                verdicts.addAll(removedRequests(blobIds, introduced, removed));
                String revision = ContentRevision.of(ContentChange.Side.of(held, directory),
                        placement.rules().scope(directory));
                new ReviewUnit.Subject("", List.copyOf(editors), verdicts, revision, false)
                        .finalizeRefused(workflow.reviewApprovals().orElse(0))
                        .ifPresent(refusal -> problems.add(refusal.name()));
            }

            private static FormsResult<List<String>> editors(FormsResult<DocumentStatus.Held> status) {
                return status.isOk() ? FormsResult.ok(Objects.requireNonNull(status.value()).editors())
                        : new FormsResult<>(status.outcome(), null, status.detail());
            }

            /**
             * Whether the list names every person whose commit changed content since the version before; the persons
             * it leaves out are added, so none of their approvals counts.
             */
            private boolean listsEveryEditor(Set<String> editors) {
                boolean complete = true;
                for (Saved saved : source.history().read(holding(version.before()), directory, tips).commits()) {
                    read.add(saved.commitId());
                    if (placement.rules().changesContent(directory, saved.commitId())) {
                        complete &= !saved.actors().isEmpty() && editors.containsAll(saved.actors());
                        editors.addAll(saved.actors());
                    }
                }
                return complete;
            }

            /**
             * The records a commit of the person they name brought in. A record whose file a commit since the version
             * before removed is none of them: a reopening ended it or somebody took it away, and the library never
             * writes a record again, so whoever brought it back, by a commit or by a merge, came past the library. A
             * record a commit since then brought in is sought there, and every commit that did so must be one of that
             * person. A record the version took over from the one before is sought in the whole history.
             */
            private List<ReviewRecord> borneOut(List<ReviewRecord> records, Map<String, String> blobIds,
                    List<CloneReader.Introduced> sinceBefore, Set<String> removed) {
                List<ReviewRecord> borneOut = new ArrayList<>();
                List<ReviewRecord> takenOver = new ArrayList<>();
                for (ReviewRecord held : records.stream()
                        .filter(held -> !removed.contains(ReviewRecords.path(directory, held.id()))).toList()) {
                    List<CloneReader.Introduced> own = at(held, sinceBefore);
                    if (own.isEmpty()) {
                        takenOver.add(held);
                    } else if (own.stream().allMatch(file -> file.actors().contains(held.by()))
                            && broughtIn(held, blobIds, own)) {
                        borneOut.add(held);
                    }
                }
                if (!takenOver.isEmpty()) {
                    List<CloneReader.Introduced> ever = introduced(changes(List.of()));
                    takenOver.stream().filter(held -> broughtIn(held, blobIds, at(held, ever))).forEach(borneOut::add);
                }
                if (borneOut.size() < records.size()) {
                    problems.add(REVIEWER_UNKNOWN);
                }
                return borneOut;
            }

            /** What was brought in at the path of a record. */
            private List<CloneReader.Introduced> at(ReviewRecord held, List<CloneReader.Introduced> introduced) {
                String path = ReviewRecords.path(directory, held.id());
                return introduced.stream().filter(file -> file.path().equals(path)).toList();
            }

            /** Whether the person a record names brought its file in with the bytes the version holds. */
            private boolean broughtIn(ReviewRecord held, Map<String, String> blobIds,
                    List<CloneReader.Introduced> own) {
                Optional<CloneReader.Introduced> found = own.stream()
                        .filter(file -> file.blobId().equals(blobIds.get(file.path()))
                                && file.actors().contains(held.by())).findFirst();
                found.ifPresent(file -> read.add(file.commitId()));
                return found.isPresent();
            }

            /**
             * The requests for changes a commit of the person they name brought in since the version before and the
             * version does not hold as they were, or whose file a commit since then removed. The library deletes such a
             * record only with a reopening, whose records the version before holds, so its removal came past the
             * library and it still counts.
             */
            private List<ReviewRecord> removedRequests(Map<String, String> blobIds,
                    List<CloneReader.Introduced> introduced, Set<String> removed) {
                List<ReviewRecord> requests = new ArrayList<>();
                for (CloneReader.Introduced file : introduced) {
                    if (removed.contains(file.path()) || !file.blobId().equals(blobIds.get(file.path()))) {
                        // a file that is no record was never a request
                        Optional.ofNullable(ReviewRecords.at(source.files().savedCommit(file.commitId()), file.path(),
                                directory).value())
                                .filter(held -> held.verdict() == ReviewRecord.Verdict.CHANGES
                                        && file.actors().contains(held.by()))
                                .ifPresent(held -> {
                                    read.add(file.commitId());
                                    requests.add(held);
                                });
                    }
                }
                return requests;
            }

            /** What the commits of the version outside a history did to the files of the records. */
            private List<CloneReader.FileChanges> changes(List<String> bound) {
                return tips.stream().map(tip -> source.files()
                        .fileChanges(tip, bound, ReviewRecords.inDirectory(directory))).toList();
            }

            /** The files such commits brought in. */
            private static List<CloneReader.Introduced> introduced(List<CloneReader.FileChanges> changes) {
                return changes.stream().flatMap(change -> change.introduced().stream()).toList();
            }

            /** The commits whose history a bounding version holds; none for no bound. */
            private List<String> holding(@Nullable String bound) {
                return bound == null ? List.of() : source.history().holding(bound);
            }
        }
    }
}
