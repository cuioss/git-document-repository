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
import java.util.List;
import java.util.Optional;


import de.cuioss.git.document.store.StoreRepository;

/**
 * The option {@value #NAME} of the main classes: the path of the alias inside the repository they read
 * ({@code StoreRepository.path()}, GDR-FORMS-23). The main classes read no repository registry, so the caller names
 * the path; without the option they read an alias at the root of its repository.
 *
 * @param path the path, empty for the root
 * @param rest the arguments after the option
 */
record PathOption(String path, List<String> rest) {

    /** The option, the first argument of a call that gives it. */
    static final String NAME = "--path";

    /** The line of an option whose value is no path of a registry entry; it does not carry the value. */
    static final String NOT_A_PATH = "MALFORMED path: not a path of a registry entry";

    /**
     * Reads the option from the start of the arguments.
     *
     * @param args the arguments of a main class
     * @param err  where {@link #NOT_A_PATH} is printed for an option without a value or with one that is no path
     * @return the path with the remaining arguments, the root with all arguments when the option is not given, or
     *         empty, the line printed, for an option without a value or with one that is no path
     */
    static Optional<PathOption> of(String[] args, PrintStream err) {
        if (args.length == 0 || !NAME.equals(args[0])) {
            return Optional.of(new PathOption("", List.of(args)));
        }
        if (args.length < 2 || !StoreRepository.isPath(args[1])) {
            err.println(NOT_A_PATH);
            return Optional.empty();
        }
        return Optional.of(new PathOption(args[1], List.of(args).subList(2, args.length)));
    }

    /**
     * Returns the arguments after the option.
     *
     * @return a new array of them
     */
    String[] arguments() {
        return rest.toArray(String[]::new);
    }
}
