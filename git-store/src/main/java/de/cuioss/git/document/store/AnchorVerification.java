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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;


import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;

/**
 * The anchor verification of GDR-STORE-17 and GDR-STORE-18: checks the checkpoints, the versions and the stored
 * proofs of one anchor provider in a repository, read only (checked against JGit 8.0.0).
 * <p>
 * {@link #verifyAnchors(Repository, AnchorProvider)} walks the checkpoint tags from {@code refs/tags/checkpoints/1}
 * upward and every version, stored as the Git tag {@code refs/tags/<collection>/<id>/v<n>}, and reports, as
 * {@link Finding}s:
 * <ul>
 * <li>every Git tag of the name form of a version that is none ({@link Kind#NOT_A_VERSION});</li>
 * <li>every missing checkpoint number below the highest one ({@link Kind#CHECKPOINT_MISSING}), one finding per gap;</li>
 * <li>every subject, the commit of a checkpoint or of a version, without a note in
 * {@code refs/notes/anchors/<provider>} ({@link Kind#NO_PROOF});</li>
 * <li>every stored proof the provider does not verify with {@link StoreOutcome#OK} ({@link Kind#PROOF_REJECTED}): the
 * proofs are verified in chain order, the order in which the notes commits of the notes reference added them along its
 * first parents, each with the proof before it as {@code previous}; a note that is no base64 is rejected as
 * {@link StoreOutcome#SIGNATURE_INVALID}. Each proof is read when it is verified, so the verification holds only the
 * current proof and the one before it, never every proof of the notes reference;</li>
 * <li>every stored proof whose commit is no subject, neither the commit of a version nor that of a checkpoint
 * ({@link Kind#PROOF_WITHOUT_SUBJECT}), once per commit: a proof stays in the notes when its checkpoint tag or its
 * version is deleted, when a version tag is moved to another commit, when the repository is set back to an earlier
 * state and when the newest checkpoint is replaced, so each of these shows as this finding while the notes are
 * there;</li>
 * <li>every commit that a notes commit proves and a later notes commit proves again ({@link Kind#PROVEN_AGAIN}), with
 * the times its proofs state, since the store never replaces a proof: a note was removed, or the notes reference set
 * back, and a later due check obtained a new proof with a later time;</li>
 * <li>every reference a checkpoint lists in its file {@value Checkpoints#REFS_FILE} whose listed object id is no longer
 * reachable from the reference ({@link Kind#REFERENCE_UNREACHABLE}, also for a reference that no longer exists), and
 * every listed Git tag that no longer points at the listed object id ({@link Kind#GIT_TAG_RETARGETED});</li>
 * <li>the chain of the checkpoints (GDR-STORE-16): a checkpoint whose only parent is not the commit of the checkpoint
 * before it ({@link Kind#CHECKPOINT_CHAIN_BROKEN}), so a checkpoint tag moved to a commit that does not follow the
 * checkpoint before it is reported, and so is the checkpoint after a moved one. The newest checkpoint has none after
 * it: one replaced by a commit with the right parent shows as {@link Kind#NO_PROOF} until the next due check anchors
 * the replacement, and as the {@link Kind#PROOF_WITHOUT_SUBJECT} of the replaced commit before and after it. A branch
 * rewritten behind a checkpoint is {@link Kind#REFERENCE_UNREACHABLE}; a checkpoint tag on the commit of a lower one ({@link Kind#CHECKPOINT_DUPLICATE}); and a
 * checkpoint that cannot be read as one, by its tag, its message, its tree or a line of its file
 * ({@link Kind#CHECKPOINT_UNREADABLE}); a checkpoint tree that ends inside an entry, which JGit 8.0.0 reads with an
 * unchecked {@link ArrayIndexOutOfBoundsException} converted into a {@link CorruptObjectException}, is such a tree, once
 * by its tag and once by its file {@value Checkpoints#REFS_FILE}.</li>
 * </ul>
 * A repository with a shallow boundary (JGit 8.0.0 {@code ObjectDatabase.getShallowCommits}) is
 * {@link StoreOutcome#INCOMPLETE}, never a success, because the reachability of a listed object cannot be decided
 * beyond it. A Git tag of the name form of a version that is no version ({@link VersionTags}), one on a blob or a
 * tree among them, is no subject, as the due check of the anchoring skips it, and is reported
 * ({@link Kind#NOT_A_VERSION}). A
 * checkpoint tag or version reference that points at a missing object cannot be verified and ends the verification as
 * a failure, never as a clean report. Every note is read bounded by {@link ExplicitSave#BLOB_LIMIT}, as the file of
 * every checkpoint; a larger one ends the verification as a failure. The reachability of a reference that several
 * checkpoints list at the same object id is decided once. The verification changes no reference and writes no object.
 * A finished verification is logged once as {@code GIT_STORE-10} with the provider id and the counts only.
 * <p>
 * The report holds the time each verified proof states ({@link Report#times()}), in chain order. A time before the
 * commit time of its subject, or long after it, is no finding: an authority may be out of reach for long, and no
 * limit fits every installation, so the caller compares the times with what it expects.
 * <p>
 * The versions are read as the anchoring reads them ({@link VersionTags}): in a clone of the store whose fetched
 * {@code main} is ahead of a held {@code main}, a version above the held commit is a subject too (GDR-STORE-26), so its
 * proof belongs to a subject and its tag is no {@link Kind#NOT_A_VERSION}.
 * <p>
 * Every version is a subject: a repository anchored with {@code anchor.versions} set to {@code false} reports a
 * {@link Kind#NO_PROOF} for each version, which the caller of a CI run that knows the setting filters; the
 * verification reads no configuration.
 * <p>
 * The provider is not isolated: an exception of its {@code id} or {@code verify} ends the verification and propagates
 * unchanged to its caller. A repository that cannot be read, an {@link IOException}, also one wrapped as an
 * {@link UncheckedIOException} by the reachability check, ends it with the passed-on {@link GitOutcome#FAILED} naming the
 * class of the exception only; every other exception propagates. A commit JGit cannot parse (in the notes chain, the
 * checkpoint chain, behind a version reference or in the history a reachability check walks), a notes tree that ends
 * inside an entry and an object too large to load are such an exception: every read goes through
 * {@link RepositoryReader} of {@code git-core}, which converts JGit 8.0.0's unchecked failure into a
 * {@code CorruptObjectException} with the JGit exception as its cause, so the verification keeps no conversion of its
 * own.
 *
 * @since 0.1
 */
public final class AnchorVerification {

    private static final CuiLogger LOGGER = new CuiLogger(AnchorVerification.class);

    /** The detail of a repository with a shallow boundary. */
    static final String SHALLOW = "anchors: history is shallow";

    private AnchorVerification() {
    }

    /**
     * What a finding of the anchor verification is about: the closed list of the verification.
     *
     * @since 0.1
     */
    public enum Kind {
        /** A checkpoint number below the highest one has no tag; the subject names the gap. */
        CHECKPOINT_MISSING,
        /** A checkpoint or version commit has no note under the notes reference of the provider. */
        NO_PROOF,
        /** The provider did not verify a stored proof; the outcome says why. */
        PROOF_REJECTED,
        /** A reference a checkpoint lists no longer reaches the listed object id, or no longer exists. */
        REFERENCE_UNREACHABLE,
        /** A Git tag a checkpoint lists no longer points at the listed object id, or no longer exists. */
        GIT_TAG_RETARGETED,
        /**
         * A checkpoint does not follow the one before it: checkpoint {@code n} does not have the commit of checkpoint
         * {@code n-1} as its only parent, or the first checkpoint has a parent. A checkpoint tag moved to a commit
         * with another parent shows as this finding, and so does the checkpoint after a moved one; a newest checkpoint
         * replaced by a commit with the right parent does not ({@link #PROOF_WITHOUT_SUBJECT}), and a rewritten branch
         * is {@link #REFERENCE_UNREACHABLE}.
         */
        CHECKPOINT_CHAIN_BROKEN,
        /** A checkpoint tag points at the same commit as a checkpoint tag with a lower number. */
        CHECKPOINT_DUPLICATE,
        /**
         * A checkpoint cannot be read as one: its tag points at no commit, its message is not
         * {@code Checkpoint <n>}, its tree holds anything but the regular file {@value Checkpoints#REFS_FILE}, or a
         * line of that file is not of the form {@code <object id> SP <reference name>}.
         */
        CHECKPOINT_UNREADABLE,
        /**
         * A Git tag has the name of a version, {@code refs/tags/<collection>/<id>/v<n>}, and is none
         * ({@link VersionTags}): it does not point at the version commit of that document and number on
         * {@code main}. The store did not write it, and it is no subject.
         */
        NOT_A_VERSION,
        /**
         * A stored proof is about a commit that is no subject, neither the commit of a version nor that of a
         * checkpoint: its checkpoint tag or its version was deleted or moved, the repository was set back, or the
         * newest checkpoint was replaced. The subject of the finding is that commit; it is reported once however many
         * notes commits prove it.
         */
        PROOF_WITHOUT_SUBJECT,
        /**
         * A notes commit proves a commit that an earlier notes commit already proved: a note was removed, or the notes
         * reference set back, and a later due check obtained a new proof. Only proofs the provider verified count: the
         * finding carries their times, at least two, in chain order, and a further proof of the commit that is
         * rejected is a {@link #PROOF_REJECTED} of its own.
         */
        PROVEN_AGAIN
    }

    /**
     * One finding of the anchor verification.
     *
     * @param kind      what the finding is about
     * @param subject   the full commit id of the subject or of the checkpoint that lists the reference; for
     *                  {@link Kind#CHECKPOINT_MISSING} the missing tag, {@code refs/tags/checkpoints/<n>}, or the gap
     *                  {@code refs/tags/checkpoints/<n>..<m>}; for {@link Kind#CHECKPOINT_UNREADABLE} of a tag that
     *                  points at no commit the tag; for {@link Kind#NOT_A_VERSION} the full id of the object the
     *                  tag points at
     * @param reference the Git tag for {@link Kind#NOT_A_VERSION}; the listed reference for {@link Kind#REFERENCE_UNREACHABLE} and {@link Kind#GIT_TAG_RETARGETED};
     *                  the checkpoint tag for {@link Kind#CHECKPOINT_CHAIN_BROKEN}, {@link Kind#CHECKPOINT_DUPLICATE}
     *                  and {@link Kind#CHECKPOINT_UNREADABLE}, or {@value Checkpoints#REFS_FILE} for a malformed line
     *                  of that file; {@code null} otherwise
     * @param outcome   the outcome of the provider for {@link Kind#PROOF_REJECTED}, {@code null} otherwise
     * @param times     for {@link Kind#PROVEN_AGAIN} the times the verified proofs of the commit state, at least two,
     *                  in chain order, the earliest proof first; empty otherwise
     * @since 0.1
     */
    public record Finding(Kind kind, String subject, @Nullable String reference, @Nullable StoreOutcome outcome,
    List<Instant> times) {

        /**
         * Checks the components and copies the times.
         *
         * @param kind      the kind
         * @param subject   the subject
         * @param reference the reference, or {@code null}
         * @param outcome   the outcome, or {@code null}
         * @param times     the times
         * @throws NullPointerException if {@code kind}, {@code subject}, {@code times} or a time is {@code null}
         */
        public Finding {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(subject, "subject");
            times = List.copyOf(times);
        }

        /**
         * Creates a finding without times.
         *
         * @param kind      the kind
         * @param subject   the subject
         * @param reference the reference, or {@code null}
         * @param outcome   the outcome, or {@code null}
         * @throws NullPointerException if {@code kind} or {@code subject} is {@code null}
         */
        public Finding(Kind kind, String subject, @Nullable String reference, @Nullable StoreOutcome outcome) {
            this(kind, subject, reference, outcome, List.of());
        }
    }

    /**
     * The time one stored proof states, as the provider returned it from {@link AnchorProvider#verify}.
     *
     * @param subject the full id of the commit the proof is about
     * @param time    the time the proof establishes
     * @since 0.1
     */
    public record ProvenTime(String subject, Instant time) {

        /**
         * Checks the components.
         *
         * @param subject the subject
         * @param time    the time
         * @throws NullPointerException if an argument is {@code null}
         */
        public ProvenTime {
            Objects.requireNonNull(subject, "subject");
            Objects.requireNonNull(time, "time");
        }
    }

    /**
     * The report of an anchor verification.
     *
     * @param checkpoints the number of checkpoint tags
     * @param subjects    the number of subjects: checkpoint and version commits
     * @param proofs      the number of proofs verified in chain order
     * @param times       the time each proof states that the provider verified, in chain order; a commit proven by
     *                    several notes commits has one entry per proof, a rejected proof none
     * @param findings    the findings, empty when the anchoring is complete and every proof verifies
     * @since 0.1
     */
    public record Report(int checkpoints, int subjects, int proofs, List<ProvenTime> times, List<Finding> findings) {

        /**
         * Copies the times and the findings.
         *
         * @param checkpoints the number of checkpoint tags
         * @param subjects    the number of subjects
         * @param proofs      the number of proofs
         * @param times       the proven times
         * @param findings    the findings
         * @throws NullPointerException if {@code times}, {@code findings} or an element is {@code null}
         */
        public Report {
            times = List.copyOf(times);
            findings = List.copyOf(findings);
        }

        /**
         * Tells whether the verification found nothing.
         *
         * @return whether there is no finding
         */
        public boolean clean() {
            return findings.isEmpty();
        }
    }

    /**
     * Verifies the checkpoints, the versions and the stored proofs of a provider.
     *
     * @param repository the repository, read only
     * @param provider   the anchor provider whose notes reference {@code refs/notes/anchors/<id>} holds the proofs
     * @return {@link StoreOutcome#OK} with the report; {@link StoreOutcome#INCOMPLETE} with {@value #SHALLOW} for a
     *         repository with a shallow boundary; the passed-on {@link GitOutcome#FAILED} with
     *         {@code anchors: <simple class name of the exception>} when the repository cannot be read, a checkpoint tag
     *         included that points at a missing object, a commit or notes tree JGit cannot parse
     *         ({@code anchors: CorruptObjectException}), or a note or checkpoint file above
     *         {@link ExplicitSave#BLOB_LIMIT}; the provider's id is read before the repository, and
     *         {@link AnchorProvider#verify} is called after every other read of the repository, each stored proof read
     *         just before it is verified, so only that proof and the one before it are held; a proof that cannot be
     *         read ends the verification as this failure also after earlier proofs were verified
     * @throws NullPointerException if an argument is {@code null}
     * @throws RuntimeException     any exception of {@link AnchorProvider#id} or {@link AnchorProvider#verify}, an
     *                              {@link UncheckedIOException} or a {@link LargeObjectException} included, propagates
     *                              unchanged, since the provider is called outside every handler
     */
    public static StoreResult<Report> verifyAnchors(Repository repository, AnchorProvider provider) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(provider, "provider");
        // read outside the handler below, so an exception of the provider's id propagates unchanged
        String providerId = provider.id();
        Reading reading;
        try {
            if (!repository.getObjectDatabase().getShallowCommits().isEmpty()) {
                return StoreResult.of(StoreOutcome.INCOMPLETE, SHALLOW);
            }
            reading = read(repository, providerId);
        }
        // a repository that cannot be read ends the verification as a result, naming the class of the failure only
        // (GDR-STORE-17, GDR-NFR-3): an IOException, a malformed or too large commit, notes tree or checkpoint tree
        // included (every read goes through RepositoryReader, which converts JGit's unchecked parse failures and its
        // LargeObjectException into a CorruptObjectException), or the UncheckedIOException of the cached reachability
        // check (reachesQuietly); the provider is called only outside this handler, its id before the reads and verify
        // after them, each stored proof read in its own handler just before its verify, so an exception of the
        // provider, one of these types included, propagates unchanged
        catch (IOException | UncheckedIOException e) {
            return failed(e.getClass());
        }
        Verified verified = new Verified(new ArrayList<>(reading.checkpointFindings()), reading.repeated());
        // each proof is read just before the provider verifies it: only it and the one before it are held
        byte[] previous = new byte[0];
        try (ObjectReader reader = repository.newObjectReader()) {
            for (StoredNote stored : reading.proofs()) {
                byte[] raw;
                try {
                    raw = ExplicitSave.readBlob(reader, stored.note());
                } catch (IOException e) {
                    return failed(e.getClass());
                }
                Optional<byte[]> decoded = Optional.ofNullable(AnchorNotes.decode(raw));
                // the provider is called outside the handler above, so its exceptions propagate unchanged
                if (decoded.isPresent()) {
                    byte[] proof = decoded.get();
                    verified.add(stored.subject(), provider.verify(stored.subject(), proof.clone(), previous.clone()));
                    previous = proof;
                } else {
                    verified.add(stored.subject(), null);
                    previous = raw;
                }
            }
        }
        List<Finding> findings = verified.findings();
        findings.addAll(reading.laterFindings());
        LOGGER.info(GitStoreLogMessages.INFO.ANCHORS_VERIFIED, providerId, reading.checkpoints(),
                reading.subjects(), reading.proofs().size(), findings.size());
        return StoreResult.ok(new Report(reading.checkpoints(), reading.subjects(), reading.proofs().size(),
                verified.times(), findings));
    }

    /**
     * What the provider answered for the stored proofs, in chain order: the time of every verified proof, a
     * {@link Kind#PROOF_REJECTED} for every other one and, once all are verified, a {@link Kind#PROVEN_AGAIN} for
     * every commit with several verified proofs. It holds a time per proof and never a proof.
     */
    private static final class Verified {

        private final List<Finding> findings;
        private final List<ProvenTime> times = new ArrayList<>();
        private final SortedMap<ObjectId, List<Instant>> repeated = new TreeMap<>();

        /**
         * @param findings the findings so far, which the rejected proofs are added to
         * @param repeated the commits several notes commits prove
         */
        Verified(List<Finding> findings, Set<ObjectId> repeated) {
            this.findings = findings;
            repeated.forEach(subject -> this.repeated.put(subject, new ArrayList<>()));
        }

        /**
         * Records the answer of the provider for one proof. A note that is no base64 has no answer and is rejected as
         * {@link StoreOutcome#SIGNATURE_INVALID}, and so is an answer whose outcome is no {@link StoreOutcome} and a
         * success that states no time.
         *
         * @param subject  the commit the proof is about
         * @param answered the answer of {@link AnchorProvider#verify}; {@code null} for a note that is no base64
         */
        void add(ObjectId subject, @Nullable StoreResult<Instant> answered) {
            @Nullable Instant time = answered == null ? null : answered.value();
            StoreOutcome outcome = answered != null && answered.outcome() instanceof StoreOutcome store ? store
                    : StoreOutcome.SIGNATURE_INVALID;
            if (outcome != StoreOutcome.OK || time == null) {
                findings.add(new Finding(Kind.PROOF_REJECTED, subject.name(), null,
                        outcome == StoreOutcome.OK ? StoreOutcome.SIGNATURE_INVALID : outcome));
                return;
            }
            times.add(new ProvenTime(subject.name(), time));
            @Nullable List<Instant> again = repeated.get(subject);
            if (again != null) {
                again.add(time);
            }
        }

        /**
         * The findings so far, followed by one {@link Kind#PROVEN_AGAIN} per commit with several verified proofs; a
         * commit of several notes commits of which the provider verified at most one has none.
         */
        List<Finding> findings() {
            repeated.forEach((subject, proven) -> {
                if (proven.size() > 1) {
                    findings.add(new Finding(Kind.PROVEN_AGAIN, subject.name(), null, null, proven));
                }
            });
            return findings;
        }

        List<ProvenTime> times() {
            return times;
        }
    }

    /**
     * Reads everything the verification needs from the repository, without calling the provider: the checkpoints and
     * their findings, the stored proofs in chain order, the subjects without a proof and the listed references.
     *
     * @throws IOException if the repository cannot be read
     */
    private static Reading read(Repository repository, String providerId) throws IOException {
        List<Finding> checkpointFindings = new ArrayList<>();
        Map<Integer, ObjectId> checkpoints = new TreeMap<>();
        Set<ObjectId> subjects = new LinkedHashSet<>();
        try (ObjectReader reader = repository.newObjectReader(); RevWalk walk = RepositoryReader.walk(reader)) {
            List<ObjectId> versions = new ArrayList<>();
            for (Ref ref : RepositoryReader.references(repository, StoreReferences.GIT_TAGS)) {
                OptionalInt number = StoreReferences.checkpointNumber(ref.getName());
                if (number.isPresent()) {
                    checkpoints.put(number.getAsInt(), ref.getObjectId());
                }
            }
            VersionTags tags = VersionTags.anchored(repository);
            for (VersionTags.VersionTag version : tags.versions()) {
                versions.add(version.commit());
            }
            for (VersionTags.ForeignTag tag : tags.foreign()) {
                @Nullable ObjectId target = tag.target();
                checkpointFindings.add(new Finding(Kind.NOT_A_VERSION,
                        target == null ? tag.reference() : target.name(), tag.reference(), null));
            }
            missingCheckpoints(checkpoints, checkpointFindings);
            Map<Integer, RevCommit> checkpointCommits = new TreeMap<>();
            for (Map.Entry<Integer, ObjectId> checkpoint : checkpoints.entrySet()) {
                @Nullable RevCommit commit = checkpointCommit(walk, checkpoint.getKey(), checkpoint.getValue(),
                        checkpointFindings);
                if (commit != null) {
                    checkpointCommits.put(checkpoint.getKey(), commit);
                    subjects.add(commit.copy());
                }
            }
            checkpointChain(repository, checkpointCommits, checkpointFindings);
            for (ObjectId target : versions) {
                versionCommit(walk, target).ifPresent(commit -> subjects.add(commit.copy()));
            }
            List<Finding> laterFindings = new ArrayList<>();
            List<StoredNote> proofs = storedProofs(repository, reader, walk, StoreReferences.anchorNotes(providerId),
                    subjects, laterFindings);
            SortedSet<ObjectId> repeated = withoutSubject(proofs, subjects, laterFindings);
            Map<String, Boolean> reached = new HashMap<>();
            for (RevCommit checkpoint : checkpointCommits.values()) {
                listedReferences(repository, walk, checkpoint, reached, laterFindings);
            }
            return new Reading(checkpoints.size(), subjects.size(), checkpointFindings, proofs, repeated, laterFindings);
        }
    }

    /**
     * What the verification read from the repository before it calls the provider.
     *
     * @param checkpoints        the number of checkpoint tags
     * @param subjects           the number of subjects
     * @param checkpointFindings the findings of the checkpoints, reported before those of the proofs
     * @param proofs             the stored proofs in chain order, by id; their content is read when each is verified
     * @param repeated           the commits several notes commits prove
     * @param laterFindings      the subjects without a proof, the proofs without a subject and the findings of the
     *                           listed references, reported after those of the proofs
     */
    private record Reading(int checkpoints, int subjects, List<Finding> checkpointFindings, List<StoredNote> proofs,
    Set<ObjectId> repeated, List<Finding> laterFindings) {
    }

    /**
     * Reports every commit with a stored proof that is no subject ({@link Kind#PROOF_WITHOUT_SUBJECT}), once per
     * commit in the order of the ids, and finds the commits several notes commits prove. The ids come from a fetched
     * notes tree and are kept in ordered collections.
     *
     * @return the commits that occur more than once among the stored proofs
     */
    private static SortedSet<ObjectId> withoutSubject(List<StoredNote> proofs, Set<ObjectId> subjects,
            List<Finding> findings) {
        SortedSet<ObjectId> proven = new TreeSet<>();
        SortedSet<ObjectId> repeated = new TreeSet<>();
        for (StoredNote proof : proofs) {
            if (!proven.add(proof.subject())) {
                repeated.add(proof.subject());
            }
        }
        for (ObjectId subject : proven) {
            if (!subjects.contains(subject)) {
                findings.add(new Finding(Kind.PROOF_WITHOUT_SUBJECT, subject.name(), null, null));
            }
        }
        return repeated;
    }

    /**
     * One stored proof to verify, by its ids only: the content of the note is read when the proof is verified, so the
     * verification never holds more than the current proof and the one before it.
     *
     * @param subject the anchored commit
     * @param note    the blob of the note that holds the proof
     */
    private record StoredNote(ObjectId subject, ObjectId note) {
    }

    /**
     * The passed-on {@link GitOutcome#FAILED} naming the class of the failure only (GDR-NFR-3).
     *
     * @param failure the class of the failure that ended the verification
     */
    private static StoreResult<Report> failed(Class<?> failure) {
        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                "anchors: " + failure.getSimpleName());
    }

    /** Adds one finding per gap in the checkpoint numbers from 1 to the highest. */
    private static void missingCheckpoints(Map<Integer, ObjectId> checkpoints, List<Finding> findings) {
        int expected = 1;
        for (int number : checkpoints.keySet()) {
            if (number > expected) {
                String gap = StoreReferences.checkpoint(expected) + (number - 1 > expected ? ".." + (number - 1) : "");
                findings.add(new Finding(Kind.CHECKPOINT_MISSING, gap, null, null));
            }
            expected = number + 1;
        }
    }

    /**
     * Lists every proof of the notes reference in chain order, by the ids of its subject and its note, without reading
     * the content of a note, and reports every subject without a note.
     *
     * @return the stored proofs in chain order
     */
    private static List<StoredNote> storedProofs(Repository repository, ObjectReader reader, RevWalk walk,
            String notesRef, Set<ObjectId> subjects, List<Finding> findings) throws IOException {
        @Nullable Ref ref = RepositoryReader.reference(repository, notesRef).orElse(null);
        @Nullable ObjectId tipId = ref == null ? null : ref.getObjectId();
        @Nullable RevCommit tip = tipId == null ? null : RepositoryReader.parseCommit(walk, tipId);
        Map<ObjectId, ObjectId> before = Map.of();
        List<StoredNote> proofs = new ArrayList<>();
        for (RevCommit notesCommit : firstParents(walk, tip)) {
            Map<ObjectId, ObjectId> after = AnchorNotes.notes(reader, notesCommit);
            for (ObjectId subject : added(before, after)) {
                proofs.add(new StoredNote(subject, Objects.requireNonNull(after.get(subject))));
            }
            before = after;
        }
        Map<ObjectId, ObjectId> current = tip == null ? Map.of() : AnchorNotes.notes(reader, tip);
        for (ObjectId subject : subjects) {
            if (!current.containsKey(subject)) {
                findings.add(new Finding(Kind.NO_PROOF, subject.name(), null, null));
            }
        }
        return proofs;
    }

    /** The notes commits along the first parents of the tip, oldest first; none without a tip. */
    private static List<RevCommit> firstParents(RevWalk walk, @Nullable RevCommit tip) throws IOException {
        List<RevCommit> commits = new ArrayList<>();
        for (RevCommit commit = tip; commit != null;
             commit = commit.getParentCount() == 0 ? null : RepositoryReader.parseCommit(walk, commit.getParent(0))) {
            commits.add(commit);
        }
        Collections.reverse(commits);
        return commits;
    }

    /** The subjects whose note a notes commit added or changed against its first parent, by subject id. */
    private static List<ObjectId> added(Map<ObjectId, ObjectId> before, Map<ObjectId, ObjectId> after) {
        List<ObjectId> added = new ArrayList<>();
        after.forEach((subject, note) -> {
            if (!note.equals(before.get(subject))) {
                added.add(subject);
            }
        });
        added.sort(Comparator.comparing(ObjectId::name));
        return added;
    }

    /**
     * The commit a checkpoint tag points at, an annotated tag peeled; a tag that points at no commit, or at no object
     * id, is reported as {@link Kind#CHECKPOINT_UNREADABLE} with the tag as its subject and yields {@code null}. A
     * missing object propagates and ends the verification as a failure.
     */
    private static @Nullable RevCommit checkpointCommit(RevWalk walk, int number, @Nullable ObjectId target,
            List<Finding> findings) throws IOException {
        String tag = StoreReferences.checkpoint(number);
        if (target == null) {
            findings.add(new Finding(Kind.CHECKPOINT_UNREADABLE, tag, tag, null));
            return null;
        }
        try {
            return RepositoryReader.parseCommit(walk, target);
        } catch (IncorrectObjectTypeException _) {
            findings.add(new Finding(Kind.CHECKPOINT_UNREADABLE, tag, tag, null));
            return null;
        }
    }

    /**
     * Checks the chain and the shape of the checkpoints (GDR-STORE-16): every tag points at another commit, the
     * checkpoint {@code n} has the commit of checkpoint {@code n-1} as its only parent (the first one none; across a
     * gap, already reported, the parent is not checked), its message is {@code Checkpoint <n>}, and its tree holds the
     * regular file {@value Checkpoints#REFS_FILE} and nothing else.
     */
    private static void checkpointChain(Repository repository, Map<Integer, RevCommit> checkpoints,
            List<Finding> findings) throws IOException {
        Map<ObjectId, Integer> targets = new HashMap<>();
        for (Map.Entry<Integer, RevCommit> checkpoint : checkpoints.entrySet()) {
            int number = checkpoint.getKey();
            RevCommit commit = checkpoint.getValue();
            String tag = StoreReferences.checkpoint(number);
            @Nullable Integer earlier = targets.putIfAbsent(commit.copy(), number);
            if (earlier != null) {
                findings.add(new Finding(Kind.CHECKPOINT_DUPLICATE, commit.name(), tag, null));
                continue;
            }
            boolean follows;
            if (number == 1) {
                follows = commit.getParentCount() == 0;
            } else {
                // a missing or unreadable predecessor is reported already; its successor's parent cannot be checked
                @Nullable RevCommit previous = checkpoints.get(number - 1);
                follows = previous == null
                        || commit.getParentCount() == 1 && commit.getParent(0).equals(previous);
            }
            if (!follows) {
                findings.add(new Finding(Kind.CHECKPOINT_CHAIN_BROKEN, commit.name(), tag, null));
            }
            if (!(Checkpoints.MESSAGE + number).equals(commit.getFullMessage().stripTrailing())
                    || !refsFileOnly(repository, commit)) {
                findings.add(new Finding(Kind.CHECKPOINT_UNREADABLE, commit.name(), tag, null));
            }
        }
    }

    /**
     * Whether the tree of a checkpoint holds the regular file {@value Checkpoints#REFS_FILE} and nothing else; a
     * malformed tree does not, so its checkpoint is {@link Kind#CHECKPOINT_UNREADABLE}. A checkpoint tree is fetched, so
     * it may be malformed: JGit 8.0.0 {@code CanonicalTreeParser.parseEntry} raises
     * {@link ArrayIndexOutOfBoundsException} for a tree that ends inside an entry, which means the tree is corrupt;
     * {@link RepositoryReader#read} converts it into the {@link CorruptObjectException} it is.
     *
     * @throws IOException if the tree cannot be read
     */
    private static boolean refsFileOnly(Repository repository, RevCommit commit) throws IOException {
        try {
            return RepositoryReader.read(commit.getTree(), "checkpoint tree", () -> {
                try (TreeWalk walk = RepositoryReader.treeWalk(repository)) {
                    walk.addTree(commit.getTree());
                    if (!walk.next() || !Checkpoints.REFS_FILE.equals(walk.getPathString())
                            || !FileMode.REGULAR_FILE.equals(walk.getRawMode(0))) {
                        return false;
                    }
                    return !walk.next();
                }
            });
        } catch (CorruptObjectException e) {
            LOGGER.debug("The tree of a checkpoint is malformed: %s", e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * The commit a version reference points at, an annotated Git tag peeled; a version-shaped Git tag on a blob or a
     * tree is no subject, as the due check of the anchoring skips it. A missing object propagates and ends the
     * verification as a failure.
     */
    private static Optional<RevCommit> versionCommit(RevWalk walk, @Nullable ObjectId target) throws IOException {
        try {
            return Optional.of(commit(walk, target));
        } catch (IncorrectObjectTypeException _) {
            return Optional.empty();
        }
    }

    /**
     * Reports every reference a checkpoint lists that no longer reaches, or for a tag points at, the listed id, and a
     * line of the file {@value Checkpoints#REFS_FILE} that is not of the form {@code <object id> SP <reference name>}
     * as {@link Kind#CHECKPOINT_UNREADABLE}, as well as a malformed checkpoint tree, whose file cannot be read
     * ({@link Checkpoints#refsFileBlob}). The reachability of a listed object id from a reference is decided once
     * per verification for each tip the reference is observed at, keyed by the listed id, the reference name and that
     * tip, so a reference that moves during the run is decided again at its new tip, and one that stays unchanged is
     * decided once however many checkpoints list it. Package-private for the test of that cache.
     */
    static void listedReferences(Repository repository, RevWalk walk, RevCommit checkpoint,
            Map<String, Boolean> reached, List<Finding> findings) throws IOException {
        @Nullable ObjectId blob;
        try {
            blob = Checkpoints.refsFileBlob(repository, checkpoint);
        } catch (CorruptObjectException _) {
            // a malformed checkpoint tree: no line of its file can be read
            findings.add(new Finding(Kind.CHECKPOINT_UNREADABLE, checkpoint.name(), Checkpoints.REFS_FILE, null));
            return;
        }
        String content = blob == null ? "" : new String(ExplicitSave.readBlob(repository, blob), UTF_8);
        boolean unreadable = false;
        for (String line : content.split("\n")) {
            if (!line.isEmpty() && !listedReference(repository, walk, checkpoint, line, reached, findings)) {
                unreadable = true;
            }
        }
        if (unreadable) {
            findings.add(new Finding(Kind.CHECKPOINT_UNREADABLE, checkpoint.name(), Checkpoints.REFS_FILE, null));
        }
    }

    /**
     * Checks one line of the file {@value Checkpoints#REFS_FILE} of a checkpoint: a listed Git tag that points elsewhere
     * now is {@link Kind#GIT_TAG_RETARGETED}, a listed branch or note that is gone or no longer reaches the listed id is
     * {@link Kind#REFERENCE_UNREACHABLE}.
     *
     * @return whether the line is of the form {@code <object id> SP <reference name>}
     */
    private static boolean listedReference(Repository repository, RevWalk walk, RevCommit checkpoint, String line,
            Map<String, Boolean> reached, List<Finding> findings) throws IOException {
        int space = line.indexOf(' ');
        if (space < 0 || !GitIdentity.isFullCommitId(line.substring(0, space)) || space == line.length() - 1) {
            return false;
        }
        ObjectId listed = ObjectId.fromString(line.substring(0, space));
        String name = line.substring(space + 1);
        @Nullable Ref ref = RepositoryReader.reference(repository, name).orElse(null);
        @Nullable ObjectId now = ref == null ? null : ref.getObjectId();
        if (name.startsWith(StoreReferences.GIT_TAGS)) {
            if (!listed.equals(now)) {
                findings.add(new Finding(Kind.GIT_TAG_RETARGETED, checkpoint.name(), name, null));
            }
        } else if (now == null || !reached.computeIfAbsent(listed.name() + ' ' + name + ' ' + now.name(),
                pair -> reachesQuietly(walk, now, listed))) {
            findings.add(new Finding(Kind.REFERENCE_UNREACHABLE, checkpoint.name(), name, null));
        }
        return true;
    }

    /** {@link #reaches} for the cache of the listed pairs; an I/O failure propagates unchecked. */
    private static boolean reachesQuietly(RevWalk walk, ObjectId tip, ObjectId listed) {
        try {
            return reaches(walk, tip, listed);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Whether the listed object is reachable from the tip of a reference. */
    private static boolean reaches(RevWalk walk, ObjectId tip, ObjectId listed) throws IOException {
        if (tip.equals(listed)) {
            return true;
        }
        try {
            walk.reset();
            return RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, listed),
                    RepositoryReader.parseCommit(walk, tip));
        } catch (MissingObjectException | IncorrectObjectTypeException _) {
            return false;
        }
    }

    /**
     * The commit a checkpoint tag or version reference points at, an annotated Git tag peeled. A tag that points at no commit or at a
     * missing object cannot be verified, so its exception ends the verification as {@link GitOutcome#FAILED} and never
     * as a clean report.
     */
    private static RevCommit commit(RevWalk walk, @Nullable ObjectId target) throws IOException {
        if (target == null) {
            throw new MissingObjectException(ObjectId.zeroId(), "tag target");
        }
        // JGit 8.0.0 RevWalk.parseCommit peels annotated tags and throws IncorrectObjectTypeException for a blob or
        // tree, MissingObjectException for an absent object; RepositoryReader adds CorruptObjectException for a
        // malformed commit
        return RepositoryReader.parseCommit(walk, target);
    }
}
