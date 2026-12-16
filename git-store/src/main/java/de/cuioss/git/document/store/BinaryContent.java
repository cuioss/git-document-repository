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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;


import de.cuioss.git.document.core.BlobStreams;
import org.eclipse.jgit.lib.ObjectReader;

/**
 * The open content of one file of a document, read as a stream (GDR-STORE-27): what {@link StoreWriter#open} returns.
 * <p>
 * The content is read piece by piece from the clone's object database through {@link BlobStreams#open} of
 * {@code git-core}, never held whole in memory for a blob of at least {@link BlobStreams#STREAM_FILE_THRESHOLD_BYTES}
 * stored whole; JGit 7.8.1 still rebuilds a blob stored as a delta in memory ({@code Pack.load}). The caller closes
 * the content, which releases the stream and the object reader it was opened on; one that is never closed keeps them.
 * The content stays readable while the writer works on: a garbage collection that repacks the clone meanwhile leaves
 * the pack the reader opened readable through it. It is confined to the thread that reads it.
 * <p>
 * {@link #id()} is the blob id of the content: it changes exactly when the content changes, so it serves as an entity
 * tag of a download. {@link #toString()} renders the id and the size only, never content.
 *
 * @since 0.1
 */
public final class BinaryContent implements AutoCloseable {

    private final ObjectReader reader;
    private final BlobStreams.OpenBlob blob;

    /**
     * Holds an open blob with the reader it was opened on; only {@link StoreWriter#open} calls it.
     *
     * @param reader the reader, closed with the content
     * @param blob   the open blob
     * @throws NullPointerException if an argument is {@code null}
     */
    BinaryContent(ObjectReader reader, BlobStreams.OpenBlob blob) {
        this.reader = Objects.requireNonNull(reader, "reader");
        this.blob = Objects.requireNonNull(blob, "blob");
    }

    /**
     * Returns the size of the content.
     *
     * @return the size in bytes
     */
    public long size() {
        return blob.size();
    }

    /**
     * Returns the full blob id of the content, stable for one content and usable as an entity tag.
     *
     * @return the 40-digit lower-case hexadecimal id
     */
    public String id() {
        return blob.blobId();
    }

    /**
     * Returns the stream of the content. It is the one stream of this content: read it once, then close the content.
     * An exception JGit raises while it is read surfaces as an {@link IOException} of the stream.
     *
     * @return the stream
     */
    public InputStream stream() {
        return blob.stream();
    }

    /**
     * Copies the rest of the content into a stream, piece by piece; the target is written, never closed.
     *
     * @param target the stream the content is written to
     * @return the number of bytes copied
     * @throws IOException          if the content cannot be read or the target cannot be written; the bytes copied so
     *                              far are in the target
     * @throws NullPointerException if {@code target} is {@code null}
     */
    public long transferTo(OutputStream target) throws IOException {
        return blob.stream().transferTo(Objects.requireNonNull(target, "target"));
    }

    /**
     * Closes the stream and releases the reader it was opened on; a second call has no further effect.
     *
     * @throws IOException if the stream cannot be closed; the reader is released all the same
     */
    @Override
    public void close() throws IOException {
        try (reader) {
            blob.close();
        }
    }

    /**
     * Renders the id and the size, never content.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "BinaryContent[id=" + id() + ", size=" + size() + "]";
    }
}
