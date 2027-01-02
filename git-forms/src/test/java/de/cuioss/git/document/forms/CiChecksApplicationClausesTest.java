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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.IntegrityFixtures.AUTHOR;
import static de.cuioss.git.document.forms.IntegrityFixtures.WORKFLOW;
import static de.cuioss.git.document.forms.IntegrityFixtures.perform;
import static de.cuioss.git.document.forms.IntegrityFixtures.performed;
import static de.cuioss.git.document.forms.IntegrityFixtures.submitted;
import static de.cuioss.git.document.forms.PlacedFixtures.ALIAS;
import static de.cuioss.git.document.forms.PlacedFixtures.gitDir;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;


import de.cuioss.git.document.forms.PlacedFixtures.Ran;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.spi.ClauseSpec;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.Place;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The three main classes for CI on a workflow unit that holds clauses of the application (GDR-FORMS-4, GDR-FORMS-16,
 * GDR-FORMS-20, ADR-0016), against a {@code git-testing} local remote with one kind and one version nobody
 * approved: with the option {@code --clause} a run answers as for the same unit without the clauses, and without it,
 * or with a keyword that is not declared, an unknown clause stays a refused unit.
 * <p>
 * The option, the places, the lines and the exit codes are the contract and kept as literals; ULIDs are generated.
 */
@EnableGeneratorController
@DisplayName("The checks for CI read a unit with clauses of the application (GDR-FORMS-4, GDR-FORMS-16, GDR-FORMS-20)")
class CiChecksApplicationClausesTest {

    private static final String CLAUSE = "--clause";

    /** The line of a clause option that is no place and keyword. */
    private static final String NOT_A_CLAUSE = "MALFORMED clause: not <place>:<keyword> with the place header, state"
            + " or act";

    /** The line of a clause option whose keyword the dialect does not take. */
    private static final String NOT_A_KEYWORD = "MALFORMED clause: not a keyword the dialect takes";

    @TempDir
    Path temp;

    /** A main class as a test runs it. */
    @FunctionalInterface
    interface Main {

        int run(String[] args, PrintStream out, PrintStream err);
    }

    /** A main class with the arguments that follow its options. */
    private record Call(Main main, List<String> arguments) {

        Ran with(String... options) {
            List<String> args = new ArrayList<>(List.of(options));
            args.addAll(arguments);
            return PlacedFixtures.run((out, err) -> main.run(args.toArray(String[]::new), out, err));
        }
    }

    /** The body of a unit with a clause of the application in the header, on a state and on a transition. */
    static String withApplicationClauses(String body) {
        String state = "state review\n";
        String link = "    link next submit [noop] ()\n";
        return "x-owner quality board\n" + body.replace(state, state + "    x-colour grey\n")
                .replace(link, link + "        x-label Approve now\n");
    }

    private static final String[] DECLARED = {CLAUSE, "header:x-owner", CLAUSE, "state:x-colour", CLAUSE,
            "act:x-label"};

    static Stream<Named<String>> mains() {
        return Stream.of(Named.of("ListDocuments", "list"), Named.of("VerifyOutput", "output"),
                Named.of("VerifyFourEyes", "four-eyes"));
    }

    /** The version nobody approved, and the calls of the three main classes on a unit. */
    private Call call(String main, LocalRemote remote, DocumentKey key, String body) throws IOException {
        String name = "configuration-" + Integer.toHexString(body.hashCode());
        String configuration = PlacedFixtures.configuration(temp, name, DocumentTransitionsTest.perDocument(), body);
        Path directory = Path.of(configuration);
        return switch (main) {
            case "list" -> new Call(ListDocuments::run, List.of(gitDir(remote), configuration, ALIAS));
            case "output" -> new Call(VerifyOutput::run, List.of(gitDir(remote), StoreReferences.target(key),
                    DocumentTransitionsTest.COLLECTION,
                    directory.resolve("schemas/item.schema.json").toString(),
                    Files.writeString(directory.resolve("item.adoc.tpl"), DocumentTransitionsTest.TEMPLATE).toString(),
                    directory.resolve("workflows/approval.yaml").toString()));
            default -> new Call(VerifyFourEyes::run, List.of(gitDir(remote), configuration, ALIAS));
        };
    }

    private DocumentKey notApproved(LocalRemote remote) {
        seedMain(remote);
        var key = document();
        try (var fixture = IntegrityFixtures.open(temp, remote, WORKFLOW)) {
            submitted(fixture, key);
            performed(perform(fixture, AUTHOR, key, "approve"));
        }
        return key;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mains")
    @DisplayName("ADR-0016: with --clause a run answers as for the same unit without the clauses; without it, and"
            + " with a misspelled keyword beside a declared one, the unit is refused with 2")
    void readsAUnitWithClausesOfTheApplication(String main, @Remote LocalRemote remote) throws Exception {
        var key = notApproved(remote);
        Call plain = call(main, remote, key, IntegrityFixtures.REVIEWED_ONCE);
        Call extended = call(main, remote, key, withApplicationClauses(IntegrityFixtures.REVIEWED_ONCE));
        int expected = "four-eyes".equals(main) ? VerifyFourEyes.SAME_PERSON : 0;

        var withoutClauses = plain.with();
        var declared = extended.with(DECLARED);
        var declaredForAPlainUnit = plain.with(DECLARED);
        var undeclared = extended.with();
        var misspelled = extended.with(CLAUSE, "header:x-owner", CLAUSE, "state:x-colour", CLAUSE, "act:x-lable");
        var atAnotherPlace = extended.with(CLAUSE, "header:x-owner", CLAUSE, "state:x-colour", CLAUSE,
                "state:x-label");
        var atBothPlaces = extended.with(CLAUSE, "header:x-owner", CLAUSE, "state:x-colour", CLAUSE,
                "state:x-label", CLAUSE, "act:x-label");

        assertAll(
                () -> assertEquals(expected, withoutClauses.code(), () -> "the run on the unit without clauses: "
                        + withoutClauses),
                () -> assertFalse(withoutClauses.out().isEmpty() && withoutClauses.err().isEmpty(),
                        "the run on the unit without clauses prints what it found"),
                () -> assertEquals(withoutClauses, declared, "with the option, as without the clauses"),
                () -> assertEquals(withoutClauses, declaredForAPlainUnit,
                        "a declared clause the unit does not hold changes nothing"),
                () -> assertRefusedUnit(undeclared, "without the option"),
                () -> assertRefusedUnit(misspelled, "a misspelled keyword beside declared ones"),
                () -> assertRefusedUnit(atAnotherPlace, "a keyword declared for another place"),
                () -> assertEquals(withoutClauses, atBothPlaces, "a keyword declared for two places is read at both"));
    }

    private static void assertRefusedUnit(Ran ran, String message) {
        assertAll(message,
                () -> assertEquals(2, ran.code(), "exit 2"),
                () -> assertEquals(List.of(), ran.out(), "nothing on standard output"),
                () -> assertEquals(1, ran.err().size(), () -> "one line: " + ran.err()),
                () -> assertEquals("MALFORMED", ran.err().getFirst().split(" ")[0], "the unit is malformed"),
                () -> assertFalse(ran.err().getFirst().contains("x-"), "the line names no keyword"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mains")
    @DisplayName("ADR-0016: an unknown place and a keyword the engine does not take are a usage error that does"
            + " not repeat the argument")
    void refusesAClauseItCannotDeclare(String main, @Remote LocalRemote remote) throws Exception {
        var key = notApproved(remote);
        Call extended = call(main, remote, key, withApplicationClauses(IntegrityFixtures.REVIEWED_ONCE));
        var notAClause = new Ran(2, List.of(), List.of(NOT_A_CLAUSE));
        var notAKeyword = new Ran(2, List.of(), List.of(NOT_A_KEYWORD));

        assertAll(
                () -> assertEquals(notAClause, extended.with(CLAUSE, "route:x-colour"), "a place of the engine that"
                        + " is none of the three"),
                () -> assertEquals(notAClause, extended.with(CLAUSE, "State:x-colour"), "a place in another case"),
                () -> assertEquals(notAClause, extended.with(CLAUSE, "x-colour"), "no place"),
                () -> assertEquals(notAClause, extended.with(CLAUSE, "state:"), "no keyword"),
                () -> assertEquals(notAClause, new Call(extended.main(), List.of()).with(CLAUSE),
                        "the option without a value"),
                () -> assertEquals(notAKeyword, extended.with(CLAUSE, "state:finalized"), "a keyword of the dialect"),
                () -> assertEquals(notAKeyword, extended.with(CLAUSE, "state:X-Colour"), "a keyword that is no word"),
                () -> assertEquals(notAKeyword, extended.with(CLAUSE, "act:state"), "a keyword of the text format"));
    }

    /** A clause of an application with a check of its own: one word. */
    private record OneWord(String keyword, Set<Place> places) implements ClauseSpec {

        @Override
        public List<Finding> check(Clause clause) {
            return clause.tokens().size() == 1 ? List.of()
                    : List.of(Finding.error("application.one-word", clause.location(), "takes one word"));
        }
    }

    /** The three main classes with a dialect of the application. */
    private static Main withDialect(String main, DocumentDialect dialect) {
        return switch (main) {
            case "list" -> (args, out, err) -> ListDocuments.run(args, out, err, dialect);
            case "output" -> (args, out, err) -> VerifyOutput.run(args, out, err, dialect);
            default -> (args, out, err) -> VerifyFourEyes.run(args, out, err, dialect);
        };
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mains")
    @DisplayName("ADR-0016: an application with a main class of its own passes its dialect, whose clauses are read"
            + " with their checks")
    void runsWithTheDialectOfTheApplication(String main, @Remote LocalRemote remote) throws Exception {
        var key = notApproved(remote);
        Call plain = call(main, remote, key, IntegrityFixtures.REVIEWED_ONCE);
        Call extended = call(main, remote, key, withApplicationClauses(IntegrityFixtures.REVIEWED_ONCE));
        DocumentDialect free = Objects.requireNonNull(DocumentDialect.standard().extendedBy(
                new DocumentDialectTest.Free("x-owner", Set.of(Place.HEADER)),
                new DocumentDialectTest.Free("x-colour", Set.of(Place.STATE)),
                new DocumentDialectTest.Free("x-label", Set.of(Place.ACT))).value());
        DocumentDialect strict = Objects.requireNonNull(DocumentDialect.standard().extendedBy(
                new DocumentDialectTest.Free("x-owner", Set.of(Place.HEADER)),
                new DocumentDialectTest.Free("x-colour", Set.of(Place.STATE)),
                new OneWord("x-label", Set.of(Place.ACT))).value());
        String[] none = new String[0];
        var out = new PrintStream(PrintStream.nullOutputStream());

        var withoutClauses = plain.with();
        var read = new Call(withDialect(main, free), extended.arguments()).with();
        var checked = new Call(withDialect(main, strict), extended.arguments()).with();
        var declaredTwice = new Call(withDialect(main, free), extended.arguments()).with(CLAUSE, "state:x-colour");
        var added = new Call(withDialect(main, DocumentDialect.standard()), extended.arguments()).with(DECLARED);

        Main withFree = withDialect(main, free);
        Main withoutDialect = withDialect(main, null);

        assertAll(
                () -> assertEquals(withoutClauses, read, "with the dialect, as without the clauses"),
                () -> assertRefusedUnit(checked, "a clause its own check refuses"),
                () -> assertEquals(new Ran(2, List.of(), List.of(NOT_A_KEYWORD)), declaredTwice,
                        "a keyword the given dialect already has"),
                () -> assertEquals(withoutClauses, added, "the option extends the given dialect"),
                () -> assertThrows(NullPointerException.class, () -> withFree.run(null, out, out),
                        "no arguments"),
                () -> assertThrows(NullPointerException.class, () -> withFree.run(none, null, out),
                        "no standard output"),
                () -> assertThrows(NullPointerException.class, () -> withFree.run(none, out, null),
                        "no standard error"),
                () -> assertThrows(NullPointerException.class, () -> withoutDialect.run(none, out, out),
                        "no dialect"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mains")
    @DisplayName("ADR-0016: --clause stands in any order with the other options of a main class")
    void inAnyOrderWithTheOtherOptions(String main, @Remote LocalRemote remote) throws Exception {
        var key = notApproved(remote);
        Call extended = call(main, remote, key, withApplicationClauses(IntegrityFixtures.REVIEWED_ONCE));
        String seed = Objects.requireNonNull(tip(remote.repository(), StoreReferences.MAIN)).name();
        String[] other = switch (main) {
            case "list" -> new String[]{ListDocuments.NAMES};
            case "output" -> new String[0];
            default -> new String[]{VerifyFourEyes.SINCE, seed};
        };
        List<String> first = new ArrayList<>(List.of(other));
        first.addAll(List.of(DECLARED));
        List<String> last = new ArrayList<>(List.of(DECLARED));
        last.addAll(List.of(other));
        List<String> between = new ArrayList<>(List.of(CLAUSE, "header:x-owner"));
        between.addAll(List.of(other));
        between.addAll(List.of(CLAUSE, "state:x-colour", CLAUSE, "act:x-label", CLAUSE, "act:x-label"));

        var optionFirst = extended.with(first.toArray(String[]::new));
        var optionLast = extended.with(last.toArray(String[]::new));
        var optionBetween = extended.with(between.toArray(String[]::new));

        assertAll(
                () -> assertEquals("four-eyes".equals(main) ? VerifyFourEyes.DISTINCT : 0, optionFirst.code(),
                        () -> "the run reads the unit: " + optionFirst),
                () -> assertEquals(optionFirst, optionLast, "the clauses before the other options"),
                () -> assertEquals(optionFirst, optionBetween, "the other options between the clauses, one clause"
                        + " given twice"));
    }
}
