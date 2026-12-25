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

import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;

import javax.imageio.ImageIO;

import de.cuioss.test.generator.Generators;

/**
 * Test helper of {@code git-directory}, not a test class: images written and read by {@code javax.imageio} of the JDK,
 * an encoder and a decoder that share nothing with {@link ProfileImage} and {@link ProfileImages}. A test encodes a
 * picture of generated pixels, passes it through {@link ProfileImage#check(byte[])} and compares what the decoder
 * reads from it before and after.
 */
final class RealImages {

    /** The width of a picture, in pixels. */
    private static final int WIDTH = 24;

    /** The height of a picture, in pixels. */
    private static final int HEIGHT = 16;

    private RealImages() {
        // static helpers only
    }

    /**
     * A picture of generated pixels.
     *
     * @param type the type of the picture, a constant of {@link BufferedImage} other than
     *             {@link BufferedImage#TYPE_BYTE_INDEXED}
     * @return the picture
     */
    static BufferedImage picture(int type) {
        var picture = new BufferedImage(WIDTH, HEIGHT, type);
        var colours = Generators.integers();
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                picture.setRGB(x, y, colours.next());
            }
        }
        return picture;
    }

    /**
     * A picture of generated pixels over a palette of four colours, each with a transparency of its own, which a PNG
     * writer stores as {@code PLTE} and {@code tRNS}.
     *
     * @return the picture
     */
    static BufferedImage paletted() {
        byte[] red = {0, (byte) 0xFF, 0x20, (byte) 0x80};
        byte[] green = {0, 0x10, (byte) 0xFF, (byte) 0x80};
        byte[] blue = {0, 0x30, 0x40, (byte) 0xFF};
        byte[] alpha = {0, (byte) 0xFF, (byte) 0x80, 0x40};
        var picture = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_BYTE_INDEXED,
                new IndexColorModel(8, red.length, red, green, blue, alpha));
        var entries = Generators.integers(0, red.length - 1);
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                picture.getRaster().setSample(x, y, 0, entries.next());
            }
        }
        return picture;
    }

    /**
     * Encodes a picture.
     *
     * @param picture the picture
     * @param format  the format name of {@code javax.imageio}, {@code png} or {@code jpeg}
     * @return the encoded image
     * @throws IllegalStateException if no writer of the format takes the picture
     */
    static byte[] encoded(BufferedImage picture, String format) {
        var out = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(picture, format, out)) {
                throw new IllegalStateException("no writer of " + format + " for the picture");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /**
     * Decodes an image.
     *
     * @param image the encoded image
     * @return the width, the height and then every pixel as ARGB, row by row
     * @throws NullPointerException if no reader takes the image
     */
    static int[] pixels(byte[] image) {
        BufferedImage picture;
        try {
            picture = Objects.requireNonNull(ImageIO.read(new ByteArrayInputStream(image)), "a decodable image");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        int width = picture.getWidth();
        int height = picture.getHeight();
        int[] pixels = new int[2 + width * height];
        pixels[0] = width;
        pixels[1] = height;
        picture.getRGB(0, 0, width, height, pixels, 2, width);
        return pixels;
    }
}
