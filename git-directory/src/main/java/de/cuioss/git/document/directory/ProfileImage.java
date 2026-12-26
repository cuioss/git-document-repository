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
import java.nio.ByteOrder;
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
 * chunk {@code VP8}, {@code VP8L} or {@code VP8X} of a WebP, and after a {@code VP8X} from every later {@code VP8},
 * {@code VP8L} and {@code ANMF} chunk as well, each of which must also fit the canvas. A structure the reader cannot
 * follow, a header that is forged, a file that is truncated, or one that holds no image data, a PNG without
 * {@code IDAT} or an extended WebP without a bitstream, is refused as well, never passed through.
 * <p>
 * The image is stored with the parts of an allowlist only, losslessly and in memory: a part is kept byte for byte,
 * rebuilt from what it holds, or dropped whole, and nothing is decoded or encoded again. A part no rule below keeps is
 * dropped, whatever it is called: the metadata chunks and segments the formats define, a part a format does not define
 * and the parts other software writes metadata to among them.
 * <p>
 * A PNG keeps the chunks of its image, palette, transparency, colour and animation
 * (<a href="https://www.w3.org/TR/png-3/">PNG, Third Edition</a>, W3C Recommendation of 24 June 2025, 11.2, 11.3.1,
 * 11.3.2 and 11.3.6, checked on 2026-12-26): {@code IHDR}, {@code PLTE}, {@code IDAT} and {@code IEND}; {@code tRNS};
 * {@code cHRM}, {@code gAMA}, {@code iCCP}, {@code sBIT}, {@code sRGB}, {@code cICP}, {@code mDCV} and {@code cLLI};
 * {@code acTL}, {@code fcTL} and {@code fdAT}. Every other chunk goes, the text chunks {@code tEXt}, {@code zTXt} and
 * {@code iTXt}, {@code eXIf}, {@code bKGD}, {@code hIST}, {@code pHYs}, {@code sPLT} and {@code tIME} among them, and
 * every byte after {@code IEND}.
 * <p>
 * A WebP in the simple file format keeps its one chunk, {@code VP8 } or {@code VP8L}. An extended one keeps
 * {@code VP8X}, the colour profile {@code ICCP}, the alpha {@code ALPH}, the bitstreams {@code VP8 } and {@code VP8L},
 * and of an animation {@code ANIM} and its frames {@code ANMF}, each rebuilt from its frame header, its {@code ALPH}
 * and its bitstream (<a href="https://www.rfc-editor.org/rfc/rfc9649">RFC 9649, WebP Image Format</a>, November 2024,
 * 2.5, 2.6 and 2.7, checked on 2026-12-26). Every other chunk goes, {@code EXIF} and {@code XMP } among them, also
 * within a frame; the size of the {@code RIFF} container and of a rebuilt frame and the metadata flags of {@code VP8X}
 * follow the removal.
 * <p>
 * A JPEG keeps its table, frame and scan segments
 * (<a href="https://www.w3.org/Graphics/JPEG/itu-t81.pdf">ITU-T T.81</a>, Table B.1, checked on 2026-12-26): the frame
 * headers {@code SOFn}, {@code DHT}, {@code DAC}, {@code SOS} with its entropy-coded data and restart markers,
 * {@code DQT}, {@code DNL}, {@code DRI}, {@code DHP} and {@code EXP}, wherever they stand. Every {@code COM} segment,
 * every segment of a marker reserved for extensions ({@code JPG}, {@code JPGn} and {@code RES}) and every {@code APPn}
 * segment but those the next paragraph keeps or rebuilds goes, before the first scan, between scans and after the last.
 * Beyond whole segments only the fill bytes in front of a marker between segments go, those within the scan data stay,
 * and every byte after the {@code EOI} that ends the primary image, a second image appended there among them.
 * <p>
 * A JPEG keeps what its display needs (the owner's decision of 2026-12-20). Of a JFIF {@code APP0} the version, the
 * units and the densities stay: the segment is rebuilt with a thumbnail of 0 by 0 pixels, so the thumbnail it may hold
 * goes, and one too short for these fields is dropped. Before the first scan the ICC profile in {@code APP2} segments
 * ({@code ICC_PROFILE}) and the Adobe {@code APP14} of its defined length, which states the colour transform, are kept
 * byte for byte. Of the first Exif {@code APP1} before the first scan only the
 * orientation is kept: the segment is replaced by one rebuilt to hold IFD0 with the single entry of the tag
 * {@code 0x0112}, in the byte order of the original, when the original holds an orientation from 2 to 8; with the
 * normal orientation 1, without one, or with an Exif structure the reader cannot follow, the segment is dropped whole
 * and the image is kept. Every other Exif field, the thumbnail and the GPS position among them, goes with it.
 * <p>
 * A kept part is kept unread: the allowlist decides by the type of a part, and neither its length nor its content is
 * checked. A kept colour profile is kept whole, with the name and the description it carries, and a file built for the
 * purpose can carry bytes of its author's choice inside a kept part.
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

    /**
     * The chunks of a PNG that are kept: the critical chunks, and the chunks of the transparency, the colour space and
     * the animation (PNG, Third Edition, 11.2, 11.3.1, 11.3.2 and 11.3.6).
     */
    private static final Set<String> PNG_KEPT = Set.of("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "cHRM", "gAMA", "iCCP",
            "sBIT", "sRGB", "cICP", "mDCV", "cLLI", "acTL", "fcTL", "fdAT");

    /** The WebP chunk of an alpha channel. */
    private static final String ALPH = "ALPH";

    /**
     * The chunks of an extended WebP that are kept after its {@code VP8X} beside the bitstreams and the frames: the
     * colour profile, the animation parameters and the alpha (RFC 9649, 2.7.1.4, 2.7.1.1 and 2.7.1.2).
     */
    private static final Set<String> WEBP_KEPT = Set.of("ICCP", "ANIM", ALPH);

    /** The WebP chunk of an animation frame. */
    private static final String ANMF = "ANMF";

    /** The length of the frame header of an {@code ANMF} chunk, which its frame data follow. */
    private static final int ANMF_HEADER_BYTES = 16;

    /** The flags of {@code VP8X} that announce an {@code EXIF} and an {@code XMP } chunk. */
    private static final int VP8X_METADATA_FLAGS = 0x08 | 0x04;

    /** The length of the head the upload check looks at, enough for every signature. */
    private static final int HEAD_BYTES = 12;

    /** The JPEG marker of {@code DHT}, the Huffman tables. */
    private static final int DHT = 0xC4;

    /** The JPEG marker of {@code DAC}, the conditioning of the arithmetic coding. */
    private static final int DAC = 0xCC;

    /** The JPEG marker of {@code SOS}, the start of a scan and the first of the six markers up to {@link #EXP}. */
    private static final int SOS = 0xDA;

    /** The JPEG marker of {@code EXP}, the last of the six markers from {@link #SOS} on. */
    private static final int EXP = 0xDF;

    /** The JPEG marker of {@code APP0}, the first application segment. */
    private static final int APP0 = 0xE0;

    /** The JPEG marker of {@code APP1}, which holds Exif. */
    private static final int APP1 = 0xE1;

    /** The JPEG marker of {@code APP2}, which holds an ICC profile. */
    private static final int APP2 = 0xE2;

    /** The JPEG marker of {@code APP14}, which holds the Adobe colour transform. */
    private static final int APP14 = 0xEE;

    /** The JPEG marker of {@code APP15}, the last application segment. */
    private static final int APP15 = 0xEF;

    /** The start of the payload of a JFIF {@code APP0}: {@code JFIF} and a zero byte. */
    private static final byte[] JFIF = {'J', 'F', 'I', 'F', 0};

    /**
     * The length field of a JFIF {@code APP0} without a thumbnail: the field itself, the identifier, the version, the
     * units, the two densities and the two thumbnail dimensions.
     */
    private static final int JFIF_LENGTH = 16;

    /** The start of the payload of an Exif {@code APP1}: {@code Exif} and two zero bytes. */
    private static final byte[] EXIF = {'E', 'x', 'i', 'f', 0, 0};

    /** The start of the payload of an ICC profile {@code APP2}: {@code ICC_PROFILE} and a zero byte. */
    private static final byte[] ICC_PROFILE = {'I', 'C', 'C', '_', 'P', 'R', 'O', 'F', 'I', 'L', 'E', 0};

    /** The start of the payload of an Adobe {@code APP14}. */
    private static final byte[] ADOBE = {'A', 'd', 'o', 'b', 'e'};

    /**
     * The value of the length field of an Adobe {@code APP14}: the field itself, {@code Adobe}, the version, the two
     * flag words and the colour transform.
     */
    private static final int ADOBE_LENGTH = 14;

    /** The length of a TIFF header: the byte order, the number 42 and the offset of IFD0. */
    private static final int TIFF_HEADER_BYTES = 8;

    /** The number every TIFF header carries after its byte order. */
    private static final int TIFF_MAGIC = 42;

    /** The length of an entry of a TIFF IFD: tag, type, count and value or offset. */
    private static final int IFD_ENTRY_BYTES = 12;

    /** The TIFF tag of the orientation. */
    private static final int ORIENTATION_TAG = 0x0112;

    /** The TIFF field type SHORT, an unsigned 16-bit number. */
    private static final int TIFF_SHORT = 3;

    /**
     * The length of the rebuilt Exif segment of an orientation: marker and length field, {@code Exif} with two zero
     * bytes, the TIFF header, the count of IFD0, its one entry and the offset of the next IFD.
     */
    private static final int EXIF_SEGMENT_BYTES = 4 + 6 + TIFF_HEADER_BYTES + 2 + IFD_ENTRY_BYTES + 4;

    private ProfileImage() {
    }

    /**
     * The accepted formats of a profile image; the id is the value of {@code image.format} in an entry and the
     * extension of the image file {@code persons/<pseudonym>.<id>}.
     */
    enum Format {

        /** Portable Network Graphics. */
        PNG("png"),

        /** JPEG, told by its start-of-image marker and the start of the next one. */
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
     * <p>
     * The limit of {@value #MAX_BYTES} bytes applies to the content as uploaded and again to the content without its
     * metadata: the Exif segment rebuilt for the orientation of a JPEG, of {@value #EXIF_SEGMENT_BYTES} bytes, may be
     * longer than the segment it replaces, and a content that grows above the limit is refused with
     * {@value #TOO_LARGE}, so no accepted image is larger than the limit.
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
            if (stripped.length > MAX_BYTES) {
                // the rebuilt Exif segment of a JPEG may be longer than the one it replaces
                return StoreResult.of(StoreOutcome.MALFORMED, TOO_LARGE);
            }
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
        if (startsWith(content, 0, length, PNG_SIGNATURE)) {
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
     * only the chunks of {@link #PNG_KEPT} are kept. At least one {@code IDAT}, the image data, must come before {@code IEND}: a PNG
     * datastream holds one or more {@code IDAT} chunks between {@code IHDR} and {@code IEND}
     * (<a href="https://www.w3.org/TR/png-3/">PNG, Third Edition</a>, 11.2 Critical chunks, checked on 2026-12-20), so
     * one without is refused as
     * {@value #UNREADABLE}. Bytes after {@code IEND} belong to no chunk and are dropped as well.
     */
    private static byte[] png(byte[] image) {
        var out = new ByteArrayOutputStream(image.length);
        out.write(image, 0, PNG_SIGNATURE.length);
        int position = PNG_SIGNATURE.length;
        boolean first = true;
        boolean imageData = false;
        while (true) {
            long length = u32be(image, position);
            String type = chunkType(image, position + 4);
            // length, type, data and CRC
            long end = position + 12L + length;
            if (end > image.length) {
                throw new Refused(UNREADABLE);
            }
            if (first) {
                pngHeader(image, position, type, length);
                first = false;
            }
            imageData |= "IDAT".equals(type);
            if (PNG_KEPT.contains(type)) {
                out.write(image, position, (int) (end - position));
            }
            if ("IEND".equals(type)) {
                return pngEnd(out, imageData);
            }
            position = (int) end;
        }
    }

    /** Checks the first chunk of a PNG: {@code IHDR} of 13 bytes with the dimensions. */
    private static void pngHeader(byte[] image, int position, String type, long length) {
        if (!"IHDR".equals(type) || length != 13) {
            throw new Refused(UNREADABLE);
        }
        dimensions(u32be(image, position + 8), u32be(image, position + 12));
    }

    /** Ends a PNG at {@code IEND}: the stripped image, refused when no {@code IDAT} came before. */
    private static byte[] pngEnd(ByteArrayOutputStream out, boolean imageData) {
        if (!imageData) {
            throw new Refused(UNREADABLE);
        }
        return out.toByteArray();
    }

    /**
     * Reads a JPEG: the whole primary image is walked, from {@code SOI} to its first {@code EOI}. A frame header
     * {@code SOFn} gives the dimensions. After the header of every {@code SOS} the entropy-coded data are copied up to
     * the next marker, an {@code FF} followed by a byte that is not {@code 00}, not {@code D0} to {@code D7} and not
     * {@code FF}, and the walk of segments goes on, so further scans and the tables between them are kept. The
     * application and comment segments are kept, rebuilt or dropped as {@link JpegWalk#isKeptSegment},
     * {@link JpegWalk#jfifSegment} and {@link JpegWalk#orientationSegment} state, and every byte after the {@code EOI}
     * is dropped; an {@code EOI} must be reached after at least one scan.
     */
    private static byte[] jpeg(byte[] image) {
        return new JpegWalk(image).walk();
    }

    /** The walk of the segments of one JPEG, holding the position and what the walk has seen. */
    private static final class JpegWalk {

        private final byte[] image;
        private final ByteArrayOutputStream out;
        private int position = 2;
        private boolean frame;
        private boolean scan;
        private boolean exifSeen;

        JpegWalk(byte[] image) {
            this.image = image;
            this.out = new ByteArrayOutputStream(image.length);
        }

        /** Walks from the marker after {@code SOI} to the first {@code EOI} and returns the stripped image. */
        byte[] walk() {
            out.write(0xFF);
            out.write(0xD8);
            while (true) {
                int marker = nextMarker();
                if (marker == 0xD9) {
                    return end();
                }
                if ((marker >= 0xD0 && marker <= 0xD7) || marker == 0x01) {
                    // a marker without a segment
                    out.write(0xFF);
                    out.write(marker);
                } else if (marker == 0x00 || marker == 0xD8) {
                    // a stuffed byte outside a scan or a second start
                    throw new Refused(UNREADABLE);
                } else {
                    segment(marker);
                }
            }
        }

        /** Reads the next marker, after the fill bytes before it, which carry nothing. */
        private int nextMarker() {
            if (u8(image, position) != 0xFF) {
                throw new Refused(UNREADABLE);
            }
            while (u8(image, position) == 0xFF) {
                position++;
            }
            int marker = u8(image, position);
            position++;
            return marker;
        }

        /** Ends the image at its {@code EOI}, which must come after a scan. */
        private byte[] end() {
            if (!scan) {
                // the end before any scan
                throw new Refused(UNREADABLE);
            }
            out.write(0xFF);
            out.write(0xD9);
            return out.toByteArray();
        }

        /** Reads a segment with a length field: the frame header, the copy or rebuild, and the scan that follows. */
        private void segment(int marker) {
            int length = u16be(image, position);
            if (length < 2 || position + length > image.length) {
                throw new Refused(UNREADABLE);
            }
            if (isFrameHeader(marker)) {
                frameHeader(length);
            }
            copy(marker, length);
            position += length;
            if (marker == SOS) {
                scanData();
            }
        }

        /** Checks a frame header {@code SOFn}: at least 8 bytes, with the dimensions. */
        private void frameHeader(int length) {
            if (length < 8) {
                throw new Refused(UNREADABLE);
            }
            dimensions(u16be(image, position + 5), u16be(image, position + 3));
            frame = true;
        }

        /** Keeps, rebuilds or drops a segment. */
        private void copy(int marker, int length) {
            if (marker == APP1 && !scan && !exifSeen && startsWith(image, position + 2, position + length, EXIF)) {
                // the first Exif segment of the primary header gives way to one holding only its orientation
                exifSeen = true;
                writeRebuilt(orientationSegment(image, position, length));
            } else if (marker == APP0) {
                writeRebuilt(jfifSegment(image, position, length));
            } else if (isKeptSegment(image, marker, position, length, scan)) {
                out.write(0xFF);
                out.write(marker);
                out.write(image, position, length);
            }
        }

        /** Writes a rebuilt segment; {@code null} drops it. */
        private void writeRebuilt(byte @Nullable [] segment) {
            if (segment != null) {
                out.writeBytes(segment);
            }
        }

        /** Copies the entropy-coded data after the header of a scan, which needs a frame header before it. */
        private void scanData() {
            if (!frame) {
                throw new Refused(UNREADABLE);
            }
            scan = true;
            int end = entropyCodedEnd(image, position);
            out.write(image, position, end - position);
            position = end;
        }

        /**
         * Returns the position of the marker that ends the entropy-coded data starting at {@code position}: the first
         * {@code FF} followed by a byte that is not {@code 00} (a stuffed byte), not {@code D0} to {@code D7} (a
         * restart marker) and not {@code FF} (a fill byte). Data that reach the end of the image without such a
         * marker are truncated.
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
            return marker >= 0xC0 && marker <= 0xCF && marker != DHT && marker != 0xC8 && marker != DAC;
        }

        /**
         * Returns the rebuilt JFIF segment of an {@code APP0} segment, or {@code null} when its payload does not start
         * with JFIF and a zero byte or it is too short for the fixed fields; such a segment is dropped. The rebuilt
         * segment holds the version, the units and the densities of the original and a thumbnail of 0 by 0 pixels,
         * and nothing that followed, wherever the original stood.
         *
         * @param position the position of the length field of the segment
         * @param length   the value of that field, which counts itself, within the image
         */
        private static byte @Nullable [] jfifSegment(byte[] image, int position, int length) {
            if (length < JFIF_LENGTH || !startsWith(image, position + 2, position + length, JFIF)) {
                return null;
            }
            // marker and length in front, the two thumbnail dimensions at the end stay 0
            byte[] segment = new byte[2 + JFIF_LENGTH];
            segment[0] = (byte) 0xFF;
            segment[1] = (byte) APP0;
            segment[3] = JFIF_LENGTH;
            System.arraycopy(image, position + 2, segment, 4, JFIF_LENGTH - 4);
            return segment;
        }

        /**
         * Whether a segment other than an {@code APP0} and the first Exif {@code APP1} of the primary header is kept
         * byte for byte: a table, frame or scan segment, see {@link #isImageSegment(int)}; and before the first scan
         * an {@code APP2} whose payload starts with {@code ICC_PROFILE} and a zero byte, and an {@code APP14} of the
         * length {@value #ADOBE_LENGTH} whose payload starts with {@code Adobe}. Every other segment is dropped: every
         * other {@code APPn}, every {@code COM} and every segment of a marker reserved for extensions.
         *
         * @param position the position of the length field of the segment
         * @param length   the value of that field, which counts itself, within the image
         * @param scan     whether a scan came before the segment
         */
        private static boolean isKeptSegment(byte[] image, int marker, int position, int length, boolean scan) {
            if (marker < APP0 || marker > APP15) {
                return isImageSegment(marker);
            }
            if (scan) {
                return false;
            }
            int end = position + length;
            return marker == APP2 && startsWith(image, position + 2, end, ICC_PROFILE)
                    || marker == APP14 && length == ADOBE_LENGTH && startsWith(image, position + 2, end, ADOBE);
        }

        /**
         * Whether a marker starts a table, frame or scan segment (ITU-T T.81, Table B.1): a frame header {@code SOFn},
         * {@code DHT} ({@code C4}), {@code DAC} ({@code CC}), and {@code SOS}, {@code DQT}, {@code DNL}, {@code DRI},
         * {@code DHP} and {@code EXP} ({@code DA} to {@code DF}). {@code JPG} ({@code C8}), {@code JPGn} ({@code F0} to
         * {@code FD}), {@code COM} ({@code FE}) and the reserved markers {@code 02} to {@code BF} start none.
         */
        private static boolean isImageSegment(int marker) {
            return marker == DHT || marker == DAC || isFrameHeader(marker) || marker >= SOS && marker <= EXP;
        }

        /**
         * Returns the rebuilt Exif segment of the orientation an Exif {@code APP1} segment holds, or {@code null} when
         * it holds none other than the normal one. The segment's payload is {@code Exif} and two zero bytes followed
         * by a TIFF structure: the byte order {@code II} or {@code MM}, the number 42 and the offset of IFD0, every
         * offset counted from the start of that structure; IFD0 holds a count of entries of 12 bytes each, a tag, a
         * type, a count and a value or an offset. The orientation is the entry of the tag {@code 0x0112} of the type
         * SHORT (3) with the count 1, whose value stands in the first two bytes of the value field. Every read lies
         * within the segment; a structure that leaves it, another byte order or number, or an orientation of another
         * type or count is read as no orientation, so that Exif is dropped whole and the image is kept.
         *
         * @param position the position of the length field of the segment
         * @param length   the value of that field, within the image
         * @return the segment from its marker on, of {@value #EXIF_SEGMENT_BYTES} bytes, or {@code null}
         */
        private static byte @Nullable [] orientationSegment(byte[] image, int position, int length) {
            int end = position + length;
            int tiff = position + 2 + EXIF.length;
            if (end - tiff < TIFF_HEADER_BYTES) {
                return null;
            }
            @Nullable ByteOrder order = byteOrder(image, tiff);
            if (order == null) {
                return null;
            }
            boolean little = order == ByteOrder.LITTLE_ENDIAN;
            if (u16(image, tiff + 2, little) != TIFF_MAGIC) {
                return null;
            }
            int value = orientation(image, tiff, end, little);
            return value >= 2 && value <= 8 ? exifSegment(little, value) : null;
        }

        /**
         * The byte order of a TIFF structure, {@code II} or {@code MM}, read within the bounds the caller checked.
         *
         * @return the byte order, or {@code null} for any other two bytes
         */
        private static @Nullable ByteOrder byteOrder(byte[] image, int tiff) {
            if (image[tiff] == 'I' && image[tiff + 1] == 'I') {
                return ByteOrder.LITTLE_ENDIAN;
            }
            if (image[tiff] == 'M' && image[tiff + 1] == 'M') {
                return ByteOrder.BIG_ENDIAN;
            }
            return null;
        }

        /**
         * The value of the orientation entry of IFD0 of a TIFF structure, every read within the segment that ends at
         * {@code end}.
         *
         * @return the value, or {@code -1} when IFD0 or its entries leave the segment, it holds no orientation entry,
         *         or that entry is not of the type SHORT with the count 1
         */
        private static int orientation(byte[] image, int tiff, int end, boolean little) {
            long ifd = tiff + u32(image, tiff + 4, little);
            if (ifd < tiff + TIFF_HEADER_BYTES || ifd + 2 > end) {
                return -1;
            }
            int count = u16(image, (int) ifd, little);
            long entries = ifd + 2;
            if (entries + (long) IFD_ENTRY_BYTES * count > end) {
                return -1;
            }
            for (int index = 0; index < count; index++) {
                int entry = (int) (entries + (long) IFD_ENTRY_BYTES * index);
                if (u16(image, entry, little) == ORIENTATION_TAG) {
                    boolean single = u16(image, entry + 2, little) == TIFF_SHORT
                            && u32(image, entry + 4, little) == 1;
                    return single ? u16(image, entry + 8, little) : -1;
                }
            }
            return -1;
        }

        /**
         * Builds the minimal Exif {@code APP1} segment of an orientation, in the given byte order: the marker, the
         * length {@value #EXIF_SEGMENT_BYTES} minus 2, {@code Exif} with two zero bytes, the TIFF header with IFD0 at
         * offset 8, and IFD0 with the one entry of the orientation and no next IFD.
         */
        private static byte[] exifSegment(boolean little, int orientation) {
            byte[] segment = new byte[EXIF_SEGMENT_BYTES];
            segment[0] = (byte) 0xFF;
            segment[1] = (byte) APP1;
            put16(segment, 2, EXIF_SEGMENT_BYTES - 2, false);
            System.arraycopy(EXIF, 0, segment, 4, EXIF.length);
            int tiff = 4 + EXIF.length;
            segment[tiff] = (byte) (little ? 'I' : 'M');
            segment[tiff + 1] = segment[tiff];
            put16(segment, tiff + 2, TIFF_MAGIC, little);
            put32(segment, tiff + 4, TIFF_HEADER_BYTES, little);
            int ifd = tiff + TIFF_HEADER_BYTES;
            put16(segment, ifd, 1, little);
            put16(segment, ifd + 2, ORIENTATION_TAG, little);
            put16(segment, ifd + 4, TIFF_SHORT, little);
            put32(segment, ifd + 6, 1, little);
            put16(segment, ifd + 10, orientation, little);
            // the two padding bytes of the value field and the offset of the next IFD stay zero
            return segment;
        }

        /** Two bytes in a byte order, read within bounds the caller checked. */
        private static int u16(byte[] image, int position, boolean little) {
            return little ? u16le(image, position) : u16be(image, position);
        }

        /** Four bytes in a byte order, read within bounds the caller checked. */
        private static long u32(byte[] image, int position, boolean little) {
            return little ? u32le(image, position) : u32be(image, position);
        }

        private static void put16(byte[] target, int position, int value, boolean little) {
            target[position + (little ? 0 : 1)] = (byte) value;
            target[position + (little ? 1 : 0)] = (byte) (value >>> 8);
        }

        private static void put32(byte[] target, int position, int value, boolean little) {
            put16(target, position + (little ? 0 : 2), value, little);
            put16(target, position + (little ? 2 : 0), value >>> 16, little);
        }
    }

    /** Whether the bytes from {@code from} up to {@code end} start with a prefix. */
    private static boolean startsWith(byte[] image, int from, int end, byte[] prefix) {
        return end - from >= prefix.length && Arrays.equals(image, from, from + prefix.length, prefix, 0,
                prefix.length);
    }

    /**
     * Reads a WebP: the {@code RIFF} size must cover the file exactly, the first chunk is {@code VP8 }, {@code VP8L} or
     * {@code VP8X} with the dimensions, every chunk is walked as {@link WebpWalk} states, which keeps, rebuilds or
     * drops it, and the {@code RIFF} size and the flags of {@code VP8X} are fixed. A file without image data, a
     * {@code VP8X} followed by no bitstream, is refused.
     */
    private static byte[] webp(byte[] image) {
        if (u32le(image, 4) + 8 != image.length) {
            throw new Refused(UNREADABLE);
        }
        var out = new ByteArrayOutputStream(image.length);
        out.write(image, 0, HEAD_BYTES);
        var walk = new WebpWalk(image, out);
        int position = HEAD_BYTES;
        while (position < image.length) {
            String type = ascii(image, position);
            long size = u32le(image, position + 4);
            int end = (int) webpChunkEnd(position, size, image.length);
            walk.chunk(type, position, size, end);
            position = end;
        }
        if (!walk.imageData()) {
            throw new Refused(UNREADABLE);
        }
        byte[] stripped = out.toByteArray();
        int flags = walk.flags();
        if (flags >= 0) {
            stripped[flags] = (byte) (stripped[flags] & ~VP8X_METADATA_FLAGS);
        }
        put32le(stripped, 4, stripped.length - 8);
        return stripped;
    }

    /** Writes four bytes, the least significant first. */
    private static void put32le(byte[] target, int position, int value) {
        for (int index = 0; index < 4; index++) {
            target[position + index] = (byte) (value >>> 8 * index);
        }
    }

    /**
     * The end of a WebP chunk or frame sub-chunk: its header of 8 bytes, its data and the padding byte of an odd size,
     * refused when it lies beyond {@code limit}.
     */
    private static long webpChunkEnd(int position, long size, int limit) {
        long end = position + 8L + size + (size & 1);
        if (end > limit) {
            throw new Refused(UNREADABLE);
        }
        return end;
    }

    /**
     * The walk of the chunks of one WebP, following
     * <a href="https://www.rfc-editor.org/rfc/rfc9649">RFC 9649, WebP Image Format</a>: a simple file holds its image as
     * the first chunk, {@code VP8 } (2.5) or {@code VP8L} (2.6); an extended file starts with {@code VP8X}, which states
     * the canvas size, and holds its image data in later chunks (2.7): a still image in a {@code VP8 } or {@code VP8L}
     * bitstream chunk, an optional {@code ALPH} before a {@code VP8 }, and an animation in {@code ANMF} frames, each of
     * which places a frame of its own size on the canvas, where it must lie whole, and holds such a bitstream among its
     * frame data (2.7.1.1, 2.7.1.3 and 2.7.2, checked on 2026-12-20).
     * <p>
     * The walk checks the dimensions of the first chunk. After a {@code VP8X} it also checks those of every later
     * bitstream and frame: each is refused as {@value #TOO_WIDE} above {@value #MAX_DIMENSION} pixels and as
     * {@value #UNREADABLE} when it does not fit the canvas, a bitstream within an {@code ANMF} when it does not fit its
     * frame. A frame without a bitstream and an extended file with no bitstream and no frame hold no image data and are
     * refused as {@value #UNREADABLE}. No bitstream is decoded.
     * <p>
     * The walk writes what the stripped image keeps. A simple file keeps its first chunk and nothing after it. An
     * extended file keeps its {@code VP8X}, the chunks of {@link #WEBP_KEPT}, its bitstreams and its frames, each frame
     * rebuilt from its header, its {@code ALPH} and its bitstream; every other chunk and sub-chunk is dropped, an
     * unknown one (2.7.1.6) among them.
     */
    private static final class WebpWalk {

        private final byte[] image;
        private final ByteArrayOutputStream out;
        private boolean first = true;
        private boolean imageData;
        private int flags = -1;
        private long canvasWidth = -1;
        private long canvasHeight = -1;

        WebpWalk(byte[] image, ByteArrayOutputStream out) {
            this.image = image;
            this.out = out;
        }

        /**
         * Reads one chunk of the container and writes what is kept of it.
         *
         * @param type     the chunk type
         * @param position the position of the chunk, its type
         * @param size     the size of its data
         * @param end      the position after the chunk and its padding
         */
        void chunk(String type, int position, long size, int end) {
            int data = position + 8;
            if (first) {
                first = false;
                if ("VP8X".equals(type)) {
                    flags = out.size() + 8;
                    canvas(data, size);
                } else {
                    long[] bitstream = bitstreamDimensions(image, type, data, size);
                    dimensions(bitstream[0], bitstream[1]);
                    imageData = true;
                }
                out.write(image, position, end - position);
            } else if (canvasWidth > 0) {
                extendedChunk(type, position, size, end);
            }
            // a simple file holds its image in its first chunk, so every later one is dropped
        }

        /** Whether the walk found image data. */
        boolean imageData() {
            return imageData;
        }

        /** The position of the flags of {@code VP8X} in the stripped image, or {@code -1} for a simple file. */
        int flags() {
            return flags;
        }

        /** Reads the canvas size of {@code VP8X}: flags, three reserved bytes, then 24 bits each minus one. */
        private void canvas(int data, long size) {
            if (size < 10) {
                throw new Refused(UNREADABLE);
            }
            canvasWidth = u24le(image, data + 4) + 1L;
            canvasHeight = u24le(image, data + 7) + 1L;
            dimensions(canvasWidth, canvasHeight);
        }

        /**
         * Reads a chunk after {@code VP8X}: a bitstream and a chunk of {@link #WEBP_KEPT} are kept, a frame is
         * rebuilt, every other chunk is dropped.
         */
        private void extendedChunk(String type, int position, long size, int end) {
            int data = position + 8;
            if (isBitstream(type)) {
                fitted(bitstreamDimensions(image, type, data, size), canvasWidth, canvasHeight);
                imageData = true;
                out.write(image, position, end - position);
            } else if (ANMF.equals(type)) {
                frame(data, size);
                imageData = true;
            } else if (WEBP_KEPT.contains(type)) {
                out.write(image, position, end - position);
            }
        }

        /**
         * Reads an {@code ANMF} frame and writes it rebuilt: the offsets on the canvas, 24 bits each and counted in
         * units of 2 pixels, the frame width and height minus one, 24 bits each, the duration of 24 bits and a byte of
         * flags, then the frame data, sub-chunks whose bitstream must fit the frame. The rebuilt frame holds the frame
         * header and of the frame data the {@code ALPH} and the bitstream sub-chunks, byte for byte; its size follows.
         * Every kept sub-chunk ends on an even position, so the rebuilt frame needs no padding byte.
         */
        private void frame(int data, long size) {
            if (size < ANMF_HEADER_BYTES) {
                throw new Refused(UNREADABLE);
            }
            long x = 2L * u24le(image, data);
            long y = 2L * u24le(image, data + 3);
            long width = u24le(image, data + 6) + 1L;
            long height = u24le(image, data + 9) + 1L;
            fitted(new long[]{width, height}, canvasWidth - x, canvasHeight - y);
            var kept = new ByteArrayOutputStream((int) size);
            kept.write(image, data, ANMF_HEADER_BYTES);
            int end = (int) (data + size);
            int position = data + ANMF_HEADER_BYTES;
            boolean bitstream = false;
            while (position < end) {
                String type = ascii(image, position);
                long subSize = u32le(image, position + 4);
                int subEnd = (int) webpChunkEnd(position, subSize, end);
                if (isBitstream(type)) {
                    fitted(bitstreamDimensions(image, type, position + 8, subSize), width, height);
                    bitstream = true;
                }
                if (isBitstream(type) || ALPH.equals(type)) {
                    kept.write(image, position, subEnd - position);
                }
                position = subEnd;
            }
            if (!bitstream) {
                throw new Refused(UNREADABLE);
            }
            byte[] header = new byte[8];
            System.arraycopy(ANMF.getBytes(StandardCharsets.ISO_8859_1), 0, header, 0, 4);
            put32le(header, 4, kept.size());
            out.writeBytes(header);
            out.writeBytes(kept.toByteArray());
        }

        /** Checks a width and height against the limit, then against the room they must fit. */
        private static void fitted(long[] dimensions, long roomWidth, long roomHeight) {
            dimensions(dimensions[0], dimensions[1]);
            if (dimensions[0] > roomWidth || dimensions[1] > roomHeight) {
                throw new Refused(UNREADABLE);
            }
        }

        private static boolean isBitstream(String type) {
            return "VP8 ".equals(type) || "VP8L".equals(type);
        }

        /**
         * Reads the width and the height a {@code VP8 } or {@code VP8L} bitstream states, after its start code or
         * signature; any other type is refused.
         *
         * @return the width and the height, not yet checked against the limit
         */
        private static long[] bitstreamDimensions(byte[] image, String type, int data, long size) {
            switch (type) {
                case "VP8 " -> {
                    // frame tag of 3 bytes, start code 9D 01 2A, then 14 bits each of width and height
                    if (size < 10 || u8(image, data + 3) != 0x9D || u8(image, data + 4) != 0x01
                            || u8(image, data + 5) != 0x2A) {
                        throw new Refused(UNREADABLE);
                    }
                    return new long[]{u16le(image, data + 6) & 0x3FFF, u16le(image, data + 8) & 0x3FFF};
                }
                case "VP8L" -> {
                    // signature 2F, then 14 bits each of width minus one and height minus one
                    if (size < 5 || u8(image, data) != 0x2F) {
                        throw new Refused(UNREADABLE);
                    }
                    long bits = u32le(image, data + 1);
                    return new long[]{(bits & 0x3FFF) + 1, ((bits >>> 14) & 0x3FFF) + 1};
                }
                default -> throw new Refused(UNREADABLE);
            }
        }

        private static int u24le(byte[] image, int position) {
            need(image, position, 3);
            return image[position] & 0xff | (image[position + 1] & 0xff) << 8
                    | (image[position + 2] & 0xff) << 16;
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
