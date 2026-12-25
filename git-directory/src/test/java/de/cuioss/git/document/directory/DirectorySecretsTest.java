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
package de.cuioss.git.document.directory;

import static de.cuioss.git.document.directory.DirectoryFixtures.attestation;
import static de.cuioss.git.document.directory.DirectoryFixtures.commitOnMain;
import static de.cuioss.git.document.directory.DirectoryFixtures.directory;
import static de.cuioss.git.document.directory.DirectoryFixtures.holdersOf;
import static de.cuioss.git.document.directory.DirectoryFixtures.open;
import static de.cuioss.git.document.directory.DirectoryFixtures.openPersons;
import static de.cuioss.git.document.directory.DirectoryFixtures.tree;
import static de.cuioss.git.document.directory.DirectoryFixtures.unboundHolding;
import static de.cuioss.git.document.directory.DirectoryFixtures.value;
import static de.cuioss.git.document.directory.DirectoryFixtures.word;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.LogRecord;


import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.testing.DistinctTextGenerator;
import de.cuioss.git.document.testing.GitGenerators;
import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GDR-NFR-3 for {@code git-directory}: no subject, name, e-mail address or other contact value, initials or image
 * content placed into person entries, {@code erasures.yaml}, the configuration or the arguments of a call appears in a
 * result detail, an exception message, a log message captured at every level or the rendering of a returned value,
 * across the success and the refusal paths of {@link GitPersonDirectory}, {@link Catalogs} and
 * {@link DirectoryConfiguration}.
 * <p>
 * Every secret comes from one {@link DistinctTextGenerator}, so every secret carries its marker, and no text the code
 * produces may carry the marker.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.TRACE)
@DisplayName("Directory secrets: GDR-NFR-3")
class DirectorySecretsTest {

    private static final String TEAM = "catalogs/team/payments";
    private static final String ROLE = "catalogs/role/security-champion";

    @TempDir
    Path temp;

    private final TypedGenerator<String> secrets = GitGenerators.distinctTexts();

    /** Every text the code produced: details, renderings, and the captured log records. */
    private final List<String> produced = new ArrayList<>();

    /** The result details among {@link #produced}, without the renderings. */
    private final List<String> details = new ArrayList<>();

    private void detail(@Nullable String detail) {
        produced.add(String.valueOf(detail));
        details.add(String.valueOf(detail));
    }

    private void rendering(@Nullable Object value) {
        produced.add(String.valueOf(value));
    }

    private static List<String> logTexts() {
        List<String> texts = new ArrayList<>();
        for (LogRecord logRecord : List.copyOf(TestLoggerFactory.getTestHandler().getRecords())) {
            texts.add(String.valueOf(logRecord.getMessage()));
            if (logRecord.getParameters() != null) {
                for (Object parameter : logRecord.getParameters()) {
                    texts.add(String.valueOf(parameter));
                }
            }
            for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
                texts.add(String.valueOf(thrown.getMessage()));
            }
        }
        return texts;
    }

    private void assertNoSecret() {
        List<String> texts = new ArrayList<>(produced);
        texts.addAll(logTexts());
        assertFalse(texts.isEmpty(), "the code produced texts to check");
        for (String text : texts) {
            assertFalse(text.contains(DistinctTextGenerator.MARKER), () -> "a secret in: " + text);
        }
    }

    private String entry(@Nullable String subjectHash, String name, String email) {
        String bound = subjectHash == null ? "" : "subject-hash: " + subjectHash + "\nconfirmed: 2026-11-18\n";
        return bound + "name: " + name + "\nemail: " + email + "\nmemberships:\n  - team: " + TEAM + "\n    role: "
                + ROLE + "\ncontacts:\n  - type: email\n    value: " + email + "\n    preferred: true\n"
                + "  - type: phone\n    value: " + secrets.next() + "\nsince: 2026-11-17\n";
    }

    private String email() {
        return secrets.next() + "@example.org";
    }

    /** Contacts of the types of {@link DirectoryFixtures#COMMUNICATION_TYPES} whose e-mail values are secrets. */
    private List<PersonEntry.Contact> contacts() {
        return List.of(new PersonEntry.Contact("email", email(), true), new PersonEntry.Contact("email", email(),
                false));
    }

    @Test
    @DisplayName("GDR-NFR-3: the person directory git names no subject, name or e-mail address")
    void shouldNotDiscloseSecretsOfThePersonDirectory(@Remote LocalRemote remote) throws Exception {
        var pseudonyms = new Pseudonyms();
        String authority = secrets.next();
        String subject = secrets.next();
        String hash = value(SubjectHash.of(authority, subject));
        String bound = "p-00000000000000000000000001";
        String duplicate = "p-00000000000000000000000002";
        String unbound = pseudonyms.next();
        String malformed = pseudonyms.next();
        String malformedContacts = pseudonyms.next();
        Map<String, String> files = new TreeMap<>();
        files.put(PersonIndex.PERSONS + malformedContacts + ".yaml", "name: " + secrets.next()
                + "\nmemberships: []\ncontacts:\n  - type: email\n    value: " + email() + "\n    preferred: "
                + secrets.next() + "\nsince: 2026-11-17\n");
        files.put(PersonIndex.PERSONS + bound + ".yaml", entry(hash, secrets.next(), email()));
        files.put(PersonIndex.PERSONS + duplicate + ".yaml", entry(hash, secrets.next(), email()));
        files.put(PersonIndex.PERSONS + unbound + ".yaml", entry(null, secrets.next(), email()));
        files.put(PersonIndex.PERSONS + malformed + ".yaml", "name: " + secrets.next() + "\nemail: " + email()
                + "\nsince: " + secrets.next() + "\n");
        files.put(PersonIndex.ERASURES, "- pseudonym: " + pseudonyms.next() + "\n  date: " + secrets.next()
                + "\n  memberships: []\n");
        commitOnMain(remote.repository(), files);
        var alias = word();
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));

        try (var opened = open(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     List.of(persons))) {
            var attach = persons.attach(opened.writer(), opened.repository(), DirectoryFixtures.catalogs(opened));
            assertTrue(attach.isOk(), () -> "attached: " + attach.detail());

            var pseudonym = persons.pseudonym(authority, subject);
            assertEquals(bound, pseudonym.value(), "the bound pair resolves");
            detail(pseudonym.detail());
            rendering(pseudonym);
            var unknown = persons.pseudonym(secrets.next(), secrets.next());
            assertEquals(StoreOutcome.REFUSED, unknown.outcome(), "a pair without an entry and without a login");
            detail(unknown.detail());
            rendering(unknown);
            var lineFeed = persons.pseudonym(secrets.next() + "\n" + secrets.next(), secrets.next());
            assertEquals(StoreOutcome.MALFORMED, lineFeed.outcome(), "an authority with a line feed");
            detail(lineFeed.detail());
            assertEquals(2, value(persons.entry(bound)) instanceof PersonEntry.Member member
                    ? member.contacts().size() : 0, "the contacts of the bound entry are read");
            for (String each : List.of(bound, duplicate, unbound, malformed, malformedContacts, pseudonyms.next(),
                    secrets.next())) {
                var entry = persons.entry(each);
                detail(entry.detail());
                rendering(entry.value());
                rendering(entry);
            }
            var holders = holdersOf(persons, TEAM, ROLE);
            rendering(holders);
            var memberships = Set.of(new Membership(TEAM, ROLE));
            detail(unboundHolding(persons, memberships).detail());
            rendering(persons);
        }

        assertNoSecret();
    }

    @Test
    @DisplayName("GDR-NFR-3: the write paths login, create, bind, saveUnbound, save, confirm, saveContacts and erase name no subject, name, contact value or subject hash")
    void shouldNotDiscloseSecretsOfTheWritePaths(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word(), CatalogSnapshot.COMMUNICATION_TYPES,
                DirectoryFixtures.COMMUNICATION_TYPES));
        var alias = word();
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));
        var memberships = Set.of(new Membership(TEAM, ROLE));
        String authority = secrets.next();
        String subject = secrets.next();
        String bindingAuthority = secrets.next();
        String bindingSubject = secrets.next();
        List<String> subjectHashes = List.of(value(SubjectHash.of(authority, subject)),
                value(SubjectHash.of(bindingAuthority, bindingSubject)));
        var administrator = Caller.of(secrets.next(), secrets.next());

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons)) {
            value(persons.attach(opened.writer(), opened.repository(), DirectoryFixtures.attachedCatalogs(opened)));

            var required = persons.login(authority, subject);
            assertEquals(DirectoryOutcome.ENTRY_REQUIRED, required.outcome(), "no entry yet");
            detail(required.detail());
            var created = persons.create(authority, subject, secrets.next(), memberships, contacts(), attestation());
            String bound = value(created);
            detail(created.detail());
            rendering(created);
            var login = persons.login(authority, subject);
            assertEquals(bound, value(login), "the created entry logs in");
            detail(login.detail());
            rendering(login);

            var administratorLogin = persons.login(administrator.authority(), administrator.subject());
            assertEquals(DirectoryOutcome.ENTRY_REQUIRED, administratorLogin.outcome(),
                    "the administrator's first login holds its pseudonym");
            detail(administratorLogin.detail());
            // a pair without an entry authors no write, so the administrator completes its first login
            var administratorCreated = persons.create(administrator.authority(), administrator.subject(),
                    secrets.next(), memberships, contacts(), attestation());
            value(administratorCreated);
            detail(administratorCreated.detail());
            rendering(administratorCreated);
            var prefilled = persons.saveUnbound(administrator, attestation(), secrets.next(), memberships, contacts());
            String unbound = value(prefilled);
            detail(prefilled.detail());
            rendering(prefilled);
            rendering(persons.entry(unbound));
            var saved = persons.save(administrator, attestation(),
                    new PersonEntry.Member(unbound, secrets.next(), memberships, contacts(), null, null));
            value(saved);
            detail(saved.detail());
            var binding = persons.bind(unbound, bindingAuthority, bindingSubject, secrets.next(), memberships,
                    contacts(), attestation());
            assertEquals(unbound, value(binding), "the prefilled entry is bound");
            detail(binding.detail());
            rendering(binding);
            var confirmed = persons.confirm(bound, Caller.of(authority, subject), attestation(), contacts());
            value(confirmed);
            detail(confirmed.detail());
            rendering(confirmed);
            var changed = persons.saveContacts(Caller.of(authority, subject), attestation(), bound, contacts());
            value(changed);
            detail(changed.detail());
            rendering(changed);
            rendering(persons.entry(bound));
            var erased = persons.erase(unbound, administrator, attestation());
            value(erased);
            detail(erased.detail());
            rendering(erased);

            detail(persons.create(secrets.next(), secrets.next(), secrets.next() + "\uD800", memberships,
                    List.of(), attestation()).detail());
            detail(persons.bind(bound, secrets.next(), secrets.next(), secrets.next(), memberships, List.of(),
                    attestation()).detail());
            var invalid = List.of(new PersonEntry.Contact("email", secrets.next(), false));
            var refusedContacts = persons.saveContacts(Caller.of(authority, subject), attestation(), bound, invalid);
            assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refusedContacts.outcome(),
                    "a contact that does not match its type");
            detail(refusedContacts.detail());
            detail(persons.confirm(bound, Caller.of(authority, subject), attestation(), invalid).detail());
            detail(persons.saveContacts(Caller.of(authority, subject), attestation(), bound,
                    List.of(new PersonEntry.Contact(secrets.next(), email(), false))).detail());
            detail(persons.save(administrator, attestation(),
                    new PersonEntry.Member(bound, secrets.next(), memberships, List.of(), null, null)).detail());
            detail(persons.confirm(unbound, administrator, attestation()).detail());
            detail(persons.erase(unbound, administrator, attestation()).detail());
            rendering(persons);
        }

        List<String> commitMessages = commitMessages(remote.repository());
        produced.addAll(commitMessages);
        List<String> identities = commitIdentities(remote.repository());
        produced.addAll(identities);
        assertNoSecret();
        List<String> texts = new ArrayList<>(produced);
        texts.addAll(logTexts());
        for (String subjectHash : subjectHashes) {
            for (String text : texts) {
                assertFalse(text.contains(subjectHash), () -> "a subject hash in: " + text);
            }
        }
        assertTrue(commitMessages.size() > 5, () -> "every write committed: " + commitMessages.size());
        assertTrue(identities.stream().anyMatch(text -> text.startsWith("trailer ")),
                "the trailers of the write commits are checked");
    }

    @Test
    // the chosen initials hold only letters Crockford's base32 leaves out of a pseudonym, I, L, O and U, so no
    // pseudonym in a text can hold them by chance; the image data and the content of a refused image carry the marker
    @DisplayName("GDR-NFR-3: the write paths saveInitials, saveImage and removeImage name no name, initials or image content")
    void shouldNotDiscloseSecretsOfTheInitialsAndImageWrites(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of("README.md", word()));
        var alias = word();
        var persons = value(GitPersonDirectory.from(tree(directory(alias), GitPersonDirectory.PROVIDER_ID)));
        var memberships = Set.of(new Membership(TEAM, ROLE));
        String chosenInitials = "IULO";
        var pair = Caller.of(secrets.next(), secrets.next());
        byte[] imageData = (secrets.next() + secrets.next()).getBytes(US_ASCII);
        byte[] image = ProfileImages.Sample.PNG.build(ProfileImages.dimension(), ProfileImages.dimension(), imageData,
                true);
        byte[] refusedImage = ("<svg xmlns=\"http://www.w3.org/2000/svg\"><title>" + secrets.next()
                + "</title></svg>").getBytes(US_ASCII);

        try (var opened = openPersons(remote, alias, tree(directory(alias), GitPersonDirectory.PROVIDER_ID), temp,
                     persons)) {
            value(persons.attach(opened.writer(), opened.repository(), DirectoryFixtures.catalogs(opened)));
            assertEquals(DirectoryOutcome.ENTRY_REQUIRED, persons.login(pair.authority(), pair.subject()).outcome(),
                    "no entry yet");
            String bound = value(persons.create(pair.authority(), pair.subject(), secrets.next(), memberships,
                    List.of(), attestation()));

            var initials = persons.saveInitials(pair, attestation(), bound, chosenInitials);
            value(initials);
            detail(initials.detail());
            rendering(initials);
            var malformedInitials = persons.saveInitials(pair, attestation(), bound, secrets.next());
            assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), malformedInitials.outcome(),
                    "initials that are no letters A-Z");
            detail(malformedInitials.detail());
            var saved = persons.saveImage(pair, attestation(), bound, new ByteArrayInputStream(image), image.length);
            value(saved);
            detail(saved.detail());
            rendering(saved);
            var refused = persons.saveImage(pair, attestation(), bound, new ByteArrayInputStream(refusedImage),
                    refusedImage.length);
            assertEquals(new DirectoryResult.PassedOn(StoreOutcome.MALFORMED), refused.outcome(), "an SVG");
            detail(refused.detail());
            rendering(refused);
            rendering(persons.entry(bound));
            var removed = persons.removeImage(pair, attestation(), bound);
            value(removed);
            detail(removed.detail());
            rendering(removed);
            rendering(persons);
        }

        List<String> commitMessages = commitMessages(remote.repository());
        List<String> identities = commitIdentities(remote.repository());
        produced.addAll(commitMessages);
        produced.addAll(identities);
        assertNoSecret();
        // a rendering of an entry shows its initials by design (PersonEntry.Member), so the initials are checked
        // against the details, the log and the commits only
        List<String> texts = new ArrayList<>(details);
        texts.addAll(commitMessages);
        texts.addAll(identities);
        texts.addAll(logTexts());
        for (String text : texts) {
            assertFalse(text.contains(chosenInitials), () -> "the initials in: " + text);
        }
        assertTrue(commitMessages.size() > 3, () -> "every write committed: " + commitMessages.size());
    }

    /**
     * The author and committer of every commit reachable from {@code main} of a repository, name and e-mail address,
     * and every trailer of its message, key and value; none may carry a name, an authority, a subject or a subject hash.
     */
    private static List<String> commitIdentities(Repository repository) throws IOException {
        List<String> identities = new ArrayList<>();
        try (var walk = new RevWalk(repository)) {
            walk.markStart(walk.parseCommit(repository.exactRef(MainTip.MAIN).getObjectId()));
            for (RevCommit commit : walk) {
                identities.add("author " + commit.getAuthorIdent().getName() + " "
                        + commit.getAuthorIdent().getEmailAddress());
                identities.add("committer " + commit.getCommitterIdent().getName() + " "
                        + commit.getCommitterIdent().getEmailAddress());
                commit.getFooterLines().forEach(footer -> identities.add("trailer " + footer.getKey() + ": "
                        + footer.getValue()));
            }
        }
        return identities;
    }

    /** The full messages of every commit reachable from {@code main} of a repository. */
    private static List<String> commitMessages(Repository repository) throws IOException {
        List<String> messages = new ArrayList<>();
        try (var walk = new RevWalk(repository)) {
            walk.markStart(walk.parseCommit(repository.exactRef(MainTip.MAIN).getObjectId()));
            for (RevCommit commit : walk) {
                messages.add(commit.getFullMessage());
            }
        }
        return messages;
    }

    @Test
    @DisplayName("GDR-NFR-3: the catalogs and the configuration name no configured value and no looked-up id")
    void shouldNotDiscloseSecretsOfCatalogsAndConfiguration(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.ROLES, "entries:\n- id: auditor\n  name: Auditor\n  "
                + secrets.next() + ": " + secrets.next() + "\n", CatalogSnapshot.TEAMS,
                "entries:\n- id: payments\n  name: Payments\n", CatalogSnapshot.COMMUNICATION_TYPES,
                "entries:\n- id: email\n  name: E-mail\n  pattern: '(" + secrets.next() + "'\n"));
        var alias = word();
        Map<String, Object> refusedSection = directory(alias);
        refusedSection.put("catalogs", List.of(Map.of("name", "system", "file", "/" + secrets.next(), "schema",
                "schemas/system.json")));
        Map<String, Object> badAlias = directory(secrets.next() + "/" + secrets.next());
        detail(DirectoryConfiguration.from(tree(refusedSection, GitPersonDirectory.PROVIDER_ID)).detail());
        detail(DirectoryConfiguration.from(tree(badAlias, GitPersonDirectory.PROVIDER_ID)).detail());
        detail(Catalogs.from(tree(refusedSection, GitPersonDirectory.PROVIDER_ID)).detail());
        detail(GitPersonDirectory.from(tree(badAlias, GitPersonDirectory.PROVIDER_ID)).detail());
        var catalogs = value(Catalogs.from(tree(directory(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID)));

        try (var opened = open(remote, alias, tree(directory(alias), DirectoryFixtures.EMPTY_DIRECTORY_ID), temp)) {
            value(catalogs.attach(opened.writer(), opened.repository()));

            var unreadable = catalogs.resolve("role", secrets.next());
            assertEquals(StoreOutcome.MALFORMED, unreadable.outcome(), "the role catalog with an unknown key");
            detail(unreadable.detail());
            var unknown = catalogs.entry("catalogs/team/" + secrets.next());
            detail(unknown.detail());
            detail(catalogs.entry("catalogs/" + secrets.next() + "/" + secrets.next() + "/" + secrets.next()).detail());
            detail(catalogs.entry(secrets.next()).detail());
            var types = catalogs.resolve(DirectoryConfiguration.COMMUNICATION_TYPE, "email");
            assertEquals(StoreOutcome.MALFORMED, types.outcome(), "a pattern that does not compile");
            detail(types.detail());
            rendering(catalogs);
        }

        assertNoSecret();
    }

    @Test
    @DisplayName("GDR-NFR-3: the check of contacts names no contact value in a refusal")
    void shouldNotDiscloseContactValues(@Remote LocalRemote remote) throws Exception {
        commitOnMain(remote.repository(), Map.of(CatalogSnapshot.COMMUNICATION_TYPES,
                """
                        entries:
                        - id: email
                          name: E-mail
                          pattern: '[^@ ]+@[^@ ]+'
                        - id: fax
                          name: Fax
                          pattern: '.+'
                          retired: true
                        """));
        var alias = word();
        var configuration = value(DirectoryConfiguration.from(tree(directory(alias),
                DirectoryFixtures.EMPTY_DIRECTORY_ID)));
        var snapshot = CatalogSnapshot.read(value(MainTip.read(remote.repository(),
                CatalogSnapshot.scope(configuration))), configuration, alias, null);
        List<List<PersonEntry.Contact>> refused = List.of(
                List.of(new PersonEntry.Contact(word(), email(), false)),
                List.of(new PersonEntry.Contact("fax", secrets.next(), false)),
                List.of(new PersonEntry.Contact("email", secrets.next() + " " + email(), false)),
                List.of(new PersonEntry.Contact("email", email() + "\n", false)),
                List.of(new PersonEntry.Contact("email", "a".repeat(Contacts.MAX_VALUE_LENGTH) + email(), false)),
                List.of(new PersonEntry.Contact("email", email(), true), new PersonEntry.Contact("email", email(),
                        true)));

        for (List<PersonEntry.Contact> contacts : refused) {
            var result = Contacts.check(contacts, List.of(), snapshot);
            assertEquals(StoreOutcome.MALFORMED, result.outcome(), () -> "refused: " + result.detail());
            detail(result.detail());
            rendering(result);
            rendering(contacts);
        }

        assertNoSecret();
    }
}
