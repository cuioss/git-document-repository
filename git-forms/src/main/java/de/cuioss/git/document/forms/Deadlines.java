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

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAmount;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.forms.CloneReader.ReadFailure;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The deadlines of one kind of document (GDR-FORMS-6): the status of every deadline of a document that has a due
 * instant, {@link Status#OPEN},
 * {@link Status#MET} or {@link Status#MISSED}, computed from the in-memory index of {@code git-store} and never stored.
 * <p>
 * The application registers {@link DocumentIndex#contributor} for the collection of the kind when it opens its
 * {@link StoreIndex}; the library index entry it builds ({@link DocumentEntry}) holds of the deadlines the state, the
 * values of the fields the {@code field} rules of the workflow name, under those names, the positions of the deadlines
 * whose {@code when} does not hold for the document joined with its parts and the positions of the deadlines whose
 * {@code met-by} field is set. {@link #statuses(StoreIndex, Repository, Instant)}
 * then reads, per document, the current state from the indexed target branch of its key, else from {@code main}, as
 * {@link DocumentTransitions} does, and evaluates the deadlines of that state ({@link StageSet#deadlines(String)}),
 * without those whose condition does not hold and those whose rule gives no due instant, by the rules of
 * {@link Deadline}: a deadline whose {@code met-by}
 * field is set is {@link Status#MET}, every other one {@link Status#MISSED} when its due instant is at or before the
 * instant asked about and {@link Status#OPEN} before it. The document search lists the missed ones
 * ({@link DocumentQuery#withDueAtOrBefore}, GDR-FORMS-11). The instant a document entered its
 * current state is the commit time of the oldest commit of the trailing run of commits that changed its directory
 * and whose status ({@link DocumentStatus}) names that state, a version that cannot be decoded passed over, read with
 * {@link RepositoryReader#history(Repository, String, String, int)} of {@code git-core} from the indexed commit of the
 * source; a save of content
 * alone leaves the status as it is, so it does not date the state anew, and a state left and entered again starts a
 * new run. A document without a status, which no call of {@link DocumentTransitions} leaves behind, is in the initial
 * state since the first commit of its file. It
 * is computed on every call and read only for a state with a
 * {@code within} or {@code review-interval} rule; the walk ends
 * at the first commit whose status names another state, or that holds no file of the document, and reads the history in
 * pages of
 * {@value #FIRST_PAGE} commits that double while the run goes on.
 * <p>
 * Nothing is stored and nothing is written: no file, reference or object. {@code statuses} answers from an index
 * known to be current only, by the rule of the document search: a stale or closed index ends the call as the
 * passed-on {@code UNAVAILABLE}. A document whose current file cannot be
 * decoded, or whose history cannot be read, ends the call with the passed-on outcome, never with an exception; a detail names the
 * key and the problem, never a data value or a pseudonym (GDR-NFR-3). An instance holds no state of its own beyond the
 * definition and may serve every thread; {@code statuses} reads the clone and the index only.
 *
 * @since 0.1
 */
public final class Deadlines {

    /** The commits of the first page of a history walk; each further page doubles it. */
    static final int FIRST_PAGE = 16;

    private final DocumentDefinition definition;
    private final DocumentCollection collection;
    private final DocumentLayout layout;
    private final YamlDocumentCodec codec;
    private final RepositoryReader reader = new RepositoryReader();

    /**
     * Creates the deadlines of a kind.
     *
     * @param definition the kind, its schema and its workflow
     * @throws NullPointerException     if {@code definition} is {@code null}
     * @throws IllegalArgumentException if the collection or the layout of the kind cannot be created
     */
    public Deadlines(DocumentDefinition definition) {
        this.definition = Objects.requireNonNull(definition, "definition");
        Kind kind = definition.kind();
        this.collection = DocumentEntries.collection(kind);
        this.layout = new DocumentLayout(kind, definition.schema());
        this.codec = new YamlDocumentCodec(definition.schema());
    }

    /**
     * Lists the status of every deadline of every document or entry of the kind in its current state at an instant
     * (GDR-FORMS-6): {@link Status#MET} for a deadline whose {@code met-by} field is set, else
     * {@link Status#MISSED} for one due at or before the instant and {@link Status#OPEN} for one due after it. A
     * deadline whose condition does not hold, and one without a due instant, such as a {@code field} rule whose field
     * the document does not hold as a date, is not listed, also when its {@code met-by} field is set. Nothing is
     * stored: the status is computed on every call.
     *
     * @param index the index of the repository of the kind, opened with {@link DocumentIndex#contributor} for its
     *              collection
     * @param clone the bare clone of the writer the index reads, only read, for the history of a document file
     * @param at    the instant
     * @return {@link FormsOutcome#OK} with every deadline that has a due instant, sorted by due instant and then by
     *         key; the passed-on {@link StoreOutcome#UNAVAILABLE} for an index that is not known to be current, by the
     *         rule and in the order of the document search ({@link DocumentIndex#find}): one that is stale, a closed
     *         one included, or that a refresh changed while the listing asked, asked before a document is read; the
     *         passed-on {@link StoreOutcome#MALFORMED} for a document whose file cannot be read, or the Git
     *         outcome of a history that cannot be read passed on; the detail names the key and the problem, never a
     *         value. The first such failure ends the whole listing: one unreadable document yields no partial list,
     *         so a caller never takes an incomplete listing for a complete one
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the index was opened without the collection of the kind, whose documents it
     *                                  would not list; the message names the rule only
     */
    public FormsResult<List<Tracked>> statuses(StoreIndex<DocumentEntry> index, Repository clone, Instant at) {
        Objects.requireNonNull(index, "index");
        Objects.requireNonNull(clone, "clone");
        Objects.requireNonNull(at, "at");
        DocumentIndex.requireIndexed(index, List.of(collection));
        CloneReader files = new CloneReader(clone);
        List<Tracked> tracked = new ArrayList<>();
        // the rule and the order of the search: an index that is not known to be current answers nothing
        Optional<StoreIndex.View<DocumentEntry>> published = DocumentIndex.current(index::view, index::isStale,
                List.of(collection));
        if (published.isEmpty()) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE, DocumentIndex.STALE));
        }
        for (Map.Entry<DocumentKey, DocumentIndex.Indexed> current : DocumentIndex.current(published.get(),
                collection).entrySet()) {
            FormsResult<List<Tracked>> found = tracked(clone, files, current.getKey(), current.getValue(), at);
            if (!found.isOk()) {
                return found;
            }
            tracked.addAll(Objects.requireNonNull(found.value()));
        }
        tracked.sort(Comparator.comparing(Tracked::due).thenComparing(found -> found.key().id()));
        return FormsResult.ok(List.copyOf(tracked));
    }

    /**
     * The deadlines of one document that have a due instant, each with its status; shared with the document search
     * ({@link DocumentIndex}).
     */
    FormsResult<List<Tracked>> tracked(Repository clone, CloneReader files, DocumentKey key,
            DocumentIndex.Indexed indexed, Instant at) {
        DocumentEntry entry = indexed.entry();
        String state = entry.state();
        if (state == null) {
            return malformed(key, "the file cannot be read");
        }
        List<Deadline> declared = definition.stages().deadlines();
        List<Applicable> deadlines = new ArrayList<>();
        for (int position = 0; position < declared.size(); position++) {
            Deadline deadline = declared.get(position);
            if (deadline.state().equals(state) && !entry.notHolding().contains(position)) {
                deadlines.add(new Applicable(deadline, entry.met().contains(position)));
            }
        }
        if (deadlines.isEmpty()) {
            return FormsResult.ok(List.of());
        }
        @Nullable Instant entered = null;
        if (deadlines.stream().anyMatch(found -> fromEntering(found.deadline().rule()))) {
            FormsResult<Optional<Instant>> read = entered(clone, files, key, indexed.commitId(), state);
            if (!read.isOk()) {
                return new FormsResult<>(read.outcome(), null, read.detail());
            }
            entered = Objects.requireNonNull(read.value()).orElse(null);
        }
        List<Tracked> tracked = new ArrayList<>();
        for (Applicable found : deadlines) {
            Deadline deadline = found.deadline();
            dueInstant(deadline.rule(), entered, entry.deadlineFields(), at).ifPresent(instant -> tracked
                    .add(new Tracked(key, state, deadline, instant, status(found.met(), instant, at))));
        }
        return FormsResult.ok(tracked);
    }

    /** Whether a rule is due from the instant the state was entered, which is then read from the history. */
    private static boolean fromEntering(Deadline.Rule rule) {
        return rule instanceof Deadline.Within || rule instanceof Deadline.ReviewInterval;
    }

    /** The status of a deadline with a due instant: met, else missed from its due instant on, else open. */
    private static Status status(boolean met, Instant due, Instant at) {
        if (met) {
            return Status.MET;
        }
        return due.isAfter(at) ? Status.OPEN : Status.MISSED;
    }

    /**
     * The instant a document entered its current state: the commit time of the oldest commit of the trailing run of
     * commits that changed its directory and whose status ({@link DocumentStatus}) names the state, so a save of
     * content alone, which leaves the status as it is, does not date it anew. The run ends at a commit without the
     * file of the document, also when the status file outlived it, or whose status names another state. A version whose file of the document cannot be decoded or
     * records another kind, or whose status cannot be decoded, says nothing about the state, so it neither ends the
     * run nor dates it; one Git cannot read ends the call with the passed-on failure.
     */
    private FormsResult<Optional<Instant>> entered(Repository clone, CloneReader files, DocumentKey key,
            String commitId, String state) {
        String path = documentPath(key);
        String directory = path.substring(0, path.length() - DocumentLayout.DOCUMENT_FILE.length() - 1);
        int limit = FIRST_PAGE;
        while (true) {
            GitResult<List<GitCommitInfo>> history = reader.history(clone, commitId, directory, limit);
            if (!history.isOk()) {
                return FormsResult.passOn(StoreResult.passOn(history));
            }
            List<GitCommitInfo> commits = Objects.requireNonNull(history.value());
            Run run;
            try {
                run = run(files, commits, path, state);
            } catch (ReadFailure e) {
                return FormsResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.FAILED,
                        "deadlines: " + key.id() + ": " + e.getCause().getClass().getSimpleName())));
            }
            if (run.ended() || commits.size() < limit || limit > Integer.MAX_VALUE / 2) {
                return FormsResult.ok(Optional.ofNullable(run.entered()));
            }
            limit *= 2;
        }
    }

    /**
     * The trailing run of commits that hold the state, as far as the commits tell.
     *
     * @param commits the commits that changed the directory of the document, the newest first
     * @throws ReadFailure for a file of a commit that Git cannot read
     */
    private Run run(CloneReader files, List<GitCommitInfo> commits, String path, String state) {
        @Nullable Instant entered = null;
        for (GitCommitInfo changed : commits) {
            Version version = version(files, changed.id(), path, state);
            if (version == Version.ELSEWHERE) {
                return new Run(entered, true);
            }
            if (version == Version.IN_STATE) {
                entered = changed.committedAt();
            }
        }
        return new Run(entered, false);
    }

    /**
     * A run of commits that hold a state.
     *
     * @param entered the commit time of the oldest of them, {@code null} for none
     * @param ended   whether a commit before them holds another state or no file
     */
    private record Run(@Nullable Instant entered, boolean ended) {
    }

    /** What one version of the file of a document says about the state the document is in now. */
    private enum Version {

        /** The file holds the state. */
        IN_STATE,

        /** The commit has no file, or its file holds another state. */
        ELSEWHERE,

        /** The file or its status cannot be read as one of the kind ({@link DocumentStatus#state}), so it says nothing. */
        UNREADABLE
    }

    private Version version(CloneReader files, String commitId, String path, String state) {
        if (files.readAt(commitId, path).isEmpty()) {
            return Version.ELSEWHERE;
        }
        FormsResult<String> read = DocumentStatus.state(codec, file -> files.readAt(commitId, file), path,
                definition.kind().id(), definition.units());
        if (!read.isOk()) {
            return Version.UNREADABLE;
        }
        return state.equals(read.value()) ? Version.IN_STATE : Version.ELSEWHERE;
    }

    /**
     * The due instant of a rule, or empty when it has none: a missing entering instant for {@code within} and
     * {@code review-interval}, a {@code field} without a readable date, a {@code within} whose due instant lies beyond
     * the range of {@link Instant}, or a {@code review-interval} whose first occurrence does. For a
     * {@code review-interval} whose first occurrence exists, an occurrence beyond that range counts as after
     * {@code at}, so the latest occurrence at or before {@code at} is returned and a due deadline is never dropped,
     * however close {@code at} lies to the end of that range.
     */
    static Optional<Instant> dueInstant(Deadline.Rule rule, @Nullable Instant entered, Map<String, String> fields,
            Instant at) {
        try {
            return switch (rule) {
                case Deadline.Within(var amount) -> entered == null ? Optional.empty()
                        : Optional.of(plus(entered, amount, 1));
                case Deadline.ReviewInterval(var amount) -> entered == null ? Optional.empty()
                        : Optional.of(latestOccurrence(entered, amount, at));
                case Deadline.DateField(var name) -> date(fields.get(name));
                case Deadline.FieldOffset(var name, var offset) -> date(fields.get(name))
                        .map(from -> plus(from, offset, 1));
            };
        } catch (DateTimeException | ArithmeticException _) {
            // an amount that leaves the range of Instant is due never
            return Optional.empty();
        }
    }

    /**
     * The latest {@code entered + k * amount}, {@code k} at least 1, at or before the instant; the first occurrence
     * when it lies after the instant, which is then not due.
     */
    private static Instant latestOccurrence(Instant entered, TemporalAmount amount, Instant at) {
        Instant first = plus(entered, amount, 1);
        if (first.isAfter(at)) {
            return first;
        }
        if (amount instanceof Duration duration) {
            long k = Duration.between(entered, at).dividedBy(duration);
            return plus(entered, duration, Math.max(1, k));
        }
        // a Period: the occurrences grow with k, so the latest one at or before the instant is found by bisection
        long low = 1;
        long high = 2;
        while (!occursAfter(entered, amount, high, at)) {
            low = high;
            high = 2 * high;
        }
        while (high - low > 1) {
            long middle = low + (high - low) / 2;
            if (occursAfter(entered, amount, middle, at)) {
                high = middle;
            } else {
                low = middle;
            }
        }
        return plus(entered, amount, low);
    }

    /**
     * Whether the occurrence {@code entered + times * amount} lies after the instant. An occurrence that leaves the
     * range of {@link Instant}, or whose multiple leaves the range of {@code int} ({@link Period#multipliedBy}), lies
     * after every instant of that range, so it counts as after; the bisection therefore ends on the latest occurrence
     * that exists, never on a failure.
     */
    private static boolean occursAfter(Instant entered, TemporalAmount amount, long times, Instant at) {
        try {
            return plus(entered, amount, times).isAfter(at);
        } catch (DateTimeException | ArithmeticException _) {
            return true;
        }
    }

    /** An instant plus a multiple of an amount: a {@link Period} in UTC, a {@link Duration} on the instant. */
    private static Instant plus(Instant instant, TemporalAmount amount, long times) {
        if (amount instanceof Period period) {
            Period multiple = period.multipliedBy(Math.toIntExact(times));
            return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC).plus(multiple).toInstant();
        }
        Duration duration = (Duration) amount;
        return instant.plus(duration.multipliedBy(times));
    }

    /** The instant of a field value: an ISO 8601 date at the start of its day in UTC, or a date-time with offset. */
    private static Optional<Instant> date(@Nullable String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant());
        } catch (DateTimeParseException _) {
            try {
                return Optional.of(OffsetDateTime.parse(value).toInstant());
            } catch (DateTimeParseException _) {
                return Optional.empty();
            }
        }
    }

    /** The path of the file of a document or entry of the kind. */
    private String documentPath(DocumentKey key) {
        return Objects.requireNonNull(layout.document(key.id()).value(), "a key holds a valid name segment");
    }

    private static <T> FormsResult<T> malformed(DocumentKey key, String problem) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, "deadlines: " + key.id() + ": " + problem));
    }

    /** A deadline of the current state of a document whose condition holds, and whether its {@code met-by} is set. */
    private record Applicable(Deadline deadline, boolean met) {
    }

    /**
     * The status of a deadline of a document at an instant (GDR-FORMS-6), computed and never stored.
     *
     * @since 0.1
     */
    public enum Status {

        /** Not met, and due after the instant asked about. */
        OPEN,

        /** Ended: the document holds a value in the {@code met-by} field of the deadline. */
        MET,

        /** Not met, and due at or before the instant asked about. */
        MISSED
    }

    /**
     * A deadline of a document in its current state with its due instant and its status.
     *
     * @param key      the document or entry
     * @param state    its current state
     * @param deadline the deadline of that state
     * @param due      the instant the deadline is due at; for a {@code review-interval} its latest occurrence at or
     *                 before the instant asked about, else its first
     * @param status   the status at the instant asked about
     * @since 0.1
     */
    public record Tracked(DocumentKey key, String state, Deadline deadline, Instant due, Status status) {

        /**
         * Checks the components.
         *
         * @param key      the key
         * @param state    the state
         * @param deadline the deadline
         * @param due      the due instant
         * @param status   the status
         * @throws NullPointerException if a component is {@code null}
         */
        public Tracked {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(deadline, "deadline");
            Objects.requireNonNull(due, "due");
            Objects.requireNonNull(status, "status");
        }

        /**
         * Returns a text form without the due instant, which for a deadline of a field is a value of the document.
         *
         * @return the record name with the key, the state, the rule of the deadline and the status
         */
        @Override
        public String toString() {
            return "Tracked[key=" + key + ", state=" + state + ", rule="
                    + deadline.rule().getClass().getSimpleName() + ", status=" + status + "]";
        }
    }
}
