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

import java.nio.charset.StandardCharsets;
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
 * the counter the alias reached there onto its collection branch: every attempt of a save that would allocate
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

    /**
     * The content of a counter file ({@link CounterCodec#encode}).
     *
     * @param counter the counter
     * @return the content of the file
     */
    static byte[] counterFile(long counter) {
        return COUNTER.encode(counter);
    }

    /** The detail of an earlier repository whose running numbers are not closed. */
    static final String NOT_CLOSED = "counter: the earlier repository is not closed";

    /** The detail of a file {@value DocumentLayout#CLOSED_FILE} that holds no counter, or of a directory at its path. */
    static final String NO_CLOSING_RECORD = "counter: the closing record is no counter";

    /** The detail of an earlier repository whose counter differs from the one it was closed at. */
    static final String DIFFERS = "counter: differs from the counter the repository was closed at";

    /** The detail of a closing of the repository that takes the new entries of its alias. */
    static final String STILL_CURRENT = "counter: the repository takes the new entries of its alias";

    /** The end of the detail of a save whose reading of the earlier counter answers no counter. */
    static final String UNREADABLE_EARLIER = ": the counter of the earlier repository of the alias cannot be read";

    /** The end of the detail of a closing that cannot know the counter its alias reached. */
    static final String UNKNOWN_COUNTER = ": missing file, and the definition has neither the registry nor an "
            + "earlier counter";

    /** The end of the detail of a counter whose next number an entry of the collection already has. */
    static final String BEHIND_ENTRIES = ": behind the entries of the collection";

    /** The message of a kind closed with a writer whose alias lies at another path. */
    private static final String OTHER_PATH = "definition: the kind lies at another path than the writer";

    /** The message of a definition used with the writer of another entry than the one it is used within. */
    private static final String OTHER_WRITER = "definition: used within another entry than the one of the writer";

    /** The start of the subject of the commit that closes the running numbers of a collection. */
    private static final String CLOSE_SUBJECT = "Close the running numbers of ";

    /**
     * What the draft of a closing holds at the path of the closing record until the step of its save writes the
     * counter of the tip: no counter, so a record that held it would close the repository and answer no number.
     */
    private static final byte[] NOT_WRITTEN = "not written\n".getBytes(StandardCharsets.UTF_8);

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
        return isNumber(numbering, key.id());
    }

    /**
     * Tells whether a text is a running number of a numbering: its prefix followed by exactly its digits.
     *
     * @param numbering the numbering
     * @param id        the text, the id of a key or the name of a directory
     * @return whether the text is a running number
     */
    static boolean isNumber(Numbering numbering, String id) {
        if (id.length() != numbering.prefix().length() + numbering.digits() || !id.startsWith(numbering.prefix())) {
            return false;
        }
        return id.substring(numbering.prefix().length()).chars().allMatch(c -> c >= '0' && c <= '9');
    }

    /**
     * Closes the running numbers of a numbered kind in a repository whose alias rolls over to a further one
     * (GDR-FORMS-24): one save commit on the collection branch writes the file {@code <collection>/.closed} with the
     * counter the alias reached in this repository, read on every attempt from the tip the attempt commits on. That
     * is the counter file of the tip; for a repository that allocated no number, the counter of the earlier
     * repository its definition continues ({@link DocumentDefinition#continuing(Earlier)}); and 0 for one
     * whose definition was given the registry and that the registry names as the first repository of its alias. A
     * definition with none of the three does not tell which counter the alias reached, and the repository is not
     * closed. So the closing record of the latest closed repository answers for every repository before it. From that
     * commit on, a transition that would allocate a number in this repository is refused with the passed-on
     * {@link StoreOutcome#REFUSED}: before its draft is written by an instance whose clone holds the commit, and on the
     * attempt of its save by one whose clone does not yet, also by an instance that was not told of the rollover; the
     * entries the repository holds keep their saves, transitions and attached files. The application calls it once
     * per numbered kind when the alias rolls over, before the later repository allocates its first number. A
     * repository that is closed stays closed and is not written again: the call answers the counter it was closed at.
     * <p>
     * The commit is written through a draft of its own, which is discarded when the save did not write it; a discard
     * that fails is logged ({@code GIT_FORMS-101}). An exception of the save propagates unchanged, as from
     * {@link StoreWriter#save}: one of the person directory or the signing key source before the push leaves the
     * draft to the draft expiry and the repository open, one of an index contributor or a listener after the push
     * leaves the repository closed, and the next call answers the closing record.
     *
     * @param writer      the writer of the repository to close
     * @param definition  the definition of the numbered kind as that repository holds it, below the path of its
     *                    entry of the registry ({@link Kind#at(String)}), wired as for its transitions: with the
     *                    counter it continues, and with the registry
     *                    ({@link DocumentDefinition#within(RepositoryRegistry, StoreRepository)}) where
     *                    the library is to refuse a closing of the repository that takes the new entries. A
     *                    repository without a counter file needs the registry when it is the first one of its alias
     *                    and the counter it continues when it is a later one
     * @param caller      the caller the closing commit is written for
     * @param attestation the attestation of the caller
     * @return {@link FormsOutcome#OK} with the counter the repository is closed at; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail {@code counter: the repository takes the new entries of
     *         its alias} for a definition given the registry whose repository is the one
     *         {@link RepositoryRegistry#current} answers, asked before the save and on every attempt of it; the
     *         passed-on {@link StoreOutcome#MALFORMED} for a counter file that is no counter or a directory at its
     *         path, for a closing record that is none or a directory at its path, and, with the
     *         detail {@code <counter path>: the alias has an earlier repository and the definition continues no
     *         counter}, for a repository without a counter whose definition was given the registry, has an earlier
     *         repository and continues none, and with the detail {@code <counter path>: missing file, and the
     *         definition has neither the registry nor an earlier counter} for one whose definition was given
     *         neither, and with the detail {@code <counter path>: behind the entries of the collection} for a counter
     *         whose next number an entry of the repository has; the outcome of a reading of the earlier counter that
     *         answers none, with the detail {@code <counter path>: the counter of the earlier repository of the alias
     *         cannot be read}; the passed-on result of the draft or the save that did not write the commit, an unknown
     *         caller or an unreachable remote for example; the result of a read failure for a clone that cannot be
     *         read.
     *         No commit is written unless the result is {@link FormsOutcome#OK}, with one exception: a push the
     *         remote accepted and did not acknowledge ends as the passed-on result of the save, and the next call
     *         answers the closing record
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered, if the definition is used within another
     *                                  entry of the registry than the one the writer was opened for, or if the kind
     *                                  lies at another path ({@link Kind#path()}) than the entry of the writer
     *                                  ({@link StoreWriter#entry()})
     */
    public static FormsResult<Long> close(StoreWriter writer, DocumentDefinition definition, Caller caller,
            Attestation attestation) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(caller, "caller");
        Objects.requireNonNull(attestation, "attestation");
        Files files = Files.of(Objects.requireNonNull(definition, "definition").kind());
        @Nullable Rollover rollover = definition.rollover();
        if (rollover != null) {
            rollover.requireWriter(writer);
        }
        if (!files.kind().path().equals(writer.entry().path())) {
            // the record would lie where no transition of this repository looks for it
            throw new IllegalArgumentException(OTHER_PATH);
        }
        try {
            Optional<FormsResult<Long>> closed = closedAt(new CloneReader(writer.repository()), files);
            if (closed.isPresent()) {
                return closed.get();
            }
        } catch (CloneReader.ReadFailure e) {
            return TransitionGuards.readFailed(e).result();
        }
        if (rollover != null && rollover.takesNewEntries()) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.REFUSED, STILL_CURRENT));
        }
        var step = new Closing(files, definition.earlier(), rollover);
        return switch (save(writer, caller, attestation, files, step)) {
            case SaveResult.Saved _ -> step.reached;
            // a directory at the path of the record: the draft's file and the tip's directory overlap
            case SaveResult.Conflicting _ -> malformed(NO_CLOSING_RECORD);
            case SaveResult.NotSaved(var outcome, var reason) -> step.refused ? step.reached
                    : new FormsResult<>(new FormsResult.PassedOn(outcome), null, reason);
        };
    }

    /** Saves the closing record through a draft of its own, discarded unless the save wrote it. */
    private static SaveResult save(StoreWriter writer, Caller caller, Attestation attestation, Files files,
            Closing step) {
        DocumentKey key = newKey(files.kind());
        String message = CLOSE_SUBJECT + files.kind().collection();
        StoreResult<String> drafted = writer.newDraft(caller, key,
                List.of(new GitTreeEdit.Put(files.closed(), NOT_WRITTEN)), message);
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
     * The counter an alias reached at the tip of an attempt (GDR-FORMS-24), which the next number of the repository
     * continues after and its closing records: the counter file of the tip; without one, the counter of the earlier
     * repository the definition continues; and 0 for a repository with neither, which a closing asks for only with
     * the registry ({@link Closing#known}). A repository whose definition was given the registry, has an earlier
     * repository and continues no counter answers none, so it neither starts at 1 nor is closed at 0.
     *
     * @param tip         the tip of the collection branch
     * @param counterPath the path of the counter file
     * @param earlier     the reading of the earlier counter the definition continues, or {@code null}
     * @param rollover    the registry and the entry the definition is used within, or {@code null}
     * @return the counter; the passed-on result of a counter file that is no counter; the passed-on
     *         {@link StoreOutcome#MALFORMED} for a directory at the path of the counter file, which is no repository
     *         without a counter; the passed-on
     *         {@link StoreOutcome#MALFORMED} naming the counter path and the rule for a definition that continues no
     *         counter of the earlier repository it has; the outcome of a reading that answers no counter, the
     *         passed-on {@link StoreOutcome#MALFORMED} for a success without a valid one, naming the counter path
     */
    static FormsResult<Long> reached(Tip tip, String counterPath, @Nullable Earlier earlier,
            @Nullable Rollover rollover) {
        Optional<byte[]> own = tip.content(counterPath);
        if (own.isPresent()) {
            return decoded(own.get());
        }
        if (tip.isDirectory(counterPath)) {
            return malformed(NO_COUNTER_FILE);
        }
        if (earlier == null) {
            return rollover != null && rollover.hasEarlier() ? malformed(counterPath + TransitionStep.NO_EARLIER)
                    : FormsResult.ok(0L);
        }
        FormsResult<Long> reading = earlier.counter();
        @Nullable Long counter = reading.value();
        if (reading.isOk() && counter != null && counter >= 0) {
            return FormsResult.ok(counter);
        }
        return new FormsResult<>(reading.isOk() ? new FormsResult.PassedOn(StoreOutcome.MALFORMED)
                : reading.outcome(), null, counterPath + UNREADABLE_EARLIER);
    }

    /**
     * Tells whether a repository has no counter of its own: its tip holds neither a file nor a directory at the path
     * of the counter file.
     *
     * @param tip         the tip of the collection branch
     * @param counterPath the path of the counter file
     * @return whether the counter comes from elsewhere
     */
    static boolean isWithoutCounter(Tip tip, String counterPath) {
        return tip.content(counterPath).isEmpty() && !tip.isDirectory(counterPath);
    }

    /**
     * Reads the counter of a numbered kind in an earlier repository of its alias (GDR-FORMS-24): the counter file at
     * the tip of the collection branch of that repository, once the repository is closed ({@link #close}). The first
     * number a later repository allocates continues after it
     * ({@link DocumentDefinition#continuing(Earlier)}), so no two entries of the alias receive one number
     * and no link names two entries. A repository that is not closed may still allocate, so its counter is no answer:
     * a clone that was not fetched since the earlier repository was closed refuses as an earlier repository that was
     * never closed does.
     *
     * @param clone the bare clone of the earlier repository, as its writer returns it
     * @param kind  the numbered kind as that repository holds it, below the path of its entry of the registry
     *              ({@link Kind#at(String)})
     * @return the reading of the counter: {@link FormsOutcome#OK} with the counter, for a closed repository without
     *         a counter file the one of its closing record, which is the counter of the repositories before it; the
     *         passed-on {@link StoreOutcome#REFUSED} with the detail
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
                return reading(reader, files);
            } catch (CloneReader.ReadFailure e) {
                return TransitionGuards.readFailed(e).result();
            }
        };
    }

    /**
     * The counter a closed repository answers: the one of its closing record, which its counter file equals when it
     * has one.
     *
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    private static FormsResult<Long> reading(CloneReader reader, Files files) {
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
        Optional<FormsResult<Long>> own = tipCounter(reader, files);
        if (!closedAt.isOk() || own.isEmpty()) {
            // a repository that allocated none is closed at the counter it continued
            return closedAt;
        }
        FormsResult<Long> counter = own.get();
        if (!counter.isOk()) {
            return counter;
        }
        return Objects.equals(closedAt.value(), counter.value()) ? counter : malformed(DIFFERS);
    }

    /**
     * The counter of the tip of a collection branch; empty for a tip without a counter file.
     *
     * @throws CloneReader.ReadFailure for an I/O failure while reading the clone
     */
    private static Optional<FormsResult<Long>> tipCounter(CloneReader reader, Files files) {
        Optional<byte[]> content = reader.read(files.branch(), files.counter());
        if (content.isEmpty()) {
            // a directory at the path reads as empty too, and is no repository without a counter
            return reader.isDirectory(files.branch(), files.counter()) ? Optional.of(malformed(NO_COUNTER_FILE))
                    : Optional.empty();
        }
        return Optional.of(decoded(content.get()));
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
        FormsResult<Long> counter = decoded(content);
        return counter.isOk() ? counter : malformed(NO_CLOSING_RECORD);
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
     * The step of the save that closes a repository: on every attempt it reads the counter the alias reached at the
     * tip and writes it as the closing record, or refuses when the tip is closed already or answers no counter.
     */
    private static final class Closing implements SaveStep {

        private final Files files;
        private final @Nullable Earlier earlier;
        private final @Nullable Rollover rollover;

        /**
         * What the last attempt answers: the counter it writes, the record of a tip that is closed already, or what
         * kept it from a counter. Before the first attempt, what a record without the step's counter would be.
         */
        private FormsResult<Long> reached = malformed(NO_CLOSING_RECORD);

        /** Whether the last attempt refused, so that {@link #reached} and not the save says how the call ends. */
        private boolean refused;

        Closing(Files files, @Nullable Earlier earlier, @Nullable Rollover rollover) {
            this.files = files;
            this.earlier = earlier;
            this.rollover = rollover;
        }

        @Override
        public Outcome apply(Attempt attempt) {
            if (rollover != null && rollover.takesNewEntries()) {
                // the day of the rollover was reached since the call asked: nothing closes the current repository
                reached = FormsResult.passOn(StoreResult.of(StoreOutcome.REFUSED, STILL_CURRENT));
                refused = true;
                return new Refusal();
            }
            Tip tip = Tip.of(attempt);
            Optional<byte[]> closed = tip.content(files.closed());
            // another call closed the repository since this one read the clone: nothing to write
            reached = closed.map(RunningNumbers::closing)
                    .orElseGet(() -> known(tip));
            @Nullable Long counter = closed.isPresent() || !reached.isOk() ? null : reached.value();
            refused = counter == null;
            if (counter == null) {
                return new Refusal();
            }
            return new Edits(List.of(new GitTreeEdit.Put(files.closed(), COUNTER.encode(counter))));
        }

        /**
         * The counter the alias reached at a tip, or the refusal of a closing that cannot know it: without a counter
         * file, a definition with neither the registry nor an earlier counter does not say whether an earlier
         * repository gave numbers, and a closing record of 0 would let the next repository give them again.
         */
        private FormsResult<Long> known(Tip tip) {
            if (rollover == null && earlier == null && isWithoutCounter(tip, files.counter())) {
                return malformed(files.counter() + UNKNOWN_COUNTER);
            }
            FormsResult<Long> known = RunningNumbers.reached(tip, files.counter(), earlier, rollover);
            @Nullable Long counter = known.value();
            return known.isOk() && counter != null && counter < Long.MAX_VALUE && isGiven(tip, counter + 1)
                    ? malformed(files.counter() + BEHIND_ENTRIES) : known;
        }

        /** Whether an entry of the tip has a number, as one written without the counter has. */
        private boolean isGiven(Tip tip, long counter) {
            Numbering numbering = Objects.requireNonNull(files.kind().numbering(), NOT_NUMBERED);
            @Nullable String number = RunningNumbers.number(numbering, counter).value();
            return number != null && tip.isDirectory(files.kind().documentCollection().directory() + "/" + number);
        }
    }

    /**
     * The tip of a collection branch as an allocation and a closing read it (GDR-FORMS-24): the tip of an attempt of
     * a save, or the tip of the branch in the clone, which a transition reads before it writes its draft.
     */
    interface Tip {

        /**
         * The content of a file of the tip.
         *
         * @param path the repository-relative path
         * @return the content, or empty when the tip is absent or holds no file at the path
         */
        Optional<byte[]> content(String path);

        /**
         * Tells whether the tip holds a directory at a path that holds no file.
         *
         * @param path the repository-relative path, one {@link #content} answers nothing for
         * @return whether the tip holds a file below the path
         */
        boolean isDirectory(String path);

        /**
         * The tip an attempt of a save commits on.
         *
         * @param attempt the attempt
         * @return its tip
         */
        static Tip of(SaveStep.Attempt attempt) {
            return new Tip() {

                @Override
                public Optional<byte[]> content(String path) {
                    return attempt.tipContent(path);
                }

                @Override
                public boolean isDirectory(String path) {
                    return !attempt.tipBlobIds(path).isEmpty();
                }
            };
        }

        /**
         * The tip of a branch of the clone as it is. Its reads throw {@link CloneReader.ReadFailure} for an I/O
         * failure while reading the clone.
         *
         * @param reader the reader of the clone
         * @param branch the full name of the branch
         * @return its tip
         */
        static Tip of(CloneReader reader, String branch) {
            return new Tip() {

                @Override
                public Optional<byte[]> content(String path) {
                    return reader.read(branch, path);
                }

                @Override
                public boolean isDirectory(String path) {
                    return reader.isDirectory(branch, path);
                }
            };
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
            return !registry.repositories(entry.alias()).getFirst().equals(entry);
        }

        /**
         * Checks that a writer writes to the repository of the entry.
         *
         * @param writer the writer the definition is used with
         * @throws IllegalArgumentException if the writer was opened for another entry of the registry, also for
         *                                  another repository of the alias at the same path
         */
        void requireWriter(StoreWriter writer) {
            if (!entry.equals(writer.entry())) {
                throw new IllegalArgumentException(OTHER_WRITER);
            }
        }
    }

    /**
     * The highest of the counters several earlier repositories of an alias reached (GDR-FORMS-24): the reading for an
     * alias that rolled over more than once and whose latest closed repository does not answer for those before it,
     * as with a closing record below the counter of an earlier one or with an {@link Earlier} of the application that
     * reads its own repository only.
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
     * or is closed without one (GDR-FORMS-24). {@link #earlier(Repository, Kind)} reads it from a clone, and only
     * from a repository that is closed ({@link #close}); an application may supply another source, and then answers
     * itself for a counter that no longer moves.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Earlier {

        /**
         * Reads the counter.
         *
         * @return {@link FormsOutcome#OK} with the counter, not negative, 0 when the alias allocated no number
         *         before the later repository; any other result refuses the transition or the closing that asked,
         *         with its outcome and a detail that names the counter path and the rule, never the detail of this
         *         result. An implementation is called before the draft of a transition is written and inside the
         *         per-attempt step of a save, of a transition or of a closing, so it must not call the writer of that
         *         save. An {@link java.io.UncheckedIOException} it throws counts as the passed-on
         *         {@link de.cuioss.git.document.core.GitOutcome#FAILED}; every other exception leaves the call. Before
         *         the draft of a transition is written, a result or such an exception that refuses it is decided once
         *         more after a fetch: the transition goes on when the repository then has a counter of its own, and
         *         ends as the fetch when that fails
         */
        FormsResult<Long> counter();
    }

    /** The collection of a kind, as the store names it. */
    private static DocumentCollection collection(Kind kind) {
        return kind.documentCollection();
    }
}
