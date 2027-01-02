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
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.forms.Deadline;
import de.cuioss.git.document.forms.DocumentEntry;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.IndexContributor;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The versions of one document in the history of its branch, newest first, each read into the entry the index would hold
 * of it (GDR-INBOX-7). Versions are read when they are asked for and kept for the other deadlines of the document. A
 * history serves one search.
 */
final class DocumentHistory {

    /** The most bytes of a file, the bound of the index (GDR-STORE-21). */
    private static final int MAX_FILE_BYTES = 16 * 1024 * 1024;

    /** The commits read first; a longer run of versions doubles the number. */
    private static final int FIRST_PAGE = 16;

    private final RepositoryReader reader = new RepositoryReader();
    private final Repository clone;
    private final WorkflowDocuments.Entries kind;
    private final DocumentKey key;
    private final String commitId;
    private final List<Version> versions = new ArrayList<>();
    private List<GitCommitInfo> commits = List.of();
    private int limit;

    /**
     * A version of the document.
     *
     * @param committedAt the time of its commit
     * @param entry       its entry, or {@code null} for a commit that removed the document
     */
    private record Version(Instant committedAt, @Nullable DocumentEntry entry) {
    }

    /**
     * Creates the history.
     *
     * @param clone    the bare clone, only read
     * @param kind     the kind of the document
     * @param key      the document
     * @param commitId the commit the document is indexed at
     */
    DocumentHistory(Repository clone, WorkflowDocuments.Entries kind, DocumentKey key, String commitId) {
        this.clone = clone;
        this.kind = kind;
        this.key = key;
        this.commitId = commitId;
    }

    /**
     * The commit time since which the document has carried a deadline of its current state unchanged: the oldest of the
     * newest unbroken run of versions in that state, with the deadline applying, not met and, for a deadline of a field,
     * with the same value of that field. A version that cannot be decoded neither ends the run nor dates it: a search made
     * while it was the current one had no answer.
     *
     * @param current  the entry of the document the deadline was found due for
     * @param deadline the deadline
     * @return {@link StoreOutcome#OK} with the instant, or {@link StoreOutcome#UNAVAILABLE} for a history that
     *         cannot be read or does not hold the current entry
     */
    StoreResult<Instant> carriedSince(DocumentEntry current, Deadline deadline) {
        int position = kind.definition().stages().deadlines().indexOf(deadline);
        @Nullable Instant since = null;
        try {
            for (int number = 0;;number++) {
                Optional<Version> found = version(number);
                if (found.isEmpty()) {
                    return since == null ? unreadable(key) : StoreResult.ok(since);
                }
                Version version = found.get();
                if (carries(version.entry(), current, position)) {
                    since = version.committedAt();
                } else if (since != null && !isUnreadable(version.entry())) {
                    return StoreResult.ok(since);
                }
                // else a version newer than the one the search read, or one that says nothing about the deadline
            }
        } catch (IOException _) {
            return unreadable(key);
        }
    }

    private static boolean isUnreadable(@Nullable DocumentEntry entry) {
        return entry != null && !entry.isReadable();
    }

    private boolean carries(@Nullable DocumentEntry entry, DocumentEntry current, int position) {
        if (entry == null || !entry.isReadable() || !Objects.equals(entry.state(), current.state()) || entry.notHolding().contains(position)
                || entry.met().contains(position)) {
            return false;
        }
        return switch (kind.definition().stages().deadlines().get(position).rule()) {
            case Deadline.DateField(var field) -> sameField(entry, current, field);
            case Deadline.FieldOffset(var field, var _) -> sameField(entry, current, field);
            case Deadline.Within _, Deadline.ReviewInterval _ -> true;
        };
    }

    private static boolean sameField(DocumentEntry entry, DocumentEntry current, String field) {
        return Objects.equals(entry.deadlineFields().get(field), current.deadlineFields().get(field));
    }

    /** The version with a number, the newest having 0; empty behind the oldest. */
    private Optional<Version> version(int number) throws IOException {
        while (number >= commits.size() && (limit == 0 || commits.size() == limit)) {
            limit = limit == 0 ? FIRST_PAGE : Math.multiplyExact(limit, 2);
            commits = value(reader.history(clone, commitId, directory(), limit));
        }
        if (number >= commits.size()) {
            return Optional.empty();
        }
        if (number == versions.size()) {
            GitCommitInfo commit = commits.get(number);
            versions.add(new Version(commit.committedAt(), entry(commit.id())));
        }
        return Optional.of(versions.get(number));
    }

    private String directory() {
        return key.collection().directory() + "/" + key.id();
    }

    /**
     * The entry the contributor of the kind builds from the files of a commit, which are handed to it as the index
     * hands them: a path that is no regular file and a file above the bound are told without their content.
     */
    private @Nullable DocumentEntry entry(String commit) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        Set<String> withheld = new LinkedHashSet<>();
        try (ObjectReader objects = clone.newObjectReader()) {
            for (RepositoryReader.SnapshotFile file : value(reader.snapshot(clone, commit, directory())).files()) {
                if (!kind.contributor().reads(file.path())) {
                    continue;
                }
                Optional<byte[]> content = file.kind().isFile()
                        ? RepositoryReader.readBlob(objects, ObjectId.fromString(file.blobId()), MAX_FILE_BYTES)
                        : Optional.empty();
                content.ifPresentOrElse(bytes -> files.put(file.path(), bytes), () -> withheld.add(file.path()));
            }
        }
        return kind.contributor().contribute(new IndexContributor.Document(key, commit, files, withheld));
    }

    private static <V> V value(GitResult<V> read) throws IOException {
        if (!read.isOk()) {
            throw new IOException("the clone cannot be read: " + read.outcome());
        }
        return Objects.requireNonNull(read.value(), "a success carries its value");
    }

    /** The result of a document whose history cannot be read. */
    static <V> StoreResult<V> unreadable(DocumentKey key) {
        return StoreResult.of(StoreOutcome.UNAVAILABLE, detail(key) + "the history cannot be read");
    }

    private static String detail(DocumentKey key) {
        return "documents: " + key.collection().name() + "/" + key.id() + ": ";
    }
}
