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

import static de.cuioss.git.document.forms.DocumentTransitionsTest.bytes;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.commit;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.defined;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.directory;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.document;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.files;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.schema;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.seedMain;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.stored;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.template;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.tip;
import static de.cuioss.git.document.forms.DocumentTransitionsTest.value;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;


import de.cuioss.git.document.forms.AccessCheckTest.Recording;
import de.cuioss.git.document.forms.DocumentTransitionsTest.Fixture;
import de.cuioss.git.document.forms.DocumentTransitionsTest.TestSigning;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreReferences;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The right of the transition {@code save} for the attached files of a document (GDR-FORMS-5, GDR-FORMS-3):
 * {@link Attachments#attach} and {@link Attachments#detach} change the content of a document in its current state, so
 * they ask the {@link AccessCheck} for the right of the transition {@code save} of that state, before a byte is read
 * and before anything is written; a transition {@code save} without a right asks nothing, a state that offers none
 * takes no attached file and loses none, and a workflow whose transition {@code save} declares a right is refused
 * without a check.
 * <p>
 * The workflow, the right, the outcomes and the details are the contract and kept as literals.
 */
@DisplayName("Attachments, the right of the transition save (GDR-FORMS-5)")
class AttachmentsAccessTest {

    private static final Caller AUTHOR = TestPersons.caller("p-author");

    private static final byte[] CONTENT = "%PDF-1.7 an offer".getBytes(StandardCharsets.UTF_8);

    private static final String PDF = "application/pdf";

    @TempDir
    Path temp;

    /** A stream that counts every read and holds nothing. */
    private static final class Unread extends InputStream {

        private final AtomicInteger reads = new AtomicInteger();

        @Override
        public int read() {
            reads.incrementAndGet();
            return -1;
        }

        int reads() {
            return reads.get();
        }
    }

    private Fixture open(LocalRemote remote, AccessCheck check) {
        return DocumentTransitionsTest.openChecked(temp, remote,
                defined(AttachmentsTest.kind(null), schema(), AccessCheckTest.rights(), template()),
                new TestSigning(Integer.MAX_VALUE), DocumentTransitionsTest.VERIFY_EVERY, check);
    }

    private static Attachments attachments(Fixture fixture, @Nullable AccessCheck check) {
        return new Attachments(fixture.writer(), AttachmentsTest.kind(null), schema(), AccessCheckTest.rights().units(),
                check);
    }

    private static Map<String, String> drafted(Fixture fixture, DocumentKey key) {
        return files(fixture.bareClone(), value(StoreReferences.draft("p-author", key)));
    }

    private static long attachedFiles(Fixture fixture, DocumentKey key) {
        return drafted(fixture, key).keySet().stream().filter(path -> path.contains("/files/")).count();
    }

    @Test
    @DisplayName("GDR-FORMS-5: attach in a state whose transition save is denied is ACCESS_DENIED, nothing read or written")
    void attachDenied(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var check = new Recording(Map.of("edit", AccessResult.DENIED));
        var unread = new Unread();
        try (var fixture = open(remote, check)) {
            var result = attachments(fixture, check).attach(AUTHOR, key, "offer.pdf", PDF, unread, CONTENT.length,
                    "Attach");

            assertAll(
                    () -> assertEquals(FormsResult.of(FormsOutcome.ACCESS_DENIED,
                            "access: denied for changed content"), result, "refused by the check"),
                    () -> assertEquals(List.of(new AccessRequest("p-author", key, "edit")), check.requests,
                            "asked once, for the right of the transition save of the initial state of a new document"),
                    () -> assertEquals(0, unread.reads(), "nothing read"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", key))),
                            "no draft written"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: attach and detach ask the right of the transition save on every call; a denied detach keeps the file")
    void attachAndDetach(@Remote LocalRemote remote) {
        seedMain(remote);
        var key = document();
        var decisions = new ArrayList<>(List.of(AccessResult.GRANTED, AccessResult.DENIED, AccessResult.GRANTED));
        List<AccessRequest> requests = new ArrayList<>();
        AccessCheck sequence = request -> {
            requests.add(request);
            return decisions.removeFirst();
        };
        try (var fixture = open(remote, sequence)) {
            var attachments = attachments(fixture, sequence);
            var attached = attachments.attach(AUTHOR, key, "offer.pdf", PDF, new ByteArrayInputStream(CONTENT),
                    CONTENT.length, "Attach");
            assertTrue(attached.isOk(), () -> "attached: " + attached.outcome() + " " + attached.detail());
            var attachment = Objects.requireNonNull(attached.value());

            var denied = attachments.detach(AUTHOR, key, attachment, "Detach");
            var afterDenial = attachedFiles(fixture, key);
            var detached = attachments.detach(AUTHOR, key, attachment, "Detach");

            assertAll(
                    () -> assertEquals(FormsOutcome.ACCESS_DENIED, denied.outcome(), "the detach refused"),
                    () -> assertEquals("access: denied for changed content", denied.detail(), "the detail"),
                    () -> assertEquals(1, afterDenial, "the denied detach keeps the file"),
                    () -> assertTrue(detached.isOk(), "the granted detach"),
                    () -> assertEquals(0, attachedFiles(fixture, key), "the file removed"),
                    () -> assertEquals(List.of("edit", "edit", "edit"),
                            requests.stream().map(AccessRequest::right).toList(), "once per call"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a transition save without a right asks nothing; a check that cannot decide is UNAVAILABLE")
    void stateWithoutRightAndUnavailable(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var inReview = document();
        var inDraft = document();
        commit(remote.repository(), StoreReferences.target(inReview),
                stored(directory(inReview) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
        var check = new Recording(Map.of("edit", AccessResult.UNAVAILABLE));
        var unread = new Unread();
        try (var fixture = open(remote, check)) {
            value(fixture.writer().fetch());
            var attachments = attachments(fixture, check);

            var open = attachments.attach(AUTHOR, inReview, "offer.pdf", PDF, new ByteArrayInputStream(CONTENT),
                    CONTENT.length, "Attach");
            var asked = check.requests.size();
            var unavailable = attachments.attach(AUTHOR, inDraft, "offer.pdf", PDF, unread, CONTENT.length, "Attach");

            assertAll(
                    () -> assertTrue(open.isOk(), () -> "attached in review: " + open.outcome() + " " + open.detail()),
                    () -> assertEquals(0, asked, "the transition save of review declares no right: the check is not called"),
                    () -> assertEquals(FormsResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE,
                            "access: the check could not decide")), unavailable, "passed on, not a denial"),
                    () -> assertEquals(0, unread.reads(), "nothing read"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: attach and detach in a state without the transition save are TRANSITION_REFUSED,"
            + " nothing asked, read or written")
    void stateWithoutSave(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var finalized = document();
        var moving = document();
        commit(remote.repository(), StoreReferences.target(finalized),
                stored(directory(finalized) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved"), main);
        var inReview = commit(remote.repository(), StoreReferences.target(moving),
                stored(directory(moving) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "review"), main);
        var check = new Recording(Map.of());
        var unread = new Unread();
        var refused = FormsResult.of(FormsOutcome.TRANSITION_REFUSED, "content: the current state offers no save");
        try (var fixture = open(remote, check)) {
            value(fixture.writer().fetch());
            var attachments = attachments(fixture, check);
            var attached = attachments.attach(AUTHOR, moving, "offer.pdf", PDF, new ByteArrayInputStream(CONTENT),
                    CONTENT.length, "Attach");
            assertTrue(attached.isOk(), () -> "attached in review: " + attached.outcome() + " " + attached.detail());
            commit(remote.repository(), StoreReferences.target(moving),
                    stored(directory(moving) + DocumentLayout.DOCUMENT_FILE, "First", "owner", "approved"), inReview);
            value(fixture.writer().fetch());

            var attach = attachments.attach(AUTHOR, finalized, "offer.pdf", PDF, unread, CONTENT.length, "Attach");
            var detach = attachments.detach(AUTHOR, moving, Objects.requireNonNull(attached.value()), "Detach");

            assertAll(
                    () -> assertEquals(refused, attach, "attach"),
                    () -> assertEquals(0, unread.reads(), "nothing read"),
                    () -> assertNull(tip(fixture.bareClone(), value(StoreReferences.draft("p-author", finalized))),
                            "no draft written"),
                    () -> assertEquals(refused.outcome(), detach.outcome(), "detach"),
                    () -> assertEquals(refused.detail(), detach.detail(), "the detail of the detach"),
                    () -> assertEquals(1, attachedFiles(fixture, moving), "the refused detach keeps the file"),
                    () -> assertEquals(List.of(), check.requests, "no right is asked"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a document whose state cannot be read is MALFORMED before the check is asked")
    void unreadableState(@Remote LocalRemote remote) {
        var main = seedMain(remote);
        var key = document();
        commit(remote.repository(), StoreReferences.target(key),
                Map.of(directory(key) + DocumentLayout.DOCUMENT_FILE, bytes("- not a mapping\n")), main);
        var check = new Recording(Map.of());
        try (var fixture = open(remote, check)) {
            value(fixture.writer().fetch());

            var result = attachments(fixture, check).attach(AUTHOR, key, "offer.pdf", PDF,
                    new ByteArrayInputStream(CONTENT), CONTENT.length, "Attach");

            assertAll(
                    () -> assertEquals(new FormsResult.PassedOn(StoreOutcome.MALFORMED), result.outcome(),
                            "the unreadable file"),
                    () -> assertEquals(List.of(), check.requests, "the check is not asked"));
        }
    }

    @Test
    @DisplayName("GDR-FORMS-5: a workflow whose transition save declares a right is refused without a check; rights elsewhere are not")
    void missingCheckRefusedAtConstruction(@Remote LocalRemote remote) {
        seedMain(remote);
        var onTransitionOnly = TestWorkflow.of("""
                start draft

                state draft
                    link next save [noop] ()
                        mechanism save
                        do doc.perform
                            performed -> draft
                    link next submit [noop] ()
                        right submit
                        do doc.perform
                            performed -> review

                state review terminal done success
                """).units();
        try (var fixture = open(remote, new Recording(Map.of()))) {
            var writer = fixture.writer();
            var kind = AttachmentsTest.kind(null);
            var schema = schema();
            var workflow = AccessCheckTest.rights().units();

            var refused = assertThrows(IllegalArgumentException.class,
                    () -> new Attachments(writer, kind, schema, workflow, null));
            var attached = new Attachments(writer, kind, schema, onTransitionOnly, null).attach(AUTHOR, document(),
                    "offer.pdf", PDF, new ByteArrayInputStream(CONTENT), CONTENT.length, "Attach");

            assertAll(
                    () -> assertEquals("access: the transition save of the state draft declares a right and no access check was passed",
                            refused.getMessage(), "the state is named"),
                    () -> assertTrue(attached.isOk(), "no transition save declares a right: no check is needed"));
        }
    }
}
