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

import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static de.cuioss.git.document.directory.ProfileImages.data;
import static de.cuioss.git.document.directory.ProfileImages.dimension;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import de.cuioss.git.document.directory.ProfileImages.Sample;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-DIR-17: the check of a profile image by {@link ProfileImage}, on images built byte by byte by
 * {@link ProfileImages}: each accepted format passes, SVG and every other format, an image above 256 KiB and one wider
 * or higher than 4096 pixels are refused, a forged or truncated header is a {@link StoreOutcome#MALFORMED} result and
 * never an exception, and the metadata of each format is removed while every other byte, the image data among them,
 * stays as it is. Of a JPEG the metadata are removed wherever they stand: before the first scan, between scans and
 * after the end of the primary image. Before its first scan a JPEG keeps its ICC profile, its Adobe segment and, in a
 * rebuilt Exif segment, its orientation, and nothing else of Exif.
 */
@EnableGeneratorController
@DisplayName("The check of a profile image: GDR-DIR-17")
class ProfileImageTest {

    /** The bytes of a PNG before its image data: signature, {@code IHDR}, and the length and type of {@code IDAT}. */
    private static final int PNG_HEAD = 8 + 25 + 8;

    /** The bytes of a PNG around its image data: {@link #PNG_HEAD}, the CRC of {@code IDAT} and {@code IEND}. */
    private static final int PNG_FRAME = PNG_HEAD + 4 + 12;

    private static StoreResult<ProfileImage.Checked> check(byte[] image) {
        return assertDoesNotThrow(() -> ProfileImage.check(image), "a result, never an exception");
    }

    private static void assertRefused(String detail, StoreResult<ProfileImage.Checked> result, String message) {
        assertAll(message,
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), () -> "refused: " + result.detail()),
                () -> assertEquals(detail, result.detail(), "the rule"));
    }

    /** The bytes of a list of unsigned values. */
    private static byte[] bytes(int... values) {
        byte[] bytes = new byte[values.length];
        for (int index = 0; index < values.length; index++) {
            bytes[index] = (byte) values[index];
        }
        return bytes;
    }

    /** A WebP of one {@code VP8L} chunk of 5 bytes whose first byte is the given signature, padded to an even size. */
    private static byte[] losslessWebp(int signature) {
        var out = new ByteArrayOutputStream();
        out.writeBytes("RIFF".getBytes(US_ASCII));
        // the RIFF size: WEBP, the chunk header of 8 bytes, 5 bytes of data and 1 byte of padding
        out.writeBytes(bytes(18, 0, 0, 0));
        out.writeBytes("WEBPVP8L".getBytes(US_ASCII));
        out.writeBytes(bytes(5, 0, 0, 0));
        // the signature, then 14 bits each of width minus one and height minus one, all zero: 1 by 1 pixels
        out.writeBytes(bytes(signature, 0, 0, 0, 0, 0));
        return out.toByteArray();
    }

    /**
     * A JPEG whose frame header ends after the high byte of its width, a length field of 6, or holds the whole width
     * and one component, a length field of 8; then an empty scan and the end of the image. A reader that skipped the
     * check of the length would read the low byte of the width of the short header from the next marker, and accept it.
     */
    private static byte[] jpegWithFrameLength(boolean whole) {
        var out = new ByteArrayOutputStream();
        // SOI, then SOF0 with precision 8, height 16 and the high byte of the width
        out.writeBytes(bytes(0xFF, 0xD8, 0xFF, 0xC0, 0, whole ? 8 : 6, 8, 0, 16, 0));
        if (whole) {
            // the low byte of the width 16 and the number of components
            out.writeBytes(bytes(16, 1));
        }
        // SOS without components, one byte of entropy-coded data, then EOI
        out.writeBytes(bytes(0xFF, 0xDA, 0, 2, 0, 0xFF, 0xD9));
        return out.toByteArray();
    }

    @Test
    // each refused input has a control that differs from it only in the checked byte and passes, so the input reaches
    // exactly the refusal it names
    @DisplayName("GDR-DIR-17: a JPEG ending before any scan, a JPEG frame header shorter than 8 and a VP8L chunk without its signature are refused as unreadable")
    void shouldRefuseTheUnreachedHeaders() {
        byte[] endBeforeScan = bytes(0xFF, 0xD8, 0xFF, 0xD9);

        assertAll(
                () -> assertRefused(ProfileImage.UNREADABLE, check(endBeforeScan), "the end before any scan"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(jpegWithFrameLength(false)),
                        "a frame header shorter than 8"),
                () -> assertEquals(StoreOutcome.OK, check(jpegWithFrameLength(true)).outcome(),
                        "the control of both: a frame header of 8 and a scan before the end"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(losslessWebp(0x2E)), "a VP8L without 2F"),
                () -> assertEquals(StoreOutcome.OK, check(losslessWebp(0x2F)).outcome(),
                        "the control: a VP8L with 2F"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Sample.class)
    @DisplayName("GDR-DIR-17: each accepted format passes with its format and, holding no metadata, its bytes unchanged")
    void shouldAcceptEachFormat(Sample sample) {
        byte[] image = sample.build();

        var checked = value(check(image));

        assertAll(
                () -> assertEquals(sample.format(), checked.format(), "the detected format"),
                () -> assertArrayEquals(image, checked.content(), "nothing is removed from an image without metadata"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Sample.class, names = {"PNG", "JPEG", "JPEG_PROGRESSIVE", "WEBP_EXTENDED"})
    @DisplayName("GDR-DIR-17: the metadata of each format is removed and every other byte, the image data among them, is kept")
    void shouldRemoveMetadata(Sample sample) {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        byte[] withMetadata = sample.build(width, height, data, true);
        byte[] withoutMetadata = sample.build(width, height, data, false);

        var checked = value(check(withMetadata));

        assertAll(
                () -> assertNotEquals(withoutMetadata.length, withMetadata.length, "the fixture holds metadata"),
                () -> assertEquals(sample.format(), checked.format(), "the detected format"),
                () -> assertArrayEquals(withoutMetadata, checked.content(),
                        "exactly the metadata is removed, the image data are unchanged"),
                () -> assertArrayEquals(withoutMetadata, value(check(checked.content())).content(),
                        "the stripped image passes again unchanged"));
    }

    @Test
    @DisplayName("GDR-DIR-17: an APP1 Exif and a COM between two scans are removed, the scans, tables and restart markers kept")
    void shouldRemoveMetadataBetweenScans() {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        byte[] withMetadata = ProfileImages.progressiveJpeg(width, height, data, false, true);
        byte[] withoutMetadata = ProfileImages.progressiveJpeg(width, height, data, false, false);

        var checked = value(check(withMetadata));

        assertAll(
                () -> assertEquals(2, count(withMetadata, 0xDA), "the fixture holds two scans"),
                () -> assertEquals(1, count(withMetadata, 0xE1), "the fixture holds an APP1 between the scans"),
                () -> assertEquals(1, count(withMetadata, 0xFE), "the fixture holds a COM between the scans"),
                () -> assertArrayEquals(withoutMetadata, checked.content(),
                        "exactly the APP1 and the COM are removed, every other byte is kept"),
                () -> assertEquals(2, count(checked.content(), 0xDA), "both scans are kept"),
                () -> assertEquals(2, count(checked.content(), 0xC4), "both DHT are kept"),
                () -> assertEquals(1, count(checked.content(), 0xD0), "the first restart marker is kept"),
                () -> assertEquals(1, count(checked.content(), 0xD1), "the second restart marker is kept"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a COM before the first scan is removed")
    void shouldRemoveCommentBeforeFirstScan() {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        byte[] withComment = ProfileImages.progressiveJpeg(width, height, data, true, false);
        byte[] withoutComment = ProfileImages.progressiveJpeg(width, height, data, false, false);

        var checked = value(check(withComment));

        assertAll(
                () -> assertEquals(1, count(withComment, 0xFE), "the fixture holds a COM"),
                () -> assertArrayEquals(withoutComment, checked.content(), "exactly the COM is removed"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a second JPEG with its own APP1 appended after the EOI of the primary image is removed")
    void shouldRemoveImageAppendedAfterEoi() {
        byte[] primary = Sample.JPEG_PROGRESSIVE.build(dimension(), dimension(), data(), false);
        byte[] appended = Sample.JPEG.build(dimension(), dimension(), data(), true);
        byte[] image = concat(primary, appended);

        var checked = value(check(image));

        assertAll(
                () -> assertEquals(1, count(appended, 0xE1), "the appended image holds an APP1"),
                () -> assertArrayEquals(primary, checked.content(), "every byte after the primary EOI is removed"),
                () -> assertEquals(0, count(checked.content(), 0xE1), "no APP1 is left"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a JPEG that reaches no EOI and one truncated inside a later segment are MALFORMED results")
    void shouldRefuseJpegWithoutEoi() {
        byte[] image = Sample.JPEG_PROGRESSIVE.build(dimension(), dimension(), data(), true);
        byte[] withoutEoi = Arrays.copyOf(image, image.length - 2);
        byte[] secondStartInsteadOfEoi = concat(withoutEoi, Sample.JPEG.build());
        // inside the DHT between the scans: its marker, its length and one byte of its table
        byte[] truncatedInSecondTable = Arrays.copyOf(image, indexOfMarker(image, 0xC4, 2) + 5);

        assertAll(
                () -> assertRefused(ProfileImage.UNREADABLE, check(withoutEoi), "no EOI"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(secondStartInsteadOfEoi),
                        "a second SOI where the EOI belongs"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(truncatedInSecondTable),
                        "truncated inside the DHT between the scans"));
    }

    @Test
    @DisplayName("GDR-DIR-17: SVG, with and without an XML declaration, and a format other than PNG, JPEG and WebP are refused")
    void shouldRefuseSvgAndUnknownFormats() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1\" height=\"1\"><title>" + word()
                + "</title></svg>";
        byte[] gif = concat("GIF89a".getBytes(US_ASCII), data());
        byte[] bmp = concat("BM".getBytes(US_ASCII), data());

        assertAll(
                () -> assertRefused(ProfileImage.NOT_AN_IMAGE, check(svg.getBytes(UTF_8)), "SVG"),
                () -> assertRefused(ProfileImage.NOT_AN_IMAGE,
                        check(("<?xml version=\"1.0\"?>\n" + svg).getBytes(UTF_8)), "SVG with a declaration"),
                () -> assertRefused(ProfileImage.NOT_AN_IMAGE, check(gif), "GIF"),
                () -> assertRefused(ProfileImage.NOT_AN_IMAGE, check(bmp), "BMP"),
                () -> assertRefused(ProfileImage.NOT_AN_IMAGE, check(new byte[0]), "no content"));
    }

    @Test
    @DisplayName("GDR-DIR-17: an image of 256 KiB passes and one of a byte more is refused")
    void shouldBoundTheSize() {
        byte[] largest = ProfileImages.png(dimension(), dimension(), data(ProfileImage.MAX_BYTES - PNG_FRAME), false);
        byte[] tooLarge = ProfileImages.png(dimension(), dimension(), data(ProfileImage.MAX_BYTES - PNG_FRAME + 1),
                false);

        assertAll(
                () -> assertEquals(ProfileImage.MAX_BYTES, largest.length, "the fixture is at the limit"),
                () -> assertEquals(ProfileImage.Format.PNG, value(check(largest)).format(), "at the limit"),
                () -> assertRefused(ProfileImage.TOO_LARGE, check(tooLarge), "a byte above"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a JPEG of 256 KiB whose rebuilt Exif orientation makes it larger is refused, one that stays at the limit passes")
    void shouldBoundTheSizeAfterTheExifIsRebuilt() {
        int width = dimension();
        int height = dimension();
        boolean little = Generators.booleans().next();
        int orientation = Generators.integers(2, 8).next();
        byte[] shortExif = ProfileImages.orientationWithoutNextIfd(little, orientation);
        int frame = ProfileImages.jpegWith(width, height, new byte[0], shortExif).length;
        int growth = ProfileImages.orientationOnly(little, orientation).length - shortExif.length;
        byte[] atTheLimit = ProfileImages.jpegWith(width, height, data(ProfileImage.MAX_BYTES - frame), shortExif);
        byte[] growsToTheLimit = ProfileImages.jpegWith(width, height,
                data(ProfileImage.MAX_BYTES - frame - growth), shortExif);

        var checked = value(check(growsToTheLimit));

        assertAll(
                () -> assertEquals(4, growth, "the rebuilt segment holds the offset of the next IFD"),
                () -> assertEquals(ProfileImage.MAX_BYTES, atTheLimit.length, "the fixture is at the limit"),
                () -> assertRefused(ProfileImage.TOO_LARGE, check(atTheLimit),
                        "the rebuilt orientation would make it larger than the limit"),
                () -> assertEquals(ProfileImage.MAX_BYTES, checked.content().length,
                        "the image that grows to the limit passes at the limit"),
                () -> assertEquals(1, count(checked.content(), 0xE1), "its orientation is kept"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Sample.class)
    @DisplayName("GDR-DIR-17: a width or height of 4096 passes, and 4097 is refused, read from the header of each format")
    void shouldBoundTheDimensions(Sample sample) {
        int limit = ProfileImage.MAX_DIMENSION;
        int other = dimension();

        assertAll(
                () -> assertTrue(check(sample.build(limit, other, data(), false)).isOk(), "the widest"),
                () -> assertTrue(check(sample.build(other, limit, data(), false)).isOk(), "the highest"),
                () -> assertRefused(ProfileImage.TOO_WIDE, check(sample.build(limit + 1, other, data(), false)),
                        "one pixel wider"),
                () -> assertRefused(ProfileImage.TOO_WIDE, check(sample.build(other, limit + 1, data(), false)),
                        "one pixel higher"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a PNG without IDAT, an extended WebP without a bitstream and a frame without one hold no image data and are refused")
    void shouldRefuseImagesWithoutImageData() {
        int width = dimension();
        int height = dimension();
        byte[] lossless = ProfileImages.losslessChunk(width, height, data());
        byte[] lossy = ProfileImages.lossyChunk(width, height, data());

        assertAll(
                () -> assertRefused(ProfileImage.UNREADABLE, check(ProfileImages.pngWithoutImageData(width, height)),
                        "a PNG of IHDR and IEND"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(ProfileImages.extendedWebp(width, height)),
                        "a VP8X alone"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(ProfileImages.extendedWebp(width, height,
                        ProfileImages.animationFrame(width, height))), "a frame without a bitstream"),
                () -> assertTrue(check(ProfileImages.extendedWebp(width, height, lossless)).isOk(),
                        "the control: a VP8X with a VP8L"),
                () -> assertTrue(check(ProfileImages.extendedWebp(width, height,
                                ProfileImages.animationFrame(width, height, lossy))).isOk(),
                        "the control: a VP8X with a frame that holds a VP8"));
    }

    @Test
    @DisplayName("GDR-DIR-17: after a VP8X a bitstream above 4096 pixels is refused as too wide, one or a frame beyond the canvas as unreadable")
    void shouldCheckTheBitstreamsAfterTheCanvas() {
        int canvas = Generators.integers(1, 64).next();
        int above = Generators.integers(ProfileImage.MAX_DIMENSION + 1, 16_383).next();

        assertAll(
                () -> assertRefused(ProfileImage.TOO_WIDE, check(ProfileImages.extendedWebp(canvas, canvas,
                        ProfileImages.losslessChunk(above, canvas, data()))), "a VP8L wider than the limit"),
                () -> assertRefused(ProfileImage.TOO_WIDE, check(ProfileImages.extendedWebp(canvas, canvas,
                        ProfileImages.losslessChunk(canvas, above, data()))), "a VP8L higher than the limit"),
                () -> assertRefused(ProfileImage.TOO_WIDE, check(ProfileImages.extendedWebp(canvas, canvas,
                        ProfileImages.lossyChunk(above, canvas, data()))), "a VP8 wider than the limit"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(ProfileImages.extendedWebp(canvas, canvas,
                        ProfileImages.lossyChunk(canvas + 1, canvas, data()))), "a VP8 wider than the canvas"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(ProfileImages.extendedWebp(canvas, canvas,
                        ProfileImages.losslessChunk(canvas, canvas + 1, data()))), "a VP8L higher than the canvas"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(ProfileImages.extendedWebp(canvas, canvas,
                        ProfileImages.animationFrame(canvas + 1, canvas, ProfileImages.losslessChunk(1, 1, data())))),
                        "a frame wider than the canvas"),
                () -> assertRefused(ProfileImage.UNREADABLE, check(ProfileImages.extendedWebp(canvas, canvas,
                        ProfileImages.animationFrame(canvas, canvas,
                                ProfileImages.losslessChunk(canvas, canvas + 1, data())))),
                        "a bitstream higher than its frame"),
                () -> assertTrue(check(ProfileImages.extendedWebp(canvas, canvas,
                                ProfileImages.losslessChunk(canvas, canvas, data()))).isOk(),
                        "the control: a VP8L of the canvas size"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Sample.class)
    @DisplayName("GDR-DIR-17: every truncation of an image is a MALFORMED result, never an exception")
    void shouldRefuseEveryTruncation(Sample sample) {
        byte[] image = sample.build(dimension(), dimension(), data(), true);

        int signature = signatureLength(sample.format());

        for (int length = 0; length < image.length; length++) {
            var result = check(Arrays.copyOf(image, length));
            // a cut shorter than the signature of the format leaves no format to detect
            String expected = length < signature ? ProfileImage.NOT_AN_IMAGE : ProfileImage.UNREADABLE;
            assertAll("cut at " + length,
                    () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused"),
                    () -> assertEquals(expected, result.detail(), "no format below the signature, else unreadable"));
        }
    }

    /** The length of the signature {@link ProfileImage} detects a format by: PNG 8, JPEG 3, WebP 12 bytes. */
    private static int signatureLength(ProfileImage.Format format) {
        return switch (format) {
            case PNG -> 8;
            case JPEG -> 3;
            case WEBP -> 12;
        };
    }

    /** The orientations other than the normal one, in both byte orders. */
    static Stream<Arguments> orientations() {
        return Stream.of(true, false).flatMap(little -> IntStream.rangeClosed(2, 8)
                .mapToObj(orientation -> Arguments.of(little ? "II" : "MM", little, orientation)));
    }

    @ParameterizedTest(name = "{0}, orientation {2}")
    @MethodSource("orientations")
    @DisplayName("GDR-DIR-17: an Exif APP1 with an orientation from 2 to 8 is replaced by one that holds only the orientation")
    void shouldKeepOnlyTheOrientation(String order, boolean little, int orientation) {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        byte[] exif = ProfileImages.exif(little, orientation, 3, 1);
        byte[] image = ProfileImages.jpegWith(width, height, data, ProfileImages.segment(0xE1, exif));
        byte[] expected = ProfileImages.jpegWith(width, height, data,
                ProfileImages.orientationOnly(little, orientation));

        var checked = value(check(image));

        assertAll(order,
                () -> assertArrayEquals(expected, checked.content(),
                        "a minimal Exif with the orientation, no Make, GPS or thumbnail, the image data unchanged"),
                () -> assertArrayEquals(expected, value(check(checked.content())).content(),
                        "the stripped image passes again unchanged"));
    }

    @Test
    @DisplayName("GDR-DIR-17: of two Exif APP1 before the first scan only the orientation of the first is kept")
    void shouldKeepTheOrientationOfTheFirstExifOnly() {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        byte[] image = ProfileImages.jpegWith(width, height, data,
                ProfileImages.segment(0xE1, ProfileImages.exif(true, 6, 3, 1)),
                ProfileImages.segment(0xE1, ProfileImages.exif(false, 3, 3, 1)));

        var checked = value(check(image));

        assertArrayEquals(ProfileImages.jpegWith(width, height, data, ProfileImages.orientationOnly(true, 6)),
                checked.content(), "the second Exif is dropped");
    }

    /** Exif payloads that hold no orientation to keep, each dropped whole without refusing the image. */
    static Stream<Arguments> exifWithoutOrientation() {
        byte[] little = ProfileImages.exif(true, 6, 3, 1);
        byte[] big = ProfileImages.exif(false, 6, 3, 1);
        return Stream.of(
                Arguments.of("the normal orientation 1", ProfileImages.exif(true, 1, 3, 1)),
                Arguments.of("no orientation tag", ProfileImages.exif(false, -1, 3, 1)),
                Arguments.of("orientation 0", ProfileImages.exif(true, 0, 3, 1)),
                Arguments.of("orientation 9", ProfileImages.exif(false, 9, 3, 1)),
                Arguments.of("orientation of the type LONG", ProfileImages.exif(true, 6, 4, 1)),
                Arguments.of("orientation of the count 2", ProfileImages.exif(false, 6, 3, 2)),
                Arguments.of("only the Exif header", new byte[]{'E', 'x', 'i', 'f', 0, 0}),
                Arguments.of("no byte order", patched(little, 6, 'I', 'M')),
                Arguments.of("not the number 42", patched(big, 8, 0, 43)),
                Arguments.of("IFD0 beyond the segment", patched(big, 10, 0x7F, 0, 0, 0)),
                Arguments.of("IFD0 inside the TIFF header", patched(big, 10, 0, 0, 0, 4)),
                Arguments.of("more entries than the segment holds", patched(little, 14, 0x7F, 0x7F)),
                Arguments.of("cut inside the orientation entry", Arrays.copyOf(little, 6 + 8 + 2 + 12 + 6)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("exifWithoutOrientation")
    @DisplayName("GDR-DIR-17: an Exif APP1 without an orientation to keep, or one that cannot be read, is dropped whole")
    void shouldDropExifWithoutOrientation(String exif, byte[] payload) {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        byte[] image = ProfileImages.jpegWith(width, height, data, ProfileImages.segment(0xE1, payload));

        var checked = value(check(image));

        assertArrayEquals(ProfileImages.jpegWith(width, height, data), checked.content(),
                "no Exif is left and the image is not refused");
    }

    @Test
    @DisplayName("GDR-DIR-17: an ICC profile in APP2 and an Adobe APP14 before the first scan are kept byte for byte")
    void shouldKeepTheColourSegments() {
        byte[] icc = concat("ICC_PROFILE\0".getBytes(US_ASCII), concat(new byte[]{1, 1}, data(48)));
        // Adobe, version 100, flags 0 and 0, transform 1 (YCbCr)
        byte[] adobe = {'A', 'd', 'o', 'b', 'e', 0, 100, 0, 0, 0, 0, 1};
        byte[] image = ProfileImages.jpegWith(dimension(), dimension(), data(), ProfileImages.segment(0xE2, icc),
                ProfileImages.segment(0xEE, adobe));

        var checked = value(check(image));

        assertArrayEquals(image, checked.content(), "both colour segments and every other byte are kept");
    }

    @Test
    @DisplayName("GDR-DIR-17: a JFIF APP0 is rebuilt with a thumbnail of 0 by 0, its version, units and densities kept")
    void shouldRemoveTheJfifThumbnail() {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        // JFIF 1.01, dots per inch, density 72 by 96
        byte[] fields = {'J', 'F', 'I', 'F', 0, 1, 1, 1, 0, 72, 0, 96};
        // a thumbnail of 2 by 1 pixels, three bytes each
        byte[] withThumbnail = concat(fields, concat(new byte[]{2, 1}, data(6)));
        byte[] image = ProfileImages.jpegWith(width, height, data, ProfileImages.segment(0xE0, withThumbnail));
        byte[] expected = ProfileImages.jpegWith(width, height, data,
                ProfileImages.segment(0xE0, concat(fields, new byte[]{0, 0})));

        var checked = value(check(image));

        assertAll(
                () -> assertArrayEquals(expected, checked.content(), "no thumbnail is left, every other byte is kept"),
                () -> assertArrayEquals(expected, value(check(checked.content())).content(),
                        "the stripped image passes again unchanged"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a JFIF APP0 too short for its fixed fields and a JFXX thumbnail extension are dropped")
    void shouldDropWhatIsNoWholeJfifSegment() {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        // the fixed fields end one byte early: one thumbnail dimension is missing
        byte[] tooShort = {'J', 'F', 'I', 'F', 0, 1, 2, 0, 0, 1, 0, 1, 0};
        // the extension code 0x13: a thumbnail of 2 by 1 pixels, three bytes each
        byte[] extension = concat(new byte[]{'J', 'F', 'X', 'X', 0, 0x13, 2, 1}, data(6));
        byte[] image = ProfileImages.jpegWith(width, height, data, ProfileImages.segment(0xE0, tooShort),
                ProfileImages.segment(0xE0, extension));

        var checked = value(check(image));

        assertArrayEquals(ProfileImages.jpegWith(width, height, data), checked.content(), "both segments are dropped");
    }

    /** {@code APP2} and {@code APP14} segments that are no ICC profile and no Adobe segment of its defined length. */
    static Stream<Arguments> otherColourPayloads() {
        return Stream.of(
                Arguments.of("APP2 FlashPix", 0xE2, concat("FPXR\0".getBytes(US_ASCII), data(16))),
                // a nonzero byte right after the identifier, so the generated data never complete ICC_PROFILE and its
                // zero byte
                Arguments.of("APP2 ICC_PROFILE without its zero byte", 0xE2, concat("ICC_PROFILE".getBytes(US_ASCII),
                        concat(new byte[]{(byte) Generators.integers(1, 0xFE).next().intValue()}, data(15)))),
                Arguments.of("APP14 Adobe longer than defined",
                        0xEE, new byte[]{'A', 'd', 'o', 'b', 'e', 0, 100, 0, 0, 0, 0, 1, 7}),
                Arguments.of("APP14 Adobe shorter than defined", 0xEE, new byte[]{'A', 'd', 'o', 'b', 'e', 0, 100}),
                Arguments.of("APP14 of another writer", 0xEE, concat("Other".getBytes(US_ASCII), data(7))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("otherColourPayloads")
    @DisplayName("GDR-DIR-17: an APP2 or APP14 that is no ICC profile and no defined Adobe segment is dropped")
    void shouldDropOtherColourPayloads(String segment, int marker, byte[] payload) {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        byte[] image = ProfileImages.jpegWith(width, height, data, ProfileImages.segment(marker, payload));

        var checked = value(check(image));

        assertArrayEquals(ProfileImages.jpegWith(width, height, data), checked.content(), "the segment is dropped");
    }

    @Test
    @DisplayName("GDR-DIR-17: an ICC profile, an Adobe APP14 and an Exif orientation after the first scan are dropped")
    void shouldDropColourAndOrientationAfterTheFirstScan() {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        byte[] icc = concat("ICC_PROFILE\0".getBytes(US_ASCII), concat(new byte[]{1, 1}, data(48)));
        byte[] adobe = {'A', 'd', 'o', 'b', 'e', 0, 100, 0, 0, 0, 0, 1};
        byte[] image = ProfileImages.progressiveJpegWith(width, height, data, ProfileImages.segment(0xE2, icc),
                ProfileImages.segment(0xEE, adobe), ProfileImages.segment(0xE1, ProfileImages.exif(true, 6, 3, 1)));

        var checked = value(check(image));

        assertAll(
                () -> assertEquals(1, count(image, 0xE2), "the fixture holds an APP2 between the scans"),
                () -> assertArrayEquals(ProfileImages.progressiveJpegWith(width, height, data), checked.content(),
                        "the three segments are dropped, every other byte is kept"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a JFIF APP0 with a thumbnail after the first scan is rebuilt without the thumbnail")
    void shouldRemoveTheJfifThumbnailAfterTheFirstScan() {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        // JFIF 1.02, dots per centimetre, density 28 by 28
        byte[] fields = {'J', 'F', 'I', 'F', 0, 1, 2, 2, 0, 28, 0, 28};
        // a thumbnail of 1 by 2 pixels, three bytes each
        byte[] withThumbnail = concat(fields, concat(new byte[]{1, 2}, data(6)));
        byte[] image = ProfileImages.progressiveJpegWith(width, height, data,
                ProfileImages.segment(0xE0, withThumbnail));
        byte[] expected = ProfileImages.progressiveJpegWith(width, height, data,
                ProfileImages.segment(0xE0, concat(fields, new byte[]{0, 0})));

        var checked = value(check(image));

        assertAll(
                () -> assertEquals(2, count(image, 0xDA), "the fixture holds two scans"),
                () -> assertArrayEquals(expected, checked.content(),
                        "the APP0 between the scans holds no thumbnail, every other byte is kept"),
                () -> assertArrayEquals(expected, value(check(checked.content())).content(),
                        "the stripped image passes again unchanged"));
    }

    /** Images whose header is forged: each detected by its signature, but with a structure the reader refuses. */
    static Stream<Arguments> forgedHeaders() {
        byte[] png = Sample.PNG.build();
        byte[] jpeg = Sample.JPEG.build();
        byte[] webp = Sample.WEBP_EXTENDED.build();
        byte[] lossy = Sample.WEBP_LOSSY.build();
        return Stream.of(
                Arguments.of("PNG: IHDR of 12 bytes", patched(png, 11, 12)),
                Arguments.of("PNG: first chunk not IHDR", patched(png, 12, 'I', 'D', 'A', 'T')),
                Arguments.of("PNG: chunk type of no letters", patched(png, 12, '1', 'H', 'D', 'R')),
                Arguments.of("PNG: width 0", patched(png, 16, 0, 0, 0, 0)),
                Arguments.of("PNG: IDAT longer than the file", patched(png, 33, 0x7F, 0xFF, 0xFF, 0xFF)),
                Arguments.of("PNG: no IEND", Arrays.copyOf(png, png.length - 12)),
                Arguments.of("JPEG: scan before the frame header", jpegWithoutFrame()),
                Arguments.of("JPEG: APP0 longer than the file", patched(jpeg, 4, 0x7F, 0xFF)),
                Arguments.of("JPEG: segment length below 2", patched(jpeg, 4, 0, 1)),
                // SOI and the 18 bytes of APP0, then the frame header must start with a marker
                Arguments.of("JPEG: no marker after APP0", patched(jpeg, 20, 0x00)),
                Arguments.of("JPEG: a second SOI", patched(jpeg, 3, 0xD8)),
                Arguments.of("JPEG: no EOI", patched(jpeg, jpeg.length - 1, 0xD8)),
                Arguments.of("WebP: RIFF size not that of the file", patched(webp, 4, webp[4] + 2)),
                Arguments.of("WebP: first chunk of an unknown type", patched(webp, 12, 'A', 'B', 'C', 'D')),
                Arguments.of("WebP: chunk longer than the file", patched(webp, 19, 0x7F)),
                Arguments.of("WebP: VP8 without its start code", patched(lossy, 23, 0x00)),
                Arguments.of("WebP: no chunk", riffWithoutChunks()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("forgedHeaders")
    @DisplayName("GDR-DIR-17: a forged header is a MALFORMED result naming the rule, never an exception")
    void shouldRefuseForgedHeader(String forgery, byte[] image) {
        assertRefused(ProfileImage.UNREADABLE, check(image), forgery);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Sample.class)
    @DisplayName("GDR-DIR-17: the upload check accepts the bytes of its format in any pieces, and no other content")
    void shouldCheckTheUploadBySignature(Sample sample) {
        byte[] image = sample.build();
        byte[] other = (sample.format() == ProfileImage.Format.PNG ? Sample.JPEG : Sample.PNG).build();

        assertAll(
                () -> assertTrue(fed(sample.format(), image), "the bytes of the format"),
                () -> assertFalse(fed(sample.format(), other), "the bytes of another format"),
                () -> assertFalse(fed(sample.format(), Arrays.copyOf(image, 2)), "fewer bytes than a signature"),
                () -> assertFalse(fed(sample.format(), word().getBytes(UTF_8)), "text"));
    }

    @Test
    @DisplayName("GDR-DIR-17: the id of a format names its file beside the entry, and an unknown id names no format")
    void shouldNameTheFormatAndItsFile() {
        String pseudonym = new Pseudonyms().next();

        assertAll(
                () -> Arrays.stream(ProfileImage.Format.values()).forEach(format -> assertEquals(Optional.of(format),
                        ProfileImage.Format.of(format.id()), format::name)),
                () -> assertEquals(Optional.empty(), ProfileImage.Format.of("svg"), "SVG is no format"),
                () -> assertEquals(Optional.empty(), ProfileImage.Format.of("PNG"), "the id is lower case"),
                () -> assertEquals("persons/" + pseudonym + ".webp", ProfileImage.path(pseudonym,
                        ProfileImage.Format.WEBP), "the file beside the entry"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a checked image compares by value, copies its content and renders no byte")
    void shouldKeepTheCheckedContent() {
        byte[] image = Sample.PNG.build();
        var checked = new ProfileImage.Checked(ProfileImage.Format.PNG, image);
        image[image.length - 1] ^= 1;

        byte[] content = checked.content();
        content[0] ^= 1;

        assertAll(
                () -> assertNotEquals(image[image.length - 1], checked.content()[image.length - 1],
                        "the component is copied"),
                () -> assertNotEquals(content[0], checked.content()[0], "the accessor returns a copy"),
                () -> assertEquals(new ProfileImage.Checked(ProfileImage.Format.PNG, checked.content()), checked,
                        "equal by value"),
                () -> assertEquals(new ProfileImage.Checked(ProfileImage.Format.PNG, checked.content()).hashCode(),
                        checked.hashCode(), "the same hash code"),
                () -> assertNotEquals(new ProfileImage.Checked(ProfileImage.Format.JPEG, checked.content()), checked,
                        "another format differs"),
                () -> assertEquals("Checked[format=PNG, length=" + image.length + "]", checked.toString(),
                        "the format and the length only"));
    }

    /** Feeds an image to the upload check of a format in generated pieces and returns its decision. */
    private static boolean fed(ProfileImage.Format format, byte[] image) {
        var check = ProfileImage.uploadCheck(format);
        int offset = 0;
        while (offset < image.length) {
            int length = Math.min(Generators.integers(1, 5).next(), image.length - offset);
            check.update(image, offset, length);
            offset += length;
        }
        return check.accepted();
    }

    /** A copy of an image with bytes replaced from an offset on. */
    private static byte[] patched(byte[] image, int offset, int... bytes) {
        byte[] copy = image.clone();
        for (int index = 0; index < bytes.length; index++) {
            copy[offset + index] = (byte) bytes[index];
        }
        return copy;
    }

    /** A JPEG whose scan comes before any frame header. */
    private static byte[] jpegWithoutFrame() {
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xDA, 0, 8, 1, 1, 0, 0, 63, 0});
        out.writeBytes(data());
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD9});
        return out.toByteArray();
    }

    /** A {@code RIFF} container of a WebP that holds no chunk. */
    private static byte[] riffWithoutChunks() {
        return new byte[]{'R', 'I', 'F', 'F', 4, 0, 0, 0, 'W', 'E', 'B', 'P'};
    }

    /** The number of markers {@code FF} and {@code marker} in an image. */
    private static int count(byte[] image, int marker) {
        int count = 0;
        for (int index = 0; index < image.length - 1; index++) {
            if ((image[index] & 0xff) == 0xFF && (image[index + 1] & 0xff) == marker) {
                count++;
            }
        }
        return count;
    }

    /** The position of the given occurrence, counted from 1, of the marker {@code FF} and {@code marker} in an image. */
    private static int indexOfMarker(byte[] image, int marker, int occurrence) {
        int seen = 0;
        for (int index = 0; index < image.length - 1; index++) {
            if ((image[index] & 0xff) == 0xFF && (image[index + 1] & 0xff) == marker && ++seen == occurrence) {
                return index;
            }
        }
        throw new IllegalArgumentException("marker not found: " + marker);
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] joined = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }
}
