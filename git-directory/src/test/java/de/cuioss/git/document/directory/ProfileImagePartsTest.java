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
import static de.cuioss.git.document.directory.ProfileImages.animationFrame;
import static de.cuioss.git.document.directory.ProfileImages.canvasChunk;
import static de.cuioss.git.document.directory.ProfileImages.data;
import static de.cuioss.git.document.directory.ProfileImages.dimension;
import static de.cuioss.git.document.directory.ProfileImages.holds;
import static de.cuioss.git.document.directory.ProfileImages.inserted;
import static de.cuioss.git.document.directory.ProfileImages.locationText;
import static de.cuioss.git.document.directory.ProfileImages.losslessChunk;
import static de.cuioss.git.document.directory.ProfileImages.lossyChunk;
import static de.cuioss.git.document.directory.ProfileImages.pngChunk;
import static de.cuioss.git.document.directory.ProfileImages.pngOf;
import static de.cuioss.git.document.directory.ProfileImages.pngWith;
import static de.cuioss.git.document.directory.ProfileImages.segment;
import static de.cuioss.git.document.directory.ProfileImages.webpChunk;
import static de.cuioss.git.document.directory.ProfileImages.webpOf;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;


import de.cuioss.git.document.directory.ProfileImages.Sample;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-DIR-17: the parts of an image {@link ProfileImage} keeps, an allowlist, on images built byte by byte by
 * {@link ProfileImages}. A PNG keeps the chunks of its image, palette, transparency, colour and animation, a WebP its
 * canvas, colour profile, alpha, animation and bitstreams, a frame of a WebP animation its alpha and its bitstream, and
 * a JPEG its table, frame and scan segments. Every other part goes, a chunk the format does not define and the chunks
 * and segments other software writes metadata to among them, and with it the location text the fixture puts there;
 * every byte after the {@code IEND} of a PNG goes as well.
 * <p>
 * The chunk names are those of <a href="https://www.w3.org/TR/png-3/">PNG, Third Edition</a>, 11, and of
 * <a href="https://www.rfc-editor.org/rfc/rfc9649">RFC 9649</a>, 2.7; the markers those of
 * <a href="https://www.w3.org/Graphics/JPEG/itu-t81.pdf">ITU-T T.81</a>, Table B.1.
 */
@EnableGeneratorController
@DisplayName("The parts a profile image keeps: GDR-DIR-17")
class ProfileImagePartsTest {

    /** The {@code VP8X} flag of an ICC profile (RFC 9649, 2.7). */
    private static final int VP8X_ICC = 0x20;

    /** The {@code VP8X} flag of an alpha channel. */
    private static final int VP8X_ALPHA = 0x10;

    /** The {@code VP8X} flag of an animation. */
    private static final int VP8X_ANIMATION = 0x02;

    private static byte[] checked(byte[] image) {
        return value(ProfileImage.check(image)).content();
    }

    private static byte[] text(String text) {
        return text.getBytes(US_ASCII);
    }

    static Stream<Arguments> keptPngChunks() {
        return Stream.of(
                Arguments.of("PLTE", data(12)),
                Arguments.of("tRNS", data(4)),
                Arguments.of("cHRM", data(32)),
                Arguments.of("gAMA", data(4)),
                // the name of the profile, its zero byte and the compression method 0, then the compressed profile
                Arguments.of("iCCP", text("sRGB\0\0" + DirectoryFixtures.word())),
                Arguments.of("sBIT", data(3)),
                Arguments.of("sRGB", data(1)),
                Arguments.of("cICP", data(4)),
                Arguments.of("mDCV", data(24)),
                Arguments.of("cLLI", data(8)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("keptPngChunks")
    @DisplayName("GDR-DIR-17: a PNG keeps its palette, transparency and colour chunks byte for byte")
    void shouldKeepThePngChunk(String type, byte[] chunkData) {
        byte[] image = pngWith(dimension(), dimension(), data(), pngChunk(type, chunkData));

        assertArrayEquals(image, checked(image), "nothing is removed from a PNG with " + type);
    }

    @Test
    @DisplayName("GDR-DIR-17: an animated PNG keeps acTL, fcTL and fdAT, before and after its IDAT")
    void shouldKeepThePngAnimation() {
        byte[] image = pngOf(dimension(), dimension(), pngChunk("acTL", data(8)), pngChunk("fcTL", data(26)),
                pngChunk("IDAT", data()), pngChunk("fcTL", data(26)), pngChunk("fdAT", data()),
                pngChunk("IEND", new byte[0]));

        assertArrayEquals(image, checked(image), "nothing is removed from an animated PNG");
    }

    @ParameterizedTest(name = "{0}")
    // C2PA in caBX, Exif in zxIf, XMP in tXMP and meTa, a private and a critical chunk PNG does not define, the
    // chunks of its sections 11.3.4 and 11.3.5, which hold no part of the image, and three types that differ from a
    // kept one in case only, which are other chunks
    @ValueSource(strings = {"caBX", "zxIf", "tXMP", "meTa", "prVt", "JHDR", "bKGD", "hIST", "pHYs", "sPLT", "tIME",
            "plte", "iDAT", "Trns"})
    @DisplayName("GDR-DIR-17: a PNG chunk outside the kept ones is removed, before and after the image data")
    void shouldRemoveThePngChunk(String type) {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        String text = locationText();
        byte[] image = pngOf(width, height, pngChunk(type, text(text)), pngChunk("IDAT", data),
                pngChunk(type, text(text)), pngChunk("IEND", new byte[0]));

        byte[] stripped = checked(image);

        assertAll(type,
                () -> assertTrue(holds(image, text), "the fixture holds the text"),
                () -> assertFalse(holds(stripped, text), "location and camera text left in " + type),
                () -> assertArrayEquals(pngWith(width, height, data), stripped, "every other byte is kept"));
    }

    @Test
    @DisplayName("GDR-DIR-17: every byte after the IEND of a PNG is removed: a chunk, a text and a second PNG")
    void shouldRemoveWhatFollowsThePngEnd() {
        byte[] image = Sample.PNG.build();
        String text = locationText();
        byte[] chunk = pngChunk("eXIf", text(text));

        assertAll(
                () -> assertArrayEquals(image, checked(inserted(image, image.length, chunk)), "a chunk after IEND"),
                () -> assertArrayEquals(image, checked(inserted(image, image.length, text(text))), "a text after IEND"),
                () -> assertArrayEquals(image, checked(inserted(image, image.length, Sample.PNG.build(dimension(),
                        dimension(), data(), true))), "a second PNG with metadata after IEND"));
    }

    static Stream<Arguments> keptWebpChunks() {
        int width = dimension();
        int height = dimension();
        return Stream.of(
                Arguments.of("ICCP before a VP8L", webpOf(canvasChunk(width, height, VP8X_ICC),
                        webpChunk("ICCP", data()), losslessChunk(width, height, data()))),
                Arguments.of("ALPH before a VP8", webpOf(canvasChunk(width, height, VP8X_ALPHA),
                        webpChunk("ALPH", data()), lossyChunk(width, height, data()))),
                Arguments.of("ANIM and two ANMF, one with ALPH", webpOf(
                        canvasChunk(width, height, VP8X_ALPHA | VP8X_ANIMATION), webpChunk("ANIM", data(6)),
                        animationFrame(width, height, webpChunk("ALPH", data()), lossyChunk(width, height, data())),
                        animationFrame(width, height, losslessChunk(width, height, data())))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("keptWebpChunks")
    @DisplayName("GDR-DIR-17: an extended WebP keeps its colour profile, its alpha and its animation byte for byte")
    void shouldKeepTheWebpChunks(String chunks, byte[] image) {
        assertArrayEquals(image, checked(image), "nothing is removed from a WebP with " + chunks);
    }

    // the name is the index: a chunk type with a zero byte is no text for a report
    @ParameterizedTest(name = "chunk {index}")
    // C2PA, XMP under the type some software writes with a zero byte, and a chunk WebP does not define
    @ValueSource(strings = {"C2PA", "XMP\0", "ABCD"})
    @DisplayName("GDR-DIR-17: a WebP chunk outside the kept ones is removed, before and after the bitstream, and the RIFF size follows")
    void shouldRemoveTheWebpChunk(String type) {
        int width = dimension();
        int height = dimension();
        byte[] canvas = canvasChunk(width, height, VP8X_ALPHA);
        byte[] bitstream = losslessChunk(width, height, data());
        String text = locationText();
        byte[] image = webpOf(canvas, webpChunk(type, text(text)), bitstream, webpChunk(type, text(text)));

        byte[] stripped = checked(image);

        assertAll(
                () -> assertTrue(holds(image, text), "the fixture holds the text"),
                () -> assertFalse(holds(stripped, text), "location and camera text left in the chunk"),
                () -> assertArrayEquals(webpOf(canvas, bitstream), stripped, "every other byte is kept"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a simple WebP keeps its one bitstream chunk and nothing after it")
    void shouldKeepOnlyTheBitstreamOfASimpleWebp() {
        byte[] bitstream = losslessChunk(dimension(), dimension(), data());
        String text = locationText();
        byte[] image = webpOf(bitstream, webpChunk("C2PA", text(text)), webpChunk("ICCP", text(text)),
                lossyChunk(dimension(), dimension(), text(text)));

        byte[] stripped = checked(image);

        assertAll(
                () -> assertTrue(holds(image, text), "the fixture holds the text"),
                () -> assertArrayEquals(webpOf(bitstream), stripped, "the one chunk of the simple file format"));
    }

    @Test
    @DisplayName("GDR-DIR-17: a frame of a WebP animation keeps its alpha and its bitstream and nothing else")
    void shouldKeepOnlyAlphaAndBitstreamOfAFrame() {
        int width = dimension();
        int height = dimension();
        byte[] canvas = canvasChunk(width, height, VP8X_ALPHA | VP8X_ANIMATION);
        byte[] alpha = webpChunk("ALPH", data());
        byte[] bitstream = lossyChunk(width, height, data());
        String text = locationText();
        byte[] image = webpOf(canvas, animationFrame(width, height, 40, alpha, bitstream,
                webpChunk("EXIF", text(text)), webpChunk("XMP ", text(text)), webpChunk("ABCD", text(text))));

        byte[] stripped = checked(image);

        assertAll(
                () -> assertTrue(holds(image, text), "the fixture holds the text"),
                () -> assertFalse(holds(stripped, text), "location and camera text left in the frame"),
                () -> assertArrayEquals(webpOf(canvas, animationFrame(width, height, 40, alpha, bitstream)), stripped,
                        "the frame with its alpha and its bitstream, its size following"));
    }

    @ParameterizedTest(name = "marker {0}")
    // JPG, the first and the last JPGn, and the first and the last reserved marker RES
    @ValueSource(ints = {0xC8, 0xF0, 0xFD, 0x02, 0xBF})
    @DisplayName("GDR-DIR-17: a JPEG segment of a marker reserved for extensions is removed, before the first scan and between scans")
    void shouldRemoveTheReservedJpegSegment(int marker) {
        int width = dimension();
        int height = dimension();
        byte[] data = data();
        String text = locationText();
        byte[] baseline = ProfileImages.jpegWith(width, height, data, segment(marker, text(text)));
        byte[] progressive = ProfileImages.progressiveJpegWith(width, height, data, segment(marker, text(text)));

        assertAll(
                () -> assertTrue(holds(baseline, text) && holds(progressive, text), "the fixtures hold the text"),
                () -> assertArrayEquals(ProfileImages.jpegWith(width, height, data), checked(baseline),
                        "before the first scan, every other byte kept"),
                () -> assertArrayEquals(ProfileImages.progressiveJpegWith(width, height, data), checked(progressive),
                        "between the scans, every other byte kept"));
    }

    @ParameterizedTest(name = "marker {0}")
    // DAC, DNL, DHP and EXP; DQT, DHT, DRI, SOF0, SOF2 and SOS are in every image of ProfileImages
    @ValueSource(ints = {0xCC, 0xDC, 0xDE, 0xDF})
    @DisplayName("GDR-DIR-17: a JPEG keeps its table, frame and scan segments byte for byte, before the first scan and between scans")
    void shouldKeepTheDefinedJpegSegment(int marker) {
        byte[] baseline = ProfileImages.jpegWith(dimension(), dimension(), data(), segment(marker, data(4)));
        byte[] progressive = ProfileImages.progressiveJpegWith(dimension(), dimension(), data(),
                segment(marker, data(4)));

        assertAll(
                () -> assertArrayEquals(baseline, checked(baseline), "before the first scan"),
                () -> assertArrayEquals(progressive, checked(progressive), "between the scans"));
    }
}
