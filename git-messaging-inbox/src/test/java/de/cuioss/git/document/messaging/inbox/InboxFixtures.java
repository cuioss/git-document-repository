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
package de.cuioss.git.document.messaging.inbox;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAmount;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;


import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.messaging.Delivery;
import de.cuioss.git.document.messaging.MessageBody;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.SigningKeySource;
import de.cuioss.git.document.store.StoreConfiguration;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreProviders;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TechnicalUser;
import de.cuioss.git.document.store.Trailer;
import de.cuioss.git.document.store.TypedLink.DocumentLink;
import de.cuioss.git.document.store.Ulid;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.test.generator.Generators;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;

/**
 * The fixtures of the tests of {@code git-messaging-inbox}: a writer over a local remote with real signatures, a clock a
 * test sets, a person directory as an EasyMock mock, and generated messages.
 */
final class InboxFixtures {

    /** The authority of every caller. */
    static final String AUTHORITY = "https://idp.example";

    /** A link no send writes. */
    static final String SCRIPT = "javascript:alert(1)";

    /** The start of every subject; the pseudonym is the rest, so a subject written as a pseudonym fails a test. */
    private static final String SUBJECT = "subject-of-";

    /** The instant a test clock starts at. */
    static final Instant START = Instant.parse("2026-12-01T08:00:00Z");

    private InboxFixtures() {
        // static fixtures only
    }

    static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    static String pseudonym() {
        return "p-" + word();
    }

    /** The caller the directory of the fixtures resolves to the pseudonym. */
    static Caller caller(String pseudonym) {
        return Caller.of(AUTHORITY, SUBJECT + pseudonym);
    }

    static Attestation attestation() {
        return value(Attestation.of(new Trailer("Login-Id", word())));
    }

    static <V> V value(StoreResult<V> result) {
        assertTrue(result.isOk(), () -> "accepted: " + result.outcome() + " " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries its value");
    }

    static DocumentLink document() {
        return new DocumentLink("register", "note", Ulid.next());
    }

    static MessageBody body() {
        return new MessageBody(word(), word() + "\n" + word(), document());
    }

    static URI link(MessageBody body) {
        return URI.create("https://app.example/" + Objects.requireNonNull(body.link()).id());
    }

    static Delivery.Internal delivery(String sender, String recipient, MessageBody body) {
        return new Delivery.Internal(caller(sender).expecting(sender), attestation(), sender, recipient, body, link(body));
    }

    /** The content of a message file that is well-formed and holds the link, which no send writes. */
    static byte[] fileNoSendWrites(String link, @Nullable Instant done) {
        return bytes("""
                subject: %s
                text: %s
                sender: %s
                document: %s
                link: "%s"
                received: "%s"
                """.formatted(word(), word(), pseudonym(), document().text(), link, START)
                + (done == null ? "" : "done: \"" + done + "\"\n"));
    }

    /** The one message of a recipient, delivered by a new sender. */
    static InboxMessage delivered(Inbox inbox, String recipient) {
        var body = body();
        var result = inbox.deliver(delivery(pseudonym(), recipient, body));
        assertTrue(result.isDelivered(), () -> "delivered: " + result);
        return value(inbox.find(InboxQuery.of(recipient))).stream().filter(message -> message.body().equals(body))
                .findFirst().orElseThrow();
    }

    /** A message marked done by its recipient now. */
    static InboxMessage done(Inbox inbox, InboxMessage message) {
        return value(inbox.markDone(caller(message.recipient()), attestation(), message.id(), message.blobId()));
    }

    /** A clock a test moves. */
    static final class TestClock extends Clock {

        private final AtomicReference<Instant> now = new AtomicReference<>(START);

        void advance(TemporalAmount amount) {
            now.updateAndGet(instant -> instant.atOffset(ZoneOffset.UTC).plus(amount).toInstant());
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException("the instants of the tests have no zone");
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    /** The holders of roles by membership, as the person directory of a test answers them. */
    static final class Persons {

        private final Map<Membership, List<String>> holders = new ConcurrentHashMap<>();
        private final Set<String> unbound = ConcurrentHashMap.newKeySet();
        private final AtomicBoolean unavailable = new AtomicBoolean();
        private final AtomicBoolean forgotten = new AtomicBoolean();
        private final PersonDirectory directory = mock(PersonDirectory.class);

        Persons() {
            expect(directory.id()).andStubReturn("git");
            expect(directory.pseudonym(anyString(), anyString())).andStubAnswer(() -> {
                String subject = (String) getCurrentArgument(1);
                return subject.startsWith(SUBJECT) && !forgotten.get() ? StoreResult.ok(subject.substring(SUBJECT.length()))
                        : StoreResult.of(StoreOutcome.REFUSED, "no entry");
            });
            expect(directory.find(anyObject(PersonQuery.class))).andStubAnswer(() -> {
                if (unavailable.get()) {
                    return StoreResult.of(StoreOutcome.UNAVAILABLE, "the directory is stale");
                }
                var query = (PersonQuery) getCurrentArgument(0);
                return StoreResult.ok(query.anyMembership().stream()
                        .flatMap(role -> holders.getOrDefault(role, List.of()).stream()
                                .filter(pseudonym -> matches(query.binding(), pseudonym))
                                .map(pseudonym -> member(pseudonym, role)))
                        .toList());
            });
            replay(directory);
        }

        private static PersonEntry.Member member(String pseudonym, Membership role) {
            return new PersonEntry.Member(pseudonym, word(), Set.of(role), List.of(), null, null);
        }

        /** Whether an entry satisfies the binding of a query: every entry is bound unless a test prefilled it. */
        private boolean matches(PersonQuery.Binding binding, String pseudonym) {
            return switch (binding) {
                case ANY -> true;
                case BOUND -> !unbound.contains(pseudonym);
                case UNBOUND -> unbound.contains(pseudonym);
            };
        }

        void hold(Membership role, String... pseudonyms) {
            holders.put(role, List.of(pseudonyms));
        }

        /** Makes the entries of pseudonyms prefilled ones, which no login is bound to. */
        void prefill(String... pseudonyms) {
            unbound.addAll(List.of(pseudonyms));
        }

        /** Binds a prefilled entry to a login. */
        void bind(String pseudonym) {
            unbound.remove(pseudonym);
        }

        /** Resolves no caller while told to. */
        void forget(boolean all) {
            forgotten.set(all);
        }

        void fail() {
            unavailable.set(true);
        }

        PersonDirectory directory() {
            return directory;
        }
    }

    /**
     * A signing key source over a new Ed25519 key that runs an action once before it signs, and refuses while it is told
     * to. It is written by hand because the store checks its signatures.
     */
    static final class Signing implements SigningKeySource {

        private static final String KEY_TYPE = "ssh-ed25519";
        private static final int KEY_LENGTH = 32;

        private final KeyPair keys;
        private final AtomicBoolean refuses = new AtomicBoolean();
        private final AtomicReference<Runnable> before = new AtomicReference<>();
        private final AtomicBoolean refusesNext = new AtomicBoolean();

        Signing() {
            try {
                this.keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }

        void refuse(boolean refused) {
            refuses.set(refused);
        }

        /** Refuses the next signature only. */
        void refuseNext() {
            refusesNext.set(true);
        }

        /** Runs an action once, before the next signature, when the attempt of a save has read its tip. */
        void beforeNext(Runnable action) {
            before.set(action);
        }

        @Override
        public String id() {
            return "file";
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            Runnable action = before.getAndSet(null);
            if (action != null) {
                action.run();
            }
            if (refusesNext.getAndSet(false) || refuses.get()) {
                return StoreResult.of(StoreOutcome.REFUSED, "the test source refuses");
            }
            try {
                var signature = Signature.getInstance("Ed25519");
                signature.initSign(keys.getPrivate());
                signature.update(data);
                return StoreResult.ok(signature.sign());
            } catch (GeneralSecurityException _) {
                return StoreResult.of(StoreOutcome.REFUSED, "the test source cannot sign");
            }
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            byte[] encoded = keys.getPublic().getEncoded();
            // the X.509 SubjectPublicKeyInfo of an Ed25519 key ends with the 32 key bytes (RFC 8410, 4)
            byte[] raw = Arrays.copyOfRange(encoded, encoded.length - KEY_LENGTH, encoded.length);
            var blob = new ByteArrayOutputStream();
            for (byte[] part : List.of(KEY_TYPE.getBytes(US_ASCII), raw)) {
                blob.writeBytes(ByteBuffer.allocate(Integer.BYTES).putInt(part.length).array());
                blob.writeBytes(part);
            }
            return StoreResult.ok(KEY_TYPE + " " + Base64.getEncoder().encodeToString(blob.toByteArray()) + " test");
        }
    }

    /** One instance of an application: its writer, its inbox and what a test scripts. */
    record Instance(StoreWriter writer, Inbox inbox, Signing signing, Persons persons, TestClock clock)
            implements AutoCloseable {

        @Override
        public void close() {
            inbox.close();
            writer.close();
        }
    }

    /** Opens an instance over the remote, with a clone of its own. */
    static Instance open(LocalRemote remote, Path temp) {
        return open(remote, temp, new TestClock(), Map.of());
    }

    static Instance open(LocalRemote remote, Path temp, TestClock clock, Map<String, ?> configuration) {
        return open(remote, temp, clock, configuration, null);
    }

    /**
     * Opens an instance that restricts the key of another one to paths outside every inbox, so the store holds each
     * inbox that instance wrote to before its commits (GDR-STORE-26).
     */
    static Instance openHolding(LocalRemote remote, Path temp, Signing restricted) throws IOException {
        var signers = temp.resolve(word() + ".allowed");
        Files.writeString(signers, word() + "@example.org paths=\"" + word() + "/\" "
                + value(restricted.publicKey("")) + "\n");
        return open(remote, temp, new TestClock(), Map.of(), signers);
    }

    private static Instance open(LocalRemote remote, Path temp, TestClock clock, Map<String, ?> configuration,
            @Nullable Path allowedSigners) {
        var signing = new Signing();
        var persons = new Persons();
        var writer = writer(remote, temp, signing, persons, clock, allowedSigners);
        return new Instance(writer, value(Inbox.open(writer, configuration, clock)), signing, persons, clock);
    }

    static StoreWriter writer(LocalRemote remote, Path temp, Signing signing, Persons persons, Clock clock) {
        return writer(remote, temp, signing, persons, clock, null);
    }

    private static StoreWriter writer(LocalRemote remote, Path temp, Signing signing, Persons persons, Clock clock,
            @Nullable Path allowedSigners) {
        return writerAt(remote, temp.resolve(word() + ".git"), signing, persons, clock, allowedSigners);
    }

    /**
     * Opens an instance over the remote with its clone at the given directory: a second call with the same directory
     * opens that clone again.
     */
    static Instance openAt(LocalRemote remote, Path gitDir, Signing signing, Persons persons, TestClock clock) {
        var writer = writerAt(remote, gitDir, signing, persons, clock, null);
        return new Instance(writer, value(Inbox.open(writer, Map.of(), clock)), signing, persons, clock);
    }

    private static StoreWriter writerAt(LocalRemote remote, Path gitDir, Signing signing, Persons persons, Clock clock,
            @Nullable Path allowedSigners) {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("save", Map.of("max-attempts", 5));
        tree.put("drafts", Map.of("expiry", "P30D"));
        tree.put("fetch", Map.of("interval", "PT10M"));
        tree.put("signing", allowedSigners == null ? Map.of("key", "test-key")
                : Map.of("key", "test-key", "allowed-signers", allowedSigners.toString()));
        return value(StoreWriter.open(new StoreRepository("persons", remote.uri().toString(), word(), null),
                gitDir,
                new TechnicalUser(word(), null, new UsernamePasswordCredentialsProvider(word(), word())),
                value(StoreConfiguration.from(tree, RemotePolicy.localOnly())), List.of(),
                new StoreProviders(signing, persons.directory(), null),
                new JGitRepositoryOperations(RemotePolicy.localOnly()), clock));
    }

    /** The branch of a recipient. */
    static String branch(String recipient) {
        return "refs/heads/inbox/" + recipient;
    }

    /** The path of the file of a message. */
    static String path(InboxMessage message) {
        return "inbox/" + message.recipient() + "/" + message.id() + ".yaml";
    }

    /** Commits files, and nothing else, onto a reference; the committer time is the given instant. */
    static ObjectId commit(Repository repository, String ref, Map<String, byte[]> files, Instant at,
            ObjectId... parents) throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache index = DirCache.newInCore();
            DirCacheBuilder builder = index.builder();
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                var entry = new DirCacheEntry(file.getKey());
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, file.getValue()));
                builder.add(entry);
            }
            builder.finish();
            var ident = new PersonIdent(word(), "", at, ZoneOffset.UTC);
            var commit = new CommitBuilder();
            commit.setTreeId(index.writeTree(inserter));
            commit.setParentIds(parents);
            commit.setAuthor(ident);
            commit.setCommitter(ident);
            commit.setMessage(word());
            var id = inserter.insert(commit);
            inserter.flush();
            RefUpdate update = repository.updateRef(ref);
            update.setNewObjectId(id);
            update.setForceUpdate(true);
            var result = update.update();
            assertTrue(result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED
                    || result == RefUpdate.Result.FAST_FORWARD, () -> "the fixture reference is written: " + result);
            return id;
        }
    }

    static byte[] bytes(String text) {
        return text.getBytes(UTF_8);
    }

    /** The commit a revision names, with its body. */
    static RevCommit parse(Repository repository, String revision) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit commit = walk.parseCommit(repository.resolve(revision));
            walk.parseBody(commit);
            return commit;
        }
    }

    /** The blob ids of a commit by path. */
    static Map<String, String> files(Repository repository, String revision) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(parse(repository, revision).getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(), walk.getObjectId(0).name());
            }
        }
        return files;
    }

    /** The names of the references below a prefix. */
    static List<String> references(Repository repository, String prefix) throws IOException {
        return repository.getRefDatabase().getRefsByPrefix(prefix).stream().map(Ref::getName).sorted().toList();
    }
}
