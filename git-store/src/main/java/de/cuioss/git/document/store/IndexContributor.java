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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import org.jspecify.annotations.Nullable;

/**
 * The contribution of a consumer to the in-memory index of a repository (GDR-STORE-9): for one document or entry, the
 * value the index keeps for it.
 * <p>
 * A contributor is registered per {@link DocumentCollection} when a {@link StoreIndex} is opened. The index calls it for
 * every document of that collection it reads, with the key, the source reference the document was read from and the
 * document's files ({@link DocumentPaths}) that the contributor reads ({@link #reads}); the index keeps only the value
 * the contributor returns, never the files.
 * A contributor that returns {@code null} leaves the document out of the index. A contributor throws nothing; the
 * index catches nothing around the call.
 * <p>
 * An exception it throws during the refresh of an index, from {@link #contribute} or from {@link #reads}, reaches the
 * caller of the refreshing operation: the save, finalize or fetch whose refresh called it, which keeps what it pushed
 * or mirrored and still calls every other index. It reaches that caller once for the commit the source of the
 * document is at, and again with every new commit of that source the contributor throws at (below). The operation in
 * which a document fails for the first time calls no listener; one in which a document fails again that the index
 * holds a failure of calls the listeners before the exception reaches its caller (GDR-STORE-10). When the contributor
 * of an index called before threw in the same operation, the exception
 * reaches the caller kept as suppressed, reachable from that earlier exception unless that one was created with
 * suppression disabled ({@link Throwable#Throwable(String, Throwable, boolean, boolean)}), which drops what
 * {@link Throwable#addSuppressed} adds; one instance thrown by both can instead
 * reach it as the cause of an {@link IllegalArgumentException} ({@link StoreIndex}). The index keeps its previous
 * entries for that refresh and is marked stale, and it records the document the exception was thrown for, on its
 * source, with its content and the commit the source was read at. The next save, finalize or fetch of the writer
 * refreshes the index again, also one that moves nothing, and does not pass that document to the contributor again
 * while its content on that source is unchanged and the source is at that commit: the document keeps its previous
 * entry, or stays out of the index when it is new, and every refresh that skips it logs {@code GIT_STORE-117} with the
 * alias, the source and the key of the document.
 * A refresh ends at the first document whose contributor throws, so each failing document costs one operation: with
 * several, every other document is indexed once each of them was recorded, one per operation.
 * <p>
 * A failed document is retried when its source moves: the first refresh that reads the source at another commit passes
 * the document to the contributor again, once, also when that commit leaves the files of the document as they were. A
 * contributor that completes then gives the document its entry; one that throws again ends that refresh as the first
 * failure did, at the cost of one operation, and the document is skipped until the source moves once more: a
 * contributor that throws for a document for good costs one operation per commit of that source, and while every
 * operation moves that source the index keeps the state it published last, until an operation leaves the source where
 * it is. A refresh
 * that reads the source at a commit at which the document has other content than recorded, or none, drops the record;
 * from then on the document is passed again whenever a refresh finds it changed against the indexed commit, also when
 * it changed back to the content it failed with. The same content on another source, for example after the document is
 * finalized onto {@code main}, is passed once more. On a periodic fetch the exception reaches the caller's executor
 * and ends that schedule ({@link StoreSchedules#fetchPeriodically}).
 * <p>
 * The opening of an index and a snapshot still propagate the exception each time: {@link StoreIndex#open} closes the
 * index it began before the exception leaves, so a new opening passes the document again, and
 * {@link StoreIndex#snapshot(String)} passes every document of the version or commit, leaving none out.
 * <p>
 * A contributor is called on the thread that refreshes the index, one document after the other, under the lock of the
 * index, after the operation that moved the references released the locks of the clone. Every refresh, snapshot and
 * open of the index waits while it runs, and the save, finalize or fetch that triggered the refresh returns to its
 * caller only afterwards, so a contributor is expected to return within milliseconds per document: it decodes the
 * files it is given and calls no remote service. It must not block on the store; a call into the writer that would
 * wait for a lock the calling thread holds, such as {@link StoreWriter#expireDrafts} from a thread under the shared
 * side of the clone's maintenance lock, is refused with {@link StoreOutcome#REFUSED} instead of a deadlock. A contributor
 * that calls the writer waits for another thread's save, finalize or fetch to release the transport lock; a save step or
 * an anchor provider that calls {@link StoreIndex#snapshot(String)} or opens an index is refused, so that wait cannot
 * close a cycle. A save, finalize or fetch a contributor makes through the writer of its index never waits for a
 * {@link CommitListener} of that writer: a move it brings is handed to a listener whose subscription is free, and is
 * left to the thread that holds the subscription otherwise, since that listener may wait for the lock of the index
 * with an operation of its own. That covers the index lock of this clone, which the indexes of every writer open on
 * it share: an operation a contributor
 * makes through a writer of another clone waits for a subscription of that writer like an operation of any other
 * thread, so a listener of that writer must not wait for this index in turn.
 *
 * @param <E> the type of the entry value
 * @since 0.1
 */
@FunctionalInterface
public interface IndexContributor<E> {

    /**
     * Returns the entry value of one document.
     *
     * @param document the document as read from its source reference
     * @return the entry value the index keeps, or {@code null} to leave the document out
     */
    @Nullable
    E contribute(Document document);

    /**
     * Tells whether the index reads a file of a document for this contributor. Every file the contributor reads is
     * read whole into memory before {@link #contribute} is called, each bounded at 16 MiB; a file above that bound and a
     * path that is no regular file, such as a symbolic link, are told without their content
     * ({@link Document#withheld()}). A contributor answers
     * {@code false} for the files it never decodes, such as an attached binary, so the index does not open them. A
     * file left unread is missing from {@link Document#files()} and from {@link Document#withheld()} and still counts
     * as content of the document: a changed blob id of it passes the document to the contributor again.
     * <p>
     * The answer depends on the path only and is the same on every call. The method throws nothing; an exception it
     * throws during a refresh is held to the document like one of {@link #contribute}.
     *
     * @param path the repository-relative path of a file of a document of the contributor's collection
     * @return whether the content of the file is handed to {@link #contribute}; {@code true} by default
     */
    default boolean reads(String path) {
        return true;
    }

    /**
     * One document or entry as the index read it.
     *
     * @param key      the key of the document or entry
     * @param source   the full name of the reference, or the full commit id of a snapshot, the document was read from
     * @param files    the content of the files of the document the contributor reads ({@link IndexContributor#reads}),
     *                 by repository-relative path, in the order of the tree
     * @param withheld the repository-relative paths the contributor reads whose content the index does not hand over, in
     *                 the order of the tree: a file above 16 MiB, and an entry that is no regular file, such as a
     *                 symbolic link. Such a path is there, so a contributor must not take it for absent
     * @since 0.1
     */
    record Document(DocumentKey key, String source, Map<String, byte[]> files, Set<String> withheld) {

        /**
         * Checks the components and copies the files and the paths.
         *
         * @param key      the key
         * @param source   the source
         * @param files    the files
         * @param withheld the paths without their content
         * @throws NullPointerException if a component, a path or a content is {@code null}
         */
        public Document {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(source, "source");
            files = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(files, "files")));
            files.forEach((path, content) -> {
                Objects.requireNonNull(path, "path");
                Objects.requireNonNull(content, "content");
            });
            withheld = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(withheld, "withheld")));
            withheld.forEach(path -> Objects.requireNonNull(path, "path"));
        }

        /**
         * Creates a document whose every file the contributor reads is handed over.
         *
         * @param key    the key
         * @param source the source
         * @param files  the files
         * @throws NullPointerException if an argument, a path or a content is {@code null}
         */
        public Document(DocumentKey key, String source, Map<String, byte[]> files) {
            this(key, source, files, Set.of());
        }

        /**
         * Renders the key, the source and the numbers of paths only, never a path or a content (GDR-NFR-3).
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "Document[key=" + key + ", source=" + source + ", files=" + files.size() + ", withheld="
                    + withheld.size() + "]";
        }
    }
}
