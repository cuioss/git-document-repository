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
import java.util.HashMap;
import java.util.LinkedHashMap;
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
import de.cuioss.git.document.forms.VersionHistory.Reading;
import de.cuioss.git.document.forms.VersionHistory.Saved;
import de.cuioss.git.document.store.AllowedSigners;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.SignatureVerification;
import de.cuioss.git.document.store.SignatureVerification.UnverifiedCommit;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.VersionTags;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * Checks the versions of a repository against the rule {@code distinct-from} of their workflow (GDR-FORMS-20), for a
 * run in CI beside the check of the signatures: every version is reported whose version commit, or a commit between
 * the version before and it, names a transition that declares the rule and a performer the rule names.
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
 * standard output what it checks, as {@code kinds=<n> versions=<n>}: the kinds of the alias whose workflow declares
 * the rule, and their versions; with {@value #SINCE} the versions the option leaves out follow as
 * {@code left-out=<n>}. A run over kinds with the rule that finds no version of any of them, as on a clone made without its
 * tags, prints {@value #NO_VERSION} on standard error and ends with {@value #FAILED}, or with {@value #SAME_PERSON}
 * when it has a finding; versions that {@value #SINCE} leaves out are no such case. An alias of which no kind
 * declares the rule ends with {@value #DISTINCT} and {@code kinds=0 versions=0}.
 * <p>
 * <strong>The rule reads trailers, and only a signature says who wrote them.</strong> With
 * {@value #ALLOWED_SIGNERS} the run verifies the commits of {@code refs/heads/main} once
 * ({@link SignatureVerification#verify}, which follows every parent and every source commit a version names), and
 * a version whose rule read a commit without a valid signature, the version commit and the commit that names the
 * transition included, is printed on standard output as
 * {@code <reference> <version commit> }{@value #UNVERIFIED}{@code  <transition>} and ends the run with
 * {@value #SAME_PERSON}: such a commit may name any performer. A version that breaks the rule is printed as breaking
 * it whatever its signatures say. A key restricted to paths counts as the verification of the signatures counts it
 * (GDR-STORE-26). The file must come from the trusted CI configuration (a secret, a pinned file or the protected
 * base branch), never from the checkout of the repository being verified: this class does not check where the path
 * points, and a file taken from that checkout would let a change of the repository add a trusted key. A file that
 * cannot be read, and signatures that cannot be verified, end the run with {@value #FAILED}. Without the option the
 * run applies the rule to the trailers as they are and prints {@value #SIGNATURES_NOT_READ} on standard error.
 * <p>
 * The check reads the versions of every kind whose workflow declares {@code distinct-from} on a transition. The
 * workflow of every kind of the alias is read; of a kind without the rule neither the schema nor a version is. A
 * version is a reference {@code refs/tags/<collection>/<id>/v<n>} that points at the version commit of that document
 * and number on {@code main} ({@link VersionTags}). Its version commit names the transition that finalized it in
 * the trailer {@value Attestation#TRANSITION} and its performer in the trailer {@value VersionHistory#ACTOR}. The
 * rule is applied to the commits that changed the directory of the document or entry between the version before and
 * the commit the version finalized, the same commits {@link DocumentTransitions} reads when the transition is
 * performed: the performer must not be the {@code Actor} of the newest commit that carries one of the listed
 * transitions, nor, with {@value Transition.Distinct#EVERY_EDITOR}, of any commit that is no save of the transition of
 * the version itself. A commit that carries the id of that transition is such a save only while it changed no content
 * against its first parent, so content a writer saved under the id of the transition makes its author an editor.
 * What counts as content is decided as for a save ({@link ContentChange}), with the stages and the template of the
 * configuration directory.
 * <p>
 * The rule is applied in the same way to every commit that changed that directory between the version before and the
 * commit the version finalized and that names a transition with the rule, so one declared on a transition on
 * {@code save} is checked too: its performer is the {@code Actor} of that commit, and the commits it is held against
 * are those before it. For a transition that leaves a finalized state the commits count from the version before the
 * one that state made, as when the transition is performed. The commits such a rule is held against are those in
 * the history of the commit that names the transition. The commits of a version are read once, and every rule of
 * the version is answered from that reading. A version is printed once per transition whose rule one
 * of its commits breaks. The commits after the highest version of a document belong to no version yet and are checked
 * with the version that will hold them.
 * <p>
 * <strong>The check applies the workflow of the configuration directory, not the workflow that was in force when a
 * version was finalized.</strong> A version finalized before the rule was declared, or under another list, is judged
 * by the rule as it is configured now. {@value #SINCE} with the full id of a commit leaves out every version whose
 * version commit is that commit or one of its ancestors, so a repository that declares the rule later passes the
 * commit of {@code main} from which the rule holds; without the option every version is checked. A transition the
 * workflow no longer declares has no rule to apply.
 * <p>
 * A version with a commit whose performer the rule names is printed on standard output as
 * {@code <reference> <version commit> SAME_PERSON <transition>}, one line per transition, kinds in the order of the
 * configuration, documents and entries in the order of their ids, versions in the order of their numbers. A version
 * whose version commit names no transition of the workflow, or no performer, cannot be checked and is printed on
 * standard error as {@code <reference> <version commit> not checked: <reason>}; it does not change the exit code.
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
     * The exit code of a check that found a version whose performer the rule names, a version whose rule a commit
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

    /** The reason of a version commit that names no transition of the workflow. */
    static final String NO_TRANSITION = "not checked: names no transition of the workflow";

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

    /** The reason of a version commit that names no performer. */
    static final String NO_PERFORMER = "not checked: names no performer";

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
                workflow -> workflow.transitions().stream().anyMatch(declared -> declared.distinct().declared()));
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
     * @param earlier   the full id of the version commit of the version before that one, or {@code null} for the first
     *                  two
     */
    private record Version(String reference, String commitId, String id, @Nullable String before,
    @Nullable String earlier) {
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
            @Nullable String earlier = null;
            int leftOut = 0;
            for (Map.Entry<Integer, String> version : numbered.entrySet()) {
                String commitId = version.getValue();
                if (since == null || !source.files().contains(since, commitId)) {
                    versions.add(new Version(prefix + version.getKey(), commitId, id, before, earlier));
                } else {
                    leftOut++;
                }
                earlier = before;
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

        /**
         * One version under the rules of its transitions: the transitions its version commit names, and every
         * transition a commit between the version before and the commit the version finalized names, each against
         * the commits its rule reads. The commits of the version are read once per bounding version, and every rule
         * is answered from that reading.
         */
        private final class Judged {

            private final Placed placement;
            private final DocumentUnits workflow;
            private final Version version;
            private final String directory;
            private final List<String> tips;
            /** The verdict by the id of a transition, in the order found; a broken rule replaces a missing signature. */
            private final Map<String, String> verdicts = new LinkedHashMap<>();
            private final Map<String, Reading> readings = new HashMap<>();
            private final Map<String, Boolean> contentChanges = new HashMap<>();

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
             * Judges the version and prints it once per transition whose rule one of its commits breaks, or whose
             * rule read a commit without a valid signature.
             *
             * @throws ReadFailure for an I/O failure while reading the repository
             */
            void print() {
                CloneReader clone = source.files();
                List<Transition> named = declared(clone.trailerValues(version.commitId(), Attestation.TRANSITION));
                List<String> performers = clone.trailerValues(version.commitId(), VersionHistory.ACTOR);
                if (named.isEmpty() || performers.isEmpty()) {
                    err.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " "
                            + (named.isEmpty() ? NO_TRANSITION : NO_PERFORMER)));
                }
                for (Transition transition : ruled(named)) {
                    judge(transition, performers, reading(bound(transition)).commits(), version.commitId());
                }
                for (Saved saved : reading(version.before()).commits()) {
                    for (Transition transition : ruled(declared(saved.transitions()))) {
                        judge(transition, saved.actors(), upTo(saved, bound(transition)), saved.commitId());
                    }
                }
                verdicts.forEach((transition, verdict) -> {
                    finding = true;
                    out.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " " + verdict
                            + " " + transition));
                });
            }

            /**
             * Holds the performers of a commit that names a transition against the commits its rule reads: the
             * transition breaks the rule when the rule names one of them, and is not verified when the naming
             * commit, the version commit or one of the read commits has no valid signature.
             */
            private void judge(Transition transition, List<String> performers, List<Saved> commits, String naming) {
                if (performers.stream().anyMatch(performer -> placement.rules().names(transition, performer, commits,
                        directory, contentChanges))) {
                    verdicts.put(transition.id(), FormsOutcome.SAME_PERSON.toString());
                } else if (unverifiedCommits.contains(naming) || unverifiedCommits.contains(version.commitId())
                        || commits.stream().map(Saved::commitId).anyMatch(unverifiedCommits::contains)) {
                    verdicts.putIfAbsent(transition.id(), UNVERIFIED);
                }
            }

            /** The commits of the version since a bounding version commit, read once per bound. */
            private Reading reading(@Nullable String bound) {
                return readings.computeIfAbsent(bound == null ? "" : bound,
                        _ -> source.history().read(holding(bound), directory, tips));
            }

            /**
             * The commits the rule of a transition reads that a commit between two versions names: those of the
             * reading in the history of that commit. A commit the reading does not hold, which only a version
             * outside the history of the one after it leaves, is read from the repository.
             */
            private List<Saved> upTo(Saved saved, @Nullable String bound) {
                return reading(bound).upTo(saved.commitId()).orElseGet(
                        () -> source.history().since(holding(bound), directory, saved.commitId()));
            }

            /** The transitions of the workflow that ids name, in the order of the ids. */
            private List<Transition> declared(List<String> ids) {
                return ids.stream()
                        .flatMap(id -> workflow.transitions().stream().filter(declared -> declared.id().equals(id)))
                        .toList();
            }

            /**
             * The version commit that bounds the commits the rule of a transition reads: the version before, or the
             * one before that for a transition that leaves a finalized state, as {@link VersionHistory} bounds them
             * when the transition is performed.
             *
             * @return the full id of the version commit, or {@code null} for no bound
             */
            private @Nullable String bound(Transition transition) {
                return placement.rules().leavesVersion(transition) ? version.earlier() : version.before();
            }

            /** The transitions among given ones that declare the rule. */
            private static List<Transition> ruled(List<Transition> transitions) {
                return transitions.stream().filter(declared -> declared.distinct().declared()).toList();
            }

            /** The commits whose history a bounding version holds; none for no bound. */
            private List<String> holding(@Nullable String bound) {
                return bound == null ? List.of() : source.history().holding(bound);
            }
        }
    }
}
