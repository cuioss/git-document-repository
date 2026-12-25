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
import java.util.Optional;


import de.cuioss.git.document.store.DocumentCollection;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.Ulid;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The keys and running numbers of new documents and entries (GDR-FORMS-9).
 * <p>
 * A new document of a per-document kind is stored under a ULID from the first draft on: {@link #newKey(Kind)} returns
 * its key, whose id names its working branch, its versions and its data directory. A new entry of a numbered kind starts
 * under a ULID too, the key of its draft and the name of its directory until then; it receives its readable running
 * number on its first save, inside the per-attempt step of that save, from the counter file
 * {@code <collection>/.counter} of the attempt's tip: the next counter formatted by {@link #number(Numbering, long)}
 * names the directory of the entry, to which the directory of the draft is moved, and the advanced counter is written
 * in the same commit. Two creators that read the same counter race on the collection branch; the compare-and-swap of
 * the store refuses the loser's push, and its re-applied attempt reads the winner's counter and takes the next number,
 * so no two entries receive the same number. {@link #isAssigned(Kind, DocumentKey)} tells a key that carries its running number
 * from the ULID key of a draft. {@link Ulid#next()} is the only source of an id.
 *
 * @since 0.1
 */
public final class RunningNumbers {

    private static final CounterCodec COUNTER = new CounterCodec();

    /** The detail of a counter path of an earlier repository that holds a directory. */
    static final String NO_COUNTER_FILE = "counter: not a file";

    /** The detail of a collection branch of an earlier repository that is behind its fetched tip. */
    static final String BEHIND = "counter: the branch is behind its fetched tip";

    private RunningNumbers() {
    }

    /**
     * Creates the key of a new document of a per-document kind, or of the draft of a new entry of a numbered kind.
     *
     * @param kind the kind
     * @return the key in the collection of the kind, with a fresh ULID as its id
     * @throws NullPointerException     if {@code kind} is {@code null}
     * @throws IllegalArgumentException if the collection of the kind is no valid collection name of the store
     */
    public static DocumentKey newKey(Kind kind) {
        Objects.requireNonNull(kind, "kind");
        return new DocumentKey(collection(kind), Ulid.next());
    }

    /**
     * Formats a running number: the prefix of the numbering followed by the counter, zero-padded to its digits.
     *
     * @param numbering the numbering of the kind
     * @param counter   the counter, from 1
     * @return {@link FormsOutcome#OK} with the number, for example {@code R-042} for the prefix {@code R-}, 3 digits and
     *         the counter 42; the passed-on {@link StoreOutcome#MALFORMED} for a counter that needs more digits than the
     *         numbering has, its detail naming the limit
     * @throws NullPointerException     if {@code numbering} is {@code null}
     * @throws IllegalArgumentException if {@code counter} is less than 1
     */
    public static FormsResult<String> number(Numbering numbering, long counter) {
        Objects.requireNonNull(numbering, "numbering");
        if (counter < 1) {
            throw new IllegalArgumentException("counter: a running number starts at 1");
        }
        String digits = Long.toString(counter);
        if (digits.length() > numbering.digits()) {
            return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DocumentLayout.COUNTER_FILE + ": a counter of more than " + numbering.digits()
                            + " digits, the limit of the numbering"));
        }
        return FormsResult.ok(numbering.prefix() + "0".repeat(numbering.digits() - digits.length()) + digits);
    }

    /**
     * Tells whether the key of an entry carries its running number: its id is the prefix of the numbering followed by
     * exactly its digits. A key that does not, such as the ULID key of a draft from {@link #newKey(Kind)}, receives its
     * number on its first save.
     *
     * @param kind the numbered kind
     * @param key  the key of an entry of the kind
     * @return whether the id of the key is a running number of the kind
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered
     */
    public static boolean isAssigned(Kind kind, DocumentKey key) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(key, "key");
        Numbering numbering = kind.numbering();
        if (numbering == null) {
            throw new IllegalArgumentException("kind: a per-document kind has no running numbers");
        }
        String id = key.id();
        if (id.length() != numbering.prefix().length() + numbering.digits() || !id.startsWith(numbering.prefix())) {
            return false;
        }
        return id.substring(numbering.prefix().length()).chars().allMatch(c -> c >= '0' && c <= '9');
    }

    /**
     * Reads the counter of a numbered kind in an earlier repository of its alias (GDR-FORMS-24): the counter file at
     * the tip of the collection branch of that repository. The first number a later repository allocates continues
     * after it ({@link DocumentTransitions.Definition#continuing(Earlier)}), so no two entries of the alias receive
     * one number and no link names two entries.
     *
     * @param clone the bare clone of the earlier repository, as its writer returns it
     * @param kind  the numbered kind as that repository holds it, below the path of its entry of the registry
     *              ({@link Kind#at(String)})
     * @return the reading of the counter: {@link FormsOutcome#OK} with the counter, 0 for a repository without a
     *         counter file; the passed-on {@link StoreOutcome#MALFORMED} for a counter file that is no counter and
     *         for a directory at its path, and with the detail
     *         {@code counter: the branch is behind its fetched tip} while the collection branch of the clone differs
     *         from the tip its last fetch or push recorded, as a branch the store holds back does (GDR-STORE-26):
     *         its counter may be lower than the one the repository has reached, and a fetch does not resolve a hold; the
     *         result of a read failure for a clone that cannot be read
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered
     */
    public static Earlier earlier(Repository clone, Kind kind) {
        Objects.requireNonNull(clone, "clone");
        if (!Objects.requireNonNull(kind, "kind").isNumbered()) {
            throw new IllegalArgumentException("kind: a per-document kind has no running numbers");
        }
        var reader = new CloneReader(clone);
        // the branch of a numbered collection is the same for every key
        String branch = StoreReferences.target(newKey(kind));
        String path = kind.documentCollection().directory() + '/' + DocumentLayout.COUNTER_FILE;
        return () -> {
            try {
                Optional<String> fetched = reader.tip(StoreReferences.fetched(branch));
                if (fetched.isPresent() && !fetched.equals(reader.tip(branch))) {
                    // the store holds the branch back, or a fetch or save is between its two reference updates:
                    // the counter of the tip may be lower than the one the repository has reached
                    return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, BEHIND));
                }
                Optional<byte[]> content = reader.read(branch, path);
                if (content.isEmpty()) {
                    // a directory at the path reads as empty too, and is no repository without a counter
                    return reader.isDirectory(branch, path)
                            ? FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NO_COUNTER_FILE))
                            : FormsResult.ok(0L);
                }
                StoreResult<Long> decoded = COUNTER.decode(content.get());
                return decoded.isOk() ? FormsResult.ok(Objects.requireNonNull(decoded.value()))
                        : FormsResult.passOn(decoded);
            } catch (CloneReader.ReadFailure e) {
                return TransitionGuards.readFailed(e).result();
            }
        };
    }

    /**
     * The highest of the counters several earlier repositories of an alias reached (GDR-FORMS-24): the reading for an
     * alias that rolled over more than once, whose latest earlier repository may hold no entry of the kind.
     *
     * @param counters the readings of the earlier repositories, in any order
     * @return a reading that answers the highest counter, 0 for no reading, and the first result that is no valid
     *         counter as it is
     * @throws NullPointerException if the list or an element is {@code null}
     */
    public static Earlier highest(List<Earlier> counters) {
        List<Earlier> readings = List.copyOf(counters);
        return () -> {
            long highest = 0;
            for (Earlier reading : readings) {
                FormsResult<Long> reached = reading.counter();
                @Nullable Long counter = reached.value();
                if (!reached.isOk() || counter == null || counter < 0) {
                    return reached;
                }
                highest = Math.max(highest, counter);
            }
            return FormsResult.ok(highest);
        };
    }

    /**
     * The counter an earlier repository of an alias reached, read when a later repository allocates its first number
     * (GDR-FORMS-24). {@link #earlier(Repository, Kind)} reads it from a clone; an application may supply another
     * source.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Earlier {

        /**
         * Reads the counter.
         *
         * @return {@link FormsOutcome#OK} with the counter, not negative, 0 when the earlier repository allocated no
         *         number; any other result refuses the save that asked, with its outcome and detail. An
         *         implementation is called inside the per-attempt step of a save, so it must not call the writer of
         *         that save; an exception it throws leaves the save
         */
        FormsResult<Long> counter();
    }

    /** The collection of a kind, as the store names it. */
    private static DocumentCollection collection(Kind kind) {
        return kind.documentCollection();
    }
}
