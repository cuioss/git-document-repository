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
import java.util.Objects;
import java.util.Set;


import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;

/**
 * The person directory of the writers of the {@code git-forms} tests: for its one authority, {@value #AUTHORITY}, it
 * resolves every subject to the subject itself as pseudonym, so a test names the pseudonym it expects by creating the
 * caller with {@link #caller(String)}. Any other authority is {@link StoreOutcome#UNAVAILABLE}. The directory keeps no
 * entries: every other operation is {@link StoreOutcome#NOT_SUPPORTED}.
 */
final class TestPersons implements PersonDirectory {

    /** The one authority the directory resolves. */
    static final String AUTHORITY = "test-authority";

    /** The directory every fixture of the package passes to its writer. */
    static final TestPersons DIRECTORY = new TestPersons();

    private static final String NOT_SUPPORTED = "the test directory keeps no entries";

    private TestPersons() {
    }

    /**
     * The caller whose pseudonym the directory resolves to the given one.
     *
     * @param pseudonym the pseudonym the caller writes under
     * @return the caller of {@value #AUTHORITY} with the pseudonym as subject, without address
     */
    static Caller caller(String pseudonym) {
        return Caller.of(AUTHORITY, pseudonym);
    }

    /**
     * The pseudonym the directory resolves for a caller of {@value #AUTHORITY}, which a test expects on a commit or a
     * completion.
     *
     * @param caller a caller created by {@link #caller(String)}
     * @return its pseudonym
     */
    static String pseudonymOf(Caller caller) {
        return Objects.requireNonNull(DIRECTORY.pseudonym(caller.authority(), caller.subject()).value(),
                "a caller of the test authority");
    }

    @Override
    public String id() {
        return "forms-test";
    }

    @Override
    public StoreResult<String> pseudonym(String authority, String subject) {
        Objects.requireNonNull(authority, "authority");
        Objects.requireNonNull(subject, "subject");
        return AUTHORITY.equals(authority) ? StoreResult.ok(subject)
                : StoreResult.of(StoreOutcome.UNAVAILABLE, "the test directory knows one authority");
    }

    @Override
    public StoreResult<PersonEntry> entry(String pseudonym) {
        return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
    }

    @Override
    public StoreResult<List<String>> holders(String team, String role) {
        return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
    }

    @Override
    public StoreResult<PersonEntry.Member> save(PersonEntry.Member entry) {
        return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
    }

    @Override
    public StoreResult<String> saveUnbound(String name, Set<Membership> memberships) {
        return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
    }

    @Override
    public StoreResult<List<PersonEntry.Member>> unbound(Set<Membership> memberships) {
        return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
    }

    @Override
    public StoreResult<String> bind(String pseudonym, String authority, String subject) {
        return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
    }

    @Override
    public StoreResult<String> erase(String pseudonym) {
        return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NOT_SUPPORTED);
    }
}
