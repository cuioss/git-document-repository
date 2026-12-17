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

/**
 * The check a use of binary content applies to an upload (GDR-STORE-27): it sees the bytes while they stream into the
 * clone, such as for sniffing the format or counting, and decides at the end whether the upload is kept.
 * <p>
 * {@link Binaries#upload(java.io.InputStream, long, long, BinaryCheck)} hands every piece of the content to
 * {@link #update(byte[], int, int)} in stream order, as it is read and before it is written, and asks
 * {@link #accepted()} once the whole content was read and stored. A check that does not accept ends the upload as
 * {@link StoreOutcome#MALFORMED} with the detail {@code content: refused by the check}, and no upload reference is
 * created, so the next draft expiry collects the stored blob unless another reference reaches it. An upload with a
 * transform instead asks {@link #accepted()} once the whole content was read, before the transform, and a refusal
 * stores nothing. A check never
 * holds the content: it receives the pieces one by one, in a buffer the upload reuses, and keeps what it needs of
 * them.
 * <p>
 * A check is called on the thread of the upload, once per upload; an instance is not reused across uploads unless it
 * resets itself. An exception it throws propagates unchanged to the caller of the upload, no upload reference created.
 * <p>
 * A use that must change the content, such as scaling an image, passes a {@link Transform} instead
 * ({@link Binaries#upload(java.io.InputStream, long, long, BinaryCheck, Transform)}): a transform works in memory,
 * so the store bounds it to {@link #TRANSFORM_LIMIT_BYTES} for the content it reads and the content it returns. A use
 * whose binaries may be large, such as an attachment, declares no transform.
 *
 * @since 0.1
 */
public interface BinaryCheck {

    /**
     * The largest content a {@link Transform} reads or returns, in bytes: 1 MiB, the transform bound.
     */
    int TRANSFORM_LIMIT_BYTES = 1024 * 1024;

    /**
     * Sees a piece of the content, in stream order.
     *
     * @param buffer the buffer holding the piece; reused by the upload after this call returns
     * @param offset the offset of the piece in the buffer
     * @param length the number of bytes of the piece
     */
    void update(byte[] buffer, int offset, int length);

    /**
     * Decides, after the whole content was seen, whether the upload is kept.
     *
     * @return {@code true} to keep the upload, {@code false} to refuse it
     */
    boolean accepted();

    /**
     * Returns a check that accepts every content and looks at none.
     *
     * @return the check
     */
    static BinaryCheck none() {
        return new BinaryCheck() {

            @Override
            public void update(byte[] buffer, int offset, int length) {
                // looks at no content
            }

            @Override
            public boolean accepted() {
                return true;
            }
        };
    }

    /**
     * Changes the content of an upload in memory, within {@link #TRANSFORM_LIMIT_BYTES}.
     *
     * @since 0.1
     */
    @FunctionalInterface
    interface Transform {

        /**
         * Changes the content.
         *
         * @param content the whole content as uploaded, at most {@link #TRANSFORM_LIMIT_BYTES} bytes
         * @return the content to store; the upload refuses one longer than {@link #TRANSFORM_LIMIT_BYTES} bytes or than
         *         the limit of the upload
         */
        byte[] apply(byte[] content);
    }
}
