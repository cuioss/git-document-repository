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

import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveReceipt;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * The one way the module writes: a draft of its own and its signed, attested save (GDR-INBOX-1, GDR-INBOX-3).
 * <p>
 * Every write takes a key with a new ULID, so its draft holds the edits of this write only and no later write can carry
 * them. The draft of a write that is not saved is discarded, also when an exception ends the write; a discard that
 * fails is logged, and the draft stays unused in the clone until the draft expiry deletes it.
 */
final class InboxWrites {

    private static final CuiLogger LOGGER = new CuiLogger(InboxWrites.class);

    private final StoreWriter writer;

    InboxWrites(StoreWriter writer) {
        this.writer = writer;
    }

    /**
     * What one write saves.
     *
     * @param key             the key of the write, with a new ULID
     * @param edits           the edits of the draft
     * @param expectedBlobIds the blob ids the caller read per path
     * @param message         the commit message, a fixed text that names no person and no content
     * @param step            the step of every attempt, or {@code null} for none
     */
    record Write(DocumentKey key, List<GitTreeEdit> edits, Map<String, String> expectedBlobIds, String message,
    @Nullable SaveStep step) {
    }

    /**
     * Creates a key on the branch of a recipient with a new ULID.
     *
     * @param collection the collection of the inboxes
     * @param recipient  the pseudonym of the recipient
     * @return {@link StoreOutcome#OK} with the key, or {@link StoreOutcome#MALFORMED} for a pseudonym that names no
     *         branch
     */
    static StoreResult<DocumentKey> newKey(DocumentCollection collection, String recipient) {
        StoreResult<DocumentKey> key = DocumentKey.of(collection, recipient + "/" + Ulid.next());
        return key.isOk() ? key : StoreResult.of(StoreOutcome.MALFORMED, Inbox.INVALID_RECIPIENT);
    }

    /**
     * Saves one write.
     *
     * @param caller      the caller
     * @param attestation the attestation of the caller
     * @param write       the write
     * @return the result of the save, or {@link SaveResult.NotSaved} with the outcome of the draft
     */
    SaveResult save(Caller caller, Attestation attestation, Write write) {
        return save(caller, attestation, write, new SaveReceipt());
    }

    /**
     * Saves one write and records the commit it wrote in a receipt (GDR-STORE-10), which holds it also when an index
     * contributor or a commit listener of the application throws after the push.
     *
     * @param caller      the caller
     * @param attestation the attestation of the caller
     * @param write       the write
     * @param receipt     the receipt of this write, emptied first
     * @return the result of the save, or {@link SaveResult.NotSaved} with the outcome of the draft
     */
    SaveResult save(Caller caller, Attestation attestation, Write write, SaveReceipt receipt) {
        receipt.clear();
        try (var draft = new OwnDraft(caller, write.key())) {
            StoreResult<String> drafted = writer.newDraft(caller, write.key(), write.edits(), write.message());
            if (!drafted.isOk()) {
                return new SaveResult.NotSaved(drafted.outcome(), Objects.requireNonNull(drafted.detail()));
            }
            SaveStep step = write.step();
            SaveResult saved = step == null
                    ? writer.save(caller, attestation, write.key(), write.expectedBlobIds(), write.message(), receipt)
                    : writer.save(caller, attestation, write.key(), write.expectedBlobIds(), write.message(), step,
                            receipt);
            draft.saved = saved instanceof SaveResult.Saved;
            return saved;
        }
    }

    /** The draft of one write, discarded on closing unless the write was saved. */
    private final class OwnDraft implements AutoCloseable {

        private final Caller caller;
        private final DocumentKey key;
        private boolean saved;

        private OwnDraft(Caller caller, DocumentKey key) {
            this.caller = caller;
            this.key = key;
        }

        @Override
        public void close() {
            if (saved) {
                return;
            }
            StoreResult<Void> discarded = writer.discardDraft(caller, key);
            if (!discarded.isOk()) {
                LOGGER.warn(GitMessagingInboxLogMessages.WARN.DRAFT_KEPT, name(discarded.outcome()));
            }
        }
    }

    /** The name of an outcome for a log message. */
    static String name(StoreResult.Outcome outcome) {
        return switch (outcome) {
            case StoreOutcome constant -> constant.name();
            case StoreResult.PassedOn(var git) -> git.name();
        };
    }
}
