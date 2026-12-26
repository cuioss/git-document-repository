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

import static de.cuioss.git.document.directory.DirectoryFixtures.attestation;
import static de.cuioss.git.document.directory.DirectoryFixtures.catalogs;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.loggedIn;
import static de.cuioss.git.document.directory.DirectoryFixtures.mainCommit;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static de.cuioss.git.document.directory.ProfileImages.afterPngHeader;
import static de.cuioss.git.document.directory.ProfileImages.canvasChunk;
import static de.cuioss.git.document.directory.ProfileImages.data;
import static de.cuioss.git.document.directory.ProfileImages.holds;
import static de.cuioss.git.document.directory.ProfileImages.inserted;
import static de.cuioss.git.document.directory.ProfileImages.losslessChunk;
import static de.cuioss.git.document.directory.ProfileImages.pngChunk;
import static de.cuioss.git.document.directory.ProfileImages.webpChunk;
import static de.cuioss.git.document.directory.ProfileImages.webpOf;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.stream.Stream;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GDR-DIR-17: what the person directory {@code git} stores of a profile image that carries a location text in a part
 * outside the kept ones, through a real {@code StoreWriter} of the persons' repository over a {@code git-testing}
 * local remote: the image file on {@code main} and the image read through {@link GitPersonDirectory#image(String)}
 * hold the image without that part, and so not the text. The PNG is written by {@code javax.imageio}
 * ({@link RealImages}), the WebP built by {@link ProfileImages}.
 */
@EnableGeneratorController
@DisplayName("The profile image as stored: GDR-DIR-17")
class ProfileImageStoredTest {

    private static final String AUTHORITY = "https://idp.example";
    private static final Set<Membership> MEMBERSHIPS = Set.of(new Membership("catalogs/team/payments",
            "catalogs/role/security-champion"));

    @TempDir
    Path temp;

    /** A PNG of {@code javax.imageio} without any part the check removes. */
    private static byte[] png() {
        return RealImages.encoded(RealImages.picture(BufferedImage.TYPE_INT_ARGB), "png");
    }

    /** An extended WebP without any part the check removes. */
    private static byte[] webp() {
        int width = ProfileImages.dimension();
        int height = ProfileImages.dimension();
        // the flag of an alpha channel, which the check keeps
        return webpOf(canvasChunk(width, height, 0x10), losslessChunk(width, height, data()));
    }

    /** A PNG with a chunk of the type holding the text, right after its header. */
    private static BiFunction<byte[], String, byte[]> pngChunkOf(String type) {
        return (image, text) -> afterPngHeader(image, pngChunk(type, text.getBytes(US_ASCII)));
    }

    /** A WebP with a chunk of the type holding the text at its end, the size of the container following. */
    private static BiFunction<byte[], String, byte[]> webpChunkOf(String type) {
        return (image, text) -> {
            byte[] chunk = webpChunk(type, text.getBytes(US_ASCII));
            byte[] longer = inserted(image, image.length, chunk);
            int riffSize = longer.length - 8;
            for (int index = 0; index < 4; index++) {
                longer[4 + index] = (byte) (riffSize >>> 8 * index);
            }
            return longer;
        };
    }

    static Stream<Arguments> partsWithALocation() {
        return Stream.of(
                Arguments.of("PNG: C2PA in caBX", ProfileImage.Format.PNG, png(), pngChunkOf("caBX")),
                Arguments.of("PNG: Exif in zxIf", ProfileImage.Format.PNG, png(), pngChunkOf("zxIf")),
                Arguments.of("PNG: XMP in tXMP", ProfileImage.Format.PNG, png(), pngChunkOf("tXMP")),
                Arguments.of("PNG: XMP in meTa", ProfileImage.Format.PNG, png(), pngChunkOf("meTa")),
                Arguments.of("PNG: bytes after IEND", ProfileImage.Format.PNG, png(),
                        (BiFunction<byte[], String, byte[]>) (image, text) -> inserted(image, image.length,
                                text.getBytes(US_ASCII))),
                Arguments.of("WebP: C2PA in C2PA", ProfileImage.Format.WEBP, webp(), webpChunkOf("C2PA")),
                Arguments.of("WebP: XMP in XMP with a zero byte", ProfileImage.Format.WEBP, webp(),
                        webpChunkOf("XMP\0")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("partsWithALocation")
    @DisplayName("GDR-DIR-17: a location text in a part outside the kept ones is in no stored image")
    void shouldStoreNoLocationText(String part, ProfileImage.Format format, byte[] image,
            BiFunction<byte[], String, byte[]> withPart, @Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        String alias = word();
        String text = ProfileImages.locationText();
        byte[] uploaded = withPart.apply(image, text);
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons, DirectoryFixtures.signing())) {
            value(persons.attach(opened.writer(), opened.repository(), catalogs(opened)));
            var pair = loggedIn(persons, AUTHORITY);
            value(persons.create(pair.authority(), pair.subject(), word(), MEMBERSHIPS, List.of(), attestation()));
            String pseudonym = value(persons.pseudonym(pair.authority(), pair.subject()));

            value(persons.saveImage(pair, attestation(), pseudonym, new ByteArrayInputStream(uploaded),
                    uploaded.length));
            byte[] onMain = imageOnMain(remote.repository(), ProfileImage.path(pseudonym, format));
            byte[] read = read(persons, pseudonym);

            assertAll(part,
                    () -> assertTrue(holds(uploaded, text), "the upload holds the text"),
                    () -> assertFalse(holds(onMain, text), "location and camera text left in the image file on main"),
                    () -> assertFalse(holds(read, text), "location and camera text left in the image as read"),
                    () -> assertArrayEquals(image, onMain, "the image file holds the image without the part"),
                    () -> assertArrayEquals(image, read, "the read answers the image without the part"));
        }
    }

    /** The bytes of the image file at a path on the tip of {@code main}. */
    private static byte[] imageOnMain(Repository repository, String path) throws IOException {
        try (var walk = TreeWalk.forPath(repository, path, mainCommit(repository).getTree())) {
            return repository.open(Objects.requireNonNull(walk, "the image file on main").getObjectId(0)).getBytes();
        }
    }

    /** The bytes {@link GitPersonDirectory#image(String)} streams for a pseudonym. */
    private static byte[] read(GitPersonDirectory persons, String pseudonym) throws IOException {
        try (var content = value(persons.image(pseudonym))) {
            return content.stream().readAllBytes();
        }
    }
}
