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
import static de.cuioss.git.document.directory.ProfileImages.holds;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.stream.Stream;


import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-DIR-17: the check of a profile image by {@link ProfileImage} on images an independent encoder wrote, those of
 * {@code javax.imageio} ({@link RealImages}): an image decodes to the same pixels before and after the check, and a
 * part outside the kept ones, added to such an image with a location text in it, is gone afterwards while the pixels
 * stay.
 */
@EnableGeneratorController
@DisplayName("A profile image written by javax.imageio: GDR-DIR-17")
class ProfileImageDecodedTest {

    private static final String PNG = "png";
    private static final String JPEG = "jpeg";

    /** The JPEG marker {@code JPG0}, reserved for JPEG extensions (ITU-T T.81, Table B.1). */
    private static final int JPG0 = 0xF0;

    static Stream<Arguments> pictures() {
        return Stream.of(
                Arguments.of("PNG, truecolour", ProfileImage.Format.PNG,
                        RealImages.encoded(RealImages.picture(BufferedImage.TYPE_INT_RGB), PNG)),
                Arguments.of("PNG, truecolour with alpha", ProfileImage.Format.PNG,
                        RealImages.encoded(RealImages.picture(BufferedImage.TYPE_INT_ARGB), PNG)),
                Arguments.of("PNG, greyscale", ProfileImage.Format.PNG,
                        RealImages.encoded(RealImages.picture(BufferedImage.TYPE_BYTE_GRAY), PNG)),
                Arguments.of("PNG, palette with transparency", ProfileImage.Format.PNG,
                        RealImages.encoded(RealImages.paletted(), PNG)),
                Arguments.of("JPEG, colour", ProfileImage.Format.JPEG,
                        RealImages.encoded(RealImages.picture(BufferedImage.TYPE_INT_RGB), JPEG)),
                Arguments.of("JPEG, greyscale", ProfileImage.Format.JPEG,
                        RealImages.encoded(RealImages.picture(BufferedImage.TYPE_BYTE_GRAY), JPEG)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pictures")
    @DisplayName("GDR-DIR-17: an image of javax.imageio decodes to the same pixels before and after the check")
    void shouldKeepThePixels(String picture, ProfileImage.Format format, byte[] image) {
        var checked = value(ProfileImage.check(image));

        assertAll(picture,
                () -> assertEquals(format, checked.format(), "the detected format"),
                () -> assertArrayEquals(RealImages.pixels(image), RealImages.pixels(checked.content()),
                        "the pixels a decoder reads, with the width and the height"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pictures")
    @DisplayName("GDR-DIR-17: a part outside the kept ones, added to an image of javax.imageio with a location text, is removed and the pixels stay")
    void shouldRemoveAnAddedPartAndKeepThePixels(String picture, ProfileImage.Format format, byte[] image) {
        String text = ProfileImages.locationText();
        // a PNG takes the chunk of C2PA after its IHDR, a JPEG a segment of a reserved marker after its SOI
        byte[] withPart = format == ProfileImage.Format.PNG
                ? ProfileImages.afterPngHeader(image, ProfileImages.pngChunk("caBX", text.getBytes(US_ASCII)))
                : ProfileImages.inserted(image, 2, ProfileImages.segment(JPG0, text.getBytes(US_ASCII)));

        var checked = value(ProfileImage.check(withPart));

        assertAll(picture,
                () -> assertTrue(holds(withPart, text), "the fixture holds the text"),
                () -> assertFalse(holds(checked.content(), text), "location and camera text left in the added part"),
                () -> assertArrayEquals(value(ProfileImage.check(image)).content(), checked.content(),
                        "the image as it is checked without the part"),
                () -> assertArrayEquals(RealImages.pixels(image), RealImages.pixels(checked.content()),
                        "the pixels a decoder reads, with the width and the height"));
    }
}
