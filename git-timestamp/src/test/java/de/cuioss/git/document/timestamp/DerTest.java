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
package de.cuioss.git.document.timestamp;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import java.time.Instant;
import java.util.HexFormat;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * GDR-TSA-1 and GDR-TSA-2: the DER reader and writer of {@code git-timestamp} round-trip the types RFC 3161 needs, and
 * refuse a malformed input with the checked {@link Der.DerException}, never an unchecked exception.
 */
@EnableGeneratorController
@DisplayName("GDR-TSA-1: DER reader and writer")
class DerTest {

    private static final HexFormat HEX = HexFormat.of();

    /**
     * The largest second arc under the first arc 2 whose combined first subidentifier {@code 2 * 40 + second}
     * (X.690, 8.19.4) is still {@link Long#MAX_VALUE}, the largest subidentifier the reader accepts.
     */
    private static final long LARGEST_SECOND_ARC_UNDER_2 = Long.MAX_VALUE - 80;

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 127, 128, 255, 256, -1, -128, -129, Long.MAX_VALUE, Long.MIN_VALUE})
    @DisplayName("Should round-trip an INTEGER in its minimal encoding")
    void shouldRoundTripInteger(long value) throws Exception {
        byte[] encoded = Der.integer(value);

        assertEquals(BigInteger.valueOf(value), Der.parse(encoded).integer(), "value");
    }

    @Test
    @DisplayName("Should encode known values as X.690 states them")
    void shouldEncodeKnownValues() {
        assertAll(
                () -> assertEquals("020100", HEX.formatHex(Der.integer(0)), "INTEGER 0"),
                () -> assertEquals("02020080", HEX.formatHex(Der.integer(128)), "INTEGER 128"),
                () -> assertEquals("0101ff", HEX.formatHex(Der.bool(true)), "BOOLEAN TRUE"),
                () -> assertEquals("0500", HEX.formatHex(Der.nullValue()), "NULL"),
                () -> assertEquals("0609608648016503040201", HEX.formatHex(Der.oid(TimeStampRequests.SHA_256)),
                        "OID of SHA-256"),
                () -> assertEquals("170d3236313132343132303030305a",
                        HEX.formatHex(Der.utcTime(Instant.parse("2026-11-24T12:00:00Z"))), "UTCTime"),
                () -> assertEquals("180f32303236313132343132303030305a",
                        HEX.formatHex(Der.generalizedTime(Instant.parse("2026-11-24T12:00:00Z"))),
                        "GeneralizedTime"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.16.840.1.101.3.4.2.1", "1.2.840.113549.1.9.16.1.4", "0.0", "2.999.1",
            "1.3.6.1.5.5.7.3.8"})
    @DisplayName("Should round-trip an OBJECT IDENTIFIER")
    void shouldRoundTripOid(String oid) throws Exception {
        assertEquals(oid, Der.parse(Der.oid(oid)).oid(), "dotted form");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.999.1", "1.39", "2.0"})
    @DisplayName("Should round-trip a first subidentifier of one or more octets")
    void shouldRoundTripFirstSubidentifier(String oid) throws Exception {
        assertEquals(oid, Der.parse(Der.oid(oid)).oid(), "dotted form");
    }

    @Test
    @DisplayName("Should round-trip the largest first subidentifier the reader accepts")
    void shouldRoundTripFirstSubidentifierAtReaderLimit() {
        String boundary = "2." + LARGEST_SECOND_ARC_UNDER_2;

        assertAll(
                () -> assertEquals(boundary, Der.parse(Der.oid(boundary)).oid(), "boundary"),
                () -> assertEquals(boundary + ".5", Der.parse(Der.oid(boundary + ".5")).oid(), "boundary and arc"));
    }

    @Test
    @DisplayName("Should refuse in the writer the first subidentifier one above the reader's limit")
    void shouldRefuseFirstSubidentifierAboveReaderLimit() {
        String above = "2." + (LARGEST_SECOND_ARC_UNDER_2 + 1);

        var thrown = assertThrows(IllegalArgumentException.class, () -> Der.oid(above));

        assertEquals("not an object identifier: " + above, thrown.getMessage(), "message");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.9223372036854775807", "1.40", "3.0", "-1.0", "0.-1", "1.2.-3"})
    @DisplayName("Should refuse in the writer an object identifier the reader refuses")
    void shouldRefuseOidOutsideReaderRange(String oid) {
        var thrown = assertThrows(IllegalArgumentException.class, () -> Der.oid(oid));

        assertEquals("not an object identifier: " + oid, thrown.getMessage(), "message");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1.x", "a.1", "1.2.z"})
    @DisplayName("Should still refuse a single arc or a non-numeric arc")
    void shouldRefuseSingleOrNonNumericArc(String oid) {
        assertThrows(IllegalArgumentException.class, () -> Der.oid(oid));
    }

    @Test
    @DisplayName("Should round-trip long contents with lengths of two and three octets")
    void shouldRoundTripLongLengths() throws Exception {
        for (int size : new int[]{127, 128, 255, 256, 65_535, 65_536}) {
            byte[] content = octets(size);

            assertArrayEquals(content, Der.parse(Der.octetString(content)).octets(), () -> "size " + size);
        }
    }

    @Test
    @DisplayName("Should round-trip a nested sequence, an explicit tag and a time")
    void shouldRoundTripStructure() throws Exception {
        Instant time = Instant.parse("2026-11-24T08:46:33Z");
        byte[] encoded = Der.sequence(Der.integer(1), Der.explicit(0, Der.octetString(new byte[]{9})),
                Der.generalizedTime(time), Der.bitString(new byte[]{1, 2}));

        var children = Der.parse(encoded).children(Der.TAG_SEQUENCE);

        assertAll(
                () -> assertEquals(4, children.size(), "children"),
                () -> assertEquals(BigInteger.ONE, children.getFirst().integer(), "integer"),
                () -> assertArrayEquals(new byte[]{9}, children.get(1).inner().octets(), "explicit"),
                () -> assertEquals(time, children.get(2).generalizedTime(), "time"),
                () -> assertDoesNotThrow(() -> children.get(3).checkBitString(), "bits"),
                () -> assertArrayEquals(encoded, Der.parse(encoded).encoded(), "encoding"));
    }

    @Test
    @DisplayName("Should sort the elements of a SET OF by their encodings")
    void shouldSortSetOf() throws Exception {
        var set = Der.parse(Der.setOf(Der.integer(300), Der.integer(2), Der.integer(1))).children(Der.SET);

        assertAll(
                () -> assertEquals(BigInteger.ONE, set.getFirst().integer(), "first"),
                () -> assertEquals(BigInteger.TWO, set.get(1).integer(), "second"),
                () -> assertEquals(BigInteger.valueOf(300), set.get(2).integer(), "third"));
    }

    @Test
    @DisplayName("Should read a GeneralizedTime with a fraction of seconds")
    void shouldReadFraction() throws Exception {
        byte[] encoded = Der.tlv(Der.GENERALIZED_TIME, "20261124084633.25Z".getBytes(US_ASCII));

        assertEquals(Instant.parse("2026-11-24T08:46:33.250Z"), Der.parse(encoded).generalizedTime(), "time");
    }

    @Test
    @DisplayName("Should read a fraction of more than nine digits, truncated to nanoseconds")
    void shouldReadLongFraction() throws Exception {
        byte[] encoded = Der.tlv(Der.GENERALIZED_TIME, "20261124084633.1234567891Z".getBytes(US_ASCII));

        assertEquals(Instant.parse("2026-11-24T08:46:33.123456789Z"), Der.parse(encoded).generalizedTime(), "time");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",               // nothing
            "30",             // no length
            "3005020101",     // content beyond the input
            "3080020101 0000",// indefinite length
            "308101",         // length out of bounds
            "30810100",       // long form for a short length
            "3082000100",     // leading zero length octet
            "3085000000000100", // five length octets
            "1f0100",         // multi-octet tag
            "02010100",       // octets after the element
            "020100ff"        // octets after the element
    })
    @DisplayName("Should refuse a malformed top-level framing in parse alone")
    void shouldRefuseMalformedStructure(String hex) {
        byte[] input = HEX.parseHex(hex.replace(" ", ""));

        assertThrows(Der.DerException.class, () -> Der.parse(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "30020281",       // child length out of bounds
            "30020201",       // child content beyond the parent
            "30031f0100",     // child with a multi-octet tag
            "3004 0280 0000", // child of indefinite length
            "3004 02810100"   // child with a long form for a short length
    })
    @DisplayName("Should accept the framing of a parent but refuse its malformed children")
    void shouldRefuseMalformedChildren(String hex) throws Exception {
        var parent = Der.parse(HEX.parseHex(hex.replace(" ", "")));

        assertThrows(Der.DerException.class, parent::children);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0200", "02020001", "0202ff80"})
    @DisplayName("Should refuse an empty or non-minimal INTEGER")
    void shouldRefuseMalformedInteger(String hex) {
        assertThrows(Der.DerException.class, () -> Der.parse(HEX.parseHex(hex)).integer());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0600", "060180", "06028001", "060188",
            // an arc of 2^63, one above Long.MAX_VALUE
            "060b2b81808080808080808000"})
    @DisplayName("Should refuse an empty, non-minimal, truncated or too large OBJECT IDENTIFIER")
    void shouldRefuseMalformedOid(String hex) {
        assertThrows(Der.DerException.class, () -> Der.parse(HEX.parseHex(hex)).oid());
    }

    @ParameterizedTest
    @ValueSource(strings = {"20261124084633", "20261124084633+0100", "20261324084633Z", "2026112408463aZ",
            "20261124084633.Z", "20261124084633.50Z", "20261124084633,5Z", "20261124084633.5aZ",
            "20261124084633.12345678910Z",
            "20261124084660Z"})
    @DisplayName("Should refuse a GeneralizedTime that is not DER in UTC")
    void shouldRefuseMalformedTime(String text) {
        byte[] encoded = Der.tlv(Der.GENERALIZED_TIME, text.getBytes(US_ASCII));

        assertThrows(Der.DerException.class, () -> Der.parse(encoded).generalizedTime());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0300",     // without the octet of the unused bits
            "03020800", // eight unused bits
            "030101",   // no bits, one of them unused
            "03020701"  // an unused bit that is set
    })
    @DisplayName("Should refuse a BIT STRING that is not DER (X.690, 8.6.2 and 11.2)")
    void shouldRefuseMalformedBitString(String hex) throws Exception {
        var element = Der.parse(HEX.parseHex(hex));

        assertThrows(Der.DerException.class, element::checkBitString);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0100", "0102ffff", "010101"})
    @DisplayName("Should refuse a BOOLEAN of another length than one octet or of another value than 00 and FF")
    void shouldRefuseMalformedBoolean(String hex) throws Exception {
        var element = Der.parse(HEX.parseHex(hex));

        assertThrows(Der.DerException.class, element::bool);
    }

    @Test
    @DisplayName("Should refuse a wrong tag and children of a primitive")
    void shouldRefuseWrongTypes() throws Exception {
        var integer = Der.parse(Der.integer(1));

        assertAll(
                () -> assertThrows(Der.DerException.class, integer::octets, "wrong tag"),
                () -> assertThrows(Der.DerException.class, integer::children, "primitive"),
                () -> assertThrows(Der.DerException.class,
                        () -> Der.parse(Der.explicit(0, Der.concat(Der.integer(1), Der.integer(2)))).inner(),
                        "two elements under an explicit tag"));
    }

    @Test
    @DisplayName("Should never throw an unchecked exception on random input")
    void shouldSurviveRandomInput() {
        var sizes = Generators.integers(0, 63);
        assertDoesNotThrow(() -> {
            for (int run = 0; run < 2_000; run++) {
                byte[] input = octets(sizes.next());
                try {
                    walk(Der.parse(input), 0);
                } catch (Der.DerException e) {
                    assertFalse(e.getMessage().isBlank(), "the refusal names a rule");
                }
            }
        }, "no unchecked exception escapes the reader");
    }

    private static byte[] octets(int size) {
        var octets = Generators.integers(0, 0xFF);
        byte[] drawn = new byte[size];
        for (int index = 0; index < size; index++) {
            drawn[index] = octets.next().byteValue();
        }
        return drawn;
    }

    private static void walk(Der.Element element, int depth) throws Der.DerException {
        if (depth > 64) {
            return;
        }
        if ((element.tag() & 0x20) != 0) {
            for (Der.Element child : element.children()) {
                walk(child, depth + 1);
            }
        }
    }

    @Test
    @DisplayName("Should render an element without its content")
    void shouldRenderWithoutContent() throws Exception {
        var element = Der.parse(Der.octetString(new byte[]{0x41, 0x42}));

        assertEquals("Der.Element[tag=0x4, length=2]", element.toString(), "rendering");
    }
}
