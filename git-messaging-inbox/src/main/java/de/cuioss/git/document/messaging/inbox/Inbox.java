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
package de.cuioss.git.document.messaging.inbox;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.messaging.ChannelResult;
import de.cuioss.git.document.messaging.Delivery;
import de.cuioss.git.document.messaging.DeliveryReceipt;
import de.cuioss.git.document.messaging.MessageBody;
import de.cuioss.git.document.messaging.MessageChannel;
import de.cuioss.git.document.messaging.inbox.MessageFile.Held;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Finder;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * The local inbox: the channel of the type {@code internal}, which keeps the messages of each recipient on a branch of
 * its own in the {@code persons} repository (GDR-INBOX-1 to GDR-INBOX-5, GDR-INBOX-8).
 * <p>
 * A message is one file on {@code refs/heads/inbox/<recipient>}. Every change is a save of the store, signed and
 * carrying the attestation of whoever makes it:
 * <ul>
 * <li>{@link #deliver} adds an open message, as the sender;</li>
 * <li>{@link #markDone} marks one done, as the recipient;</li>
 * <li>{@link #expire} removes the messages marked done longer ago than {@code messaging.inbox.retention};</li>
 * <li>{@link #erase} removes every message of a person;</li>
 * <li>{@link #carryOpen} writes the open messages into a new repository.</li>
 * </ul>
 * The inbox schedules nothing: the application calls the retention, the erasure and the carrying, with a caller of its
 * own that has a person entry. Whether a caller may do so is the application's decision. A removal is a commit, so the
 * history of the branch keeps what it removed until the repository is rotated.
 * <p>
 * {@link #find} answers from an index in memory that follows every save and fetch of the writer.
 * <p>
 * <b>Failures.</b> Every expected failure is a result. An exception of the {@link Attestation}, of the person directory,
 * of a signing key source, or of an index contributor or a commit listener the application registered on the writer
 * propagates unchanged; after the last two the save is made all the same. A save whose push ends as
 * {@link GitOutcome#UNREACHABLE} or {@link GitOutcome#FAILED} may have reached the remote before the connection broke:
 * its message then arrives although it was reported as not delivered, and a mark or a removal then holds although the
 * call reported a failure.
 * <p>
 * An inbox may serve every thread. No detail, log message or rendering carries a subject, a text or a link.
 *
 * @since 0.1
 */
public final class Inbox implements MessageChannel, Finder<InboxMessage, InboxQuery>, AutoCloseable {

    /** The id of the channel, the value of {@code messaging.channels.internal}. */
    public static final String CHANNEL = "inbox";

    /** The collection of the messages, one branch per recipient (GDR-STORE-29). */
    public static final DocumentCollection COLLECTION = new DocumentCollection(CHANNEL,
            DocumentCollection.Kind.PER_KEY);

    /** The detail of a search over a stale index. */
    public static final String STALE = "inbox: the index is stale";

    /** The detail of a delivery of another type than {@code internal}. */
    static final String NOT_INTERNAL = "inbox: not an internal delivery";

    /** The detail of a delivery whose text has no UTF-8 form. */
    static final String NOT_UNICODE = "inbox: the body is not valid Unicode";

    /** The detail of a delivery with a text above the bound. */
    static final String TOO_LONG = "inbox: the body or its link is longer than " + MessageFile.MAX_LENGTH + " characters";

    /** The detail of a delivery with a sender no send has, whose message no search would return. */
    static final String SENDER_INVALID = "inbox: the sender is one no send has";

    /** The detail of a delivery with a body or a link no send makes, which no search would return. */
    static final String NOT_SENT = "inbox: the body or its link is one no send makes";

    /** The detail of an operation on an inbox whose newest commits the store does not read (GDR-STORE-26). */
    public static final String HELD = "inbox: the store holds a branch back";

    /** The detail of a repository whose branch of another collection leaves no room for the branches of the inbox. */
    static final String TAKEN = "inbox: the branch refs/heads/" + CHANNEL + " is taken";

    /** The detail of a writer whose alias has a path: the inbox lies at the root of the repository of the persons. */
    static final String WITH_PATH = "inbox: an alias with a path";

    /** The detail of a writer whose alias is not the one the configuration names for the repository of the persons. */
    static final String OTHER_REPOSITORY = InboxConfiguration.KEY_PERSONS_REPOSITORY + ": another repository";

    /** The detail of a recipient that names no branch. */
    static final String INVALID_RECIPIENT = "recipient: invalid";

    /** The detail of an id that is no ULID. */
    static final String INVALID_MESSAGE = "message: invalid";

    /** The detail of a message the inbox does not hold. */
    static final String NO_MESSAGE = "message: not in the inbox";

    /** The detail of a message whose file is another one than the caller read. */
    static final String CHANGED = "message: changed since it was read";

    /** The detail of a target of the open messages that is the repository they are in. */
    static final String SAME_REPOSITORY = "target: the repository of this inbox";

    /** The detail of a target whose store holds an inbox back (GDR-STORE-26). */
    public static final String TARGET_HELD = "target: the store holds a branch back";

    /** The detail of a target with an inbox that holds other messages than the open ones of its recipient. */
    public static final String TARGET_DIFFERS = "target: an inbox holds other messages than the open ones of this repository";

    /** The detail of a target with an inbox whose commit or tree cannot be read. */
    public static final String TARGET_UNREADABLE = "target: an inbox cannot be read";

    /** The prefix of the branches of the inboxes. */
    static final String BRANCHES = "refs/heads/" + CHANNEL + "/";

    private static final String ATTESTATION = "attestation";
    private static final String UNREADABLE = ": the file cannot be read as a message";

    private static final CuiLogger LOGGER = new CuiLogger(Inbox.class);

    private final StoreWriter writer;
    private final StoreIndex<Held> index;
    private final Period retention;
    private final Clock clock;
    private final InboxWrites writes;

    private Inbox(StoreWriter writer, StoreIndex<Held> index, Period retention, Clock clock) {
        this.writer = writer;
        this.index = index;
        this.retention = retention;
        this.clock = clock;
        this.writes = new InboxWrites(writer);
    }

    /**
     * Opens the inbox over the writer of the {@code persons} repository.
     * <p>
     * The application passes the writer of the repository {@code directory.persons.repository} names, by default
     * {@code directory.repository}. A configuration that names it binds the inbox to it: a writer with another alias
     * is refused. A configuration with neither key, as of an application without the person directory {@code git},
     * names no repository: the choice of the writer is then the application's alone, and a writer of a repository
     * with a wider circle of readers is accepted without a hint. The writer stays the application's: closing the
     * inbox does not close it.
     *
     * @param persons       the writer of the {@code persons} repository
     * @param configuration the root of the shared configuration, nested maps keyed by segment, for
     *                      {@code messaging.inbox.retention}, by default {@code P90D}, and for
     *                      {@code directory.persons.repository}, by default {@code directory.repository}
     * @param clock         the clock of the instants a message is received and marked done
     * @return {@link StoreOutcome#OK} with the inbox; {@link StoreOutcome#MALFORMED} naming the key of a retention that
     *         is no positive ISO 8601 period or of a repository key that is no alias, with the detail
     *         {@code directory.persons.repository: another repository} for a writer whose alias is not the configured
     *         one, or with the detail {@code inbox: an alias with a path} for a writer whose alias has a path;
     *         {@link StoreOutcome#REFUSED} with the detail
     *         {@code inbox: the branch refs/heads/inbox is taken} for a repository that holds the branch of a numbered collection of the same name; or the non-success of
     *         {@link StoreIndex#open}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static StoreResult<Inbox> open(StoreWriter persons, Map<String, ?> configuration, Clock clock) {
        Objects.requireNonNull(persons, "persons");
        Objects.requireNonNull(clock, "clock");
        StoreResult<InboxConfiguration> read = InboxConfiguration.from(configuration);
        if (!read.isOk()) {
            return refusedToOpen(read);
        }
        @Nullable String configured = value(read).personsRepository();
        if (configured != null && !configured.equals(persons.alias())) {
            return refusedToOpen(StoreResult.of(StoreOutcome.MALFORMED, OTHER_REPOSITORY));
        }
        if (!persons.path().isEmpty()) {
            return refusedToOpen(StoreResult.of(StoreOutcome.MALFORMED, WITH_PATH));
        }
        StoreResult<Boolean> taken = OpenMessages.hasBranch(persons, "refs/heads/" + CHANNEL);
        if (!taken.isOk()) {
            return refusedToOpen(taken);
        }
        if (Boolean.TRUE.equals(taken.value())) {
            return refusedToOpen(StoreResult.of(StoreOutcome.REFUSED, TAKEN));
        }
        Period retention = value(read).retention();
        StoreResult<StoreIndex<Held>> index = StoreIndex.open(persons,
                Map.of(COLLECTION, new Messages()));
        if (!index.isOk()) {
            return refusedToOpen(index);
        }
        LOGGER.info(GitMessagingInboxLogMessages.INFO.OPENED, retention);
        return StoreResult.ok(new Inbox(persons, value(index), retention, clock));
    }

    private static StoreResult<Inbox> refusedToOpen(StoreResult<?> refusal) {
        LOGGER.warn(GitMessagingInboxLogMessages.WARN.OPEN_REFUSED, refusal.detail());
        return passOn(refusal);
    }

    /** Reads one message file into the index. */
    private static final class Messages implements IndexContributor<Held> {

        @Override
        public Held contribute(Document document) {
            // a file of the message under another name is reported like one that cannot be decoded
            byte[] content = document.files().get(MessageFile.path(document.key()));
            return content == null ? Held.UNREADABLE : MessageFile.read(document.key(), content);
        }
    }

    /**
     * Returns the id of the channel.
     *
     * @return {@value #CHANNEL}
     */
    @Override
    public String id() {
        return CHANNEL;
    }

    /**
     * Delivers a message into the inbox of its recipient: one signed save under the pseudonym of the sender, carrying
     * the attestation of the send (GDR-INBOX-1).
     * <p>
     * Only {@link de.cuioss.git.document.messaging.Messaging#send} calls this: an application that calls it itself
     * bypasses the checks of a send, such as the lookup of the recipient.
     * <p>
     * A delivery that is not made leaves nothing behind that a later one could deliver.
     *
     * @param delivery the delivery, of the form {@link Delivery.Internal}
     * @return a delivery made; {@link de.cuioss.git.document.messaging.MessagingOutcome#FAILED} for a delivery of
     *         another form, a body with an unpaired surrogate, a body or a link of more than 65,536 characters, a body
     *         or a link {@code Messaging.send} never delivers ({@link MessageBody#refusal()},
     *         {@link Delivery#linkRefusal}), or a sender that is no pseudonym; or the outcome of the store passed on
     * @throws NullPointerException if {@code delivery} is {@code null}
     */
    @Override
    public ChannelResult deliver(Delivery delivery) {
        return deliver(delivery, new DeliveryReceipt());
    }

    /**
     * Delivers a message like {@link #deliver(Delivery)} and records in the receipt that the message is saved, as soon
     * as the save pushed it (GDR-INBOX-1). An index contributor or a commit listener the application registered on the
     * writer is called after the push, and its exception propagates in place of the result: the receipt then tells the
     * send that the recipient has the message, so the {@link de.cuioss.git.document.messaging.SendReceipt} of the send
     * reports the delivery and a caller that sends again leaves this recipient out.
     *
     * @param delivery the delivery, of the form {@link Delivery.Internal}
     * @param receipt  the receipt of this call, confined to its thread
     * @return as {@link #deliver(Delivery)}
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public ChannelResult deliver(Delivery delivery, DeliveryReceipt receipt) {
        Objects.requireNonNull(delivery, "delivery");
        Objects.requireNonNull(receipt, "receipt");
        if (!(delivery instanceof Delivery.Internal(var caller, var attestation, var sender, var recipient, var body,
                var link))) {
            return ChannelResult.failed(NOT_INTERNAL);
        }
        if (!MessageFile.isWritable(body)) {
            return ChannelResult.failed(NOT_UNICODE);
        }
        if (!MessageFile.isWithinBound(body, link)) {
            return ChannelResult.failed(TOO_LONG);
        }
        if (!MessageFile.isSendable(body, link)) {
            return ChannelResult.failed(NOT_SENT);
        }
        if (!MessageFile.isSender(sender)) {
            return ChannelResult.failed(SENDER_INVALID);
        }
        StoreResult<DocumentKey> named = InboxWrites.newKey(COLLECTION, recipient);
        if (!named.isOk()) {
            return ChannelResult.passOn(named);
        }
        DocumentKey key = value(named);
        byte[] content = MessageFile.encode(new InboxMessage(recipient, messageId(key), "", sender,
                body, link, now(), null));
        var written = new SaveReceipt();
        try {
            SaveResult saved = writes.save(caller, attestation, new InboxWrites.Write(key,
                            List.of(new GitTreeEdit.Put(MessageFile.path(key), content)), Map.of(), "Deliver a message", null),
                    written);
            return saved instanceof SaveResult.Saved ? ChannelResult.delivered()
                    : ChannelResult.passOn(saved.toResult());
        } finally {
            // the store records the commit once the save pushed it, before it calls the contributors and listeners
            if (written.commitId().isPresent()) {
                receipt.recordMade();
            }
        }
    }

    /**
     * Returns the messages of a recipient that satisfy the query (GDR-INBOX-2).
     *
     * @param query the query
     * @return {@link StoreOutcome#OK} with the messages by the instant they were received and then by id, the oldest
     *         first, none for a recipient without a branch; {@link StoreOutcome#UNAVAILABLE} with the detail
     *         {@value #STALE} while the index does not hold every branch at its tip, which it also does for a moment
     *         beside a running save or fetch, and when a refresh changed the index while the search asked; {@link StoreOutcome#MALFORMED} for a recipient that is no pseudonym, or
     *         for a file of the recipient that cannot be read as a message, the detail naming its id: the search then
     *         returns no partial list. A file whose sender, subject, text or link no send writes is left out
     * @throws NullPointerException if {@code query} is {@code null}
     */
    @Override
    public StoreResult<List<InboxMessage>> find(InboxQuery query) {
        Objects.requireNonNull(query, "query");
        Optional<StoreIndex.View<Held>> published = current(index::view, index::isStale);
        if (published.isEmpty()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        StoreResult<String> branch = StoreReferences.target(COLLECTION, query.recipient());
        if (!branch.isOk()) {
            return StoreResult.of(StoreOutcome.MALFORMED, INVALID_RECIPIENT);
        }
        List<InboxMessage> found = new ArrayList<>();
        for (Map.Entry<DocumentKey, Held> held : entries(published.get(), value(branch)).entrySet()) {
            if (held.getValue().unsent()) {
                continue;
            }
            InboxMessage message = held.getValue().message();
            if (message == null) {
                return unreadable(held.getKey());
            }
            if (query.matches(message)) {
                found.add(message);
            }
        }
        found.sort(Comparator.comparing(InboxMessage::received).thenComparing(InboxMessage::id));
        return StoreResult.ok(List.copyOf(found));
    }

    /**
     * Marks a message of the caller's own inbox done: a signed save under the pseudonym of the caller, carrying the
     * attestation (GDR-INBOX-3).
     * <p>
     * The save names the blob id the caller read, so it never writes a message again that was removed meanwhile. Two
     * devices of one person that mark the same message done both succeed: the first instant stays.
     *
     * @param caller      the recipient of the message
     * @param attestation the attestation of the recipient
     * @param messageId   the id of the message ({@link InboxMessage#id()})
     * @param blobId      the blob id of the message the caller read ({@link InboxMessage#blobId()})
     * @return {@link StoreOutcome#OK} with the message as it is done, also for one that was done before;
     *         {@link StoreOutcome#MALFORMED} for an id that is no ULID, and for a file that cannot be read as a message
     *         or that no send writes;
     *         the passed-on {@link GitOutcome#NOT_FOUND} for a message the caller's inbox does not hold;
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #STALE} for one not found or found done while the
     *         index does not hold every branch at its tip; {@link StoreOutcome#REFUSED} with the detail {@value #HELD}
     *         for one not found while the store holds the inbox back; the passed-on {@link GitOutcome#CONFLICT} for a message that changed
     *         or was removed since it was read; or the non-success of the person directory, the fetch or the save. The
     *         class description tells what holds for a push that broke off
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoreResult<InboxMessage> markDone(Caller caller, Attestation attestation, String messageId,
            String blobId) {
        Objects.requireNonNull(attestation, ATTESTATION);
        Objects.requireNonNull(messageId, "messageId");
        Objects.requireNonNull(blobId, "blobId");
        StoreResult<String> pseudonym = writer.pseudonym(caller);
        if (!pseudonym.isOk()) {
            return passOn(pseudonym);
        }
        String recipient = value(pseudonym);
        StoreResult<DocumentKey> named = DocumentKey.of(COLLECTION, recipient + "/" + messageId);
        if (!named.isOk()) {
            return StoreResult.of(StoreOutcome.MALFORMED, INVALID_MESSAGE);
        }
        DocumentKey key = value(named);
        if (held(key).isEmpty()) {
            // another instance may have delivered it since the last fetch; the call uses the inbox of the caller alone
            StoreResult<List<String>> fetched = writer.fetchFor(StoreReferences.target(key)::equals);
            if (!fetched.isOk()) {
                return passOn(fetched);
            }
        }
        Optional<Held> held = held(key);
        if (held.isEmpty()) {
            return notFound(key);
        }
        InboxMessage message = held.get().message();
        if (message == null) {
            return unreadable(key);
        }
        if (message.isDone()) {
            // a stale index may hold a message another instance removed
            return index.isStale() ? StoreResult.of(StoreOutcome.UNAVAILABLE, STALE) : StoreResult.ok(message);
        }
        return message.blobId().equals(blobId) ? markDone(caller.expecting(recipient), attestation, key, message)
                : passedOn(GitOutcome.CONFLICT, CHANGED);
    }

    private StoreResult<InboxMessage> notFound(DocumentKey key) {
        if (index.isStale()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        return isHeld(StoreReferences.target(key)::equals) ? StoreResult.of(StoreOutcome.REFUSED, HELD)
                : passedOn(GitOutcome.NOT_FOUND, NO_MESSAGE);
    }

    /** Whether the store holds a branch back whose name matches, as the last fetch left it. */
    private boolean isHeld(Predicate<String> branch) {
        return writer.heldBranches().stream().map(StoreWriter.HeldBranch::branch).anyMatch(branch);
    }

    static boolean isInbox(String branch) {
        return branch.startsWith(BRANCHES);
    }

    private StoreResult<InboxMessage> markDone(Caller caller, Attestation attestation, DocumentKey key,
            InboxMessage open) {
        String path = MessageFile.path(key);
        byte[] content = MessageFile.encode(done(open, open.blobId(), now()));
        InboxMessage done = MessageFile.decode(key, content).orElseThrow();
        SaveResult saved = writes.save(caller, attestation, new InboxWrites.Write(
                value(InboxWrites.newKey(COLLECTION, open.recipient())), List.of(new GitTreeEdit.Put(path, content)),
                Map.of(path, open.blobId()), "Mark a message done", null));
        return switch (saved) {
            case SaveResult.Saved _ -> StoreResult.ok(done);
            // the save fetched the branch: another device of the recipient may have marked the message done
            case SaveResult.Conflicting _ -> current(index::view, index::isStale)
                    .map(view -> held(view, key).map(Held::message).filter(InboxMessage::isDone)
                            .map(StoreResult::ok).orElseGet(() -> passedOn(GitOutcome.CONFLICT, CHANGED)))
                    .orElseGet(() -> StoreResult.of(StoreOutcome.UNAVAILABLE, STALE));
            case SaveResult.NotSaved _ -> passOn(saved.toResult());
        };
    }

    private static InboxMessage done(InboxMessage message, String blobId, Instant done) {
        return new InboxMessage(message.recipient(), message.id(), blobId, message.sender(), message.body(),
                message.link(), message.received(), done);
    }

    /**
     * Removes every message marked done {@code messaging.inbox.retention} ago or earlier, one signed save per inbox
     * that holds such a message (GDR-INBOX-4). The period is added to the instant a message was marked done, in UTC. An
     * open message is never removed, and neither is a file that cannot be read as a message or that no send writes.
     * <p>
     * The application calls it as often as it wants the retention enforced; the library schedules nothing. Two instances
     * may run it at the same time.
     *
     * @param caller      the caller the saves are made as, usually a technical user of the application
     * @param attestation the attestation of the caller
     * @param now         the instant of the run
     * @return {@link StoreOutcome#OK} with the number of messages removed. Else the non-success of the person
     *         directory, of the fetch, or of the first inbox that could not be saved; the other inboxes are written all
     *         the same, unless the remote cannot be reached or refuses the credentials, which ends the run; or
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #STALE} when the index did not hold every branch
     *         at its tip, or {@link StoreOutcome#REFUSED} with the detail {@value #HELD} when the store holds an inbox
     *         back, so an expired message may be left. What was removed stays removed, and a later run removes
     *         the rest
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoreResult<Integer> expire(Caller caller, Attestation attestation, Instant now) {
        Objects.requireNonNull(attestation, ATTESTATION);
        Objects.requireNonNull(now, "now");
        StoreResult<Caller> started = start(caller, Inbox::isInbox);
        if (!started.isOk()) {
            return passOn(started);
        }
        // an inbox the index could not read is left out below, so a run without another failure must say so
        Optional<StoreIndex.View<Held>> published = current(index::view, index::isStale);
        boolean stale = published.isEmpty();
        Map<String, Map<DocumentKey, Held>> inboxes = inboxes(published.orElseGet(index::view));
        int removed = 0;
        @Nullable StoreResult<Integer> failure = null;
        for (Map.Entry<String, Map<DocumentKey, Held>> inbox : inboxes.entrySet()) {
            StoreResult<Integer> saved = removeExpired(value(started), attestation, inbox.getKey(),
                    expired(inbox.getValue(), now));
            if (saved.isOk()) {
                removed += value(saved);
            } else {
                LOGGER.warn(GitMessagingInboxLogMessages.WARN.EXPIRY_INCOMPLETE, InboxWrites.name(saved.outcome()));
                failure = failure == null ? saved : failure;
                if (endsTheRun(saved)) {
                    break;
                }
            }
        }
        long unreadable = inboxes.values().stream().flatMap(inbox -> inbox.values().stream()).filter(Held::isNoMessage)
                .count();
        if (unreadable > 0) {
            LOGGER.warn(GitMessagingInboxLogMessages.WARN.UNREADABLE_KEPT, unreadable);
        }
        LOGGER.info(GitMessagingInboxLogMessages.INFO.EXPIRED, removed);
        return failure == null ? expired(removed, stale) : failure;
    }

    /** The result of a run without a failure: a success only when the run saw every message. */
    private StoreResult<Integer> expired(int removed, boolean stale) {
        if (stale) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        return isHeld(Inbox::isInbox) ? StoreResult.of(StoreOutcome.REFUSED, HELD) : StoreResult.ok(removed);
    }

    /** The files of an inbox whose retention has ended, each as its path and its blob id. */
    private Set<String> expired(Map<DocumentKey, Held> inbox, Instant now) {
        Set<String> expired = new HashSet<>();
        for (Map.Entry<DocumentKey, Held> held : inbox.entrySet()) {
            InboxMessage message = held.getValue().message();
            if (message != null && isExpired(message, now)) {
                expired.add(file(MessageFile.path(held.getKey()), message.blobId()));
            }
        }
        return expired;
    }

    private StoreResult<Integer> removeExpired(Caller caller, Attestation attestation, String recipient,
            Set<String> expired) {
        return expired.isEmpty() ? StoreResult.ok(0)
                : remove(caller, attestation, recipient, "Remove expired messages",
                (path, blobId) -> expired.contains(file(path, blobId)));
    }

    private static String file(String path, String blobId) {
        return path + "@" + blobId;
    }

    private boolean isExpired(InboxMessage message, Instant now) {
        if (message.done() == null) {
            return false;
        }
        try {
            return !message.done().atOffset(ZoneOffset.UTC).plus(retention).toInstant().isAfter(now);
        } catch (DateTimeException | ArithmeticException _) {
            // a retention that leaves the range of the calendar never ends
            return false;
        }
    }

    /** Whether a failure of one inbox is one of the remote, which every other inbox would meet as well. */
    private static boolean endsTheRun(StoreResult<?> failure) {
        return failure.outcome() instanceof StoreResult.PassedOn(var git)
                && (git == GitOutcome.UNREACHABLE || git == GitOutcome.CREDENTIALS_INVALID);
    }

    /**
     * Removes every message of a person, open and done, in one signed save (GDR-INBOX-5). The branch stays, without
     * files.
     * <p>
     * The application erases the person in the person directory first, waits until every sending instance has taken that
     * up and every running send has returned, and calls this operation then. A message that arrives later is not removed.
     *
     * @param caller      the caller the save is made as
     * @param attestation the attestation of the caller
     * @param recipient   the pseudonym of the person
     * @return {@link StoreOutcome#OK} with the number of files removed, {@code 0} for a person without messages;
     *         {@link StoreOutcome#MALFORMED} for a text that is no pseudonym; {@link StoreOutcome#REFUSED} with the detail
     *         {@value #HELD} while the store holds the inbox back; or the non-success of the person directory, the fetch or
     *         the save. The class description tells what holds for a push that broke off
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoreResult<Integer> erase(Caller caller, Attestation attestation, String recipient) {
        Objects.requireNonNull(attestation, ATTESTATION);
        Objects.requireNonNull(recipient, "recipient");
        StoreResult<String> branch = StoreReferences.target(COLLECTION, recipient);
        if (!branch.isOk()) {
            return StoreResult.of(StoreOutcome.MALFORMED, INVALID_RECIPIENT);
        }
        StoreResult<Caller> started = start(caller, value(branch)::equals);
        if (!started.isOk()) {
            return passOn(started);
        }
        if (isHeld(value(branch)::equals)) {
            return StoreResult.of(StoreOutcome.REFUSED, HELD);
        }
        StoreResult<Boolean> present = OpenMessages.hasBranch(writer, value(branch));
        if (!present.isOk()) {
            return passOn(present);
        }
        StoreResult<Integer> removed = Boolean.TRUE.equals(present.value())
                ? remove(value(started), attestation, recipient, "Erase an inbox", (_, _) -> true)
                : StoreResult.ok(0);
        if (removed.isOk()) {
            LOGGER.info(GitMessagingInboxLogMessages.INFO.ERASED, removed.value());
        }
        return removed;
    }

    /**
     * Writes the open messages into a new repository, for a rotation of {@code persons} (GDR-INBOX-8): one signed root
     * commit per inbox that holds an open message, on the branch of the same name. A done message is not carried, also
     * one within its retention, and neither is a file whose sender, subject, text or link
     * no send writes.
     * <p>
     * The application stops its writes first and writes the person entries into the new repository, since the store
     * resolves the caller through the directory of {@code target}. An inbox the new repository already holds is not
     * written again, so a call that ended early is repeated until it succeeds. Each such inbox is compared first: it
     * must hold the open messages of its recipient and no other file, by message id. A call that finds a difference is
     * refused before it writes anything, naming no recipient: the old repository was written to after an earlier call
     * carried that inbox, or the new one by something else than this call, so the new repository would miss a later
     * message, hold a message done meanwhile as open, or hold the messages of a person erased meanwhile. The
     * comparison is by message id; the content of a file the new repository already holds is not read. A rotation
     * resumed after such writes starts again with an empty new repository. {@link StoreOutcome#OK} therefore says that the new repository holds every open message and no
     * other one in an inbox.
     *
     * @param caller      the caller the saves are made as
     * @param attestation the attestation of the caller
     * @param target      the writer of the new repository
     * @return {@link StoreOutcome#OK} with the number of messages this call carried; {@link StoreOutcome#MALFORMED}
     *         when {@code target} is the writer of this inbox or a writer whose clone names the same physical
     *         repository ({@link de.cuioss.git.document.store.StoreRepository#physical()}), or for a
     *         file that cannot be read as a message, since it may be an open one, nothing being written;
     *         {@link StoreOutcome#UNAVAILABLE} while the index does not hold every branch at its tip;
     *         {@link StoreOutcome#REFUSED} with the detail {@value #HELD} while the store holds an inbox back, with the
     *         detail {@value #TARGET_HELD} while the store of {@code target} does, and with the detail
     *         {@value #TARGET_DIFFERS} for an inbox of {@code target} that differs, nothing being written; the
     *         passed-on outcome of an inbox of {@code target} that cannot be read, with the detail
     *         {@value #TARGET_UNREADABLE}; or the non-success of the person directory, a fetch or the first save that
     *         fails, which ends the call
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoreResult<Integer> carryOpen(Caller caller, Attestation attestation, StoreWriter target) {
        Objects.requireNonNull(caller, "caller");
        Objects.requireNonNull(attestation, ATTESTATION);
        Objects.requireNonNull(target, "target");
        if (target == writer || OpenMessages.sharesRemote(writer, target)) {
            return StoreResult.of(StoreOutcome.MALFORMED, SAME_REPOSITORY);
        }
        // the call reads every inbox, also one the clone lacks because the store could not check it
        StoreResult<List<String>> fetched = writer.fetchFor(Inbox::isInbox);
        if (!fetched.isOk()) {
            return passOn(fetched);
        }
        Optional<StoreIndex.View<Held>> published = current(index::view, index::isStale);
        if (published.isEmpty()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        if (isHeld(Inbox::isInbox)) {
            return StoreResult.of(StoreOutcome.REFUSED, HELD);
        }
        StoreResult<Map<String, List<InboxMessage>>> open = openMessages(published.get());
        return open.isOk() ? new OpenMessages(target).carry(caller, attestation, value(open)) : passOn(open);
    }

    /**
     * Collects the open messages of every inbox, by recipient; an inbox without one has no entry. A file that cannot
     * be read as a message refuses the whole, since it may be an open one.
     */
    private static StoreResult<Map<String, List<InboxMessage>>> openMessages(StoreIndex.View<Held> view) {
        Map<String, List<InboxMessage>> open = new TreeMap<>();
        for (Map.Entry<String, Map<DocumentKey, Held>> inbox : inboxes(view).entrySet()) {
            List<InboxMessage> messages = new ArrayList<>();
            for (Map.Entry<DocumentKey, Held> held : inbox.getValue().entrySet()) {
                InboxMessage message = held.getValue().message();
                if (message == null && !held.getValue().unsent()) {
                    return unreadable(held.getKey());
                }
                if (message != null && !message.isDone()) {
                    messages.add(message);
                }
            }
            if (!messages.isEmpty()) {
                open.put(inbox.getKey(), messages);
            }
        }
        return StoreResult.ok(open);
    }

    /**
     * Resolves the caller of an operation of several steps, held to its pseudonym, and fetches the branches. The
     * operation names the inboxes it reads or writes, so the fault of another branch of the repository does not end it
     * ({@link StoreWriter#fetchFor}), and the fault of one of its own does, also of one the clone lacks.
     */
    private StoreResult<Caller> start(Caller caller, Predicate<String> uses) {
        StoreResult<String> pseudonym = writer.pseudonym(caller);
        if (!pseudonym.isOk()) {
            return passOn(pseudonym);
        }
        StoreResult<List<String>> fetched = writer.fetchFor(uses);
        return fetched.isOk() ? StoreResult.ok(caller.expecting(value(pseudonym))) : passOn(fetched);
    }

    private StoreResult<Integer> remove(Caller caller, Attestation attestation, String recipient, String message,
            BiPredicate<String, String> removes) {
        DocumentKey key = value(InboxWrites.newKey(COLLECTION, recipient));
        Removal removal = new Removal(key, removes);
        SaveResult saved = writes.save(caller, attestation,
                new InboxWrites.Write(key, removal.draft(), Map.of(), message, removal));
        return saved instanceof SaveResult.Saved ? StoreResult.ok(removal.removed()) : passOn(saved.toResult());
    }

    /**
     * The published index, when it is known to be current: the index is not stale while it is published. An index is
     * stale from the report of a move until a refresh has published every branch, so a view read before and after
     * {@link StoreIndex#isStale()} answers {@code false} was the current one in between. One that a refresh replaced
     * meanwhile by another content may have been published stale and is not answered from, nor is one that is stale once
     * the second view is read. Two views are compared by what they hold, since a view names no refresh.
     *
     * @param view  reads the published index
     * @param stale tells whether the index is stale
     * @param <E>   the type of the entry values
     * @return the view, or empty for an index that is stale or was refreshed meanwhile
     */
    static <E> Optional<StoreIndex.View<E>> current(Supplier<StoreIndex.View<E>> view, BooleanSupplier stale) {
        StoreIndex.View<E> published = view.get();
        return !stale.getAsBoolean() && holdSame(published, view.get()) && !stale.getAsBoolean()
                ? Optional.of(published) : Optional.empty();
    }

    /** Whether two views hold the same branches at the same commits with the same messages. */
    private static <E> boolean holdSame(StoreIndex.View<E> one, StoreIndex.View<E> other) {
        Set<String> sources = one.sources();
        return sources.equals(other.sources()) && sources.stream().allMatch(source -> one
                .sourceEntries(source, COLLECTION).equals(other.sourceEntries(source, COLLECTION)));
    }

    /** The entries of every inbox by its recipient, all from one published index. */
    private static Map<String, Map<DocumentKey, Held>> inboxes(StoreIndex.View<Held> view) {
        Map<String, Map<DocumentKey, Held>> inboxes = new TreeMap<>();
        for (String source : view.sources()) {
            if (source.startsWith(BRANCHES)) {
                view.sourceEntries(source, COLLECTION)
                        .ifPresent(read -> inboxes.put(source.substring(BRANCHES.length()), read.entries()));
            }
        }
        return inboxes;
    }

    private static Map<DocumentKey, Held> entries(StoreIndex.View<Held> view, String branch) {
        return view.sourceEntries(branch, COLLECTION).map(StoreIndex.SourceEntries::entries).orElse(Map.of());
    }

    /** What the index holds of a message file, empty for none. */
    private Optional<Held> held(DocumentKey key) {
        return held(index.view(), key);
    }

    private static Optional<Held> held(StoreIndex.View<Held> view, DocumentKey key) {
        return Optional.ofNullable(entries(view, StoreReferences.target(key)).get(key));
    }

    /** The current instant with the precision of the files. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    /** The ULID of a message file, the part of its key behind the recipient. */
    static String messageId(DocumentKey key) {
        return key.id().substring(key.id().indexOf('/') + 1);
    }

    /** The refusal of a file that is no message, which names its id and not its recipient. */
    private static <V> StoreResult<V> unreadable(DocumentKey key) {
        return StoreResult.of(StoreOutcome.MALFORMED,
                "inbox: " + messageId(key) + UNREADABLE);
    }

    private static <V> StoreResult<V> passedOn(GitOutcome outcome, String detail) {
        return new StoreResult<>(new StoreResult.PassedOn(outcome), null, detail);
    }

    /** A non-success with another type of value. */
    static <V> StoreResult<V> passOn(StoreResult<?> refusal) {
        return new StoreResult<>(refusal.outcome(), null, refusal.detail());
    }

    /** The value of a success. */
    static <V> V value(StoreResult<V> success) {
        return Objects.requireNonNull(success.value(), "a success carries its value");
    }

    /** Ends the index of the inbox. The writer stays open; a search of a closed inbox is unavailable. */
    @Override
    public void close() {
        index.close();
    }

    /**
     * Renders the retention.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "Inbox[retention=" + retention + "]";
    }
}
