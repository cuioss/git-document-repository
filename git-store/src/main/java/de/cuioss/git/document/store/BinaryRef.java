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

import java.util.Objects;

/**
 * The handle of one upload of a {@link StoreWriter} (GDR-STORE-27): what {@link StoreWriter#upload} returns and a
 * draft or a save step takes to put the uploaded content at a path ({@link StoreWriter#draft(Caller, DocumentKey,
 * java.util.List, java.util.Map, String)}, {@link SaveStep.Edits#binaries()}).
 * <p>
 * The handle is issued by one writer and names its upload reference {@code refs/uploads/<ulid>}
 * ({@link StoreReferences#UPLOADS}), which keeps the uploaded blob in the writer's clone until a draft or a save
 * consumes it; it carries the size of the content. It gives no access to the blob id, so a caller cannot put an
 * arbitrary object of the clone at a path through it. A writer refuses a handle another writer issued, one another
 * running draft or save holds, and one whose upload a draft or save already consumed, as
 * {@link StoreOutcome#MALFORMED}, nothing written. The handle is immutable and may be passed between threads; two
 * handles are equal only when they are the same instance.
 * {@link #toString()} renders the size only, never content, a file name or a person datum (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class BinaryRef {

    /** The uploads that issued the handle; a writer accepts only its own. */
    private final Uploads issuer;

    /** The ULID of the upload reference. */
    private final String id;

    /** The size of the uploaded content in bytes. */
    private final long size;

    /**
     * Creates the handle of an upload; only {@link Uploads} calls it.
     *
     * @param issuer the uploads of the writer that issued it
     * @param id     the ULID of the upload reference
     * @param size   the size of the content in bytes
     * @throws NullPointerException if {@code issuer} or {@code id} is {@code null}
     */
    BinaryRef(Uploads issuer, String id, long size) {
        this.issuer = Objects.requireNonNull(issuer, "issuer");
        this.id = Objects.requireNonNull(id, "id");
        this.size = size;
    }

    /**
     * Returns the size of the uploaded content.
     *
     * @return the size in bytes
     */
    public long size() {
        return size;
    }

    /**
     * Tells whether the handle was issued by the given uploads.
     *
     * @param uploads the uploads of a writer
     * @return whether that writer issued the handle
     */
    boolean issuedBy(Uploads uploads) {
        return issuer == uploads;
    }

    /**
     * Returns the ULID of the upload reference.
     *
     * @return the ULID
     */
    String id() {
        return id;
    }

    /**
     * Renders the size only.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "BinaryRef[size=" + size + "]";
    }
}
