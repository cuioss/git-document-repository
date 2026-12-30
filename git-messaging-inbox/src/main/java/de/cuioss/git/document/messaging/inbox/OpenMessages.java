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

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * Writes the open messages of a rotated repository into the new one (GDR-INBOX-8). A branch of the collection starts
 * empty, so the one save of an inbox is a signed root commit that holds its open messages and nothing else.
 * <p>
 * An inbox the new repository already holds is not written again. It is compared first: its files must be the open
 * messages of the same recipient, by message id, so an inbox of the new repository that holds a file must have open
 * messages here; one that holds no file is accepted for a recipient without an open message, since nothing is missing
 * or wrong in it. A difference refuses the call before anything is written, since the old repository was written to
 * after an earlier call carried that inbox: a later message would be missing in the new repository, a message done
 * meanwhile would be open there again, and the messages of a person erased meanwhile would be back.
 */
final class OpenMessages {

    private static final CuiLogger LOGGER = new CuiLogger(OpenMessages.class);

    private final StoreWriter target;
    private final InboxWrites writes;

    OpenMessages(StoreWriter target) {
        this.target = target;
        this.writes = new InboxWrites(target);
    }

    /**
     * Writes the messages.
     *
     * @param caller      the caller the saves are made as
     * @param attestation the attestation of the caller
     * @param open        the open messages by recipient, at least one each
     * @return the number of messages written; {@link StoreOutcome#REFUSED} while the store of the target holds an inbox
     *         back, and for an inbox of the target that holds other messages than the open ones, nothing being
     *         written; or the first failure
     */
    StoreResult<Integer> carry(Caller caller, Attestation attestation, Map<String, List<InboxMessage>> open) {
        StoreResult<String> pseudonym = target.pseudonym(caller);
        if (!pseudonym.isOk()) {
            return Inbox.passOn(pseudonym);
        }
        // the call reads every inbox of the target, also one its clone lacks because the store could not check it
        StoreResult<List<String>> fetched = target.fetchFor(Inbox::isInbox);
        if (!fetched.isOk()) {
            return Inbox.passOn(fetched);
        }
        if (target.heldBranches().stream().map(StoreWriter.HeldBranch::branch).anyMatch(Inbox::isInbox)) {
            return StoreResult.of(StoreOutcome.REFUSED, Inbox.TARGET_HELD);
        }
        StoreResult<Set<String>> present = carried(target.repository(), open);
        if (!present.isOk()) {
            return Inbox.passOn(present);
        }
        Caller expected = caller.expecting(Inbox.value(pseudonym));
        int carried = 0;
        int inboxes = 0;
        for (Map.Entry<String, List<InboxMessage>> inbox : open.entrySet()) {
            if (Inbox.value(present).contains(inbox.getKey())) {
                continue;
            }
            DocumentKey key = Inbox.value(InboxWrites.newKey(Inbox.COLLECTION, inbox.getKey()));
            SaveResult saved = writes.save(expected, attestation,
                    new InboxWrites.Write(key, puts(inbox.getValue()), Map.of(), "Carry the open messages", null));
            if (!(saved instanceof SaveResult.Saved)) {
                return Inbox.passOn(saved.toResult());
            }
            carried += inbox.getValue().size();
            inboxes++;
        }
        LOGGER.info(GitMessagingInboxLogMessages.INFO.CARRIED, carried, inboxes);
        return StoreResult.ok(carried);
    }

    /**
     * Compares every inbox the target holds with the open messages of its recipient.
     *
     * @param clone the clone of the target, after its fetch
     * @param open  the open messages by recipient
     * @return the recipients whose inbox the target holds with exactly their open messages;
     *         {@link StoreOutcome#REFUSED} for an inbox that holds other files, also one that holds a file while its
     *         recipient has no open message; or the passed-on outcome of an inbox that cannot be read. No detail
     *         names a recipient
     */
    static StoreResult<Set<String>> carried(Repository clone, Map<String, List<InboxMessage>> open) {
        List<Ref> branches;
        try {
            branches = RepositoryReader.references(clone, Inbox.BRANCHES);
        } catch (IOException e) {
            return failed(e);
        }
        var reader = new RepositoryReader();
        Set<String> recipients = new HashSet<>();
        for (Ref branch : branches) {
            @Nullable ObjectId tip = branch.getObjectId();
            if (tip == null) {
                continue;
            }
            GitResult<RepositoryReader.Snapshot> read = reader.snapshot(clone, tip.name());
            if (!read.isOk()) {
                return new StoreResult<>(new StoreResult.PassedOn(read.outcome()), null, Inbox.TARGET_UNREADABLE);
            }
            String recipient = branch.getName().substring(Inbox.BRANCHES.length());
            Set<String> held = Objects.requireNonNull(read.value(), "a success carries its value").files().stream()
                    .map(RepositoryReader.SnapshotFile::path).collect(Collectors.toSet());
            if (!held.equals(paths(open.getOrDefault(recipient, List.of())))) {
                return StoreResult.of(StoreOutcome.REFUSED, Inbox.TARGET_DIFFERS);
            }
            recipients.add(recipient);
        }
        return StoreResult.ok(recipients);
    }

    private static Set<String> paths(List<InboxMessage> messages) {
        return messages.stream().map(OpenMessages::path).collect(Collectors.toSet());
    }

    private static String path(InboxMessage message) {
        return MessageFile.path(new DocumentKey(Inbox.COLLECTION, message.recipient() + "/" + message.id()));
    }

    private static List<GitTreeEdit> puts(List<InboxMessage> messages) {
        List<GitTreeEdit> edits = new ArrayList<>();
        for (InboxMessage message : messages) {
            edits.add(new GitTreeEdit.Put(path(message), MessageFile.encode(message)));
        }
        return edits;
    }

    /**
     * Tells whether the clones of two writers have the same remote: the URLs of their {@code origin} name one physical
     * repository by the rule of the registry ({@link StoreRepository#physical()}), so two spellings of one remote, as
     * a path and its {@code file} URL or a trailing {@code .git}, are the same.
     *
     * @param one   a writer
     * @param other another writer
     * @return whether both clones name one physical repository
     */
    static boolean sharesRemote(StoreWriter one, StoreWriter other) {
        @Nullable String remote = physical(one);
        return remote != null && remote.equals(physical(other));
    }

    /** The key of the physical repository the {@code origin} of a clone names, or {@code null} without one. */
    private static @Nullable String physical(StoreWriter writer) {
        @Nullable String url = writer.repository().getConfig().getString(ConfigConstants.CONFIG_REMOTE_SECTION,
                Constants.DEFAULT_REMOTE_NAME, ConfigConstants.CONFIG_KEY_URL);
        // only the remote takes part in the key; the other components of the entry are not read
        return url == null ? null : new StoreRepository(writer.alias(), url, "", null).physical();
    }

    /**
     * Tells whether the clone of a writer holds a branch.
     *
     * @param writer the writer
     * @param branch the full name of the branch
     * @return whether it exists; {@link StoreOutcome#UNAVAILABLE} with the detail {@value Inbox#STALE} for a branch
     *         the clone lacks because the store could not check it ({@link StoreWriter#takenOut()}), which is not
     *         answered as a branch that does not exist; or the passed-on {@link GitOutcome#FAILED} when the references
     *         cannot be read
     */
    static StoreResult<Boolean> hasBranch(StoreWriter writer, String branch) {
        if (writer.takenOut().contains(branch)) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, Inbox.STALE);
        }
        try {
            return StoreResult.ok(RepositoryReader.reference(writer.repository(), branch).orElse(null) != null);
        } catch (IOException e) {
            return failed(e);
        }
    }

    private static <V> StoreResult<V> failed(IOException e) {
        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                "inbox: " + e.getClass().getSimpleName());
    }
}
