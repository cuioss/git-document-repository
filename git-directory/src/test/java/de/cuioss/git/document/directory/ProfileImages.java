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
 * with the chunks {@code VP8 }, {@code VP8L} and {@code VP8X}.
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
         * A PNG of {@code IHDR}, {@code IDAT} and {@code IEND}; metadata in {@code tEXt}, {@code iTXt} and {@code eXIf}.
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
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        var header = new ByteArrayOutputStream();
        u32be(header, width);
        u32be(header, height);
        // bit depth 8, colour type 2 (truecolour), compression, filter and interlace method 0
        header.writeBytes(new byte[]{8, 2, 0, 0, 0});
        pngChunk(out, "IHDR", header.toByteArray());
        if (metadata) {
            pngChunk(out, "tEXt", ("Author\0" + DirectoryFixtures.word()).getBytes(US_ASCII));
            pngChunk(out, "iTXt", ("Comment\0\0\0\0\0" + DirectoryFixtures.word()).getBytes(US_ASCII));
            pngChunk(out, "eXIf", data(24));
        }
        pngChunk(out, "IDAT", data);
        pngChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    /**
     * A JPEG: {@code SOI}, the JFIF {@code APP0}, the metadata segments if asked, {@code SOF0}, {@code SOS}, the scan and
     * {@code EOI}.
     */
    static byte[] jpeg(int width, int height, byte[] scan, boolean metadata) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD8});
        // JFIF 1.02, no units, density 1 by 1, no thumbnail
        jpegSegment(out, 0xE0, new byte[]{'J', 'F', 'I', 'F', 0, 1, 2, 0, 0, 1, 0, 1, 0, 0});
        if (metadata) {
            var exif = new ByteArrayOutputStream();
            exif.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
            exif.writeBytes(data(32));
            jpegSegment(out, 0xE1, exif.toByteArray());
            jpegSegment(out, 0xED, ("Photoshop 3.0\0" + DirectoryFixtures.word()).getBytes(US_ASCII));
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

    private static void pngChunk(ByteArrayOutputStream out, String type, byte[] data) {
        u32be(out, data.length);
        byte[] typeBytes = type.getBytes(US_ASCII);
        out.writeBytes(typeBytes);
        out.writeBytes(data);
        var crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        u32be(out, (int) crc.getValue());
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
