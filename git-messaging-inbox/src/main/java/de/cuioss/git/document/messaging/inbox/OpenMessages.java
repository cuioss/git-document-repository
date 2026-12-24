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
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.SaveResult;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.tools.logging.CuiLogger;

/**
 * Writes the open messages of a rotated repository into the new one (GDR-INBOX-8). A branch of the collection starts
 * empty, so the one save of an inbox is a signed root commit that holds its open messages and nothing else.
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
     * @return the number of messages written, or the first failure
     */
    StoreResult<Integer> carry(Caller caller, Attestation attestation, Map<String, List<InboxMessage>> open) {
        StoreResult<String> pseudonym = target.pseudonym(caller);
        if (!pseudonym.isOk()) {
            return Inbox.passOn(pseudonym);
        }
        StoreResult<List<String>> fetched = target.fetch();
        if (!fetched.isOk()) {
            return Inbox.passOn(fetched);
        }
        Caller expected = caller.expecting(Inbox.value(pseudonym));
        int carried = 0;
        int inboxes = 0;
        for (Map.Entry<String, List<InboxMessage>> inbox : open.entrySet()) {
            DocumentKey key = Inbox.value(InboxWrites.newKey(Inbox.COLLECTION, inbox.getKey()));
            StoreResult<Boolean> present = hasBranch(target, StoreReferences.target(key));
            if (!present.isOk()) {
                return Inbox.passOn(present);
            }
            if (Boolean.TRUE.equals(present.value())) {
                continue;
            }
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

    private static List<GitTreeEdit> puts(List<InboxMessage> messages) {
        List<GitTreeEdit> edits = new ArrayList<>();
        for (InboxMessage message : messages) {
            DocumentKey key = new DocumentKey(Inbox.COLLECTION, message.recipient() + "/" + message.id());
            edits.add(new GitTreeEdit.Put(MessageFile.path(key), MessageFile.encode(message)));
        }
        return edits;
    }

    /**
     * Tells whether the clone of a writer holds a branch.
     *
     * @param writer the writer
     * @param branch the full name of the branch
     * @return whether it exists, or the passed-on {@link GitOutcome#FAILED} when the references cannot be read
     */
    static StoreResult<Boolean> hasBranch(StoreWriter writer, String branch) {
        try {
            return StoreResult.ok(writer.repository().exactRef(branch) != null);
        } catch (IOException e) {
            return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                    "inbox: " + e.getClass().getSimpleName());
        }
    }
}
