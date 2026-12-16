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

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;


import de.cuioss.git.document.core.BlobStreams;
import de.cuioss.git.document.core.GitResult;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The open content of one file of a document, read as a stream (GDR-STORE-27): what {@link StoreWriter#open} returns.
 * <p>
 * The content is read piece by piece from the clone's object database through {@link BlobStreams#open} of
 * {@code git-core}, never held whole in memory for a blob of at least {@link BlobStreams#STREAM_FILE_THRESHOLD_BYTES}
 * stored whole; JGit 7.8.1 still rebuilds a blob stored as a delta in memory ({@code Pack.load}). The caller closes
 * the content, which releases the stream and the object reader it was opened on; one that is never closed keeps them.
 * It is confined to the thread that reads it.
 * <p>
 * The content stays readable while the writer works on, and no maintenance lock is held while the caller reads it, so
 * an open content never keeps {@link StoreWriter#expireDrafts} from running. A garbage collection of the expiry that
 * repacks the clone meanwhile closes and deletes the pack the stream reads from (JGit 7.8.1.202611041320-r
 * {@code GC.deleteOldPacks}), and the next read of the stream fails with an {@link IOException}. The content then
 * reopens the blob by its id on a new object reader, under the shared side of the maintenance lock for the reopen
 * only, skips to the position read so far and goes on reading; the skip reads the content again piece by piece,
 * never whole. A blob is identified by its content, so the bytes read after the reopen continue the same content. A
 * blob no reference reaches any more, such as one of a draft the expiry deleted, is removed by that collection: the
 * reopen does not find it, and the read fails with the {@link IOException} of the deleted pack, never with wrong or
 * short bytes. One read reopens the blob at most three times before it fails with the last {@link IOException}.
 * <p>
 * {@link #id()} is the blob id of the content: it changes exactly when the content changes, so it serves as an entity
 * tag of a download. {@link #toString()} renders the id and the size only, never content.
 *
 * @since 0.1
 */
public final class BinaryContent implements AutoCloseable {

    /** The reopens one read of the stream tries before it fails. */
    private static final int REOPENS = 3;

    private final Repository repository;
    private final RepositoryGuard guard;
    private final long limit;
    private final String blobId;
    private final long size;
    private final Resuming stream;

    /**
     * Holds an open blob with the reader it was opened on; only {@link CloneWrites#open} calls it.
     *
     * @param repository the clone, from which the blob is reopened
     * @param guard      the guard of the clone, whose shared side a reopen takes
     * @param limit      the limit the blob was opened with
     * @param reader     the reader, closed with the content
     * @param blob       the open blob
     * @throws NullPointerException if an argument is {@code null}
     */
    BinaryContent(Repository repository, RepositoryGuard guard, long limit, ObjectReader reader,
            BlobStreams.OpenBlob blob) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.guard = Objects.requireNonNull(guard, "guard");
        this.limit = limit;
        Objects.requireNonNull(reader, "reader");
        Objects.requireNonNull(blob, "blob");
        this.blobId = blob.blobId();
        this.size = blob.size();
        this.stream = new Resuming(reader, blob);
    }

    /**
     * Returns the size of the content.
     *
     * @return the size in bytes
     */
    public long size() {
        return size;
    }

    /**
     * Returns the full blob id of the content, stable for one content and usable as an entity tag.
     *
     * @return the 40-digit lower-case hexadecimal id
     */
    public String id() {
        return blobId;
    }

    /**
     * Returns the stream of the content. It is the one stream of this content: read it once, then close the content.
     * An exception JGit raises while it is read surfaces as an {@link IOException} of the stream; a read across a
     * repack reopens the blob as the class describes.
     *
     * @return the stream
     */
    public InputStream stream() {
        return stream;
    }

    /**
     * Copies the rest of the content into a stream, piece by piece; the target is written, never closed. A copy across
     * a repack reopens the blob as the class describes.
     *
     * @param target the stream the content is written to
     * @return the number of bytes copied
     * @throws IOException          if the content cannot be read or the target cannot be written; the bytes copied so
     *                              far are in the target
     * @throws NullPointerException if {@code target} is {@code null}
     */
    public long transferTo(OutputStream target) throws IOException {
        return stream.transferTo(Objects.requireNonNull(target, "target"));
    }

    /**
     * Closes the stream and releases the reader it was opened on; a second call has no further effect. A read of the
     * closed content fails with an {@link IOException}.
     *
     * @throws IOException if the stream cannot be closed; the reader is released all the same
     */
    @Override
    public void close() throws IOException {
        stream.close();
    }

    /**
     * Renders the id and the size, never content.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "BinaryContent[id=" + blobId + ", size=" + size + "]";
    }

    /** An open blob with the reader it was opened on; closing it releases both. */
    private record Source(ObjectReader reader, BlobStreams.OpenBlob blob) implements Closeable {

        @Override
        public void close() throws IOException {
            try (reader) {
                blob.close();
            }
        }
    }

    /**
     * The stream of the content: it counts the bytes read and, when a read of the current source fails, reopens the
     * blob by its id and skips to that count before it reads again.
     */
    private final class Resuming extends InputStream {

        private Source source;
        private long position;
        private boolean skipPending;
        private boolean closed;

        Resuming(ObjectReader reader, BlobStreams.OpenBlob blob) {
            this.source = new Source(reader, blob);
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            int read = read(one, 0, 1);
            return read < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, target.length);
            if (closed) {
                // without this, the failed read of the closed source would reopen the blob on a reader nobody closes
                throw new IOException("the content is closed");
            }
            if (length == 0) {
                return 0;
            }
            int reopens = 0;
            while (true) {
                try {
                    InputStream current = source.blob().stream();
                    if (skipPending) {
                        // reads the content again piece by piece; one that ends before the position is an EOFException
                        current.skipNBytes(position);
                        skipPending = false;
                    }
                    int read = current.read(target, offset, length);
                    if (read > 0) {
                        position += read;
                    }
                    return read;
                } catch (IOException failure) {
                    if (reopens++ == REOPENS) {
                        throw failure;
                    }
                    reopen(failure);
                }
            }
        }

        /**
         * Replaces the failed source by the blob reopened on a new reader, to be positioned after the bytes read so far
         * before the next read; throws the failure when the blob cannot be reopened, such as one the collection
         * removed.
         */
        private void reopen(IOException failure) throws IOException {
            try {
                source.close();
            } catch (IOException closing) {
                failure.addSuppressed(closing);
            }
            @Nullable Source reopened = guard.shared(this::openAgain);
            if (reopened == null) {
                throw failure;
            }
            source = reopened;
            skipPending = position > 0;
        }

        /** Opens the blob on a new reader, or returns {@code null} when it cannot be opened. */
        private @Nullable Source openAgain() {
            ObjectReader fresh = repository.newObjectReader();
            GitResult<BlobStreams.OpenBlob> opened = new BlobStreams().open(fresh, ObjectId.fromString(blobId), limit);
            if (!opened.isOk()) {
                fresh.close();
                return null;
            }
            return new Source(fresh, Objects.requireNonNull(opened.value()));
        }

        @Override
        public void close() throws IOException {
            if (!closed) {
                closed = true;
                source.close();
            }
        }
    }
}
