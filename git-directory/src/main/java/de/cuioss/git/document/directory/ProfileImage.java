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
package de.cuioss.git.document.directory;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.BinaryCheck;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The check of the profile image of a person entry (GDR-DIR-17): an own reader of the three accepted formats, with no
 * image library and no re-encoding.
 * <p>
 * The format is detected by its signature: PNG ({@code 89 50 4E 47 0D 0A 1A 0A}), JPEG ({@code FF D8 FF}) and WebP
 * ({@code RIFF}, a size, {@code WEBP}). Every other content, SVG among it, is refused. An image of more than
 * {@value #MAX_BYTES} bytes is refused, and so is one whose width or height, read from its header, lies above
 * {@value #MAX_DIMENSION} pixels: from the chunk {@code IHDR} of a PNG, the frame header {@code SOFn} of a JPEG and the
 * chunk {@code VP8}, {@code VP8L} or {@code VP8X} of a WebP. A structure the reader cannot follow, a header that is
 * forged or a file that is truncated, is refused as well, never passed through.
 * <p>
 * The metadata is removed losslessly in memory: whole segments and chunks are dropped. Beyond them only the fill bytes
 * in front of a JPEG marker between segments go, those within the scan data stay, and in a WebP the size of the
 * container and the flags follow the removal. Of a
 * JPEG every {@code APPn} segment other than the JFIF {@code APP0} the decoding needs and every {@code COM} segment,
 * before the first scan, between scans and after the last, and every byte after the {@code EOI} that ends the primary
 * image, a second image appended there among them; of a PNG the chunks {@code tEXt}, {@code zTXt}, {@code iTXt} and
 * {@code eXIf}, and every byte after {@code IEND}; of a WebP the chunks {@code EXIF} and {@code XMP }, with the size of
 * the {@code RIFF} container and the metadata flags of {@code VP8X} fixed. Every other segment and chunk, the image
 * data among them, is kept byte for byte: of a JPEG the scans with their entropy-coded data and restart markers, and
 * the tables {@code DHT}, {@code DQT}, {@code DRI} and {@code DNL} between them.
 * <p>
 * Every refusal is a {@link StoreOutcome#MALFORMED} result whose detail names the rule, never a byte of the image; no
 * method throws for a content it reads.
 */
final class ProfileImage {

    /** The largest profile image, in bytes: 256 KiB. */
    static final int MAX_BYTES = 256 * 1024;

    /** The largest width and height of a profile image, in pixels. */
    static final int MAX_DIMENSION = 4096;

    /** The detail of a content that is neither PNG nor JPEG nor WebP, SVG among it. */
    static final String NOT_AN_IMAGE = "image: not PNG, JPEG or WebP";

    /** The detail of an image larger than {@value #MAX_BYTES} bytes. */
    static final String TOO_LARGE = "image: larger than " + MAX_BYTES + " bytes";

    /** The detail of an image wider or higher than {@value #MAX_DIMENSION} pixels. */
    static final String TOO_WIDE = "image: width or height above " + MAX_DIMENSION + " pixels";

    /** The detail of an image whose structure cannot be followed: a forged header or a truncated file. */
    static final String UNREADABLE = "image: header not readable";

    /** The signature of a PNG. */
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    /** The chunks of a PNG that hold metadata. */
    private static final Set<String> PNG_METADATA = Set.of("tEXt", "zTXt", "iTXt", "eXIf");

    /** The chunks of a WebP that hold metadata. */
    private static final Set<String> WEBP_METADATA = Set.of("EXIF", "XMP ");

    /** The flags of {@code VP8X} that announce an {@code EXIF} and an {@code XMP } chunk. */
    private static final int VP8X_METADATA_FLAGS = 0x08 | 0x04;

    /** The length of the head the upload check looks at, enough for every signature. */
    private static final int HEAD_BYTES = 12;

    private ProfileImage() {
    }

    /**
     * The accepted formats of a profile image; the id is the value of {@code image.format} in an entry and the
     * extension of the image file {@code persons/<pseudonym>.<id>}.
     */
    enum Format {

        /** Portable Network Graphics. */
        PNG("png"),

        /** JPEG with JFIF or without an application segment. */
        JPEG("jpeg"),

        /** WebP, lossy, lossless or extended. */
        WEBP("webp");

        private final String id;

        Format(String id) {
            this.id = id;
        }

        /**
         * Returns the id of the format.
         *
         * @return the value of {@code image.format} and the extension of the image file
         */
        String id() {
            return id;
        }

        /**
         * Returns the format of an id.
         *
         * @param id the value of {@code image.format}
         * @return the format, or empty for an id no accepted format has
         */
        static Optional<Format> of(String id) {
            return Arrays.stream(values()).filter(format -> format.id.equals(id)).findFirst();
        }
    }

    /**
     * An accepted image with its metadata removed.
     *
     * @param format  the detected format
     * @param content the image without its metadata
     */
    record Checked(Format format, byte[] content) {

        /**
         * Checks and copies the components.
         *
         * @param format  the format
         * @param content the content
         * @throws NullPointerException if a component is {@code null}
         */
        Checked {
            Objects.requireNonNull(format, "format");
            content = Objects.requireNonNull(content, "content").clone();
        }

        /**
         * Returns a copy of the content.
         *
         * @return the image without its metadata
         */
        @Override
        public byte[] content() {
            return content.clone();
        }

        /**
         * Compares the format and the content by value.
         *
         * @param other the object to compare with
         * @return whether {@code other} holds the same format and content
         */
        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Checked(Format otherFormat, byte[] otherContent) && format == otherFormat
                    && Arrays.equals(content, otherContent);
        }

        /**
         * Computes the hash code from the format and the content.
         *
         * @return the hash code
         */
        @Override
        public int hashCode() {
            return 31 * format.hashCode() + Arrays.hashCode(content);
        }

        /**
         * Renders the format and the length, never the content.
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "Checked[format=" + format + ", length=" + content.length + "]";
        }
    }

    /**
     * Returns the path of the image file of a pseudonym in a format.
     *
     * @param pseudonym the pseudonym
     * @param format    the format
     * @return {@code persons/<pseudonym>.<id of the format>}
     */
    static String path(String pseudonym, Format format) {
        return PersonIndex.PERSONS + pseudonym + "." + format.id();
    }

    /**
     * Checks an image and removes its metadata.
     *
     * @param image the content as uploaded
     * @return {@link StoreOutcome#OK} with the format and the content without metadata; {@link StoreOutcome#MALFORMED}
     *         with the detail {@value #TOO_LARGE}, {@value #NOT_AN_IMAGE}, {@value #TOO_WIDE} or {@value #UNREADABLE}
     * @throws NullPointerException if {@code image} is {@code null}
     */
    static StoreResult<Checked> check(byte[] image) {
        Objects.requireNonNull(image, "image");
        if (image.length > MAX_BYTES) {
            return StoreResult.of(StoreOutcome.MALFORMED, TOO_LARGE);
        }
        Optional<Format> format = detect(image, image.length);
        if (format.isEmpty()) {
            return StoreResult.of(StoreOutcome.MALFORMED, NOT_AN_IMAGE);
        }
        try {
            byte[] stripped = switch (format.get()) {
                case PNG -> png(image);
                case JPEG -> jpeg(image);
                case WEBP -> webp(image);
            };
            return StoreResult.ok(new Checked(format.get(), stripped));
        } catch (Refused refused) {
            return StoreResult.of(StoreOutcome.MALFORMED, refused.getMessage());
        }
    }

    /**
     * Returns the check of the upload of a checked image: it looks at the first bytes of the content as they stream
     * into the clone and accepts the upload only when they carry the signature of the format, so no other content is
     * stored as the image.
     *
     * @param format the format of the checked image
     * @return a new check, for one upload
     * @throws NullPointerException if {@code format} is {@code null}
     */
    static BinaryCheck uploadCheck(Format format) {
        Objects.requireNonNull(format, "format");
        return new BinaryCheck() {

            private final byte[] head = new byte[HEAD_BYTES];
            private int seen;

            @Override
            public void update(byte[] buffer, int offset, int length) {
                int taken = Math.min(length, HEAD_BYTES - seen);
                if (taken > 0) {
                    System.arraycopy(buffer, offset, head, seen, taken);
                    seen += taken;
                }
            }

            @Override
            public boolean accepted() {
                return detect(head, seen).filter(format::equals).isPresent();
            }
        };
    }

    /** Detects the format of a content by its signature, looking at its first {@code length} bytes only. */
    private static Optional<Format> detect(byte[] content, int length) {
        if (length >= PNG_SIGNATURE.length
                && Arrays.equals(content, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length)) {
            return Optional.of(Format.PNG);
        }
        if (length >= 3 && (content[0] & 0xff) == 0xFF && (content[1] & 0xff) == 0xD8 && (content[2] & 0xff) == 0xFF) {
            return Optional.of(Format.JPEG);
        }
        if (length >= HEAD_BYTES && "RIFF".equals(ascii(content, 0)) && "WEBP".equals(ascii(content, 8))) {
            return Optional.of(Format.WEBP);
        }
        return Optional.empty();
    }

    /**
     * Reads a PNG: the first chunk is {@code IHDR} with the dimensions, every chunk is walked up to {@code IEND}, and
     * the metadata chunks are dropped. Bytes after {@code IEND} belong to no chunk and are dropped as well.
     */
    private static byte[] png(byte[] image) {
        var out = new ByteArrayOutputStream(image.length);
        out.write(image, 0, PNG_SIGNATURE.length);
        int position = PNG_SIGNATURE.length;
        boolean first = true;
        while (true) {
            long length = u32be(image, position);
            String type = chunkType(image, position + 4);
            // length, type, data and CRC
            long end = position + 12L + length;
            if (end > image.length) {
                throw new Refused(UNREADABLE);
            }
            if (first) {
                if (!"IHDR".equals(type) || length != 13) {
                    throw new Refused(UNREADABLE);
                }
                dimensions(u32be(image, position + 8), u32be(image, position + 12));
                first = false;
            }
            if (!PNG_METADATA.contains(type)) {
                out.write(image, position, (int) (end - position));
            }
            if ("IEND".equals(type)) {
                return out.toByteArray();
            }
            position = (int) end;
        }
    }

    /**
     * Reads a JPEG: the whole primary image is walked, from {@code SOI} to its first {@code EOI}. A frame header
     * {@code SOFn} gives the dimensions. After the header of every {@code SOS} the entropy-coded data are copied up to
     * the next marker, an {@code FF} followed by a byte that is not {@code 00}, not {@code D0} to {@code D7} and not
     * {@code FF}, and the walk of segments goes on, so further scans and the tables between them are kept. Every
     * {@code APPn} other than the JFIF {@code APP0} and every {@code COM} segment is dropped wherever it stands, and
     * every byte after the {@code EOI} is dropped; an {@code EOI} must be reached after at least one scan.
     */
    private static byte[] jpeg(byte[] image) {
        var out = new ByteArrayOutputStream(image.length);
        out.write(0xFF);
        out.write(0xD8);
        int position = 2;
        boolean frame = false;
        boolean scan = false;
        while (true) {
            if (u8(image, position) != 0xFF) {
                throw new Refused(UNREADABLE);
            }
            // fill bytes before a marker carry nothing
            while (u8(image, position) == 0xFF) {
                position++;
            }
            int marker = u8(image, position);
            position++;
            if (marker == 0xD9) {
                if (!scan) {
                    // the end before any scan
                    throw new Refused(UNREADABLE);
                }
                out.write(0xFF);
                out.write(0xD9);
                return out.toByteArray();
            }
            if ((marker >= 0xD0 && marker <= 0xD7) || marker == 0x01) {
                // a marker without a segment
                out.write(0xFF);
                out.write(marker);
                continue;
            }
            if (marker == 0x00 || marker == 0xD8) {
                // a stuffed byte outside a scan or a second start
                throw new Refused(UNREADABLE);
            }
            int length = u16be(image, position);
            if (length < 2 || position + length > image.length) {
                throw new Refused(UNREADABLE);
            }
            if (isFrameHeader(marker)) {
                if (length < 8) {
                    throw new Refused(UNREADABLE);
                }
                dimensions(u16be(image, position + 5), u16be(image, position + 3));
                frame = true;
            }
            if (!isDroppedSegment(image, marker, position, length)) {
                out.write(0xFF);
                out.write(marker);
                out.write(image, position, length);
            }
            position += length;
            if (marker == 0xDA) {
                if (!frame) {
                    throw new Refused(UNREADABLE);
                }
                scan = true;
                int end = entropyCodedEnd(image, position);
                out.write(image, position, end - position);
                position = end;
            }
        }
    }

    /**
     * Returns the position of the marker that ends the entropy-coded data starting at {@code position}: the first
     * {@code FF} followed by a byte that is not {@code 00} (a stuffed byte), not {@code D0} to {@code D7} (a restart
     * marker) and not {@code FF} (a fill byte). Data that reach the end of the image without such a marker are
     * truncated.
     */
    private static int entropyCodedEnd(byte[] image, int position) {
        for (int index = position; index < image.length - 1; index++) {
            if ((image[index] & 0xff) == 0xFF) {
                int next = image[index + 1] & 0xff;
                if (next != 0x00 && next != 0xFF && (next < 0xD0 || next > 0xD7)) {
                    return index;
                }
            }
        }
        throw new Refused(UNREADABLE);
    }

    /** Whether a marker starts a frame header {@code SOFn}: {@code C0} to {@code CF} except DHT, JPG and DAC. */
    private static boolean isFrameHeader(int marker) {
        return marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
    }

    /**
     * Whether a segment is dropped: every {@code COM} segment, and every {@code APPn} but an {@code APP0} that starts
     * with JFIF.
     */
    private static boolean isDroppedSegment(byte[] image, int marker, int position, int length) {
        if (marker == 0xFE) {
            return true;
        }
        if (marker < 0xE0 || marker > 0xEF) {
            return false;
        }
        boolean jfif = marker == 0xE0 && length >= 7 && "JFIF".equals(ascii(image, position + 2))
                && image[position + 6] == 0;
        return !jfif;
    }

    /**
     * Reads a WebP: the {@code RIFF} size must cover the file exactly, the first chunk is {@code VP8}, {@code VP8L} or
     * {@code VP8X} with the dimensions, every chunk is walked, the metadata chunks are dropped, and the {@code RIFF}
     * size and the flags of {@code VP8X} are fixed.
     */
    private static byte[] webp(byte[] image) {
        if (u32le(image, 4) + 8 != image.length) {
            throw new Refused(UNREADABLE);
        }
        var out = new ByteArrayOutputStream(image.length);
        out.write(image, 0, HEAD_BYTES);
        int position = HEAD_BYTES;
        int flags = -1;
        boolean first = true;
        while (position < image.length) {
            String type = ascii(image, position);
            long size = u32le(image, position + 4);
            long end = position + 8L + size + (size & 1);
            if (end > image.length) {
                throw new Refused(UNREADABLE);
            }
            int data = position + 8;
            if (first) {
                if ("VP8X".equals(type)) {
                    flags = out.size() + 8;
                }
                firstChunkDimensions(image, type, data, size);
                first = false;
            }
            if (!WEBP_METADATA.contains(type)) {
                out.write(image, position, (int) (end - position));
            }
            position = (int) end;
        }
        if (first) {
            throw new Refused(UNREADABLE);
        }
        byte[] stripped = out.toByteArray();
        if (flags >= 0) {
            stripped[flags] = (byte) (stripped[flags] & ~VP8X_METADATA_FLAGS);
        }
        int riffSize = stripped.length - 8;
        stripped[4] = (byte) riffSize;
        stripped[5] = (byte) (riffSize >>> 8);
        stripped[6] = (byte) (riffSize >>> 16);
        stripped[7] = (byte) (riffSize >>> 24);
        return stripped;
    }

    /** Checks the dimensions the first chunk of a WebP holds. */
    private static void firstChunkDimensions(byte[] image, String type, int data, long size) {
        switch (type) {
            case "VP8 " -> {
                // frame tag of 3 bytes, start code 9D 01 2A, then 14 bits each of width and height
                if (size < 10 || u8(image, data + 3) != 0x9D || u8(image, data + 4) != 0x01
                        || u8(image, data + 5) != 0x2A) {
                    throw new Refused(UNREADABLE);
                }
                dimensions(u16le(image, data + 6) & 0x3FFF, u16le(image, data + 8) & 0x3FFF);
            }
            case "VP8L" -> {
                // signature 2F, then 14 bits each of width minus one and height minus one
                if (size < 5 || u8(image, data) != 0x2F) {
                    throw new Refused(UNREADABLE);
                }
                long bits = u32le(image, data + 1);
                dimensions((bits & 0x3FFF) + 1, ((bits >>> 14) & 0x3FFF) + 1);
            }
            case "VP8X" -> {
                // flags, three reserved bytes, then 24 bits each of canvas width minus one and height minus one
                if (size < 10) {
                    throw new Refused(UNREADABLE);
                }
                dimensions(u24le(image, data + 4) + 1L, u24le(image, data + 7) + 1L);
            }
            default -> throw new Refused(UNREADABLE);
        }
    }

    /** Checks a width and a height: at least 1, at most {@value #MAX_DIMENSION}. */
    private static void dimensions(long width, long height) {
        if (width < 1 || height < 1) {
            throw new Refused(UNREADABLE);
        }
        if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
            throw new Refused(TOO_WIDE);
        }
    }

    /** The type of a PNG chunk, four ASCII letters. */
    private static String chunkType(byte[] image, int position) {
        String type = ascii(image, position);
        for (int index = 0; index < type.length(); index++) {
            char c = type.charAt(index);
            if (!((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z'))) {
                throw new Refused(UNREADABLE);
            }
        }
        return type;
    }

    /** Four bytes as ASCII text. */
    private static String ascii(byte[] image, int position) {
        need(image, position, 4);
        return new String(image, position, 4, StandardCharsets.ISO_8859_1);
    }

    private static int u8(byte[] image, int position) {
        need(image, position, 1);
        return image[position] & 0xff;
    }

    private static int u16be(byte[] image, int position) {
        need(image, position, 2);
        return (image[position] & 0xff) << 8 | image[position + 1] & 0xff;
    }

    private static int u16le(byte[] image, int position) {
        need(image, position, 2);
        return image[position] & 0xff | (image[position + 1] & 0xff) << 8;
    }

    private static int u24le(byte[] image, int position) {
        need(image, position, 3);
        return image[position] & 0xff | (image[position + 1] & 0xff) << 8 | (image[position + 2] & 0xff) << 16;
    }

    private static long u32be(byte[] image, int position) {
        need(image, position, 4);
        return (long) u16be(image, position) << 16 | u16be(image, position + 2);
    }

    private static long u32le(byte[] image, int position) {
        need(image, position, 4);
        return u16le(image, position) | (long) u16le(image, position + 2) << 16;
    }

    /** Refuses a read beyond the end of the image: a truncated file. */
    private static void need(byte[] image, int position, int length) {
        if (position < 0 || position > image.length - length) {
            throw new Refused(UNREADABLE);
        }
    }

    /** The refusal of an image, carrying the rule, never a byte of it. */
    private static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refused(String rule) {
            super(rule, null, false, false);
        }
    }
}
