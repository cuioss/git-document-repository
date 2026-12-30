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

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;
import lombok.experimental.UtilityClass;

/**
 * The {@link LogRecord} holder of {@code git-store} (GDR-GEN-4). Identifiers carry the prefix {@value #PREFIX} and
 * follow the CUI ranges: INFO 1-99, WARN 100-199, ERROR 200-299. The catalogue is
 * {@code git-store/doc/LogMessages.adoc}.
 * <p>
 * No message carries anything GDR-NFR-3 forbids: a message names a provider id, a configuration key, a repository
 * alias, a path, a reference, a commit id, an outcome or a number, never a configured value, a key reference, key
 * material, a token, a password, the user information of a remote, a content, an e-mail address or a person name. The
 * messages of a save name no path of the saved document, only the number of conflicting paths.
 *
 * @since 0.1
 */
@UtilityClass
public final class GitStoreLogMessages {

    /** The prefix of every identifier of {@code git-store}. */
    public static final String PREFIX = "GIT_STORE";

    /**
     * Messages at level INFO.
     *
     * @since 0.1
     */
    @UtilityClass
    public static final class INFO {

        /**
         * The providers of the store were selected: the ids of the signing key source, the person directory and the
         * anchor provider.
         */
        public static final LogRecord PROVIDERS_SELECTED = LogRecordModel.builder()
                .template("Selected the providers: signing key source %s, person directory %s, anchor provider %s")
                .prefix(PREFIX)
                .identifier(1)
                .build();

        /** A save was accepted by the remote: the repository alias, the target reference and the commit id. */
        public static final LogRecord SAVED = LogRecordModel.builder()
                .template("Saved repository %s, reference %s at commit %s")
                .prefix(PREFIX)
                .identifier(2)
                .build();

        /**
         * A save conflicted and pushed nothing: the repository alias, the target reference and the number of
         * conflicting paths, never a path.
         */
        public static final LogRecord SAVE_CONFLICT = LogRecordModel.builder()
                .template("Did not save repository %s, reference %s: %s conflicting paths")
                .prefix(PREFIX)
                .identifier(3)
                .build();

        /** The expired drafts were deleted and the garbage collected: the repository alias and the number deleted. */
        public static final LogRecord DRAFTS_EXPIRED = LogRecordModel.builder()
                .template("Expired the drafts of repository %s: %s deleted")
                .prefix(PREFIX)
                .identifier(4)
                .build();

        /**
         * A finalize completed, {@code main} and the version reference both on the remote: the repository alias, the
         * version reference and the version commit id.
         */
        public static final LogRecord FINALIZED = LogRecordModel.builder()
                .template("Finalized repository %s, version %s at commit %s")
                .prefix(PREFIX)
                .identifier(5)
                .build();

        /**
         * A signature verification of a reference finished: the number of commits walked and the number of commits
         * without a valid signature, never the reference, whose name may carry a document id, a principal, a key or a
         * commit message.
         */
        public static final LogRecord SIGNATURES_VERIFIED = LogRecordModel.builder()
                .template("Verified the signatures of a reference: %s commits, %s unverified")
                .prefix(PREFIX)
                .identifier(6)
                .build();

        /**
         * The anchor provider {@code signed} signed a proof (GDR-STORE-18): the repository alias, the object id of the
         * subject, the time of the statement, its sequence number and the SHA-256 of the proof, nothing else. It records
         * the signing, before the note is written: a proof whose push failed while its notes tip stayed the same is kept
         * and published by a later due check without the provider signing it again, while a proof whose notes tip moved is dropped and a
         * later due check signs a new one, so a subject may have several of these records; its publication is
         * {@code GIT_STORE-9}.
         */
        public static final LogRecord PROOF_SIGNED = LogRecordModel.builder()
                .template("Signed an anchor proof of repository %s for object %s at %s, sequence %s, SHA-256 %s")
                .prefix(PREFIX)
                .identifier(7)
                .build();

        /** A checkpoint commit was written (GDR-STORE-16): the repository alias, its number and its commit id. */
        public static final LogRecord CHECKPOINT_CREATED = LogRecordModel.builder()
                .template("Created a checkpoint of repository %s: number %s at commit %s")
                .prefix(PREFIX)
                .identifier(8)
                .build();

        /** The note of an anchor proof is on the remote (GDR-STORE-17): the repository alias and the anchored commit. */
        public static final LogRecord SUBJECT_ANCHORED = LogRecordModel.builder()
                .template("Anchored a commit of repository %s: %s")
                .prefix(PREFIX)
                .identifier(9)
                .build();

        /**
         * An anchor verification finished (GDR-STORE-17, GDR-STORE-18): the provider id, the number of checkpoints, of
         * subjects, of proofs verified and of findings, never a commit id, a reference or a proof.
         */
        public static final LogRecord ANCHORS_VERIFIED = LogRecordModel.builder()
                .template("Verified the anchors of provider %s: %s checkpoints, %s subjects, %s proofs, %s findings")
                .prefix(PREFIX)
                .identifier(10)
                .build();

        /**
         * A branch of the clone is no longer held before an offending commit (GDR-STORE-26), with one of two outcomes: a
         * restoring commit released it and the branch reads on to the commit id given, or the remote deleted the branch,
         * the clone's branch is deleted with it and the commit id is {@code none}. The parameters are the repository
         * alias, the offending commit id that held it and the commit id the branch points at now or {@code none}, never
         * the branch, whose name may carry a document id, a key, a principal or a path.
         */
        public static final LogRecord HOLD_RELEASED = LogRecordModel.builder()
                .template("Released the hold of a branch of repository %s before commit %s, now at commit %s")
                .prefix(PREFIX)
                .identifier(11)
                .build();
    }

    /**
     * Messages at level WARN.
     *
     * @since 0.1
     */
    @UtilityClass
    public static final class WARN {

        /**
         * The start was refused: the detail of the result, which names a key, an alias or a service interface, never
         * a value.
         */
        public static final LogRecord START_REFUSED = LogRecordModel.builder()
                .template("Refused the start: %s")
                .prefix(PREFIX)
                .identifier(100)
                .build();

        /**
         * A save did not complete, for a reason other than a conflict: the repository alias, the target reference and
         * the outcome.
         */
        public static final LogRecord SAVE_NOT_COMPLETED = LogRecordModel.builder()
                .template("Did not complete the save of repository %s, reference %s: %s")
                .prefix(PREFIX)
                .identifier(101)
                .build();

        /**
         * The garbage collection after the draft expiry failed: the repository alias and the class of the exception,
         * never its message.
         */
        public static final LogRecord GARBAGE_COLLECTION_FAILED = LogRecordModel.builder()
                .template("The garbage collection of repository %s failed: %s")
                .prefix(PREFIX)
                .identifier(102)
                .build();

        /**
         * The remote accepted a save, but the local target branch could not be moved: the repository alias, the
         * target reference and the class of the exception, never its message; the next fetch mirrors the remote branch.
         */
        public static final LogRecord LOCAL_BRANCH_NOT_MOVED = LogRecordModel.builder()
                .template("Did not move the local branch of repository %s, reference %s after the accepted save: %s")
                .prefix(PREFIX)
                .identifier(103)
                .build();

        /**
         * The garbage collection after the draft expiry was not run because another collection holds the clone's
         * {@code gc.pid}: the repository alias.
         */
        public static final LogRecord GARBAGE_COLLECTION_SKIPPED = LogRecordModel.builder()
                .template("Skipped the garbage collection of repository %s: another collection holds gc.pid")
                .prefix(PREFIX)
                .identifier(104)
                .build();

        /**
         * A finalize moved {@code main} on the remote, but its version reference is missing there: the repository
         * alias, the missing version reference and the version commit id; a repeated finalize creates the reference on
         * that commit.
         */
        public static final LogRecord FINALIZE_INCOMPLETE = LogRecordModel.builder()
                .template("Finalized repository %s onto main, but the version %s is missing for commit %s")
                .prefix(PREFIX)
                .identifier(105)
                .build();

        /**
         * A finalize did not complete, nothing of it on the remote: the repository alias, the branch of the document
         * or entry and the outcome.
         */
        public static final LogRecord FINALIZE_NOT_COMPLETED = LogRecordModel.builder()
                .template("Did not complete the finalize of repository %s, reference %s: %s")
                .prefix(PREFIX)
                .identifier(106)
                .build();

        /**
         * A periodic fetch returned a non-success, the schedule goes on: the repository alias and the outcome.
         */
        public static final LogRecord PERIODIC_FETCH_FAILED = LogRecordModel.builder()
                .template("The periodic fetch of repository %s failed: %s")
                .prefix(PREFIX)
                .identifier(107)
                .build();

        /**
         * A save, finalize, checkpoint or anchor note was refused because its commit could not be signed, nothing of it
         * on the remote; a signing key source that throws is not logged here, its exception propagates: the repository
         * alias, the class of the reference
         * ({@code main}, {@code branch}, {@code version}, {@code checkpoint tag}, {@code notes reference}) and the outcome,
         * never the reference name, the key reference, key material, the detail of the signing key source or a
         * throwable.
         */
        public static final LogRecord SIGNING_FAILED = LogRecordModel.builder()
                .template("Did not sign the commit of repository %s for a %s: %s")
                .prefix(PREFIX)
                .identifier(110)
                .build();

        /**
         * A due check of the anchoring left subjects pending, to be retried by the next one (GDR-STORE-15): the
         * repository alias and the reason, which is the outcome and, after a colon, a detail of the store or one the
         * provider declares in {@link AnchorProvider#refusalDetails()}, never another detail of the provider or a
         * proof.
         */
        public static final LogRecord ANCHORING_PENDING = LogRecordModel.builder()
                .template("Left anchor subjects of repository %s pending: %s")
                .prefix(PREFIX)
                .identifier(111)
                .build();

        /**
         * The push of a checkpoint tag or an anchor note failed; it is kept locally and pushed by the next due check
         * (GDR-STORE-16, GDR-STORE-17): the repository alias and the outcome.
         */
        public static final LogRecord ANCHOR_PUSH_INCOMPLETE = LogRecordModel.builder()
                .template("Did not push an anchoring reference of repository %s, kept for the next due check: %s")
                .prefix(PREFIX)
                .identifier(112)
                .build();

        /**
         * A refresh of the index could not read one source; it keeps the previous entries of that source, the other
         * sources are published fresh, and the next save, finalize or fetch of the writer retries it (GDR-STORE-9): the repository
         * alias, the class of the source ({@code main}, {@code working branch}, {@code collection branch} or {@code key branch}), never
         * its reference name, and the class name of the exception, never its message.
         */
        public static final LogRecord INDEX_SOURCE_UNREAD = LogRecordModel.builder()
                .template("Kept the previous index entries of repository %s for a %s that could not be read: %s")
                .prefix(PREFIX)
                .identifier(113)
                .build();

        /**
         * A close of the writer was refused because it was issued inside a callback that holds a lock of the clone; the
         * writer stays open and is closed by a close after the callback returned: the repository alias and the detail
         * of the refusal.
         */
        public static final LogRecord CLOSE_REFUSED = LogRecordModel.builder()
                .template("Did not close the writer of repository %s, close it after the callback returned: %s")
                .prefix(PREFIX)
                .identifier(114)
                .build();

        /**
         * A branch of the clone is held before a commit signed with a key restricted to paths that changes a path
         * outside them, before a commit above 16 MiB, whoever signed it, whose changed paths all count as outside, or
         * before a commit whose tree is above the bound of a tree or cannot be read (GDR-STORE-26); the store reads and
         * writes the branch no further until a commit signed with an unrestricted key restores the files or, for such a
         * tree, until a commit has one within the bound; when a restricted key signed the commit with that tree or the
         * one after it, a commit of an unrestricted key has to bring back the whole tree the branch is held at. The
         * remote deleting the branch releases the hold with no commit restoring anything ({@link INFO#HOLD_RELEASED}
         * with {@code none} as the commit the branch is at). It names the repository alias, the commit id the branch is held at ({@code none} when no commit of it can be
         * read) and the offending commit id, never the branch, a key, a principal or a path.
         */
        public static final LogRecord BRANCH_HELD = LogRecordModel.builder()
                .template("Held a branch of repository %s at commit %s before the commit %s outside the paths of its key,"
                        + " above 16 MiB, or with a tree above the bound or not readable")
                .prefix(PREFIX)
                .identifier(115)
                .build();

        /**
         * A scheduled run of the periodic fetch or of the periodic anchoring did not complete, so its executor ended the
         * schedule (GDR-STORE-9, GDR-STORE-15): the schedule ({@code fetch} or {@code anchoring}) and the repository
         * alias, never the exception, whose class and message the caller reads from {@code failure()} of the schedule.
         * A due check handed over after a save, a finalize or a fetch is no scheduled run and is not logged here.
         */
        public static final LogRecord SCHEDULE_ENDED = LogRecordModel.builder()
                .template("The %s schedule of repository %s ended without completing")
                .prefix(PREFIX)
                .identifier(116)
                .build();

        /**
         * A refresh of the index skipped a document recorded as failed: its contributor threw for the files the
         * document still has, at the commit its source is still at, so the contributor is not called and the document
         * keeps its previous entry or stays out of the index (GDR-STORE-9). Logged on every refresh that skips the
         * document; a new commit of the source retries it. The repository alias, the full name of the source reference
         * ({@code main}, a collection branch or a working branch, never a draft) and the key of the document, its
         * collection and its id, as {@code <collection>/<id>}; never a path, a content or the exception.
         */
        public static final LogRecord INDEX_DOCUMENT_SKIPPED = LogRecordModel.builder()
                .template("Index of repository %s: skipped a document recorded as failed, source %s, document %s/%s")
                .prefix(PREFIX)
                .identifier(117)
                .build();

        /**
         * A due checkpoint was not made (GDR-STORE-16): the repository alias and the reason, a rule of the store, the
         * checkpoint tag or an outcome, never a listed reference. The versions are anchored all the same.
         */
        public static final LogRecord CHECKPOINT_NOT_MADE = LogRecordModel.builder()
                .template("Did not make a due checkpoint of repository %s: %s")
                .prefix(PREFIX)
                .identifier(118)
                .build();

        /**
         * The newest checkpoint is dated after the clock of the store by more than the allowed skew, so its interval
         * is not waited for (GDR-STORE-16): the repository alias and the number of the checkpoint.
         */
        public static final LogRecord CHECKPOINT_DATED_AHEAD = LogRecordModel.builder()
                .template("The newest checkpoint of repository %s, number %s, is dated after the clock; the next one does not wait for the interval")
                .prefix(PREFIX)
                .identifier(119)
                .build();

        /**
         * A fetch removed, moved or set back a reference of the anchoring, a checkpoint tag or the notes of a provider,
         * which nobody moves back or deletes (GDR-STORE-16, GDR-STORE-17): the repository alias and the reference.
         */
        public static final LogRecord ANCHORING_REFERENCE_SET_BACK = LogRecordModel.builder()
                .template("A fetch of repository %s removed or set back the anchoring reference %s")
                .prefix(PREFIX)
                .identifier(120)
                .build();

        /**
         * The draft expiry kept drafts whose commit could not be read (GDR-STORE-7): the number of drafts and the
         * repository alias, never a reference, which holds the pseudonym of its user. Each stays until its user
         * discards it ({@code StoreWriter.discardDraft}) or an operator removes its reference.
         */
        public static final LogRecord DRAFTS_UNREADABLE = LogRecordModel.builder()
                .template("Kept %s drafts that could not be read in repository %s")
                .prefix(PREFIX)
                .identifier(121)
                .build();

        /**
         * The draft expiry deleted nothing and collected no garbage because a directory below {@code refs/} could not
         * be listed or a file in it could not be read (GDR-STORE-7): the repository alias and the class of the exception, never its message, which
         * holds the path.
         */
        public static final LogRecord REFERENCES_NOT_LISTED = LogRecordModel.builder()
                .template("Did not expire the drafts of repository %s, the references below refs/ cannot all be read: %s")
                .prefix(PREFIX)
                .identifier(122)
                .build();

        /**
         * The opening of the first writer of a clone in this JVM removed lock files a process that ended had left
         * (GDR-STORE-26): the number of files, the repository alias and where they lay, {@code packed-refs.lock} or
         * the prefix below {@code refs/}, such as {@code refs/heads/}, never the name of a reference.
         */
        public static final LogRecord LEFTOVER_LOCKS_REMOVED = LogRecordModel.builder()
                .template("Removed %s leftover lock files of repository %s: %s")
                .prefix(PREFIX)
                .identifier(123)
                .build();

        /**
         * The opening of the first writer of a clone in this JVM could not search or remove the leftover lock files
         * (GDR-STORE-26): the repository alias and the class of the exception, never its message. The open goes on.
         */
        public static final LogRecord LEFTOVER_LOCKS_NOT_REMOVED = LogRecordModel.builder()
                .template("Could not remove the leftover lock files of repository %s: %s")
                .prefix(PREFIX)
                .identifier(124)
                .build();

        /**
         * The garbage collection after the draft expiry failed while drafts are kept whose commit cannot be parsed or
         * is missing (GDR-STORE-7): the repository alias and the number of those drafts, never a reference, which
         * holds the pseudonym of its user. A draft is a root of the collection, so such a draft may be the cause, and
         * the record does not say that it is: the collection also fails at an unreadable commit behind another
         * reference. While such a draft is the cause, the collection fails at every run and nothing is collected,
         * until the draft is removed, by its user through {@code StoreWriter.discardDraft} or by an operator.
         */
        public static final LogRecord COLLECTION_BEHIND_UNREADABLE_DRAFT = LogRecordModel.builder()
                .template("The garbage collection of repository %s failed; the %s kept drafts whose commit cannot be read may be the cause")
                .prefix(PREFIX)
                .identifier(125)
                .build();

        /**
         * An open or a fetch could not check branches of a clone (GDR-STORE-26): the number of branches and the
         * repository alias, never a reference, which may hold a pseudonym. Each such branch takes no save and no
         * finalize; after a fetch it stays where it was, and an open takes it out of the clone. The other branches
         * are fetched and held; the result of the fetch and {@code StoreWriter.branchFaults} name them. Logged when
         * the set of these branches changes and is not empty: nothing is logged when the last fault ends.
         */
        public static final LogRecord BRANCHES_NOT_CHECKED = LogRecordModel.builder()
                .template("Could not check %s branches of repository %s; they take no write until they can be checked")
                .prefix(PREFIX)
                .identifier(126)
                .build();

        /**
         * The new commits of a subscribed branch could not be read from the clone, so a {@link CommitListener} was
         * not called with them (GDR-STORE-10): the repository alias, never a reference or a commit. The move stays
         * queued and is read again by the next save, finalize or fetch; the listener was told
         * ({@code CommitListener.missed}) and a component that answers from the branch is unavailable until the
         * commits are delivered. Logged once per subscription for a failure that lasts.
         */
        public static final LogRecord LISTENER_COMMITS_UNREAD = LogRecordModel.builder()
                .template("Could not read the new commits of a subscribed branch of repository %s; they stay queued for its listener")
                .prefix(PREFIX)
                .identifier(127)
                .build();
    }
}
