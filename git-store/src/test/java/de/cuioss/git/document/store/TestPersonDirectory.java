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

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.Generators;
import org.jspecify.annotations.Nullable;

/**
 * A test person directory: {@link java.util.ServiceLoader} finds it under the id {@value #ID} through
 * {@code META-INF/services}, and a test creates it under any id. It behaves as a provider over the operator's own
 * source: {@link #pseudonym(String, String)} answers from a scripted map of authority and subject to pseudonym, filled
 * by {@link #register(String, String, String)} or {@link #caller(String)}, and {@link StoreOutcome#UNAVAILABLE} for a
 * pair the map does not hold; {@link #failWith(StoreResult)} scripts a non-success for every pair. Lookups and
 * searches are empty, a search for unbound entries is not supported, and the directory holds no images.
 * <p>
 * The map and the scripted non-success are safe for concurrent writers.
 */
public class TestPersonDirectory implements PersonDirectory {

    /** The id of the instance {@link java.util.ServiceLoader} creates. */
    public static final String ID = "test-directory";

    /** The detail of a pair the scripted map does not hold. */
    public static final String UNKNOWN_PAIR = "the test directory assigns no pseudonym";

    /** The detail of a search for unbound entries: the directory holds none and cannot tell. */
    public static final String NO_UNBOUND_ENTRIES = "binding: the test directory knows no unbound entries";

    /** The detail of every image read: the directory holds no images. */
    public static final String NO_IMAGES = "the test directory holds no images";

    private final String id;

    /** The scripted pseudonyms, keyed by authority and subject. */
    private final Map<Pair, String> pseudonyms = new ConcurrentHashMap<>();

    /** The scripted non-success of every lookup, or {@code null} when the map answers. */
    private final AtomicReference<@Nullable StoreResult<String>> failure = new AtomicReference<>();

    /** The number of calls of {@link #pseudonym(String, String)}. */
    private final AtomicInteger lookups = new AtomicInteger();

    /** The callers created for expected authors, so equal authors write as one caller. */
    private final Map<Author, Caller> callers = new ConcurrentHashMap<>();

    /** Distinguishes the generated pairs of one directory. */
    private final AtomicInteger generated = new AtomicInteger();

    /** An authority and a subject. */
    private record Pair(String authority, String subject) {
    }

    /** Creates the directory under the id {@value #ID}, as {@link java.util.ServiceLoader} does. */
    public TestPersonDirectory() {
        this(ID);
    }

    /**
     * Creates the directory under an id.
     *
     * @param id the id
     */
    public TestPersonDirectory(String id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    @Override
    public String id() {
        return id;
    }

    /**
     * Scripts the pseudonym of a pair.
     *
     * @param authority the authority
     * @param subject   the subject
     * @param pseudonym the pseudonym {@link #pseudonym(String, String)} answers for the pair
     */
    public void register(String authority, String subject, String pseudonym) {
        pseudonyms.put(new Pair(authority, subject), Objects.requireNonNull(pseudonym, "pseudonym"));
    }

    /**
     * Creates a caller with a generated authority and subject, without address, and scripts the pseudonym of its pair.
     *
     * @param pseudonym the pseudonym of the caller
     * @return the caller
     */
    public Caller caller(String pseudonym) {
        return caller(pseudonym, null);
    }

    /**
     * Creates a caller with a generated authority and subject and the address, and scripts the pseudonym of its pair.
     *
     * @param pseudonym the pseudonym of the caller
     * @param email     the address, or {@code null}
     * @return the caller
     */
    public Caller caller(String pseudonym, @Nullable String email) {
        int number = generated.incrementAndGet();
        var caller = new Caller(Generators.letterStrings(4, 12).next() + number,
                Generators.letterStrings(4, 12).next() + number, email);
        register(caller.authority(), caller.subject(), pseudonym);
        return caller;
    }

    /**
     * The caller of a resolved author: the same caller for equal authors, whose pair this directory resolves to the
     * author's pseudonym, with the author's address. A test of the package that asserts the pseudonym or the address
     * of a commit keeps the expected {@link Author} and writes as its caller.
     *
     * @param author the expected author
     * @return the caller
     */
    public Caller caller(Author author) {
        return callers.computeIfAbsent(author, expected -> caller(expected.pseudonym(), expected.email()));
    }

    /**
     * Scripts a non-success that every later {@link #pseudonym(String, String)} returns, whatever the pair.
     *
     * @param result the non-success
     * @throws IllegalArgumentException if {@code result} is a success
     */
    public void failWith(StoreResult<String> result) {
        if (result.isOk()) {
            throw new IllegalArgumentException("a scripted failure is no success");
        }
        failure.set(result);
    }

    /**
     * The number of calls of {@link #pseudonym(String, String)} so far.
     *
     * @return the count
     */
    public int lookups() {
        return lookups.get();
    }

    @Override
    public StoreResult<String> pseudonym(String authority, String subject) {
        lookups.incrementAndGet();
        var scripted = failure.get();
        if (scripted != null) {
            return scripted;
        }
        var pseudonym = pseudonyms.get(new Pair(authority, subject));
        if (pseudonym == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, UNKNOWN_PAIR);
        }
        return StoreResult.ok(pseudonym);
    }

    @Override
    public StoreResult<PersonEntry> entry(String pseudonym) {
        return StoreResult.ok(new PersonEntry.FormerMember(pseudonym, Set.of()));
    }

    /**
     * The person search: the directory holds no members, so a query has no match. A malformed criterion is
     * {@link StoreOutcome#MALFORMED} naming its position, a blank text and a tag that is no reference; a query for
     * unbound entries is {@link StoreOutcome#NOT_SUPPORTED}, as a provider over the operator's own source answers a
     * criterion it cannot evaluate.
     */
    @Override
    public StoreResult<List<PersonEntry.Member>> find(PersonQuery query) {
        Objects.requireNonNull(query, "query");
        String text = query.text();
        if (text != null && text.isBlank()) {
            return StoreResult.of(StoreOutcome.MALFORMED, "text: blank");
        }
        var noReference = query.tags().firstPosition(tag -> !TagCriteria.isReference(tag));
        if (noReference.isPresent()) {
            return StoreResult.of(StoreOutcome.MALFORMED,
                    "tags." + noReference.get() + ": not of the form <catalog>:<id>");
        }
        if (query.binding() == PersonQuery.Binding.UNBOUND) {
            return StoreResult.of(StoreOutcome.NOT_SUPPORTED, NO_UNBOUND_ENTRIES);
        }
        return StoreResult.ok(List.of());
    }

    /**
     * The profile image of a pseudonym: the directory holds no images, so it answers the passed-on
     * {@link GitOutcome#NOT_FOUND} for every pseudonym, as a provider without images does.
     */
    @Override
    public StoreResult<BinaryContent> image(String pseudonym) {
        Objects.requireNonNull(pseudonym, "pseudonym");
        return StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, NO_IMAGES));
    }

}
