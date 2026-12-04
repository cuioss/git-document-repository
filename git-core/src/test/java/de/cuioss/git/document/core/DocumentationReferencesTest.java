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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The documentation layout of {@code doc/README.adoc} holds for {@code git-core}: its {@code README.adoc} and
 * {@code doc/} exist, every relative link, image and anchor of its documents resolves, every requirement id its sources cite
 * is anchored exactly once in {@code doc/requirements/}, the ids of its prefix and of the general prefixes are numbered
 * from 1 without a gap, and no file names the former folder of the specifications. As the module that holds the
 * reactor-wide design, it also checks the top-level documents. The module directory is the working directory of Maven
 * Surefire. Each rule has a negative test on a fixture text; a fixture id is built from segments, so it is never
 * itself a citation. The helper is copied into the test of every module (see the design document of this module,
 * Reactor Build Checks).
 */
@DisplayName("Documentation references of git-core")
class DocumentationReferencesTest {

    /** The prefixes whose numbering this module checks. */
    private static final List<String> PREFIXES = List.of("CORE", "GEN", "NFR");

    /** The module directory, the working directory of Maven Surefire. */
    private static final Path MODULE = Path.of("").toAbsolutePath();

    /** The reactor root. */
    private static final Path REACTOR = Objects.requireNonNull(MODULE.getParent(), "the module has a parent");

    /** The start of a requirement id, kept apart so that the fixture ids of this test are no citations. */
    private static final String ID_START = "GDR-";

    /** The former folder of the specifications, built from segments so that this file does not name it. */
    private static final String FORMER_FOLDER = String.join("/", "doc", "specification");

    private static final Pattern CITATION = Pattern.compile("\\b" + ID_START + "[A-Z]+-\\d+\\b");
    private static final Pattern REQUIREMENT_ANCHOR = Pattern.compile("^\\[#(" + ID_START + "[A-Z]+-\\d+)]$");
    private static final Pattern DELIMITER = Pattern.compile("^(-{4,}|\\.{4,}|/{4,}|\\+{4,})$");
    private static final Pattern XREF = Pattern.compile("xref:([\\p{L}\\p{N}_{#/.:][^\\[]*+)\\[");
    private static final Pattern LINK = Pattern.compile("link:([^\\[\\s]+)\\[");
    private static final Pattern CROSS_REFERENCE = Pattern.compile("<<([^<>,]+)(?:,[^<>]*)?>>");
    private static final Pattern MARKDOWN_LINK = Pattern
            .compile("]\\([ \\t]*+(<[^<>]*+>|[^)\\s<][^)\\s]*+)(?=[ \\t]*+\\)|[ \\t]++[\"'(])");
    private static final Pattern MARKDOWN_DEFINITION = Pattern
            .compile("^ {0,3}+\\[(?!\\^)[^\\]]++]:[ \\t]*+(<[^<>]*+>|[^\\s<]\\S*+)");
    private static final Pattern EXTERNAL = Pattern.compile("^(?:[A-Za-z][A-Za-z0-9+.-]*:|/|\\+)");
    private static final Pattern HEADING = Pattern.compile("^={2,6}\\s(.+)$");
    private static final Pattern IMAGE = Pattern.compile("image::?([^\\[\\s:][^\\[]*+)(?<!\\s)\\[");
    private static final Pattern FENCE = Pattern.compile("^ {0,3}+(?:(`{3,}+)[^`]*+|(~{3,}+).*)$");
    private static final Pattern CLOSING_FENCE = Pattern.compile("^ {0,3}+(`++|~++)$");
    private static final Pattern IMAGESDIR = Pattern.compile("^:(!?imagesdir!?):(.*)$");
    private static final Pattern SECTION_ID = Pattern.compile("[\\p{L}_:][\\p{L}\\p{N}_\\-:.]*(?:,.*)?");
    private static final List<Pattern> ATTRIBUTE_ANCHORS = List.of(Pattern.compile("\\[#([^\\].,%\\s]+)"),
            Pattern.compile("[\\[,]\\s*id=\"?([^,\\]\"\\s]+)"));
    private static final List<Pattern> INLINE_ANCHORS = List
            .of(Pattern.compile("\\[\\[([^\\],\\s]+)(?:,[^\\]]*)?]]"), Pattern.compile("anchor:([^\\[\\s]+)\\["));

    @Test
    @DisplayName("the module has its README.adoc and its doc directory")
    void moduleLayout() {
        assertEquals(List.of(), layoutViolations(MODULE), "the layout of " + MODULE);
    }

    @Test
    @DisplayName("every relative link and anchor of the module README and doc resolves")
    void moduleLinksResolve() throws Exception {
        var documents = documents(files(MODULE.resolve("README.adoc"), MODULE.resolve("doc")));

        assertFalse(documents.isEmpty(), "the module has documents");
        assertEquals(List.of(), linkViolations(documents), "unresolved links of the module documents");
    }

    @Test
    @DisplayName("every requirement id the sources cite is anchored exactly once in doc/requirements")
    void citedIdsExist() throws Exception {
        var anchors = requirementAnchors(REACTOR.resolve(Path.of("doc", "requirements")));
        var violations = new ArrayList<String>();
        var cited = 0;
        for (Path file : files(MODULE.resolve(Path.of("src", "main")), MODULE.resolve(Path.of("src", "test")))) {
            var text = read(file);
            cited += (int) CITATION.matcher(text).results().count();
            violations.addAll(citationViolations(REACTOR.relativize(file).toString(), text, anchors));
        }

        assertTrue(cited > 0, "the sources cite requirement ids");
        assertEquals(List.of(), violations, "cited ids without exactly one requirement anchor");
    }

    @Test
    @DisplayName("the requirement ids of the module and general prefixes are numbered from 1 without a gap")
    void idsNumberedWithoutGap() throws Exception {
        var anchors = requirementAnchors(REACTOR.resolve(Path.of("doc", "requirements")));

        var violations = PREFIXES.stream().flatMap(prefix -> gapViolations(prefix, anchors).stream()).toList();

        assertEquals(List.of(), violations, "requirement numbering");
    }

    @Test
    @DisplayName("no file of the module README, doc and src names the former folder of the specifications")
    void moduleNamesNoFormerFolder() throws Exception {
        var files = files(MODULE.resolve("README.adoc"), MODULE.resolve("doc"), MODULE.resolve("src"));

        assertEquals(List.of(), formerFolderViolations(files), "files naming the former folder");
    }

    @Test
    @DisplayName("the top-level documents resolve their links and name no former folder")
    void topLevelDocuments() throws Exception {
        var files = files(REACTOR.resolve("doc"), REACTOR.resolve("README.adoc"), REACTOR.resolve("AGENTS.md"),
                REACTOR.resolve("CLAUDE.md"));
        var documents = documents(files);

        assertAll(() -> assertTrue(documents.size() >= 4, "the top-level documents are found"),
                () -> assertEquals(List.of(), linkViolations(documents), "unresolved links of the top-level documents"),
                () -> assertEquals(List.of(), formerFolderViolations(files), "top-level files naming the former folder"));
    }

    @Test
    @DisplayName("a module without README.adoc or doc is reported")
    void missingLayoutReported(@TempDir Path module) throws Exception {
        var missing = layoutViolations(module);
        Files.writeString(module.resolve("README.adoc"), "= Module\n");
        Files.createDirectory(module.resolve("doc"));

        assertAll(() -> assertEquals(2, missing.size(), "README.adoc and doc are both missing: " + missing),
                () -> assertEquals(List.of(), layoutViolations(module), "a complete layout passes"));
    }

    @Test
    @DisplayName("a broken link, a missing anchor and an unknown cross-reference are reported, a resolving one is not")
    void brokenLinksReported(@TempDir Path directory) throws Exception {
        var target = directory.resolve("target.adoc");
        Files.writeString(target, "= Target\n\n== Section `with` Title\n\n[#explicit]\nText.\n");
        var document = directory.resolve("document.adoc");
        Files.write(document, List.of("[[own]]", "xref:target.adoc#_section_with_title[generated id]",
                "xref:target.adoc#explicit[explicit id]", "<<target.adoc#explicit,explicit>>", "<<own>>",
                "link:target.adoc[file]", "link:https://example.org/missing.adoc[external]", "xref:missing.adoc[broken]",
                "xref:target.adoc#nowhere[missing anchor]", "<<absent>>", "----", "xref:in-listing.adoc[listing]", "----",
                "// xref:in-comment.adoc[comment]"));
        var markdown = directory.resolve("notes.md");
        Files.write(markdown, List.of("[file](target.adoc)", "[broken](gone.md)", "`[code](in-code.md)`", "```",
                "[fenced](in-fence.md)", "```"));

        var violations = linkViolations(List.of(document, markdown));

        assertAll(() -> assertEquals(4, violations.size(), "exactly the four broken targets: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("missing.adoc")), "broken file"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#nowhere")), "missing anchor"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#absent")), "unknown cross-reference"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone.md")), "broken Markdown link"));
    }

    @Test
    @DisplayName("an unknown and a twice-anchored id are reported, an id anchored once is not")
    void unknownIdsReported() {
        var anchors = Map.of(ID_START + "X-1", 1, ID_START + "X-2", 2);
        var text = "cites " + ID_START + "X-1, " + ID_START + "X-2 and " + ID_START + "X-99";

        var violations = citationViolations("Fixture.java", text, anchors);

        assertAll(() -> assertEquals(2, violations.size(), "the twice-anchored and the unknown id: " + violations),
                () -> assertTrue(violations.stream().noneMatch(v -> v.contains(ID_START + "X-1 ")), "X-1 is known"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains(ID_START + "X-99 ")), "X-99 unknown"));
    }

    @Test
    @DisplayName("a gap, a twice-anchored id and a prefix without requirements are reported")
    void gapsReported() {
        var gap = Map.of(ID_START + "X-1", 1, ID_START + "X-2", 1, ID_START + "X-4", 1);
        var twice = Map.of(ID_START + "X-1", 1, ID_START + "X-2", 2);
        var complete = Map.of(ID_START + "X-1", 1, ID_START + "X-2", 1, ID_START + "XY-5", 1);

        assertAll(() -> assertEquals(1, gapViolations("X", gap).size(), "the gap at 3"),
                () -> assertEquals(1, gapViolations("X", twice).size(), "X-2 anchored twice"),
                () -> assertEquals(1, gapViolations("Z", complete).size(), "no requirement of Z"),
                () -> assertEquals(List.of(), gapViolations("X", complete), "X numbered 1 to 2, XY ignored"));
    }

    @Test
    @DisplayName("a file naming the former folder is reported, a file naming another folder is not")
    void formerFolderReported(@TempDir Path directory) throws Exception {
        var naming = Files.writeString(directory.resolve("naming.adoc"), "see " + FORMER_FOLDER + "/general.adoc");
        var other = Files.writeString(directory.resolve("other.adoc"), "see doc/requirements/general.adoc");

        var violations = formerFolderViolations(List.of(naming, other));

        assertEquals(List.of(naming.toString()), violations, "only the naming file");
    }

    @Test
    @DisplayName("blanks around a heading title keep its id; a target with a scheme, a leading / or + or a { is not checked")
    void headingBlanksAndUncheckedTargets(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("target.adoc"), "= Target\n\n==    Spaced   Title    \n");
        var document = directory.resolve("document.adoc");
        Files.write(document, List.of("xref:target.adoc#_spaced_title[spaced]", "link:mailto:nobody@example.org[scheme]",
                "link:/absolute/missing.adoc[root]", "link:+missing.adoc[plus]", "xref:{base}/missing.adoc[attribute]",
                "xref:gone.adoc[broken]"));

        var violations = linkViolations(List.of(document));

        assertAll(
                () -> assertEquals(Set.of("_spaced_title", "_"), anchors(List.of("==    Spaced   Title    ", "==    ")),
                        "the ids of a title with blanks around it and of a title of blanks only"),
                () -> assertEquals(1, violations.size(), "only the broken relative target: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone.adoc")), "the broken target"));
    }

    @Test
    @DisplayName("a requirement anchor inside a delimited block is not counted, the same anchor on a section is")
    void requirementAnchorInBlockNotCounted(@TempDir Path directory) throws Exception {
        Files.write(directory.resolve("requirements.adoc"), List.of("----", "[#" + ID_START + "X-1]",
                "[#" + ID_START + "X-2]", "----", "", "[#" + ID_START + "X-1]", "== " + ID_START + "X-1: Title"));

        var anchors = requirementAnchors(directory);

        assertEquals(Map.of(ID_START + "X-1", 1), anchors, "only the anchor on the section");
    }

    @Test
    @DisplayName("a Markdown fence closes only on a line of backticks at least as long as its opening")
    void longerMarkdownFence(@TempDir Path directory) throws Exception {
        var markdown = directory.resolve("notes.md");
        Files.write(markdown, List.of("````", "[inside](in-fence.md)", "```", "[still inside](still-in-fence.md)", "````",
                "[after](gone.md)"));

        var violations = linkViolations(List.of(markdown));

        assertAll(() -> assertEquals(1, violations.size(), "only the link after the fence: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone.md")), "the link after the fence"));
    }

    @Test
    @DisplayName("a target without extension in a parent directory resolves to its AsciiDoc file")
    void parentTargetWithoutExtension(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("target.adoc"), "= Target\n\n[#explicit]\nText.\n");
        var document = Files.createDirectory(directory.resolve("sub")).resolve("document.adoc");
        Files.write(document, List.of("xref:../target#explicit[without extension]", "xref:../gone#explicit[missing]",
                "xref:../target.adoc#explicit[with extension]"));

        var violations = linkViolations(List.of(document));

        assertAll(() -> assertEquals(1, violations.size(), "only the missing file: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("../gone#explicit")), "the missing file"));
    }

    @Test
    @DisplayName("an explicit id before a heading or at the end of its title replaces the generated id")
    void explicitIdReplacesGeneratedId(@TempDir Path directory) throws Exception {
        Files.write(directory.resolve("target.adoc"),
                List.of("= Target", "", "[#block]", "== Block Title", "", "[[double]]", "", "[.role]", "== Double Title",
                        "", "== Inline Title [[inline]]", "", "[[listing]]", "----", "code", "----", "== After Listing",
                        "", "== Plain Title"));
        var document = directory.resolve("document.adoc");
        Files.write(document,
                List.of("xref:target.adoc#block[]", "xref:target.adoc#_block_title[]", "xref:target.adoc#double[]",
                        "xref:target.adoc#_double_title[]", "xref:target.adoc#inline[]",
                        "xref:target.adoc#_inline_title[]", "xref:target.adoc#_after_listing[]",
                        "xref:target.adoc#_plain_title[]"));

        var violations = linkViolations(List.of(document));

        assertAll(() -> assertEquals(3, violations.size(), "exactly the three replaced ids: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#_block_title")), "block anchor"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#_double_title")), "anchor shorthand"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#_inline_title")), "inline anchor"));
    }

    @Test
    @DisplayName("a missing image of either macro form is reported, an existing, external or listed one is not")
    void imageTargetsResolve(@TempDir Path directory) throws Exception {
        Files.createDirectory(directory.resolve("images"));
        Files.writeString(directory.resolve("images").resolve("present.svg"), "<svg/>");
        Files.writeString(directory.resolve("beside.svg"), "<svg/>");
        var document = directory.resolve("document.adoc");
        Files.write(document, List.of("image::beside.svg[block]", "image::absent-block.svg[]",
                "Text image:beside.svg[inline] and image:absent-inline.svg[].", ":imagesdir: images",
                "image::present.svg[]", "Text image:present.svg[inline].", "image::beside.svg[now outside imagesdir]",
                "image::https://example.org/remote.svg[]", "image::{base}/attribute.svg[]", "----",
                "image::in-listing.svg[]", "----"));

        var violations = linkViolations(List.of(document));

        assertAll(() -> assertEquals(3, violations.size(), "exactly the three missing images: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("absent-block.svg")), "block image"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("absent-inline.svg")), "inline image"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("images/beside.svg")), "imagesdir"));
    }

    @Test
    @DisplayName("a comment block between a block anchor and its heading keeps the anchor as the id of the section")
    void commentBlockKeepsExplicitId(@TempDir Path directory) throws Exception {
        Files.write(directory.resolve("target.adoc"),
                List.of("= Target", "", "[#custom]", "////", "== In Comment", "////", "== Commented Title"));
        var document = directory.resolve("document.adoc");
        Files.write(document, List.of("xref:target.adoc#custom[]", "xref:target.adoc#_commented_title[]",
                "xref:target.adoc#_in_comment[]"));

        var violations = linkViolations(List.of(document));

        assertAll(() -> assertEquals(2, violations.size(), "the replaced and the commented id: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#_commented_title")), "replaced id"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#_in_comment")), "commented heading"));
    }

    @Test
    @DisplayName("a missing image whose path holds a blank is reported, an existing one is not")
    void imageTargetWithBlank(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("a present.svg"), "<svg/>");
        var document = directory.resolve("document.adoc");
        Files.write(document, List.of("image::a present.svg[block]", "image::an absent.svg[]",
                "Text image:a present.svg[inline] and image:one absent.svg[].", "The image: no macro [here]."));

        var violations = linkViolations(List.of(document));

        assertAll(() -> assertEquals(2, violations.size(), "the two missing images: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("an absent.svg")), "block image"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("one absent.svg")), "inline image"));
    }

    @Test
    @DisplayName("a line starting with an inline code span of three backticks opens no Markdown fence, tildes do")
    void markdownFenceOpenings(@TempDir Path directory) throws Exception {
        var markdown = directory.resolve("notes.md");
        Files.write(markdown, List.of("```x``` is the form", "[after the span](gone-after-span.md)", "~~~ text",
                "[in tildes](in-tildes.md)", "```", "[still in tildes](still-in-tildes.md)", "~~~~",
                "[after the tildes](gone-after-tildes.md)"));

        var violations = linkViolations(List.of(markdown));

        assertAll(() -> assertEquals(2, violations.size(), "the two links outside the fence: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-after-span.md")), "after the span"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-after-tildes.md")), "after tildes"));
    }

    @Test
    @DisplayName("an anchor shown in running text or on an indented line declares no id, one on an attribute line does")
    void anchorInRunningTextNotDeclared(@TempDir Path directory) throws Exception {
        Files.write(directory.resolve("target.adoc"),
                List.of("= Target", "", "Give the section the anchor `[#mentioned]`.", "", "Use `[source,id=shown]`.", "",
                        "  [#indented]", "", "[#declared]", "Text.", "", "[source,id=attributed]", "Code.", "",
                        "Text with [[inline]] anchor."));
        var document = directory.resolve("document.adoc");
        Files.write(document,
                List.of("xref:target.adoc#mentioned[]", "xref:target.adoc#shown[]", "xref:target.adoc#indented[]",
                        "xref:target.adoc#declared[]", "xref:target.adoc#attributed[]", "xref:target.adoc#inline[]"));
        var requirements = Files.createDirectory(directory.resolve("requirements"));
        Files.write(requirements.resolve("fixture.adoc"),
                List.of("  [#" + ID_START + "X-1]", "", "[#" + ID_START + "X-2]"));

        var violations = linkViolations(List.of(document));
        var anchors = requirementAnchors(requirements);

        assertAll(() -> assertEquals(3, violations.size(), "the three ids that are only shown: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#mentioned")), "shorthand in text"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#shown")), "id attribute in text"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("#indented")), "indented line"),
                () -> assertEquals(Map.of(ID_START + "X-2", 1), anchors, "the indented requirement anchor"));
    }

    @Test
    @DisplayName("titled, angle-bracket and reference-style Markdown links and a cross-reference with a blank are checked")
    void furtherLinkFormsChecked(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("a present.md"), "# Present\n");
        Files.writeString(directory.resolve("a present.adoc"), "= Present\n");
        var markdown = directory.resolve("notes.md");
        Files.write(markdown, List.of("[double](gone-double.md \"Title\")", "[single](gone-single.md 'Title')",
                "[round](gone-round.md (Title))", "[angle](<gone angle.md>)", "[reference][r]", "",
                "[r]: gone-reference.md", "[p]: <a present.md> \"Title\"", "[present](<a present.md> \"Title\")",
                "[web](<https://example.org/gone.md>)", "[^1]: footnote"));
        var document = directory.resolve("document.adoc");
        Files.write(document, List.of("xref:gone target.adoc[broken]", "xref:a present.adoc[resolving]",
                "The xref: macro and `xref:` are named [here]."));

        var violations = linkViolations(List.of(markdown, document));

        assertAll(() -> assertEquals(6, violations.size(), "the six broken targets: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-double.md")), "double quotes"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-single.md")), "single quotes"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-round.md")), "parentheses"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone angle.md")), "angle brackets"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-reference.md")), "definition"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone target.adoc")), "xref with a blank"));
    }

    @Test
    @DisplayName("an indented line opens and closes no block beyond what Markdown and AsciiDoc allow")
    void indentedDelimiters(@TempDir Path directory) throws Exception {
        var markdown = directory.resolve("notes.md");
        Files.write(markdown,
                List.of("```", "    ```", "[inside](in-fence.md)", "```", "[after](gone-after.md)", "", "    ```",
                        "[below the indented line](gone-below.md)", "", "   ~~~", "[in list](in-list.md)", "   ~~~",
                        "[end](gone-end.md)"));
        var document = directory.resolve("document.adoc");
        Files.write(document, List.of("----", "  ----", "xref:in-listing.adoc[]", "----", "xref:gone-listed.adoc[]", "",
                "  ----", "xref:gone-literal.adoc[]"));

        var violations = linkViolations(List.of(markdown, document));

        assertAll(() -> assertEquals(5, violations.size(), "the five links outside a block: " + violations),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-after.md")), "after the fence"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-below.md")), "indented code"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-end.md")), "after three spaces"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-listed.adoc")), "after the listing"),
                () -> assertTrue(violations.stream().anyMatch(v -> v.contains("gone-literal.adoc")), "indented rule"));
    }

    /**
     * @param module a module directory
     * @return a line per missing part of the layout
     */
    static List<String> layoutViolations(Path module) {
        var violations = new ArrayList<String>();
        if (!Files.isRegularFile(module.resolve("README.adoc"))) {
            violations.add(module + " has no README.adoc");
        }
        if (!Files.isDirectory(module.resolve("doc"))) {
            violations.add(module + " has no doc directory");
        }
        return violations;
    }

    /**
     * @param roots files or directories, a missing one ignored
     * @return the regular files of the roots, each directory walked in sorted order
     */
    static List<Path> files(Path... roots) throws IOException {
        var result = new ArrayList<Path>();
        for (Path root : roots) {
            if (Files.isDirectory(root)) {
                try (Stream<Path> walk = Files.walk(root)) {
                    walk.filter(Files::isRegularFile).sorted().forEach(result::add);
                }
            } else if (Files.isRegularFile(root)) {
                result.add(root);
            }
        }
        return result;
    }

    static List<Path> documents(List<Path> files) {
        return files.stream().filter(file -> isAsciiDoc(file) || file.toString().endsWith(".md")).toList();
    }

    static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    /**
     * @param documents AsciiDoc and Markdown documents
     * @return a line per relative link or cross-reference that names no file or no anchor of its file
     */
    static List<String> linkViolations(List<Path> documents) throws IOException {
        var anchorCache = new HashMap<Path, Set<String>>();
        var violations = new ArrayList<String>();
        for (Path document : documents) {
            for (String target : targets(rendered(Files.readAllLines(document), !isAsciiDoc(document)),
                    isAsciiDoc(document))) {
                problem(document, target, anchorCache).ifPresent(p -> violations.add(document + ": " + target + p));
            }
        }
        return violations;
    }

    /**
     * The lines that render: comments and delimited listing, literal, comment and passthrough blocks left out. A
     * listing, literal or passthrough block is replaced by its opening delimiter, so a block anchor before it stays
     * apart from a heading after it. A comment block leaves nothing, so a block anchor before it still applies to the
     * section after it (Asciidoctor 2.0.26, {@code Parser.parse_block_metadata_line}). A delimiter starts its line, an
     * indented one is text (Asciidoctor 2.0.26, {@code Parser.is_delimited_block?}). A Markdown fence opens with at
     * least three backticks and no further backtick on the line, or with at least three tildes, and closes on a line of
     * that character only, at least as long; either line is indented by at most three spaces (CommonMark 0.31.2, 4.5
     * Fenced code blocks).
     */
    static List<String> rendered(List<String> lines, boolean markdown) {
        var result = new ArrayList<String>();
        var closing = "";
        for (String line : lines) {
            var trimmed = line.stripTrailing();
            var fence = FENCE.matcher(trimmed);
            if (!closing.isEmpty()) {
                closing = closes(trimmed, closing, markdown) ? "" : closing;
            } else if (markdown && fence.matches()) {
                closing = Objects.requireNonNullElse(fence.group(1), fence.group(2));
            } else if (!markdown && DELIMITER.matcher(trimmed).matches()) {
                closing = trimmed;
                if (!trimmed.startsWith("/")) {
                    result.add(trimmed);
                }
            } else if (markdown) {
                result.add(line.replaceAll("`[^`]*`", ""));
            } else if (!trimmed.stripLeading().startsWith("//")) {
                result.add(line);
            }
        }
        return result;
    }

    private static boolean closes(String line, String closing, boolean markdown) {
        if (!markdown) {
            return line.equals(closing);
        }
        var fence = CLOSING_FENCE.matcher(line);
        return fence.matches() && fence.group(1).startsWith(closing.substring(0, 1))
                && fence.group(1).length() >= closing.length();
    }

    /**
     * The relative targets, normalised to {@code file}, {@code file#anchor} or {@code #anchor}; an image target is
     * resolved against the {@code imagesdir} attribute of the document, as Asciidoctor 2.0.26 joins them
     * ({@code AbstractNode#image_uri}, {@code PathResolver#web_path}), and is not checked under an external one. An
     * image target may hold blanks, but neither begins nor ends with one (Asciidoctor 2.0.26,
     * {@code BlockMediaMacroRx}, {@code InlineImageMacroRx}); a cross-reference target may hold blanks as well, a link
     * target none ({@code InlineXrefMacroRx}, {@code InlineLinkMacroRx}). Of Markdown, the destination of an inline
     * link, with or without a title, and of a link reference definition are read, either one also in angle brackets
     * (CommonMark 0.31.2, 4.7 Link reference definitions, 6.3 Links).
     */
    static List<String> targets(List<String> lines, boolean asciiDoc) {
        var targets = new ArrayList<String>();
        var imagesdir = "";
        for (String line : lines) {
            if (asciiDoc) {
                collect(XREF.matcher(line), t -> t.contains("#") || t.contains(".") || t.contains("/") ? t : "#" + t,
                        targets);
                collect(LINK.matcher(line), t -> t, targets);
                collect(CROSS_REFERENCE.matcher(line), t -> t.contains("#") ? t : "#" + t, targets);
                var entry = IMAGESDIR.matcher(line.strip());
                if (entry.matches()) {
                    imagesdir = entry.group(1).contains("!") ? "" : entry.group(2).strip();
                }
                var base = imagesdir.isEmpty() || imagesdir.endsWith("/") ? imagesdir : imagesdir + "/";
                if (!isExternal(base)) {
                    collect(IMAGE.matcher(line), t -> base + t, targets);
                }
            } else {
                collect(MARKDOWN_LINK.matcher(line), t -> t.startsWith("#") ? "" : t, targets);
                collect(MARKDOWN_DEFINITION.matcher(line), t -> t.startsWith("#") ? "" : t, targets);
            }
        }
        return targets;
    }

    private static void collect(Matcher matcher, UnaryOperator<String> normalise, List<String> targets) {
        while (matcher.find()) {
            var target = matcher.group(1).strip();
            if (target.startsWith("<") && target.endsWith(">")) {
                target = target.substring(1, target.length() - 1);
            }
            if (!isExternal(target) && !normalise.apply(target).isEmpty()) {
                targets.add(normalise.apply(target));
            }
        }
    }

    /** Whether a target is not checked: it starts with a scheme, {@code /} or {@code +}, or holds an attribute. */
    private static boolean isExternal(String target) {
        return EXTERNAL.matcher(target).find() || target.contains("{");
    }

    private static Optional<String> problem(Path document, String target, Map<Path, Set<String>> anchorCache)
            throws IOException {
        var hash = target.indexOf('#');
        var file = hash < 0 ? target : target.substring(0, hash);
        var anchor = hash < 0 ? "" : target.substring(hash + 1);
        var resolved = file.isEmpty() ? document : document.resolveSibling(file).normalize();
        if (!Files.exists(resolved) && !file.isEmpty() && !file.substring(file.lastIndexOf('/') + 1).contains(".")) {
            resolved = document.resolveSibling(file + ".adoc").normalize();
        }
        if (!Files.exists(resolved)) {
            return Optional.of(" names no file");
        }
        if (anchor.isEmpty() || !isAsciiDoc(resolved)) {
            return Optional.empty();
        }
        var known = anchorCache.get(resolved);
        if (known == null) {
            known = anchors(rendered(Files.readAllLines(resolved), false));
            anchorCache.put(resolved, known);
        }
        return known.contains(anchor) ? Optional.empty() : Optional.of(" names no anchor of its file");
    }

    /**
     * The explicit anchors of the lines and the generated ids of their headings without an explicit id. As Asciidoctor
     * 2.0.26 reads a section ({@code Parser.parse_block_metadata_lines}, {@code Parser.parse_section_title},
     * {@code Parser.initialize_section}), an id in a block anchor or attribute line before the heading, blank lines,
     * block titles and attribute entries between them allowed, or an inline anchor that ends the title replaces the
     * generated id. An id written as {@code [#id]} or {@code id=} is read only from a line that starts with {@code [}
     * and ends with {@code ]}, the outline of a block attribute line ({@code BlockAttributeLineRx}, which restricts it
     * further); {@code [[id]]} and the anchor macro are read anywhere in a line.
     */
    static Set<String> anchors(List<String> lines) {
        var ids = new HashSet<String>();
        var explicitId = false;
        for (String line : lines) {
            var attributeLine = line.startsWith("[") && line.stripTrailing().endsWith("]");
            var patterns = attributeLine ? Stream.concat(ATTRIBUTE_ANCHORS.stream(), INLINE_ANCHORS.stream())
                    : INLINE_ANCHORS.stream();
            var found = patterns.flatMap(pattern -> pattern.matcher(line).results()).map(m -> m.group(1)).toList();
            ids.addAll(found);
            var heading = HEADING.matcher(line);
            if (heading.matches()) {
                var title = heading.group(1).trim();
                if (!explicitId && !endsWithInlineId(title)) {
                    ids.add(generatedId(title));
                }
                explicitId = false;
            } else {
                explicitId = metadata(line.strip()) && (explicitId || !found.isEmpty());
            }
        }
        return ids;
    }

    /** Whether a line may stand between a block anchor or attribute line and the section it applies to. */
    private static boolean metadata(String stripped) {
        return stripped.isEmpty() || stripped.startsWith("[") && stripped.endsWith("]") || stripped.startsWith(":")
                || stripped.length() > 1 && stripped.startsWith(".") && !Character.isWhitespace(stripped.charAt(1));
    }

    /** Whether a section title ends with an inline anchor, {@code [[id]]} after a blank, that sets the section id. */
    private static boolean endsWithInlineId(String title) {
        var open = title.lastIndexOf(" [[");
        return title.endsWith("]]") && open >= 0
                && SECTION_ID.matcher(title.substring(open + 3, title.length() - 2)).matches();
    }

    /** The id Asciidoctor generates for a section title with the default prefix and separator {@code _}. */
    static String generatedId(String title) {
        var id = title.toLowerCase(Locale.ROOT).replaceAll("<[^>]+>", "")
                .replaceAll("&(?:[a-z][a-z]+\\d{0,2}|#\\d{2,5}|#x[\\da-f]{3,5});", "")
                .replaceAll("[^ \\p{L}\\p{N}_.\\-]+", "").replaceAll("[ .\\-]+", "_");
        return "_" + (id.endsWith("_") ? id.substring(0, id.length() - 1) : id);
    }

    /**
     * @param directory the requirements directory
     * @return each requirement anchor that renders, outside comments and delimited blocks, with the number of times it
     *         is declared
     */
    static Map<String, Integer> requirementAnchors(Path directory) throws IOException {
        var counts = new TreeMap<String, Integer>();
        for (Path file : files(directory)) {
            for (String line : isAsciiDoc(file) ? rendered(Files.readAllLines(file), false) : List.<String>of()) {
                var anchor = REQUIREMENT_ANCHOR.matcher(line.stripTrailing());
                if (anchor.matches()) {
                    counts.merge(anchor.group(1), 1, Integer::sum);
                }
            }
        }
        return counts;
    }

    /**
     * @return a line per distinct id the text cites that is not anchored exactly once
     */
    static List<String> citationViolations(String source, String text, Map<String, Integer> anchors) {
        var ids = new LinkedHashSet<String>();
        CITATION.matcher(text).results().forEach(match -> ids.add(match.group()));
        return ids.stream().filter(id -> anchors.getOrDefault(id, 0) != 1)
                .map(id -> source + ": " + id + " is anchored " + anchors.getOrDefault(id, 0) + " times").toList();
    }

    /**
     * @return a line when the ids of the prefix are missing, not numbered from 1 without a gap, or anchored twice
     */
    static List<String> gapViolations(String prefix, Map<String, Integer> anchors) {
        var start = ID_START + prefix + "-";
        var ids = anchors.keySet().stream().filter(id -> id.startsWith(start) && id.substring(start.length())
                .chars().allMatch(Character::isDigit)).toList();
        var numbers = ids.stream().map(id -> Integer.parseInt(id.substring(start.length()))).sorted().toList();
        var violations = new ArrayList<String>();
        if (!numbers.equals(IntStream.rangeClosed(1, numbers.size()).boxed().toList()) || numbers.isEmpty()) {
            violations.add(prefix + " is numbered " + numbers + ", not from 1 without a gap");
        }
        ids.stream().filter(id -> anchors.get(id) != 1)
                .forEach(id -> violations.add(id + " is anchored " + anchors.get(id) + " times"));
        return violations;
    }

    /**
     * @return the files whose text names the former folder of the specifications
     */
    static List<String> formerFolderViolations(List<Path> files) throws IOException {
        var violations = new ArrayList<String>();
        for (Path file : files) {
            if (read(file).contains(FORMER_FOLDER)) {
                violations.add(file.toString());
            }
        }
        return violations;
    }

    private static boolean isAsciiDoc(Path file) {
        return file.toString().endsWith(".adoc");
    }
}
