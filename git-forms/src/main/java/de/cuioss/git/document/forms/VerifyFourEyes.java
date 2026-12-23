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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.forms.ListDocuments.Configured;
import de.cuioss.git.document.forms.VersionHistory.Saved;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.StoreReferences;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * Checks the versions of a repository against the rule {@code distinct-from} of their workflow (GDR-FORMS-20), for a
 * run in CI beside the check of the signatures: every version commit whose transition declares the rule and whose
 * performer the rule names is reported.
 * <p>
 * It is called as {@code VerifyFourEyes [--since <commit>] <git-dir> <configuration-dir> <alias>}. {@code <git-dir>}
 * is the git directory of the repository, a bare clone included, opened on a {@link RefusingFS}, which runs no hook
 * and no external program. {@code <configuration-dir>} holds the file {@value KindConfiguration#FILE} and the schema
 * and workflow files its kinds reference, and {@code <alias>} is the value of {@code repository} of the kinds the
 * repository holds, read as {@link ListDocuments} reads them. Nothing is written: no reference, no object and no
 * index file.
 * <p>
 * The check reads the versions of every kind whose workflow declares {@code distinct-from} on a transition; a kind
 * without the rule is not read. A version is a reference {@code refs/tags/<collection>/<id>/v<n>}
 * ({@link StoreReferences#isVersionReference(String)}). Its version commit names the transition that finalized it in
 * the trailer {@value Attestation#TRANSITION} and its performer in the trailer {@value VersionHistory#ACTOR}. The
 * rule is applied to the commits that changed the directory of the document or entry between the version before and
 * the commit the version finalized, the same commits {@link DocumentTransitions} reads when the transition is
 * performed: the performer must not be the {@code Actor} of the newest commit that carries one of the listed
 * transitions, nor, with {@value Transition.Distinct#EDITORS}, of any commit that does not carry the transition of
 * the version itself.
 * <p>
 * <strong>The check applies the workflow of the configuration directory, not the workflow that was in force when a
 * version was finalized.</strong> A version finalized before the rule was declared, or under another list, is judged
 * by the rule as it is configured now. {@value #SINCE} with the full id of a commit leaves out every version whose
 * version commit is that commit or one of its ancestors, so a repository that declares the rule later passes the
 * commit of {@code main} from which the rule holds; without the option every version is checked. A transition the
 * workflow no longer declares has no rule to apply.
 * <p>
 * A version whose performer the rule names is printed on standard output as
 * {@code <reference> <version commit> SAME_PERSON <transition>}, one line each, kinds in the order of the
 * configuration, documents and entries in the order of their ids, versions in the order of their numbers. A version
 * whose version commit names no transition of the workflow, or no performer, cannot be checked and is printed on
 * standard error as {@code <reference> <version commit> not checked: <reason>}; it does not change the exit code. No
 * line names a person (GDR-NFR-3). The exit code is {@value #DISTINCT} when no checked version breaks the rule,
 * {@value #SAME_PERSON} when one does, and {@value #FAILED} for a usage error, a configuration the library does not
 * accept, an alias without a kind, a {@value #SINCE} that is not the full id of a commit of the repository, a
 * directory that holds no repository and a read failure, each with one line on standard error. Standard output and
 * standard error are written in UTF-8 and flushed per line.
 *
 * @since 0.1
 */
public final class VerifyFourEyes {

    /** The exit code of a check in which no checked version breaks the rule. */
    public static final int DISTINCT = 0;

    /** The exit code of a check that found a version whose performer the rule names. */
    public static final int SAME_PERSON = 1;

    /** The exit code of a usage error or a non-success. */
    public static final int FAILED = 2;

    /** The option that names the commit from which the rule holds: its versions and those before it are left out. */
    public static final String SINCE = "--since";

    /** The usage line printed for a usage error. */
    static final String USAGE = "usage: VerifyFourEyes [--since <commit>] <git-dir> <configuration-dir> <alias>";

    /** The line of a {@value #SINCE} that names no commit of the repository; it does not carry the argument. */
    static final String NOT_A_COMMIT = "MALFORMED since: not the full id of a commit of the repository";

    /** The reason of a version commit that names no transition of the workflow. */
    static final String NO_TRANSITION = "not checked: names no transition of the workflow";

    /** The reason of a version commit that names no performer. */
    static final String NO_PERFORMER = "not checked: names no performer";

    private static final int ARGUMENTS = 3;

    private VerifyFourEyes() {
    }

    /**
     * Runs the check and exits the virtual machine with its exit code.
     *
     * @param args {@code [--since <commit>] <git-dir> <configuration-dir> <alias>}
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
     * @param args {@code [--since <commit>] <git-dir> <configuration-dir> <alias>}
     * @param out  where every version that breaks the rule is printed, one line each
     * @param err  where a usage error, a non-success and every version that cannot be checked is printed, one line
     *             each
     * @return {@value #DISTINCT} when no checked version breaks the rule, {@value #SAME_PERSON} when one does,
     *         {@value #FAILED} for a usage error or a non-success
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(err, "err");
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
        FormsResult<List<Configured>> kinds = ListDocuments.kinds(configuration, args[first + 2]);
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
            return new Check(new Source(clone, new VersionHistory(repository, clone), since), out, err)
                    .run(Objects.requireNonNull(kinds.value()));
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
     * @param directory the directory of the document or entry
     * @param before    the full id of the version commit of the version before it, or {@code null} for the first one
     */
    private record Version(String reference, String commitId, String directory, @Nullable String before) {
    }

    /** One run over the repository: what it reads with, where it prints, and whether a version broke the rule. */
    private static final class Check {

        private final Source source;
        private final PrintStream out;
        private final PrintStream err;
        private boolean samePerson;

        Check(Source source, PrintStream out, PrintStream err) {
            this.source = source;
            this.out = out;
            this.err = err;
        }

        /**
         * Checks the versions of the kinds whose workflow declares the rule.
         *
         * @return the exit code
         * @throws ReadFailure for an I/O failure while reading the repository
         */
        int run(List<Configured> kinds) {
            for (Configured configured : kinds) {
                if (configured.workflow().transitions().stream().noneMatch(declared -> declared.distinct().declared())) {
                    continue;
                }
                for (Version version : versions(configured)) {
                    FormsResult<Boolean> checked = check(configured.workflow(), version);
                    if (!checked.isOk()) {
                        return VerifyOutput.failed(err, checked);
                    }
                }
            }
            return samePerson ? SAME_PERSON : DISTINCT;
        }

        /**
         * The versions of a kind the run checks: those of an id that names a directory of the kind, without the
         * versions whose version commit the commit of {@value #SINCE} holds.
         */
        private List<Version> versions(Configured configured) {
            Kind kind = configured.kind();
            var layout = new DocumentLayout(kind, configured.schema());
            List<Version> versions = new ArrayList<>();
            for (Map.Entry<String, TreeMap<Integer, String>> stored : source.files().versions(kind.collection())
                    .entrySet()) {
                FormsResult<String> directory = layout.directory(stored.getKey());
                if (!directory.isOk()) {
                    continue;
                }
                String prefix = StoreReferences.GIT_TAGS + kind.collection() + "/" + stored.getKey() + "/v";
                @Nullable String before = null;
                for (Map.Entry<Integer, String> numbered : stored.getValue().entrySet()) {
                    String commitId = numbered.getValue();
                    if (source.since() == null || !source.files().contains(source.since(), commitId)) {
                        versions.add(new Version(prefix + numbered.getKey(), commitId,
                                Objects.requireNonNull(directory.value()), before));
                    }
                    before = commitId;
                }
            }
            return versions;
        }

        /**
         * Checks one version: the transitions its version commit names, each against the commits between the version
         * before and the commit the version finalized.
         *
         * @return {@link FormsOutcome#OK}, or the passed-on outcome of a history that cannot be read
         */
        private FormsResult<Boolean> check(Workflow workflow, Version version) {
            CloneReader clone = source.files();
            List<Transition> named = clone.trailerValues(version.commitId(), Attestation.TRANSITION).stream()
                    .flatMap(id -> workflow.transitions().stream().filter(declared -> declared.id().equals(id)))
                    .toList();
            List<String> performers = clone.trailerValues(version.commitId(), VersionHistory.ACTOR);
            if (named.isEmpty() || performers.isEmpty()) {
                err.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " "
                        + (named.isEmpty() ? NO_TRANSITION : NO_PERFORMER)));
                return FormsResult.ok(Boolean.TRUE);
            }
            List<Transition> ruled = named.stream().filter(declared -> declared.distinct().declared()).toList();
            if (ruled.isEmpty()) {
                return FormsResult.ok(Boolean.TRUE);
            }
            FormsResult<List<Saved>> read = commits(version);
            if (!read.isOk()) {
                return new FormsResult<>(read.outcome(), null, read.detail());
            }
            List<Saved> commits = Objects.requireNonNull(read.value());
            for (Transition transition : ruled) {
                if (performers.stream().anyMatch(performer -> TransitionGuards.names(transition, performer, commits))) {
                    samePerson = true;
                    out.println(VerifyOutput.printable(version.reference() + " " + version.commitId() + " "
                            + FormsOutcome.SAME_PERSON + " " + transition.id()));
                }
            }
            return FormsResult.ok(Boolean.TRUE);
        }

        /**
         * The commits that changed the directory of a version between the version before and the commits the version
         * finalized, which its trailer {@value TransitionContext#SOURCE_COMMIT} names; a version commit without the
         * trailer is read from itself.
         */
        private FormsResult<List<Saved>> commits(Version version) {
            VersionHistory history = source.history();
            List<String> holding = version.before() == null ? List.of() : history.holding(version.before());
            List<String> tips = source.files().trailerValues(version.commitId(), TransitionContext.SOURCE_COMMIT);
            List<Saved> commits = new ArrayList<>();
            for (String tip : tips.isEmpty() ? List.of(version.commitId()) : tips) {
                FormsResult<List<Saved>> read = history.since(holding, version.directory(), tip);
                if (!read.isOk()) {
                    return read;
                }
                commits.addAll(Objects.requireNonNull(read.value()));
            }
            return FormsResult.ok(commits);
        }
    }
}
