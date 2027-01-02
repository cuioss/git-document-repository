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
package de.cuioss.git.document.forms;

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;

/**
 * Generators of the texts a user enters: the title of a document and the text of a fragment. They hold what a file, a
 * template or a diagnostic could take for its own syntax: characters YAML and AsciiDoc give a meaning, template tags,
 * umlauts, a combining mark, characters outside the basic plane and long lines. A test that draws from them carries
 * {@code @EnableGeneratorController}, which prints the seed of a failure.
 */
final class UserTexts {

    /** The most characters of a title: what the schemas of the fixtures allow. */
    static final int MAX_TITLE = 40;

    private static final int MIN_TITLE = 8;
    private static final int MAX_LINE = 60;
    private static final int MAX_LINES = 8;
    private static final int LONG_LINE = 2000;

    /** One character each, as a schema counts them. */
    private static final List<String> CHARACTERS = Stream.concat(
            IntStream.rangeClosed('a', 'z').mapToObj(Character::toString),
            Stream.of("ä", "Ö", "ß", "\u0301", "漢", "\uD83D\uDCCE", "\uD834\uDD1E", "0", "7", " ", ":",
                    "#", "-", "'", "\"", "\\", "{", "}", "[", "]", "&", "*", "!", "|", ">", "%", "@", "`", "=", "_",
                    "+", "~", "<", ",", "?")).toList();

    private static final List<String> LINES = List.of("", "== A heading", "----", "---", "...", "====", "|===",
            "* an item", "- an item", ". a step", "a: b", "# a comment", "{{title}}", "{{>summary}}", "{{#items}}",
            "include::other.adoc[]", "++++", "<script>", "  indented", "trailing ");

    private UserTexts() {
    }

    /**
     * Titles of one line, {@value #MIN_TITLE} to {@value #MAX_TITLE} characters, which neither start nor end with a
     * space.
     */
    static TypedGenerator<String> titles() {
        TypedGenerator<Integer> lengths = Generators.integers(MIN_TITLE - 2, MAX_TITLE - 2);
        TypedGenerator<String> letters = Generators.letterStrings(1, 1);
        return texts(() -> letters.next() + characters(lengths.next()) + letters.next());
    }

    /**
     * Texts of a fragment: one to {@value #MAX_LINES} lines and one long line, each ended by a line feed. Two drawn
     * texts differ.
     */
    static TypedGenerator<String> fragments() {
        TypedGenerator<Integer> counts = Generators.integers(1, MAX_LINES);
        TypedGenerator<Integer> lengths = Generators.integers(1, MAX_LINE);
        TypedGenerator<String> syntax = Generators.fixedValues(LINES);
        return texts(() -> IntStream.range(0, counts.next())
                .mapToObj(line -> line % 2 == 0 ? characters(lengths.next()) : syntax.next())
                .collect(Collectors.joining("\n")) + "\n" + characters(LONG_LINE) + "\n");
    }

    private static String characters(int count) {
        TypedGenerator<String> character = Generators.fixedValues(CHARACTERS);
        return Stream.generate(character::next).limit(count).collect(Collectors.joining());
    }

    /** A generator of texts from what draws one. */
    private static TypedGenerator<String> texts(Supplier<String> drawn) {
        return new TypedGenerator<>() {

            @Override
            public String next() {
                return drawn.get();
            }

            @Override
            public Class<String> getType() {
                return String.class;
            }
        };
    }
}
