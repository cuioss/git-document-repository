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

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The declaration of a tag catalog: a catalog whose entries are tags, with what may carry them and how many of them
 * one carrier holds. A tag is referenced as {@code catalogs/<name>/<id>}. The modules above the store share the record: the
 * module that keeps the catalogs reads the declarations from its configuration, and every module that checks or
 * searches tags reads them from there.
 *
 * @param name        the name of the catalog, the prefix of its tag references, of the form {@code [a-z0-9-]+}
 * @param appliesTo   what may carry a tag of the catalog, at least one carrier
 * @param cardinality how many tags of the catalog one carrier holds
 * @since 0.1
 */
public record TagCatalog(String name, Set<Carrier> appliesTo, Cardinality cardinality) {

    /**
     * Checks the components and copies the carriers immutably.
     *
     * @param name        the name of the catalog
     * @param appliesTo   the carriers
     * @param cardinality the cardinality
     * @throws NullPointerException     if a component or a carrier is {@code null}
     * @throws IllegalArgumentException if the name is not of the form {@code [a-z0-9-]+} or no carrier is given; the
     *                                  message names the rule only
     */
    public TagCatalog {
        Objects.requireNonNull(name, "name");
        appliesTo = Set.copyOf(Objects.requireNonNull(appliesTo, "appliesTo"));
        Objects.requireNonNull(cardinality, "cardinality");
        if (!TypedLink.NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("name: not of the form " + TypedLink.NAME.pattern());
        }
        if (appliesTo.isEmpty()) {
            throw new IllegalArgumentException("appliesTo: at least one carrier required");
        }
    }

    /**
     * Tells whether a carrier may hold a tag of the catalog.
     *
     * @param carrier the carrier
     * @return whether the catalog applies to it
     * @throws NullPointerException if {@code carrier} is {@code null}
     */
    public boolean appliesTo(Carrier carrier) {
        return appliesTo.contains(Objects.requireNonNull(carrier, "carrier"));
    }

    /**
     * What may carry a tag.
     *
     * @since 0.1
     */
    public enum Carrier {

        /** A person entry of the person directory. */
        PERSONS("persons"),

        /** A document. */
        DOCUMENTS("documents"),

        /** An entry of a catalog. */
        ENTRIES("entries");

        private final String key;

        Carrier(String key) {
            this.key = key;
        }

        /**
         * Returns the word a configuration names the carrier by.
         *
         * @return the word, in lower case
         */
        public String key() {
            return key;
        }

        /**
         * Returns the carrier a configuration names by a word.
         *
         * @param key the word
         * @return the carrier, or empty for another word
         * @throws NullPointerException if {@code key} is {@code null}
         */
        public static Optional<Carrier> of(String key) {
            Objects.requireNonNull(key, "key");
            return Arrays.stream(values()).filter(carrier -> carrier.key.equals(key)).findFirst();
        }
    }

    /**
     * How many tags of one catalog a carrier holds.
     *
     * @since 0.1
     */
    public enum Cardinality {

        /** At most one tag of the catalog. */
        ONE("one"),

        /** Any number of tags of the catalog. */
        MANY("many");

        private final String key;

        Cardinality(String key) {
            this.key = key;
        }

        /**
         * Returns the word a configuration names the cardinality by.
         *
         * @return the word, in lower case
         */
        public String key() {
            return key;
        }

        /**
         * Returns the cardinality a configuration names by a word.
         *
         * @param key the word
         * @return the cardinality, or empty for another word
         * @throws NullPointerException if {@code key} is {@code null}
         */
        public static Optional<Cardinality> of(String key) {
            Objects.requireNonNull(key, "key");
            return Arrays.stream(values()).filter(cardinality -> cardinality.key.equals(key)).findFirst();
        }
    }
}
