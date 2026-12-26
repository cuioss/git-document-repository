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

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.zip.CRC32;


import de.cuioss.test.generator.Generators;

/**
 * Test helper of {@code git-directory}, not a test class: the structure of the accepted formats of a profile image,
 * built byte by byte as the specifications lay them out, with generated image data that no reader decodes. Each sample
 * is built with or without its metadata segments and chunks, so that a test compares the stripped image of the one with
 * the other: what {@link ProfileImage} removes is exactly the metadata, and every other byte stays.
 * <p>
 * The layouts are those {@link ProfileImage} documents it reads: the PNG signature and chunks of length, type, data and
 * CRC with {@code IHDR} first and {@code IEND} last; the JPEG markers with the JFIF {@code APP0}, {@code SOF0} and
 * {@code SOS}, and of a progressive JPEG {@code SOF2}, the tables {@code DQT}, {@code DHT} and {@code DRI}, two scans
 * with restart markers and a stuffed byte in the entropy-coded data, and {@code COM}; the WebP {@code RIFF} container
 * with the chunks {@code VP8 }, {@code VP8L}, {@code VP8X} and {@code ANMF}.
 */
final class ProfileImages {

    /** The {@code VP8X} flags of an {@code EXIF} and an {@code XMP } chunk (RFC 9649, 2.7). */
    private static final int VP8X_EXIF_AND_XMP = 0x08 | 0x04;

    /** The {@code VP8X} flag of an alpha channel (RFC 9649, 2.7), kept by the stripping. */
    private static final int VP8X_ALPHA = 0x10;

    private ProfileImages() {
        // static helpers only
    }

    /** One accepted layout of a profile image, with the format {@link ProfileImage} detects for it. */
    enum Sample {

        /**
         * A PNG of {@code IHDR}, {@code IDAT} and {@code IEND}; metadata in {@code tEXt}, {@code zTXt}, {@code iTXt}
         * and {@code eXIf}.
         */
        PNG(ProfileImage.Format.PNG),

        /** A JPEG with the JFIF {@code APP0}, {@code SOF0} and one scan; metadata in {@code APP1} and {@code APP13}. */
        JPEG(ProfileImage.Format.JPEG),

        /**
         * A progressive JPEG with two scans; metadata in a {@code COM} before the first scan and in an {@code APP1} and a
         * {@code COM} between the scans.
         */
        JPEG_PROGRESSIVE(ProfileImage.Format.JPEG),

        /** A lossy WebP of one {@code VP8 } chunk; metadata not announced, so none. */
        WEBP_LOSSY(ProfileImage.Format.WEBP),

        /** A lossless WebP of one {@code VP8L} chunk; metadata not announced, so none. */
        WEBP_LOSSLESS(ProfileImage.Format.WEBP),

        /** An extended WebP: {@code VP8X}, {@code VP8L}; metadata in {@code EXIF} and {@code XMP } with their flags. */
        WEBP_EXTENDED(ProfileImage.Format.WEBP);

        private final ProfileImage.Format format;

        Sample(ProfileImage.Format format) {
            this.format = format;
        }

        /**
         * Returns the format {@link ProfileImage} detects for the sample.
         *
         * @return the format
         */
        ProfileImage.Format format() {
            return format;
        }

        /**
         * Builds the sample.
         *
         * @param width    the width in pixels as the header states it
         * @param height   the height in pixels as the header states it
         * @param data     the image data, written as it is
         * @param metadata whether the metadata segments or chunks are written; the image data are the same either way
         * @return the image
         */
        byte[] build(int width, int height, byte[] data, boolean metadata) {
            return switch (this) {
                case PNG -> png(width, height, data, metadata);
                case JPEG -> jpeg(width, height, data, metadata);
                case JPEG_PROGRESSIVE -> progressiveJpeg(width, height, data, metadata, metadata);
                case WEBP_LOSSY -> webp(vp8(width, height, data), new byte[0], false);
                case WEBP_LOSSLESS -> webp(vp8l(width, height, data), new byte[0], false);
                case WEBP_EXTENDED -> webp(vp8x(width, height, metadata), vp8l(width, height, data), metadata);
            };
        }

        /**
         * Builds the sample of generated dimensions within the limit and generated data, without metadata.
         *
         * @return the image
         */
        byte[] build() {
            return build(dimension(), dimension(), data(), false);
        }
    }

    /** A generated width or height within the limit of {@link ProfileImage#MAX_DIMENSION}. */
    static int dimension() {
        return Generators.integers(1, ProfileImage.MAX_DIMENSION).next();
    }

    /** Generated image data of 16 to 256 bytes, none of them {@code 0xFF}, so no JPEG marker hides in them. */
    static byte[] data() {
        return data(Generators.integers(16, 256).next());
    }

    /** Generated image data of the given length, none of them {@code 0xFF}. */
    static byte[] data(int length) {
        var bytes = new byte[length];
        var values = Generators.integers(0, 0xFE);
        for (int index = 0; index < length; index++) {
            bytes[index] = (byte) values.next().intValue();
        }
        return bytes;
    }

    /** A PNG: signature, {@code IHDR}, the metadata chunks if asked, {@code IDAT}, {@code IEND}. */
    static byte[] png(int width, int height, byte[] data, boolean metadata) {
        if (!metadata) {
            return pngWith(width, height, data);
        }
        return pngWith(width, height, data,
                pngChunk("tEXt", ("Author\0" + DirectoryFixtures.word()).getBytes(US_ASCII)),
                // keyword, its zero byte and the compression method 0, then the compressed text, which no reader inflates
                pngChunk("zTXt", ("Title\0\0" + DirectoryFixtures.word()).getBytes(US_ASCII)),
                pngChunk("iTXt", ("Comment\0\0\0\0\0" + DirectoryFixtures.word()).getBytes(US_ASCII)),
                pngChunk("eXIf", data(24)));
    }

    /**
     * A PNG: signature, {@code IHDR}, the given whole chunks, {@code IDAT}, {@code IEND}.
     *
     * @param width  the width in pixels as {@code IHDR} states it
     * @param height the height in pixels as {@code IHDR} states it
     * @param data   the image data, written as they are
     * @param chunks whole chunks, see {@link #pngChunk(String, byte[])}, written between {@code IHDR} and {@code IDAT}
     * @return the image
     */
    static byte[] pngWith(int width, int height, byte[] data, byte[]... chunks) {
        byte[][] all = Arrays.copyOf(chunks, chunks.length + 2);
        all[chunks.length] = pngChunk("IDAT", data);
        all[chunks.length + 1] = pngChunk("IEND", new byte[0]);
        return pngOf(width, height, all);
    }

    /**
     * A PNG of the given chunks: signature, {@code IHDR}, then the whole chunks as given, {@code IDAT} and
     * {@code IEND} among them.
     *
     * @param width  the width in pixels as {@code IHDR} states it
     * @param height the height in pixels as {@code IHDR} states it
     * @param chunks whole chunks, see {@link #pngChunk(String, byte[])}
     * @return the image
     */
    static byte[] pngOf(int width, int height, byte[]... chunks) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        var header = new ByteArrayOutputStream();
        u32be(header, width);
        u32be(header, height);
        // bit depth 8, colour type 2 (truecolour), compression, filter and interlace method 0
        header.writeBytes(new byte[]{8, 2, 0, 0, 0});
        out.writeBytes(pngChunk("IHDR", header.toByteArray()));
        for (byte[] chunk : chunks) {
            out.writeBytes(chunk);
        }
        return out.toByteArray();
    }

    /**
     * A whole PNG chunk: the length of the data, the type, the data and the CRC over type and data.
     *
     * @param type the chunk type, four ASCII letters
     * @param data the chunk data
     * @return the chunk
     */
    static byte[] pngChunk(String type, byte[] data) {
        var out = new ByteArrayOutputStream();
        u32be(out, data.length);
        byte[] typeBytes = type.getBytes(US_ASCII);
        out.writeBytes(typeBytes);
        out.writeBytes(data);
        var crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        u32be(out, (int) crc.getValue());
        return out.toByteArray();
    }

    /**
     * A PNG with a further chunk right after its {@code IHDR}, also a PNG another writer made.
     *
     * @param png   a PNG whose first chunk is {@code IHDR} of 13 bytes
     * @param chunk a whole chunk, see {@link #pngChunk(String, byte[])}
     * @return the image with the chunk
     */
    static byte[] afterPngHeader(byte[] png, byte[] chunk) {
        // the signature of 8 bytes and IHDR of 25
        return inserted(png, 8 + 25, chunk);
    }

    /**
     * A content with further bytes at a position.
     *
     * @param content  the content
     * @param position the position the bytes take
     * @param bytes    the bytes to insert
     * @return the content with the bytes
     */
    static byte[] inserted(byte[] content, int position, byte[] bytes) {
        var out = new ByteArrayOutputStream();
        out.write(content, 0, position);
        out.writeBytes(bytes);
        out.write(content, position, content.length - position);
        return out.toByteArray();
    }

    /**
     * Whether a content holds a text in ASCII.
     *
     * @param content the content
     * @param text    the text
     * @return whether the bytes of the text occur in the content
     */
    static boolean holds(byte[] content, String text) {
        byte[] wanted = text.getBytes(US_ASCII);
        for (int start = 0; start <= content.length - wanted.length; start++) {
            if (Arrays.equals(content, start, start + wanted.length, wanted, 0, wanted.length)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A text as a location and a camera would leave it in the metadata of an image, with a generated part so that no
     * two are the same.
     *
     * @return the text, in ASCII
     */
    static String locationText() {
        return "GPSLatitude 52.5200 N, GPSLongitude 13.4050 E, Make " + DirectoryFixtures.word();
    }

    /**
     * A PNG without image data: the signature, {@code IHDR} and {@code IEND}, no {@code IDAT}.
     *
     * @param width  the width in pixels as {@code IHDR} states it
     * @param height the height in pixels as {@code IHDR} states it
     * @return the image
     */
    static byte[] pngWithoutImageData(int width, int height) {
        byte[] png = png(width, height, data(), false);
        // the signature of 8 bytes and IHDR of 25, then IEND, the last 12 bytes
        byte[] withoutIdat = Arrays.copyOf(png, 8 + 25 + 12);
        System.arraycopy(png, png.length - 12, withoutIdat, 8 + 25, 12);
        return withoutIdat;
    }

    /**
     * An extended WebP without metadata: {@code VP8X} with the alpha flag and the canvas size, then the given whole
     * chunks, possibly none.
     *
     * @param canvasWidth  the canvas width in pixels as {@code VP8X} states it
     * @param canvasHeight the canvas height in pixels as {@code VP8X} states it
     * @param chunks       whole chunks, each from its type on, such as {@link #losslessChunk(int, int, byte[])}
     * @return the image
     */
    static byte[] extendedWebp(int canvasWidth, int canvasHeight, byte[]... chunks) {
        var later = new ByteArrayOutputStream();
        for (byte[] chunk : chunks) {
            later.writeBytes(chunk);
        }
        return webp(vp8x(canvasWidth, canvasHeight, false), later.toByteArray(), false);
    }

    /**
     * A WebP of the given chunks: {@code RIFF}, the size of what follows, {@code WEBP} and the whole chunks.
     *
     * @param chunks whole chunks, each from its type on, such as {@link #webpChunk(String, byte[])}
     * @return the image
     */
    static byte[] webpOf(byte[]... chunks) {
        var all = new ByteArrayOutputStream();
        for (byte[] chunk : chunks) {
            all.writeBytes(chunk);
        }
        return webp(all.toByteArray(), new byte[0], false);
    }

    /**
     * A whole WebP chunk: the type, the size of the data, the data and the padding byte of an odd size.
     *
     * @param type the chunk type, four ASCII characters
     * @param data the chunk data
     * @return the chunk
     */
    static byte[] webpChunk(String type, byte[] data) {
        var out = new ByteArrayOutputStream();
        webpChunk(out, type, data);
        return out.toByteArray();
    }

    /**
     * A whole {@code VP8X} chunk.
     *
     * @param width  the canvas width in pixels
     * @param height the canvas height in pixels
     * @param flags  the flags (RFC 9649, 2.7)
     * @return the chunk with its header
     */
    static byte[] canvasChunk(int width, int height, int flags) {
        var payload = new ByteArrayOutputStream();
        payload.write(flags);
        payload.writeBytes(new byte[3]);
        u24le(payload, width - 1);
        u24le(payload, height - 1);
        return webpChunk("VP8X", payload.toByteArray());
    }

    /**
     * A whole {@code VP8L} chunk.
     *
     * @param width  the width in pixels, at most 16384
     * @param height the height in pixels, at most 16384
     * @param data   the image data, written as they are
     * @return the chunk with its header and padding
     */
    static byte[] losslessChunk(int width, int height, byte[] data) {
        return vp8l(width, height, data);
    }

    /**
     * A whole {@code VP8 } chunk of a key frame.
     *
     * @param width  the width in pixels, at most 16383
     * @param height the height in pixels, at most 16383
     * @param data   the image data, written as they are
     * @return the chunk with its header and padding
     */
    static byte[] lossyChunk(int width, int height, byte[] data) {
        return vp8(width, height, data);
    }

    /**
     * A whole {@code ANMF} chunk (RFC 9649, 2.7): the frame at the offsets 0 and 0 of the canvas, its width and height
     * minus one, a duration and no flags, then the given frame data.
     *
     * @param width     the frame width in pixels
     * @param height    the frame height in pixels
     * @param frameData whole sub-chunks, each from its type on, possibly none
     * @return the chunk with its header and padding
     */
    static byte[] animationFrame(int width, int height, byte[]... frameData) {
        return animationFrame(width, height, Generators.integers(1, 1000).next(), frameData);
    }

    /**
     * A whole {@code ANMF} chunk as {@link #animationFrame(int, int, byte[]...)} builds it, of a given duration, so
     * that two frames differ in their frame data only.
     *
     * @param width     the frame width in pixels
     * @param height    the frame height in pixels
     * @param duration  the duration of the frame in milliseconds
     * @param frameData whole sub-chunks, each from its type on, possibly none
     * @return the chunk with its header and padding
     */
    static byte[] animationFrame(int width, int height, int duration, byte[]... frameData) {
        var payload = new ByteArrayOutputStream();
        u24le(payload, 0);
        u24le(payload, 0);
        u24le(payload, width - 1);
        u24le(payload, height - 1);
        u24le(payload, duration);
        payload.write(0);
        for (byte[] chunk : frameData) {
            payload.writeBytes(chunk);
        }
        return webpChunk("ANMF", payload.toByteArray());
    }

    /**
     * A JPEG: {@code SOI}, the JFIF {@code APP0}, the metadata segments if asked, {@code SOF0}, {@code SOS}, the scan and
     * {@code EOI}.
     */
    static byte[] jpeg(int width, int height, byte[] scan, boolean metadata) {
        if (!metadata) {
            return jpegWith(width, height, scan);
        }
        var exif = new ByteArrayOutputStream();
        exif.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
        exif.writeBytes(data(32));
        return jpegWith(width, height, scan, segment(0xE1, exif.toByteArray()),
                segment(0xED, ("Photoshop 3.0\0" + DirectoryFixtures.word()).getBytes(US_ASCII)));
    }

    /**
     * A progressive JPEG: {@code SOI}, the JFIF {@code APP0}, a {@code COM} if asked, {@code DQT}, {@code SOF2},
     * {@code DHT}, {@code DRI}, the first scan, an {@code APP1} Exif if asked, a second {@code DHT}, a {@code COM} if
     * asked, the second scan and {@code EOI}. The first half of the data is the first scan, with two restart markers and
     * a stuffed byte {@code FF 00} in it; the second half is the second scan.
     *
     * @param width                the width in pixels as the frame header states it
     * @param height               the height in pixels as the frame header states it
     * @param data                 the image data of both scans, at least 6 bytes
     * @param commentBeforeScan    whether a {@code COM} is written before the first scan
     * @param metadataBetweenScans whether an {@code APP1} Exif and a {@code COM} are written between the scans
     * @return the image
     */
    static byte[] progressiveJpeg(int width, int height, byte[] data, boolean commentBeforeScan,
            boolean metadataBetweenScans) {
        return progressiveJpeg(width, height, data, commentBeforeScan, metadataBetweenScans, new byte[0]);
    }

    /**
     * A progressive JPEG as {@link #progressiveJpeg(int, int, byte[], boolean, boolean)} builds it without metadata,
     * with the given whole segments written right after the first scan.
     *
     * @param width        the width in pixels as the frame header states it
     * @param height       the height in pixels as the frame header states it
     * @param data         the image data of both scans, at least 6 bytes
     * @param betweenScans whole segments, each from its marker on, see {@link #segment(int, byte[])}
     * @return the image
     */
    static byte[] progressiveJpegWith(int width, int height, byte[] data, byte[]... betweenScans) {
        var segments = new ByteArrayOutputStream();
        for (byte[] segment : betweenScans) {
            segments.writeBytes(segment);
        }
        return progressiveJpeg(width, height, data, false, false, segments.toByteArray());
    }

    /**
     * A baseline JPEG: {@code SOI}, the JFIF {@code APP0}, the given whole segments, {@code SOF0}, {@code SOS}, the scan
     * and {@code EOI}.
     *
     * @param width    the width in pixels as the frame header states it
     * @param height   the height in pixels as the frame header states it
     * @param scan     the entropy-coded data
     * @param segments whole segments, each from its marker on, see {@link #segment(int, byte[])}
     * @return the image
     */
    static byte[] jpegWith(int width, int height, byte[] scan, byte[]... segments) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD8});
        // JFIF 1.02, no units, density 1 by 1, no thumbnail
        jpegSegment(out, 0xE0, new byte[]{'J', 'F', 'I', 'F', 0, 1, 2, 0, 0, 1, 0, 1, 0, 0});
        for (byte[] segment : segments) {
            out.writeBytes(segment);
        }
        var frame = new ByteArrayOutputStream();
        // precision 8, height, width, one component: id 1, sampling 1x1, table 0
        frame.write(8);
        u16be(frame, height);
        u16be(frame, width);
        frame.writeBytes(new byte[]{1, 1, 0x11, 0});
        jpegSegment(out, 0xC0, frame.toByteArray());
        // one component: id 1, tables 0; spectral selection 0 to 63, no approximation
        jpegSegment(out, 0xDA, new byte[]{1, 1, 0, 0, 63, 0});
        out.writeBytes(scan);
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD9});
        return out.toByteArray();
    }

    /**
     * A whole JPEG segment: {@code FF}, the marker, the length that counts itself and the payload.
     *
     * @param marker  the marker
     * @param payload the payload
     * @return the segment
     */
    static byte[] segment(int marker, byte[] payload) {
        var out = new ByteArrayOutputStream();
        jpegSegment(out, marker, payload);
        return out.toByteArray();
    }

    /**
     * The payload of an Exif {@code APP1} in the layout {@link ProfileImage} reads: {@code Exif} with two zero bytes,
     * then a TIFF structure. IFD0 holds the tag {@code Make} (271, ASCII),
     * the orientation (274) if asked, and the pointer to a GPS IFD (34853) whose one entry is {@code GPSVersionID};
     * IFD1 follows IFD0 with the offset and length of a thumbnail (513, 514), and the thumbnail bytes end the structure.
     *
     * @param little      whether the byte order is {@code II}, otherwise {@code MM}
     * @param orientation the value of the orientation entry, or a negative value for none
     * @param type        the field type of the orientation entry, 3 for SHORT
     * @param count       the count of the orientation entry
     * @return the payload
     */
    static byte[] exif(boolean little, int orientation, int type, int count) {
        int entries = orientation < 0 ? 2 : 3;
        int ifd0 = 8;
        int gps = ifd0 + 2 + 12 * entries + 4;
        int ifd1 = gps + 2 + 12 + 4;
        int thumbnail = ifd1 + 2 + 12 * 2 + 4;
        byte[] thumbnailBytes = data(16);
        var tiff = new ByteArrayOutputStream();
        tiffHeader(tiff, little);
        u16(tiff, entries, little);
        // Make, ASCII, 4 characters held in the value field
        u16(tiff, 271, little);
        u16(tiff, 2, little);
        u32(tiff, 4, little);
        tiff.writeBytes(new byte[]{'C', 'a', 'm', 0});
        if (orientation >= 0) {
            u16(tiff, 274, little);
            u16(tiff, type, little);
            u32(tiff, count, little);
            u16(tiff, orientation, little);
            u16(tiff, 0, little);
        }
        // the GPS IFD pointer, LONG
        u16(tiff, 34853, little);
        u16(tiff, 4, little);
        u32(tiff, 1, little);
        u32(tiff, gps, little);
        u32(tiff, ifd1, little);
        // GPS IFD: GPSVersionID, BYTE, count 4, 2.3.0.0
        u16(tiff, 1, little);
        u16(tiff, 0, little);
        u16(tiff, 1, little);
        u32(tiff, 4, little);
        tiff.writeBytes(new byte[]{2, 3, 0, 0});
        u32(tiff, 0, little);
        // IFD1: JPEGInterchangeFormat and its length, LONG each
        u16(tiff, 2, little);
        u16(tiff, 513, little);
        u16(tiff, 4, little);
        u32(tiff, 1, little);
        u32(tiff, thumbnail, little);
        u16(tiff, 514, little);
        u16(tiff, 4, little);
        u32(tiff, 1, little);
        u32(tiff, thumbnailBytes.length, little);
        u32(tiff, 0, little);
        tiff.writeBytes(thumbnailBytes);
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
        out.writeBytes(tiff.toByteArray());
        return out.toByteArray();
    }

    /**
     * The Exif {@code APP1} segment that holds nothing but an orientation: the TIFF header with IFD0 at offset 8, and
     * IFD0 with the one entry of the tag 274, SHORT, count 1, and no next IFD.
     *
     * @param little      whether the byte order is {@code II}, otherwise {@code MM}
     * @param orientation the orientation
     * @return the whole segment, from its marker on
     */
    static byte[] orientationOnly(boolean little, int orientation) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
        tiffHeader(out, little);
        u16(out, 1, little);
        u16(out, 274, little);
        u16(out, 3, little);
        u32(out, 1, little);
        u16(out, orientation, little);
        u16(out, 0, little);
        u32(out, 0, little);
        return segment(0xE1, out.toByteArray());
    }

    /**
     * An Exif {@code APP1} segment as {@link #orientationOnly(boolean, int)} builds it, but without the offset of the
     * next IFD after the one entry, so 4 bytes shorter than the segment {@link ProfileImage} rebuilds from it.
     *
     * @param little      whether the byte order is {@code II}, otherwise {@code MM}
     * @param orientation the orientation
     * @return the whole segment, from its marker on
     */
    static byte[] orientationWithoutNextIfd(boolean little, int orientation) {
        byte[] whole = orientationOnly(little, orientation);
        // the payload follows the marker and the length, 4 bytes, and ends with the offset of the next IFD, 4 bytes
        return segment(0xE1, Arrays.copyOfRange(whole, 4, whole.length - 4));
    }

    /** The TIFF header: the byte order, 42 and the offset 8 of IFD0. */
    private static void tiffHeader(ByteArrayOutputStream out, boolean little) {
        out.writeBytes(little ? new byte[]{'I', 'I'} : new byte[]{'M', 'M'});
        u16(out, 42, little);
        u32(out, 8, little);
    }

    private static void u16(ByteArrayOutputStream out, int value, boolean little) {
        if (little) {
            u16le(out, value);
        } else {
            u16be(out, value);
        }
    }

    private static void u32(ByteArrayOutputStream out, int value, boolean little) {
        if (little) {
            u32le(out, value);
        } else {
            u32be(out, value);
        }
    }

    private static byte[] progressiveJpeg(int width, int height, byte[] data, boolean commentBeforeScan,
            boolean metadataBetweenScans, byte[] segmentsAfterFirstScan) {
        int half = data.length / 2;
        int third = half / 3;
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD8});
        jpegSegment(out, 0xE0, new byte[]{'J', 'F', 'I', 'F', 0, 1, 2, 0, 0, 1, 0, 1, 0, 0});
        if (commentBeforeScan) {
            jpegSegment(out, 0xFE, DirectoryFixtures.word().getBytes(US_ASCII));
        }
        // table 0 of 8-bit precision, then its 64 values, taken from the data so that a build with and one without
        // metadata hold the same table
        var table = new ByteArrayOutputStream();
        table.write(0);
        for (int index = 0; index < 64; index++) {
            table.write(data[index % data.length]);
        }
        jpegSegment(out, 0xDB, table.toByteArray());
        var frame = new ByteArrayOutputStream();
        frame.write(8);
        u16be(frame, height);
        u16be(frame, width);
        frame.writeBytes(new byte[]{1, 1, 0x11, 0});
        jpegSegment(out, 0xC2, frame.toByteArray());
        jpegSegment(out, 0xC4, huffmanTable(0x00));
        // a restart interval of 2 units
        jpegSegment(out, 0xDD, new byte[]{0, 2});
        // the DC scan: one component, spectral selection 0 to 0, no approximation
        jpegSegment(out, 0xDA, new byte[]{1, 1, 0, 0, 0, 0});
        out.write(data, 0, third);
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD0});
        out.write(data, third, third);
        out.writeBytes(new byte[]{(byte) 0xFF, 0x00, (byte) 0xFF, (byte) 0xD1});
        out.write(data, 2 * third, half - 2 * third);
        out.writeBytes(segmentsAfterFirstScan);
        if (metadataBetweenScans) {
            var exif = new ByteArrayOutputStream();
            exif.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
            exif.writeBytes(data(32));
            jpegSegment(out, 0xE1, exif.toByteArray());
        }
        jpegSegment(out, 0xC4, huffmanTable(0x10));
        if (metadataBetweenScans) {
            jpegSegment(out, 0xFE, DirectoryFixtures.word().getBytes(US_ASCII));
        }
        // the AC scan: one component, spectral selection 1 to 63, no approximation
        jpegSegment(out, 0xDA, new byte[]{1, 1, 0, 1, 63, 0});
        out.write(data, half, data.length - half);
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD9});
        return out.toByteArray();
    }

    /** A {@code DHT} payload of one table of the given class and id, holding one code of length 1 for the value 0. */
    private static byte[] huffmanTable(int classAndId) {
        var table = new byte[1 + 16 + 1];
        table[0] = (byte) classAndId;
        table[1] = 1;
        return table;
    }

    /** A {@code RIFF} container of a WebP: the first chunk, a second one if given, and the metadata chunks if asked. */
    private static byte[] webp(byte[] first, byte[] second, boolean metadata) {
        var chunks = new ByteArrayOutputStream();
        chunks.writeBytes(first);
        chunks.writeBytes(second);
        if (metadata) {
            webpChunk(chunks, "EXIF", data(27));
            webpChunk(chunks, "XMP ", ("<x:xmpmeta>" + DirectoryFixtures.word() + "</x:xmpmeta>").getBytes(US_ASCII));
        }
        var out = new ByteArrayOutputStream();
        out.writeBytes("RIFF".getBytes(US_ASCII));
        u32le(out, chunks.size() + 4);
        out.writeBytes("WEBP".getBytes(US_ASCII));
        out.writeBytes(chunks.toByteArray());
        return out.toByteArray();
    }

    /** The chunk {@code VP8 } of a key frame: frame tag, start code, 14 bits each of width and height, then the data. */
    private static byte[] vp8(int width, int height, byte[] data) {
        var payload = new ByteArrayOutputStream();
        // a key frame tag, then the start code 9D 01 2A
        payload.writeBytes(new byte[]{0x10, 0x02, 0x00, (byte) 0x9D, 0x01, 0x2A});
        u16le(payload, width);
        u16le(payload, height);
        payload.writeBytes(data);
        var out = new ByteArrayOutputStream();
        webpChunk(out, "VP8 ", payload.toByteArray());
        return out.toByteArray();
    }

    /** The chunk {@code VP8L}: signature {@code 2F}, 14 bits each of width and height minus one, then the data. */
    private static byte[] vp8l(int width, int height, byte[] data) {
        var payload = new ByteArrayOutputStream();
        payload.write(0x2F);
        u32le(payload, (width - 1) | (height - 1) << 14);
        payload.writeBytes(data);
        var out = new ByteArrayOutputStream();
        webpChunk(out, "VP8L", payload.toByteArray());
        return out.toByteArray();
    }

    /** The chunk {@code VP8X}: the alpha flag and, with metadata, its flags, then the canvas size minus one. */
    private static byte[] vp8x(int width, int height, boolean metadata) {
        var payload = new ByteArrayOutputStream();
        payload.write(VP8X_ALPHA | (metadata ? VP8X_EXIF_AND_XMP : 0));
        payload.writeBytes(new byte[3]);
        u24le(payload, width - 1);
        u24le(payload, height - 1);
        var out = new ByteArrayOutputStream();
        webpChunk(out, "VP8X", payload.toByteArray());
        return out.toByteArray();
    }

    private static void jpegSegment(ByteArrayOutputStream out, int marker, byte[] data) {
        out.write(0xFF);
        out.write(marker);
        u16be(out, data.length + 2);
        out.writeBytes(data);
    }

    private static void webpChunk(ByteArrayOutputStream out, String type, byte[] data) {
        out.writeBytes(type.getBytes(US_ASCII));
        u32le(out, data.length);
        out.writeBytes(data);
        if ((data.length & 1) == 1) {
            out.write(0);
        }
    }

    private static void u16be(ByteArrayOutputStream out, int value) {
        out.write(value >>> 8);
        out.write(value);
    }

    private static void u32be(ByteArrayOutputStream out, int value) {
        u16be(out, value >>> 16);
        u16be(out, value);
    }

    private static void u16le(ByteArrayOutputStream out, int value) {
        out.write(value);
        out.write(value >>> 8);
    }

    private static void u24le(ByteArrayOutputStream out, int value) {
        u16le(out, value);
        out.write(value >>> 16);
    }

    private static void u32le(ByteArrayOutputStream out, int value) {
        u16le(out, value);
        u16le(out, value >>> 16);
    }
}
