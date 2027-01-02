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
package de.cuioss.git.document.core;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Serial;
import java.util.Objects;
import java.util.Optional;
import java.util.zip.Deflater;


import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.NullProgressMonitor;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.ObjectStream;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.PackParser;
import org.eclipse.jgit.util.NB;
import org.eclipse.jgit.util.sha1.SHA1;
import org.eclipse.jgit.util.sha1.Sha1CollisionException;

/**
 * Writes a blob from a stream and reads one back as a stream, bounded by a limit (GDR-CORE-16; checked against JGit
 * 8.0.0.202612020050-r). A blob stored whole is never held whole in memory, unless it is smaller than
 * {@link #STREAM_FILE_THRESHOLD_BYTES}; a blob stored as a pack delta is rebuilt in memory on a read (see
 * <b>Read</b>).
 * <p>
 * <b>Write.</b> {@link #write(Repository, InputStream, long, long)} takes the caller's stream with the length the
 * caller declares for it. A negative length, one above the limit, or one above {@link #MAX_BLOB_BYTES} is
 * {@link GitOutcome#REFUSED_BY_POLICY} before a byte is read. The content is stored as a pack of one object that this
 * class generates on the fly from the stream and hands to the public JGit API
 * {@code ObjectInserter.newPackParser(InputStream)} and {@code PackParser.parse}: the pack header (version 2, one
 * object), the type-and-size header of the blob for the declared length, the content deflated through one
 * {@link Deflater} in buffer-sized steps, and the SHA-1 trailer over everything before it. No thread, no temporary file
 * of its own and no {@code org.eclipse.jgit.internal} type is involved. JGit 8.0.0 {@code PackParser} streams a whole
 * blob through its digest in buffer-sized reads and verifies the pack checksum, and the parser of a repository on disk
 * ({@code ObjectDirectoryPackParser}) writes the pack into its own temporary file, which it deletes on every failure,
 * before it moves pack and index into {@code objects/pack}; the parser of an in-memory repository
 * ({@code DfsPackParser}) commits the pack, or rolls it back on a failure. The blob is therefore packed whole, so a
 * push copies it as it is. The parser's defaults stay: no object checker, no thin pack, the collision check on.
 * <p>
 * The generator counts the caller's bytes: a stream that ends before the declared length, or that holds a byte more,
 * ends the write before the pack trailer is produced, as {@link GitOutcome#REFUSED_BY_POLICY}, and the parser discards
 * what it received, so nothing is written or referenced. The generator computes the blob id while it streams
 * ({@code org.eclipse.jgit.util.sha1.SHA1}, collision detection on) and, before the trailer, asks the repository
 * whether it holds the blob ({@code ObjectReader.has(AnyObjectId)}, which reads no content); an existing blob ends the parse and its
 * id is returned, no second copy written. This mirrors JGit 8.0.0 {@code ObjectDirectoryInserter.insert}, which skips
 * an existing object by its id, and keeps the parser's collision check from opening the existing copy, which it would
 * do on the parser's own reader with the process-wide stream-file threshold (50 MiB by default) and so hold a duplicate
 * below that size in memory. Two writes of the same content racing each other may both pass the check and reach the
 * parser's collision check that way.
 * <p>
 * The collision detection needs the SHA-1 implementation JGit 8.0.0 uses by default. The setting
 * {@code core.sha1Implementation = jdkNative} of the user configuration, or the system property
 * {@code org.eclipse.jgit.util.sha1.implementation} with that value, selects {@code SHA1Native}. Its
 * {@code setDetectCollision} does nothing, so a colliding content is then not caught.
 * <p>
 * <b>Read.</b> {@link #open(ObjectReader, AnyObjectId, long)} and {@link #copy(ObjectReader, AnyObjectId, long,
 * OutputStream)} ask the size of the blob first, refuse one above the limit unopened, and open it through
 * {@link RepositoryReader#openBlob(ObjectReader, AnyObjectId, long, int)} with the stream-file threshold of the
 * caller's reader lowered to {@link #STREAM_FILE_THRESHOLD_BYTES} for that open only; no process-wide setting, such as
 * JGit's {@code WindowCacheConfig}, is changed. A loose object or a whole packed object of at least that threshold
 * streams; a deltified packed object is rebuilt in memory by JGit 8.0.0 {@code Pack.load} whatever the threshold, and
 * an object below the threshold is held whole. An exception JGit raises while the caller reads the returned stream
 * surfaces as an {@link IOException} of the stream.
 * <p>
 * A detail names the input field and the reason, never content or a path, and a failure detail names the exception
 * class only (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class BlobStreams {

    /**
     * The largest blob this class writes, in bytes: {@code Integer.MAX_VALUE - 8}, the cap of JGit 8.0.0
     * {@code PackParser.checkIfTooLarge}, which refuses any larger object in a pack even with no size limit set.
     *
     * @since 0.1
     */
    public static final long MAX_BLOB_BYTES = Integer.MAX_VALUE - 8L;

    /**
     * The stream-file threshold a read lowers the caller's reader to, in bytes: 64 KiB. A blob of at least this size
     * is opened as a stream; a smaller one is held whole.
     *
     * @since 0.1
     */
    public static final int STREAM_FILE_THRESHOLD_BYTES = 64 * 1024;

    /** The input field of the declared length. */
    private static final String LENGTH = "length";

    /** The input field of the caller's stream. */
    private static final String STREAM = "stream";

    /** The input field of the blob of a read. */
    private static final String BLOB = "blob";

    /** Creates the streams. They hold no state, so one instance may serve every repository and thread. */
    public BlobStreams() {
        // stateless
    }

    /**
     * Writes a blob from a stream of a declared length.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the blob is in the object database, written now or found there; the value is its full
     * 40-digit id;</li>
     * <li>{@link GitOutcome#REFUSED_BY_POLICY}: the declared length is negative ({@code length: negative}), larger than
     * the limit ({@code length: larger than the limit}) or than {@link #MAX_BLOB_BYTES}
     * ({@code length: larger than a blob may be}), refused before a byte is read; or the stream ends before the declared
     * length ({@code stream: shorter than the declared length}) or holds more ({@code stream: longer than the declared
     * length}), refused with nothing written;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure of the caller's stream or the object database, or a SHA-1 collision
     * JGit detects; the detail names the exception class.</li>
     * </ul>
     * The caller's stream is read, never closed.
     *
     * @param repository     the repository whose object database receives the blob
     * @param content        the content, read up to one byte past the declared length
     * @param declaredLength the length the caller declares for the content, in bytes
     * @param limit          the largest length accepted, in bytes
     * @return the full id of the blob, or the outcome that prevented it
     * @throws IllegalArgumentException if {@code limit} is negative
     * @throws NullPointerException     if an argument is {@code null}
     */
    public GitResult<String> write(Repository repository, InputStream content, long declaredLength, long limit) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(content, "content");
        if (limit < 0) {
            throw new IllegalArgumentException("limit must not be negative");
        }
        if (declaredLength < 0) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, LENGTH + ": negative");
        }
        if (declaredLength > limit) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, LENGTH + ": larger than the limit");
        }
        if (declaredLength > MAX_BLOB_BYTES) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, LENGTH + ": larger than a blob may be");
        }
        try (ObjectReader existing = repository.newObjectReader();
             ObjectInserter inserter = repository.newObjectInserter();
             PackStream pack = new PackStream(content, declaredLength, existing)) {
            PackParser parser = inserter.newPackParser(pack);
            parser.parse(NullProgressMonitor.INSTANCE);
            inserter.flush();
            return GitResult.ok(parser.getObject(0).name());
        } catch (AlreadyPresentException e) {
            return GitResult.ok(e.blobId.name());
        } catch (LengthMismatchException e) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, STREAM + ": " + e.getMessage());
        } catch (IOException | Sha1CollisionException e) {
            return GitResult.of(GitOutcome.FAILED, JGitRepositoryOperations.failureName(e));
        }
    }

    /**
     * An open blob: its id, its size and the stream of its content. The caller closes it, which closes the stream.
     *
     * @param blobId the full id of the blob
     * @param size   the size of the blob in bytes
     * @param stream the content, read through JGit's {@code ObjectStream}
     * @since 0.1
     */
    public record OpenBlob(String blobId, long size, InputStream stream) implements Closeable {

        /**
         * Checks the components.
         *
         * @param blobId the blob id
         * @param size   the size
         * @param stream the stream
         * @throws NullPointerException if a component is {@code null}
         */
        public OpenBlob {
            Objects.requireNonNull(blobId, "blobId");
            Objects.requireNonNull(stream, STREAM);
        }

        /**
         * Closes the stream.
         *
         * @throws IOException if the stream cannot be closed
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
            return "OpenBlob[blobId=" + blobId + ", size=" + size + "]";
        }
    }

    /**
     * Opens a blob of at most a limit as a stream.
     * <p>
     * The outcomes:
     * <ul>
     * <li>{@link GitOutcome#OK}: the value is the open blob, which the caller closes;</li>
     * <li>{@link GitOutcome#REFUSED_BY_POLICY} with detail {@code blob: larger than the limit}: the object under the id
     * is larger than the limit and was not opened, also when it is no blob, such as a non-empty tree with limit 0,
     * because the size is asked before the type is checked (JGit 8.0.0 {@code WindowCursor.getObjectSize} and
     * {@code DfsReader.getObjectSize} ignore the type hint);</li>
     * <li>{@link GitOutcome#NOT_FOUND} with detail {@code blob: not found}: the reader's repository holds no object
     * under the id, or one within the limit that is no blob;</li>
     * <li>{@link GitOutcome#FAILED}: an I/O failure, or an object JGit cannot open ({@code CorruptObjectException});
     * the detail names the exception class.</li>
     * </ul>
     *
     * @param reader the caller's reader, whose stream-file threshold is lowered for the open only
     * @param blob   the blob
     * @param limit  the largest blob opened, in bytes
     * @return the open blob, or the outcome that prevented it
     * @throws IllegalArgumentException if {@code limit} is negative
     * @throws NullPointerException     if an argument is {@code null}
     */
    public GitResult<OpenBlob> open(ObjectReader reader, AnyObjectId blob, long limit) {
        Objects.requireNonNull(reader, "reader");
        Objects.requireNonNull(blob, BLOB);
        try {
            Optional<ObjectStream> stream = RepositoryReader.openBlob(reader, blob, limit,
                    STREAM_FILE_THRESHOLD_BYTES);
            if (stream.isEmpty()) {
                return GitResult.of(GitOutcome.REFUSED_BY_POLICY, BLOB + ": larger than the limit");
            }
            ObjectStream opened = stream.get();
            return GitResult.ok(new OpenBlob(blob.name(), opened.getSize(), opened));
        } catch (MissingObjectException | IncorrectObjectTypeException _) {
            return GitResult.of(GitOutcome.NOT_FOUND, BLOB + ": not found");
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * Copies a blob of at most a limit into a stream, piece by piece, as {@link #open(ObjectReader, AnyObjectId, long)}
     * opens it.
     * <p>
     * The outcomes are those of {@code open}, with the number of bytes copied as the value of {@link GitOutcome#OK}, an
     * object above the limit that is no blob included, which is {@link GitOutcome#REFUSED_BY_POLICY} as there; an
     * I/O failure of the target or of the blob's stream while copying is {@link GitOutcome#FAILED}, naming the
     * exception class, with the bytes copied so far in the target. The target is written, never closed.
     *
     * @param reader the caller's reader, whose stream-file threshold is lowered for the open only
     * @param blob   the blob
     * @param limit  the largest blob copied, in bytes
     * @param target the stream the content is written to
     * @return the number of bytes copied, or the outcome that prevented the copy
     * @throws IllegalArgumentException if {@code limit} is negative
     * @throws NullPointerException     if an argument is {@code null}
     */
    public GitResult<Long> copy(ObjectReader reader, AnyObjectId blob, long limit, OutputStream target) {
        Objects.requireNonNull(target, "target");
        GitResult<OpenBlob> opened = open(reader, blob, limit);
        if (!opened.isOk()) {
            return JGitRepositoryOperations.withoutValue(opened);
        }
        try (OpenBlob open = Objects.requireNonNull(opened.value())) {
            return GitResult.ok(open.stream().transferTo(target));
        } catch (IOException e) {
            return JGitRepositoryOperations.failure(e);
        }
    }

    /**
     * The one-object pack of a blob, generated on the fly from the caller's stream: the pack header, the object header
     * of the declared length, the content deflated in buffer-sized steps and the SHA-1 trailer of the pack. It checks
     * the declared length and, before the trailer, whether the repository already holds the blob; each ends the stream
     * with one of the private exceptions below, which {@code write} maps to its outcome. The pack format is the one
     * JGit 8.0.0 {@code PackParser.readPackHeader}, {@code indexOneObject} and {@code readPackFooter} read.
     */
    static final class PackStream extends InputStream {

        /** The size of the buffers of a step. */
        private static final int STEP = 8 * 1024;

        /** The pack version written. */
        private static final int PACK_VERSION = 2;

        private final InputStream source;
        private final ObjectReader existing;
        private final SHA1 blobDigest = SHA1.newInstance().setDetectCollision(true);
        /** The pack checksum, the plain SHA-1 of the pack bytes before it, as {@code PackParser} computes it. */
        private final SHA1 packDigest = SHA1.newInstance().setDetectCollision(false);
        private final Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
        private final byte[] input = new byte[STEP];
        private final byte[] pending = new byte[STEP];
        private int pendingStart;
        private int pendingEnd;
        private long remaining;
        private State state = State.HEADER;

        private enum State {
            HEADER, CONTENT, TRAILER, DONE
        }

        /**
         * @param source   the caller's stream
         * @param length   the declared length
         * @param existing the reader that tells whether the repository already holds the blob
         */
        PackStream(InputStream source, long length, ObjectReader existing) {
            this.source = source;
            this.remaining = length;
            this.existing = existing;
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
            if (length == 0) {
                return 0;
            }
            while (pendingStart == pendingEnd) {
                if (state == State.DONE) {
                    return -1;
                }
                produce();
            }
            int count = Math.min(length, pendingEnd - pendingStart);
            System.arraycopy(pending, pendingStart, target, offset, count);
            pendingStart += count;
            return count;
        }

        @Override
        public void close() {
            deflater.close();
        }

        /** Produces the next bytes of the pack into the pending buffer; it may produce none. */
        private void produce() throws IOException {
            switch (state) {
                case HEADER -> header();
                case CONTENT -> content();
                case TRAILER -> trailer();
                case DONE -> throw new IllegalStateException("the pack is complete");
            }
        }

        /** The pack header and the object header, and the header of the blob id. */
        private void header() {
            byte[] header = new byte[12 + 10];
            System.arraycopy(Constants.PACK_SIGNATURE, 0, header, 0, 4);
            NB.encodeInt32(header, 4, PACK_VERSION);
            NB.encodeInt32(header, 8, 1);
            int end = objectHeader(header, 12, remaining);
            emit(header, end);
            blobDigest.update(Constants.encodedTypeString(Constants.OBJ_BLOB));
            blobDigest.update((byte) ' ');
            blobDigest.update(Constants.encodeASCII(remaining));
            blobDigest.update((byte) 0);
            state = State.CONTENT;
        }

        /**
         * Writes the type-and-size header of a whole object: the type in bits 4 to 6 of the first byte with the low four
         * bits of the size, then seven bits of the size per byte, each but the last with its high bit set.
         */
        private static int objectHeader(byte[] target, int start, long size) {
            int position = start;
            long rest = size >>> 4;
            int first = (Constants.OBJ_BLOB << 4) | (int) (size & 0x0f);
            target[position++] = (byte) (rest == 0 ? first : first | 0x80);
            while (rest != 0) {
                int next = (int) (rest & 0x7f);
                rest >>>= 7;
                target[position++] = (byte) (rest == 0 ? next : next | 0x80);
            }
            return position;
        }

        /** Feeds the deflater from the caller's stream and emits what it compressed. */
        private void content() throws IOException {
            if (deflater.needsInput() && !deflater.finished()) {
                if (remaining > 0) {
                    int read = source.read(input, 0, (int) Math.min(input.length, remaining));
                    if (read < 0) {
                        throw new LengthMismatchException("shorter than the declared length");
                    }
                    blobDigest.update(input, 0, read);
                    deflater.setInput(input, 0, read);
                    remaining -= read;
                } else {
                    if (source.read() >= 0) {
                        throw new LengthMismatchException("longer than the declared length");
                    }
                    deflater.finish();
                }
            }
            int compressed = deflater.deflate(pending, 0, pending.length);
            emit(pending, compressed);
            if (deflater.finished()) {
                state = State.TRAILER;
            }
        }

        /**
         * Ends the parse for a blob the repository holds, or emits the pack checksum. The lookup is the existence-only
         * {@code ObjectReader.has(AnyObjectId)}: JGit 8.0.0.202612020050-r {@code WindowCursor} and {@code DfsReader}
         * override it to look the id up in the indexes, while {@code has(AnyObjectId, int)} opens the object and would
         * load a whole packed duplicate below the stream-file threshold. The id is that of a blob header, so an object
         * under it is the blob; a colliding content is caught by the collision detection of the blob digest.
         */
        private void trailer() throws IOException {
            ObjectId blobId = blobDigest.toObjectId();
            if (existing.has(blobId)) {
                throw new AlreadyPresentException(blobId);
            }
            byte[] checksum = packDigest.digest();
            emit(checksum, checksum.length);
            state = State.DONE;
        }

        /** Makes bytes pending and adds them to the pack checksum. */
        private void emit(byte[] bytes, int length) {
            packDigest.update(bytes, 0, length);
            if (bytes != pending) {
                System.arraycopy(bytes, 0, pending, 0, length);
            }
            pendingStart = 0;
            pendingEnd = length;
        }
    }

    /**
     * The caller's stream does not hold the declared length; nothing of the pack is kept. The message is the reason of
     * the refusal, a fixed text.
     */
    private static final class LengthMismatchException extends IOException {

        @Serial
        private static final long serialVersionUID = 1L;

        LengthMismatchException(String reason) {
            super(reason);
        }
    }

    /** The repository already holds the blob; the parse ends before the trailer and nothing of the pack is kept. */
    private static final class AlreadyPresentException extends IOException {

        @Serial
        private static final long serialVersionUID = 1L;

        /** Not serialized: the exception never leaves {@code write}. */
        private final transient ObjectId blobId;

        AlreadyPresentException(ObjectId blobId) {
            super("blob already present");
            this.blobId = blobId;
        }
    }
}
