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
package de.cuioss.git.document.core.worktrees;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.git.document.core.GitCoreLogMessages;
import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RepositoryOperations.Identity;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.GitCommitInput;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.Worktree;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.WorktreeAddInput;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.hooks.PostCommitHook;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TagBuilder;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The working-tree operations on JGit: add, list, remove and commit against a main working tree cloned from a
 * {@code git-testing} fixture repository, with every outcome of each operation (GDR-CORE-12, GDR-CORE-13), and the absence of
 * author and committer names, e-mail addresses and commit messages from every log message and every result detail
 * (GDR-NFR-3).
 * <p>
 * The worktree part of {@code JGitOperationsTest} of {@code pm-provider-git} (pm-mcp-core, commit {@code 287e1a86}),
 * rewritten onto the fixtures. Names, contents and identities are generated; reference prefixes, hook names,
 * configuration keys and the administration layout are git's own vocabulary and kept as literals.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("JGitWorktreeOperations")
class JGitWorktreeOperationsTest {

    // names from letters outside the hex digits, so no name reads as an abbreviated commit id
    private static final TypedGenerator<String> NAMES =
            Generators.uniqueValues(Generators.strings("ghijklmnopqrstuvwxyz", 4, 12));

    @TempDir
    Path temp;

    private JGitWorktreeOperations operations;

    @BeforeEach
    void createOperations() {
        operations = new JGitWorktreeOperations();
    }

    /**
     * Generates a name that is a valid reference and path name and never reads as a commit id.
     *
     * @return a new name
     */
    static String name() {
        return NAMES.next();
    }

    /**
     * The branch names the guard refuses beyond JGit 8.0.0 {@code Repository.isValidRefName}, which accepts each of them
     * under {@code refs/heads/}, in this order: the three git refuses as a branch name ({@code HEAD}, a leading
     * {@code -}, a component ending {@code .lock}), {@code @}, which git accepts but reads as {@code HEAD}, and a name
     * starting {@code refs/}, which the guard refuses on its own.
     *
     * @return new guarded names
     */
    static List<String> guardedBranchNames() {
        return List.of(Constants.HEAD, "-" + name(), name() + ".lock/" + name(), "@", Constants.R_REFS + name());
    }

    private static String content() {
        return Generators.letterStrings(1, 40).next();
    }

    /**
     * A main working tree cloned from a fixture repository: its real root, the checked-out branch, the commit it is
     * at, and the two files of that commit.
     *
     * @param root   the real working-tree root
     * @param branch the short name of the checked-out branch
     * @param head   the commit the branch is at
     * @param files  the two files of the commit
     */
    record MainTree(Path root, String branch, ObjectId head, List<String> files) {

        Path admin(String name) {
            return root.resolve(Constants.DOT_GIT).resolve(LinkedWorktrees.WORKTREES).resolve(name);
        }
    }

    /**
     * Writes a commit with two generated files on a new branch of the fixture repository and clones it into a main
     * working tree with that branch checked out.
     *
     * @param source the fixture repository
     * @param parent the directory the working tree is created in
     * @return the main working tree
     * @throws Exception if the commit or the clone fails
     */
    static MainTree mainTree(Repository source, Path parent) throws Exception {
        var branch = name();
        var files = List.of(name(), name());
        var head = commit(source, null, files);
        setRef(source, Constants.R_HEADS + branch, head);
        var root = parent.resolve(name());
        Git.cloneRepository().setURI(source.getDirectory().toURI().toString()).setDirectory(root.toFile())
                .setBranch(Constants.R_HEADS + branch).call().close();
        return new MainTree(root.toRealPath(), branch, head, files);
    }

    private static ObjectId commit(Repository repository, @Nullable ObjectId parent, List<String> files)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            for (String file : files.stream().sorted().toList()) {
                tree.append(file, FileMode.REGULAR_FILE,
                        inserter.insert(Constants.OBJ_BLOB, content().getBytes(StandardCharsets.UTF_8)));
            }
            var ident = new PersonIdent(name(), name() + "@example.invalid");
            var builder = new CommitBuilder();
            builder.setTreeId(inserter.insert(tree));
            if (parent != null) {
                builder.setParentId(parent);
            }
            builder.setAuthor(ident);
            builder.setCommitter(ident);
            builder.setMessage(content());
            ObjectId id = inserter.insert(builder);
            inserter.flush();
            return id;
        }
    }

    private static void setRef(Repository repository, String ref, ObjectId target) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(target);
        update.setForceUpdate(true);
        var result = update.update();
        if (result != RefUpdate.Result.NEW && result != RefUpdate.Result.FORCED) {
            throw new IOException("the fixture reference " + ref + " was not written: " + result);
        }
    }

    static Repository open(Path root) throws IOException {
        return new FileRepositoryBuilder().setWorkTree(root.toFile()).setMustExist(true).build();
    }

    /** Creates a branch of the main working tree at a new commit on top of its head, without checking it out. */
    static ObjectId branchOn(MainTree main, String branch) throws IOException {
        try (Repository repository = open(main.root())) {
            var commit = commit(repository, main.head(), List.of(name()));
            setRef(repository, Constants.R_HEADS + branch, commit);
            return commit;
        }
    }

    static @Nullable ObjectId refId(Path root, String ref) throws IOException {
        try (Repository repository = open(root)) {
            var found = repository.exactRef(ref);
            return found == null ? null : found.getObjectId();
        }
    }

    static WorktreeAddInput onNewBranch(MainTree main, Path path, String branch) {
        return WorktreeAddInput.builder().root(main.root()).path(path).branch(branch).createBranch(true)
                .startPoint(Constants.HEAD).build();
    }

    static WorktreeAddInput onExistingBranch(MainTree main, Path path, String branch, String startPoint) {
        return WorktreeAddInput.builder().root(main.root()).path(path).branch(branch).createBranch(false)
                .startPoint(startPoint).build();
    }

    private static WorktreeAddInput detached(MainTree main, Path path, String startPoint) {
        return WorktreeAddInput.builder().root(main.root()).path(path).createBranch(false).startPoint(startPoint)
                .build();
    }

    /** Adds a linked working tree on a new branch at {@code HEAD} and fails unless it is added. */
    private Worktree added(MainTree main, String branch) {
        var result = operations.worktreeAdd(onNewBranch(main, main.root().resolve(name()), branch));
        return Objects.requireNonNull(result.value(), "the fixture working tree is added: " + result.detail());
    }

    /** Every path below {@code root}, including itself, so that a comparison shows any file created or removed. */
    static Set<Path> tree(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.collect(Collectors.toSet());
        }
    }

    private List<Worktree> listed(MainTree main) {
        var result = operations.worktreeList(main.root());
        return Objects.requireNonNull(result.value(), "the working trees are listed: " + result.detail());
    }

    /** An administration directory whose {@code gitdir} is a directory, present but unreadable for the list. */
    private static void corruptAdministration(MainTree main) throws IOException {
        Files.createDirectories(main.admin(name()).resolve(Constants.GITDIR_FILE));
    }

    /** Removes the attributes file {@link #configureFilter} configured, so no filter driver applies any more. */
    private static void clearFilter(MainTree main) throws IOException {
        try (Repository repository = open(main.root())) {
            var config = repository.getConfig();
            config.unset(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_ATTRIBUTESFILE);
            config.save();
        }
    }

    /** Points the repository at a hooks directory holding one executable hook that would create a marker if it ran. */
    private Path installHook(MainTree main, String hookName) throws IOException {
        var marker = temp.resolve(name());
        var hooks = Files.createDirectories(temp.resolve(name()));
        var hook = Files.writeString(hooks.resolve(hookName), "#!/bin/sh\ntouch " + marker + "\n");
        Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rwxr-xr-x"));
        // a repository-local hooks path, so the developer's core.hooksPath does not decide which hook is found
        try (Repository repository = open(main.root())) {
            var config = repository.getConfig();
            config.setString(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_HOOKS_PATH,
                    hooks.toString());
            config.save();
        }
        return marker;
    }

    /** Runs the additions at the same time and returns their results in the order of the inputs. */
    private List<GitResult<Worktree>> concurrently(List<WorktreeAddInput> inputs) throws Exception {
        var start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(inputs.size());
        try {
            var futures = new ArrayList<Future<GitResult<Worktree>>>();
            for (WorktreeAddInput input : inputs) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return operations.worktreeAdd(input);
                }));
            }
            start.countDown();
            var results = new ArrayList<GitResult<Worktree>>();
            for (Future<GitResult<Worktree>> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }

    private static long count(List<GitResult<Worktree>> results, GitOutcome outcome) {
        return results.stream().filter(result -> result.outcome() == outcome).count();
    }

    /**
     * Configures a filter driver for every path of the repository through a global attributes file, so that a
     * checkout or a content comparison would start the driver's process.
     */
    private void configureFilter(MainTree main, String command) throws IOException {
        var driver = name();
        var attributes = Files.writeString(temp.resolve(name()), "* filter=" + driver + "\n");
        try (Repository repository = open(main.root())) {
            var config = repository.getConfig();
            config.setString(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_ATTRIBUTESFILE,
                    attributes.toString());
            config.setString(ConfigConstants.CONFIG_FILTER_SECTION, driver, command, "cat");
            config.save();
        }
    }

    /** The identity, without its time, and the message of a reflog entry. */
    private record ReflogEntry(String identity, String message) {
    }

    /**
     * Reads the one entry of a reflog that records a commit as its new id. The log is split at LF only, so a CR or a
     * NUL an entry carries stays in it.
     */
    private static ReflogEntry reflogEntry(Path log, String newId) throws IOException {
        var lines = Arrays.stream(Files.readString(log).split("\n"))
                .filter(line -> line.startsWith(newId, Constants.OBJECT_ID_STRING_LENGTH + 1)).toList();
        assertEquals(1, lines.size(), "the log has one line for the commit");
        String entry = lines.getFirst().substring(2 * (Constants.OBJECT_ID_STRING_LENGTH + 1));
        int tab = entry.indexOf('\t');
        return new ReflogEntry(entry.substring(0, entry.lastIndexOf('>', tab) + 1), entry.substring(tab + 1));
    }

    private static Identity identity() {
        var name = name();
        return new Identity(name, name + "@example.invalid");
    }

    private static GitCommitInput gitCommitInput(Path root) {
        return GitCommitInput.builder().root(root).message(content()).author(identity()).committer(identity()).build();
    }

    @Nested
    @DisplayName("add")
    class Add {

        @Test
        @DisplayName("GDR-CORE-12: a working tree on a new branch is created in git's layout, checked out and listed")
        void onNewBranchAtHead(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var path = main.root().resolve(name());

            var result = operations.worktreeAdd(onNewBranch(main, path, branch));

            var worktree = Objects.requireNonNull(result.value(), "the working tree is added");
            var all = listed(main);
            assertAll(
                    () -> assertEquals(path, worktree.path(), "the new root is reported"),
                    () -> assertEquals(path.getFileName().toString(), worktree.name(),
                            "the administrative name is the name of the root"),
                    () -> assertEquals(branch, worktree.branch(), "the new branch is checked out"),
                    () -> assertEquals(main.head().name(), worktree.head(), "the working tree starts at HEAD"),
                    () -> assertFalse(worktree.main(), "the working tree is linked"),
                    () -> assertFalse(worktree.locked(), "the initialization lock is released"),
                    () -> assertFalse(worktree.prunable(), "the working tree is present"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + branch),
                            "the branch is created at the start point"),
                    () -> assertTrue(main.files().stream().allMatch(file -> Files.isRegularFile(path.resolve(file))),
                            "the start commit is checked out"),
                    () -> assertEquals("gitdir: " + main.admin(path.getFileName().toString()),
                            Files.readString(path.resolve(Constants.DOT_GIT)).trim(),
                            "the .git file points to git's administration directory"),
                    () -> assertEquals(List.of(main.root(), path), all.stream().map(Worktree::path).toList(),
                            "the new working tree is listed after the main one"),
                    () -> assertEquals(branch, all.get(1).branch(), "the listed working tree is on the branch"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    GitCoreLogMessages.INFO.WORKTREE_ADDED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-12: a detached working tree at a full commit id has no branch and records the commit")
        void detachedAtFullCommitId(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var path = main.root().resolve(name());

            var result = operations.worktreeAdd(detached(main, path, main.head().name()));

            var worktree = Objects.requireNonNull(result.value(), "the working tree is added");
            var linked = listed(main).get(1);
            assertAll(
                    () -> assertNull(worktree.branch(), "a detached working tree has no branch"),
                    () -> assertEquals(main.head().name(), worktree.head(), "the working tree is at the commit"),
                    () -> assertNull(linked.branch(), "the listed working tree has no branch"),
                    () -> assertEquals(main.head().name(), linked.head(), "the listed working tree records the commit"),
                    () -> assertTrue(Files.isRegularFile(path.resolve(main.files().getFirst())),
                            "the commit is checked out"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a working tree on an existing branch checks out the branch's commit")
        void existingBranchAtItsCommit(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var tip = branchOn(main, branch);
            var path = main.root().resolve(name());
            var pinned = main.root().resolve(name());
            var other = name();
            var otherTip = branchOn(main, other);

            var byHead = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
            var byPin = operations.worktreeAdd(onExistingBranch(main, pinned, other, otherTip.name()));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, byHead.outcome(), "the existing branch is checked out"),
                    () -> assertEquals(tip.name(), Objects.requireNonNull(byHead.value()).head(),
                            "the working tree is at the branch's commit, not at HEAD"),
                    () -> assertEquals(GitOutcome.OK, byPin.outcome(), "a pin that matches the branch is accepted"),
                    () -> assertEquals(tip, refId(main.root(), Constants.R_HEADS + branch),
                            "the existing branch is not moved"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an empty directory is taken, a non-empty one or an existing new branch already exists")
        void alreadyExists(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var empty = Files.createDirectories(main.root().resolve(name()));
            var occupied = Files.createDirectories(main.root().resolve(name()));
            Files.writeString(occupied.resolve(name()), content());
            var existing = name();
            branchOn(main, existing);

            var intoEmpty = operations.worktreeAdd(onNewBranch(main, empty, name()));
            var intoOccupied = operations.worktreeAdd(onNewBranch(main, occupied, name()));
            var existingBranch = operations.worktreeAdd(onNewBranch(main, main.root().resolve(name()), existing));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, intoEmpty.outcome(), "an empty directory is taken"),
                    () -> assertEquals(GitOutcome.ALREADY_EXISTS, intoOccupied.outcome(),
                            "a non-empty directory already exists"),
                    () -> assertEquals(occupied.toString(), intoOccupied.detail(), "the detail names the path"),
                    () -> assertEquals(GitOutcome.ALREADY_EXISTS, existingBranch.outcome(),
                            "a branch to create that exists already exists"),
                    () -> assertEquals("branch: already exists", existingBranch.detail(),
                            "the detail names the field"),
                    () -> assertEquals(2, listed(main).size(), "only the empty directory became a working tree"));
        }

        /**
         * The addition looks the start point up after it found the target empty and before it claims it, and the lookup
         * reads the reference it names. That one is a named pipe here: opening it to write waits for that read, so the
         * foreign file is written between the two steps. A regular file takes the place of the pipe before the read
         * ends, so each later read finds the reference.
         */
        @Test
        @DisplayName("GDR-CORE-12: a file somebody writes into the target before it is claimed is kept, and the target already exists")
        void foreignFileBeforeTheClaimIsKept(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var target = Files.createDirectories(main.root().resolve(name()));
            var foreign = target.resolve(name());
            var content = content();
            var branch = name();
            var startPoint = name();
            var reference = main.head().name() + "\n";
            var pipe = main.root().resolve(Constants.DOT_GIT).resolve(Constants.R_HEADS + startPoint);
            var regular = Files.writeString(temp.resolve(name()), reference);
            assumeTrue(madePipe(pipe), "mkfifo is not available");
            var written = new FutureTask<Path>(() -> {
                try (var opened = Files.newOutputStream(pipe, StandardOpenOption.WRITE)) {
                    Files.writeString(foreign, content);
                    Files.move(regular, pipe, StandardCopyOption.ATOMIC_MOVE);
                    opened.write(reference.getBytes(StandardCharsets.US_ASCII));
                }
                return foreign;
            });
            Thread.ofPlatform().daemon().start(written);

            var result = assertTimeoutPreemptively(Duration.ofSeconds(60),
                    () -> operations.worktreeAdd(WorktreeAddInput.builder().root(main.root()).path(target)
                            .branch(branch).createBranch(true).startPoint(startPoint).build()), "the addition ends");

            assertAll(
                    () -> assertEquals(foreign, written.get(60, TimeUnit.SECONDS), "the foreign file was written"),
                    () -> assertEquals(GitResult.of(GitOutcome.ALREADY_EXISTS, target.toString()), result,
                            "the target already exists"),
                    () -> assertEquals(content, Files.readString(foreign), "the foreign file is kept"),
                    () -> assertFalse(Files.exists(target.resolve(Constants.DOT_GIT)), "the claim is taken back"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "no branch is created"),
                    () -> assertEquals(1, listed(main).size(), "no working tree is registered"));
        }

        private static boolean madePipe(Path pipe) throws InterruptedException {
            try {
                return new ProcessBuilder("mkfifo", pipe.toString()).redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0;
            } catch (IOException _) {
                return false;
            }
        }

        @Test
        @DisplayName("GDR-CORE-12: a branch checked out in the main or in a linked working tree is refused")
        void branchCheckedOut(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var linkedBranch = name();
            added(main, linkedBranch);
            var first = main.root().resolve(name());
            var second = main.root().resolve(name());

            var inMain = operations.worktreeAdd(onExistingBranch(main, first, main.branch(), Constants.HEAD));
            var inLinked = operations.worktreeAdd(onExistingBranch(main, second, linkedBranch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitOutcome.BRANCH_CHECKED_OUT, inMain.outcome(),
                            "the branch of the main working tree is checked out"),
                    () -> assertEquals(GitOutcome.BRANCH_CHECKED_OUT, inLinked.outcome(),
                            "the branch of a linked working tree is checked out"),
                    () -> assertEquals("branch: checked out in another working tree", inLinked.detail(),
                            "the detail names the field and the reason"),
                    () -> assertFalse(Files.exists(first), "no working tree is created for the main branch"),
                    () -> assertFalse(Files.exists(second), "no working tree is created for the linked branch"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an unknown branch, an unknown, abbreviated or absent start point is not found")
        void notFound(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var absent = ObjectId.fromRaw(Generators.letterStrings(20, 20).next()
                    .getBytes(StandardCharsets.US_ASCII)).name();

            var unknownBranch = operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), name(), Constants.HEAD));
            var unknownStart = operations.worktreeAdd(detached(main, main.root().resolve(name()), name()));
            var abbreviated = operations.worktreeAdd(
                    detached(main, main.root().resolve(name()), main.head().name().substring(0, 8)));
            var absentId = operations.worktreeAdd(detached(main, main.root().resolve(name()), absent));

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_FOUND, unknownBranch.outcome(), "the branch is not found"),
                    () -> assertEquals("branch: not found", unknownBranch.detail(), "the detail names the field"),
                    () -> assertEquals(GitOutcome.NOT_FOUND, unknownStart.outcome(), "the start point is not found"),
                    () -> assertEquals("startPoint: not found", unknownStart.detail(), "the detail names the field"),
                    () -> assertEquals(GitOutcome.NOT_FOUND, abbreviated.outcome(),
                            "an abbreviated commit id is never resolved"),
                    () -> assertEquals("startPoint: abbreviated commit id", abbreviated.detail(),
                            "the detail names the field and the abbreviation, not the value"),
                    () -> assertEquals(GitOutcome.NOT_FOUND, absentId.outcome(),
                            "a full commit id absent from the repository is not found"),
                    () -> assertEquals("startPoint: not found", absentId.detail(), "the detail names the field"),
                    () -> assertEquals(1, listed(main).size(), "no working tree is created"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a start point naming a branch and a tag is ambiguous and lists both")
        void ambiguous(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var tag = Constants.R_TAGS + main.branch();
            try (Repository repository = open(main.root())) {
                setRef(repository, tag, main.head());
            }

            var result = operations.worktreeAdd(detached(main, main.root().resolve(name()), main.branch()));

            var detail = Objects.requireNonNull(result.detail(), "an ambiguous start point has a detail");
            assertAll(
                    () -> assertEquals(GitOutcome.AMBIGUOUS, result.outcome(), "the start point is ambiguous"),
                    () -> assertTrue(detail.contains(Constants.R_HEADS + main.branch()), "the branch is a candidate"),
                    () -> assertTrue(detail.contains(tag), "the tag is a candidate"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a pin the branch is not at, or that reaches another commit, is an identity mismatch")
        void identityMismatch(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var tip = branchOn(main, branch);
            ObjectId tag;
            try (Repository repository = open(main.root()); ObjectInserter inserter = repository.newObjectInserter()) {
                var builder = new TagBuilder();
                builder.setObjectId(main.head(), Constants.OBJ_COMMIT);
                builder.setTag(name());
                builder.setTagger(new PersonIdent(name(), name() + "@example.invalid"));
                builder.setMessage(content());
                tag = inserter.insert(builder);
                inserter.flush();
            }
            var newBranch = name();
            var onBranch = main.root().resolve(name());

            var branchElsewhere = operations.worktreeAdd(onExistingBranch(main, onBranch, branch, main.head().name()));
            var tagPin = operations.worktreeAdd(WorktreeAddInput.builder().root(main.root())
                    .path(main.root().resolve(name())).branch(newBranch).createBranch(true).startPoint(tag.name())
                    .build());

            assertAll(
                    () -> assertEquals(GitOutcome.IDENTITY_MISMATCH, branchElsewhere.outcome(),
                            "a pin the existing branch is not at is a mismatch"),
                    () -> assertEquals("the branch is at " + tip.name() + ", not " + main.head().name(),
                            branchElsewhere.detail(), "the detail names both commits"),
                    () -> assertEquals(GitOutcome.IDENTITY_MISMATCH, tagPin.outcome(),
                            "the id of a tag object reaches another commit"),
                    () -> assertEquals("the pin " + tag.name() + " reached " + main.head().name(), tagPin.detail(),
                            "the detail names the pin and the commit it reached"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + newBranch), "no branch is created"),
                    () -> assertFalse(Files.exists(onBranch), "no working tree is created"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a path outside the main working tree or the main working tree itself is refused")
        void pathRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var outside = temp.resolve(name());

            var outsideResult = operations.worktreeAdd(onNewBranch(main, outside, name()));
            var rootResult = operations.worktreeAdd(onNewBranch(main, main.root(), name()));

            assertAll(
                    () -> assertEquals(GitOutcome.PATH_REFUSED, outsideResult.outcome(), "a path outside is refused"),
                    () -> assertEquals(GitOutcome.PATH_REFUSED, rootResult.outcome(), "the main root is refused"),
                    () -> assertFalse(Files.exists(outside), "nothing is created outside"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a branch name that is no valid reference name is refused before anything is written")
        void invalidBranchNameRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            // distinct values, so no part of a name occurs by chance in a detail
            var distinctTexts = GitGenerators.distinctTexts();
            var escape = distinctTexts.next();
            // git's reference-name rules: a '..' component, a space and a trailing '.lock' are invalid
            var hostile = List.of("../../../" + escape, distinctTexts.next() + " " + distinctTexts.next(),
                    distinctTexts.next() + ".lock");
            var existing = name();
            branchOn(main, existing);
            var before = tree(main.root());

            var results = new ArrayList<GitResult<Worktree>>();
            var paths = new ArrayList<Path>();
            for (String branch : hostile) {
                var path = main.root().resolve(name());
                paths.add(path);
                results.add(operations.worktreeAdd(onNewBranch(main, path, branch)));
            }
            var existingPath = main.root().resolve(name());
            var onExisting = operations.worktreeAdd(
                    onExistingBranch(main, existingPath, "../" + existing, Constants.HEAD));

            var after = tree(main.root());
            assertAll(
                    () -> assertTrue(results.stream().allMatch(r -> r.outcome() == GitOutcome.REFUSED_BY_POLICY),
                            "every invalid new branch name is refused"),
                    () -> assertTrue(results.stream().allMatch(r -> "branch: not a valid branch name".equals(
                            r.detail())), "the detail names the field and the reason"),
                    () -> assertTrue(hostile.stream().noneMatch(branch -> results.stream()
                                    .anyMatch(r -> Objects.requireNonNull(r.detail()).contains(branch))),
                            "no detail carries the caller's name"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, onExisting.outcome(),
                            "an invalid existing branch name is refused"),
                    () -> assertEquals("branch: not a valid branch name", onExisting.detail(),
                            "the detail names the field only"),
                    () -> assertFalse(Files.exists(main.root().resolve(escape), LinkOption.NOFOLLOW_LINKS),
                            "no reference file escapes refs/ of the common directory"),
                    () -> assertTrue(paths.stream().noneMatch(Files::exists), "no target is claimed"),
                    () -> assertFalse(Files.exists(existingPath), "no target is claimed for the existing branch"),
                    () -> assertEquals(before, after, "nothing in the main working tree or its git directory changes"),
                    () -> assertEquals(1, listed(main).size(), "no working tree is created"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a branch name JGit accepts but git does not read as that branch is refused for an "
                + "addition, and only looked up by a release")
        void gitBranchNamesRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            // JGit 8.0.0 Repository.isValidRefName accepts each of them under refs/heads/
            var guarded = guardedBranchNames();
            var before = tree(main.root());

            var added = new ArrayList<GitResult<Worktree>>();
            var paths = new ArrayList<Path>();
            for (String branch : guarded) {
                var path = main.root().resolve(name());
                paths.add(path);
                added.add(operations.worktreeAdd(onNewBranch(main, path, branch)));
            }
            var released = guarded.stream().map(branch -> operations.releaseBranchReservation(main.root(), branch))
                    .toList();

            var after = tree(main.root());
            assertAll(
                    () -> assertTrue(guarded.stream().allMatch(b -> Repository.isValidRefName(Constants.R_HEADS + b)),
                            "JGit accepts every guarded name as a reference name"),
                    () -> assertAll(added.stream().<Executable>map(r -> () -> assertEquals(
                            GitOutcome.REFUSED_BY_POLICY, r.outcome(), "the addition is refused: " + r.detail()))),
                    () -> assertTrue(added.stream().allMatch(r -> "branch: not a valid branch name".equals(r.detail())),
                            "the addition's detail names the field only"),
                    () -> assertAll(released.stream().<Executable>map(r -> () -> assertEquals(
                            GitOutcome.NOT_FOUND, r.outcome(),
                            "the release applies the reference-name rule only and looks the name up: " + r.detail()))),
                    () -> assertTrue(paths.stream().noneMatch(Files::exists), "no target is claimed"),
                    () -> assertEquals(before, after, "nothing in the main working tree or its git directory changes"),
                    () -> assertEquals(1, listed(main).size(), "no working tree is created"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an addition to a bare repository is not a repository, its root holding no .git entry")
        void bareRootRefused() throws Exception {
            var bare = temp.resolve(name());
            Git.init().setBare(true).setDirectory(bare.toFile()).call().close();
            var path = bare.resolve(name());
            var before = tree(bare);

            var result = operations.worktreeAdd(WorktreeAddInput.builder().root(bare).path(path).branch(name())
                    .createBranch(true).startPoint(Constants.HEAD).build());

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, result.outcome(), "the bare root is refused"),
                    () -> assertEquals(bare.toString(), result.detail(), "the detail names the root"),
                    () -> assertFalse(Files.exists(path), "no target is claimed"),
                    () -> assertEquals(before, tree(bare), "nothing in the bare repository changes"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a linked working tree as root is refused and nothing is created")
        void linkedRootRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var linked = added(main, name());
            var path = linked.path().resolve(name());
            var branch = name();

            var result = operations.worktreeAdd(WorktreeAddInput.builder().root(linked.path()).path(path)
                    .branch(branch).createBranch(true).startPoint(Constants.HEAD).build());

            assertAll(
                    () -> assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "a linked root is refused"),
                    () -> assertEquals("root: not the main working tree", result.detail(),
                            "the detail names the field and the reason"),
                    () -> assertFalse(Files.exists(path), "no target is claimed"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "no branch is created"),
                    () -> assertEquals(2, listed(main).size(), "no working tree is added"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a target inside the git directory, its administration area or another linked working "
                + "tree is refused")
        void targetInsideAdministrationRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var linked = added(main, name());
            var gitDir = main.root().resolve(Constants.DOT_GIT);
            var inGitDir = gitDir.resolve(name());
            var inAdministration = gitDir.resolve(LinkedWorktrees.WORKTREES).resolve(name());
            var inLinked = linked.path().resolve(name());
            var before = tree(gitDir);

            var gitDirResult = operations.worktreeAdd(onNewBranch(main, inGitDir, name()));
            var administrationResult = operations.worktreeAdd(onNewBranch(main, inAdministration, name()));
            var linkedResult = operations.worktreeAdd(onNewBranch(main, inLinked, name()));

            assertAll(
                    () -> assertEquals(GitOutcome.PATH_REFUSED, gitDirResult.outcome(),
                            "a target inside the git directory is refused"),
                    () -> assertEquals(GitOutcome.PATH_REFUSED, administrationResult.outcome(),
                            "a target inside the administration area is refused"),
                    () -> assertEquals(GitOutcome.PATH_REFUSED, linkedResult.outcome(),
                            "a target inside another linked working tree is refused"),
                    () -> assertFalse(Files.exists(inGitDir), "nothing is left in the git directory"),
                    () -> assertFalse(Files.exists(inAdministration), "nothing is left in the administration area"),
                    () -> assertFalse(Files.exists(inLinked), "nothing is left in the linked working tree"),
                    () -> assertEquals(before, tree(gitDir), "the git directory is unchanged"),
                    () -> assertEquals(2, listed(main).size(), "no working tree is added"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a root outside any repository is not a repository")
        void notARepository() throws Exception {
            var plain = Files.createDirectories(temp.resolve(name())).toRealPath();

            var result = operations.worktreeAdd(WorktreeAddInput.builder().root(plain).path(plain.resolve(name()))
                    .createBranch(false).startPoint(Constants.HEAD).build());

            assertEquals(GitOutcome.NOT_A_REPOSITORY, result.outcome(), "a plain directory is no repository");
        }

        @Test
        @DisplayName("GDR-CORE-13: a checkout that would run a filter driver is refused and leaves no working tree")
        void filterDriverRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            configureFilter(main, "smudge");
            var path = main.root().resolve(name());

            var result = operations.worktreeAdd(onNewBranch(main, path, name()));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "the filter driver is refused"),
                    () -> assertEquals("process_execution", result.detail(), "the detail names the capability"),
                    () -> assertFalse(Files.exists(path), "the working tree is removed again"),
                    () -> assertFalse(Files.exists(main.admin(path.getFileName().toString())),
                            "the administration directory is removed again"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.WORKTREE_CAPABILITY_REFUSED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-12: unreadable administration files fail the add with the failure class only")
        void failed(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            branchOn(main, branch);
            corruptAdministration(main);

            var result = operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the add fails"),
                    () -> assertEquals("IOException", result.detail(), "the detail is the failure class"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a start point naming a commit JGit cannot parse is FAILED as CorruptObjectException and leaves nothing behind")
        void malformedStartCommit(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            List<ObjectId> broken;
            try (Repository repository = open(main.root())) {
                var tree = MalformedObjects.emptyTree(repository);
                broken = List.of(MalformedObjects.invalidTreeIdCommit(repository),
                        MalformedObjects.endsAfterTreeLineCommit(repository, tree),
                        MalformedObjects.parentIsItsTreeCommit(repository, tree));
            }

            assertAll(broken.stream().<Executable>map(commit -> () -> {
                var detachedPath = main.root().resolve(name());
                var branchPath = main.root().resolve(name());
                var branch = name();

                var detachedResult = operations.worktreeAdd(detached(main, detachedPath, commit.name()));
                var branchResult = operations.worktreeAdd(WorktreeAddInput.builder().root(main.root())
                        .path(branchPath).branch(branch).createBranch(true).startPoint(commit.name()).build());

                assertAll(
                        () -> assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"), detachedResult,
                                "a detached working tree"),
                        () -> assertEquals(GitResult.of(GitOutcome.FAILED, "CorruptObjectException"), branchResult,
                                "a working tree on a new branch"),
                        () -> assertFalse(Files.exists(detachedPath), "the detached target is removed again"),
                        () -> assertFalse(Files.exists(branchPath), "the target on the branch is removed again"),
                        () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "no branch is created"),
                        () -> assertEquals(List.of(), reservations(main), "no branch reservation is left"),
                        () -> assertEquals(1, listed(main).size(), "no working tree is registered"));
            }));
        }

        @ParameterizedTest(name = "[a file and a directory: {0}]")
        @ValueSource(booleans = {false, true})
        @DisplayName("GDR-CORE-12: a start point whose tree holds one name twice is a failure naming the class only and leaves nothing behind")
        void startCommitWithOneNameTwice(boolean directory, @LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            ObjectId commit;
            try (Repository repository = open(main.root())) {
                var twice = name();
                commit = MalformedObjects.commit(repository, directory
                        ? MalformedObjects.fileAndDirectoryOfOneNameTree(repository, twice, name())
                        : MalformedObjects.twoFilesOfOneNameTree(repository, twice), "m");
            }
            var path = main.root().resolve(name());
            var branch = name();

            var result = operations.worktreeAdd(WorktreeAddInput.builder().root(main.root())
                    .path(path).branch(branch).createBranch(true).startPoint(commit.name()).build());

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED,
                                    directory ? "DirCacheNameConflictException" : "IllegalStateException"), result,
                            "the tree is a failure, the detail naming the exception class, never the path"),
                    () -> assertFalse(Files.exists(path), "the target is removed again"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "no branch is created"),
                    () -> assertEquals(List.of(), reservations(main), "no branch reservation is left"),
                    () -> assertEquals(1, listed(main).size(), "no working tree is registered"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a refused checkout removes the branch it created, keeps an existing one, a retry succeeds")
        void refusedCheckoutRollsBackBranch(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var existing = name();
            var existingTip = branchOn(main, existing);
            var branch = name();
            var path = main.root().resolve(name());
            var onExisting = main.root().resolve(name());
            configureFilter(main, "smudge");

            var refused = operations.worktreeAdd(onNewBranch(main, path, branch));
            var refusedExisting = operations.worktreeAdd(onExistingBranch(main, onExisting, existing, Constants.HEAD));
            var branchAfterRefusal = refId(main.root(), Constants.R_HEADS + branch);
            var existingAfterRefusal = refId(main.root(), Constants.R_HEADS + existing);
            clearFilter(main);
            var retried = operations.worktreeAdd(onNewBranch(main, path, branch));
            var retriedExisting = operations.worktreeAdd(onExistingBranch(main, onExisting, existing, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, refused.outcome(), "the new-branch add is refused"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, refusedExisting.outcome(),
                            "the existing-branch add is refused"),
                    () -> assertNull(branchAfterRefusal, "the branch the refused add created is removed again"),
                    () -> assertEquals(existingTip, existingAfterRefusal, "the pre-existing branch is never deleted"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(), "the same new-branch add succeeds on retry"),
                    () -> assertEquals(GitOutcome.OK, retriedExisting.outcome(),
                            "the same existing-branch add succeeds on retry"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + branch),
                            "the retried branch is created at the start point"),
                    () -> assertTrue(Files.isRegularFile(path.resolve(main.files().getFirst())),
                            "the retried working tree is checked out"));
        }

        @Test
        @DisplayName("GDR-CORE-12: of concurrent additions for one target or one unused branch exactly one succeeds")
        void concurrentAdditions(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            int attempts = 4;
            var target = main.root().resolve(name());
            var sameTarget = new ArrayList<WorktreeAddInput>();
            for (int i = 0; i < attempts; i++) {
                sameTarget.add(onNewBranch(main, target, name()));
            }
            var branch = name();
            var tip = branchOn(main, branch);
            var paths = new ArrayList<Path>();
            var sameBranch = new ArrayList<WorktreeAddInput>();
            for (int i = 0; i < attempts; i++) {
                var path = main.root().resolve(name());
                paths.add(path);
                sameBranch.add(onExistingBranch(main, path, branch, Constants.HEAD));
            }

            var targetResults = concurrently(sameTarget);
            var branchResults = concurrently(sameBranch);

            var targetWinner = targetResults.stream().filter(GitResult::isOk).findFirst().orElseThrow().value();
            var branchWinner = branchResults.stream().filter(GitResult::isOk).findFirst().orElseThrow().value();
            var winnerPath = Objects.requireNonNull(branchWinner).path();
            var losers = paths.stream().filter(path -> !path.equals(winnerPath)).toList();
            var winnerStatus = Objects.requireNonNull(operations.worktreeStatus(winnerPath).value(), "the status");
            assertAll(
                    () -> assertEquals(1, count(targetResults, GitOutcome.OK), "one addition takes the target"),
                    () -> assertEquals(attempts - 1, count(targetResults, GitOutcome.ALREADY_EXISTS),
                            "every other addition finds the target taken"),
                    () -> assertEquals("gitdir: " + main.admin(Objects.requireNonNull(
                            Objects.requireNonNull(targetWinner).name())),
                            Files.readString(target.resolve(Constants.DOT_GIT)).trim(),
                            "the target belongs to the winner"),
                    () -> assertTrue(Files.isRegularFile(target.resolve(main.files().getFirst())),
                            "the winner's checkout survives"),
                    () -> assertEquals(1, count(branchResults, GitOutcome.OK), "one addition takes the branch"),
                    () -> assertEquals(attempts - 1, count(branchResults, GitOutcome.BRANCH_CHECKED_OUT),
                            "every other addition finds the branch checked out"),
                    () -> assertEquals(tip.name(), branchWinner.head(), "the winner is at the branch tip"),
                    () -> assertEquals(new WorktreeOperations.WorktreeStatus(Set.of(), Set.of(), Set.of(), Set.of(), Set.of()),
                            winnerStatus, "the winner's checkout survives complete"),
                    () -> assertTrue(losers.stream().noneMatch(Files::exists),
                            "no losing addition leaves its target behind"),
                    () -> assertEquals(3, listed(main).size(), "the main and the two winning working trees are listed"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an unknown start point is not found for an existing branch, HEAD selects its tip")
        void unknownStartPointForExistingBranch(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var tip = branchOn(main, branch);
            var unknownPath = main.root().resolve(name());
            var headPath = main.root().resolve(name());

            var unknown = operations.worktreeAdd(onExistingBranch(main, unknownPath, branch, name()));
            var byHead = operations.worktreeAdd(onExistingBranch(main, headPath, branch, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_FOUND, unknown.outcome(), "the unknown start point is not found"),
                    () -> assertEquals("startPoint: not found", unknown.detail(), "the detail names the field"),
                    () -> assertFalse(Files.exists(unknownPath), "no working tree is created"),
                    () -> assertEquals(GitOutcome.OK, byHead.outcome(), "HEAD is a supported start point"),
                    () -> assertEquals(tip.name(), Objects.requireNonNull(byHead.value()).head(),
                            "HEAD selects the branch tip"));
        }
    }

    @Nested
    @DisplayName("list")
    class ListWorktrees {

        @Test
        @DisplayName("GDR-CORE-12: the main working tree comes first, then the linked ones by name, from any root")
        void mainFirstThenByName(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var first = added(main, name());
            var second = added(main, name());
            var byName = Stream.of(first, second).sorted((a, b) -> Objects.requireNonNull(a.name())
                    .compareTo(Objects.requireNonNull(b.name()))).map(Worktree::path).toList();

            var fromMain = listed(main);
            var fromLinked = operations.worktreeList(first.path());

            var mainEntry = fromMain.getFirst();
            assertAll(
                    () -> assertEquals(main.root(), mainEntry.path(), "the main working tree comes first"),
                    () -> assertTrue(mainEntry.main(), "the first entry is the main working tree"),
                    () -> assertNull(mainEntry.name(), "the main working tree has no administrative name"),
                    () -> assertEquals(main.branch(), mainEntry.branch(), "the branch of the main working tree"),
                    () -> assertEquals(main.head().name(), mainEntry.head(), "the commit of the main working tree"),
                    () -> assertEquals(byName, fromMain.subList(1, 3).stream().map(Worktree::path).toList(),
                            "the linked working trees follow by name"),
                    () -> assertEquals(fromMain, fromLinked.value(), "a linked root lists the same working trees"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a locked working tree is listed locked, one whose directory is gone prunable")
        void lockedAndPrunable(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var locked = added(main, name());
            var gone = added(main, name());
            Files.writeString(main.admin(Objects.requireNonNull(locked.name())).resolve(LinkedWorktrees.LOCKED),
                    content());
            LinkedWorktrees.deleteTree(gone.path());

            var all = listed(main);

            var lockedEntry = all.stream().filter(w -> w.path().equals(locked.path())).findFirst().orElseThrow();
            var goneEntry = all.stream().filter(w -> w.path().equals(gone.path())).findFirst().orElseThrow();
            assertAll(
                    () -> assertTrue(lockedEntry.locked(), "the locked working tree is listed locked"),
                    () -> assertFalse(lockedEntry.prunable(), "the locked working tree is present"),
                    () -> assertTrue(goneEntry.prunable(), "the working tree without directory is prunable"),
                    () -> assertFalse(goneEntry.locked(), "the gone working tree is not locked"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a directory outside any repository is not a repository")
        void notARepository() throws Exception {
            var plain = Files.createDirectories(temp.resolve(name()));

            assertEquals(GitOutcome.NOT_A_REPOSITORY, operations.worktreeList(plain).outcome(),
                    "a plain directory is no repository");
        }

        @Test
        @DisplayName("GDR-CORE-12: unreadable administration files fail the list with the failure class only")
        void failed(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            corruptAdministration(main);

            var result = operations.worktreeList(main.root());

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the list fails"),
                    () -> assertEquals("IOException", result.detail(), "the detail is the failure class"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an entry still being initialized fails neither the list nor another removal")
        void incompleteEntrySkipped(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            // an administration directory as a concurrent addition leaves it before its gitdir and HEAD are written
            var incomplete = Files.createDirectories(main.admin(name()));
            Files.writeString(incomplete.resolve(LinkedWorktrees.LOCKED), content());

            var all = operations.worktreeList(main.root());
            var removed = operations.worktreeRemove(main.root(), worktree.path());

            assertAll(
                    () -> assertEquals(List.of(main.root(), worktree.path()),
                            Objects.requireNonNull(all.value(), "the list succeeds").stream().map(Worktree::path)
                                    .toList(),
                            "the incomplete entry is skipped, the complete one listed"),
                    () -> assertEquals(GitOutcome.OK, removed.outcome(), "the other working tree is removed"),
                    () -> assertTrue(Files.isDirectory(incomplete), "the incomplete entry is left to its owner"));
        }
    }

    @Nested
    @DisplayName("remove")
    class Remove {

        @Test
        @DisplayName("GDR-CORE-12: a clean linked working tree is removed with its administration directory")
        void removesClean(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var worktree = added(main, name());

            var result = operations.worktreeRemove(main.root(), worktree.path());

            assertAll(
                    () -> assertEquals(worktree.path(), result.value(), "the removed root is reported"),
                    () -> assertFalse(Files.exists(worktree.path()), "the working tree is deleted"),
                    () -> assertFalse(Files.exists(main.admin(Objects.requireNonNull(worktree.name()))),
                            "the administration directory is deleted"),
                    () -> assertEquals(List.of(main.root()), listed(main).stream().map(Worktree::path).toList(),
                            "only the main working tree is listed"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    GitCoreLogMessages.INFO.WORKTREE_REMOVED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-12: a prunable working tree is removed by its administration directory")
        void removesPrunable(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            LinkedWorktrees.deleteTree(worktree.path());

            var result = operations.worktreeRemove(main.root(), worktree.path());

            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the prunable working tree is removed"),
                    () -> assertFalse(Files.exists(main.admin(Objects.requireNonNull(worktree.name()))),
                            "the administration directory is deleted"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a dirty or a locked working tree is kept, the removal is never forced")
        void dirtyAndLocked(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var dirty = added(main, name());
            var locked = added(main, name());
            Files.writeString(dirty.path().resolve(main.files().getFirst()), content() + content());
            Files.writeString(main.admin(Objects.requireNonNull(locked.name())).resolve(LinkedWorktrees.LOCKED),
                    content());

            var dirtyResult = operations.worktreeRemove(main.root(), dirty.path());
            var lockedResult = operations.worktreeRemove(main.root(), locked.path());

            assertAll(
                    () -> assertEquals(GitOutcome.WORKTREE_DIRTY, dirtyResult.outcome(), "a dirty tree is kept"),
                    () -> assertEquals(dirty.path().toString(), dirtyResult.detail(), "the detail names the root"),
                    () -> assertEquals(GitOutcome.WORKTREE_LOCKED, lockedResult.outcome(), "a locked tree is kept"),
                    () -> assertTrue(Files.isDirectory(dirty.path()), "the dirty working tree remains"),
                    () -> assertTrue(Files.isDirectory(locked.path()), "the locked working tree remains"));
        }

        @Test
        @DisplayName("GDR-CORE-12: the main working tree is refused and an unknown root is not found")
        void mainRefusedUnknownNotFound(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var unknown = main.root().resolve(name());

            var mainResult = operations.worktreeRemove(main.root(), main.root());
            var unknownResult = operations.worktreeRemove(main.root(), unknown);

            assertAll(
                    () -> assertEquals(GitOutcome.PATH_REFUSED, mainResult.outcome(), "the main tree is refused"),
                    () -> assertEquals("the main working tree cannot be removed", mainResult.detail(),
                            "the detail names the reason"),
                    () -> assertEquals(GitOutcome.WORKTREE_NOT_FOUND, unknownResult.outcome(),
                            "an unknown root is not found"),
                    () -> assertTrue(Files.isRegularFile(main.root().resolve(main.files().getFirst())),
                            "the main working tree is untouched"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a dirty check that would run a filter driver is refused and keeps the working tree")
        void filterDriverRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            configureFilter(main, "clean");
            var file = worktree.path().resolve(main.files().getFirst());
            Files.setLastModifiedTime(file, FileTime.fromMillis(
                    Files.getLastModifiedTime(file).toMillis() - 60_000));

            var result = operations.worktreeRemove(main.root(), worktree.path());

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "the filter driver is refused"),
                    () -> assertEquals("process_execution", result.detail(), "the detail names the capability"),
                    () -> assertTrue(Files.isDirectory(worktree.path()), "the working tree remains"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a root outside any repository is not a repository, unreadable administration fails")
        void notARepositoryAndFailed(@LocalRepository Repository source) throws Exception {
            var plain = Files.createDirectories(temp.resolve(name()));
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            corruptAdministration(main);

            var plainResult = operations.worktreeRemove(plain, plain.resolve(name()));
            var failedResult = operations.worktreeRemove(main.root(), worktree.path());

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, plainResult.outcome(), "no repository"),
                    () -> assertEquals(GitOutcome.FAILED, failedResult.outcome(), "the removal fails"),
                    () -> assertEquals("IOException", failedResult.detail(), "the detail is the failure class"),
                    () -> assertTrue(Files.isDirectory(worktree.path()), "the working tree remains"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a replaced repository at the root is not found, a reused prunable path is kept")
        void replacedRepositoryAndReusedPath(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var replaced = added(main, name());
            var reused = added(main, name());
            Files.delete(replaced.path().resolve(Constants.DOT_GIT));
            Git.init().setDirectory(replaced.path().toFile()).call().close();
            LinkedWorktrees.deleteTree(reused.path());
            Files.createDirectories(reused.path());
            var kept = Files.writeString(reused.path().resolve(name()), content());

            var replacedResult = operations.worktreeRemove(main.root(), replaced.path());
            var reusedResult = operations.worktreeRemove(main.root(), reused.path());

            assertAll(
                    () -> assertEquals(GitOutcome.WORKTREE_NOT_FOUND, replacedResult.outcome(),
                            "another repository at the root is not the registered working tree"),
                    () -> assertEquals(replaced.path() + " is not the registered working tree",
                            replacedResult.detail(), "the detail names the path and the reason"),
                    () -> assertTrue(Files.isRegularFile(replaced.path().resolve(main.files().getFirst())),
                            "the replaced repository's files are kept"),
                    () -> assertTrue(Files.isDirectory(replaced.path().resolve(Constants.DOT_GIT)),
                            "the replaced repository is kept"),
                    () -> assertTrue(Files.isDirectory(main.admin(Objects.requireNonNull(replaced.name()))),
                            "the administration directory is kept"),
                    () -> assertEquals(GitOutcome.OK, reusedResult.outcome(), "the prunable record is removed"),
                    () -> assertFalse(Files.exists(main.admin(Objects.requireNonNull(reused.name()))),
                            "the prunable record's administration directory is deleted"),
                    () -> assertTrue(Files.isRegularFile(kept), "the directory that reuses the path is kept"));
        }
    }

    @Nested
    @DisplayName("path segments that cannot be resolved")
    class UnresolvableSegments {

        /**
         * Whether a detail names {@link FileSystemException} or a subclass of it in {@code java.nio.file}, the type the
         * JDK reports a symbolic-link loop (ELOOP) as. Which class it is differs between JDKs and platforms: a plain
         * {@code FileSystemException} on JDK 25.0.3, the subclass {@code FileSystemLoopException} on JDK 27 (observed
         * in CI run 46521514973), so the test checks the type, not a list of names.
         */
        private static boolean namesFileSystemException(@Nullable String detail) {
            if (detail == null) {
                return false;
            }
            try {
                return FileSystemException.class.isAssignableFrom(Class.forName("java.nio.file." + detail));
            } catch (ClassNotFoundException _) {
                return false;
            }
        }

        /** Whether the default file system has POSIX permissions and symbolic links, as these tests need. */
        private static boolean posix() {
            return FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
        }

        /**
         * A symbolic link that points at itself, so resolving any path through it ends in a loop; the test is skipped
         * through an assumption where the file system creates no symbolic link.
         */
        private Path loop(MainTree main) {
            var link = main.root().resolve(name());
            return symbolicLink(link, link);
        }

        @Test
        @DisplayName("GDR-CORE-12: a removal through a symbolic-link loop fails with the exception class, nothing removed")
        void removalThroughLoopFails(@LocalRepository Repository source) throws Exception {
            assumeTrue(posix(), "symbolic links on a POSIX file system");
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            var target = loop(main).resolve(name());
            var before = tree(main.root());

            var result = operations.worktreeRemove(main.root(), target);

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the loop is a failure, not a missing path"),
                    () -> assertTrue(namesFileSystemException(result.detail()),
                            "the detail is the exception class, a FileSystemException, but was " + result.detail()),
                    () -> assertEquals(before, tree(main.root()), "nothing in the main working tree changes"),
                    () -> assertTrue(Files.isDirectory(worktree.path()), "the linked working tree is kept"),
                    () -> assertEquals(2, listed(main).size(), "the linked working tree stays registered"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an addition whose target lies behind a symbolic-link loop fails, nothing claimed")
        void additionThroughLoopFails(@LocalRepository Repository source) throws Exception {
            assumeTrue(posix(), "symbolic links on a POSIX file system");
            var main = mainTree(source, temp);
            var branch = name();
            var target = loop(main).resolve(name());
            var before = tree(main.root());

            var result = operations.worktreeAdd(onNewBranch(main, target, branch));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the loop is a failure"),
                    () -> assertTrue(namesFileSystemException(result.detail()),
                            "the detail is the class of the unresolved segment, before any claim, a"
                                    + " FileSystemException, but was " + result.detail()),
                    () -> assertEquals(before, tree(main.root()), "nothing in the main working tree changes"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "no branch is created"),
                    () -> assertEquals(List.of(), reservations(main), "no branch is reserved"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a removal or an addition below a directory without access fails, nothing changed")
        void inaccessibleDirectoryFails(@LocalRepository Repository source) throws Exception {
            assumeTrue(posix(), "POSIX permissions");
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            var closed = Files.createDirectories(main.root().resolve(name()));
            var branch = name();
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("---------"));
            try {
                if (Files.isExecutable(closed)) {
                    // the superuser bypasses the permissions: the path resolves, so the same removal is no failure
                    // but a path no working tree is registered at, which shows the FAILED below comes from the denial
                    var resolved = operations.worktreeRemove(main.root(), closed.resolve(name()));
                    assertEquals(GitOutcome.WORKTREE_NOT_FOUND, resolved.outcome(),
                            "where the permissions do not bind, the path resolves and is no registered working tree");
                    return;
                }

                var removed = operations.worktreeRemove(main.root(), closed.resolve(name()));
                var addedResult = operations.worktreeAdd(onNewBranch(main, closed.resolve(name()), branch));

                assertAll(
                        () -> assertEquals(GitOutcome.FAILED, removed.outcome(), "the denied removal is a failure"),
                        () -> assertEquals("AccessDeniedException", removed.detail(),
                                "the removal detail is the exception class"),
                        () -> assertEquals(GitOutcome.FAILED, addedResult.outcome(), "the denied addition is a failure"),
                        () -> assertEquals("AccessDeniedException", addedResult.detail(),
                                "the addition detail is the exception class"),
                        () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "no branch is created"),
                        () -> assertTrue(Files.isDirectory(worktree.path()), "the linked working tree is kept"),
                        () -> assertEquals(2, listed(main).size(), "no working tree is added or removed"));
            } finally {
                Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
            }
            try (Stream<Path> entries = Files.list(closed)) {
                assertEquals(0, entries.count(), "nothing is created in the directory without access");
            }
        }

        @Test
        @DisplayName("GDR-CORE-13: a commit whose registered linked root lies behind a symbolic-link loop fails, the "
                + "index as it was")
        void commitWithLinkedRootThroughLoopFails(@LocalRepository Repository source) throws Exception {
            assumeTrue(posix(), "symbolic links on a POSIX file system");
            var main = mainTree(source, temp);
            var linked = added(main, name());
            // a link pointing at itself, outside the main working tree, so the commit does not stage it
            var loop = temp.resolve(name());
            symbolicLink(loop, loop);
            // the administration directory records the linked root behind the loop, as a path that cannot resolve
            Files.writeString(main.admin(Objects.requireNonNull(linked.name())).resolve(Constants.GITDIR_FILE),
                    loop.resolve(name()).resolve(Constants.DOT_GIT) + "\n");
            var file = name();
            Files.writeString(main.root().resolve(file), content());

            var result = operations.commit(gitCommitInput(main.root()));

            try (Repository repository = open(main.root())) {
                var staged = repository.readDirCache().getEntry(file);
                assertAll(
                        () -> assertEquals(GitOutcome.FAILED, result.outcome(),
                                "the unresolvable linked root is a failure the caller sees"),
                        () -> assertTrue(namesFileSystemException(result.detail()),
                                "the detail is the exception class, a FileSystemException, but was "
                                        + result.detail()),
                        () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + main.branch()),
                                "no commit is created"),
                        () -> assertNull(staged, "the index is written back as it was, the change not staged"));
            }
        }

        /**
         * The listing of the linked working trees fails as an I/O failure: here the area {@code worktrees} cannot be
         * opened. A failure while its entries are iterated reaches {@link LinkedWorktrees#list(Path)} as the
         * {@link IOException} its {@code DirectoryIteratorException} wraps ({@link LinkedWorktreesTest}), so it takes
         * the same path into the result.
         */
        @Test
        @DisplayName("GDR-CORE-12: a list or an addition whose listing of the linked working trees fails is FAILED")
        void unlistableWorktreesFail(@LocalRepository Repository source) throws Exception {
            assumeTrue(posix(), "POSIX permissions");
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            var area = main.admin(name()).getParent();
            var branch = name();
            var path = main.root().resolve(name());
            Files.setPosixFilePermissions(area, PosixFilePermissions.fromString("-wx------"));
            GitResult<List<Worktree>> listing;
            GitResult<Worktree> addition;
            try {
                // the superuser bypasses the permissions, so the denial must actually take effect
                assumeTrue(!Files.isReadable(area), "the permissions deny the listing to this user");

                listing = operations.worktreeList(main.root());
                addition = operations.worktreeAdd(onNewBranch(main, path, branch));
            } finally {
                Files.setPosixFilePermissions(area, PosixFilePermissions.fromString("rwx------"));
            }

            var listedResult = listing;
            var addedResult = addition;
            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, listedResult.outcome(), "the failed listing is a failure"),
                    () -> assertEquals("AccessDeniedException", listedResult.detail(),
                            "the list detail is the exception class"),
                    () -> assertEquals(GitOutcome.FAILED, addedResult.outcome(), "the failed addition is a failure"),
                    () -> assertEquals("AccessDeniedException", addedResult.detail(),
                            "the addition detail is the exception class"),
                    () -> assertFalse(Files.exists(path), "no target is left"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "no branch is created"),
                    () -> assertEquals(List.of(), reservations(main), "no branch is reserved"),
                    () -> assertTrue(Files.isDirectory(worktree.path()), "the linked working tree is kept"),
                    () -> assertEquals(2, listed(main).size(), "no working tree is added"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a missing segment and a segment below a file still resolve as missing")
        void missingSegmentStillResolves(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var missing = main.root().resolve(name()).resolve(name());
            var belowFile = main.root().resolve(main.files().getFirst()).resolve(name());

            var missingResult = operations.worktreeRemove(main.root(), missing);
            var belowFileResult = operations.worktreeRemove(main.root(), belowFile);

            assertAll(
                    () -> assertEquals(GitOutcome.WORKTREE_NOT_FOUND, missingResult.outcome(),
                            "a missing path is no registered working tree"),
                    () -> assertEquals(missing.toString(), missingResult.detail(), "the detail names the path"),
                    () -> assertEquals(GitOutcome.WORKTREE_NOT_FOUND, belowFileResult.outcome(),
                            "a path below a file is missing, not a failure"),
                    () -> assertEquals(belowFile.toString(), belowFileResult.detail(), "the detail names the path"));
        }
    }

    @Nested
    @DisplayName("commit")
    class Commit {

        @Test
        @DisplayName("GDR-CORE-13: every addition, modification and deletion is committed unsigned on the tree's branch")
        void commitsEveryChange(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            try (Repository repository = open(main.root())) {
                var config = repository.getConfig();
                // a signing request in the configuration must change nothing: commits are never signed
                config.setBoolean(ConfigConstants.CONFIG_COMMIT_SECTION, null, ConfigConstants.CONFIG_KEY_GPGSIGN,
                        true);
                config.save();
            }
            var branch = name();
            var worktree = added(main, branch);
            var modified = main.files().getFirst();
            var deleted = main.files().get(1);
            var addedFile = name();
            var modifiedContent = content() + content();
            Files.writeString(worktree.path().resolve(modified), modifiedContent);
            Files.delete(worktree.path().resolve(deleted));
            Files.writeString(worktree.path().resolve(addedFile), content());
            var input = gitCommitInput(worktree.path());

            var result = operations.commit(input);

            var info = Objects.requireNonNull(result.value(), "the commit is created: " + result.detail());
            try (Repository repository = open(main.root()); RevWalk walk = new RevWalk(repository)) {
                RevCommit commit = walk.parseCommit(ObjectId.fromString(info.id()));
                assertAll(
                        () -> assertEquals(List.of(main.head().name()), info.parents(),
                                "the commit's parent is the start of the working tree"),
                        () -> assertEquals(ObjectId.fromString(info.id()), refId(main.root(), Constants.R_HEADS + branch),
                                "the branch of the working tree moves to the commit"),
                        () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + main.branch()),
                                "the branch of the main working tree stays"),
                        () -> assertEquals(input.message(), info.message(), "the message is the input's"),
                        () -> assertEquals(input.author(), info.author(), "the author is the input's"),
                        () -> assertEquals(input.committer(), info.committer(), "the committer is the input's"),
                        () -> assertNull(commit.getRawGpgSignature(), "the commit is not signed"),
                        () -> assertEquals(modifiedContent, read(repository, commit, modified),
                                "the modification is committed"),
                        () -> assertNotNull(TreeWalk.forPath(repository, addedFile, commit.getTree()),
                                "the addition is committed"),
                        () -> assertNull(TreeWalk.forPath(repository, deleted, commit.getTree()),
                                "the deletion is committed"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-13: a commit from the main working tree moves its branch")
        void commitsInMain(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            Files.writeString(main.root().resolve(name()), content());

            var result = operations.commit(gitCommitInput(main.root()));

            var info = Objects.requireNonNull(result.value(), "the commit is created");
            assertEquals(ObjectId.fromString(info.id()), refId(main.root(), Constants.R_HEADS + main.branch()),
                    "the branch of the main working tree moves to the commit");
        }

        @Test
        @DisplayName("GDR-CORE-13: a clean working tree has nothing to commit")
        void nothingToCommit(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var worktree = added(main, branch);

            var result = operations.commit(gitCommitInput(worktree.path()));

            assertAll(
                    () -> assertEquals(GitOutcome.NOTHING_TO_COMMIT, result.outcome(), "nothing is committed"),
                    () -> assertEquals("no changes", result.detail(), "the detail names the reason"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + branch),
                            "the branch stays"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a hook present in the repository is refused and never run")
        void hookRefused(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                    "The default file system supports the posix file attribute view");
            var main = mainTree(source, temp);
            var branch = name();
            var worktree = added(main, branch);
            // the hook name is git's own
            var marker = installHook(main, "pre-commit");
            Files.writeString(worktree.path().resolve(name()), content());

            var result = operations.commit(gitCommitInput(worktree.path()));

            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "the present hook is refused"),
                    () -> assertEquals("repository_hook", result.detail(), "the detail names the capability"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + branch),
                            "nothing is committed"),
                    () -> assertFalse(Files.exists(marker), "the hook is never run"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.WORKTREE_CAPABILITY_REFUSED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-13: a present post-commit hook is refused before anything is staged or committed")
        void postCommitHookRefused(@LocalRepository Repository source) throws Exception {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                    "The default file system supports the posix file attribute view");
            var main = mainTree(source, temp);
            var branch = name();
            var worktree = added(main, branch);
            // the hook name is git's own; JGit 8.0.0 would run it only after the branch moved
            var marker = installHook(main, "post-commit");
            var file = name();
            Files.writeString(worktree.path().resolve(file), content());

            var result = operations.commit(gitCommitInput(worktree.path()));

            var status = Objects.requireNonNull(operations.worktreeStatus(worktree.path()).value(), "the status");
            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "the present hook is refused"),
                    () -> assertEquals("repository_hook", result.detail(), "the detail names the capability"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + branch),
                            "the branch tip is the stored start commit"),
                    () -> assertEquals(Set.of(file), status.untracked(), "nothing is staged"),
                    () -> assertFalse(Files.exists(marker), "the hook is never run"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a commit in the main working tree does not stage the root of a linked working tree")
        void linkedRootNotStaged(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var linked = added(main, name());
            var file = name();
            Files.writeString(main.root().resolve(file), content());

            var result = operations.commit(gitCommitInput(main.root()));

            var info = Objects.requireNonNull(result.value(), "the commit is created: " + result.detail());
            var linkedRoot = main.root().relativize(linked.path()).toString();
            try (Repository repository = open(main.root()); RevWalk walk = new RevWalk(repository)) {
                RevCommit commit = walk.parseCommit(ObjectId.fromString(info.id()));
                assertAll(
                        () -> assertEquals(commit, refId(main.root(), Constants.R_HEADS + main.branch()),
                                "the branch tip is the stored commit"),
                        () -> assertNotNull(TreeWalk.forPath(repository, file, commit.getTree()),
                                "the new file is committed"),
                        () -> assertNull(TreeWalk.forPath(repository, linkedRoot, commit.getTree()),
                                "the linked root is not committed"),
                        () -> assertNull(repository.readDirCache().getEntry(linkedRoot),
                                "the linked root is not in the index"));
            }
        }

        @Test
        @DisplayName("GDR-CORE-13: a commit in a linked working tree writes its HEAD reflog there, not into the main one")
        void linkedReflog(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var worktree = added(main, branch);
            var mainLog = main.root().resolve(Constants.DOT_GIT).resolve(Constants.LOGS).resolve(Constants.HEAD);
            var before = Files.exists(mainLog) ? Files.readAllLines(mainLog) : List.<String>of();
            Files.writeString(worktree.path().resolve(name()), content());

            var result = operations.commit(gitCommitInput(worktree.path()));

            var id = Objects.requireNonNull(result.value(), "the commit is created: " + result.detail()).id();
            var linkedLog = main.admin(Objects.requireNonNull(worktree.name())).resolve(Constants.LOGS)
                    .resolve(Constants.HEAD);
            var branchLog = main.root().resolve(Constants.DOT_GIT).resolve(Constants.LOGS)
                    .resolve(Constants.R_HEADS + branch);
            var after = Files.exists(mainLog) ? Files.readAllLines(mainLog) : List.<String>of();
            assertAll(
                    () -> assertEquals(before, after, "the main working tree's HEAD reflog is unchanged"),
                    () -> assertTrue(Files.readString(linkedLog).contains(id),
                            "the linked working tree's HEAD reflog records the commit"),
                    () -> assertTrue(Files.readString(branchLog).contains(id), "the branch reflog records the commit"));
        }

        /**
         * A reflog entry is one line. JGit 8.0.0 {@code ReflogWriter.encode} drops CR, LF and NUL from the identity
         * ({@code appendSanitizedIdent}), writes one space for each CR, CRLF and LF of the message and drops its NUL
         * ({@code appendSanitizedMessage}); JGit 8.0.0 {@code PersonIdent.appendSanitized} keeps a CR inside a name,
         * so a commit can carry one. The entries of a linked working tree are written by the library, with the
         * committer of the commit: the test lets JGit write an entry with the same identity and message, through a
         * {@code RefUpdate} of another branch, and the entries read the same.
         */
        @Test
        @DisplayName("GDR-CORE-13: the reflog entries of a linked working tree are sanitised as JGit sanitises its own")
        void linkedReflogSanitisedAsJGit(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var worktree = added(main, branch);
            var nameStart = name();
            var nameEnd = name();
            var mailbox = name();
            var committer = new Identity(nameStart + "\r" + nameEnd, mailbox + "\r@example.invalid");
            var first = name();
            var second = name();
            var third = name();
            var message = first + "\r" + second + "\0" + third;
            Files.writeString(worktree.path().resolve(name()), content());

            var result = operations.commit(GitCommitInput.builder().root(worktree.path()).message(message)
                    .author(identity()).committer(committer).build());

            var id = Objects.requireNonNull(result.value(), "the commit is created: " + result.detail()).id();
            var logs = main.root().resolve(Constants.DOT_GIT).resolve(Constants.LOGS);
            var control = Constants.R_HEADS + name();
            try (Repository repository = open(main.root()); RevWalk walk = new RevWalk(repository)) {
                RevCommit commit = walk.parseCommit(ObjectId.fromString(id));
                RefUpdate update = repository.updateRef(control);
                update.setNewObjectId(commit);
                update.setRefLogIdent(commit.getCommitterIdent());
                update.setRefLogMessage("commit: " + commit.getShortMessage(), false);
                assertEquals(RefUpdate.Result.NEW, update.update(), "JGit writes the control branch and its reflog");
            }
            var byJGit = reflogEntry(logs.resolve(control), id);
            var linkedHead = reflogEntry(main.admin(Objects.requireNonNull(worktree.name())).resolve(Constants.LOGS)
                    .resolve(Constants.HEAD), id);
            var linkedBranch = reflogEntry(logs.resolve(Constants.R_HEADS + branch), id);
            var expected = new ReflogEntry(nameStart + nameEnd + " <" + mailbox + "@example.invalid>",
                    "commit: " + first + " " + second + third);
            assertAll(
                    () -> assertEquals(expected, byJGit, "JGit writes its own entry without CR and NUL"),
                    () -> assertEquals(byJGit, linkedHead, "the HEAD entry of the linked working tree reads the same"),
                    () -> assertEquals(byJGit, linkedBranch, "its branch entry reads the same"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a root outside any repository is not a repository, a locked index fails the commit")
        void notARepositoryAndFailed(@LocalRepository Repository source) throws Exception {
            var plain = Files.createDirectories(temp.resolve(name()));
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            Files.writeString(worktree.path().resolve(name()), content());
            // git's lock file of the index of the linked working tree, as a concurrent writer leaves it
            Files.writeString(main.admin(Objects.requireNonNull(worktree.name())).resolve("index.lock"), "");

            var plainResult = operations.commit(gitCommitInput(plain));
            var failedResult = operations.commit(gitCommitInput(worktree.path()));

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, plainResult.outcome(), "no repository"),
                    () -> assertEquals(GitOutcome.FAILED, failedResult.outcome(), "the commit fails"),
                    () -> assertFalse(Objects.requireNonNull(failedResult.detail()).isBlank(),
                            "the detail names the failure class"));
        }

        private static String read(Repository repository, RevCommit commit, String path) throws IOException {
            try (TreeWalk walk = TreeWalk.forPath(repository, path, commit.getTree())) {
                assertNotNull(walk, "the path " + path + " is in the commit");
                return new String(repository.open(walk.getObjectId(0)).getBytes(), StandardCharsets.UTF_8);
            }
        }
    }

    /**
     * Registers a linked working tree through a symbolic link: the link is created outside the main working tree and
     * the administration directory's {@code gitdir} is rewritten to point through it, as {@code git worktree add}
     * records a path given through a link. Skips the test where the file system creates no symbolic links.
     */
    private Path registerThroughSymlink(MainTree main, Worktree worktree) throws IOException {
        var link = symbolicLink(temp.resolve(name()), worktree.path());
        Files.writeString(main.admin(Objects.requireNonNull(worktree.name())).resolve(Constants.GITDIR_FILE),
                link.resolve(Constants.DOT_GIT) + "\n");
        return link;
    }

    /**
     * Creates a symbolic link, or skips the test through an assumption where the file system creates none, as
     * {@code git-testing/doc/design.adoc} states for every symlink-dependent test.
     *
     * @param link   the path of the link
     * @param target the path the link points to
     * @return the link
     */
    static Path symbolicLink(Path link, Path target) {
        try {
            return Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | IOException e) {
            return Assumptions.abort("The file system creates no symbolic links: " + e.getClass().getSimpleName());
        }
    }

    @Nested
    @DisplayName("reservation and registered paths")
    class RegisteredIdentity {

        @Test
        @DisplayName("GDR-CORE-12: a new or an existing branch whose reservation another addition holds is checked out")
        void reservedBranchCheckedOut(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var commonDir = main.root().resolve(Constants.DOT_GIT);
            // a concurrent new-branch addition between its reservation and its HEAD holds these reservations
            var newBranch = name();
            var heldNew = LinkedWorktrees.reserveBranch(commonDir, Constants.R_HEADS + newBranch).orElseThrow();
            var existing = name();
            branchOn(main, existing);
            var heldExisting = LinkedWorktrees.reserveBranch(commonDir, Constants.R_HEADS + existing)
                    .orElseThrow();
            var newPath = main.root().resolve(name());
            var existingPath = main.root().resolve(name());

            var onNew = operations.worktreeAdd(onNewBranch(main, newPath, newBranch));
            var onExisting = operations.worktreeAdd(onExistingBranch(main, existingPath, existing, Constants.HEAD));
            var createdBeforeRelease = refId(main.root(), Constants.R_HEADS + newBranch);
            var heldKept = Files.exists(heldNew) && Files.exists(heldExisting);
            LinkedWorktrees.release(heldNew);
            LinkedWorktrees.release(heldExisting);
            var retried = operations.worktreeAdd(onNewBranch(main, newPath, newBranch));

            assertAll(
                    () -> assertEquals(GitOutcome.BRANCH_CHECKED_OUT, onNew.outcome(),
                            "a new branch another addition reserved is checked out"),
                    () -> assertEquals("branch: checked out in another working tree", onNew.detail(),
                            "the detail names the field and the reason"),
                    () -> assertEquals(GitOutcome.BRANCH_CHECKED_OUT, onExisting.outcome(),
                            "an existing branch a new-branch addition reserved is checked out"),
                    () -> assertNull(createdBeforeRelease, "the refused addition creates no branch"),
                    () -> assertTrue(heldKept, "the other addition's reservations are kept"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(), "once released, the addition succeeds"),
                    () -> assertFalse(Files.exists(existingPath), "the refused addition claims no target"),
                    () -> assertEquals(List.of(), reservations(main), "no reservation is left"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a working tree registered through a symbolic link is found and removed by its real path")
        void removeThroughSymlink(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var worktree = added(main, name());
            var link = registerThroughSymlink(main, worktree);

            var result = operations.worktreeRemove(main.root(), worktree.path());

            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the working tree is found by its real path"),
                    () -> assertFalse(Files.exists(worktree.path()), "the real working tree is deleted"),
                    () -> assertFalse(Files.exists(main.admin(Objects.requireNonNull(worktree.name()))),
                            "the administration directory is deleted"),
                    () -> assertTrue(Files.isSymbolicLink(link), "the link itself is not followed into a deletion"),
                    () -> assertEquals(List.of(main.root()), listed(main).stream().map(Worktree::path).toList(),
                            "only the main working tree is listed"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a prunable working tree added and removed through a symbolic link of its ancestor is found")
        void prunableRemovedThroughSymlinkedAncestor(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var alias = symbolicLink(temp.resolve(name()), main.root());
            var throughAlias = alias.resolve(name());
            var added = operations.worktreeAdd(WorktreeAddInput.builder().root(alias).path(throughAlias)
                    .branch(name()).createBranch(true).startPoint(Constants.HEAD).build());
            var worktree = Objects.requireNonNull(added.value(), "the working tree is added: " + added.detail());
            LinkedWorktrees.deleteTree(worktree.path());

            var result = operations.worktreeRemove(main.root(), throughAlias);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(),
                            "the missing path is resolved through its existing ancestor: " + result.detail()),
                    () -> assertFalse(Files.exists(main.admin(Objects.requireNonNull(worktree.name()))),
                            "the administration directory is deleted"),
                    () -> assertTrue(Files.isSymbolicLink(alias), "the link of the ancestor is kept"),
                    () -> assertEquals(List.of(main.root()), listed(main).stream().map(Worktree::path).toList(),
                            "only the main working tree is listed"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a registered working tree whose directory disappeared does not fail another removal")
        void vanishedTreeDoesNotFailRemoval(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var vanished = added(main, name());
            var removed = added(main, name());
            LinkedWorktrees.deleteTree(vanished.path());

            var result = operations.worktreeRemove(main.root(), removed.path());

            var remaining = listed(main);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the other working tree is removed"),
                    () -> assertFalse(Files.exists(removed.path()), "its directory is deleted"),
                    () -> assertEquals(2, remaining.size(), "the vanished working tree stays registered"),
                    () -> assertTrue(remaining.stream().anyMatch(w -> w.prunable()
                            && vanished.path().equals(w.path())), "the vanished working tree is listed prunable"));
        }

        @Test
        @DisplayName("GDR-CORE-13: a commit in the main working tree stages no root registered through a symbolic link")
        void linkedRootThroughSymlinkNotStaged(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var linked = added(main, name());
            registerThroughSymlink(main, linked);
            var file = name();
            Files.writeString(main.root().resolve(file), content());

            var result = operations.commit(gitCommitInput(main.root()));

            var info = Objects.requireNonNull(result.value(), "the commit is created: " + result.detail());
            var linkedRoot = main.root().relativize(linked.path()).toString();
            try (Repository repository = open(main.root()); RevWalk walk = new RevWalk(repository)) {
                RevCommit commit = walk.parseCommit(ObjectId.fromString(info.id()));
                assertAll(
                        () -> assertNotNull(TreeWalk.forPath(repository, file, commit.getTree()),
                                "the new file is committed"),
                        () -> assertNull(TreeWalk.forPath(repository, linkedRoot, commit.getTree()),
                                "the linked root is not committed"),
                        () -> assertNull(repository.readDirCache().getEntry(linkedRoot),
                                "the linked root is not in the index"));
            }
        }
    }

    /**
     * A refusing file system whose checkout of the working tree at {@code armed} fails once with an unchecked
     * exception, after running {@code before}: JGit 8.0.0 {@code Checkout.checkout} reads the modification time of
     * every file it wrote through {@link org.eclipse.jgit.util.FS#lastModifiedInstant(File)}, so the failure strikes
     * after the branch was created and the administration directory was written. By default the failure is a
     * {@link JGitInternalException}, one the addition reports as {@code FAILED}; a test of the propagation passes an
     * unexpected one.
     */
    static final class FailingCheckoutFS extends RefusingFS {

        /** An action of the fixture, run just before the failure. */
        @FunctionalInterface
        interface Action {

            void run() throws IOException;
        }

        private final Path armed;
        private final Action before;
        private final RuntimeException failure;
        private final AtomicBoolean fired = new AtomicBoolean();

        FailingCheckoutFS(Path armed, Action before) {
            this(armed, before, new JGitInternalException("an expected failure of the checkout"));
        }

        FailingCheckoutFS(Path armed, Action before, RuntimeException failure) {
            this.armed = armed;
            this.before = before;
            this.failure = failure;
        }

        @Override
        public Instant lastModifiedInstant(File f) {
            if (f.toPath().toAbsolutePath().normalize().startsWith(armed) && fired.compareAndSet(false, true)) {
                try {
                    before.run();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                throw failure;
            }
            return super.lastModifiedInstant(f);
        }
    }

    /**
     * A refusing file system that runs {@code action} once during the checkout of the working tree at {@code armed},
     * without failing the checkout, as {@link FailingCheckoutFS} does before it fails.
     */
    private static final class ActingCheckoutFS extends RefusingFS {

        private final Path armed;
        private final FailingCheckoutFS.Action action;
        private final AtomicBoolean fired = new AtomicBoolean();

        ActingCheckoutFS(Path armed, FailingCheckoutFS.Action action) {
            this.armed = armed;
            this.action = action;
        }

        @Override
        public Instant lastModifiedInstant(File f) {
            if (f.toPath().toAbsolutePath().normalize().startsWith(armed) && fired.compareAndSet(false, true)) {
                try {
                    action.run();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return super.lastModifiedInstant(f);
        }
    }

    /**
     * A refusing file system that runs {@code action} once, when JGit 8.0.0 {@code CommitCommand} looks up the
     * {@code post-commit} hook, which it does after it updated the branch; the first lookup of that hook is the
     * operation's own check before anything is staged.
     */
    private static final class PostCommitActionFS extends RefusingFS {

        private final FailingCheckoutFS.Action action;
        private final AtomicInteger lookups = new AtomicInteger();
        private final AtomicBoolean fired = new AtomicBoolean();

        PostCommitActionFS(FailingCheckoutFS.Action action) {
            this.action = action;
        }

        @Override
        public @Nullable File findHook(Repository repository, String hookName) {
            if (PostCommitHook.NAME.equals(hookName) && lookups.incrementAndGet() > 1
                    && fired.compareAndSet(false, true)) {
                try {
                    action.run();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return super.findHook(repository, hookName);
        }
    }

    /** Points the repository at an empty hooks directory, so no hook of the developer's configuration is found. */
    private void pinEmptyHooks(MainTree main) throws IOException {
        var hooks = Files.createDirectories(temp.resolve(name()));
        try (Repository repository = open(main.root())) {
            var config = repository.getConfig();
            config.setString(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_HOOKS_PATH,
                    hooks.toString());
            config.save();
        }
    }

    /** The branch reservation files in the common directory of the main working tree. */
    static List<Path> reservations(MainTree main) throws IOException {
        try (Stream<Path> entries = Files.list(main.root().resolve(Constants.DOT_GIT))) {
            return entries.filter(path -> path.getFileName().toString().startsWith("worktree-branch-")).toList();
        }
    }

    @Nested
    @DisplayName("release of a branch reservation")
    class ReleaseBranchReservation {

        /** The common directory of the main working tree, as a reservation of an addition is created in it. */
        private Path commonDir(MainTree main) {
            return main.root().resolve(Constants.DOT_GIT);
        }

        @Test
        @DisplayName("GDR-CORE-15: a reservation a crashed process left is released, and the addition succeeds again")
        void crashedProcessRecovered(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            // a distinct value: a letters-only name such as "tion" occurs by chance in the text of an INFO message
            var branch = GitGenerators.distinctTexts().next();
            var tip = branchOn(main, branch);
            // the reservation of an addition whose process ended between reserving and releasing
            var left = LinkedWorktrees.reserveBranch(commonDir(main), Constants.R_HEADS + branch).orElseThrow();
            var path = main.root().resolve(name());

            var blocked = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));
            var released = operations.releaseBranchReservation(main.root(), branch);
            var leftAfterRelease = Files.exists(left);
            var retried = operations.worktreeAdd(onExistingBranch(main, path, branch, Constants.HEAD));

            var handler = TestLoggerFactory.getTestHandler();
            assertAll(
                    () -> assertEquals(GitOutcome.BRANCH_CHECKED_OUT, blocked.outcome(),
                            "the left reservation blocks the branch no working tree has checked out"),
                    () -> assertEquals(GitOutcome.OK, released.outcome(), "the reservation is released"),
                    () -> assertEquals(Constants.R_HEADS + branch, released.value(),
                            "the result names the full branch name"),
                    () -> assertFalse(leftAfterRelease, "the reservation file is deleted"),
                    () -> assertEquals(GitOutcome.OK, retried.outcome(), "the addition succeeds again"),
                    () -> assertEquals(tip.name(), Objects.requireNonNull(retried.value()).head(),
                            "the working tree is at the branch tip"),
                    () -> assertTrue(handler.resolveLogMessagesContaining(TestLogLevel.INFO, branch).isEmpty(),
                            "no INFO message carries the branch name"),
                    () -> assertTrue(handler.resolveLogMessagesContaining(TestLogLevel.INFO,
                            main.root().toString()).isEmpty(), "no INFO message carries a path"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    GitCoreLogMessages.INFO.BRANCH_RESERVATION_RELEASED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-15: a branch without a reservation is not found")
        void noReservation(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);

            var result = operations.releaseBranchReservation(main.root(), name());

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "there is no reservation"),
                    () -> assertEquals("branch: no reservation", result.detail(),
                            "the detail names the field and the reason"),
                    () -> assertNull(result.value(), "no branch is reported"));
        }

        @Test
        @DisplayName("GDR-CORE-15: an invalid branch name is refused and deletes nothing in or outside the common directory")
        void invalidBranchNameRefused(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            // a distinct value: a letters-only name could occur by chance in the fixed words of the detail
            var escape = GitGenerators.distinctTexts().next();
            var hostile = "../../../" + escape;
            Files.writeString(temp.resolve(escape), content());
            var held = LinkedWorktrees.reserveBranch(commonDir(main), Constants.R_HEADS + name()).orElseThrow();
            var doubleDot = name() + ".." + name();
            var before = tree(temp);

            var result = operations.releaseBranchReservation(main.root(), hostile);
            var doubleDotResult = operations.releaseBranchReservation(main.root(), doubleDot);

            var detail = Objects.requireNonNull(result.detail(), "a refusal has a detail");
            assertAll(
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(), "the branch name is refused"),
                    () -> assertEquals("branch: not a valid branch name", detail, "the detail names the field only"),
                    () -> assertFalse(detail.contains(escape), "the detail does not carry the caller's name"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, doubleDotResult.outcome(),
                            "a name with two consecutive dots is refused"),
                    () -> assertFalse(Repository.isValidRefName(Constants.R_HEADS + doubleDot),
                            "JGit refuses the name with two consecutive dots"),
                    () -> assertTrue(Files.exists(held), "another reservation is kept"),
                    () -> assertEquals(before, tree(temp), "no file is deleted in or outside the common directory"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a reservation for a name only an addition refuses, HEAD or one starting refs/, is "
                + "released")
        void addOnlyRefusedNamesReleased(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var refsName = Constants.R_REFS + name();
            // reservations as another tool or an earlier version could have left them for these names
            var headReservation = LinkedWorktrees.reserveBranch(commonDir(main), Constants.R_HEADS + Constants.HEAD)
                    .orElseThrow();
            var refsReservation = LinkedWorktrees.reserveBranch(commonDir(main), Constants.R_HEADS + refsName)
                    .orElseThrow();

            var head = operations.releaseBranchReservation(main.root(), Constants.HEAD);
            var refs = operations.releaseBranchReservation(main.root(), refsName);
            var headAdded = operations.worktreeAdd(onNewBranch(main, main.root().resolve(name()), Constants.HEAD));
            var refsAdded = operations.worktreeAdd(onNewBranch(main, main.root().resolve(name()), refsName));

            assertAll(
                    () -> assertEquals(GitOutcome.OK, head.outcome(), "the reservation for HEAD is released"),
                    () -> assertEquals(Constants.R_HEADS + Constants.HEAD, head.value(), "the full name is reported"),
                    () -> assertEquals(GitOutcome.OK, refs.outcome(), "the reservation for a refs/ name is released"),
                    () -> assertEquals(Constants.R_HEADS + refsName, refs.value(), "the full name is reported"),
                    () -> assertFalse(Files.exists(headReservation), "the reservation for HEAD is deleted"),
                    () -> assertFalse(Files.exists(refsReservation), "the reservation for the refs/ name is deleted"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, headAdded.outcome(),
                            "an addition still refuses HEAD"),
                    () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, refsAdded.outcome(),
                            "an addition still refuses a name starting refs/"),
                    () -> assertEquals(List.of(), reservations(main), "no reservation is left"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a path without a repository is not a repository")
        void notARepository() throws Exception {
            var plain = Files.createDirectories(temp.resolve(name()));

            var result = operations.releaseBranchReservation(plain, name());

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, result.outcome(), "a plain directory is no repository"),
                    () -> assertEquals(plain.toString(), result.detail(), "the detail names the path"));
        }

        @Test
        @DisplayName("GDR-CORE-15: a repository without a working tree is not a repository")
        void bareRepositoryFails() throws Exception {
            var bare = temp.resolve(name());
            Git.init().setBare(true).setDirectory(bare.toFile()).call().close();
            var branch = name();
            var held = LinkedWorktrees.reserveBranch(bare.toRealPath(), Constants.R_HEADS + branch).orElseThrow();

            var result = operations.releaseBranchReservation(bare, branch);

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, result.outcome(), "the root holds no .git entry"),
                    () -> assertEquals(bare.toString(), result.detail(), "the detail names the root"),
                    () -> assertTrue(Files.exists(held), "nothing is deleted"));
        }

        @Test
        @DisplayName("GDR-CORE-15: called from a linked working tree it releases the reservation in the common directory")
        void fromLinkedRoot(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var linked = added(main, name());
            var branch = name();
            var left = LinkedWorktrees.reserveBranch(commonDir(main), Constants.R_HEADS + branch).orElseThrow();

            var result = operations.releaseBranchReservation(linked.path(), branch);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the reservation is released"),
                    () -> assertEquals(Constants.R_HEADS + branch, result.value(),
                            "the result names the full branch name"),
                    () -> assertFalse(Files.exists(left), "the reservation in the common directory is deleted"),
                    () -> assertEquals(List.of(), reservations(main), "no reservation is left"));
        }

        @Test
        @DisplayName("GDR-CORE-15: the release deletes only the named branch's reservation")
        void onlyNamedReservation(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var other = name();
            var named = LinkedWorktrees.reserveBranch(commonDir(main), Constants.R_HEADS + branch).orElseThrow();
            var kept = LinkedWorktrees.reserveBranch(commonDir(main), Constants.R_HEADS + other).orElseThrow();

            var result = operations.releaseBranchReservation(main.root(), branch);

            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the named reservation is released"),
                    () -> assertFalse(Files.exists(named), "the named reservation is deleted"),
                    () -> assertTrue(Files.exists(kept), "the other branch's reservation stays"),
                    () -> assertEquals(List.of(kept), reservations(main), "only the other reservation is left"));
        }
    }

    @Nested
    @DisplayName("result contract")
    class ResultContract {

        @Test
        @DisplayName("GDR-GEN-3: list, remove and commit on a repository without a working tree are a result")
        void bareRepositoryFails() throws Exception {
            var bare = temp.resolve(name());
            Git.init().setBare(true).setDirectory(bare.toFile()).call().close();

            var listed = operations.worktreeList(bare);
            var removed = operations.worktreeRemove(bare, bare.resolve(name()));
            var committed = operations.commit(gitCommitInput(bare));

            assertAll(
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, listed.outcome(), "the list finds no .git entry"),
                    () -> assertEquals(bare.toString(), listed.detail(), "the detail of the list names the root"),
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, removed.outcome(),
                            "the removal finds no .git entry"),
                    () -> assertEquals(bare.toString(), removed.detail(), "the detail of the removal names the root"),
                    () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, committed.outcome(),
                            "the commit finds no .git entry"),
                    () -> assertEquals(bare.toString(), committed.detail(), "the detail of the commit names the root"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an expected unchecked failure of the addition is a result and leaves nothing behind")
        void expectedFailureRolledBack(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var path = main.root().resolve(name());
            var existing = name();
            branchOn(main, existing);
            var onExisting = main.root().resolve(name());
            var failing = new JGitWorktreeOperations(new FailingCheckoutFS(path, () -> {
            }));
            var failingExisting = new JGitWorktreeOperations(new FailingCheckoutFS(onExisting, () -> {
            }));

            var result = failing.worktreeAdd(onNewBranch(main, path, branch));
            var existingResult = failingExisting.worktreeAdd(
                    onExistingBranch(main, onExisting, existing, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the expected failure is a result"),
                    () -> assertEquals("JGitInternalException", result.detail(), "the detail is the failure class"),
                    () -> assertEquals(GitOutcome.FAILED, existingResult.outcome(),
                            "the expected failure on an existing branch is a result"),
                    () -> assertFalse(Files.exists(path), "the target is removed again"),
                    () -> assertFalse(Files.exists(onExisting), "the target on the existing branch is removed again"),
                    () -> assertFalse(Files.exists(main.admin(path.getFileName().toString())),
                            "the administration directory is removed again"),
                    () -> assertFalse(Files.exists(main.admin(onExisting.getFileName().toString())),
                            "the administration directory on the existing branch is removed again"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "the created branch is deleted"),
                    () -> assertNotNull(refId(main.root(), Constants.R_HEADS + existing),
                            "the existing branch is kept"),
                    () -> assertEquals(List.of(), reservations(main), "no branch reservation is left"),
                    () -> assertEquals(1, listed(main).size(), "no working tree is registered"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an unexpected exception of the addition propagates unchanged after the rollback")
        void unexpectedFailurePropagatesRolledBack(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var path = main.root().resolve(name());
            var unexpected = new IllegalStateException(name());
            var failing = new JGitWorktreeOperations(new FailingCheckoutFS(path, () -> {
            }, unexpected));
            var input = onNewBranch(main, path, branch);

            var thrown = assertThrows(IllegalStateException.class,
                    () -> failing.worktreeAdd(input),
                    "the unexpected exception is no result");

            assertAll(
                    () -> assertSame(unexpected, thrown, "the exception reaches the caller unchanged"),
                    () -> assertFalse(Files.exists(path), "the target is removed again"),
                    () -> assertFalse(Files.exists(main.admin(path.getFileName().toString())),
                            "the administration directory is removed again"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "the created branch is deleted"),
                    () -> assertEquals(List.of(), reservations(main), "no branch reservation is left"),
                    () -> assertEquals(1, listed(main).size(), "no working tree is registered"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a created branch another writer advanced is kept, one that cannot be deleted stays")
        void branchDeletionResultRead(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var advancedBranch = name();
            var advancedPath = main.root().resolve(name());
            var advancedTo = new ObjectId[1];
            var advancing = new JGitWorktreeOperations(new FailingCheckoutFS(advancedPath, () -> {
                try (Repository repository = open(main.root())) {
                    advancedTo[0] = commit(repository, main.head(), List.of(name()));
                    setRef(repository, Constants.R_HEADS + advancedBranch, advancedTo[0]);
                }
            }));
            var currentBranch = name();
            var currentPath = main.root().resolve(name());
            // the branch becomes the main working tree's own branch, which JGit 8.0.0 RefUpdate.delete rejects
            var checkingOut = new JGitWorktreeOperations(new FailingCheckoutFS(currentPath, () -> {
                try (Repository repository = open(main.root())) {
                    var link = repository.updateRef(Constants.HEAD).link(Constants.R_HEADS + currentBranch);
                    assertEquals(RefUpdate.Result.FORCED, link, "the main working tree switches branch");
                }
            }));

            var advanced = advancing.worktreeAdd(onNewBranch(main, advancedPath, advancedBranch));
            var undeletable = checkingOut.worktreeAdd(onNewBranch(main, currentPath, currentBranch));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, advanced.outcome(), "the failed addition is a result"),
                    () -> assertEquals(advancedTo[0], refId(main.root(), Constants.R_HEADS + advancedBranch),
                            "the branch another writer advanced is kept at its new commit"),
                    () -> assertFalse(Files.exists(advancedPath), "the target is removed again"),
                    () -> assertEquals(GitOutcome.FAILED, undeletable.outcome(),
                            "the addition whose branch cannot be deleted fails as a result"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + currentBranch),
                            "the branch whose deletion was rejected stays"),
                    () -> assertFalse(Files.exists(currentPath), "the target is removed although the deletion failed"),
                    () -> assertFalse(Files.exists(main.admin(currentPath.getFileName().toString())),
                            "the administration directory is removed although the deletion failed"));
        }

        @Test
        @DisplayName("GDR-CORE-12: the branch stays reserved until the rollback of a failed addition has deleted it")
        void reservationOutlivesRollback(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var path = main.root().resolve(name());
            var second = main.root().resolve(name());
            var during = new ArrayList<GitResult<Worktree>>();
            // the failing addition's administration directory loses its HEAD, as the rollback's first step removes
            // it, so no listed working tree has the branch checked out while the created branch still exists
            var failing = new JGitWorktreeOperations(new FailingCheckoutFS(path, () -> {
                Files.delete(main.admin(path.getFileName().toString()).resolve(Constants.HEAD));
                during.add(operations.worktreeAdd(onExistingBranch(main, second, branch, Constants.HEAD)));
            }));

            var failed = failing.worktreeAdd(onNewBranch(main, path, branch));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, failed.outcome(), "the failed addition is a result"),
                    () -> assertEquals(1, during.size(), "the second addition ran during the first one"),
                    () -> assertEquals(GitOutcome.BRANCH_CHECKED_OUT, during.getFirst().outcome(),
                            "the branch of the failing addition is still reserved"),
                    () -> assertFalse(Files.exists(second), "the second addition claims no target"),
                    () -> assertNull(refId(main.root(), Constants.R_HEADS + branch), "the created branch is deleted"),
                    () -> assertEquals(List.of(), reservations(main), "no branch reservation is left"),
                    () -> assertEquals(1, listed(main).size(), "no working tree is registered"));
        }

        @Test
        @DisplayName("GDR-CORE-12: a created branch a held reference lock keeps at its start commit is reported")
        void heldRefLockReported(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var path = main.root().resolve(name());
            // git's lock file of the branch, as a concurrent writer holds it without moving the branch
            var lock = main.root().resolve(Constants.DOT_GIT).resolve(Constants.R_HEADS + branch + ".lock");
            var failing = new JGitWorktreeOperations(new FailingCheckoutFS(path, () -> Files.writeString(lock, "")));

            var result = failing.worktreeAdd(onNewBranch(main, path, branch));

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "the failed addition is a result"),
                    () -> assertEquals("JGitInternalException", result.detail(),
                            "the detail is the class of the failure that was rolled back"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + branch),
                            "the branch the lock kept is still at its start commit"),
                    () -> assertFalse(Files.exists(path), "the target is removed again"),
                    () -> assertEquals(List.of(), reservations(main), "no branch reservation is left"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.ROLLBACK_INCOMPLETE.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-13: a reflog entry that cannot be written does not fail the created commit")
        void reflogFailureKeepsCommit(@LocalRepository Repository source) throws Exception {
            // distinct values: none occurs by chance in a log message the commit did not put it in
            var distinctTexts = GitGenerators.distinctTexts();
            var main = mainTree(source, temp);
            var branch = name();
            var worktree = added(main, branch);
            // a directory where the linked working tree's HEAD reflog belongs, so the append cannot write it
            var linkedLog = main.admin(Objects.requireNonNull(worktree.name())).resolve(Constants.LOGS)
                    .resolve(Constants.HEAD);
            Files.createDirectories(linkedLog);
            Files.writeString(worktree.path().resolve(name()), content());
            var author = new Identity(distinctTexts.next(), distinctTexts.next() + "@example.invalid");
            var committer = new Identity(distinctTexts.next(), distinctTexts.next() + "@example.invalid");
            var message = distinctTexts.next();

            var result = operations.commit(GitCommitInput.builder().root(worktree.path()).message(message)
                    .author(author).committer(committer).build());

            var info = Objects.requireNonNull(result.value(), "the commit is created: " + result.detail());
            var logs = TestLoggerFactory.getTestHandler().getRecordsAsString();
            var forbidden = List.of(worktree.path().toString(), author.name(), author.email(), committer.name(),
                    committer.email(), message);
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the created commit is reported"),
                    () -> assertEquals(ObjectId.fromString(info.id()), refId(main.root(), Constants.R_HEADS + branch),
                            "the branch HEAD names is at the reported commit"),
                    () -> assertTrue(Files.isDirectory(linkedLog), "the reflog was not written"),
                    () -> assertTrue(logs.contains(info.id()), "the warning names the commit id"),
                    () -> assertAll(forbidden.stream().<Executable>map(value -> () -> assertFalse(
                            logs.contains(value), "no log message carries " + value))));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.REFLOG_NOT_WRITTEN.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-13: an invalid core.logAllRefUpdates value does not fail the created commit")
        void invalidLogAllRefUpdatesKeepsCommit(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var worktree = added(main, branch);
            // the generated letters spell none of the values JGit 8.0.0 Config.getEnum accepts for LogRefUpdates
            var invalid = name();
            try (Repository repository = open(main.root())) {
                var config = repository.getConfig();
                config.setString(ConfigConstants.CONFIG_CORE_SECTION, null,
                        ConfigConstants.CONFIG_KEY_LOGALLREFUPDATES, invalid);
                config.save();
            }
            Files.writeString(worktree.path().resolve(name()), content());

            var result = operations.commit(gitCommitInput(worktree.path()));

            var info = Objects.requireNonNull(result.value(), "the commit is created: " + result.detail());
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the created commit is reported"),
                    () -> assertEquals(ObjectId.fromString(info.id()), refId(main.root(), Constants.R_HEADS + branch),
                            "the branch is at the stored commit"),
                    () -> assertTrue(TestLoggerFactory.getTestHandler().getRecordsAsString().contains(info.id()),
                            "the warning names the commit id"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.REFLOG_NOT_WRITTEN.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-GEN-3: an invalid core.autocrlf fails commit, status and removal with the class name only")
        void invalidAutoCrlfFails(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var linked = added(main, name());
            pinEmptyHooks(main);
            Files.writeString(main.root().resolve(name()), content());
            // the hyphen keeps the value off every name JGit 8.0.0 Config.getEnum accepts for AutoCRLF or a boolean
            var invalid = "invalid-" + name();
            try (Repository repository = open(main.root())) {
                var config = repository.getConfig();
                config.setString(ConfigConstants.CONFIG_CORE_SECTION, null, ConfigConstants.CONFIG_KEY_AUTOCRLF,
                        invalid);
                config.save();
            }

            var committed = operations.commit(gitCommitInput(main.root()));
            var status = operations.worktreeStatus(main.root());
            var removed = operations.worktreeRemove(main.root(), linked.path());

            assertAll(
                    () -> assertEquals(GitOutcome.FAILED, committed.outcome(), "the commit fails as a result"),
                    () -> assertEquals("IllegalArgumentException", committed.detail(),
                            "the commit detail is the failure class only"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + main.branch()),
                            "nothing is committed"),
                    () -> assertEquals(GitOutcome.FAILED, status.outcome(), "the status fails as a result"),
                    () -> assertEquals("IllegalArgumentException", status.detail(),
                            "the status detail is the failure class only"),
                    () -> assertEquals(GitOutcome.FAILED, removed.outcome(), "the removal fails as a result"),
                    () -> assertEquals("IllegalArgumentException", removed.detail(),
                            "the removal detail is the failure class only"),
                    () -> assertTrue(Files.isDirectory(linked.path()), "the linked working tree is kept"),
                    () -> assertEquals(2, listed(main).size(), "the linked working tree stays registered"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an unexpected exception of one rollback step does not skip the steps after it")
        void unexpectedRollbackStepContinues(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var calls = new ArrayList<String>();
            var unexpected = new IllegalStateException(name());
            var branchFailure = new UncheckedIOException(new IOException(name()));
            var input = onNewBranch(main, main.root().resolve(name()), name());
            IllegalStateException thrown;
            try (Repository repository = open(main.root())) {
                var attempt = operations.new AddAttempt(repository, main.root().resolve(Constants.DOT_GIT), input,
                        input.path()) {

                    @Override
                    void releaseTarget() {
                        calls.add("releaseTarget");
                        throw unexpected;
                    }

                    @Override
                    void deleteCreatedBranch() {
                        calls.add("deleteCreatedBranch");
                        throw branchFailure;
                    }

                    @Override
                    void releaseReservation() {
                        calls.add("releaseReservation");
                    }
                };
                thrown = assertThrows(IllegalStateException.class, attempt::rollBack,
                        "the unexpected exception of the first failed step propagates");
            }

            var reported = thrown;
            assertAll(
                    () -> assertEquals(List.of("releaseTarget", "deleteCreatedBranch", "releaseReservation"), calls,
                            "every step runs, in order, although an earlier one threw an unexpected exception"),
                    () -> assertSame(unexpected, reported, "the exception reaches the caller unchanged"),
                    () -> assertArrayEquals(new Throwable[]{branchFailure}, reported.getSuppressed(),
                            "the failure of the later step is added as suppressed"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.ROLLBACK_INCOMPLETE.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-12: an I/O failure of the rollback after an expected failure is kept as suppressed")
        void ioFailureOfRollbackAfterExpectedSuppressed(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var expected = new JGitInternalException(name());
            var rollbackFailure = new UncheckedIOException(new IOException(name()));
            var input = onNewBranch(main, main.root().resolve(name()), name());
            try (Repository repository = open(main.root())) {
                var attempt = operations.new AddAttempt(repository, main.root().resolve(Constants.DOT_GIT), input,
                        input.path()) {

                    @Override
                    void releaseTarget() {
                        throw rollbackFailure;
                    }
                };

                JGitWorktreeOperations.rollBackAfterExpected(attempt, expected);
            }

            assertArrayEquals(new Throwable[]{rollbackFailure}, expected.getSuppressed(),
                    "the I/O failure of the rollback is added to the expected failure");
        }

        @Test
        @DisplayName("GDR-CORE-12: an unexpected exception of the rollback after an expected failure propagates")
        void unexpectedFailureOfRollbackAfterExpectedPropagates(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var expected = new JGitInternalException(name());
            var unexpected = new IllegalStateException(name());
            var input = onNewBranch(main, main.root().resolve(name()), name());
            IllegalStateException thrown;
            try (Repository repository = open(main.root())) {
                var attempt = operations.new AddAttempt(repository, main.root().resolve(Constants.DOT_GIT), input,
                        input.path()) {

                    @Override
                    void releaseTarget() {
                        throw unexpected;
                    }
                };

                thrown = assertThrows(IllegalStateException.class,
                        () -> JGitWorktreeOperations.rollBackAfterExpected(attempt, expected),
                        "the unexpected exception of the rollback is not caught");
            }

            assertAll(
                    () -> assertSame(unexpected, thrown, "the exception reaches the caller unchanged"),
                    () -> assertArrayEquals(new Throwable[0], expected.getSuppressed(),
                            "the unexpected exception is not added to the expected failure"));
        }

        @Test
        @DisplayName("GDR-CORE-12: an I/O failure of the rollback of a refusal is caught so the refusal is returned, "
                + "any other exception propagates")
        void ioFailureOfRollbackAfterRefusalCaught(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var checked = new IOException(name());
            var unexpected = new IllegalStateException(name());
            var input = onNewBranch(main, main.root().resolve(name()), name());
            IllegalStateException thrown;
            try (Repository repository = open(main.root())) {
                var ioFailing = operations.new AddAttempt(repository, main.root().resolve(Constants.DOT_GIT), input,
                        input.path()) {

                    @Override
                    void releaseTarget() throws IOException {
                        throw checked;
                    }
                };
                var unexpectedFailing = operations.new AddAttempt(repository, main.root().resolve(Constants.DOT_GIT),
                        input, input.path()) {

                    @Override
                    void releaseTarget() {
                        throw unexpected;
                    }
                };

                assertDoesNotThrow(() -> JGitWorktreeOperations.rollBackAfterRefusal(ioFailing),
                        "the I/O failure of the rollback does not replace the refusal");
                thrown = assertThrows(IllegalStateException.class,
                        () -> JGitWorktreeOperations.rollBackAfterRefusal(unexpectedFailing),
                        "the unexpected exception of the rollback is not caught");
            }

            assertSame(unexpected, thrown, "the exception reaches the caller unchanged");
        }

        @Test
        @DisplayName("GDR-CORE-12: an I/O failure of the rollback before an unexpected exception is caught, every step "
                + "runs")
        void ioFailureOfRollbackBeforeUnexpectedLogged(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var calls = new ArrayList<String>();
            var checked = new IOException(name());
            var unchecked = new UncheckedIOException(new IOException(name()));
            var input = onNewBranch(main, main.root().resolve(name()), name());
            try (Repository repository = open(main.root())) {
                var attempt = operations.new AddAttempt(repository, main.root().resolve(Constants.DOT_GIT), input,
                        input.path()) {

                    @Override
                    void releaseTarget() throws IOException {
                        calls.add("releaseTarget");
                        throw checked;
                    }

                    @Override
                    void releaseReservation() {
                        calls.add("releaseReservation");
                        throw unchecked;
                    }
                };

                assertDoesNotThrow(() -> JGitWorktreeOperations.rollBackBeforeUnexpected(attempt),
                        "the I/O failures of the rollback do not replace the exception being rolled back");
            }

            assertAll(
                    () -> assertEquals(List.of("releaseTarget", "releaseReservation"), calls,
                            "the reservation is released although the target release failed"),
                    () -> assertArrayEquals(new Throwable[]{unchecked}, checked.getSuppressed(),
                            "the later I/O failure is kept with the first one"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.ROLLBACK_INCOMPLETE.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-12: an unexpected exception suppressed by the I/O failure of the rollback after an "
                + "expected failure is logged, the I/O failure is kept as suppressed")
        void suppressedUnexpectedOfRollbackAfterExpectedLogged(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var expected = new JGitInternalException(name());
            var first = new IOException(name());
            var unexpected = new IllegalStateException(name());
            var input = onNewBranch(main, main.root().resolve(name()), name());
            try (Repository repository = open(main.root())) {
                var attempt = rollbackFailing(repository, main.root().resolve(Constants.DOT_GIT), input, first,
                        () -> {
                            throw unexpected;
                        });

                assertDoesNotThrow(() -> JGitWorktreeOperations.rollBackAfterExpected(attempt, expected),
                        "the suppressed unexpected exception does not propagate");
            }

            assertAll(
                    () -> assertArrayEquals(new Throwable[]{first}, expected.getSuppressed(),
                            "the I/O failure of the rollback is added to the expected failure"),
                    () -> assertArrayEquals(new Throwable[]{unexpected}, first.getSuppressed(),
                            "the unexpected exception travels as suppressed of the I/O failure"));
            assertSuppressedFailureLogged(unexpected);
        }

        @Test
        @DisplayName("GDR-CORE-12: an unexpected exception suppressed by the I/O failure of the rollback of a refusal "
                + "is logged, the I/O failure is caught")
        void suppressedUnexpectedOfRollbackAfterRefusalLogged(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var first = new IOException(name());
            var unexpected = new IllegalStateException(name());
            var input = onNewBranch(main, main.root().resolve(name()), name());
            try (Repository repository = open(main.root())) {
                var attempt = rollbackFailing(repository, main.root().resolve(Constants.DOT_GIT), input, first,
                        () -> {
                            throw unexpected;
                        });

                assertDoesNotThrow(() -> JGitWorktreeOperations.rollBackAfterRefusal(attempt),
                        "neither the I/O failure nor the suppressed unexpected exception replaces the refusal");
            }

            assertSuppressedFailureLogged(unexpected);
        }

        @Test
        @DisplayName("GDR-CORE-12: an unexpected exception suppressed by the I/O failure of the rollback before an "
                + "unexpected exception is logged, the I/O failure is caught")
        void suppressedUnexpectedOfRollbackBeforeUnexpectedLogged(@LocalRepository Repository source)
                throws Exception {
            var main = mainTree(source, temp);
            var first = new IOException(name());
            var unexpected = new IllegalStateException(name());
            var input = onNewBranch(main, main.root().resolve(name()), name());
            try (Repository repository = open(main.root())) {
                var attempt = rollbackFailing(repository, main.root().resolve(Constants.DOT_GIT), input, first,
                        () -> {
                            throw unexpected;
                        });

                assertDoesNotThrow(() -> JGitWorktreeOperations.rollBackBeforeUnexpected(attempt),
                        "neither the I/O failure nor the suppressed unexpected exception replaces the exception "
                                + "being rolled back");
            }

            assertSuppressedFailureLogged(unexpected);
        }

        @Test
        @DisplayName("GDR-CORE-12: a rollback whose suppressed exceptions are all I/O failures logs no suppressed "
                + "failure in any caller")
        void suppressedIoFailuresOfRollbackNotLogged(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var expected = new JGitInternalException(name());
            var input = onNewBranch(main, main.root().resolve(name()), name());
            try (Repository repository = open(main.root())) {
                var commonDir = main.root().resolve(Constants.DOT_GIT);
                var afterExpected = rollbackFailing(repository, commonDir, input, new IOException(name()),
                        ioFailure());
                var afterRefusal = rollbackFailing(repository, commonDir, input, new IOException(name()),
                        ioFailure());
                var beforeUnexpected = rollbackFailing(repository, commonDir, input, new IOException(name()),
                        ioFailure());

                assertAll(
                        () -> assertDoesNotThrow(
                                () -> JGitWorktreeOperations.rollBackAfterExpected(afterExpected, expected),
                                "the rollback after an expected failure catches its I/O failure"),
                        () -> assertDoesNotThrow(() -> JGitWorktreeOperations.rollBackAfterRefusal(afterRefusal),
                                "the rollback of a refusal catches its I/O failure"),
                        () -> assertDoesNotThrow(
                                () -> JGitWorktreeOperations.rollBackBeforeUnexpected(beforeUnexpected),
                                "the rollback before an unexpected exception catches its I/O failure"));
            }

            assertEquals(1, expected.getSuppressed().length, "the I/O failure is added to the expected failure");
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.ROLLBACK_SUPPRESSED_FAILURE.resolveIdentifierString());
        }

        /**
         * An attempt whose rollback fails first with the given I/O failure in the target release and then runs the
         * given action in the branch deletion, a later step.
         */
        private JGitWorktreeOperations.AddAttempt rollbackFailing(Repository repository, Path commonDir,
                WorktreeAddInput input, IOException first, Runnable laterStep) {
            return operations.new AddAttempt(repository, commonDir, input, input.path()) {

                @Override
                void releaseTarget() throws IOException {
                    throw first;
                }

                @Override
                void deleteCreatedBranch() {
                    laterStep.run();
                }
            };
        }

        /** A later rollback step that fails with an I/O failure of a directory stream. */
        private Runnable ioFailure() {
            var failure = new UncheckedIOException(new IOException(name()));
            return () -> {
                throw failure;
            };
        }

        /** The suppressed unexpected exception is logged once, with its class name and never its message. */
        private void assertSuppressedFailureLogged(IllegalStateException unexpected) {
            var logs = TestLoggerFactory.getTestHandler().getRecordsAsString();
            assertAll(
                    () -> assertTrue(logs.contains(unexpected.getClass().getSimpleName()),
                            "the log message names the class of the suppressed exception"),
                    () -> assertFalse(logs.contains(Objects.requireNonNull(unexpected.getMessage())),
                            "no log message carries the message of the suppressed exception"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.ROLLBACK_SUPPRESSED_FAILURE.resolveIdentifierString());
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.ROLLBACK_INCOMPLETE.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-12: the rollback runs the target release, the branch deletion and the reservation release "
                + "although each step before fails with an I/O failure")
        void rollBackRunsEveryStep(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var calls = new ArrayList<String>();
            var targetFailure = new UncheckedIOException(new IOException(name()));
            var branchFailure = new UncheckedIOException(new IOException(name()));
            var reservationFailure = new UncheckedIOException(new IOException(name()));
            var input = onNewBranch(main, main.root().resolve(name()), name());
            UncheckedIOException thrown;
            try (Repository repository = open(main.root())) {
                var attempt = operations.new AddAttempt(repository, main.root().resolve(Constants.DOT_GIT), input,
                        input.path()) {

                    @Override
                    void releaseTarget() {
                        calls.add("releaseTarget");
                        throw targetFailure;
                    }

                    @Override
                    void deleteCreatedBranch() {
                        calls.add("deleteCreatedBranch");
                        throw branchFailure;
                    }

                    @Override
                    void releaseReservation() {
                        calls.add("releaseReservation");
                        throw reservationFailure;
                    }
                };
                thrown = assertThrows(UncheckedIOException.class, attempt::rollBack,
                        "the rollback reports its first failure");
            }

            var reported = thrown;
            assertAll(
                    () -> assertEquals(List.of("releaseTarget", "deleteCreatedBranch", "releaseReservation"), calls,
                            "every step runs, in order, although each one before it threw"),
                    () -> assertSame(targetFailure, reported, "the first failure is thrown"),
                    () -> assertArrayEquals(new Throwable[]{branchFailure, reservationFailure}, reported.getSuppressed(),
                            "the later failures are added as suppressed, in order"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.ROLLBACK_INCOMPLETE.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-12: a failed release of the reservation after a complete addition keeps the working tree")
        void failedReservationReleaseKeepsWorktree(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var path = main.root().resolve(name());
            // the reservation becomes a non-empty directory, so Files.deleteIfExists cannot release it
            var acting = new JGitWorktreeOperations(new ActingCheckoutFS(path, () -> {
                var held = reservations(main).getFirst();
                Files.delete(held);
                Files.createDirectories(held.resolve(name()));
            }));

            var result = acting.worktreeAdd(onNewBranch(main, path, branch));

            var worktree = Objects.requireNonNull(result.value(), "the working tree is added: " + result.detail());
            assertAll(
                    () -> assertEquals(GitOutcome.OK, result.outcome(), "the complete addition is reported"),
                    () -> assertEquals(path, worktree.path(), "the result names the new working tree"),
                    () -> assertTrue(Files.isRegularFile(path.resolve(main.files().getFirst())),
                            "the checked-out working tree is kept"),
                    () -> assertEquals(main.head(), refId(main.root(), Constants.R_HEADS + branch),
                            "the created branch is kept"),
                    () -> assertEquals(2, listed(main).size(), "the working tree is registered"),
                    () -> assertEquals(1, reservations(main).size(), "the reservation is left for its release"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.RESERVATION_NOT_RELEASED.resolveIdentifierString());
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    GitCoreLogMessages.INFO.WORKTREE_ADDED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-12: an unexpected exception of the reservation release after a complete addition "
                + "propagates")
        void unexpectedReservationReleaseFailurePropagates(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var input = onNewBranch(main, main.root().resolve(name()), name());
            var unexpected = new IllegalStateException(name());
            IllegalStateException thrown;
            try (Repository repository = open(main.root())) {
                var attempt = operations.new AddAttempt(repository, main.root().resolve(Constants.DOT_GIT), input,
                        input.path()) {

                    @Override
                    void releaseReservation() {
                        throw unexpected;
                    }
                };
                var looked = GitIdentity.lookup(repository, Constants.HEAD);
                var startLookup = Objects.requireNonNull(looked.value(), "HEAD is read: " + looked.detail());
                thrown = assertThrows(IllegalStateException.class, () -> attempt.run(startLookup),
                        "the unexpected exception is not logged as an unreleased reservation");
            }

            assertSame(unexpected, thrown, "the exception reaches the caller unchanged");
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.RESERVATION_NOT_RELEASED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-CORE-13: an unexpected exception of the reflog step propagates after the commit is stored")
        void unexpectedReflogFailurePropagates(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var branch = name();
            var worktree = added(main, branch);
            pinEmptyHooks(main);
            Files.writeString(worktree.path().resolve(name()), content());
            var config = main.root().resolve(Constants.DOT_GIT).resolve(Constants.CONFIG);
            var original = Files.readString(config);
            // an unterminated section after the branch was updated: JGit 8.0.0 FileRepository.getConfig reloads the
            // outdated configuration in the reflog step and wraps its ConfigInvalidException in a plain
            // RuntimeException, which no catch by type can tell from a programming error
            var committing = new JGitWorktreeOperations(new PostCommitActionFS(
                    () -> Files.writeString(config, original + "[" + name() + "\n")));
            var input = gitCommitInput(worktree.path());

            RuntimeException thrown;
            try {
                thrown = assertThrows(RuntimeException.class, () -> committing.commit(input),
                        "the plain RuntimeException of JGit is no result");
            } finally {
                Files.writeString(config, original);
            }

            var reported = thrown;
            assertAll(
                    () -> assertEquals(RuntimeException.class, reported.getClass(),
                            "the exception is JGit's plain RuntimeException, unchanged"),
                    () -> assertNotEquals(main.head(), refId(main.root(), Constants.R_HEADS + branch),
                            "the commit and its branch are stored before the exception"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    GitCoreLogMessages.WARN.REFLOG_NOT_WRITTEN.resolveIdentifierString());
        }
    }

    @Nested
    @DisplayName("secrets (GDR-NFR-3)")
    class Secrets {

        // distinct values: a value cannot occur by chance in the names and paths of a detail or a log message
        private final TypedGenerator<String> distinctTexts = GitGenerators.distinctTexts();

        @Test
        @DisplayName("GDR-NFR-3: no log message or result detail carries a name, an e-mail address or a message, no INFO "
                + "message a path")
        void noPersonalDataInLogsOrDetails(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var author = new Identity(distinctTexts.next(), distinctTexts.next() + "@example.invalid");
            var committer = new Identity(distinctTexts.next(), distinctTexts.next() + "@example.invalid");
            var message = distinctTexts.next();
            var worktree = added(main, name());
            Files.writeString(worktree.path().resolve(name()), content());
            var input = GitCommitInput.builder().root(worktree.path()).message(message).author(author)
                    .committer(committer).build();
            var plain = Files.createDirectories(temp.resolve(name()));

            var results = new ArrayList<GitResult<?>>();
            results.add(operations.commit(input));
            results.add(operations.commit(input));
            results.add(operations.commit(GitCommitInput.builder().root(plain).message(message).author(author)
                    .committer(committer).build()));
            results.add(operations.worktreeAdd(detached(main, main.root().resolve(name()), author.email())));
            results.add(operations.worktreeAdd(
                    onExistingBranch(main, main.root().resolve(name()), committer.name(), Constants.HEAD)));
            results.add(operations.worktreeRemove(main.root(), worktree.path()));

            var details = results.stream().map(GitResult::detail).filter(Objects::nonNull).toList();
            var handler = TestLoggerFactory.getTestHandler();
            var logs = handler.getRecordsAsString();
            var forbidden = List.of(author.name(), author.email(), committer.name(), committer.email(), message);
            assertAll(
                    () -> assertEquals(2, handler.resolveLogMessagesContaining(TestLogLevel.INFO,
                            GitCoreLogMessages.PREFIX).size(), "the add and the remove are logged at INFO"),
                    () -> assertTrue(handler.resolveLogMessagesContaining(TestLogLevel.INFO,
                            worktree.path().toString()).isEmpty(), "no INFO message carries the working-tree path"),
                    () -> assertTrue(handler.resolveLogMessagesContaining(TestLogLevel.INFO,
                                    Objects.requireNonNull(worktree.name())).isEmpty(),
                            "no INFO message carries the administrative name derived from the path"),
                    () -> assertEquals(GitOutcome.OK, results.getFirst().outcome(), "the commit is created"),
                    () -> assertEquals(GitOutcome.NOTHING_TO_COMMIT, results.get(1).outcome(),
                            "the second commit has nothing to commit"),
                    () -> assertEquals(GitOutcome.OK, results.getLast().outcome(), "the committed tree is removed"),
                    () -> assertEquals(4, details.size(), "every non-success carries a detail"),
                    () -> assertTrue(details.stream().noneMatch(detail -> detail.contains("@")),
                            "no detail carries an e-mail address"),
                    () -> assertAll(forbidden.stream().<Executable>map(value -> () -> assertAll(
                            () -> assertTrue(details.stream().noneMatch(detail -> detail.contains(value)),
                                    "no detail carries " + value),
                            () -> assertFalse(logs.contains(value), "no log message carries " + value)))));
        }
    }

    @Nested
    @DisplayName("an identity lookup that cannot read the repository")
    class FailedLookup {

        /**
         * GDR-GEN-3: the start point is looked up after every guard that reads no reference, so a reference database
         * damaged on disk is the lookup's {@code FAILED} with its own detail, and nothing is claimed. The damage is a
         * {@code packed-refs} line without the space between id and name, which JGit 8.0.0
         * {@code RefDirectory.parsePackedRefs} reads as an {@link IOException} on every read of all references.
         * <p>
         * The lookup of an existing branch ({@code existingBranchStart}) reads the same reference database a moment
         * later in the same call; no fixture can let the first read succeed and the second fail, so that branch has no
         * test.
         */
        @Test
        @DisplayName("GDR-GEN-3: a start point that cannot be looked up is FAILED, nothing is added")
        void startPoint(@LocalRepository Repository source) throws Exception {
            var main = mainTree(source, temp);
            var line = GitGenerators.distinctTexts().next();
            Files.writeString(main.root().resolve(Constants.DOT_GIT).resolve(Constants.PACKED_REFS), line + "\n");
            var path = main.root().resolve(name());

            var result = operations.worktreeAdd(detached(main, path, Constants.HEAD));

            assertAll(
                    () -> assertEquals(GitResult.of(GitOutcome.FAILED, "repository not readable: IOException"),
                            result, "the lookup failure is the result, with its own detail"),
                    () -> assertFalse(Objects.requireNonNull(result.detail()).contains(line),
                            "the detail carries nothing of the damaged file"),
                    () -> assertFalse(Files.exists(path, LinkOption.NOFOLLOW_LINKS), "the target is not created"),
                    () -> assertFalse(Files.exists(main.root().resolve(Constants.DOT_GIT)
                            .resolve(LinkedWorktrees.WORKTREES)), "no administration directory is written"));
        }
    }
}
