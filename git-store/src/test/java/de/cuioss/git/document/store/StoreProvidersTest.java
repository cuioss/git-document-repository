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

import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Objects;
import java.util.ServiceConfigurationError;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.LogRecord;


import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.store.StoreConfiguration.Anchor;
import de.cuioss.git.document.store.StoreConfiguration.Binaries;
import de.cuioss.git.document.store.StoreConfiguration.Commit;
import de.cuioss.git.document.store.StoreConfiguration.Directory;
import de.cuioss.git.document.store.StoreConfiguration.Drafts;
import de.cuioss.git.document.store.StoreConfiguration.Fetch;
import de.cuioss.git.document.store.StoreConfiguration.Save;
import de.cuioss.git.document.store.StoreConfiguration.Signing;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The selection of the providers of the three service interfaces (GDR-STORE-12, GDR-STORE-15, GDR-STORE-18,
 * GDR-STORE-19): exactly one signing key source and one person directory, at most one anchor provider, the built-in
 * provider {@code signed} with its anchor key and the refusal of an anchor key equal to the commit-signing key, a missing
 * or duplicate configured id
 * refused as {@link StoreOutcome#MALFORMED} naming the service interface and the configuration key and logged as
 * {@code GIT_STORE-100}, a success logged as {@code GIT_STORE-1}, {@link StoreProviders#load(StoreConfiguration)}
 * finding the test providers registered under {@code META-INF/services} and, beside them, the shipped signing key
 * source {@code file} through the class-path provider-configuration file of {@code git-store}, and GDR-NFR-3: neither
 * a configured id nor the message of a failing provider reaches a detail or a log record; a provider class that fails
 * to link is refused like one that cannot be loaded. A candidate whose id is
 * {@code null} ends the selection as {@link StoreOutcome#MALFORMED} naming the interface (GDR-GEN-3), one whose
 * {@code id()} throws propagates that exception unchanged, and
 * {@link StoreProviders#load(StoreConfiguration)} instantiates the anchor providers only for an {@code anchor.provider}
 * other than {@code signed} (GDR-STORE-15).
 * <p>
 * The provider ids are generated; the ids of the registered test providers are fixed by their registration.
 */
@EnableGeneratorController
@EnableTestLogger(rootLevel = TestLogLevel.DEBUG)
@DisplayName("StoreProviders (provider selection of git-store)")
class StoreProvidersTest {

    private static final TypedGenerator<String> IDS =
            Generators.uniqueValues(Generators.strings("abcdefghijklmnopqrstuvwxyz-", 4, 16));

    private static final RepositoryRegistry EMPTY_REGISTRY = Objects.requireNonNull(
            RepositoryRegistry.of(List.of(), RemotePolicy.httpsOrigin(URI.create("https://git.example"))).value());

    private static String id() {
        return IDS.next();
    }

    /** A configuration naming the given provider ids. */
    private static StoreConfiguration configuration(String signing, String persons, @Nullable String anchor) {
        return new StoreConfiguration(EMPTY_REGISTRY, new Save(1), new Drafts(Period.ofDays(1)),
                new Fetch(Duration.ofMinutes(1)), new Signing(signing, null, null),
                new Anchor(anchor, true, Anchor.DEFAULT_CHECKPOINT_INTERVAL, Anchor.DEFAULT_RETRY_INTERVAL,
                        new Anchor.Signed(null, null, null, Anchor.Signed.DEFAULT_MAX_CLOCK_SKEW)),
                new Directory(persons), new Commit(Commit.DEFAULT_EMAIL, List.of()),
                new Binaries(Binaries.DEFAULT_MAX_SIZE));
    }

    private static StoreProviders providers(StoreResult<StoreProviders> result) {
        assertTrue(result.isOk(), () -> "the providers are selected: " + result.detail());
        return Objects.requireNonNull(result.value(), "a success carries the providers");
    }

    /** Asserts a {@link StoreOutcome#MALFORMED} refusal with exactly the detail, logged once as GIT_STORE-100. */
    private static void assertRefused(String detail, StoreResult<StoreProviders> result) {
        assertEquals(StoreResult.of(StoreOutcome.MALFORMED, detail), result, "the start is refused");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                GitStoreLogMessages.WARN.START_REFUSED.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, detail);
        assertNotLogged(Level.INFO, GitStoreLogMessages.INFO.PROVIDERS_SELECTED.resolveIdentifierString());
    }

    /**
     * Asserts that no log record of this test at the level carries the text. The level matters because the identifier
     * {@code GIT_STORE-1} is a prefix of {@code GIT_STORE-100}.
     */
    private static void assertNotLogged(Level level, String text) {
        var records = TestLoggerFactory.getTestHandler().getRecords();
        assertTrue(records.stream()
                        .filter(logRecord -> level.equals(logRecord.getLevel()))
                        .noneMatch(logRecord -> String.valueOf(logRecord.getMessage()).contains(text)),
                () -> "no log record at " + level + " carries " + text);
    }

    /**
     * Asserts that a DEBUG record carries the prefix followed by one of the accepted class names. The prefix alone, or
     * followed by any other class name, is not enough; the failure message lists the DEBUG records that carry the
     * prefix.
     */
    private static void assertDebugLoggedWithOneOf(String prefix, List<String> acceptedClassNames) {
        var records = TestLoggerFactory.getTestHandler().getRecords().stream()
                .filter(logRecord -> Level.FINE.equals(logRecord.getLevel()))
                .map(logRecord -> String.valueOf(logRecord.getMessage()))
                .filter(message -> message.contains(prefix))
                .toList();
        assertTrue(records.stream().anyMatch(message -> acceptedClassNames.stream()
                        .anyMatch(className -> message.contains(prefix + className))),
                () -> "a DEBUG record carries " + prefix + " followed by one of " + acceptedClassNames
                        + ", the records carrying the prefix are " + records);
    }

    @Nested
    @DisplayName("Selection over explicit candidates")
    class Select {

        @Test
        @DisplayName("the configured providers are selected and GIT_STORE-1 names their ids")
        void selectsConfiguredProviders() {
            var signingId = id();
            var personsId = id();
            var anchorId = id();
            var signing = new TestSigningKeySource(signingId);
            var persons = new TestPersonDirectory(personsId);
            var anchor = new TestAnchorProvider(anchorId);

            var providers = providers(StoreProviders.select(configuration(signingId, personsId, anchorId),
                    List.of(new TestSigningKeySource(id()), signing), List.of(anchor, new TestAnchorProvider(id())),
                    List.of(persons)));

            assertAll(
                    () -> assertSame(signing, providers.signing(), "the configured signing key source"),
                    () -> assertSame(persons, providers.persons(), "the configured person directory"),
                    () -> assertSame(anchor, providers.anchor(), "the configured anchor provider"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    GitStoreLogMessages.INFO.PROVIDERS_SELECTED.resolveIdentifierString());
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                    "signing key source " + signingId + ", person directory " + personsId + ", anchor provider "
                            + anchorId);
            assertNotLogged(Level.WARNING, GitStoreLogMessages.WARN.START_REFUSED.resolveIdentifierString());
        }

        @Test
        @DisplayName("no anchor provider is selected when anchor.provider is absent")
        void noAnchorProviderWithoutConfiguration() {
            var signingId = id();
            var personsId = id();

            var providers = providers(StoreProviders.select(configuration(signingId, personsId, null),
                    List.of(new TestSigningKeySource(signingId)), List.of(new TestAnchorProvider(id())),
                    List.of(new TestPersonDirectory(personsId))));

            assertNull(providers.anchor(), "nothing is anchored without anchor.provider");
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, "anchor provider none");
        }

        @Test
        @DisplayName("two providers with an id nobody configured do not stop the start")
        void duplicateOfUnconfiguredIdIsIgnored() {
            var signingId = id();
            var personsId = id();
            var unconfigured = id();

            var result = StoreProviders.select(configuration(signingId, personsId, null),
                    List.of(new TestSigningKeySource(signingId), new TestSigningKeySource(unconfigured),
                            new TestSigningKeySource(unconfigured)),
                    List.of(new TestAnchorProvider(unconfigured), new TestAnchorProvider(unconfigured)),
                    List.of(new TestPersonDirectory(unconfigured), new TestPersonDirectory(personsId),
                            new TestPersonDirectory(unconfigured)));

            assertTrue(result.isOk(), () -> "the start goes on: " + result.detail());
        }

        @Test
        @DisplayName("a missing signing key source is MALFORMED naming the key")
        void missingSigningKeySource() {
            var signingId = id();
            var personsId = id();

            var result = StoreProviders.select(configuration(signingId, personsId, null),
                    List.of(new TestSigningKeySource(id())), List.of(), List.of(new TestPersonDirectory(personsId)));

            assertRefused("SigningKeySource: no provider with the id of signing.key-source", result);
        }

        @Test
        @DisplayName("two signing key sources with the configured id are MALFORMED naming the key")
        void duplicateSigningKeySource() {
            var signingId = id();
            var personsId = id();

            var result = StoreProviders.select(configuration(signingId, personsId, null),
                    List.of(new TestSigningKeySource(signingId), new TestSigningKeySource(signingId)), List.of(),
                    List.of(new TestPersonDirectory(personsId)));

            assertRefused("SigningKeySource: more than one provider with the id of signing.key-source", result);
        }

        @Test
        @DisplayName("a missing person directory is MALFORMED naming the key")
        void missingPersonDirectory() {
            var signingId = id();
            var personsId = id();

            var result = StoreProviders.select(configuration(signingId, personsId, null),
                    List.of(new TestSigningKeySource(signingId)), List.of(), List.of());

            assertRefused("PersonDirectory: no provider with the id of directory.persons.provider", result);
        }

        @Test
        @DisplayName("two person directories with the configured id are MALFORMED naming the key")
        void duplicatePersonDirectory() {
            var signingId = id();
            var personsId = id();

            var result = StoreProviders.select(configuration(signingId, personsId, null),
                    List.of(new TestSigningKeySource(signingId)), List.of(),
                    List.of(new TestPersonDirectory(personsId), new TestPersonDirectory(personsId)));

            assertRefused("PersonDirectory: more than one provider with the id of directory.persons.provider", result);
        }

        @Test
        @DisplayName("a missing configured anchor provider is MALFORMED naming the key")
        void missingAnchorProvider() {
            var signingId = id();
            var personsId = id();
            var anchorId = id();

            var result = StoreProviders.select(configuration(signingId, personsId, anchorId),
                    List.of(new TestSigningKeySource(signingId)), List.of(new TestAnchorProvider(id())),
                    List.of(new TestPersonDirectory(personsId)));

            assertRefused("AnchorProvider: no provider with the id of anchor.provider", result);
        }

        @Test
        @DisplayName("two anchor providers with the configured id are MALFORMED naming the key")
        void duplicateAnchorProvider() {
            var signingId = id();
            var personsId = id();
            var anchorId = id();

            var result = StoreProviders.select(configuration(signingId, personsId, anchorId),
                    List.of(new TestSigningKeySource(signingId)),
                    List.of(new TestAnchorProvider(anchorId), new TestAnchorProvider(anchorId)),
                    List.of(new TestPersonDirectory(personsId)));

            assertRefused("AnchorProvider: more than one provider with the id of anchor.provider", result);
        }

        @Test
        @DisplayName("GDR-NFR-3: a signing key source whose id() throws propagates, its message not logged")
        void throwingSigningKeySourceId() {
            var secret = secret();
            var signingId = id();
            var personsId = id();
            var thrown = new IllegalStateException("password=" + secret);
            var failing = throwingIdSigningKeySource(thrown);
            var configuration = configuration(signingId, personsId, null);
            List<SigningKeySource> signing = List.of(new TestSigningKeySource(signingId), failing);
            List<AnchorProvider> anchors = List.of();
            List<PersonDirectory> persons = List.of(new TestPersonDirectory(personsId));

            var failure = assertThrows(IllegalStateException.class,
                    () -> StoreProviders.select(configuration, signing, anchors, persons),
                    "the exception of id() is not caught");

            assertSame(thrown, failure, "the same exception");
            verify(failing);
            assertSecretAbsentFromLog(secret);
        }

        @Test
        @DisplayName("a person directory whose id() throws an Error propagates it unchanged")
        void linkageErrorOfPersonDirectoryId() {
            var signingId = id();
            var personsId = id();
            var thrown = new NoClassDefFoundError(secret());
            var failing = throwingIdPersonDirectory(thrown);
            var configuration = configuration(signingId, personsId, null);
            List<SigningKeySource> signing = List.of(new TestSigningKeySource(signingId));
            List<AnchorProvider> anchors = List.of();
            List<PersonDirectory> persons = List.of(failing, new TestPersonDirectory(personsId));

            var failure = assertThrows(NoClassDefFoundError.class,
                    () -> StoreProviders.select(configuration, signing, anchors, persons),
                    "the error of id() is not caught");

            assertSame(thrown, failure, "the same error");
            verify(failing);
        }

        @Test
        @DisplayName("a configured anchor provider candidate whose id() throws propagates the exception unchanged")
        void throwingAnchorProviderId() {
            var signingId = id();
            var personsId = id();
            var anchorId = id();
            var thrown = new IllegalArgumentException(secret());
            var failing = throwingIdAnchorProvider(thrown);
            var configuration = configuration(signingId, personsId, anchorId);
            List<SigningKeySource> signing = List.of(new TestSigningKeySource(signingId));
            List<AnchorProvider> anchors = List.of(new TestAnchorProvider(anchorId), failing);
            List<PersonDirectory> persons = List.of(new TestPersonDirectory(personsId));

            var failure = assertThrows(IllegalArgumentException.class,
                    () -> StoreProviders.select(configuration, signing, anchors, persons),
                    "the exception of id() is not caught");

            assertSame(thrown, failure, "the same exception");
            verify(failing);
        }

        @Test
        @DisplayName("GDR-GEN-3: a candidate whose id() returns null is MALFORMED naming the interface")
        void nullSigningKeySourceId() {
            var signingId = id();
            var personsId = id();

            var nullId = nullIdSigningKeySource();

            var result = StoreProviders.select(configuration(signingId, personsId, null),
                    List.of(nullId, new TestSigningKeySource(signingId)), List.of(),
                    List.of(new TestPersonDirectory(personsId)));

            assertRefused("SigningKeySource: a provider id cannot be read", result);
            verify(nullId);
        }

        @Test
        @DisplayName("the signing key source and the person directory are required components")
        void requiresSigningAndPersons() {
            var signing = new TestSigningKeySource();
            var persons = new TestPersonDirectory();

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> new StoreProviders(null, persons, null)),
                    () -> assertThrows(NullPointerException.class, () -> new StoreProviders(signing, null, null)));
        }
    }

    @Nested
    @DisplayName("The built-in anchor provider signed (GDR-STORE-18)")
    class Signed {

        private static final String COMMIT_SOURCE = "commit-keys";
        private static final String ANCHOR_SOURCE = "anchor-keys";

        private final String commitReference = "ghp_" + Generators.letterStrings(24, 32).next();
        private final String anchorReference = "ghp_" + Generators.letterStrings(24, 32).next();

        /** A configuration selecting the provider signed. */
        private StoreConfiguration configuration(@Nullable String anchorKeySource, @Nullable String anchorKey,
                @Nullable String allowedSigners) {
            return new StoreConfiguration(EMPTY_REGISTRY, new Save(1), new Drafts(Period.ofDays(1)),
                    new Fetch(Duration.ofMinutes(1)), new Signing(COMMIT_SOURCE, commitReference, null),
                    new Anchor(SignedAnchorProvider.PROVIDER_ID, true, Anchor.DEFAULT_CHECKPOINT_INTERVAL,
                            Anchor.DEFAULT_RETRY_INTERVAL, new Anchor.Signed(anchorKeySource, anchorKey,
                                    allowedSigners, Anchor.Signed.DEFAULT_MAX_CLOCK_SKEW)),
                    new Directory(TestPersonDirectory.ID), new Commit(Commit.DEFAULT_EMAIL, List.of()),
                    new Binaries(Binaries.DEFAULT_MAX_SIZE));
        }

        private StoreResult<StoreProviders> select(StoreConfiguration configuration, SigningKeySource... sources) {
            return StoreProviders.select(configuration, List.of(sources), List.of(new TestAnchorProvider(id())),
                    List.of(new TestPersonDirectory()));
        }

        @Test
        @DisplayName("GDR-STORE-18: anchor.provider signed builds the provider over the anchor key of anchor.signed.key-source")
        void selectsSigned() {
            var commitKey = TestKeys.ed25519();
            var anchorKey = TestKeys.ed25519();

            var providers = providers(select(configuration(ANCHOR_SOURCE, anchorReference, null),
                    new KeyedSource(COMMIT_SOURCE, commitKey, commitReference), new KeyedSource(ANCHOR_SOURCE, anchorKey, anchorReference)));

            var anchor = assertInstanceOf(SignedAnchorProvider.class, providers.anchor(), "the provider signed");
            byte[] proof = Objects.requireNonNull(anchor.obtain("alias", ObjectId.zeroId(), Instant.now(),
                    new byte[0]).value(), "a proof");
            var signature = assertInstanceOf(SshSignatures.DecodedSignature.class,
                    SshSignatures.decode(AnchorStatement.split(proof).orElseThrow().signature()), "the signature");
            assertAll(
                    () -> assertEquals(SignedAnchorProvider.PROVIDER_ID, anchor.id(), "the id"),
                    () -> assertArrayEquals(anchorKey.publicKeyBlob(), signature.publicKeyBlob(),
                            "signed with the anchor key"));
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, "anchor provider signed");
            assertSecretAbsentFromLog(anchorReference);
            assertSecretAbsentFromLog(commitReference);
        }

        @Test
        @DisplayName("GDR-STORE-18: without anchor.signed.key-source the anchor key source is file")
        void defaultKeySource() {
            var providers = providers(select(configuration(null, anchorReference, null),
                    new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference),
                    new KeyedSource(StoreConfiguration.Signing.DEFAULT_KEY_SOURCE, TestKeys.ed25519(),
                            anchorReference)));

            assertInstanceOf(SignedAnchorProvider.class, providers.anchor(), "the provider signed");
        }

        @Test
        @DisplayName("GDR-STORE-18: a missing anchor.signed.key is MALFORMED")
        void missingKey() {
            var result = select(configuration(ANCHOR_SOURCE, null, null),
                    new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference),
                    new KeyedSource(ANCHOR_SOURCE, TestKeys.ed25519(), anchorReference));

            assertRefused("anchor.signed.key is missing", result);
        }

        @Test
        @DisplayName("GDR-STORE-18: an anchor key whose public key equals the commit-signing key stops the start")
        void equalPublicKeys() {
            var key = TestKeys.ed25519();

            var result = select(configuration(ANCHOR_SOURCE, anchorReference, null),
                    new KeyedSource(COMMIT_SOURCE, key, commitReference),
                    new KeyedSource(ANCHOR_SOURCE, key, anchorReference));

            assertRefused("anchor.signed.key equals the commit-signing key", result);
            assertSecretAbsent(anchorReference, result);
            assertSecretAbsent(commitReference, result);
        }

        @Test
        @DisplayName("GDR-STORE-18: the commit-signing key under another spelling of its reference stops the start at selection")
        void sameKeyUnderAnotherSpelling() {
            var name = Generators.letterStrings(8, 16).next();
            var plain = "/" + name;
            var dotted = "/./" + name;
            var configuration = new StoreConfiguration(EMPTY_REGISTRY, new Save(1), new Drafts(Period.ofDays(1)),
                    new Fetch(Duration.ofMinutes(1)), new Signing(COMMIT_SOURCE, plain, null),
                    new Anchor(SignedAnchorProvider.PROVIDER_ID, true, Anchor.DEFAULT_CHECKPOINT_INTERVAL,
                            Anchor.DEFAULT_RETRY_INTERVAL, new Anchor.Signed(COMMIT_SOURCE, dotted, null,
                                    Anchor.Signed.DEFAULT_MAX_CLOCK_SKEW)),
                    new Directory(TestPersonDirectory.ID), new Commit(Commit.DEFAULT_EMAIL, List.of()),
                    new Binaries(Binaries.DEFAULT_MAX_SIZE));

            var result = StoreProviders.select(configuration,
                    List.of(new SpelledSource(COMMIT_SOURCE, TestKeys.ed25519(), Set.of(plain, dotted))), List.of(),
                    List.of(new TestPersonDirectory()));

            assertRefused("anchor.signed.key equals the commit-signing key", result);
            assertSecretAbsentFromLog(name);
        }

        @Test
        @DisplayName("a candidate anchor provider whose id() throws propagates under anchor.provider signed")
        void throwingCandidateUnderSigned() {
            var thrown = new IllegalStateException(secret());
            var configuration = configuration(ANCHOR_SOURCE, anchorReference, null);
            List<SigningKeySource> signing = List.of(
                    new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference),
                    new KeyedSource(ANCHOR_SOURCE, TestKeys.ed25519(), anchorReference));
            var failing = throwingIdAnchorProvider(thrown);
            List<AnchorProvider> anchors = List.of(failing);
            List<PersonDirectory> persons = List.of(new TestPersonDirectory());

            var failure = assertThrows(IllegalStateException.class,
                    () -> StoreProviders.select(configuration, signing, anchors, persons),
                    "the exception of id() is not caught");

            assertSame(thrown, failure, "the same exception");
            verify(failing);
        }

        @Test
        @DisplayName("GDR-GEN-3: the id of every signing candidate is read once per selection, also under signed")
        void signingCandidateIdReadOncePerSelection() {
            var commitKey = TestKeys.ed25519();
            var anchorKey = TestKeys.ed25519();
            var commitSource = new OnceIdSource(new KeyedSource(COMMIT_SOURCE, commitKey, commitReference), 1);
            var anchorSource = new OnceIdSource(new KeyedSource(ANCHOR_SOURCE, anchorKey, anchorReference), 1);

            var result = select(configuration(ANCHOR_SOURCE, anchorReference, null), commitSource, anchorSource);

            var providers = providers(result);
            var anchor = assertInstanceOf(SignedAnchorProvider.class, providers.anchor(), "the provider signed");
            byte[] proof = Objects.requireNonNull(anchor.obtain("alias", ObjectId.zeroId(), Instant.now(),
                    new byte[0]).value(), "a proof");
            var signature = assertInstanceOf(SshSignatures.DecodedSignature.class,
                    SshSignatures.decode(AnchorStatement.split(proof).orElseThrow().signature()), "the signature");
            assertAll(
                    () -> assertSame(commitSource, providers.signing(), "the commit-signing candidate"),
                    () -> assertArrayEquals(anchorKey.publicKeyBlob(), signature.publicKeyBlob(),
                            "the anchor key source is the other candidate"),
                    () -> assertEquals(1, commitSource.idCalls(), "the commit-signing candidate is asked once"),
                    () -> assertEquals(1, anchorSource.idCalls(), "the anchor key-source candidate is asked once"));
        }

        @Test
        @DisplayName("GDR-NFR-3: a signing candidate whose first id() throws propagates under signed, asked once")
        void signingCandidateIdThrowingFirstUnderSigned() {
            var commitSource = new OnceIdSource(new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference), 0);
            var anchorSource = new OnceIdSource(new KeyedSource(ANCHOR_SOURCE, TestKeys.ed25519(), anchorReference),
                    1);
            var configuration = configuration(ANCHOR_SOURCE, anchorReference, null);

            var failure = assertThrows(IllegalStateException.class,
                    () -> select(configuration, commitSource, anchorSource),
                    "the exception of id() is not caught");

            assertAll(
                    () -> assertEquals(OnceIdSource.MESSAGE, failure.getMessage(), "the candidate's own exception"),
                    () -> assertEquals(1, commitSource.idCalls(), "the failing candidate is asked once"),
                    () -> assertSecretAbsentFromLog(OnceIdSource.MESSAGE));
        }

        @Test
        @DisplayName("GDR-STORE-18: a candidate anchor provider with the id signed is a duplicate")
        void duplicateSigned() {
            var result = StoreProviders.select(configuration(ANCHOR_SOURCE, anchorReference, null),
                    List.of(new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference),
                            new KeyedSource(ANCHOR_SOURCE, TestKeys.ed25519(), anchorReference)),
                    List.of(new TestAnchorProvider(SignedAnchorProvider.PROVIDER_ID)), List.of(new TestPersonDirectory()));

            assertRefused("AnchorProvider: more than one provider with the id of anchor.provider", result);
        }

        @Test
        @DisplayName("GDR-STORE-18: an anchor key source no candidate carries is MALFORMED naming the key")
        void unknownKeySource() {
            var result = select(configuration(id(), anchorReference, null),
                    new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference));

            assertRefused("SigningKeySource: no provider with the id of anchor.signed.key-source", result);
        }

        @Test
        @DisplayName("GDR-STORE-18: an anchor key source that hands out no public key stops the start with its outcome")
        void unreachableKeySource() {
            var result = select(configuration(ANCHOR_SOURCE, anchorReference, null),
                    new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference), new UnreachableSource(ANCHOR_SOURCE));

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE,
                            "anchor.signed.key: key source unavailable"), result, "unavailable"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            GitStoreLogMessages.WARN.START_REFUSED.resolveIdentifierString()));
            assertSecretAbsent(UnreachableSource.SECRET, result);
        }

        @Test
        @DisplayName("GDR-STORE-18: an anchor.signed.allowed-signers that cannot be read stops the start without its path")
        void unreadableAllowedSigners(@TempDir Path directory) {
            var missing = directory.resolve(Generators.letterStrings(12, 20).next());

            var result = select(configuration(ANCHOR_SOURCE, anchorReference, missing.toString()),
                    new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference),
                    new KeyedSource(ANCHOR_SOURCE, TestKeys.ed25519(), anchorReference));

            assertAll(
                    () -> assertEquals(StoreResult.of(StoreOutcome.UNAVAILABLE,
                            "anchor.signed.allowed-signers: not readable"), result, "unavailable"),
                    () -> assertFalse(String.valueOf(result.detail()).contains(missing.toString()), "no path"));
        }

        @Test
        @DisplayName("GDR-STORE-18: a readable anchor.signed.allowed-signers makes the provider verify its proofs")
        void verifiesWithAllowedSigners(@TempDir Path directory) throws Exception {
            var anchorKey = TestKeys.ed25519();
            var allowed = Files.writeString(directory.resolve("allowed"),
                    "anchor@example.invalid " + anchorKey.publicKeyLine() + "\n");
            var providers = providers(select(configuration(ANCHOR_SOURCE, anchorReference, allowed.toString()),
                    new KeyedSource(COMMIT_SOURCE, TestKeys.ed25519(), commitReference), new KeyedSource(ANCHOR_SOURCE, anchorKey, anchorReference)));
            var anchor = Objects.requireNonNull(providers.anchor());
            var subject = ObjectId.zeroId();

            byte[] proof = Objects.requireNonNull(anchor.obtain("alias", subject, Instant.now(), new byte[0]).value());

            assertTrue(anchor.verify(subject, proof, new byte[0]).isOk(), "the proof verifies");
        }
    }

    /** Asserts that no captured log record carries the text. */
    private static void assertSecretAbsentFromLog(String secret) {
        assertTrue(TestLoggerFactory.getTestHandler().getRecords().stream()
                .noneMatch(logRecord -> carries(logRecord, secret)), "no log record carries the secret");
    }

    /**
     * A signing key source under a chosen id over a generated key, which answers only for the key reference it expects,
     * so a store that asks it under another reference, for example the one of the other key, is refused.
     */
    private record KeyedSource(String id, TestKeys.Ed25519 key, String expectedReference) implements SigningKeySource {

        /** The detail of a request under a key reference the source does not expect. */
        static final String UNEXPECTED_REFERENCE = "keyed: unexpected key reference";

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            return expectedReference.equals(keyReference) ? StoreResult.ok(key.sign(data))
                    : StoreResult.of(StoreOutcome.REFUSED, UNEXPECTED_REFERENCE);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return expectedReference.equals(keyReference) ? StoreResult.ok(key.publicKeyLine())
                    : StoreResult.of(StoreOutcome.REFUSED, UNEXPECTED_REFERENCE);
        }
    }

    /** A signing key source under a chosen id over one generated key, which answers for every reference of a set. */
    private record SpelledSource(String id, TestKeys.Ed25519 key, Set<String> references) implements SigningKeySource {

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            return references.contains(keyReference) ? StoreResult.ok(key.sign(data))
                    : StoreResult.of(StoreOutcome.REFUSED, KeyedSource.UNEXPECTED_REFERENCE);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return references.contains(keyReference) ? StoreResult.ok(key.publicKeyLine())
                    : StoreResult.of(StoreOutcome.REFUSED, KeyedSource.UNEXPECTED_REFERENCE);
        }
    }

    /**
     * A signing key source that answers its {@code id()} a given number of times and throws on every later call, its
     * message a marker that must reach no detail and no log record; signing and public keys go to the delegate.
     */
    private static final class OnceIdSource implements SigningKeySource {

        /** The message of the thrown exception. */
        static final String MESSAGE = "~" + Generators.letterStrings(12, 20).next() + "~";

        private final SigningKeySource delegate;
        private final int answers;
        private final AtomicInteger calls = new AtomicInteger();

        OnceIdSource(SigningKeySource delegate, int answers) {
            this.delegate = delegate;
            this.answers = answers;
        }

        @Override
        public String id() {
            if (calls.incrementAndGet() > answers) {
                throw new IllegalStateException(MESSAGE);
            }
            return delegate.id();
        }

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            return delegate.sign(keyReference, data);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return delegate.publicKey(keyReference);
        }

        int idCalls() {
            return calls.get();
        }
    }

    /*
     * The doubles whose only behaviour is their id() are EasyMock mocks: each expects exactly one call of id() and
     * fails any other call with an AssertionError, so a selection that asked a candidate twice or used it beyond its id
     * would fail the test. An unchecked throwable, a RuntimeException or an Error, needs no throws clause in andThrow.
     */

    /** A signing key source whose {@code id()} throws the failure, asked once. */
    private static SigningKeySource throwingIdSigningKeySource(Throwable failure) {
        SigningKeySource source = mock(SigningKeySource.class);
        expect(source.id()).andThrow(failure);
        replay(source);
        return source;
    }

    /** A signing key source whose {@code id()} returns {@code null} against its contract, asked once. */
    private static SigningKeySource nullIdSigningKeySource() {
        SigningKeySource source = mock(SigningKeySource.class);
        expect(source.id()).andReturn(null);
        replay(source);
        return source;
    }

    /** A person directory whose {@code id()} throws the failure, asked once. */
    private static PersonDirectory throwingIdPersonDirectory(Throwable failure) {
        PersonDirectory directory = mock(PersonDirectory.class);
        expect(directory.id()).andThrow(failure);
        replay(directory);
        return directory;
    }

    /** An anchor provider whose {@code id()} throws the failure, asked once. */
    private static AnchorProvider throwingIdAnchorProvider(Throwable failure) {
        AnchorProvider provider = mock(AnchorProvider.class);
        expect(provider.id()).andThrow(failure);
        replay(provider);
        return provider;
    }

    /** A signing key source that cannot be reached, with a secret in its detail. */
    private record UnreachableSource(String id) implements SigningKeySource {

        static final String SECRET = "ghp_unreachablesourcesecretvalue";

        @Override
        public StoreResult<byte[]> sign(String keyReference, byte[] data) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, SECRET);
        }

        @Override
        public StoreResult<String> publicKey(String keyReference) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, SECRET);
        }
    }

    @Nested
    @DisplayName("Loading through ServiceLoader")
    class Load {

        @Test
        @DisplayName("load finds the three test providers registered under META-INF/services")
        void loadsRegisteredProviders() {
            var providers = providers(StoreProviders.load(configuration(TestSigningKeySource.ID,
                    TestPersonDirectory.ID, TestAnchorProvider.ID)));

            assertAll(
                    () -> assertEquals(TestSigningKeySource.class, providers.signing().getClass(),
                            "the registered signing key source"),
                    () -> assertEquals(TestPersonDirectory.class, providers.persons().getClass(),
                            "the registered person directory"),
                    () -> assertEquals(TestAnchorProvider.class,
                            Objects.requireNonNull(providers.anchor()).getClass(), "the registered anchor provider"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    GitStoreLogMessages.INFO.PROVIDERS_SELECTED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-STORE-12: load finds the shipped signing key source file beside the test providers")
        void loadsShippedFileSource() {
            var providers = providers(StoreProviders.load(configuration(FileSigningKeySource.SOURCE_ID,
                    TestPersonDirectory.ID, null)));

            assertAll(
                    () -> assertEquals(FileSigningKeySource.class, providers.signing().getClass(),
                            "the shipped signing key source"),
                    () -> assertEquals(FileSigningKeySource.SOURCE_ID, providers.signing().id(), "its id"));
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, "signing key source "
                    + FileSigningKeySource.SOURCE_ID + ", person directory " + TestPersonDirectory.ID);
        }

        @Test
        @DisplayName("load refuses a configured id no registered provider carries")
        void loadRefusesUnregisteredId() {
            var personsId = id();

            var result = StoreProviders.load(configuration(TestSigningKeySource.ID, personsId, null));

            assertRefused("PersonDirectory: no provider with the id of directory.persons.provider", result);
        }

        @Test
        @DisplayName("GDR-NFR-3: a provider failing with a credential in its message is MALFORMED, the message is not logged")
        void loadRefusesFailingProviderWithoutItsMessage(@TempDir Path services) throws Exception {
            var secret = secret();
            FailingSigningKeySource.failure = "password=" + secret;
            var resource = "META-INF/services/" + SigningKeySource.class.getName();
            var file = Files.writeString(services.resolve("services"), FailingSigningKeySource.class.getName() + "\n");
            var configuration = configuration(TestSigningKeySource.ID, TestPersonDirectory.ID, null);
            var thread = Thread.currentThread();
            var original = thread.getContextClassLoader();
            thread.setContextClassLoader(new ServicesOverride(original, resource, file.toUri().toURL()));
            StoreResult<StoreProviders> result;
            try {
                result = StoreProviders.load(configuration);
            } finally {
                thread.setContextClassLoader(original);
            }

            assertRefused("SigningKeySource: a provider cannot be loaded", result);
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.DEBUG,
                    SigningKeySource.class.getName() + " failed with " + ServiceConfigurationError.class.getName());
            assertSecretAbsent(secret, result);
        }

        @Test
        @DisplayName("GDR-STORE-15: an anchor provider that cannot be loaded does not stop a start without anchor.provider")
        void brokenAnchorProviderWithoutAnchoring(@TempDir Path services) throws Exception {
            var configuration = configuration(TestSigningKeySource.ID, TestPersonDirectory.ID, null);

            var result = loadWithBrokenAnchorProvider(services, configuration);

            assertNull(providers(result).anchor(), "nothing is anchored");
            assertNotLogged(Level.WARNING, GitStoreLogMessages.WARN.START_REFUSED.resolveIdentifierString());
        }

        @Test
        @DisplayName("GDR-STORE-15: an anchor provider that cannot be loaded stops a start that names another provider")
        void brokenAnchorProviderWithAnchoring(@TempDir Path services) throws Exception {
            var configuration = configuration(TestSigningKeySource.ID, TestPersonDirectory.ID, TestAnchorProvider.ID);

            var result = loadWithBrokenAnchorProvider(services, configuration);

            assertRefused("AnchorProvider: a provider cannot be loaded", result);
        }

        /**
         * A registered provider class that fails to link: the class loader answers its name with a
         * {@link NoClassDefFoundError}, as for a class whose superclass or a class it needs is missing. The
         * {@code ServiceLoader} iterator of the running JDK decides whether that error arrives unwrapped (the class-path lookup of JDK
         * 25 wraps only a {@code ClassNotFoundException} of {@code Class.forName}) or wrapped in a
         * {@link ServiceConfigurationError} (observed on the Java 27 CI job). The DEBUG record names whichever of the
         * two classes arrived; either way the start is MALFORMED with the same detail, which names the service, never
         * the class, and the message of the error is not logged.
         */
        @Test
        @DisplayName("GDR-NFR-3: a provider whose class fails to link is MALFORMED naming the service, never the class")
        void loadRefusesProviderThatFailsToLink(@TempDir Path services) throws Exception {
            var secret = secret();
            var providerClass = StoreProvidersTest.class.getPackageName() + ".Unlinkable" + Generators
                    .letterStrings(8, 12).next();
            var resource = "META-INF/services/" + SigningKeySource.class.getName();
            var file = Files.writeString(services.resolve("services"), providerClass + "\n");
            var configuration = configuration(TestSigningKeySource.ID, TestPersonDirectory.ID, null);
            var thread = Thread.currentThread();
            var original = thread.getContextClassLoader();
            thread.setContextClassLoader(new LinkFailing(new ServicesOverride(original, resource,
                    file.toUri().toURL()), providerClass, "password=" + secret));
            StoreResult<StoreProviders> result;
            try {
                result = StoreProviders.load(configuration);
            } finally {
                thread.setContextClassLoader(original);
            }

            assertRefused("SigningKeySource: a provider cannot be loaded", result);
            assertDebugLoggedWithOneOf(SigningKeySource.class.getName() + " failed with ",
                    List.of(NoClassDefFoundError.class.getName(), ServiceConfigurationError.class.getName()));
            assertSecretAbsent(secret, result);
            assertFalse(String.valueOf(result.detail()).contains(providerClass), "the detail names no class");
        }

        /**
         * Loads the providers with the anchor provider registration replaced by a class that does not exist, so
         * {@code ServiceLoader} fails as soon as it instantiates an anchor provider.
         */
        private StoreResult<StoreProviders> loadWithBrokenAnchorProvider(Path services,
                StoreConfiguration configuration) throws IOException {
            var resource = "META-INF/services/" + AnchorProvider.class.getName();
            var file = Files.writeString(services.resolve("services"),
                    StoreProvidersTest.class.getPackageName() + ".MissingAnchorProvider\n");
            var thread = Thread.currentThread();
            var original = thread.getContextClassLoader();
            thread.setContextClassLoader(new ServicesOverride(original, resource, file.toUri().toURL()));
            try {
                return StoreProviders.load(configuration);
            } finally {
                thread.setContextClassLoader(original);
            }
        }
    }

    @Nested
    @DisplayName("No configured id in a detail or a log record (GDR-NFR-3)")
    class NoConfiguredId {

        @Test
        @DisplayName("GDR-NFR-3: a secret-looking configured id is neither in the detail nor logged")
        void secretLookingIdIsAbsent() {
            var secret = secret();
            var personsId = id();

            var result = StoreProviders.select(configuration(secret, personsId, null),
                    List.of(new TestSigningKeySource(id())), List.of(), List.of(new TestPersonDirectory(personsId)));

            assertRefused("SigningKeySource: no provider with the id of signing.key-source", result);
            assertSecretAbsent(secret, result);
        }

        @Test
        @DisplayName("GDR-NFR-3: a secret-looking configured id carried twice is neither in the detail nor logged")
        void secretLookingDuplicateIdIsAbsent() {
            var secret = secret();
            var signingId = id();
            var personsId = id();

            var result = StoreProviders.select(configuration(signingId, personsId, secret),
                    List.of(new TestSigningKeySource(signingId)),
                    List.of(new TestAnchorProvider(secret), new TestAnchorProvider(secret)),
                    List.of(new TestPersonDirectory(personsId)));

            assertRefused("AnchorProvider: more than one provider with the id of anchor.provider", result);
            assertSecretAbsent(secret, result);
        }
    }

    /** A secret-looking value: a generated token behind a recognisable prefix. */
    private static String secret() {
        return "ghp_" + Generators.letterStrings(24, 32).next();
    }

    /** Asserts that neither the detail nor any captured log record, its message or its throwable, carries the text. */
    private static void assertSecretAbsent(String secret, StoreResult<?> result) {
        var detail = Objects.requireNonNull(result.detail());
        var records = TestLoggerFactory.getTestHandler().getRecords();
        assertAll(
                () -> assertFalse(detail.contains(secret), "the detail carries no secret"),
                () -> assertFalse(records.isEmpty(), "the refusal is logged"),
                () -> assertTrue(records.stream().noneMatch(logRecord -> carries(logRecord, secret)),
                        "no log record carries the secret"));
    }

    private static boolean carries(LogRecord logRecord, String secret) {
        if (String.valueOf(logRecord.getMessage()).contains(secret)) {
            return true;
        }
        for (Throwable thrown = logRecord.getThrown(); thrown != null; thrown = thrown.getCause()) {
            if (String.valueOf(thrown.getMessage()).contains(secret)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A class loader whose loading of one class name fails to link with a {@link NoClassDefFoundError} carrying a
     * message; it delegates everything else.
     */
    private static final class LinkFailing extends ClassLoader {

        private final String failing;
        private final String message;

        LinkFailing(ClassLoader parent, String failing, String message) {
            super(parent);
            this.failing = failing;
            this.message = message;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (failing.equals(name)) {
                throw new NoClassDefFoundError(message);
            }
            return super.loadClass(name, resolve);
        }
    }

    /** A class loader that answers one services resource with a file of the test and delegates everything else. */
    private static final class ServicesOverride extends ClassLoader {

        private final String resource;
        private final URL file;

        ServicesOverride(ClassLoader parent, String resource, URL file) {
            super(parent);
            this.resource = resource;
            this.file = file;
        }

        @Override
        public Enumeration<URL> getResources(String name) throws IOException {
            return resource.equals(name) ? Collections.enumeration(List.of(file)) : super.getResources(name);
        }
    }
}
