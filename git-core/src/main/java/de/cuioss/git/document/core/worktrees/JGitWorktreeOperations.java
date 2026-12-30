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

import static de.cuioss.git.document.core.GitCoreLogMessages.INFO;
import static de.cuioss.git.document.core.GitCoreLogMessages.WARN;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import de.cuioss.git.document.core.CapabilityRefusedException;
import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryOperations.Identity;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.api.CommitCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.EmptyCommitException;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheCheckout;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.errors.NoWorkTreeException;
import org.eclipse.jgit.errors.RepositoryNotFoundException;
import org.eclipse.jgit.hooks.CommitMsgHook;
import org.eclipse.jgit.hooks.PostCommitHook;
import org.eclipse.jgit.hooks.PreCommitHook;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.CoreConfig;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.RefUpdate.Result;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.util.FS;
import org.jspecify.annotations.Nullable;

/**
 * The working-tree operations on JGit (checked against JGit 8.0.0), in process and without a {@code git}
 * installation.
 * <p>
 * JGit has no command that adds or removes a linked working tree, so the administration files are read and written
 * natively in git's own layout ({@link LinkedWorktrees}). Every repository is opened with a {@link RefusingFS}, so no
 * operation starts a process through the repository's file system; an operation that would run a present hook or a
 * filter driver ends {@link GitOutcome#REFUSED_BY_POLICY} with the refused capability in the detail (GDR-CORE-13). The
 * one process start outside it is JGit's process-wide {@code SystemReader}, which the operations leave untouched; it
 * is prevented only where the application installed {@link RefusingFS#systemReader} before any JGit use. Commits are
 * never signed.
 * <p>
 * The start point and the branch of a new working tree are classified by {@link GitIdentity}: an ambiguous name is
 * refused as {@link GitOutcome#AMBIGUOUS} with its candidates, an abbreviated or unknown one as
 * {@link GitOutcome#NOT_FOUND}, and only a supported identity, exactly one reference or a full commit id, is resolved.
 * <p>
 * Before an addition claims anything, it is guarded in this order: the repository must not keep its references in
 * the {@code reftable} format ({@link GitOutcome#REFUSED_BY_POLICY}); the root must be the main working tree, not a
 * linked one ({@link GitOutcome#PATH_REFUSED}); the branch, new or existing, must form a valid reference name
 * {@code refs/heads/<branch>} by JGit 8.0.0 {@link Repository#isValidRefName(String)} and be a branch name git
 * accepts, so not {@code HEAD}, not {@code @}, without a leading {@code -}, without a component ending {@code .lock}
 * and not starting {@code refs/} ({@link GitOutcome#REFUSED_BY_POLICY}, the detail naming the field, never the
 * string); the target must lie inside the root, outside the git directory with its administration area and outside
 * every registered linked working tree ({@link GitOutcome#PATH_REFUSED}). A bare root holds no {@code .git} entry and
 * is {@link GitOutcome#NOT_A_REPOSITORY} before the guards. Only then is the start point classified and the target
 * claimed.
 * <p>
 * An invalid configuration value an operation reads ends {@link GitOutcome#FAILED} with the failure class only: JGit
 * 8.0.0 reads {@code core.autocrlf} and the other {@code WorkingTreeOptions} keys with {@code Config.getEnum}, which
 * throws {@link IllegalArgumentException} for a value that names no constant, wherever a {@code FileTreeIterator} or a
 * checkout is built, that is in {@link #commit}, {@link #worktreeStatus}, the status check of {@link #worktreeRemove}
 * and the checkout of {@link #worktreeAdd}.
 * <p>
 * Only the failures the called code is known to raise end as a result (checked against the JGit 8.0.0 sources): an
 * {@link IOException}, JGit's {@code CheckoutConflictException}, {@code MissingObjectException} and
 * {@code IncorrectObjectTypeException} included; a {@link GitAPIException} of a command; a
 * {@link JGitInternalException}, {@link CapabilityRefusedException} included; the {@link IllegalArgumentException} of an
 * invalid configuration value or of {@code RevisionSyntaxException}; the {@link NoWorkTreeException} of a repository
 * without a working tree, which the list reaches for a linked working tree of a bare repository; in {@link #worktreeAdd}, the {@link LargeObjectException} of the tree reads of
 * {@code DirCacheCheckout} and the {@link UncheckedIOException} of a directory stream. A start commit of
 * {@link #worktreeAdd} whose tree holds one name twice ends {@link GitOutcome#FAILED} before the checkout, through
 * {@link RepositoryReader#readIndex}, the detail naming the class JGit 8.0.0 {@code DirCacheBuilder} throws
 * ({@code IllegalStateException} for two files, {@code DirCacheNameConflictException} for a file and a directory); no
 * other {@link IllegalStateException} is a result. The start commit of
 * {@link #worktreeAdd} is parsed through {@link RepositoryReader#parseCommit}, so a start commit JGit cannot parse, one
 * above the 5 MiB cache limit of {@code RevWalk} included, is a {@link org.eclipse.jgit.errors.CorruptObjectException}
 * with the JGit exception as its cause, and ends {@link GitOutcome#FAILED} after the rollback. Every other exception,
 * a programming error among them, propagates
 * unchanged to the caller of the operation; an addition it interrupts is rolled back first.
 * <p>
 * Details name the input field, a path, a reference of the repository or a commit id, and log messages a commit id,
 * never an author or committer name, an e-mail address, a commit message or the message of a failure (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class JGitWorktreeOperations implements WorktreeOperations {

    private static final CuiLogger LOGGER = new CuiLogger(JGitWorktreeOperations.class);

    /** The name of the input argument, reported by the null checks. */
    private static final String INPUT_ARGUMENT = "input";

    /** The name of the value of a result, reported by the null check of an ok result. */
    private static final String VALUE = "value";

    /** The name of the detail of a result, reported by the null check of a result that is not ok. */
    private static final String DETAIL = "detail";

    /** The input field of the start point. */
    private static final String START_POINT = "startPoint";

    /** The input field of the branch. */
    private static final String BRANCH = "branch";

    /** The input field of the root. */
    private static final String ROOT = "root";

    /** The suffix of git's lock files, which no component of a branch name may end with. */
    private static final String LOCK_SUFFIX = ".lock";

    /** The detail of a branch name that is no valid reference name; it never carries the caller's string. */
    private static final String INVALID_BRANCH = BRANCH + ": not a valid branch name";

    /** The detail suffix of an input field whose value names nothing in the repository. */
    private static final String NOT_FOUND_SUFFIX = ": not found";

    /** The reason of a refused abbreviated start point. */
    private static final String ABBREVIATED_COMMIT_ID = ": abbreviated commit id";

    /** The detail of a branch checked out, or being checked out, in another working tree. */
    private static final String CHECKED_OUT = BRANCH + ": checked out in another working tree";

    /**
     * The detail of an operation on a linked working tree of a repository that keeps its references in the
     * {@code reftable} format, and of the addition of one.
     */
    private static final String REFTABLE_LINKED = "a linked working tree of a reftable repository";

    /** The detail of a removal or a release refused for a working tree that holds the repository of a submodule. */
    private static final String HOLDS_SUBMODULE = "the working tree holds the repository of a submodule";

    /** The detail of a commit of every change refused for a directory whose {@code .git} entry gives no commit. */
    private static final String GIT_ENTRY_WITHOUT_COMMIT = "a directory with a .git entry holds no commit";

    /** The refused capability of a present hook, as {@link RefusingFS} names it. */
    private static final String REPOSITORY_HOOK = "repository_hook";

    /** The hooks JGit 8.0.0 {@code CommitCommand} runs, the post-commit hook after the branch is updated. */
    private static final List<String> COMMIT_HOOKS =
            List.of(PreCommitHook.NAME, CommitMsgHook.NAME, PostCommitHook.NAME);

    private final FS fs;

    /** Creates the operations on a {@link RefusingFS}. */
    public JGitWorktreeOperations() {
        this(new RefusingFS());
    }

    /**
     * Creates the operations on the given file system; the test seam for failures no file-system condition provokes.
     *
     * @param fs the file system every repository is opened with
     */
    JGitWorktreeOperations(FS fs) {
        this.fs = Objects.requireNonNull(fs, "fs");
    }

    @Override
    public GitResult<Worktree> worktreeAdd(WorktreeAddInput input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        try (Repository main = openRepository(input.root())) {
            return addWorktree(main, input);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    /**
     * Adds the working tree after the guards, in this order: the repository must not keep its references in the
     * {@code reftable} format (see {@link #refuseLinkedReftable}), the root must be the main working tree, the branch
     * name must be valid, the target must lie inside the root and outside the git directory and every registered
     * linked working tree, and the start point must be supported. Nothing is claimed before every guard passed.
     */
    private GitResult<Worktree> addWorktree(Repository main, WorktreeAddInput input) throws IOException {
        if (isReftable(main)) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, REFTABLE_LINKED);
        }
        Path commonDir = main.getCommonDirectory().toPath().toRealPath();
        if (!Files.isSameFile(main.getDirectory().toPath(), commonDir)) {
            return GitResult.of(GitOutcome.PATH_REFUSED, ROOT + ": not the main working tree");
        }
        String branch = input.branch();
        if (branch != null) {
            Optional<GitResult<Worktree>> invalid = refuseBranchName(branch);
            if (invalid.isPresent()) {
                return invalid.get();
            }
        }
        Path target = canonical(input.path());
        Optional<GitResult<Worktree>> refusedTarget = refuseTarget(input, commonDir, target);
        if (refusedTarget.isPresent()) {
            return refusedTarget.get();
        }
        GitResult<GitIdentity.Lookup> looked = GitIdentity.lookup(main, input.startPoint());
        if (!looked.isOk()) {
            return withoutValue(looked);
        }
        var startLookup = Objects.requireNonNull(looked.value(), VALUE);
        Optional<GitResult<Worktree>> refused = refuseStartPoint(startLookup);
        if (refused.isPresent()) {
            return refused.get();
        }
        var attempt = new AddAttempt(main, commonDir, input, target);
        boolean settled = false;
        try {
            GitResult<Worktree> result = attempt.run(startLookup);
            settled = true;
            if (!result.isOk()) {
                rollBackAfterRefusal(attempt);
            }
            return result;
        } catch (IOException | UncheckedIOException | JGitInternalException | IllegalArgumentException
                | NoWorkTreeException | LargeObjectException e) {
            settled = true;
            rollBackAfterExpected(attempt, e);
            return failure(e);
        } finally {
            if (!settled) {
                rollBackBeforeUnexpected(attempt);
            }
        }
    }

    /**
     * Rolls back an attempt that an expected failure ended, before that failure becomes the result. Every rollback step
     * runs (see {@link AddAttempt#rollBack()}). When the first step that failed failed with an I/O failure
     * ({@link IOException}, {@link UncheckedIOException}), that failure, carrying the later ones as suppressed, is
     * added to the expected failure as suppressed; {@link AddAttempt#rollBack()} has logged it already, and every
     * unexpected exception of a later step suppressed by it is logged as well (see
     * {@link #logUnexpectedSuppressed(Exception)}) and not propagated. When the first step that failed failed with any
     * other exception, that exception is not caught: it propagates unchanged after every step ran, and the expected
     * failure is dropped.
     *
     * @param attempt the attempt to roll back
     * @param failure the expected failure that ended it
     */
    static void rollBackAfterExpected(AddAttempt attempt, Exception failure) {
        try {
            attempt.rollBack();
        } catch (IOException | UncheckedIOException cleanup) {
            logUnexpectedSuppressed(cleanup);
            failure.addSuppressed(cleanup);
        }
    }

    /**
     * Rolls back an attempt that ended with a refusal or a failed result, so the refusal is returned with its own outcome
     * and detail. Every rollback step runs (see {@link AddAttempt#rollBack()}). Only an I/O failure of the rollback
     * ({@link IOException}, {@link UncheckedIOException}) is caught and logged at debug level, so it does not replace the
     * refusal, whose cause the caller needs; {@link AddAttempt#rollBack()} has logged the incomplete rollback already.
     * Every unexpected exception of a later step suppressed by that I/O failure is logged (see
     * {@link #logUnexpectedSuppressed(Exception)}) and not propagated. Any other exception of the first failed rollback
     * step is not caught: it propagates after every step ran. Package-private for the test of its I/O-failure path, as
     * {@link #rollBackAfterExpected} is.
     *
     * @param attempt the attempt to roll back
     */
    static void rollBackAfterRefusal(AddAttempt attempt) {
        try {
            attempt.rollBack();
        } catch (IOException | UncheckedIOException cleanup) {
            logUnexpectedSuppressed(cleanup);
            LOGGER.debug("Rollback of a refused addition failed: %s", cleanup.getClass().getSimpleName());
        }
    }

    /**
     * Rolls back an attempt that an unexpected exception is leaving, so the exception propagates without the claimed
     * target, the created branch or the reservation left behind. Every rollback step runs (see
     * {@link AddAttempt#rollBack()}). Only an I/O failure of the rollback ({@link IOException},
     * {@link UncheckedIOException}) is caught and logged at debug level, so it does not replace the exception being
     * rolled back; {@link AddAttempt#rollBack()} has logged the incomplete rollback already. Every unexpected exception
     * of a later step suppressed by that I/O failure is logged (see {@link #logUnexpectedSuppressed(Exception)}) and not
     * propagated. Any other exception of the first failed rollback step is not caught: it propagates after every step
     * ran and replaces the exception being rolled back. Package-private for the test of its I/O-failure path, as
     * {@link #rollBackAfterExpected} is.
     *
     * @param attempt the attempt to roll back
     */
    static void rollBackBeforeUnexpected(AddAttempt attempt) {
        try {
            attempt.rollBack();
        } catch (IOException | UncheckedIOException cleanup) {
            logUnexpectedSuppressed(cleanup);
            LOGGER.debug("Rollback of an addition left by an unexpected exception failed: %s",
                    cleanup.getClass().getSimpleName());
        }
    }

    /**
     * Logs every exception suppressed by the I/O failure of a rollback that is not itself an I/O failure: an unexpected
     * exception of a later rollback step, which the try-with-resources statement of {@link AddAttempt#rollBack()} added
     * to the first failure as suppressed. A suppressed {@link IOException} or {@link UncheckedIOException} is summarised
     * by {@code ROLLBACK_INCOMPLETE} already and logged no further. Each unexpected one is logged once with its class
     * name only, never its message (GDR-NFR-3), and not propagated.
     *
     * @param cleanup the I/O failure of the rollback the callers caught
     */
    private static void logUnexpectedSuppressed(Exception cleanup) {
        for (Throwable suppressed : cleanup.getSuppressed()) {
            if (!(suppressed instanceof IOException) && !(suppressed instanceof UncheckedIOException)) {
                LOGGER.warn(WARN.ROLLBACK_SUPPRESSED_FAILURE, suppressed.getClass().getSimpleName());
            }
        }
    }

    /**
     * One addition of a linked working tree, with everything it claimed, so that a refused or failed addition undoes
     * exactly what it did: the target it claimed, the branch reservation it holds, the branch it created and the
     * administration directory it wrote, never anything another addition owns. The claim is recorded in the
     * reservation of the branch, so a process that ends before the rollback leaves what
     * {@link AbandonedAddition} removes. Package-private and not final, with
     * package-private rollback steps, for the test of the wiring of {@link #rollBack()}: no file-system condition makes
     * a step of a real rollback fail with an {@link UncheckedIOException} or an unexpected exception.
     */
    class AddAttempt {

        private final Repository main;
        private final Path commonDir;
        private final WorktreeAddInput input;
        private final Path target;

        /** Whether this attempt owns the target's {@code .git} file. */
        private boolean claimed;

        /** Whether this attempt created the target directory. */
        private boolean createdDirectory;

        private @Nullable Path reservation;
        private @Nullable String createdBranchRef;
        private @Nullable ObjectId createdBranchId;
        private @Nullable Path admin;

        AddAttempt(Repository main, Path commonDir, WorktreeAddInput input, Path target) {
            this.main = main;
            this.commonDir = commonDir;
            this.input = input;
            this.target = target;
        }

        /**
         * Checks the start commit out into the target. JGit 8.0.0 {@code DirCacheCheckout} builds the index through a
         * {@code DirCacheBuilder}, which throws an {@link IllegalStateException} for a tree JGit's index refuses for
         * a name it holds twice; the tree is read once before, so that this failure alone is a result and every other
         * {@link IllegalStateException} of the checkout propagates.
         *
         * @param start the start commit
         * @return the index of the start commit as read before the checkout, or {@link GitOutcome#FAILED} for a tree
         *         {@link RepositoryReader#readIndex} refuses, nothing checked out
         */
        private GitResult<DirCache> checkOut(ObjectId start) throws IOException {
            try (Repository linked = openRepository(target); RevWalk walk = RepositoryReader.walk(linked)) {
                RevCommit commit = RepositoryReader.parseCommit(walk, start);
                GitResult<DirCache> readable = RepositoryReader.readIndex(walk.getObjectReader(), commit.getTree());
                if (readable.isOk()) {
                    var checkout = new DirCacheCheckout(linked, linked.lockDirCache(), commit.getTree());
                    checkout.setFailOnConflict(true);
                    checkout.checkout();
                }
                return readable;
            }
        }

        /**
         * Reserves the branch for this attempt and records its target in the reservation.
         *
         * @param branchRef the full name of the branch
         * @return whether the branch is reserved; {@code false} when another addition or working tree holds it
         */
        private boolean reserve(String branchRef) throws IOException {
            reservation = LinkedWorktrees.reserveBranch(commonDir, branchRef).orElse(null);
            if (reservation == null) {
                return false;
            }
            // the reservation is this attempt's from here on, so a record that fails is rolled back with it
            LinkedWorktrees.recordClaim(reservation, new LinkedWorktrees.Claim(
                    main.getWorkTree().toPath().toRealPath(), target, createdDirectory));
            return true;
        }

        GitResult<Worktree> run(GitIdentity.Lookup startLookup) throws IOException {
            if (!claimTarget()) {
                return GitResult.of(GitOutcome.ALREADY_EXISTS, target.toString());
            }
            String branch = input.branch();
            String branchRef = branch == null ? null : Constants.R_HEADS + branch;
            boolean existingBranch = branchRef != null && !input.createBranch();
            // every branch, new or existing, is reserved before it is checked, so of two additions for one branch
            // exactly one gets past the check (the atomic Files.createFile reservation in the common directory)
            if (branchRef != null && !reserve(branchRef)) {
                return GitResult.of(GitOutcome.BRANCH_CHECKED_OUT, CHECKED_OUT);
            }
            StartPoint resolved = existingBranch
                    ? existingBranchStart(main, commonDir, Objects.requireNonNull(branch), branchRef)
                    : newStart(main, input, startLookup, branchRef);
            GitResult<Worktree> refusal = resolved.refusal();
            if (refusal != null) {
                return refusal;
            }
            ObjectId start = Objects.requireNonNull(resolved.id(), "id");
            if (existingBranch && GitIdentity.isFullCommitId(input.startPoint())
                    && !start.name().equalsIgnoreCase(input.startPoint())) {
                return GitResult.of(GitOutcome.IDENTITY_MISMATCH,
                        "the branch is at " + start.name() + ", not " + input.startPoint());
            }
            if (branchRef != null && !existingBranch) {
                Optional<GitResult<Worktree>> notCreated = createBranch(branchRef, start, startLookup);
                if (notCreated.isPresent()) {
                    return notCreated.get();
                }
            }
            Path created = LinkedWorktrees.create(commonDir, target, branchRef != null ? branchRef : start.name());
            admin = created;
            GitResult<DirCache> checkedOut = checkOut(start);
            if (!checkedOut.isOk()) {
                return withoutValue(checkedOut);
            }
            LinkedWorktrees.unlock(created);
            // the reservation is held until the working tree is complete, so no other addition registers the branch
            // while a failed checkout is still being rolled back
            releaseCompletedReservation();
            LOGGER.info(INFO.WORKTREE_ADDED, start.name());
            return GitResult.ok(Worktree.builder()
                    .path(target)
                    .name(created.getFileName().toString())
                    .branch(branch)
                    .head(start.name())
                    .main(false)
                    .locked(false)
                    .prunable(false)
                    .build());
        }

        /**
         * Claims the target: a missing target directory is created with {@link Files#createDirectory}, so of two
         * concurrent claims exactly one creates it; in the directory the target's {@code .git} file is created with
         * {@link Files#createFile}, the narrowest claim of an existing empty directory, which also fails for every
         * claim but one. A directory that holds more than the claimed {@code .git} file was written by someone else,
         * so only the claimed file is removed again.
         */
        private boolean claimTarget() throws IOException {
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectories(Objects.requireNonNull(target.getParent(), "parent"));
                try {
                    Files.createDirectory(target);
                } catch (FileAlreadyExistsException _) {
                    return false;
                }
                createdDirectory = true;
            }
            Path gitFile = target.resolve(Constants.DOT_GIT);
            try {
                Files.createFile(gitFile);
            } catch (FileAlreadyExistsException _) {
                createdDirectory = false;
                return false;
            }
            claimed = true;
            try (var entries = Files.list(target)) {
                if (entries.count() > 1) {
                    claimed = false;
                    createdDirectory = false;
                    Files.delete(gitFile);
                    return false;
                }
            }
            return true;
        }

        /**
         * Creates the new branch at the start, only if it does not exist. A concurrent creation of the same branch
         * wins the compare-and-swap from the zero id, and this attempt ends {@link GitOutcome#ALREADY_EXISTS}.
         */
        private Optional<GitResult<Worktree>> createBranch(String branchRef, ObjectId start,
                GitIdentity.Lookup startLookup) throws IOException {
            var update = main.updateRef(branchRef);
            update.setNewObjectId(start);
            update.setExpectedOldObjectId(ObjectId.zeroId());
            update.setRefLogMessage("branch: Created from " + startLookup.target().orElseThrow(), false);
            Result result = RepositoryReader.update(main, update);
            if (result == Result.NEW) {
                createdBranchRef = branchRef;
                createdBranchId = start;
                return Optional.empty();
            }
            if (RepositoryReader.reference(main, branchRef).orElse(null) != null) {
                return Optional.of(GitResult.of(GitOutcome.ALREADY_EXISTS, BRANCH + ": already exists"));
            }
            return Optional.of(GitResult.of(GitOutcome.FAILED, "branch creation: " + result));
        }

        void releaseReservation() throws IOException {
            Path held = reservation;
            if (held != null) {
                reservation = null;
                LinkedWorktrees.release(held);
            }
        }

        /**
         * Releases the reservation of a complete working tree. The working tree is registered and checked out, so a
         * release that fails does not fail the addition: the working tree is kept, the failure is logged without an
         * argument, and the reservation left behind is released by
         * {@link WorktreeOperations#releaseBranchReservation(Path, String)}.
         */
        private void releaseCompletedReservation() {
            try {
                releaseReservation();
            } catch (IOException _) {
                // the working tree is complete: Files.deleteIfExists of the reservation file fails with an
                // IOException only, which must not reach the rollback that would delete the working tree
                LOGGER.warn(WARN.RESERVATION_NOT_RELEASED);
            }
        }

        /** Releases the claimed target: the directory this attempt created, else only what it wrote into it. */
        void releaseTarget() throws IOException {
            if (!claimed) {
                return;
            }
            claimed = false;
            if (createdDirectory) {
                LinkedWorktrees.deleteTree(target);
                return;
            }
            try (var entries = Files.list(target)) {
                for (Path entry : entries.toList()) {
                    LinkedWorktrees.deleteTree(entry);
                }
            }
        }

        /**
         * Deletes the branch this attempt created, only while it still points at the commit it was created at, so a
         * branch another writer advanced in the meantime is kept. The result of the deletion is read: a forced
         * update or no change is the deleted branch; after a lock failure or a rejection the branch is read again
         * (JGit 8.0.0 {@code RefUpdate.delete} returns {@code LOCK_FAILURE} both for a held reference lock and for an
         * expected id the branch is no longer at), and every other result, an I/O failure among them, is raised so the
         * rollback reports it.
         */
        void deleteCreatedBranch() throws IOException {
            String branchRef = createdBranchRef;
            ObjectId id = createdBranchId;
            if (branchRef == null || id == null) {
                return;
            }
            createdBranchRef = null;
            RefUpdate delete = main.updateRef(branchRef);
            delete.setExpectedOldObjectId(id);
            delete.setForceUpdate(true);
            Result result = RepositoryReader.delete(main, delete);
            switch (result) {
                case FORCED, NO_CHANGE -> {
                    // deleted
                }
                case LOCK_FAILURE, REJECTED -> confirmNotLeft(branchRef, id, result);
                default -> throw new IOException("branch deletion: " + result);
            }
        }

        /**
         * Reads the branch again after a deletion that did not delete it: an absent branch was deleted, a branch at
         * another commit was advanced by another writer and is kept, and a branch still at the commit this attempt
         * created it at is left behind, which is raised so the rollback reports it rather than leaving it silently.
         */
        private void confirmNotLeft(String branchRef, ObjectId id, Result result) throws IOException {
            @Nullable Ref current = RepositoryReader.reference(main, branchRef).orElse(null);
            if (current != null && id.equals(current.getObjectId())) {
                throw new IOException("branch deletion incomplete: " + result);
            }
        }

        /**
         * Undoes the attempt in reverse order: the administration directory, the target, the created branch, the
         * reservation. Every step runs, whatever an earlier one threw: the later steps are the resources of one
         * try-with-resources statement, so they are closed in that order also while the exception of an earlier step
         * propagates. The first exception propagates unchanged, with the exceptions of the later steps added as
         * suppressed, in order; the rollback catches nothing. The created branch is deleted before the reservation is
         * released, so no other addition registers the branch while this attempt may still delete it. An incomplete
         * rollback is logged without an argument.
         * <p>
         * What propagates is the exception of the first step that failed: an {@link IOException} of a file or
         * reference operation, the {@link UncheckedIOException} of a directory stream ({@link Files#list} in
         * {@link #releaseTarget()}), or an unexpected unchecked exception of JGit or the JDK, unchanged. When an I/O
         * failure propagates, an unexpected exception of a later step travels only as its suppressed exception; every
         * caller reads it from there and logs it with {@code ROLLBACK_SUPPRESSED_FAILURE}.
         *
         * @throws IOException if the first step that failed failed with an {@link IOException}
         */
        // the resources are the steps themselves and are never referenced in the body (javac lint "try"); an unnamed
        // variable declared with var takes its type from the cast, a method reference having none of its own
        @SuppressWarnings("try")
        void rollBack() throws IOException {
            Path written = admin;
            admin = null;
            boolean complete = false;
            try {
                try (var _ = (Step) this::releaseReservation;
                     var _ = (Step) this::deleteCreatedBranch;
                     var _ = (Step) this::releaseTarget) {
                    if (written != null) {
                        LinkedWorktrees.deleteTree(written);
                    }
                }
                complete = true;
            } finally {
                if (!complete) {
                    LOGGER.warn(WARN.ROLLBACK_INCOMPLETE);
                }
            }
        }
    }

    /**
     * A rollback step, run when it is closed: as a resource of a try-with-resources statement it runs also while the
     * exception of an earlier step propagates, and its own exception is added to that one as suppressed.
     */
    @FunctionalInterface
    interface Step extends AutoCloseable {

        @Override
        void close() throws IOException;
    }

    /** The commit a new working tree starts at, or the refusal that ends the operation. */
    private record StartPoint(@Nullable ObjectId id, @Nullable GitResult<Worktree> refusal) {

        static StartPoint of(ObjectId id) {
            return new StartPoint(id, null);
        }

        static StartPoint refused(GitOutcome outcome, String detail) {
            return new StartPoint(null, GitResult.of(outcome, detail));
        }
    }

    /**
     * The start of a working tree on an existing branch: the branch is classified by {@link GitIdentity} by its full
     * name, so a second reference of that name is ambiguous, and it must not be checked out elsewhere. The caller
     * holds the branch's reservation, so no other addition registers the branch between this check and its own. A
     * lookup that could not read the repository is the refusal, with its own outcome and detail.
     */
    private static StartPoint existingBranchStart(Repository main, Path commonDir, String branch, String branchRef)
            throws IOException {
        GitResult<GitIdentity.Lookup> looked = GitIdentity.lookup(main, branchRef);
        if (!looked.isOk()) {
            return StartPoint.refused(looked.outcome(), Objects.requireNonNull(looked.detail(), DETAIL));
        }
        var lookup = Objects.requireNonNull(looked.value(), VALUE);
        if (GitIdentity.isAmbiguous(lookup.resolution())) {
            return StartPoint.refused(GitOutcome.AMBIGUOUS, candidates(BRANCH, lookup));
        }
        @Nullable Ref existing = lookup.resolution() == GitIdentity.Resolution.REF
                ? RepositoryReader.reference(main, branchRef).orElse(null) : null;
        ObjectId existingId = existing == null ? null : existing.getObjectId();
        if (existingId == null) {
            return StartPoint.refused(GitOutcome.NOT_FOUND, BRANCH + NOT_FOUND_SUFFIX);
        }
        if (checkedOut(main, commonDir, branch)) {
            return StartPoint.refused(GitOutcome.BRANCH_CHECKED_OUT, CHECKED_OUT);
        }
        return StartPoint.of(existingId);
    }

    /**
     * The start of a detached working tree or of one on a new branch: the supported identity is resolved, and the
     * new branch must not exist yet.
     */
    private static StartPoint newStart(Repository main, WorktreeAddInput input, GitIdentity.Lookup lookup,
            @Nullable String branchRef) throws IOException {
        Optional<ObjectId> resolved = resolveCommit(main, lookup);
        if (resolved.isEmpty()) {
            return StartPoint.refused(GitOutcome.NOT_FOUND, START_POINT + NOT_FOUND_SUFFIX);
        }
        ObjectId start = resolved.get();
        if (lookup.resolution() == GitIdentity.Resolution.FULL_COMMIT_ID
                && !start.name().equalsIgnoreCase(input.startPoint())) {
            return StartPoint.refused(GitOutcome.IDENTITY_MISMATCH,
                    "the pin " + input.startPoint() + " reached " + start.name());
        }
        if (branchRef != null && RepositoryReader.reference(main, branchRef).orElse(null) != null) {
            return StartPoint.refused(GitOutcome.ALREADY_EXISTS, BRANCH + ": already exists");
        }
        return StartPoint.of(start);
    }

    /**
     * Refuses a start point that is ambiguous, with its candidates, abbreviated, or no supported identity at all, so
     * an unknown start point is not found even where an existing branch would select its own tip. The detail names
     * the field and the reason; the candidates of an ambiguity are references of the repository.
     */
    private static <V> Optional<GitResult<V>> refuseStartPoint(GitIdentity.Lookup lookup) {
        if (GitIdentity.isAmbiguous(lookup.resolution())) {
            return Optional.of(GitResult.of(GitOutcome.AMBIGUOUS, candidates(START_POINT, lookup)));
        }
        if (lookup.resolution() == GitIdentity.Resolution.ABBREVIATED_COMMIT_ID) {
            return Optional.of(GitResult.of(GitOutcome.NOT_FOUND, START_POINT + ABBREVIATED_COMMIT_ID));
        }
        if (!lookup.isSupported()) {
            return Optional.of(GitResult.of(GitOutcome.NOT_FOUND, START_POINT + NOT_FOUND_SUFFIX));
        }
        return Optional.empty();
    }

    /**
     * Refuses a branch name whose full reference {@code refs/heads/<branch>} is no valid reference name by JGit 8.0.0
     * {@link Repository#isValidRefName(String)}, which rejects among others a {@code ..} component, a leading
     * {@code /} and the characters git forbids, so no caller string reaches a reference update or a file name of the
     * repository. The detail names the field only, never the string (GDR-NFR-3).
     */
    private static <V> Optional<GitResult<V>> refuseBranchName(String branch) {
        if (Repository.isValidRefName(Constants.R_HEADS + branch) && isBranchName(branch)) {
            return Optional.empty();
        }
        return Optional.of(GitResult.of(GitOutcome.REFUSED_BY_POLICY, INVALID_BRANCH));
    }

    /**
     * The branch-name rules JGit 8.0.0 {@link Repository#isValidRefName(String)} does not apply to the short name: it
     * refuses {@code .lock} only at the end of the whole reference and accepts {@code HEAD}, a leading {@code -}, a
     * component {@code @} and a name starting {@code refs/} under {@code refs/heads/}. Refused are the names git refuses
     * as a branch name, {@code HEAD}, a leading {@code -} and a component ending {@code .lock}, the name {@code @}, which
     * git accepts but reads as {@code HEAD} (gitrevisions(7)), and a name starting {@code refs/}, which reads as a full
     * reference name.
     */
    private static boolean isBranchName(String branch) {
        if (Constants.HEAD.equals(branch) || "@".equals(branch) || branch.startsWith("-")
                || branch.startsWith(Constants.R_REFS)) {
            return false;
        }
        for (String component : branch.split("/", -1)) {
            if (component.endsWith(LOCK_SUFFIX)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Refuses a target outside the root or equal to it, inside the git directory (which holds the administration
     * area of the linked working trees) or inside a registered linked working tree, and a target that is not empty
     * or is itself registered. The registered working trees are compared by their real paths.
     */
    private static Optional<GitResult<Worktree>> refuseTarget(WorktreeAddInput input, Path commonDir, Path target)
            throws IOException {
        Path root = input.root().toRealPath();
        if (!target.startsWith(root) || target.equals(root)) {
            return Optional.of(GitResult.of(GitOutcome.PATH_REFUSED, input.path() + " is not inside " + root));
        }
        if (target.startsWith(commonDir)) {
            return Optional.of(GitResult.of(GitOutcome.PATH_REFUSED, target + " is inside the git directory"));
        }
        for (Worktree linked : LinkedWorktrees.list(commonDir)) {
            Path linkedRoot = canonical(linked.path());
            if (target.equals(linkedRoot)) {
                return Optional.of(GitResult.of(GitOutcome.ALREADY_EXISTS, target.toString()));
            }
            if (target.startsWith(linkedRoot)) {
                return Optional.of(GitResult.of(GitOutcome.PATH_REFUSED,
                        target + " is inside another working tree"));
            }
        }
        if (Files.exists(target) && !isEmptyDirectory(target)) {
            return Optional.of(GitResult.of(GitOutcome.ALREADY_EXISTS, target.toString()));
        }
        return Optional.empty();
    }

    private static String candidates(String field, GitIdentity.Lookup lookup) {
        return field + " names " + String.join(", ", lookup.candidates());
    }

    /**
     * Resolves a supported identity to its commit: a reference by its exact full name, a full commit id as itself, an
     * annotated tag peeled to its commit. The object is parsed through {@link RepositoryReader#parseCommit}, which
     * peels as JGit 8.0.0 {@code Repository.resolve("<id>^{commit}")} does, so a commit JGit cannot parse is a
     * {@link org.eclipse.jgit.errors.CorruptObjectException}. A full commit id whose object is absent is not found
     * ({@link MissingObjectException}); an object that is no commit is an
     * {@link org.eclipse.jgit.errors.IncorrectObjectTypeException}.
     */
    private static Optional<ObjectId> resolveCommit(Repository repository, GitIdentity.Lookup lookup)
            throws IOException {
        String target = lookup.target().orElseThrow();
        ObjectId selected;
        if (lookup.resolution() == GitIdentity.Resolution.REF) {
            @Nullable Ref ref = RepositoryReader.reference(repository, target).orElse(null);
            @Nullable ObjectId tip = ref == null ? null : ref.getObjectId();
            if (tip == null) {
                return Optional.empty();
            }
            selected = tip;
        } else {
            selected = ObjectId.fromString(target);
        }
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return Optional.of(RepositoryReader.parseCommit(walk, selected).copy());
        } catch (MissingObjectException _) {
            return Optional.empty();
        }
    }

    /**
     * Whether a branch is in use in a working tree: {@code HEAD} of the main or of a linked working tree names it, or
     * a rebase or a bisect of one of them holds it ({@link LinkedWorktrees#operationBranches}).
     *
     * @throws IOException if a working tree or the state of an operation cannot be read
     */
    private static boolean checkedOut(Repository main, Path commonDir, String branch) throws IOException {
        if (!main.isBare() && branch.equals(main.getBranch())) {
            return true;
        }
        return LinkedWorktrees.list(commonDir).stream().anyMatch(w -> branch.equals(w.branch()))
                || LinkedWorktrees.operationBranches(commonDir).contains(branch);
    }

    @Override
    public GitResult<List<Worktree>> worktreeList(Path root) {
        Objects.requireNonNull(root, "root");
        try (Repository repository = openRepository(root)) {
            Optional<GitResult<List<Worktree>>> refused = refuseLinkedReftable(repository);
            if (refused.isPresent()) {
                return refused.get();
            }
            Path commonDir = repository.getCommonDirectory().toPath().toRealPath();
            var worktrees = new ArrayList<Worktree>();
            try (Repository main = mainRepository(commonDir)) {
                Optional<ObjectId> head = Optional.ofNullable(main.resolve(Constants.HEAD));
                Ref headRef = main.exactRef(Constants.HEAD);
                Optional<String> branch = headRef != null && headRef.isSymbolic()
                        ? Optional.of(Repository.shortenRefName(headRef.getTarget().getName()))
                        : Optional.empty();
                worktrees.add(Worktree.builder()
                        .path(main.getWorkTree().toPath().toRealPath())
                        .name(null)
                        .branch(branch.orElse(null))
                        .head(head.map(ObjectId::name).orElse(null))
                        .main(true)
                        .locked(false)
                        .prunable(false)
                        .build());
            }
            List<Worktree> linked = LinkedWorktrees.list(commonDir);
            // the HEAD file of a linked working tree of a reftable repository is a stub, its HEAD is in a table
            worktrees.addAll(isReftable(repository) ? linked.stream().map(LinkedWorktrees::withoutHead).toList()
                    : linked);
            return GitResult.ok(List.copyOf(worktrees));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, root.toString());
        } catch (IOException | IllegalArgumentException | JGitInternalException | NoWorkTreeException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<Path> worktreeRemove(Path root, Path worktree) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(worktree, "worktree");
        GitResult<List<Worktree>> listed = worktreeList(root);
        if (!listed.isOk()) {
            return withoutValue(listed);
        }
        try {
            Path target = worktree.toAbsolutePath().normalize();
            Path real = canonical(target);
            Worktree found = null;
            for (Worktree candidate : Objects.requireNonNull(listed.value(), VALUE)) {
                if (canonical(candidate.path()).equals(real) || candidate.path().equals(target)) {
                    found = candidate;
                    break;
                }
            }
            if (found == null) {
                return GitResult.of(GitOutcome.WORKTREE_NOT_FOUND, target.toString());
            }
            if (found.main()) {
                return GitResult.of(GitOutcome.PATH_REFUSED, "the main working tree cannot be removed");
            }
            Path commonDir;
            try (Repository repository = openRepository(root)) {
                if (isReftable(repository)) {
                    return GitResult.of(GitOutcome.REFUSED_BY_POLICY, REFTABLE_LINKED);
                }
                commonDir = repository.getCommonDirectory().toPath().toRealPath();
            }
            if (found.locked()) {
                return GitResult.of(GitOutcome.WORKTREE_LOCKED, found.path().toString());
            }
            Optional<GitResult<Path>> kept = removeRegistered(commonDir, found);
            if (kept.isPresent()) {
                return kept.get();
            }
            LOGGER.info(INFO.WORKTREE_REMOVED);
            return GitResult.ok(found.path());
        } catch (GitAPIException | IOException | JGitInternalException | IllegalArgumentException e) {
            // IllegalArgumentException: an invalid working-tree configuration value the status reads
            return failure(e);
        }
    }

    /**
     * Removes a registered, unlocked linked working tree: a prunable one by its administration directory only, every
     * other one with its directory, once the repository at its real root is the registered one and clean. A working
     * tree that holds the repository of a submodule is kept ({@link #holdsSubmoduleRepository(Path, Path)}).
     *
     * @return the refusal that keeps the working tree, or empty once it is removed
     * @throws GitAPIException as {@code StatusCommand.call}
     * @throws IOException     if a path cannot be resolved or a file cannot be read or deleted
     */
    private Optional<GitResult<Path>> removeRegistered(Path commonDir, Worktree found)
            throws GitAPIException, IOException {
        String name = Objects.requireNonNull(found.name(), "name");
        Path admin = commonDir.resolve(LinkedWorktrees.WORKTREES).resolve(name);
        if (holdsSubmoduleRepository(admin, null)) {
            return Optional.of(GitResult.of(GitOutcome.PATH_REFUSED, HOLDS_SUBMODULE));
        }
        if (found.prunable()) {
            LinkedWorktrees.deleteAdmin(commonDir, name);
            return Optional.empty();
        }
        // the real root, so a working tree registered through a symbolic link is deleted, not the link
        Path registered = canonical(found.path());
        try (Repository linked = openRepository(registered)) {
            if (!Files.isSameFile(linked.getDirectory().toPath(), admin)) {
                return Optional.of(GitResult.of(GitOutcome.WORKTREE_NOT_FOUND,
                        found.path() + " is not the registered working tree"));
            }
            if (holdsSubmoduleRepository(admin, registered)) {
                return Optional.of(GitResult.of(GitOutcome.PATH_REFUSED, HOLDS_SUBMODULE));
            }
            if (!Git.wrap(linked).status().call().isClean()) {
                return Optional.of(GitResult.of(GitOutcome.WORKTREE_DIRTY, found.path().toString()));
            }
        }
        LinkedWorktrees.delete(commonDir, name, registered);
        return Optional.empty();
    }

    /**
     * Whether a linked working tree holds the repository of a submodule: the one rule by which a removal keeps a
     * working tree and a release keeps the one a crashed addition left ({@link AbandonedAddition.SubmoduleRule}).
     * <ul>
     * <li>Its administration directory holds {@code modules}, where git 2.56.1 was observed to keep the repository of
     * a submodule of a linked working tree.</li>
     * <li>Its index holds a submodule whose directory holds a {@code .git} entry: the repository, or the file that
     * names it, lies in the working tree, and a submodule at its recorded commit is clean whatever its other branches
     * hold. This is asked only for a working tree whose files are about to be removed.</li>
     * </ul>
     * Both entries are asked for themselves: a symbolic link counts wherever it leads, also to a missing target, as
     * to a repository on a volume that is not mounted.
     * <p>
     * The index is the file {@code index} of the administration directory, where JGit 8.0.0
     * {@code BaseRepositoryBuilder.setupWorkTree} places the index of a repository that is opened without the
     * environment, as every repository of this class is. It is read with JGit 8.0.0 {@code DirCache.read(File, FS)},
     * which {@code Repository.readDirCache} calls with that file: no repository is opened for it, so neither the lock
     * nor the {@code HEAD} of a working tree an addition left unfinished is read, and a missing file is an index
     * without an entry.
     *
     * @param admin the administration directory of the working tree
     * @param tree  the real root of the working tree, or {@code null} when its files are not removed
     * @throws IOException if a directory cannot be inspected or the index cannot be read
     */
    private boolean holdsSubmoduleRepository(Path admin, @Nullable Path tree) throws IOException {
        if (LinkedWorktrees.isPresent(admin.resolve(LinkedWorktrees.MODULES), LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        if (tree == null) {
            return false;
        }
        DirCache index = DirCache.read(admin.resolve(LinkedWorktrees.INDEX).toFile(), fs);
        for (int i = 0; i < index.getEntryCount(); i++) {
            DirCacheEntry entry = index.getEntry(i);
            if (entry.getFileMode() == FileMode.GITLINK && LinkedWorktrees.isPresent(
                    tree.resolve(entry.getPathString()).resolve(Constants.DOT_GIT), LinkOption.NOFOLLOW_LINKS)) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@inheritDoc}
     * <p>
     * The rules of the listed paths, and the JGit 8.0.0 behaviour each of them answers, are in {@link ListedPaths}.
     * The index is read before anything is staged; a call that finds nothing to commit writes it back, and so does a
     * commit of every change whose staging fails. A commit of
     * every change puts the entries outside a sparse checkout back after the staging, which drops them
     * ({@link SparseEntries}).
     */
    @Override
    public GitResult<GitCommitInfo> commit(GitCommitInput input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        List<String> paths = input.paths();
        Optional<GitResult<GitCommitInfo>> refusedText = ListedPaths.refusedText(paths);
        if (refusedText.isPresent()) {
            return refusedText.get();
        }
        try (Repository repository = openRepository(input.root()); Git git = Git.wrap(repository)) {
            Optional<GitResult<GitCommitInfo>> refusedTree = refuseTreeOrHook(repository);
            if (refusedTree.isPresent()) {
                return refusedTree.get();
            }
            Path commonDir = repository.getCommonDirectory().toPath().toRealPath();
            boolean linked = isLinked(repository);
            ObjectId previous = repository.resolve(Constants.HEAD + "^{commit}");
            DirCache before = repository.readDirCache();
            CommitCommand command = git.commit()
                    .setMessage(input.message())
                    .setAuthor(new PersonIdent(input.author().name(), input.author().email()))
                    .setCommitter(new PersonIdent(input.committer().name(), input.committer().email()))
                    .setSign(Boolean.FALSE)
                    .setAllowEmpty(false);
            if (linked) {
                command.setReflogComment(null);
            }
            if (paths.isEmpty()) {
                Optional<GitResult<GitCommitInfo>> refused = stageEveryChange(git, before, commonDir);
                if (refused.isPresent()) {
                    return refused.get();
                }
                // read after the staging, which resolves the conflicts of a merge
                command.setAllowEmpty(concludesMerge(repository));
            } else {
                Optional<GitResult<GitCommitInfo>> refused = ListedPaths.refused(repository, before, previous, paths);
                if (refused.isPresent()) {
                    return refused.get();
                }
                ListedPaths.stage(git, before, paths);
                List<String> differing = ListedPaths.differing(repository, previous, paths);
                if (differing.isEmpty()) {
                    return nothingToCommit(repository, before);
                }
                differing.forEach(command::setOnly);
            }
            @Nullable RevCommit commit = committed(command);
            if (commit == null) {
                return nothingToCommit(repository, before);
            }
            if (linked) {
                writeLinkedReflogs(repository, commonDir, previous, commit);
            }
            return GitResult.ok(toInfo(commit));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (GitAPIException | IOException | JGitInternalException | NoWorkTreeException
                | IllegalArgumentException e) {
            // IllegalArgumentException: an invalid working-tree configuration value the staging reads, or a head file
            // of a merge, cherry-pick or revert that holds no object id
            return failure(e);
        }
    }

    /**
     * Whether a commit of every change concludes a merge: JGit 8.0.0 {@code CommitCommand.processOptions} takes the
     * merge heads as further parents in the state {@code MERGING_RESOLVED}, and in the states {@code REBASING_MERGE}
     * and {@code REBASING_INTERACTIVE} when the repository holds merge heads ({@code isMergeDuringRebase}). Such a
     * commit is made also when its tree equals the one of {@code HEAD}, which is the merge resolved to our side: it
     * records the merge and clears its heads. In every other state a commit without a change is nothing to commit.
     *
     * @throws IOException if the merge heads cannot be read
     */
    private static boolean concludesMerge(Repository repository) throws IOException {
        RepositoryState state = repository.getRepositoryState();
        if (state == RepositoryState.MERGING_RESOLVED) {
            return true;
        }
        return (state == RepositoryState.REBASING_MERGE || state == RepositoryState.REBASING_INTERACTIVE)
                && repository.readMergeHeads() != null;
    }

    /**
     * Whether the index holds a submodule entry with the null id at stage 0: JGit 8.0.0 {@code FileTreeIterator}
     * reports a directory with a {@code .git} entry as a submodule and does not walk into it, and
     * {@code WorkingTreeIterator.idSubmodule} gives it the null id when no repository can be opened behind the entry
     * or that repository has no commit. {@code AddCommand} stages that entry, and a commit would record a directory
     * no commit stands behind, with every file below it left out.
     */
    private static boolean holdsNullSubmodule(DirCache index) {
        for (int i = 0; i < index.getEntryCount(); i++) {
            DirCacheEntry entry = index.getEntry(i);
            if (entry.getFileMode() == FileMode.GITLINK && ObjectId.zeroId().equals(entry.getObjectId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Refuses the commit for a linked working tree of a {@code reftable} repository and for a present hook
     * {@code CommitCommand} would run; none is run.
     *
     * @throws IOException if the git directory or the common directory cannot be resolved
     */
    private static Optional<GitResult<GitCommitInfo>> refuseTreeOrHook(Repository repository) throws IOException {
        Optional<GitResult<GitCommitInfo>> refusedTree = refuseLinkedReftable(repository);
        if (refusedTree.isPresent()) {
            return refusedTree;
        }
        for (String hook : COMMIT_HOOKS) {
            if (repository.getFS().findHook(repository, hook) != null) {
                return Optional.of(failure(new CapabilityRefusedException(REPOSITORY_HOOK, hook)));
            }
        }
        return Optional.empty();
    }

    /** Whether the staged entry is the gitlink of one of the roots or lies below one of them. */
    private static boolean ofLinkedRoot(DirCacheEntry entry, List<String> roots) {
        String path = entry.getPathString();
        for (String root : roots) {
            if (path.startsWith(root + "/") || path.equals(root) && entry.getFileMode() == FileMode.GITLINK) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stages every change of the working tree: additions, modifications and deletions. The entries outside a sparse
     * checkout, which the staging drops, are put back ({@link SparseEntries}), and the roots of the linked working
     * trees are unstaged.
     * <p>
     * JGit 8.0.0 {@code AddCommand.call} sets {@code all} for a pattern given without {@code update}, so the first
     * call already stages the deletions and drops the entries outside a sparse checkout, and it writes the index
     * before the second call starts. The second call, with {@code update}, walks the paths the index holds and stages
     * what the working tree changed since the first one. A failure of any step, the first call included, therefore writes the index back
     * as it was before the call: without that, the next commit of every change would commit the deletion of every
     * file outside the sparse checkout. The failures are the ones {@link #commit} answers as a result.
     * <p>
     * The roots of the linked working trees are read before the staging and again after it, and a root of either read
     * is unstaged: the staging and the unstaging are separate writes of the index, so a linked working tree whose
     * directory goes between them was staged as a gitlink, and one added between them was staged as well. The first
     * read fails before anything is written.
     *
     * @param before the index as it was before the call
     * @return the refusal of a sparse checkout whose entries cannot be put back or of a directory whose {@code .git}
     *         entry gives no commit ({@link #holdsNullSubmodule}), the index written back as it was, or empty
     * @throws GitAPIException as {@code AddCommand.call}
     * @throws IOException     if the index cannot be read, locked or written, or a linked root cannot be resolved
     */
    private static Optional<GitResult<GitCommitInfo>> stageEveryChange(Git git, DirCache before, Path commonDir)
            throws GitAPIException, IOException {
        Repository repository = git.getRepository();
        Path workTree = repository.getWorkTree().toPath().toRealPath();
        Set<Path> roots = linkedRoots(workTree, commonDir);
        try {
            git.add().addFilepattern(".").call();
            git.add().addFilepattern(".").setUpdate(true).call();
            roots.addAll(linkedRoots(workTree, commonDir));
            // before the put-back: what lies below the root of a linked working tree is no file of this working
            // tree, so it cannot collide with an entry outside the sparse checkout
            unstageLinkedRoots(repository, outermost(workTree, roots), before);
            if (!SparseEntries.putBack(repository, before)) {
                ListedPaths.restore(repository, before);
                return Optional.of(GitResult.of(GitOutcome.PATH_REFUSED, SparseEntries.COLLISION));
            }
            // after the roots of the linked working trees are unstaged: a registered root is kept out, not refused
            if (holdsNullSubmodule(repository.readDirCache())) {
                ListedPaths.restore(repository, before);
                return Optional.of(GitResult.of(GitOutcome.PATH_REFUSED, GIT_ENTRY_WITHOUT_COMMIT));
            }
            return Optional.empty();
        } catch (GitAPIException | IOException | JGitInternalException | NoWorkTreeException
                | IllegalArgumentException e) {
            restoreAfter(repository, before, e);
            throw e;
        }
    }

    /**
     * Writes the index back as it was after a failure of the staging. The write takes the lock of the index as the
     * staging does: while another process holds it, or the index cannot be written, the write fails too. Its failure
     * is added to the given one as suppressed, and the index then holds what the staging wrote.
     *
     * @param before  the index as it was before the staging
     * @param failure the failure of the staging
     */
    private static void restoreAfter(Repository repository, DirCache before, Exception failure) {
        try {
            ListedPaths.restore(repository, before);
        } catch (IOException e) {
            failure.addSuppressed(e);
        }
    }

    /**
     * Runs the commit.
     *
     * @return the commit, or {@code null} when the staged state equals {@code HEAD}
     * @throws GitAPIException as {@code CommitCommand.call}, but for its {@code EmptyCommitException}
     */
    private static @Nullable RevCommit committed(CommitCommand command) throws GitAPIException {
        try {
            return command.call();
        } catch (EmptyCommitException _) {
            return null;
        }
    }

    /** Writes the index back as it was before the staging and answers that nothing differs from {@code HEAD}. */
    private static GitResult<GitCommitInfo> nothingToCommit(Repository repository, DirCache before)
            throws IOException {
        ListedPaths.restore(repository, before);
        return GitResult.of(GitOutcome.NOTHING_TO_COMMIT, "no changes");
    }

    /**
     * Writes the reflog entries of a created commit in a linked working tree. The commit and its branch are already
     * stored, so the expected failures of a reflog entry do not fail the commit: an {@link IOException} of a log file or
     * of reading {@code HEAD}, and the {@link IllegalArgumentException} JGit 8.0.0 {@code Config.getEnum} throws for a
     * {@code core.logAllRefUpdates} value that names no constant. Such a failure is logged with the commit id only,
     * never the path or the message of the failure (GDR-NFR-3), and the result stays {@link GitOutcome#OK}. Any other
     * exception propagates to the caller of {@link #commit}.
     */
    private static void writeLinkedReflogs(Repository linked, Path commonDir, @Nullable ObjectId previous,
            RevCommit commit) {
        try {
            appendLinkedReflogs(linked, commonDir, previous, commit);
        } catch (IOException | IllegalArgumentException _) {
            LOGGER.warn(WARN.REFLOG_NOT_WRITTEN, commit.name());
        }
    }

    /**
     * Removes from the index of a working tree the root of every linked working tree inside it: JGit 8.0.0
     * {@code FileTreeIterator} reports a directory holding a {@code .git} entry as a gitlink, which {@code AddCommand}
     * stages, so without this the main working tree would commit its linked working trees. Where the index holds
     * entries below such a root, as for a root at a directory a sparse checkout leaves out, JGit stages the files of
     * the linked working tree as files of this one: every entry below a root is therefore the one the index held
     * before the staging.
     *
     * @param roots  the roots as paths of the index, none inside another ({@link #outermost})
     * @param before the index as it was before the staging
     * @throws IOException if the index cannot be read, locked or written
     */
    private static void unstageLinkedRoots(Repository repository, List<String> roots, DirCache before)
            throws IOException {
        if (roots.isEmpty()) {
            return;
        }
        DirCache index = repository.lockDirCache();
        try {
            DirCacheBuilder builder = index.builder();
            for (int i = 0; i < index.getEntryCount(); i++) {
                DirCacheEntry entry = index.getEntry(i);
                if (!ofLinkedRoot(entry, roots)) {
                    builder.add(entry);
                }
            }
            for (String root : roots) {
                for (DirCacheEntry kept : before.getEntriesWithin(root)) {
                    builder.add(kept);
                }
            }
            ListedPaths.write(builder);
        } finally {
            index.unlock();
        }
    }

    /**
     * The roots of the linked working trees inside a working tree, as real paths. A root is one only while its
     * {@code .git} entry is there ({@link #holdsGitEntry}): a registration whose directory is gone names a path of
     * this working tree, whose files are staged like every other one. The registered roots are compared as real
     * paths, so a root registered through a symbolic link is found as well, and one registered twice is returned
     * once.
     *
     * @param workTree the real root of the working tree
     * @throws IOException if the registrations cannot be read, or a root cannot be resolved or inspected
     */
    private static Set<Path> linkedRoots(Path workTree, Path commonDir) throws IOException {
        var inside = new LinkedHashSet<Path>();
        for (Worktree linked : LinkedWorktrees.list(commonDir)) {
            Path path = canonical(linked.path());
            if (path.startsWith(workTree) && !path.equals(workTree) && holdsGitEntry(path)) {
                inside.add(path);
            }
        }
        return inside;
    }

    /**
     * The roots that lie inside no other one, as paths of the index. Of two roots, one inside the other, only the
     * outer one is returned, since the entries below it include those below the inner one, and JGit 8.0.0
     * {@code DirCacheBuilder} throws an {@link IllegalStateException} for an entry added twice.
     *
     * @param workTree the real root of the working tree
     * @param roots    the roots as real paths
     */
    private static List<String> outermost(Path workTree, Set<Path> roots) {
        var outer = new ArrayList<String>();
        for (Path path : roots) {
            if (roots.stream().noneMatch(other -> !other.equals(path) && path.startsWith(other))) {
                outer.add(workTree.relativize(path).toString().replace(File.separatorChar, '/'));
            }
        }
        return outer;
    }

    /**
     * Writes the reflog entries of a commit in a linked working tree where git writes them: JGit 8.0.0
     * {@code RefDirectory.logFor("HEAD")} resolves to the {@code logs/HEAD} of the common directory, the reflog of the
     * main working tree's {@code HEAD}, so the commit runs without a reflog and its {@code HEAD} entry goes to the
     * linked working tree's own {@code logs/HEAD}, its branch entry to the branch's log in the common directory. As in
     * JGit, a log is written when {@code core.logAllRefUpdates} asks for it or the log exists.
     * <p>
     * An entry is one line, so it is sanitised as JGit 8.0.0 {@code ReflogWriter.encode} sanitises its own
     * ({@link #reflogIdentity}, {@link #reflogMessage}): JGit 8.0.0 {@code PersonIdent.appendSanitized} keeps a CR
     * inside a name or an address, and {@code RevCommit.getShortMessage} a CR without LF and a NUL.
     */
    private static void appendLinkedReflogs(Repository linked, Path commonDir, @Nullable ObjectId previous,
            RevCommit commit) throws IOException {
        CoreConfig.LogRefUpdates mode = linked.getConfig().getEnum(ConfigConstants.CONFIG_CORE_SECTION, null,
                ConfigConstants.CONFIG_KEY_LOGALLREFUPDATES, CoreConfig.LogRefUpdates.TRUE);
        String prefix = previous == null ? "commit (initial): " : "commit: ";
        String entry = ObjectId.toString(previous) + " " + commit.name() + " "
                + reflogIdentity(commit.getCommitterIdent().toExternalString()) + "\t"
                + reflogMessage(prefix + commit.getShortMessage()) + "\n";
        appendLog(linked.getDirectory().toPath().resolve(Constants.LOGS).resolve(Constants.HEAD), mode, entry);
        Ref head = linked.exactRef(Constants.HEAD);
        if (head != null && head.isSymbolic()) {
            appendLog(commonDir.resolve(Constants.LOGS).resolve(head.getTarget().getName()), mode, entry);
        }
    }

    /** The identity of a reflog entry, as JGit 8.0.0 {@code ReflogWriter.appendSanitizedIdent}: without CR, LF and NUL. */
    private static String reflogIdentity(String identity) {
        return identity.replace("\r", "").replace("\n", "").replace("\0", "");
    }

    /**
     * The message of a reflog entry, as JGit 8.0.0 {@code ReflogWriter.appendSanitizedMessage}: one space for each CR,
     * CRLF and LF, and without NUL.
     */
    private static String reflogMessage(String message) {
        return message.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ').replace("\0", "");
    }

    private static void appendLog(Path log, CoreConfig.LogRefUpdates mode, String entry) throws IOException {
        if (mode == CoreConfig.LogRefUpdates.FALSE && !Files.isRegularFile(log)) {
            return;
        }
        Files.createDirectories(Objects.requireNonNull(log.getParent(), "parent"));
        Files.writeString(log, entry, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /**
     * {@inheritDoc}
     * <p>
     * The status is JGit's {@code StatusCommand}, mapped by the definitions of {@link Status} (checked against the
     * JGit 8.0.0 sources): {@link Status#getAdded() added} (in the index, not in {@code HEAD}),
     * {@link Status#getChanged() changed} (changed from {@code HEAD} to the index) and {@link Status#getModified()
     * modified} (modified on disk relative to the index) are changed;
     * {@link Status#getRemoved() removed} (in {@code HEAD}, not in the index) and {@link Status#getMissing() missing}
     * (in the index, not on disk) are deleted; {@link Status#getUntracked() untracked} (on disk, neither in the index
     * nor ignored) is untracked. A file removed from the index but present on
     * disk is both removed and untracked, so it is in deleted and in untracked.
     * <p>
     * {@link Status#getConflicting() Conflicting} is its own set. JGit 8.0.0 {@code IndexDiff.diff} records an index
     * entry of a stage above 0 as a conflict and goes on to the next entry, so it puts a conflicting path into none of
     * its other sets; the conflicting paths are removed from changed, untracked and deleted all the same, so the rule
     * holds by construction.
     * <p>
     * The ignored paths are {@link Status#getIgnoredNotInIndex()}, which JGit 8.0.0 {@code IndexDiffFilter} collects:
     * an ignored file by its path and an ignored directory once, by its path, without walking into it. A directory
     * among them, tested on disk without following a symbolic link, is given the trailing {@code /}. That is the form
     * of {@code git status --porcelain --ignored=matching --untracked-files=all} (observed with Git 2.56.1); the
     * default {@code git status --ignored} of that Git also reports a directory that holds nothing but ignored files
     * as the directory, which this status does not: it lists those files. JGit 8.0.0 {@code IndexDiffFilter} also
     * collects an ignored path that {@code HEAD} holds and the index does not, which {@code IndexDiff} reports as
     * removed and untracked; such a path stays in deleted and untracked and is left out of ignored, so an ignored
     * path is in no other set. JGit computes the set on every status, so leaving it out saves the test on disk and
     * the set, not the walk.
     */
    @Override
    public GitResult<WorktreeStatus> worktreeStatus(Path root, boolean ignored) {
        Objects.requireNonNull(root, "root");
        try (Repository repository = openRepository(root); Git git = Git.wrap(repository)) {
            Optional<GitResult<WorktreeStatus>> refused = refuseLinkedReftable(repository);
            if (refused.isPresent()) {
                return refused.get();
            }
            Status status = git.status().call();
            Set<String> conflicting = status.getConflicting();
            var changed = new TreeSet<String>();
            changed.addAll(status.getAdded());
            changed.addAll(status.getChanged());
            changed.addAll(status.getModified());
            changed.removeAll(conflicting);
            var untracked = new TreeSet<>(status.getUntracked());
            untracked.removeAll(conflicting);
            var deleted = new TreeSet<String>();
            deleted.addAll(status.getRemoved());
            deleted.addAll(status.getMissing());
            deleted.removeAll(conflicting);
            var ignoredPaths = new TreeSet<String>();
            if (ignored) {
                Path workTree = repository.getWorkTree().toPath();
                for (String path : status.getIgnoredNotInIndex()) {
                    // a path HEAD holds and the index does not is removed and untracked to JGit, ignored or not
                    if (!untracked.contains(path) && !deleted.contains(path)) {
                        ignoredPaths.add(ignoredForm(workTree, path));
                    }
                }
            }
            return GitResult.ok(new WorktreeStatus(changed, untracked, deleted, conflicting, ignoredPaths));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, root.toString());
        } catch (GitAPIException | IOException | JGitInternalException | NoWorkTreeException
                | IllegalArgumentException e) {
            // IllegalArgumentException: an invalid working-tree configuration value the status reads
            return failure(e);
        }
    }

    /**
     * An ignored path in the form of the status: a directory, tested on disk without following a symbolic link,
     * ends in {@code /}; a symbolic link to a directory is a file to Git and stays as it is.
     */
    private static String ignoredForm(Path workTree, String path) {
        return Files.isDirectory(workTree.resolve(path), LinkOption.NOFOLLOW_LINKS) ? path + "/" : path;
    }

    /**
     * {@inheritDoc}
     * <p>
     * The branch name is guarded before any path is derived from it: {@code refs/heads/<branch>} must be a valid
     * reference name by JGit 8.0.0 {@link Repository#isValidRefName(String)}, else the release ends
     * {@link GitOutcome#REFUSED_BY_POLICY}. The add-only rules of {@code isBranchName} ({@code HEAD}, {@code @}, a
     * leading {@code -}, a component ending {@code .lock}, a name starting {@code refs/}) do not apply here, so a
     * reservation left for such a name can be released; JGit itself refuses {@code .lock} at the end of the whole name
     * only. The reservation file is named by the SHA-1 of the full branch name, so no caller string reaches a file name
     * of the repository; it is resolved in the real common directory, and a missing file is
     * {@link GitOutcome#NOT_FOUND}. What the addition left is removed before the reservation is deleted
     * ({@link AbandonedAddition}), at the root the reservation records, which must be the main working tree of this
     * repository; so the release does the same at every root, also where the git directory lies apart from the main
     * working tree. The detail of a refusal names the field only, never the string (GDR-NFR-3), a
     * failure its exception class, and the log message carries no argument.
     */
    @Override
    public GitResult<String> releaseBranchReservation(Path root, String branch) {
        Objects.requireNonNull(root, ROOT);
        Objects.requireNonNull(branch, BRANCH);
        try (Repository repository = openRepository(root)) {
            Optional<GitResult<String>> refused = refuseLinkedReftable(repository);
            if (refused.isPresent()) {
                return refused.get();
            }
            String branchRef = Constants.R_HEADS + branch;
            if (!Repository.isValidRefName(branchRef)) {
                return GitResult.of(GitOutcome.REFUSED_BY_POLICY, INVALID_BRANCH);
            }
            Path commonDir = repository.getCommonDirectory().toPath().toRealPath();
            return switch (AbandonedAddition.release(commonDir, branchRef, this::holdsSubmoduleRepository)) {
                case NO_RESERVATION -> GitResult.of(GitOutcome.NOT_FOUND, BRANCH + ": no reservation");
                case HOLDS_SUBMODULE -> GitResult.of(GitOutcome.PATH_REFUSED, HOLDS_SUBMODULE);
                case RELEASED -> {
                    LOGGER.info(INFO.BRANCH_RESERVATION_RELEASED);
                    yield GitResult.ok(branchRef);
                }
            };
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, root.toString());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    /**
     * Opens the repository of the working tree at {@code root}: the directory that holds a {@code .git} entry, a
     * directory or the file of a linked working tree. No parent directory is searched, so a root whose working tree is
     * gone, a directory below a root and a git directory are no repository, although JGit 8.0.0
     * {@code BaseRepositoryBuilder.findGitDir} would find the repository above them: a linked working tree lies inside
     * the main one, and an operation with its removed root would run on the main working tree.
     * <p>
     * The entry is read with {@link Files#readAttributes}, so only a missing entry is absence: a
     * {@link NoSuchFileException}, a {@link NotDirectoryException}, and the plain {@link FileSystemException} of a root
     * that is, or lies below, a file (see {@link #canonical}). Every other failure, a denied access among them,
     * propagates as the {@link IOException} it is.
     *
     * @throws RepositoryNotFoundException if {@code root} holds no {@code .git} entry, or JGit finds no repository
     *                                     behind it
     * @throws IOException                 if the entry cannot be inspected or the repository cannot be opened
     */
    private Repository openRepository(Path root) throws IOException {
        if (!holdsGitEntry(root)) {
            throw new RepositoryNotFoundException(root.toFile());
        }
        return new FileRepositoryBuilder().setFS(fs).setMustExist(true).setWorkTree(root.toFile()).build();
    }

    /**
     * Whether a directory holds a {@code .git} entry, by the rule of {@link #openRepository}: only a missing entry is
     * absence.
     *
     * @throws IOException if the entry cannot be inspected
     */
    private static boolean holdsGitEntry(Path root) throws IOException {
        return LinkedWorktrees.isPresent(root.resolve(Constants.DOT_GIT));
    }

    /** Whether the repository is a linked working tree: its git directory is not the common directory. */
    private static boolean isLinked(Repository repository) throws IOException {
        return !Files.isSameFile(repository.getDirectory().toPath(), repository.getCommonDirectory().toPath());
    }

    /**
     * Whether the repository keeps its references in the {@code reftable} format, by the rule of JGit 8.0.0
     * {@code FileRepository}: {@code core.repositoryFormatVersion} of at least 1 and {@code extensions.refStorage}
     * naming {@code reftable}, case ignored.
     */
    private static boolean isReftable(Repository repository) {
        var config = repository.getConfig();
        return config.getLong(ConfigConstants.CONFIG_CORE_SECTION, null,
                ConfigConstants.CONFIG_KEY_REPO_FORMAT_VERSION, 0) >= 1
                && ConfigConstants.CONFIG_REF_STORAGE_REFTABLE.equalsIgnoreCase(config.getString(
                ConfigConstants.CONFIG_EXTENSIONS_SECTION, null, ConfigConstants.CONFIG_KEY_REF_STORAGE));
    }

    /**
     * Refuses a linked working tree of a {@code reftable} repository. Git keeps the {@code HEAD} of such a working
     * tree in a table below its administration directory; JGit 8.0.0 {@code FileReftableDatabase} opens the one table
     * of the common directory, so in a linked working tree it reads and moves the {@code HEAD} of the main one.
     */
    private static <V> Optional<GitResult<V>> refuseLinkedReftable(Repository repository) throws IOException {
        if (isReftable(repository) && isLinked(repository)) {
            return Optional.of(GitResult.of(GitOutcome.REFUSED_BY_POLICY, REFTABLE_LINKED));
        }
        return Optional.empty();
    }

    private Repository mainRepository(Path commonDir) throws IOException {
        return new FileRepositoryBuilder().setFS(fs).setMustExist(true).setGitDir(commonDir.toFile()).build();
    }

    private static GitCommitInfo toInfo(RevCommit commit) {
        var parents = Arrays.stream(commit.getParents()).map(RevCommit::name).toList();
        PersonIdent author = commit.getAuthorIdent();
        PersonIdent committer = commit.getCommitterIdent();
        return GitCommitInfo.builder()
                .id(commit.name())
                .parents(parents)
                .author(new Identity(author.getName(), author.getEmailAddress()))
                .authoredAt(author.getWhenAsInstant())
                .committer(new Identity(committer.getName(), committer.getEmailAddress()))
                .committedAt(committer.getWhenAsInstant())
                .message(commit.getFullMessage())
                .build();
    }

    /**
     * Resolves a path that may not exist: the path, or else its nearest existing ancestor, is resolved with
     * {@link Path#toRealPath}, and the missing segments are appended. No existence test precedes the resolution, so a
     * path removed concurrently moves the resolution to its ancestor instead of failing the operation, and a missing
     * path reached through a symbolic link resolves to the same path as its real form.
     * <p>
     * Only a missing segment moves the resolution to the parent: a {@link NoSuchFileException}, a
     * {@link NotDirectoryException}, and a plain {@link FileSystemException} while an ancestor of the path exists and is
     * no directory. {@code sun.nio.fs.UnixException.translateToIOException} (checked in the sources of JDK 25.0.3) maps
     * {@code ENOENT} to {@link NoSuchFileException} and {@code EACCES} to {@link java.nio.file.AccessDeniedException},
     * but {@code ENOTDIR} and {@code ELOOP} to a plain {@link FileSystemException}, so on JDK 25.0.3 a segment
     * below a file and a symbolic-link loop raise the same class. JDK 27 reports {@code ELOOP} as
     * {@link java.nio.file.FileSystemLoopException}, a subclass of {@link FileSystemException} (observed in CI run
     * 46521514973, not checked in the sources of JDK 27). The decision is the same on both: only the plain class, with
     * an existing ancestor that is no directory, moves to the parent, and every subclass, the loop exception of JDK 27
     * included, fails the test {@code e.getClass() != FileSystemException.class} and is rethrown. The decision reads the
     * file system, never the reason text of the exception. The ancestor test follows symbolic links: a link in a loop
     * does not exist when followed, so a loop is never taken for a segment below a file. Every other failure, an
     * inaccessible directory ({@code AccessDeniedException}) or a symbolic-link loop, propagates, so the operation ends
     * {@link GitOutcome#FAILED} with the exception class ({@code FileSystemException} on JDK 25.0.3,
     * {@code FileSystemLoopException} on JDK 27 for a loop) instead of resolving a path it could not inspect.
     */
    static Path canonical(Path path) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();
        Path existing = absolute;
        while (true) {
            try {
                return existing.toRealPath().resolve(existing.relativize(absolute));
            } catch (NoSuchFileException | NotDirectoryException e) {
                existing = parentOf(existing, e);
            } catch (FileSystemException e) {
                if (e.getClass() != FileSystemException.class || !LinkedWorktrees.belowNonDirectory(existing)) {
                    throw e;
                }
                existing = parentOf(existing, e);
            }
        }
    }

    /** The parent of a path whose resolution failed; the failure itself when the path has none. */
    private static Path parentOf(Path path, FileSystemException failure) throws FileSystemException {
        Path parent = path.getParent();
        if (parent == null) {
            throw failure;
        }
        return parent;
    }

    private static boolean isEmptyDirectory(Path path) throws IOException {
        if (!Files.isDirectory(path)) {
            return false;
        }
        try (var entries = Files.list(path)) {
            return entries.findAny().isEmpty();
        }
    }

    /** Carries a non-success over to a result of another value type, with the same outcome and detail. */
    private static <V> GitResult<V> withoutValue(GitResult<?> nonSuccess) {
        return GitResult.of(nonSuccess.outcome(), Objects.requireNonNull(nonSuccess.detail(), DETAIL));
    }

    /**
     * Maps an unexpected failure: a refused capability anywhere in its cause chain is
     * {@link GitOutcome#REFUSED_BY_POLICY} with the capability as detail, every other failure
     * {@link GitOutcome#FAILED} with the failure class only, since the message of a failure may carry the caller's
     * input (GDR-NFR-3).
     */
    private static <V> GitResult<V> failure(Exception e) {
        for (Throwable current = e; current != null; current = current.getCause()) {
            if (current instanceof CapabilityRefusedException refusal) {
                LOGGER.warn(WARN.WORKTREE_CAPABILITY_REFUSED, refusal.getReason());
                return GitResult.of(GitOutcome.REFUSED_BY_POLICY, refusal.getReason());
            }
        }
        return GitResult.of(GitOutcome.FAILED, e.getClass().getSimpleName());
    }
}
