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
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;

/**
 * The person directory of the writers of the {@code git-forms} tests: for its one authority, {@value #AUTHORITY}, it
 * resolves a subject {@value #SUBJECT_PREFIX}{@code <pseudonym>} to the pseudonym, so a test names the pseudonym it
 * expects by creating the caller with {@link #caller(String)}, and the subject always differs from the pseudonym: a
 * test fails when the subject is written where the pseudonym belongs. Any other authority is
 * {@link StoreOutcome#UNAVAILABLE}, any other subject {@link StoreOutcome#REFUSED}. {@link #entry(String)} answers the
 * passed-on {@link GitOutcome#NOT_FOUND} for every pseudonym; a test that needs another answer for a person field
 * passes an EasyMock double of {@link PersonDirectory} to {@link DocumentTransitions}, as {@code PersonFieldCheckTest}
 * does. The directory writes nothing: every other operation is {@link StoreOutcome#NOT_SUPPORTED}.
 */
final class TestPersons implements PersonDirectory {

    /** The one authority the directory resolves. */
    static final String AUTHORITY = "test-authority";

    /** The start of every subject the directory resolves; the pseudonym is the rest of the subject. */
    static final String SUBJECT_PREFIX = "subject-of-";

    /** The directory every fixture of the package passes to its writer. */
    static final TestPersons DIRECTORY = new TestPersons();

    private static final String NOT_SUPPORTED = "the test directory writes no entries";

    /** The detail of the answer of {@link #entry(String)}. */
    private static final String NO_ENTRY = "the test directory holds no entries";

    /** The scripted changes of an answer, keyed by subject; a test uses a subject of its own and {@link #forget}s it. */
    private final Map<String, Switch> switches = new ConcurrentHashMap<>();

    /**
     * The answer of a subject from some lookup on.
     *
     * @param remaining the lookups still answered as the subject names the pseudonym
     * @param pseudonym the pseudonym answered after them
     */
    private record Switch(AtomicInteger remaining, String pseudonym) {
    }

    /** The scripted actions run before a lookup, keyed by subject; each runs once and is removed before it runs. */
    private final Map<String, Hook> hooks = new ConcurrentHashMap<>();

    /**
     * An action run before one lookup of a subject.
     *
     * @param remaining the lookups still answered before the action runs
     * @param action    the action, run before the answer of the next lookup
     */
    private record Hook(AtomicInteger remaining, Runnable action) {
    }

    private TestPersons() {
    }

    /**
     * Scripts an action that runs once, before the answer of a later lookup of a caller, as a write of the same author
     * lands between two steps of one operation. The action runs after the hook is removed, so a lookup it makes itself
     * does not run it again. A test uses a caller of its own and {@linkplain #forget(Caller) forgets} it at the end.
     *
     * @param caller  a caller created by {@link #caller(String)}
     * @param lookups the number of lookups of the caller answered before the action runs; {@code 0} runs it at the next
     * @param action  the action
     */
    static void beforeLookup(Caller caller, int lookups, Runnable action) {
        DIRECTORY.hooks.put(caller.subject(), new Hook(new AtomicInteger(lookups), action));
    }

    /**
     * Scripts the directory to answer another pseudonym for a caller after a number of lookups, as it does when a binding
     * is published between two writes of one operation. A test uses a caller of its own and
     * {@linkplain #forget(Caller) forgets} it at the end; the directory is shared by the tests of the package.
     *
     * @param caller    a caller created by {@link #caller(String)}
     * @param lookups   the number of lookups of the caller still answered with its own pseudonym; {@code 0} switches
     *                  at once
     * @param pseudonym the pseudonym every later lookup answers
     */
    static void switchAfter(Caller caller, int lookups, String pseudonym) {
        DIRECTORY.switches.put(caller.subject(), new Switch(new AtomicInteger(lookups), pseudonym));
    }

    /**
     * Removes the scripted change and the scripted action of a caller.
     *
     * @param caller the caller of {@link #switchAfter(Caller, int, String)}
     */
    static void forget(Caller caller) {
        DIRECTORY.switches.remove(caller.subject());
        DIRECTORY.hooks.remove(caller.subject());
    }

    /**
     * The caller whose pseudonym the directory resolves to the given one.
     *
     * @param pseudonym the pseudonym the caller writes under
     * @return the caller of {@value #AUTHORITY} with the subject {@value #SUBJECT_PREFIX}{@code <pseudonym>}, which
     *         differs from the pseudonym, without address
     */
    static Caller caller(String pseudonym) {
        return Caller.of(AUTHORITY, SUBJECT_PREFIX + pseudonym);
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
        if (!AUTHORITY.equals(authority)) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, "the test directory knows one authority");
        }
        if (!subject.startsWith(SUBJECT_PREFIX) || subject.length() == SUBJECT_PREFIX.length()) {
            return StoreResult.of(StoreOutcome.REFUSED, "the test directory knows no such subject");
        }
        Hook hook = hooks.get(subject);
        if (hook != null && hook.remaining().getAndDecrement() <= 0 && hooks.remove(subject, hook)) {
            hook.action().run();
        }
        Switch scripted = switches.get(subject);
        if (scripted != null && scripted.remaining().getAndDecrement() <= 0) {
            return StoreResult.ok(scripted.pseudonym());
        }
        return StoreResult.ok(subject.substring(SUBJECT_PREFIX.length()));
    }

    /**
     * The entry of a pseudonym: the passed-on {@link GitOutcome#NOT_FOUND} for every pseudonym, as the default directory
     * answers for a pseudonym it holds no entry for.
     */
    @Override
    public StoreResult<PersonEntry> entry(String pseudonym) {
        Objects.requireNonNull(pseudonym, "pseudonym");
        return StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, NO_ENTRY));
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
