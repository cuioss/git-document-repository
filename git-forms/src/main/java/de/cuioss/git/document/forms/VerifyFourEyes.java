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
import java.io.PrintStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.ListDocuments.Configured;
import de.cuioss.git.document.forms.VersionHistory.Saved;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.StoreReferences;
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
 * {@code VerifyFourEyes [--path <path>]... [--since <commit>] <git-dir> <configuration-dir> <alias>}. {@code <path>}
 * is a path of the alias inside the repository ({@code StoreRepository.path()}); without the option the alias is read
 * at the root, and a value that is no such path is a usage error. The option is given once for every path the alias
 * has in the repository: after a rollover to a further path in the same repository (GDR-STORE-31) the run names the
 * path of every entry of the alias that lies in it, and a version is checked at the one of them below which its
 * version commit holds the directory of its document or entry; a version whose version commit holds that directory
 * below none of them, or below several, is reported as not checked. {@code <git-dir>}
 * is the git directory of the repository, a bare clone included, opened on a {@link RefusingFS}, which runs no hook
 * and no external program. {@code <configuration-dir>} holds the file {@value KindConfiguration#FILE} and the schema
 * files and the workflow units its kinds reference, read in the dialect of the library
 * ({@link DocumentDialect#standard()}), and {@code <alias>} is the value of {@code repository} of the kinds the
 * repository holds, read as {@link ListDocuments} reads them. Nothing is written: no reference, no object and no
 * index file.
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
 * one that state made, as when the transition is performed. A version is printed once per transition whose rule one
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
 * line names a person (GDR-NFR-3). The exit code is {@value #DISTINCT} when no checked version breaks the rule and
 * nothing is left unchecked in one of these three ways,
 * {@value #SAME_PERSON} otherwise, and {@value #FAILED} for a usage error, a configuration the library does not
 * accept, an alias without a kind, a {@value #SINCE} that is not the full id of a commit of the repository, a
 * directory that holds no repository and a read failure, each with one line on standard error. Standard output and
 * standard error are written in UTF-8 and flushed per line.
 *
 * @since 0.1
 */
public final class VerifyFourEyes {

    /** The exit code of a check in which no checked version breaks the rule. */
    public static final int DISTINCT = 0;

    /**
     * The exit code of a check that found a version whose performer the rule names, a version it could not read at
     * exactly one path of the run, or a reference that has the name of a version and is none.
     */
    public static final int SAME_PERSON = 1;

    /** The exit code of a usage error or a non-success. */
    public static final int FAILED = 2;

    /** The option that names the commit from which the rule holds: its versions and those before it are left out. */
    public static final String SINCE = "--since";

    /** The usage line printed for a usage error. */
    static final String USAGE = "usage: VerifyFourEyes [--path <path>]... [--since <commit>] <git-dir> <configuration-dir>"
            + " <alias>";

    /** The line of a {@value #SINCE} that names no commit of the repository; it does not carry the argument. */
    static final String NOT_A_COMMIT = "MALFORMED since: not the full id of a commit of the repository";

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

    private VerifyFourEyes() {
    }

    /**
     * Runs the check and exits the virtual machine with its exit code.
     *
     * @param args {@code [--path <path>]... [--since <commit>] <git-dir> <configuration-dir> <alias>}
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
     * @param args {@code [--path <path>]... [--since <commit>] <git-dir> <configuration-dir> <alias>}
     * @param out  where every version that breaks the rule is printed, one line each
     * @param err  where a usage error, a non-success and every version that cannot be checked is printed, one line
     *             each
     * @return {@value #DISTINCT} when no checked version breaks the rule and every version was read at a path of the
     *         run, {@value #SAME_PERSON} when one breaks it, one was not read there or a reference with the name of a
     *         version is none, {@value #FAILED} for a usage error or a non-success
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(err, "err");
        return PathOption.several(args, err).map(placed -> check(placed, out, err)).orElse(FAILED);
    }

    /** Runs the check on the arguments after the options {@value PathOption#NAME}. */
    private static int check(PathOption.Several placed, PrintStream out, PrintStream err) {
        String[] args = placed.arguments();
        boolean bounded = args.length == ARGUMENTS + 2 && SINCE.equals(args[0]);
        int first = bounded ? 2 : 0;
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
        // every path is one the option accepted, so a kind the first path places is placed at the others as well
        FormsResult<List<Configured>> kinds = ListDocuments.kindsWith(configuration, args[first + 2],
                placed.paths().getFirst(),
                workflow -> workflow.transitions().stream().anyMatch(declared -> declared.distinct().declared()));
        if (!kinds.isOk()) {
            return VerifyOutput.failed(err, kinds);
        }
        Optional<Repository> opened = LocalFiles.repository(gitDir);
        if (opened.isEmpty()) {
            err.println(VerifyOutput.NOT_A_REPOSITORY);
            return FAILED;
        }
        try (Repository repository = opened.get()) {
            var clone = new CloneReader(repository);
            @Nullable String since = bounded ? args[1] : null;
            if (since != null && !(TransitionGuards.isCommitId(since) && clone.holdsCommit(since))) {
                err.println(NOT_A_COMMIT);
                return FAILED;
            }
            return new Check(new Source(clone, new VersionHistory(clone), since), out, err)
                    .run(Objects.requireNonNull(kinds.value()), placed.paths());
        } catch (ReadFailure e) {
            err.println(GitOutcome.FAILED + " read: " + e.getCause().getClass().getName());
            return FAILED;
        }
    }

    /**
     * What a run reads the repository with.
     *
     * @param files   the reader of the repository
     * @param history the reader of the commits between two versions
     * @param since   the full id of the commit from which the rule holds, or {@code null} for the whole history
     */
    private record Source(CloneReader files, VersionHistory history, @Nullable String since) {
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

    /** One run over the repository: what it reads with, where it prints, and whether a version broke the rule. */
    private static final class Check {

        private final Source source;
        private final PrintStream out;
        private final PrintStream err;
        private boolean samePerson;
        private boolean unchecked;

        Check(Source source, PrintStream out, PrintStream err) {
            this.source = source;
            this.out = out;
            this.err = err;
        }

        /**
         * Checks the versions of the kinds whose workflow declares the rule, each at the one path of the run below
         * which its version commit holds the directory of its document or entry; a version with no such path or
         * with several is printed as not checked.
         *
         * @param kinds the kinds, placed at the first path
         * @param paths the paths of the run, at least one
         * @return the exit code
         * @throws ReadFailure for an I/O failure while reading the repository
         */
        int run(List<Configured> kinds, List<String> paths) {
            for (Configured configured : kinds) {
                Kind kind = configured.kind();
                List<Placed> placements = paths.stream().map(path -> placed(configured, path)).toList();
                for (Version version : versions(kind, placements.getFirst().layout())) {
                    List<Placed> holding = placements.stream().filter(placement -> source.files()
                            .isDirectoryAt(version.commitId(), placement.directory(version))).toList();
                    if (holding.size() == 1) {
                        check(holding.getFirst(), configured.workflow(), version);
                    } else {
                        unchecked = true;
                        err.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " "
                                + (holding.isEmpty() ? NO_DIRECTORY : SEVERAL_DIRECTORIES)));
                    }
                }
                foreign(kind);
            }
            return samePerson || unchecked ? SAME_PERSON : DISTINCT;
        }

        /** A kind of the configuration at one path of the run, with the rule of its workflow over that layout. */
        private Placed placed(Configured configured, String path) {
            Kind kind = configured.kind().at(path);
            var layout = new DocumentLayout(kind, configured.schema());
            // the rule of the commits reads no part of a stage
            return new Placed(layout, new TransitionGuards(configured.workflow(), List.of(), source.history(),
                    source.files(), layout, kind.isNumbered(), kind.template() != null));
        }

        /**
         * Reports every reference of the collection of a kind that has the name of a version and is none
         * ({@link VersionTags}): the rule was applied to no commit behind it.
         */
        private void foreign(Kind kind) {
            for (VersionTags.ForeignTag tag : source.files().foreignVersions(kind.collection())) {
                unchecked = true;
                @Nullable ObjectId target = tag.target();
                out.println(VerifyOutput.printable(tag.reference() + " " + (target == null ? "-" : target.name()) + " "
                        + NOT_A_VERSION));
            }
        }

        /**
         * The versions of a kind the run checks: those of an id that names a directory of the kind, without the
         * versions whose version commit the commit of {@value #SINCE} holds.
         */
        private List<Version> versions(Kind kind, DocumentLayout layout) {
            List<Version> versions = new ArrayList<>();
            @Nullable String since = source.since();
            for (Map.Entry<String, TreeMap<Integer, String>> stored : source.files().versions(kind.collection())
                    .entrySet()) {
                FormsResult<String> directory = layout.directory(stored.getKey());
                String prefix = StoreReferences.GIT_TAGS + kind.collection() + "/" + stored.getKey() + "/v";
                if (!directory.isOk()) {
                    // an id that names no directory of the kind: none of its versions is checked
                    unchecked = true;
                    stored.getValue().forEach((number, commitId) -> err.println(VerifyOutput.printable(
                            prefix + number + " " + commitId + " " + NO_DIRECTORY)));
                    continue;
                }
                @Nullable String before = null;
                @Nullable String earlier = null;
                for (Map.Entry<Integer, String> numbered : stored.getValue().entrySet()) {
                    String commitId = numbered.getValue();
                    if (since == null || !source.files().contains(since, commitId)) {
                        versions.add(new Version(prefix + numbered.getKey(), commitId, stored.getKey(), before,
                                earlier));
                    }
                    earlier = before;
                    before = commitId;
                }
            }
            return versions;
        }

        /**
         * Checks one version: the transitions its version commit names, and every transition a commit between the
         * version before and the commit the version finalized names, each against the commits its rule reads. A
         * version is printed once per transition, however many of its commits broke the rule of that transition.
         *
         * @throws ReadFailure for an I/O failure while reading the repository
         */
        private void check(Placed placement, DocumentUnits workflow, Version version) {
            CloneReader clone = source.files();
            String directory = placement.directory(version);
            Set<String> broken = new LinkedHashSet<>();
            List<Transition> named = declared(workflow, clone.trailerValues(version.commitId(), Attestation.TRANSITION));
            List<String> performers = clone.trailerValues(version.commitId(), VersionHistory.ACTOR);
            if (named.isEmpty() || performers.isEmpty()) {
                err.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " "
                        + (named.isEmpty() ? NO_TRANSITION : NO_PERFORMER)));
            }
            for (Transition transition : ruled(named)) {
                List<Saved> commits = commits(version, directory, bound(placement, transition, version));
                if (performers.stream().anyMatch(
                        performer -> placement.rules().names(transition, performer, commits, directory))) {
                    broken.add(transition.id());
                }
            }
            VersionHistory history = source.history();
            for (Saved saved : commits(version, directory, version.before())) {
                for (Transition transition : ruled(declared(workflow, saved.transitions()))) {
                    List<Saved> commits = history.since(holding(bound(placement, transition, version)), directory,
                            saved.commitId());
                    if (saved.actors().stream().anyMatch(
                            performer -> placement.rules().names(transition, performer, commits, directory))) {
                        broken.add(transition.id());
                    }
                }
            }
            for (String transition : broken) {
                samePerson = true;
                out.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " "
                        + FormsOutcome.SAME_PERSON + " " + transition));
            }
        }

        /** The transitions of a workflow that ids name, in the order of the ids. */
        private static List<Transition> declared(DocumentUnits workflow, List<String> ids) {
            return ids.stream()
                    .flatMap(id -> workflow.transitions().stream().filter(declared -> declared.id().equals(id)))
                    .toList();
        }

        /** The transitions among given ones that declare the rule. */
        private static List<Transition> ruled(List<Transition> transitions) {
            return transitions.stream().filter(declared -> declared.distinct().declared()).toList();
        }

        /**
         * The version commit that bounds the commits the rule of a transition reads for a version: the version
         * before it, or the one before that for a transition that leaves a finalized state, as
         * {@link VersionHistory} bounds them when the transition is performed.
         *
         * @return the full id of the version commit, or {@code null} for no bound
         */
        private static @Nullable String bound(Placed placement, Transition transition, Version version) {
            return placement.rules().leavesVersion(transition) ? version.earlier() : version.before();
        }

        /** The commits whose history a bounding version holds; none for no bound. */
        private List<String> holding(@Nullable String bound) {
            return bound == null ? List.of() : source.history().holding(bound);
        }

        /**
         * The commits that changed the directory of a version between a bounding version and the commits the version
         * finalized, which its trailer {@value TransitionContext#SOURCE_COMMIT} names; a version commit without the
         * trailer is read from itself.
         */
        private List<Saved> commits(Version version, String directory, @Nullable String bound) {
            List<String> holding = holding(bound);
            List<String> tips = source.files().trailerIds(version.commitId(), TransitionContext.SOURCE_COMMIT);
            List<Saved> commits = new ArrayList<>();
            for (String tip : tips.isEmpty() ? List.of(version.commitId()) : tips) {
                commits.addAll(source.history().since(holding, directory, tip));
            }
            return commits;
        }
    }
}
