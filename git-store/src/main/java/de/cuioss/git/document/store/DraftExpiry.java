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
package de.cuioss.git.document.store;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ProgressMonitor;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The expiry of the drafts of one bare clone (GDR-STORE-7; checked against JGit 8.0.0).
 * <p>
 * Every draft below {@code refs/drafts/} whose tip has a committer time at or before {@code now} minus
 * {@code drafts.expiry}, computed in UTC, is deleted by {@link ReferenceUpdater#compareAndDelete} expecting the tip
 * that was read as stale, so a draft changed meanwhile is kept. The deletes run under the exclusive side of the
 * clone's maintenance lock, so no in-process draft write or save runs while a draft is deleted: a write that found its
 * draft present cannot lose it before its compare-and-swap. The expiry never waits for that side
 * ({@link RepositoryGuard#exclusive}): while an upload, a draft write, the draft search, a save, a finalize, a fetch,
 * a due check of the anchoring, the hold of an opening writer, the opening or reopening of a binary content or
 * another expiry holds the lock, it ends at once as the passed-on {@link GitOutcome#CONFLICT} with the
 * detail {@value RepositoryGuard#BUSY}, nothing deleted and no garbage collected, and the caller retries later. An
 * upload without a transform holds the shared side while it reads the stream of its caller
 * ({@link Uploads#upload}), so the client of an upload decides how long that is. Every applied-draft reference
 * ({@link StoreReferences#APPLIED}) and every record a save wrote before its push ({@link StoreReferences#APPLYING})
 * whose draft no longer exists is deleted the same way, so neither keeps a draft commit alive. Every upload reference ({@link StoreReferences#UPLOADS}) whose ULID time lies at or before the same cutoff is
 * deleted expecting its blob ({@link Uploads#deleteStale}), so an upload no draft or save consumed is collected by the
 * same collection, and its handle leaves the handles the uploads record as spent; one that is younger is kept, so a
 * collection between an upload and its save keeps the blob. The
 * deleted upload references are not part of the report, which names drafts only. One that moved meanwhile is
 * skipped; one another process holds locked is tried once more and then left, and once the collection ran the step
 * {@link ExpiryReport.Undone#UPLOADS} is undone, so the caller learns the cleanup is incomplete and retries later.
 * <p>
 * Before the first delete, under the same lock, every reference is listed with the checked listing of
 * {@link RepositoryReader#references(Repository)}, and so is every list the run reads after it. JGit 8.0.0 lists the
 * loose references itself, takes a directory it cannot list for an empty one ({@code RefDirectory.LooseScanner.scanTree})
 * and a reference file it cannot read, an empty one, one shorter than an object id and one without an object id for
 * no reference ({@code LooseScanner.scanOne}, {@code RefDirectory.scanRef}), as a crash or a full disk leaves one:
 * such a draft would be in no list, its record of an applied commit would be deleted as orphaned, and the collection
 * would remove its commit while the expiry answered {@link StoreOutcome#OK}. When the listing fails, nothing is
 * deleted and nothing collected, and the expiry ends as the passed-on {@link GitOutcome#FAILED} with the detail
 * {@code refs/: ReferenceListingException}. A fault that begins after the last listing, during the collection, is not
 * covered.
 * <p>
 * The answer is an {@link ExpiryReport}: the deleted drafts, the number of drafts that could not be read, and the
 * steps left undone. A run that is complete, or that deleted at least one draft, answers {@link StoreOutcome#OK} with
 * it, so the names of the deleted drafts reach the caller whatever came after the delete; a run that deleted no draft
 * and is not complete answers the non-success of what it met first; of a locked upload and a collection that failed,
 * both met in the last step, that is the collection. The number of deleted drafts is logged for every run that reached
 * the deletes.
 * <p>
 * Then, still under the exclusive side of that lock, so that no in-process write holds objects not yet referenced, a
 * garbage collection removes the objects reachable only from deleted references: {@code Git.wrap(repository).gc()}, JGit's
 * {@code GarbageCollectCommand}, with {@code gc.pruneExpire} and {@code gc.prunePackExpire} set to {@code now} in the
 * clone's configuration in memory. JGit 8.0.0 {@code GarbageCollectCommand.call} runs {@code GC.gc().get()}, which is
 * synchronous unless {@code GC.setBackground(true)}; {@code GC.doGc} packs the references, repacks the reachable
 * objects into a new pack, deletes the old packs older than the pack expiry, and prunes the unreferenced loose objects
 * older than the expiry ({@code GC.prune}), both read from that configuration ({@code GC.getExpireDate},
 * {@code GC.getPackExpireDate}); with the expiry {@code now} it loosens no object of an old pack
 * ({@code GC.deleteOldPacks}), so nothing unreachable survives in a fresh loose object. It runs no hook and starts no
 * process: the repository's {@code FS} is asked for file times only. Every reference update of the store disables the
 * reflog, so no reflog keeps an object of a deleted draft alive. JGit 8.0.0 {@code GC.doGc} returns without collecting
 * and without an error while another collection holds {@code gc.pid} ({@code GC.PidLock}), and calls
 * {@code ProgressMonitor.start} only after it took that file; the expiry gives the command a progress monitor
 * ({@code GarbageCollectCommand.setProgressMonitor}, passed on to {@code GC.setProgressMonitor}) and, when that monitor
 * was never started, ends in {@link GitOutcome#CONFLICT}, which may be retried, so a skipped collection is never
 * reported as a complete expiry, however late the other collection took {@code gc.pid}. The drafts it deleted stay
 * deleted and are named by the report, with the step {@link ExpiryReport.Undone#COLLECTION} undone. The collection
 * reads every commit behind a reference; it runs through {@link RepositoryReader#read}, so a commit JGit cannot parse
 * is the passed-on {@link GitOutcome#FAILED} with the detail {@code gc: CorruptObjectException}, at every run, and no
 * unchecked exception.
 * <p>
 * The expiry {@code now} is kept, with no grace period (decision recorded in GDR-STORE-7, checked against JGit 8.0.0
 * {@code GC.prune}, {@code GC.getExpireDate} and {@code GC.PidLock}). {@code GC.prune} deletes a loose object only when
 * it is unreferenced and its file time lies before the expiry instant, and checks the file time once more right before
 * the delete, so an object written after the collection started is never pruned. An unreferenced older object belongs
 * to no write in flight: the clone is the cache of one process, and every write of that process runs under the shared
 * side of the maintenance lock, which the collection holds exclusively. {@code gc.pid} excludes only a second
 * collection of the same clone, not a writer; a grace period would protect a writer outside the process, which the
 * store does not have, and would let the objects of a deleted draft survive the expiry.
 * <p>
 * The cutoff is computed inside the action the exclusive side of that lock runs, so a call the guard refuses never
 * reaches it. A {@code now} that lies, or whose cutoff lies, outside the range of {@link OffsetDateTime} (such as
 * {@link Instant#MAX}, or an instant close to {@link Instant#MIN}) makes the conversion throw a
 * {@link DateTimeException} or an {@link ArithmeticException}; the expiry then ends as {@link StoreOutcome#MALFORMED}
 * with the detail {@value #OUT_OF_RANGE}, which names the argument, never its value, with no draft deleted and no
 * garbage collected.
 * <p>
 * A reference below {@code refs/drafts/} whose tip is no commit was not written by the store; it is no draft, is kept
 * and does not end the expiry.
 * <p>
 * A draft commit JGit cannot parse, or whose committer line it cannot read or whose committer time lies outside the
 * range of {@link Instant} (checked against JGit 8.0.0.202612020050-r), is read through {@link RepositoryReader} as a
 * {@code CorruptObjectException}. Such a draft, and one whose commit is missing, is kept and counted
 * ({@link ExpiryReport#unreadable()}, WARN {@code GIT_STORE-121}), and the expiry goes on with the drafts after it, the
 * orphaned records and the uploads, so one unreadable draft keeps no other draft, record or upload from its delete.
 * It stays until a person removes it: its user through {@code StoreWriter.discardDraft}, which deletes the reference
 * of a draft whose commit cannot be read as of any other, or an operator. The expiry never removes it itself, since
 * that would destroy a draft without a person deciding it (owner's decision of 2026-12-28).
 * <p>
 * The collection is another matter. A draft is one of its roots, so a draft whose commit JGit cannot parse, or whose
 * commit is missing, ends the collection as the passed-on {@link GitOutcome#FAILED} at every run, and nothing the
 * deleted drafts and uploads of any user left is collected until that draft is removed. The step
 * {@link ExpiryReport.Undone#COLLECTION} is then undone, the detail names the drafts beside the collection
 * ({@code gc: <exception class>, refs/drafts/: <n> unreadable, kept, a possible cause}) and WARN
 * {@code GIT_STORE-125} says the same: the class does not tell which reference the collection failed at. A draft
 * whose commit JGit parses and whose committer line alone the store cannot read does not end the collection. A run
 * that deleted no draft, completed every step and kept a draft it could not read ends as the passed-on
 * {@link GitOutcome#FAILED} with the detail {@code refs/drafts/: <n> unreadable, kept}; when it left a step undone as
 * well, the non-success of that step is its answer.
 * <p>
 * A stale draft whose reference stays locked although it did not change, as by a lock file that appeared while the
 * process runs, is kept, and the step {@link ExpiryReport.Undone#DRAFTS} is undone ({@value #DRAFTS_LOCKED}); the
 * drafts after it are still looked at. A delete that fails otherwise ends the run with the prefix of its references
 * as the detail, never the reference. The store never pushes or
 * fetches a draft (ADR 0003), so such a commit is written into the clone only by another writer of its storage or by a
 * damaged object database; the conversion keeps the expiry a result either way.
 * <p>
 * A failure detail and the log name the exception class, a prefix or a number only, never the message of an
 * exception, which may carry a path, and never a draft reference, which holds the pseudonym of its user (GDR-NFR-3).
 * The report alone names draft references, to the caller of the expiry.
 */
final class DraftExpiry {

    private static final CuiLogger LOGGER = new CuiLogger(DraftExpiry.class);

    /** The expiry of the garbage collection: every unreferenced object and old pack, git's own word. */
    private static final String NOW = "now";

    /** The file a running JGit garbage collection holds in the git directory (JGit 8.0.0 {@code GC.PidLock}). */
    static final String GC_PID = "gc.pid";

    /** The detail of a skipped garbage collection. */
    static final String GC_SKIPPED = "gc: skipped, another collection holds " + GC_PID;

    /** The detail of an expiry whose cutoff cannot be computed; it names the argument, never its value. */
    static final String OUT_OF_RANGE = "now: out of range for drafts.expiry";

    /** What the detail of a run that deleted nothing says of its unreadable drafts, after their number. */
    private static final String UNREADABLE = " unreadable, kept";

    /**
     * What the detail of a failed collection says after its kept drafts: a draft is a root of the collection, so one
     * of them may be what it failed at; the class of the exception does not tell.
     */
    private static final String POSSIBLE_CAUSE = ", a possible cause";

    /** The garbage collection, as the details and the conversion of a failed read name it. */
    private static final String COLLECTION = "gc";

    /** The end of the detail of a reference that stayed locked, after the prefix of its references. */
    private static final String LOCKED = ": locked, cleanup incomplete";

    /** The detail of a stale draft whose reference stayed locked although the draft did not change. */
    static final String DRAFTS_LOCKED = StoreReferences.DRAFTS + LOCKED;

    /** The detail of a record without a draft whose reference stayed locked although it did not change. */
    static final String RECORDS_LOCKED = StoreReferences.APPLIED + LOCKED;

    /** The end of the detail of a delete that failed, after the prefix of its references. */
    private static final String DELETE_FAILED = ": a delete failed";

    /** The detail of an expiry that left stale upload references because another process held them locked. */
    static final String UPLOADS_LOCKED = StoreReferences.UPLOADS + LOCKED;

    private final String alias;
    private final Repository repository;
    private final RepositoryGuard guard;
    private final ReferenceUpdater updater;
    private final Period expiry;
    private final int attempts;
    private final Uploads uploads;

    /**
     * Creates the expiry of a clone.
     *
     * @param alias      the alias of the repository
     * @param repository the bare clone
     * @param guard      the in-process coordination of the clone
     * @param updater    the compare-and-delete updater
     * @param expiry     the period after which an unchanged draft is deleted ({@code drafts.expiry})
     * @param attempts   the attempts of a compare-and-delete, at least 1
     * @param uploads    the uploads of the same clone, whose stale references the expiry deletes
     * @throws NullPointerException if an argument is {@code null}
     */
    DraftExpiry(String alias, Repository repository, RepositoryGuard guard, ReferenceUpdater updater, Period expiry,
            int attempts, Uploads uploads) {
        this.alias = Objects.requireNonNull(alias, "alias");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.guard = Objects.requireNonNull(guard, "guard");
        this.updater = Objects.requireNonNull(updater, "updater");
        this.expiry = Objects.requireNonNull(expiry, "expiry");
        this.attempts = attempts;
        this.uploads = Objects.requireNonNull(uploads, "uploads");
    }

    /**
     * Deletes every draft unchanged for {@code drafts.expiry} and collects the garbage.
     *
     * @param now the current time
     * @return {@link StoreOutcome#OK} with the report of a run that is complete, or that deleted at least one draft
     *         and is not: its drafts, the number it could not read and the steps it left undone;
     *         {@link StoreOutcome#MALFORMED} with the detail {@value #OUT_OF_RANGE} when {@code now} or {@code now}
     *         minus {@code drafts.expiry} lies outside the range of {@link OffsetDateTime} (such as
     *         {@link Instant#MAX}), nothing deleted and no garbage collected; the passed-on
     *         {@link GitOutcome#CONFLICT} with the detail {@value RepositoryGuard#BUSY}, without waiting, when another
     *         operation of the clone holds the maintenance lock, nothing deleted and no garbage collected, so the caller
     *         retries later; {@link StoreOutcome#REFUSED} with the detail {@value RepositoryGuard#REENTERED} for a call
     *         from a callback that holds the shared side; the passed-on {@link GitOutcome#FAILED} with the detail
     *         {@code refs/: ReferenceListingException} when a directory below {@code refs/} cannot be listed or a
     *         loose reference file in it is no reference JGit answers, nothing deleted and no garbage collected; and,
     *         for a run that deleted no draft, the non-success it met first in a step it left undone, the one of the
     *         collection before the one of a locked upload: the passed-on {@link GitOutcome#CONFLICT} when another
     *         garbage collection holds {@value #GC_PID} or, with the detail {@value #DRAFTS_LOCKED},
     *         {@value #RECORDS_LOCKED} or {@value #UPLOADS_LOCKED}, when the reference of a stale draft, of a record
     *         without a draft or of a stale upload stayed locked, or the passed-on
     *         {@link GitOutcome#FAILED} or {@link GitOutcome#REJECTED} of a failed listing, delete or garbage
     *         collection, the detail naming the exception class or the prefix only, and for a collection that failed
     *         while a draft whose commit cannot be read is kept
     *         {@code gc: <exception class>, refs/drafts/: <n> unreadable, kept, a possible cause}; or, when it completed every step but
     *         kept a draft it could not read, the passed-on {@link GitOutcome#FAILED} with the detail
     *         {@code refs/drafts/: <n> unreadable, kept}
     * @throws NullPointerException if {@code now} is {@code null}
     */
    StoreResult<ExpiryReport> expire(Instant now) {
        Objects.requireNonNull(now, "now");
        // the cutoff is computed inside the action, so a call the guard refuses, from a callback that holds the shared
        // lock, never reaches the conversion of the time
        return guard.exclusive(() -> {
            Optional<Instant> cutoff = cutoff(now);
            return cutoff.isPresent() ? deleteAndCollect(cutoff.get()) : StoreResult.of(StoreOutcome.MALFORMED,
                    OUT_OF_RANGE);
        });
    }

    /**
     * The cutoff {@code now} minus {@code drafts.expiry}, computed in UTC; empty when {@code now} or the cutoff lies
     * outside the range of {@link OffsetDateTime}, such as {@link Instant#MAX} or an instant close to
     * {@link Instant#MIN}, for which the conversion throws a {@link DateTimeException} or an
     * {@link ArithmeticException}.
     */
    private Optional<Instant> cutoff(Instant now) {
        try {
            return Optional.of(now.atOffset(ZoneOffset.UTC).minus(expiry).toInstant());
        } catch (DateTimeException | ArithmeticException e) {
            LOGGER.debug("The expiry cutoff lies outside the computable range: %s", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /**
     * What one run did so far: the deleted drafts, the unreadable ones, the steps left undone and the first
     * non-success, which is the answer of a run that deleted no draft.
     */
    private static final class Run {

        private final List<String> deleted = new ArrayList<>();
        private final Set<ExpiryReport.Undone> undone = EnumSet.noneOf(ExpiryReport.Undone.class);
        private int unreadable;
        /** The unreadable drafts whose commit cannot be parsed or is missing: the collection cannot read them either. */
        private int unparsed;
        private @Nullable StoreResult<ExpiryReport> first;
        private boolean ended;

        /** Ends the run at a step: that step and every step after it are undone. */
        void end(ExpiryReport.Undone step, StoreResult<ExpiryReport> failure) {
            undone.addAll(EnumSet.range(step, ExpiryReport.Undone.COLLECTION));
            ended = true;
            keep(failure);
        }

        /** Marks one step as undone; the steps after it still run. */
        void incomplete(ExpiryReport.Undone step, StoreResult<ExpiryReport> failure) {
            undone.add(step);
            keep(failure);
        }

        private void keep(StoreResult<ExpiryReport> failure) {
            if (first == null) {
                first = failure;
            }
        }

        /**
         * The answer of the run: its report when it is complete or deleted a draft, else the first non-success of a
         * step it left undone, else the non-success of its unreadable drafts.
         */
        StoreResult<ExpiryReport> result() {
            var report = new ExpiryReport(deleted, unreadable, undone);
            if (report.complete() || !deleted.isEmpty()) {
                return StoreResult.ok(report);
            }
            if (first != null) {
                return first;
            }
            return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null, kept());
        }

        /** What a detail says of the unreadable drafts: their prefix and their number, never a reference. */
        String kept() {
            return StoreReferences.DRAFTS + ": " + unreadable + UNREADABLE;
        }
    }

    /**
     * Checks the listing, deletes the stale drafts, the orphaned records and the stale uploads, then collects the
     * garbage; all under the exclusive side of the maintenance lock. The number of deleted drafts is logged however
     * the run ends.
     */
    private StoreResult<ExpiryReport> deleteAndCollect(Instant cutoff) {
        try {
            // every reference, checked: a draft JGit cannot list would be collected as garbage
            int listed = RepositoryReader.references(repository).size();
            LOGGER.debug("Listed %s references of %s before the expiry", listed, alias);
        } catch (IOException e) {
            LOGGER.warn(GitStoreLogMessages.WARN.REFERENCES_NOT_LISTED, alias, e.getClass().getSimpleName());
            return StoreResult.passOn(DraftReferences.failure(alias, Constants.R_REFS, e));
        }
        var run = new Run();
        deleteStale(cutoff, run);
        if (!run.ended) {
            deleteOrphanedApplied(run);
        }
        if (!run.ended) {
            deleteUploadsAndCollect(cutoff, run);
        }
        LOGGER.info(GitStoreLogMessages.INFO.DRAFTS_EXPIRED, alias, run.deleted.size());
        if (run.unreadable > 0) {
            LOGGER.warn(GitStoreLogMessages.WARN.DRAFTS_UNREADABLE, run.unreadable, alias);
        }
        return run.result();
    }

    /**
     * Deletes every applied-draft reference and every record of a save written before its push whose draft no longer
     * exists, by compare-and-delete expecting the tip that was read, so the draft commits it kept reachable are
     * collected as well. A listing or a delete that fails ends the run.
     */
    private void deleteOrphanedApplied(Run run) {
        try {
            List<Ref> refs = new ArrayList<>(RepositoryReader.references(repository, StoreReferences.APPLIED));
            refs.addAll(RepositoryReader.references(repository, StoreReferences.APPLYING));
            for (Ref ref : refs) {
                ObjectId tip = ref.getObjectId();
                String draft = ref.getName().startsWith(StoreReferences.APPLIED)
                        ? StoreReferences.draftOf(ref.getName()) : StoreReferences.draftOfApplying(ref.getName());
                if (tip != null && RepositoryReader.reference(repository, draft).orElse(null) == null && !deleteOrphan(ref, tip, run)) {
                    return;
                }
            }
        } catch (IOException e) {
            run.end(ExpiryReport.Undone.RECORDS,
                    StoreResult.passOn(DraftReferences.failure(alias, StoreReferences.APPLIED, e)));
        }
    }

    /**
     * Deletes one record whose draft is gone, expecting its tip. A record that stayed locked although it did not
     * change is kept and leaves the step undone; one that moved or is gone meanwhile is left to the next run.
     *
     * @return {@code false} when the delete failed and ended the run
     */
    private boolean deleteOrphan(Ref ref, ObjectId tip, Run run) throws IOException {
        var result = updater.compareAndDelete(repository, ref.getName(), tip.name(), attempts);
        if (result.isOk()) {
            return true;
        }
        if (result.outcome() != GitOutcome.CONFLICT) {
            // the detail of the delete names the reference, and with it a pseudonym: the prefix instead
            run.end(ExpiryReport.Undone.RECORDS,
                    StoreResult.passOn(GitResult.of(result.outcome(), StoreReferences.APPLIED + DELETE_FAILED)));
            return false;
        }
        if (unchanged(ref, tip)) {
            LOGGER.debug("A record without a draft in %s stayed locked and is kept", alias);
            run.incomplete(ExpiryReport.Undone.RECORDS,
                    new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null, RECORDS_LOCKED));
        }
        return true;
    }

    /** Tells whether a reference still points at the tip that was read, so a lost delete met a lock and no change. */
    private boolean unchanged(Ref ref, ObjectId tip) throws IOException {
        @Nullable Ref current = RepositoryReader.reference(repository, ref.getName()).orElse(null);
        return current != null && tip.equals(current.getObjectId());
    }

    /**
     * Deletes every draft whose tip lies at or before the cutoff, expecting that tip, in name order. A draft that
     * cannot be read is kept and counted, and the drafts after it are looked at all the same; a listing or a delete
     * that fails ends the run.
     */
    private void deleteStale(Instant cutoff, Run run) {
        try {
            List<Ref> refs = new ArrayList<>(RepositoryReader.references(repository, StoreReferences.DRAFTS));
            refs.sort(Comparator.comparing(Ref::getName));
            for (Ref ref : refs) {
                GitResult<Boolean> decided = deleteIfStale(ref, cutoff, run);
                if (!decided.isOk()) {
                    run.end(ExpiryReport.Undone.DRAFTS, StoreResult.passOn(decided));
                    return;
                }
                if (Boolean.TRUE.equals(decided.value())) {
                    run.deleted.add(ref.getName());
                }
            }
        } catch (IOException e) {
            run.end(ExpiryReport.Undone.DRAFTS,
                    StoreResult.passOn(DraftReferences.failure(alias, StoreReferences.DRAFTS, e)));
        }
    }

    /**
     * Deletes one draft if its tip lies at or before the cutoff, expecting that tip.
     *
     * @return {@code true} for a deleted draft, {@code false} for one that is kept (younger, without a tip, with a tip
     *         that is no commit, unreadable, or changed meanwhile), or the outcome of a failed delete
     */
    private GitResult<Boolean> deleteIfStale(Ref ref, Instant cutoff, Run run) throws IOException {
        ObjectId tip = ref.getObjectId();
        if (tip == null) {
            return GitResult.ok(false);
        }
        Instant committed;
        boolean parsed = false;
        // a walk of its own: JGit 8.0.0 enters the id of a tree line into the pool of a walk before the commit fails
        // to parse, so a shared walk would read a later draft with that id as no commit
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            // a malformed draft commit or committer time is a CorruptObjectException (RepositoryReader), an IOException
            RevCommit commit = RepositoryReader.parseCommit(walk, tip);
            parsed = true;
            committed = RepositoryReader.committer(commit).getWhenAsInstant();
        } catch (IncorrectObjectTypeException e) {
            // a reference below refs/drafts/ this class did not write; it is no draft and is left as it is
            LOGGER.debug("Skipped a reference below %s whose tip is no commit: %s", StoreReferences.DRAFTS,
                    e.getClass().getSimpleName());
            return GitResult.ok(false);
        } catch (IOException e) {
            // kept and counted: neither the reference, which holds the pseudonym, nor the message is named
            LOGGER.debug("A draft in %s cannot be read and is kept: %s", alias, e.getClass().getSimpleName());
            run.unreadable++;
            if (!parsed) {
                // a root the collection cannot read either
                run.unparsed++;
            }
            return GitResult.ok(false);
        }
        if (committed.isAfter(cutoff)) {
            return GitResult.ok(false);
        }
        var result = updater.compareAndDelete(repository, ref.getName(), tip.name(), attempts);
        if (result.isOk()) {
            return GitResult.ok(true);
        }
        if (result.outcome() == GitOutcome.CONFLICT) {
            if (unchanged(ref, tip)) {
                // the draft did not change: its reference stayed locked, so it is still to delete
                LOGGER.debug("A stale draft in %s stayed locked and is kept", alias);
                run.incomplete(ExpiryReport.Undone.DRAFTS,
                        new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null, DRAFTS_LOCKED));
            } else {
                LOGGER.debug("A draft in %s changed meanwhile and is kept", alias);
            }
            return GitResult.ok(false);
        }
        // the detail of the delete names the reference, and with it the pseudonym: the prefix instead
        return GitResult.of(result.outcome(), StoreReferences.DRAFTS + DELETE_FAILED);
    }

    /**
     * Deletes the stale upload references, then collects the garbage. Uploads that cannot be listed or deleted end the
     * run before the collection; one that stayed locked is reported after it, so the failure of the collection comes
     * first.
     */
    private void deleteUploadsAndCollect(Instant cutoff, Run run) {
        Uploads.Stale stale;
        try {
            stale = uploads.deleteStale(cutoff);
            LOGGER.debug("Stale upload references deleted in %s: %s, left locked: %s", alias, stale.deleted(),
                    stale.locked());
        } catch (IOException e) {
            run.end(ExpiryReport.Undone.UPLOADS,
                    StoreResult.passOn(DraftReferences.failure(alias, StoreReferences.UPLOADS, e)));
            return;
        }
        collectGarbage(run);
        if (stale.locked() > 0) {
            // the collection ran; the locked references keep their blobs until a later expiry deletes them
            run.incomplete(ExpiryReport.Undone.UPLOADS,
                    new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null, UPLOADS_LOCKED));
        }
    }

    /**
     * Collects the garbage with both expiries {@value #NOW}. A collection JGit skips because another one holds
     * {@value #GC_PID}, which its progress monitor shows by never being started, is a {@link GitOutcome#CONFLICT},
     * which may be retried. The collection reads every commit behind a reference on the calling thread, and JGit
     * 8.0.0 {@code GarbageCollectCommand.call} wraps checked exceptions only: it runs through
     * {@link RepositoryReader#read}, so a commit JGit cannot parse is a {@code CorruptObjectException} and the
     * documented {@link GitOutcome#FAILED}. When the run kept a draft whose commit cannot be parsed or is missing,
     * the detail and WARN {@code GIT_STORE-125} name the drafts beside the collection: such a draft is one of its roots.
     */
    private void collectGarbage(Run run) {
        StoredConfig config = repository.getConfig();
        config.setString(ConfigConstants.CONFIG_GC_SECTION, null, ConfigConstants.CONFIG_KEY_PRUNEEXPIRE, NOW);
        config.setString(ConfigConstants.CONFIG_GC_SECTION, null, ConfigConstants.CONFIG_KEY_PRUNEPACKEXPIRE, NOW);
        var started = new StartRecordingMonitor();
        @Nullable String failed;
        try (Git git = Git.wrap(repository)) {
            // the collection starts at no object: the zero id names the conversion, whose class alone is reported
            failed = RepositoryReader.read(ObjectId.zeroId(), COLLECTION, () -> collect(git, started));
        } catch (IOException | JGitInternalException e) {
            failed = e.getClass().getSimpleName();
        }
        if (failed != null) {
            LOGGER.debug("The garbage collection of %s failed: %s", alias, failed);
            LOGGER.warn(GitStoreLogMessages.WARN.GARBAGE_COLLECTION_FAILED, alias, failed);
            String detail = COLLECTION + ": " + failed;
            if (run.unparsed > 0) {
                // a draft is a root of the collection: such a draft may be what it failed at, and then it fails at
                // every run until the draft is removed; the class alone does not tell which reference it was
                LOGGER.warn(GitStoreLogMessages.WARN.COLLECTION_BEHIND_UNREADABLE_DRAFT, alias, run.unparsed);
                detail += ", " + run.kept() + POSSIBLE_CAUSE;
            }
            run.incomplete(ExpiryReport.Undone.COLLECTION, new StoreResult<>(
                    new StoreResult.PassedOn(GitOutcome.FAILED), null, detail));
        } else if (!started.started()) {
            LOGGER.warn(GitStoreLogMessages.WARN.GARBAGE_COLLECTION_SKIPPED, alias);
            run.incomplete(ExpiryReport.Undone.COLLECTION,
                    new StoreResult<>(new StoreResult.PassedOn(GitOutcome.CONFLICT), null, GC_SKIPPED));
        }
    }

    /**
     * Runs the collection.
     *
     * @return the class of the checked exception JGit ended it with, or {@code null} when it ended without one
     */
    private static @Nullable String collect(Git git, ProgressMonitor monitor) {
        try {
            git.gc().setProgressMonitor(monitor).call();
            return null;
        } catch (GitAPIException e) {
            return e.getClass().getSimpleName();
        }
    }

    /**
     * A progress monitor that records whether the collection started: JGit 8.0.0 {@code GC.doGc} calls
     * {@link #start(int)} only after it took {@value #GC_PID}, so a monitor never started marks a skipped collection.
     */
    private static final class StartRecordingMonitor implements ProgressMonitor {

        private boolean started;

        boolean started() {
            return started;
        }

        @Override
        public void start(int totalTasks) {
            started = true;
        }

        @Override
        public void beginTask(String title, int totalWork) {
            // the progress of a running collection is not reported
        }

        @Override
        public void update(int completed) {
            // the progress of a running collection is not reported
        }

        @Override
        public void endTask() {
            // the progress of a running collection is not reported
        }

        @Override
        public boolean isCancelled() {
            return false;
        }

        @Override
        public void showDuration(boolean enabled) {
            // the progress of a running collection is not reported
        }
    }
}
