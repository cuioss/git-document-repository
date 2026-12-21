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

import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.email;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Map;


import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The check of a person's contacts against the catalog {@code communication-type} (GDR-DIR-16), on a catalog snapshot
 * read from a {@code git-testing} local remote: the type must exist and must not be retired when newly set, the value
 * must be non-blank, free of line breaks (every Unicode linebreak character), at most
 * {@value Contacts#MAX_VALUE_LENGTH} characters and match the pattern of its type whole, and a type holds at most one
 * preferred contact. Every refusal names the position and the rule, never a value (GDR-NFR-3).
 * <p>
 * The catalog is a literal, being the contract of the check; the values are generated words around it.
 */
@EnableGeneratorController
@DisplayName("Contacts: checked against the catalog communication-type (GDR-DIR-16)")
class ContactsTest {

    private static CatalogSnapshot snapshot(LocalRemote remote, String types) throws Exception {
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES, types));
        var alias = word();
        var configuration = value(DirectoryConfiguration.from(tree(directory(alias),
                DirectoryFixtures.EMPTY_DIRECTORY_ID)));
        var tip = value(MainTip.read(remote.repository(), CatalogSnapshot.scope(configuration)));
        return CatalogSnapshot.read(tip, configuration, alias, null);
    }

    private static StoreResult<List<PersonEntry.Contact>> check(LocalRemote remote,
            List<PersonEntry.Contact> contacts, List<PersonEntry.Contact> kept) throws Exception {
        return Contacts.check(contacts, kept, snapshot(remote, DirectoryFixtures.COMMUNICATION_TYPES));
    }

    private static void assertRefused(StoreResult<?> result, String detail, String value) {
        assertAll(
                () -> assertEquals(StoreOutcome.MALFORMED, result.outcome(), "refused as MALFORMED"),
                () -> assertEquals(detail, result.detail(), "the position and the rule"),
                () -> assertFalse(String.valueOf(result.detail()).contains(value), "the detail names no value"));
    }

    @Test
    @DisplayName("accepts contacts that match their types, several of one type, one of them preferred, in their order")
    void shouldAcceptMatchingContacts(@Remote LocalRemote remote) throws Exception {
        var contacts = List.of(email(true), email(false), new PersonEntry.Contact("phone", "+49 30 1234567", true));

        var result = check(remote, contacts, List.of());

        assertAll(
                () -> assertTrue(result.isOk(), () -> "accepted: " + result.detail()),
                () -> assertEquals(contacts, result.value(), "the contacts in their order"));
    }

    @Test
    @DisplayName("accepts no contacts, also without a catalog")
    void shouldAcceptNoContacts(@Remote LocalRemote remote) throws Exception {
        var result = Contacts.check(List.of(), List.of(), snapshot(remote, "- not a mapping\n"));

        assertEquals(List.of(), value(result), "no contacts need no catalog");
    }

    @Test
    @DisplayName("refuses a type the catalog does not hold, naming its position")
    void shouldRefuseUnknownType(@Remote LocalRemote remote) throws Exception {
        var value = word();
        var contacts = List.of(email(false), new PersonEntry.Contact(word(), value, false));

        var result = check(remote, contacts, List.of());

        assertRefused(result, "contacts[1]." + Contacts.UNKNOWN_TYPE, value);
    }

    @Test
    @DisplayName("refuses a contact newly set on a retired type")
    void shouldRefuseRetiredTypeNewlySet(@Remote LocalRemote remote) throws Exception {
        var value = "+49 30 7654321";
        var kept = List.of(new PersonEntry.Contact("fax", "+49 30 1111111", false));

        var result = check(remote, List.of(new PersonEntry.Contact("fax", value, false)), kept);

        assertRefused(result, "contacts[0]." + Contacts.RETIRED_TYPE, value);
    }

    @Test
    @DisplayName("keeps a contact unchanged on a type retired since")
    void shouldKeepUnchangedContactOfRetiredType(@Remote LocalRemote remote) throws Exception {
        var fax = new PersonEntry.Contact("fax", "+49 30 1111111", false);

        var result = check(remote, List.of(fax, email(true)), List.of(fax));

        assertTrue(result.isOk(), () -> "the kept contact stays allowed: " + result.detail());
    }

    @Test
    @DisplayName("refuses a value that matches its pattern only in part")
    void shouldRefuseValueNotMatchingWhole(@Remote LocalRemote remote) throws Exception {
        var value = word() + "@" + word() + " " + word();

        var result = check(remote, List.of(new PersonEntry.Contact("email", value, false)), List.of());

        assertRefused(result, "contacts[0]." + Contacts.NO_MATCH, value);
    }

    @Test
    @DisplayName("accepts a value of exactly the cap and refuses one character more")
    void shouldCapValueLength(@Remote LocalRemote remote) throws Exception {
        var domain = "@example.org";
        var atCap = "a".repeat(Contacts.MAX_VALUE_LENGTH - domain.length()) + domain;
        var aboveCap = "a" + atCap;
        var snapshot = snapshot(remote, DirectoryFixtures.COMMUNICATION_TYPES);

        var accepted = Contacts.check(List.of(new PersonEntry.Contact("email", atCap, false)), List.of(), snapshot);
        var refused = Contacts.check(List.of(new PersonEntry.Contact("email", aboveCap, false)), List.of(),
                snapshot);

        assertAll(
                () -> assertTrue(accepted.isOk(), () -> "a value of the cap: " + accepted.detail()),
                () -> assertRefused(refused, "contacts[0]." + Contacts.TOO_LONG, aboveCap));
    }

    @Test
    @DisplayName("refuses a value with a line feed or a carriage return, a blank value and an unpaired surrogate")
    void shouldRefuseUnwritableValues(@Remote LocalRemote remote) throws Exception {
        var local = word();
        var snapshot = snapshot(remote, DirectoryFixtures.COMMUNICATION_TYPES);

        var lineFeed = Contacts.check(List.of(new PersonEntry.Contact("email", local + "@a\nb", false)), List.of(),
                snapshot);
        var carriageReturn = Contacts.check(List.of(new PersonEntry.Contact("email", local + "@a\rb", false)),
                List.of(), snapshot);
        var blank = Contacts.check(List.of(new PersonEntry.Contact("email", " ", false)), List.of(), snapshot);
        var surrogate = Contacts.check(List.of(new PersonEntry.Contact("email", local + "@\uD800", false)),
                List.of(), snapshot);

        assertAll(
                () -> assertRefused(lineFeed, "contacts[0]." + Contacts.LINE_BREAK, local),
                () -> assertRefused(carriageReturn, "contacts[0]." + Contacts.LINE_BREAK, local),
                () -> assertRefused(blank, "contacts[0]." + Contacts.BLANK_VALUE, local),
                () -> assertRefused(surrogate, "contacts[0]." + Contacts.UNPAIRED_SURROGATE, local));
    }

    @Test
    // the e-mail pattern [^@\s]+@[^@\s]+ admits U+0085, U+2028 and U+2029, which Java's \s does not match, so only the
    // line-break rule refuses them; \R of java.util.regex.Pattern names every one of these characters
    @DisplayName("refuses a value with any other Unicode linebreak character: line tabulation, form feed, U+0085, U+2028, U+2029")
    void shouldRefuseEveryUnicodeLineBreak(@Remote LocalRemote remote) throws Exception {
        var local = word();
        var snapshot = snapshot(remote, DirectoryFixtures.COMMUNICATION_TYPES);
        var plain = Contacts.check(List.of(new PersonEntry.Contact("email", local + "@ab", false)), List.of(),
                snapshot);

        assertTrue(plain.isOk(), () -> "the value without a line break is accepted: " + plain.detail());
        for (String lineBreak : List.of("\u000B", "\f", "\u0085", "\u2028", "\u2029")) {
            var result = Contacts.check(List.of(new PersonEntry.Contact("email", local + "@a" + lineBreak + "b",
                    false)), List.of(), snapshot);
            assertRefused(result, "contacts[0]." + Contacts.LINE_BREAK, local);
        }
    }

    @Test
    @DisplayName("refuses a second preferred contact of one type, but not a preferred contact of another type")
    void shouldRefuseSecondPreferredOfOneType(@Remote LocalRemote remote) throws Exception {
        var second = email(true);
        var contacts = List.of(email(true), new PersonEntry.Contact("phone", "+49 30 1234567", true), second);

        var result = check(remote, contacts, List.of());

        assertRefused(result, "contacts[2]." + Contacts.SECOND_PREFERRED, second.value());
    }

    @Test
    // a*a*a*a*a* tries every split of a run of a's among its five quantifiers before it fails at the last character,
    // about 320^5 / 120 steps for a value of the cap, with no nested group a regex engine could remember; only the
    // budget of reads ends the match, so without it the call would not return in any useful time
    @DisplayName("refuses a value whose match takes more reads than the budget allows, in bounded time, naming no value")
    void shouldBoundCostlyMatch(@Remote LocalRemote remote) throws Exception {
        var snapshot = snapshot(remote, DirectoryFixtures.COMMUNICATION_TYPES + """
                - id: costly
                  name: Costly
                  pattern: 'a*a*a*a*a*'
                """);
        var value = "a".repeat(Contacts.MAX_VALUE_LENGTH - 1) + "!";
        var contacts = List.of(email(false), new PersonEntry.Contact("costly", value, false));

        var result = assertTimeoutPreemptively(Duration.ofSeconds(30), () -> Contacts.check(contacts, List.of(),
                snapshot), "the match ends at the budget");

        assertRefused(result, "contacts[1]." + Contacts.MATCH_TOO_COSTLY, value);
    }

    @Test
    @DisplayName("matches and misses values of the cap of the usual patterns within the budget")
    void shouldMatchValuesOfTheCapWithinTheBudget(@Remote LocalRemote remote) throws Exception {
        var snapshot = snapshot(remote, DirectoryFixtures.COMMUNICATION_TYPES + """
                - id: wide
                  name: Wide
                  pattern: '.*.*@.*'
                """);
        var domain = "@example.org";
        var email = "a".repeat(Contacts.MAX_VALUE_LENGTH - domain.length()) + domain;
        var phone = "+" + "1".repeat(Contacts.MAX_VALUE_LENGTH - 1);
        var noAt = "a".repeat(Contacts.MAX_VALUE_LENGTH);

        var matching = Contacts.check(List.of(new PersonEntry.Contact("email", email, false),
                        new PersonEntry.Contact("phone", phone, false), new PersonEntry.Contact("wide", email, false)),
                List.of(), snapshot);
        var missingEmail = Contacts.check(List.of(new PersonEntry.Contact("email", noAt, false)), List.of(),
                snapshot);
        var missingWide = Contacts.check(List.of(new PersonEntry.Contact("wide", noAt, false)), List.of(), snapshot);

        assertAll(
                () -> assertTrue(matching.isOk(), () -> "values of the cap match: " + matching.detail()),
                () -> assertRefused(missingEmail, "contacts[0]." + Contacts.NO_MATCH, noAt),
                () -> assertRefused(missingWide, "contacts[0]." + Contacts.NO_MATCH, noAt));
    }

    @Test
    @DisplayName("refuses every contact while the catalog communication-type is unreadable")
    void shouldRefuseWithUnreadableCatalog(@Remote LocalRemote remote) throws Exception {
        var contact = email(false);

        var result = Contacts.check(List.of(contact), List.of(), snapshot(remote, "- not a mapping\n"));

        assertRefused(result, "contacts: " + CatalogSnapshot.UNREADABLE, contact.value());
    }
}
