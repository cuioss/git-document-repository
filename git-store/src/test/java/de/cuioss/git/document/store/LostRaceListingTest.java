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
package de.cuioss.git.document.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


import de.cuioss.git.document.core.JGitRepositoryOperations;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The design document of {@code git-store} lists the messages a leased push of {@code git-core} recognises as a lost
 * race; that listing names exactly the set of {@code JGitRepositoryOperations.LOST_RACE_MESSAGES}, each once.
 * <p>
 * The document is read from the directory of this module, its whitespace folded to single spaces so the list may
 * break across lines, and the wordings are the back-quoted spans between the sentence that introduces the list and the
 * text that follows it, never the back-quoted spans of the rest of the document.
 */
@DisplayName("LOST_RACE_MESSAGES against the listing of the git-store design document")
class LostRaceListingTest {

    /** The text right before the list; it occurs once in the document. */
    static final String INTRODUCTION = "with one of the texts `git-core` recognises, each compared whole:";

    /** The first text after the list. */
    static final String END = "; such a stale lease is retried";

    /** A back-quoted span of AsciiDoc. */
    private static final Pattern QUOTED = Pattern.compile("`([^`]+)`");

    /** A run of whitespace, a line break included. */
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /** The design document, relative to the module directory, the working directory of the test under Maven. */
    private static final Path DOCUMENT = Path.of("doc", "design.adoc");

    /**
     * The recognised set {@code JGitRepositoryOperations.LOST_RACE_MESSAGES} of {@code git-core}. The constant is
     * package-private, so the test reads it reflectively rather than widening the API of {@code git-core}; the tests run
     * on the class path, where the field can be made accessible.
     */
    private static final Set<String> LOST_RACE_MESSAGES = recognisedSet();

    @SuppressWarnings("unchecked")
    private static Set<String> recognisedSet() {
        try {
            Field field = JGitRepositoryOperations.class.getDeclaredField("LOST_RACE_MESSAGES");
            field.setAccessible(true);
            return Set.copyOf((Set<String>) field.get(null));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("JGitRepositoryOperations.LOST_RACE_MESSAGES cannot be read", e);
        }
    }

    /** Reads the design document of this module, also when the test runs from the reactor root. */
    private static String document() throws IOException {
        Path inModule = DOCUMENT.toAbsolutePath();
        Path path = Files.isRegularFile(inModule) ? inModule
                : Path.of("git-store").resolve(DOCUMENT).toAbsolutePath();
        return Files.readString(path);
    }

    /**
     * Extracts the wordings the listing names.
     *
     * @param text the text of the document
     * @return the back-quoted spans between the introduction and the end, in document order
     * @throws IllegalStateException if the introduction does not occur exactly once or the end does not follow it
     */
    static List<String> wordings(String text) {
        String folded = WHITESPACE.matcher(text).replaceAll(" ");
        int start = folded.indexOf(INTRODUCTION);
        if (start < 0 || folded.indexOf(INTRODUCTION, start + 1) >= 0) {
            throw new IllegalStateException("the introduction '" + INTRODUCTION + "' does not occur exactly once");
        }
        int from = start + INTRODUCTION.length();
        int to = folded.indexOf(END, from);
        if (to < 0) {
            throw new IllegalStateException("no '" + END + "' after the introduction");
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
     * @param documented the wordings the document names
     * @return the wordings missing from the document and those it names outside the set
     */
    static String difference(List<String> documented) {
        Set<String> missing = new TreeSet<>(LOST_RACE_MESSAGES);
        documented.forEach(missing::remove);
        Set<String> extra = new TreeSet<>(documented);
        extra.removeAll(LOST_RACE_MESSAGES);
        return "the listing differs from LOST_RACE_MESSAGES: missing " + missing + ", extra " + extra;
    }

    /**
     * Builds a listing of the given wordings in the shape of the document.
     *
     * @param wordings the wordings to list
     * @return the text of the listing
     */
    private static String listing(List<String> wordings) {
        StringBuilder text = new StringBuilder("`LEASE_REFUSED` before; ").append(INTRODUCTION).append('\n');
        wordings.forEach(wording -> text.append("  `").append(wording).append("`,\n"));
        return text.append(END).append(" like `other`").toString();
    }

    @Test
    @DisplayName("the design document names exactly the recognised lost-race wordings, each once")
    void documentNamesTheRecognisedSet() throws Exception {
        var documented = wordings(document());

        assertAll(
                () -> assertEquals(LOST_RACE_MESSAGES, Set.copyOf(documented),
                        () -> difference(documented)),
                () -> assertEquals(documented.size(), new LinkedHashSet<>(documented).size(),
                        () -> "the listing names a wording twice: " + documented));
    }

    @Test
    @DisplayName("a missing message, an extra wording and a missing or repeated introduction are seen")
    void extractionDetectsDifference() {
        List<String> all = List.copyOf(new TreeSet<>(LOST_RACE_MESSAGES));
        String dropped = all.getFirst();
        List<String> withoutOne = all.subList(1, all.size());
        List<String> withExtra = new ArrayList<>(all);
        withExtra.add("not a recognised wording");

        assertAll(
                () -> assertEquals(all, wordings(listing(all)), "the spans of the list only"),
                () -> assertTrue(difference(wordings(listing(withoutOne))).contains("missing [" + dropped + "]"),
                        "a missing message is named"),
                () -> assertTrue(difference(wordings(listing(withExtra))).contains("extra [not a recognised wording]"),
                        "an extra wording is named"),
                () -> assertThrows(IllegalStateException.class, () -> wordings("no list here" + END),
                        "a missing introduction fails"),
                () -> assertThrows(IllegalStateException.class,
                        () -> wordings(INTRODUCTION + " `a` " + INTRODUCTION + " `b`" + END),
                        "an introduction occurring twice fails"),
                () -> assertThrows(IllegalStateException.class, () -> wordings(INTRODUCTION + " `a` and no end"),
                        "a listing without its end fails"));
    }
}
