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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.test.generator.Generators;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;

/**
 * The clock and the helpers the tests of the anchoring and of the schedules share: generated names, the value of a
 * success, and commits written onto a reference of a repository.
 */
final class AnchorFixtures {

    private AnchorFixtures() {
    }

    /** @return a generated word of lower-case letters */
    static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 12, 20).next();
    }

    /** @return a generated pseudonym */
    static String pseudonym() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 16, 24).next();
    }

    /**
     * Returns the value of a result, which must be a success.
     *
     * @param result the result
     * @param <V>    the type of the value
     * @return its value
     */
    static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.outcome() + " " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    /** @return the reference of version 1 of a generated document */
    static String versionReference() {
        var collection = value(DocumentCollection.of("c" + word(), DocumentCollection.Kind.PER_DOCUMENT));
        return StoreReferences.version(value(DocumentKey.of(collection, Ulid.next())), 1);
    }

    /**
     * Writes a commit of now holding one generated file onto a reference, forcing the reference.
     *
     * @param repository the repository
     * @param ref        the reference
     * @param parents    the parents of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId commit(Repository repository, String ref, ObjectId... parents) throws IOException {
        return commit(repository, ref, Instant.now(), parents);
    }

    /**
     * Writes a commit holding one generated file at a time onto a reference, forcing the reference.
     *
     * @param repository the repository
     * @param ref        the reference
     * @param time       the author and the committer time
     * @param parents    the parents of the commit
     * @return the id of the commit
     * @throws IOException if the repository cannot be written
     */
    static ObjectId commit(Repository repository, String ref, Instant time, ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var tree = new TreeFormatter();
            tree.append(word(), FileMode.REGULAR_FILE,
                    inserter.insert(Constants.OBJ_BLOB, word().getBytes(StandardCharsets.UTF_8)));
            var commit = new CommitBuilder();
            var ident = new PersonIdent(pseudonym(), "", time, ZoneOffset.UTC);
            commit.setTreeId(inserter.insert(tree));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            setRef(repository, ref, id);
            return id;
        }
    }

    /**
     * Points a reference at an object, forcing it.
     *
     * @param repository the repository
     * @param ref        the reference
     * @param id         the object
     * @throws IOException if the reference cannot be written
     */
    static void setRef(Repository repository, String ref, ObjectId id) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(id);
        update.setForceUpdate(true);
        var result = update.update();
        assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
    }

    /** A clock that stands still until a test moves it. */
    static final class MovableClock extends Clock {

        private final AtomicReference<Instant> now;

        MovableClock(Instant start) {
            now = new AtomicReference<>(start);
        }

        void advance(Duration duration) {
            now.updateAndGet(instant -> instant.plus(duration));
        }

        void set(Instant next) {
            now.set(next);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }
}
