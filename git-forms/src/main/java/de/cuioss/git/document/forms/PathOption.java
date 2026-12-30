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

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.spi.ClauseSpec;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.Place;
import org.jspecify.annotations.Nullable;

/**
 * The options of the main classes, read from the start of their arguments in any order.
 * <p>
 * {@value #NAME} names the path of the alias inside the repository a main class reads
 * ({@code StoreRepository.path()}, GDR-FORMS-23). The main classes read no repository registry, so the caller names
 * the path; without the option they read an alias at the root of its repository. A main class that reads an alias at
 * several paths of one repository, as after a rollover to a further path (GDR-STORE-31), takes the option once per
 * path.
 * <p>
 * {@value #CLAUSE} declares a clause of the application ({@link DocumentDialect#extendedBy(ClauseSpec...)},
 * ADR-0016) as {@code <place>:<keyword>}, the place one of {@value #HEADER}, {@value #STATE} and {@value #ACT}, once
 * per clause: the units are then read in the dialect of the run extended by these clauses, each of which takes every
 * value the text format admits and is never interpreted. A keyword that is not declared stays a clause no dialect
 * declares, so a misspelled one is still refused.
 * <p>
 * The other options are those of the main class: its {@link Shape} names the ones that take a value and the ones
 * that take none. The first argument that is no option of the main class ends the options.
 *
 * @param paths   the paths in the order given, a repeated one once; the root alone when the option is not given
 * @param dialect the dialect of the run, extended by the declared clauses
 * @param values  the value of every other option that takes one, by the option
 * @param flags   the other options given that take no value
 * @param rest    the arguments after the options
 */
record PathOption(List<String> paths, DocumentDialect dialect, Map<String, String> values, Set<String> flags,
List<String> rest) {

    /** The option that names a path of the alias. */
    static final String NAME = "--path";

    /** The option that declares a clause of the application. */
    static final String CLAUSE = "--clause";

    /** The place of a clause in the header of a unit. */
    static final String HEADER = "header";

    /** The place of a clause on a state. */
    static final String STATE = "state";

    /** The place of a clause on a transition. */
    static final String ACT = "act";

    /** The exit code of a usage error, the one of every main class. */
    static final int USAGE_ERROR = 2;

    /** The line of an option whose value is no path of a registry entry; it does not carry the value. */
    static final String NOT_A_PATH = "MALFORMED path: not a path of a registry entry";

    /** The line of a clause option whose value is no place and keyword; it does not carry the value. */
    static final String NOT_A_CLAUSE = "MALFORMED clause: not <place>:<keyword> with the place header, state or act";

    /** The line of a clause option whose keyword the dialect does not take; it does not carry the value. */
    static final String NOT_A_KEYWORD = "MALFORMED clause: not a keyword the dialect takes";

    private static final Map<String, Place> PLACES = Map.of(HEADER, Place.HEADER, STATE, Place.STATE, ACT, Place.ACT);

    /**
     * The options of one main class.
     *
     * @param usage        the usage line of the main class, printed for an option of its own that is given twice or
     *                     without a value
     * @param severalPaths whether {@value #NAME} may be given more than once
     * @param valued       the other options that take a value
     * @param flags        the other options that take none
     */
    record Shape(String usage, boolean severalPaths, Set<String> valued, Set<String> flags) {
    }

    /**
     * A clause of the application as the option declares it: it stands at its places with any value.
     *
     * @param keyword the keyword
     * @param places  where the clause may stand
     */
    private record Declared(String keyword, Set<Place> places) implements ClauseSpec {

        @Override
        public List<Finding> check(Clause clause) {
            return List.of();
        }
    }

    /**
     * Reads the options from the start of the arguments.
     *
     * @param args    the arguments of a main class
     * @param err     where the line of a refused option is printed
     * @param dialect the dialect the declared clauses extend
     * @param shape   the options of the main class
     * @return the options with the remaining arguments, or empty, one line printed, for an option that is refused:
     *         {@link #NOT_A_PATH}, {@link #NOT_A_CLAUSE}, {@link #NOT_A_KEYWORD} or the usage line
     */
    static Optional<PathOption> read(String[] args, PrintStream err, DocumentDialect dialect, Shape shape) {
        Set<String> paths = new LinkedHashSet<>();
        Map<String, Set<Place>> clauses = new LinkedHashMap<>();
        Map<String, String> values = new LinkedHashMap<>();
        Set<String> flags = new LinkedHashSet<>();
        int next = 0;
        while (next < args.length && isOption(args[next], shape)) {
            String option = args[next];
            if (shape.flags().contains(option)) {
                flags.add(option);
                next++;
            } else {
                @Nullable String value = next + 1 < args.length ? args[next + 1] : null;
                @Nullable String refused = switch (option) {
                    case NAME -> path(paths, value, shape);
                    case CLAUSE -> declare(clauses, value);
                    default -> valued(values, option, value, shape);
                };
                if (refused != null) {
                    err.println(refused);
                    return Optional.empty();
                }
                next += 2;
            }
        }
        Optional<DocumentDialect> extended = extended(dialect, clauses);
        if (extended.isEmpty()) {
            err.println(NOT_A_KEYWORD);
            return Optional.empty();
        }
        if (paths.isEmpty()) {
            paths.add("");
        }
        return Optional.of(new PathOption(List.copyOf(paths), extended.get(), Map.copyOf(values), Set.copyOf(flags),
                List.of(args).subList(next, args.length)));
    }

    private static boolean isOption(String argument, Shape shape) {
        return NAME.equals(argument) || CLAUSE.equals(argument) || shape.valued().contains(argument)
                || shape.flags().contains(argument);
    }

    /** Adds a path; the line of a value that is none, or of a second path of a main class that takes one. */
    private static @Nullable String path(Set<String> paths, @Nullable String value, Shape shape) {
        if (value == null || !StoreRepository.isPath(value)) {
            return NOT_A_PATH;
        }
        if (!paths.isEmpty() && !shape.severalPaths()) {
            return shape.usage();
        }
        paths.add(value);
        return null;
    }

    /** Keeps the value of another option; the usage line for a missing value and for an option given twice. */
    private static @Nullable String valued(Map<String, String> values, String option, @Nullable String value,
            Shape shape) {
        return value == null || values.putIfAbsent(option, value) != null ? shape.usage() : null;
    }

    /** Adds a declared clause; the line of a value that is no place and keyword. */
    private static @Nullable String declare(Map<String, Set<Place>> clauses, @Nullable String value) {
        if (value == null) {
            return NOT_A_CLAUSE;
        }
        int separator = value.indexOf(':');
        @Nullable Place place = separator < 0 ? null : PLACES.get(value.substring(0, separator));
        if (place == null || separator + 1 == value.length()) {
            return NOT_A_CLAUSE;
        }
        clauses.computeIfAbsent(value.substring(separator + 1), _ -> EnumSet.noneOf(Place.class)).add(place);
        return null;
    }

    /** The dialect with the declared clauses; empty for a keyword the engine does not take. */
    private static Optional<DocumentDialect> extended(DocumentDialect dialect, Map<String, Set<Place>> clauses) {
        if (clauses.isEmpty()) {
            return Optional.of(dialect);
        }
        List<ClauseSpec> declared = new ArrayList<>();
        clauses.forEach((keyword, places) -> declared.add(new Declared(keyword, Set.copyOf(places))));
        return Optional.ofNullable(dialect.extendedBy(declared.toArray(ClauseSpec[]::new)).value());
    }

    /**
     * Runs a main class on its arguments: reads the options and hands the rest to the class.
     *
     * @param args    the arguments of the main class
     * @param streams the standard output and the standard error of the run
     * @param dialect the dialect the declared clauses extend
     * @param shape   the options of the main class
     * @param run     the run of the main class on the arguments after the options
     * @return the exit code of the run, or {@value #USAGE_ERROR} for an option that is refused
     * @throws NullPointerException if an argument is {@code null}
     */
    static int run(String[] args, Streams streams, DocumentDialect dialect, Shape shape, Run run) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(dialect, "dialect");
        return read(args, streams.err(), dialect, shape).map(placed -> run.on(placed, streams.out(), streams.err()))
                .orElse(USAGE_ERROR);
    }

    /**
     * The streams of a run.
     *
     * @param out the standard output
     * @param err the standard error
     */
    record Streams(PrintStream out, PrintStream err) {

        /**
         * Checks the components.
         *
         * @throws NullPointerException if a component is {@code null}
         */
        Streams {
            Objects.requireNonNull(out, "out");
            Objects.requireNonNull(err, "err");
        }
    }

    /** The run of a main class on the arguments after the options. */
    @FunctionalInterface
    interface Run {

        /**
         * Runs the main class.
         *
         * @param placed the options and the arguments after them
         * @param out    the standard output of the run
         * @param err    the standard error of the run
         * @return the exit code
         */
        int on(PathOption placed, PrintStream out, PrintStream err);
    }

    /**
     * The path of a main class that reads an alias at one path.
     *
     * @return the path, empty for the root
     */
    String path() {
        return paths.getFirst();
    }

    /**
     * The value of another option.
     *
     * @param option the option
     * @return its value, or {@code null} when it is not given
     */
    @Nullable
    String value(String option) {
        return values.get(option);
    }

    /**
     * Returns the arguments after the options.
     *
     * @return a new array of them
     */
    String[] arguments() {
        return rest.toArray(String[]::new);
    }
}
