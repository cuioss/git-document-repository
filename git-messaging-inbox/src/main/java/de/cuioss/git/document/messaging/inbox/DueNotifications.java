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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.forms.DocumentDefinition;
import de.cuioss.git.document.forms.DocumentEntry;
import de.cuioss.git.document.forms.DocumentIndex;
import de.cuioss.git.document.forms.DocumentQuery;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Finder;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The deadlines of the documents of one repository that became due in a window (GDR-INBOX-7), for the notifications the
 * scheduler of an application sends.
 * <p>
 * The search covers what is still open when it runs: the deadlines of the current state of each document that are not
 * met. A deadline becomes due at its due instant. One the document received with a due instant already past became due
 * with the save that gave it: the commit since which the document has been in the state with the deadline applying, not
 * met and, for a deadline of a field, with the same value of that field. So every such deadline falls into exactly one
 * of two adjacent windows. A {@code review-interval} is reported at its latest occurrence in the window only.
 * <p>
 * The search knows the commits its clone has received. A save of another instance that arrives after the search, with a
 * commit time inside the window, falls into no later window. So the application fetches first, and ends the window
 * before that fetch by as much as a save may take and the clocks of its instances may differ.
 * <p>
 * A deadline that was met, or whose document left the state, before the search ran is not reported, whatever its due
 * instant. The search stores nothing and sends nothing: the application keeps the end of its last window and sends
 * through {@code Messaging.send}.
 * <p>
 * The search reads the history of every document with a due deadline that is not met. It only reads and may serve every
 * thread.
 *
 * @since 0.1
 */
public final class DueNotifications implements Finder<DueNotification, DueQuery> {

    /** The detail of a window that ends before it starts. */
    static final String INVERTED = "since: after until";

    /** The detail of a search during which a document it found was saved. */
    static final String MOVED = "documents: a match changed during the search";

    private final WorkflowDocuments documents;
    private final StoreIndex<DocumentEntry> index;
    private final Repository clone;

    /**
     * Creates the search of a repository.
     *
     * @param definitions the kinds the search covers, each with its workflow: kinds of one repository
     * @param index       the index of that repository, opened with {@link DocumentIndex#contributors(Collection)} of
     *                    the same kinds
     * @param clone       the bare clone of the writer the index reads, only read, for the history of the documents
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException for definitions {@link DocumentIndex} refuses
     */
    public DueNotifications(Collection<DocumentDefinition> definitions, StoreIndex<DocumentEntry> index, Repository clone) {
        this.documents = new WorkflowDocuments(definitions, index, clone);
        this.index = index;
        this.clone = clone;
    }

    /**
     * Returns the deadlines that became due in the window.
     *
     * @param query the window
     * @return {@link StoreOutcome#OK} with the notifications by the instant they became due and then by document;
     *         {@link StoreOutcome#MALFORMED} for a window that ends before it starts, for a kind the search does not
     *         cover, and for a document that cannot be decoded, the detail naming its key; {@link StoreOutcome#UNAVAILABLE} for a stale
     *         index, a history that cannot be read or a match saved while the search ran; never a partial list
     * @throws NullPointerException if {@code query} is {@code null}
     */
    @Override
    public StoreResult<List<DueNotification>> find(DueQuery query) {
        Objects.requireNonNull(query, "query");
        return find(query, index.view());
    }

    /**
     * Returns the deadlines that became due in the window, each dated from the commit a view holds of its document.
     *
     * @param query the window
     * @param view  the published index, read before the search: a match the search reads from a newer one is refused
     * @return the result of {@link #find(DueQuery)}
     */
    StoreResult<List<DueNotification>> find(DueQuery query, StoreIndex.View<DocumentEntry> view) {
        if (query.since().isAfter(query.until())) {
            return StoreResult.of(StoreOutcome.MALFORMED, INVERTED);
        }
        DocumentQuery due = DocumentQuery.all().withDueAtOrBefore(query.until());
        @Nullable String kind = query.kind();
        StoreResult<List<DocumentIndex.Hit>> hits = documents.find(kind == null ? due : due.withKind(kind));
        if (!hits.isOk()) {
            return Inbox.passOn(hits);
        }
        List<DueNotification> notifications = new ArrayList<>();
        for (DocumentIndex.Hit hit : Inbox.value(hits)) {
            Optional<String> commit = indexedCommit(view, hit);
            if (commit.isEmpty()) {
                return StoreResult.of(StoreOutcome.UNAVAILABLE, MOVED);
            }
            StoreResult<List<DueNotification>> found = notifications(hit, commit.get(), query);
            if (!found.isOk()) {
                return found;
            }
            notifications.addAll(Inbox.value(found));
        }
        notifications.sort(Comparator.comparing(DueNotification::becameDue).thenComparing(DueNotification::key,
                WorkflowDocuments.KEY_ORDER));
        return StoreResult.ok(List.copyOf(notifications));
    }

    /** The deadlines of one document that became due in the window. */
    private StoreResult<List<DueNotification>> notifications(DocumentIndex.Hit hit, String commit, DueQuery query) {
        DocumentHistory history = new DocumentHistory(clone, documents.entries(hit.key()), hit.key(), commit);
        List<DueNotification> notifications = new ArrayList<>();
        for (DocumentIndex.Due deadline : hit.due()) {
            StoreResult<Instant> since = history.carriedSince(hit.entry(), deadline.deadline());
            if (!since.isOk()) {
                return Inbox.passOn(since);
            }
            Instant carried = Inbox.value(since);
            Instant became = carried.isAfter(deadline.due()) ? carried : deadline.due();
            if (query.contains(became)) {
                notifications.add(new DueNotification(documents.link(hit.key()), hit.key(),
                        deadline.deadline().state(), deadline.deadline(), deadline.due(), became));
            }
        }
        return StoreResult.ok(notifications);
    }

    /**
     * The commit a match is indexed at: that of its own branch, else that of {@code main}. Empty when the index holds
     * another entry for the document than the match, so its history would be read from another version.
     */
    private static Optional<String> indexedCommit(StoreIndex.View<DocumentEntry> view, DocumentIndex.Hit hit) {
        DocumentKey key = hit.key();
        for (String source : List.of(StoreReferences.target(key), StoreReferences.MAIN)) {
            Optional<StoreIndex.SourceEntries<DocumentEntry>> read = view.sourceEntries(source, key.collection())
                    .filter(entries -> entries.entries().containsKey(key));
            if (read.isPresent()) {
                return read.filter(entries -> hit.entry().equals(entries.entries().get(key)))
                        .map(StoreIndex.SourceEntries::commitId);
            }
        }
        return Optional.empty();
    }
}
