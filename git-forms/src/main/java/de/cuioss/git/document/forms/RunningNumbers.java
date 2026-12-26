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

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.RepositoryRegistry;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The keys and running numbers of new documents and entries (GDR-FORMS-9).
 * <p>
 * A new document of a per-document kind is stored under a ULID from the first draft on: {@link #newKey(Kind)} returns
 * its key, whose id names its working branch, its versions and its data directory. A new entry of a numbered kind starts
 * under a ULID too, the key of its draft and the name of its directory until then; it receives its readable running
 * number on its first save, inside the per-attempt step of that save, from the counter file
 * {@code <collection>/.counter} of the attempt's tip: the next counter formatted by {@link #number(Numbering, long)}
 * names the directory of the entry, to which the directory of the draft is moved, and the advanced counter is written
 * in the same commit. Two creators that read the same counter race on the collection branch; the compare-and-swap of
 * the store refuses the loser's push, and its re-applied attempt reads the winner's counter and takes the next number,
 * so no two entries receive the same number. {@link #isAssigned(Kind, DocumentKey)} tells a key that carries its running number
 * from the ULID key of a draft. {@link Ulid#next()} is the only source of an id.
 * <p>
 * When the alias of a numbered kind rolls over to a further repository (GDR-FORMS-24), the numbers continue there and
 * the earlier repository allocates none any more. {@link #close} writes the file {@code <collection>/.closed} with
 * the counter the earlier repository reached onto its collection branch: every attempt of a save that would allocate
 * a number there is refused once its tip holds that file, whichever instance makes it, and
 * {@link #earlier(Repository, Kind)} answers the counter of a closed repository only, so the later repository
 * continues after a counter that no longer moves. The entries the earlier repository holds keep their saves,
 * transitions and attached files.
 *
 * @since 0.1
 */
public final class RunningNumbers {

    private static final CuiLogger LOGGER = new CuiLogger(RunningNumbers.class);

    private static final CounterCodec COUNTER = new CounterCodec();

    /** The detail of an earlier repository whose running numbers are not closed. */
    static final String NOT_CLOSED = "counter: the earlier repository is not closed";

    /** The detail of a file {@value DocumentLayout#CLOSED_FILE} that holds no counter, or of a directory at its path. */
    static final String NO_CLOSING_RECORD = "counter: the closing record is no counter";

    /** The detail of an earlier repository whose counter differs from the one it was closed at. */
    static final String DIFFERS = "counter: differs from the counter the repository was closed at";

    /** The start of the subject of the commit that closes the running numbers of a collection. */
    private static final String CLOSE_SUBJECT = "Close the running numbers of ";

    private static final String NOT_NUMBERED = "kind: a per-document kind has no running numbers";

    /** The detail of a counter path of an earlier repository that holds a directory. */
    static final String NO_COUNTER_FILE = "counter: not a file";

    /** The detail of a collection branch of an earlier repository that is behind its fetched tip. */
    static final String BEHIND = "counter: the branch is behind its fetched tip";

    private RunningNumbers() {
    }

    /**
     * Creates the key of a new document of a per-document kind, or of the draft of a new entry of a numbered kind.
     *
     * @param kind the kind
     * @return the key in the collection of the kind, with a fresh ULID as its id
     * @throws NullPointerException     if {@code kind} is {@code null}
     * @throws IllegalArgumentException if the collection of the kind is no valid collection name of the store
     */
    public static DocumentKey newKey(Kind kind) {
        Objects.requireNonNull(kind, "kind");
        return new DocumentKey(collection(kind), Ulid.next());
    }

    /**
     * Formats a running number: the prefix of the numbering followed by the counter, zero-padded to its digits.
     *
     * @param numbering the numbering of the kind
     * @param counter   the counter, from 1
     * @return {@link FormsOutcome#OK} with the number, for example {@code R-042} for the prefix {@code R-}, 3 digits and
     *         the counter 42; the passed-on {@link StoreOutcome#MALFORMED} for a counter that needs more digits than the
     *         numbering has, its detail naming the limit
     * @throws NullPointerException     if {@code numbering} is {@code null}
     * @throws IllegalArgumentException if {@code counter} is less than 1
     */
    public static FormsResult<String> number(Numbering numbering, long counter) {
        Objects.requireNonNull(numbering, "numbering");
        if (counter < 1) {
            throw new IllegalArgumentException("counter: a running number starts at 1");
        }
        String digits = Long.toString(counter);
        if (digits.length() > numbering.digits()) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DocumentLayout.COUNTER_FILE + ": a counter of more than " + numbering.digits()
                            + " digits, the limit of the numbering"));
        }
        return FormsResult.ok(numbering.prefix() + "0".repeat(numbering.digits() - digits.length()) + digits);
    }

    /**
     * Tells whether the key of an entry carries its running number: its id is the prefix of the numbering followed by
     * exactly its digits. A key that does not, such as the ULID key of a draft from {@link #newKey(Kind)}, receives its
     * number on its first save.
     *
     * @param kind the numbered kind
     * @param key  the key of an entry of the kind
     * @return whether the id of the key is a running number of the kind
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered
     */
    public static boolean isAssigned(Kind kind, DocumentKey key) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(key, "key");
        Numbering numbering = kind.numbering();
        if (numbering == null) {
            throw new IllegalArgumentException(NOT_NUMBERED);
        }
        String id = key.id();
        if (id.length() != numbering.prefix().length() + numbering.digits() || !id.startsWith(numbering.prefix())) {
            return false;
        }
        return id.substring(numbering.prefix().length()).chars().allMatch(c -> c >= '0' && c <= '9');
    }

    /**
     * Closes the running numbers of a numbered kind in a repository whose alias rolls over to a further one
     * (GDR-FORMS-24): one save commit on the collection branch writes the file {@code <collection>/.closed} with the
     * counter of the tip it commits on, read again on every attempt. From that commit on, every attempt of a save
     * that would allocate a number in this repository is refused with the passed-on {@link StoreOutcome#REFUSED} and
     * nothing written, also by an instance that was not told of the rollover; the entries the repository holds keep
     * their saves, transitions and attached files. The application calls it once per numbered kind when the alias
     * rolls over, before the later repository allocates its first number. A repository that is closed is not written
     * again: the call answers the counter it was closed at.
     *
     * @param writer      the writer of the repository to close
     * @param kind        the numbered kind as that repository holds it, below the path of its entry of the registry
     *                    ({@link Kind#at(String)})
     * @param caller      the caller the closing commit is written for
     * @param attestation the attestation of the caller
     * @return {@link FormsOutcome#OK} with the counter the repository is closed at, 0 for one that allocated no
     *         number; the passed-on {@link StoreOutcome#MALFORMED} for a counter file that is no counter and for a
     *         closing record that is none, each naming the rule; the passed-on result of the draft or the save that
     *         did not write the commit, a conflict or an unreachable remote for example; the result of a read failure
     *         for a clone that cannot be read. Nothing is written unless the result is {@link FormsOutcome#OK}
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered
     */
    public static FormsResult<Long> close(StoreWriter writer, Kind kind, Caller caller, Attestation attestation) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(caller, "caller");
        Objects.requireNonNull(attestation, "attestation");
        Files files = Files.of(kind);
        var reader = new CloneReader(writer.repository());
        FormsResult<Long> counter;
        try {
            Optional<FormsResult<Long>> closed = closedAt(reader, files);
            if (closed.isPresent()) {
                return closed.get();
            }
            counter = counter(reader, files);
        } catch (CloneReader.ReadFailure e) {
            return TransitionGuards.readFailed(e).result();
        }
        @Nullable Long reached = counter.value();
        if (!counter.isOk() || reached == null) {
            return counter;
        }
        var step = new Closing(files, counter);
        SaveResult saved = save(writer, caller, attestation, files, step, reached);
        if (saved instanceof SaveResult.Saved || step.closedBefore) {
            return step.reached;
        }
        var notSaved = (SaveResult.NotSaved) saved;
        try {
            // a conflict with the closing commit of another call: the attempt fetched it
            return closedAt(reader, files).orElseGet(() -> step.reached.isOk()
                    ? new FormsResult<>(new FormsResult.PassedOn(notSaved.outcome()), null, notSaved.reason())
                    : step.reached);
        } catch (CloneReader.ReadFailure e) {
            return TransitionGuards.readFailed(e).result();
        }
    }

    /** Saves the closing record through a draft of its own, discarded unless the save wrote it. */
    private static SaveResult save(StoreWriter writer, Caller caller, Attestation attestation, Files files,
            Closing step, long reached) {
        DocumentKey key = newKey(files.kind());
        String message = CLOSE_SUBJECT + files.kind().collection();
        StoreResult<String> drafted = writer.newDraft(caller, key,
                List.of(new GitTreeEdit.Put(files.closed(), COUNTER.encode(reached))), message);
        if (!drafted.isOk()) {
            return new SaveResult.NotSaved(drafted.outcome(), Objects.requireNonNull(drafted.detail()));
        }
        SaveResult saved = writer.save(caller, attestation, key, Map.of(), message, step);
        if (!(saved instanceof SaveResult.Saved)) {
            StoreResult<Void> discarded = writer.discardDraft(caller, key);
            if (!discarded.isOk()) {
                LOGGER.warn(GitFormsLogMessages.WARN.CLOSING_DRAFT_KEPT,
                        TransitionOutcomes.name(new FormsResult.PassedOn(discarded.outcome())));
            }
        }
        return saved;
    }

    /**
     * Reads the counter of a numbered kind in an earlier repository of its alias (GDR-FORMS-24): the counter file at
     * the tip of the collection branch of that repository, once the repository is closed ({@link #close}). The first
     * number a later repository allocates continues after it
     * ({@link DocumentTransitions.Definition#continuing(Earlier)}), so no two entries of the alias receive one number
     * and no link names two entries. A repository that is not closed may still allocate, so its counter is no answer:
     * a clone that was not fetched since the earlier repository was closed refuses as an earlier repository that was
     * never closed does.
     *
     * @param clone the bare clone of the earlier repository, as its writer returns it
     * @param kind  the numbered kind as that repository holds it, below the path of its entry of the registry
     *              ({@link Kind#at(String)})
     * @return the reading of the counter: {@link FormsOutcome#OK} with the counter, 0 for a closed repository without
     *         a counter file; the passed-on {@link StoreOutcome#REFUSED} with the detail
     *         {@code counter: the earlier repository is not closed} while the tip of the collection branch of the
     *         clone holds no file {@code <collection>/.closed}; the passed-on {@link StoreOutcome#MALFORMED} for a
     *         counter file that is no counter and for a directory at its path, for a closing record that is no
     *         counter, for a counter that differs from the one the repository was closed at, and with the detail
     *         {@code counter: the branch is behind its fetched tip} while the collection branch of the clone differs
     *         from the tip its last fetch or push recorded, as a branch the store holds back does (GDR-STORE-26):
     *         its counter may be lower than the one the repository has reached, and a fetch does not resolve a hold; the
     *         result of a read failure for a clone that cannot be read
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered
     */
    public static Earlier earlier(Repository clone, Kind kind) {
        Objects.requireNonNull(clone, "clone");
        Files files = Files.of(kind);
        var reader = new CloneReader(clone);
        return () -> {
            try {
                Optional<String> fetched = reader.tip(StoreReferences.fetched(files.branch()));
                if (fetched.isPresent() && !fetched.equals(reader.tip(files.branch()))) {
                    // the store holds the branch back, or a fetch or save is between its two reference updates:
                    // the counter of the tip may be lower than the one the repository has reached
                    return malformed(BEHIND);
                }
                Optional<FormsResult<Long>> closed = closedAt(reader, files);
                if (closed.isEmpty()) {
                    return FormsResult.passOn(StoreResult.of(StoreOutcome.REFUSED, NOT_CLOSED));
                }
                FormsResult<Long> closedAt = closed.get();
                FormsResult<Long> counter = counter(reader, files);
                if (!closedAt.isOk() || !counter.isOk()) {
                    return closedAt.isOk() ? counter : closedAt;
                }
                return Objects.equals(closedAt.value(), counter.value()) ? counter : malformed(DIFFERS);
            } catch (CloneReader.ReadFailure e) {
                return TransitionGuards.readFailed(e).result();
            }
        };
    }

    /**
     * The counter of the tip of a collection branch.
     *
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    private static FormsResult<Long> counter(CloneReader reader, Files files) {
        Optional<byte[]> content = reader.read(files.branch(), files.counter());
        if (content.isEmpty()) {
            // a directory at the path reads as empty too, and is no repository without a counter
            return reader.isDirectory(files.branch(), files.counter()) ? malformed(NO_COUNTER_FILE)
                    : FormsResult.ok(0L);
        }
        return decoded(content.get());
    }

    /** The counter a counter file holds. */
    private static FormsResult<Long> decoded(byte[] content) {
        StoreResult<Long> decoded = COUNTER.decode(content);
        return decoded.isOk() ? FormsResult.ok(Objects.requireNonNull(decoded.value())) : FormsResult.passOn(decoded);
    }

    /**
     * The counter the tip of a collection branch is closed at; empty for a repository that is not closed.
     *
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    private static Optional<FormsResult<Long>> closedAt(CloneReader reader, Files files) {
        Optional<byte[]> content = reader.read(files.branch(), files.closed());
        if (content.isEmpty()) {
            return reader.isDirectory(files.branch(), files.closed()) ? Optional.of(malformed(NO_CLOSING_RECORD))
                    : Optional.empty();
        }
        return Optional.of(closing(content.get()));
    }

    /** The counter a closing record holds. */
    private static FormsResult<Long> closing(byte[] content) {
        return COUNTER.decode(content).isOk() ? decoded(content) : malformed(NO_CLOSING_RECORD);
    }

    private static <V> FormsResult<V> malformed(String detail) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, detail));
    }

    /**
     * The collection branch of a numbered kind with its counter file and its closing record.
     *
     * @param kind    the numbered kind
     * @param branch  the collection branch, the same for every key
     * @param counter the path of the counter file
     * @param closed  the path of the closing record
     */
    private record Files(Kind kind, String branch, String counter, String closed) {

        static Files of(Kind kind) {
            if (!Objects.requireNonNull(kind, "kind").isNumbered()) {
                throw new IllegalArgumentException(NOT_NUMBERED);
            }
            String directory = kind.documentCollection().directory() + '/';
            return new Files(kind, StoreReferences.target(newKey(kind)), directory + DocumentLayout.COUNTER_FILE,
                    directory + DocumentLayout.CLOSED_FILE);
        }
    }

    /**
     * The step of the save that closes a repository: on every attempt it reads the counter of the tip and writes it
     * as the closing record, or refuses when the tip is closed already.
     */
    private static final class Closing implements SaveStep {

        private final Files files;

        /** The counter the last attempt read, or what kept it from reading one. */
        private FormsResult<Long> reached;

        /** Whether the tip of the last attempt held a closing record. */
        private boolean closedBefore;

        Closing(Files files, FormsResult<Long> reached) {
            this.files = files;
            this.reached = reached;
        }

        @Override
        public Outcome apply(Attempt attempt) {
            Optional<byte[]> closed = attempt.tipContent(files.closed());
            closedBefore = closed.isPresent();
            if (closed.isPresent()) {
                // another call closed the repository since this one read the clone: nothing to write
                reached = closing(closed.get());
                return new Refusal();
            }
            reached = attempt.tipContent(files.counter()).map(RunningNumbers::decoded)
                    .orElseGet(() -> FormsResult.ok(0L));
            @Nullable Long counter = reached.value();
            if (!reached.isOk() || counter == null) {
                return new Refusal(StoreOutcome.MALFORMED);
            }
            return new Edits(List.of(new GitTreeEdit.Put(files.closed(), COUNTER.encode(counter))));
        }
    }

    /**
     * Which repository of an alias takes its new entries (GDR-FORMS-24): the registry, the entry of the repository a
     * definition is used in, and the clock the day is read from.
     *
     * @param registry the registry that holds the entries of the alias
     * @param entry    the entry of the repository
     * @param clock    the clock
     */
    record Rollover(RepositoryRegistry registry, StoreRepository entry, Clock clock) {

        /** Whether the repository is the one the alias writes its new documents to now. */
        boolean takesNewEntries() {
            return registry.current(entry.alias(), clock.instant()).filter(entry::equals).isPresent();
        }

        /** Whether the alias has a repository before this one. */
        boolean hasEarlier() {
            return registry.repositories(entry.alias()).indexOf(entry) > 0;
        }
    }

    /**
     * The highest of the counters several earlier repositories of an alias reached (GDR-FORMS-24): the reading for an
     * alias that rolled over more than once, whose latest earlier repository may hold no entry of the kind.
     *
     * @param counters the readings of the earlier repositories, in any order
     * @return a reading that answers the highest counter, 0 for no reading, and the first result that is no valid
     *         counter as it is
     * @throws NullPointerException if the list or an element is {@code null}
     */
    public static Earlier highest(List<Earlier> counters) {
        List<Earlier> readings = List.copyOf(counters);
        return () -> {
            long highest = 0;
            for (Earlier reading : readings) {
                FormsResult<Long> reached = reading.counter();
                @Nullable Long counter = reached.value();
                if (!reached.isOk() || counter == null || counter < 0) {
                    return reached;
                }
                highest = Math.max(highest, counter);
            }
            return FormsResult.ok(highest);
        };
    }

    /**
     * The counter an earlier repository of an alias reached, read when a later repository allocates its first number
     * (GDR-FORMS-24). {@link #earlier(Repository, Kind)} reads it from a clone, and only from a repository that is
     * closed ({@link #close}); an application may supply another source, and then answers itself for a counter that
     * no longer moves.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Earlier {

        /**
         * Reads the counter.
         *
         * @return {@link FormsOutcome#OK} with the counter, not negative, 0 when the earlier repository allocated no
         *         number; any other result refuses the save that asked, with its outcome and detail. An
         *         implementation is called inside the per-attempt step of a save, so it must not call the writer of
         *         that save; an exception it throws leaves the save
         */
        FormsResult<Long> counter();
    }

    /** The collection of a kind, as the store names it. */
    private static DocumentCollection collection(Kind kind) {
        return kind.documentCollection();
    }
}
