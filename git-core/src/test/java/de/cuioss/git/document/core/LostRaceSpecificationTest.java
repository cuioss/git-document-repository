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
package de.cuioss.git.document.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every document that lists the messages a leased push recognises as a lost race names exactly the set of
 * {@link JGitRepositoryOperations#LOST_RACE_MESSAGES}: a wording added to or removed from the set without the
 * documents, or a document that names a wording outside the set, fails this test.
 * <p>
 * A document is read from the reactor root, its whitespace folded to single spaces so a list may break across lines,
 * and the wordings are the back-quoted spans between the text that introduces the list and the text that follows it,
 * never the back-quoted spans of the rest of the document.
 */
@DisplayName("LOST_RACE_MESSAGES against the documents that list them")
class LostRaceSpecificationTest {

    /** A back-quoted span of AsciiDoc. */
    private static final Pattern QUOTED = Pattern.compile("`([^`]+)`");

    /** A run of whitespace, a line break included. */
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /**
     * One place a document lists the recognised wordings.
     *
     * @param document the document, relative to the reactor root
     * @param introduction the text right before the list, occurring once in the document
     * @param end the first text after the list
     */
    record Listing(Path document, String introduction, String end) {

        @Override
        public String toString() {
            return document.toString();
        }
    }

    /** The places, one per document. */
    static Stream<Listing> listings() {
        return Stream.of(
                new Listing(Path.of("doc", "specification", "git-core.adoc"),
                        "A leased update whose message is exactly one of", "(`JGitRepositoryOperations.LOST_RACE_MESSAGES`)"),
                new Listing(Path.of("doc", "specification", "general.adoc"),
                        "reported by the remote with one of the recognised texts, compared whole:",
                        "; a stale lock on the remote"),
                new Listing(Path.of("doc", "specification", "git-store.adoc"),
                        "with one of the texts `git-core` recognises, each compared whole:",
                        "; such a stale lease is retried"),
                new Listing(Path.of("doc", "clients", "pm-mcp-core.adoc"),
                        "answers with one of the recognised texts, compared whole:",
                        ", a stale lock on the remote included"));
    }

    /** Finds the reactor root from the working directory of the test, the module directory under Maven. */
    private static Path reactorRoot() {
        Path marker = Path.of("doc", "specification", "general.adoc");
        @Nullable Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve(marker))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("no " + marker + " above the working directory");
    }

    /**
     * Extracts the wordings a listing names.
     *
     * @param text the text of the document
     * @param listing the place of the list
     * @return the back-quoted spans between the introduction and the end, in document order
     * @throws IllegalStateException if the introduction does not occur exactly once or the end does not follow it
     */
    static List<String> wordings(String text, Listing listing) {
        String folded = WHITESPACE.matcher(text).replaceAll(" ");
        int start = folded.indexOf(listing.introduction());
        if (start < 0 || folded.indexOf(listing.introduction(), start + 1) >= 0) {
            throw new IllegalStateException(listing.document() + ": the introduction '" + listing.introduction()
                    + "' does not occur exactly once");
        }
        int from = start + listing.introduction().length();
        int to = folded.indexOf(listing.end(), from);
        if (to < 0) {
            throw new IllegalStateException(listing.document() + ": no '" + listing.end() + "' after the introduction");
        }
        List<String> found = new ArrayList<>();
        Matcher quoted = QUOTED.matcher(folded.substring(from, to));
        while (quoted.find()) {
            found.add(quoted.group(1));
        }
        return found;
    }

    /**
     * Describes how a documented list differs from the recognised set.
     *
     * @param document the document
     * @param documented the wordings the document names
     * @return the wordings missing from the document and those it names outside the set
     */
    private static String difference(Path document, List<String> documented) {
        Set<String> missing = new TreeSet<>(JGitRepositoryOperations.LOST_RACE_MESSAGES);
        documented.forEach(missing::remove);
        Set<String> extra = new TreeSet<>(documented);
        extra.removeAll(JGitRepositoryOperations.LOST_RACE_MESSAGES);
        return document + " differs from LOST_RACE_MESSAGES: missing " + missing + ", extra " + extra;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("listings")
    @DisplayName("the document names exactly the recognised lost-race wordings, each once")
    void documentNamesTheRecognisedSet(Listing listing) throws Exception {
        var text = Files.readString(reactorRoot().resolve(listing.document()));

        var documented = wordings(text, listing);

        assertAll(
                () -> assertEquals(JGitRepositoryOperations.LOST_RACE_MESSAGES, Set.copyOf(documented),
                        () -> difference(listing.document(), documented)),
                () -> assertEquals(documented.size(), new LinkedHashSet<>(documented).size(),
                        () -> listing.document() + " names a wording twice: " + documented));
    }

    @Test
    @DisplayName("the extraction reads the introduced list only, so a missing or an extra wording is seen")
    void extractionDetectsDifference() {
        var listing = new Listing(Path.of("doc.adoc"), "one of the texts:", "; after");
        var text = "`before` quoted elsewhere; one of the texts:\n  `failed to lock` and\n`other`; after `later`";

        var documented = wordings(text, listing);

        assertAll(
                () -> assertEquals(List.of("failed to lock", "other"), documented, "the spans of the list only"),
                () -> assertTrue(difference(listing.document(), documented).contains("extra [other]"),
                        "the extra wording is named"),
                () -> assertTrue(difference(listing.document(), documented).contains("incorrect old value provided"),
                        "a missing wording is named"),
                () -> assertThrows(IllegalStateException.class, () -> wordings("no list here", listing),
                        "a missing introduction fails"),
                () -> assertThrows(IllegalStateException.class,
                        () -> wordings("one of the texts: `a` one of the texts: `b`; after", listing),
                        "an introduction occurring twice fails"));
    }
}
