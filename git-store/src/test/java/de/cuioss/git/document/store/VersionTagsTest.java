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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;


import de.cuioss.git.document.core.ReferenceListingException;
import de.cuioss.git.document.store.DocumentCollection.Kind;
import de.cuioss.git.document.store.VersionTags.ForeignTag;
import de.cuioss.git.document.store.VersionTags.VersionTag;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TagBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("What a version is (GDR-STORE-6)")
class VersionTagsTest {

    private static final Instant TIME = Instant.ofEpochSecond(100_000);

    private static DocumentKey document(String collection) {
        return new DocumentKey(new DocumentCollection(collection, Kind.PER_DOCUMENT), Ulid.next());
    }

    private static void point(Repository repository, String ref, ObjectId id) throws IOException {
        RefUpdate update = repository.updateRef(ref);
        update.setNewObjectId(id);
        update.setForceUpdate(true);
        update.update();
    }

    private static ObjectId blob(Repository repository) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            ObjectId blob = inserter.insert(Constants.OBJ_BLOB, "content".getBytes(UTF_8));
            inserter.flush();
            return blob;
        }
    }

    @Test
    @DisplayName("a tag on the version commit of its document and number on main is a version, also an annotated one")
    void versionsOnMain(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = document("items");
        var first = FixtureRefs.versionCommit(repository, StoreReferences.version(key, 1), TIME);
        var second = FixtureRefs.versionCommit(repository, StoreReferences.version(key, 2), TIME);
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            var annotated = new TagBuilder();
            annotated.setObjectId(second, Constants.OBJ_COMMIT);
            annotated.setTag("v2");
            annotated.setTagger(new PersonIdent("fixture", "", TIME, ZoneOffset.UTC));
            annotated.setMessage("annotated");
            ObjectId tag = inserter.insert(annotated);
            inserter.flush();
            point(repository, StoreReferences.version(key, 2), tag);
        }

        var tags = VersionTags.of(repository, key);

        assertAll(
                () -> assertEquals(List.of(new VersionTag(StoreReferences.version(key, 1), first, 1),
                                new VersionTag(StoreReferences.version(key, 2), second, 2)), tags.versions(),
                        "both, the annotated tag peeled to its commit"),
                () -> assertEquals(List.of(), tags.foreign(), "none is foreign"),
                () -> assertEquals(3, tags.nextNumber(), "the next number follows the highest version"));
    }

    @Test
    @DisplayName("a tag on a blob, on the version commit of another number or document, and without main is foreign")
    void foreignTargets(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = document("items");
        var other = document("items");
        var first = FixtureRefs.versionCommit(repository, StoreReferences.version(key, 1), TIME);
        var blob = blob(repository);
        point(repository, StoreReferences.version(key, 2), first);
        point(repository, StoreReferences.version(key, 3), blob);
        point(repository, StoreReferences.version(other, 1), first);

        var tags = VersionTags.ofCollection(repository, "items");
        var next = VersionTags.of(repository, key).nextNumber();
        point(repository, StoreReferences.MAIN, MalformedObjects.commit(repository,
                MalformedObjects.emptyTree(repository), "another history"));
        var withoutTheChain = VersionTags.of(repository, key);

        assertAll(
                () -> assertEquals(List.of(new VersionTag(StoreReferences.version(key, 1), first, 1)),
                        tags.versions(), "the one tag on its own version commit"),
                () -> assertEquals(List.of(new ForeignTag(StoreReferences.version(key, 2), first),
                                new ForeignTag(StoreReferences.version(key, 3), blob),
                                new ForeignTag(StoreReferences.version(other, 1), first)).stream()
                                .sorted((one, two) -> one.reference().compareTo(two.reference())).toList(),
                        tags.foreign(), "the others, each with its target"),
                () -> assertEquals(4, next, "the lowest number above the version whose tag name is free"),
                () -> assertEquals(List.of(), withoutTheChain.versions(),
                        "a version commit that is not on main is none"),
                () -> assertEquals(4, withoutTheChain.nextNumber(), "and the names taken are skipped"));
    }

    @Test
    @DisplayName("a version commit that main reaches through a second parent only is no version")
    void secondParentIsNotMain(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = document("items");
        var version = FixtureRefs.versionCommit(repository, StoreReferences.version(key, 1), TIME);
        var tree = MalformedObjects.emptyTree(repository);
        var unrelated = MalformedObjects.commit(repository, tree, "unrelated");
        var main = repository.exactRef(StoreReferences.MAIN).getObjectId();
        point(repository, StoreReferences.MAIN, MalformedObjects.commit(repository, tree, "merge", unrelated, main));

        var tags = VersionTags.of(repository, key);

        assertAll(
                () -> assertEquals(List.of(), tags.versions(), "the first-parent chain of main does not hold it"),
                () -> assertEquals(List.of(new ForeignTag(StoreReferences.version(key, 1), version)), tags.foreign(),
                        "it is reported as foreign"));
    }

    @Test
    @DisplayName("a tag on a missing object and one on a commit JGit cannot parse are foreign and end no reading")
    void unreadableTargets(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = document("items");
        var first = FixtureRefs.versionCommit(repository, StoreReferences.version(key, 1), TIME);
        var missing = ObjectId.fromString("0123456789abcdef0123456789abcdef01234567");
        var malformed = MalformedObjects.invalidTreeIdCommit(repository);
        MalformedObjects.writeLooseRef(repository, StoreReferences.version(key, 2), missing);
        MalformedObjects.writeLooseRef(repository, StoreReferences.version(key, 3), malformed);

        var tags = VersionTags.of(repository, key);

        assertAll(
                () -> assertEquals(List.of(new VersionTag(StoreReferences.version(key, 1), first, 1)),
                        tags.versions(), "the version is still read"),
                () -> assertEquals(List.of(new ForeignTag(StoreReferences.version(key, 2), missing),
                                new ForeignTag(StoreReferences.version(key, 3), malformed)), tags.foreign(),
                        "both are foreign, with the object their tag names"),
                () -> assertEquals(4, tags.nextNumber(), "and the next finalize skips their names"));
    }

    @Test
    @DisplayName("a tag whose reference file is no reference ends the reading, where the version would be missing")
    void damagedTagEndsTheReading(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = document("items");
        var first = FixtureRefs.versionCommit(repository, StoreReferences.version(key, 1), TIME);
        var file = repository.getDirectory().toPath().resolve(StoreReferences.version(key, 1));

        var intact = VersionTags.of(repository, key);
        Files.writeString(file, "");

        assertAll(
                () -> assertEquals(List.of(new VersionTag(StoreReferences.version(key, 1), first, 1)),
                        intact.versions(), "the version is read while its file is intact"),
                () -> assertThrows(ReferenceListingException.class, () -> VersionTags.of(repository, key),
                        "no reading without the version"));
    }

    @Test
    @DisplayName("a commit JGit cannot parse that names a version commit as its tree leaves that version a version")
    void malformedTargetLeavesTheOthers(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = document("items");
        var second = FixtureRefs.versionCommit(repository, StoreReferences.version(key, 2), TIME);
        // read first, by the order of the names: its tree line names the version commit, its parent line no id
        var malformed = MalformedObjects.invalidParentIdCommit(repository, second);
        MalformedObjects.writeLooseRef(repository, StoreReferences.version(key, 1), malformed);

        var tags = VersionTags.of(repository, key);

        assertAll(
                () -> assertEquals(List.of(new VersionTag(StoreReferences.version(key, 2), second, 2)),
                        tags.versions(), "the version read after the malformed commit is still one"),
                () -> assertEquals(List.of(new ForeignTag(StoreReferences.version(key, 1), malformed)),
                        tags.foreign(), "only the tag on the malformed commit is foreign"));
    }

    @Test
    @DisplayName("an annotated tag that names a blob as a commit is foreign and ends no reading")
    void mistypedTagTarget(@Remote LocalRemote remote) throws Exception {
        var repository = remote.repository();
        var key = document("items");
        var second = FixtureRefs.versionCommit(repository, StoreReferences.version(key, 2), TIME);
        var blob = blob(repository);
        ObjectId mistyped;
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            mistyped = inserter.insert(Constants.OBJ_TAG, ("object " + blob.name()
                    + "\ntype commit\ntag t\ntagger a <a@example.org> 1 +0000\n\nm\n").getBytes(UTF_8));
            inserter.flush();
        }
        MalformedObjects.writeLooseRef(repository, StoreReferences.version(key, 1), mistyped);

        var tags = VersionTags.of(repository, key);

        assertAll(
                () -> assertEquals(List.of(new VersionTag(StoreReferences.version(key, 2), second, 2)),
                        tags.versions(), "the version is still read"),
                () -> assertEquals(List.of(new ForeignTag(StoreReferences.version(key, 1), blob)), tags.foreign(),
                        "the tag is foreign, with the object it names"));
    }
}
