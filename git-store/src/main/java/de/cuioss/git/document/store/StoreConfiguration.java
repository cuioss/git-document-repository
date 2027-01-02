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

import static de.cuioss.git.document.store.ConfigurationTree.retype;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * The typed configuration of the store: every key of the configuration of {@code git-store}, checked at start.
 * <p>
 * {@link #from(Map, RemotePolicy)} reads an already-parsed configuration tree: nested maps as a YAML or JSON parser
 * delivers them, keys nested by dot segment. A key of a section of {@code git-store} that it does not know is refused, so a
 * misspelled key never leaves its default in place unseen. The sections of other modules and of the application are
 * ignored, because the tree is shared with them, and so is the section {@code directory} beyond its key
 * {@value #PERSONS_PROVIDER}. Every refusal is a {@link StoreResult}, never an exception.
 *
 * @param repositories the repository registry; empty when the key {@code repositories} is absent
 * @param save         the section {@code save}
 * @param drafts       the section {@code drafts}
 * @param fetch        the section {@code fetch}
 * @param signing      the section {@code signing}
 * @param anchor       the section {@code anchor}
 * @param directory    the section {@code directory}
 * @param commit       the section {@code commit}
 * @param binaries     the section {@code store.binaries}
 * @since 0.1
 */
public record StoreConfiguration(RepositoryRegistry repositories, Save save, Drafts drafts, Fetch fetch,
Signing signing, Anchor anchor, Directory directory, Commit commit, Binaries binaries) {

    private static final CuiLogger LOGGER = new CuiLogger(StoreConfiguration.class);

    private static final String REPOSITORIES_KEY = "repositories";
    private static final String ALIAS_KEY = "alias";
    private static final String REMOTE_KEY = "remote";
    private static final String CONFIDENTIALITY_KEY = "confidentiality";
    private static final String RETENTION_KEY = "retention";
    private static final String PATH_KEY = "path";
    private static final String FROM_KEY = "from";

    /** The keys of an entry of {@code repositories}. */
    private static final Set<String> REPOSITORY_KEYS = Set.of(ALIAS_KEY, REMOTE_KEY, CONFIDENTIALITY_KEY,
            RETENTION_KEY, PATH_KEY, FROM_KEY);

    private static final String SAVE_MAX_ATTEMPTS = "save.max-attempts";
    private static final String COMMIT_EMAIL = "commit.email";
    private static final String COMMIT_REQUIRED_TRAILERS = "commit.required-trailers";
    private static final String DRAFTS_EXPIRY = "drafts.expiry";
    /**
     * The longest duration the configuration accepts for {@code fetch.interval}, {@code anchor.checkpoint-interval},
     * {@code anchor.retry-interval} and {@code anchor.signed.max-clock-skew}: 100 years of 365.25 days. A longer one is
     * {@link StoreOutcome#MALFORMED}, so no time plus a configured duration overflows an {@link java.time.Instant}.
     */
    static final Duration MAX_DURATION = Duration.ofDays(36_525);

    private static final String FETCH_INTERVAL = "fetch.interval";
    static final String SIGNING_KEY_SOURCE = "signing.key-source";
    private static final String SIGNING_KEY = "signing.key";
    private static final String SIGNING_ALLOWED_SIGNERS = "signing.allowed-signers";
    static final String ANCHOR_PROVIDER = "anchor.provider";
    private static final String ANCHOR_VERSIONS = "anchor.versions";
    private static final String ANCHOR_CHECKPOINT_INTERVAL = "anchor.checkpoint-interval";
    private static final String ANCHOR_RETRY_INTERVAL = "anchor.retry-interval";
    private static final String SIGNED_KEY_SOURCE = "anchor.signed.key-source";
    private static final String SIGNED_KEY = "anchor.signed.key";
    private static final String SIGNED_ALLOWED_SIGNERS = "anchor.signed.allowed-signers";
    private static final String SIGNED_MAX_CLOCK_SKEW = "anchor.signed.max-clock-skew";
    static final String PERSONS_PROVIDER = "directory.persons.provider";
    static final String BINARIES_MAX_SIZE = "store.binaries.max-size";

    /**
     * Every key of the sections that belong to {@code git-store} alone. The section {@code directory} is not among
     * them: {@code git-directory} and {@code git-messaging-inbox} read keys of it.
     */
    private static final Set<String> KNOWN_KEYS = Set.of(REPOSITORIES_KEY, SAVE_MAX_ATTEMPTS, DRAFTS_EXPIRY,
            FETCH_INTERVAL, COMMIT_EMAIL, COMMIT_REQUIRED_TRAILERS, SIGNING_KEY_SOURCE, SIGNING_KEY,
            SIGNING_ALLOWED_SIGNERS, ANCHOR_PROVIDER, ANCHOR_VERSIONS, ANCHOR_CHECKPOINT_INTERVAL,
            ANCHOR_RETRY_INTERVAL, SIGNED_KEY_SOURCE, SIGNED_KEY, SIGNED_ALLOWED_SIGNERS, SIGNED_MAX_CLOCK_SKEW,
            BINARIES_MAX_SIZE);

    /**
     * Checks that every section is present.
     *
     * @param repositories the repository registry
     * @param save         the section {@code save}
     * @param drafts       the section {@code drafts}
     * @param fetch        the section {@code fetch}
     * @param signing      the section {@code signing}
     * @param anchor       the section {@code anchor}
     * @param directory    the section {@code directory}
     * @param commit       the section {@code commit}
     * @param binaries     the section {@code store.binaries}
     * @throws NullPointerException if a section is {@code null}
     */
    public StoreConfiguration {
        Objects.requireNonNull(repositories, REPOSITORIES_KEY);
        Objects.requireNonNull(save, "save");
        Objects.requireNonNull(drafts, "drafts");
        Objects.requireNonNull(fetch, "fetch");
        Objects.requireNonNull(signing, "signing");
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(commit, "commit");
        Objects.requireNonNull(binaries, "binaries");
    }

    /**
     * Reads and checks the configuration of the store at start.
     * <p>
     * {@code save.max-attempts} (an integer from 1 to {@value Save#MAX_ATTEMPTS}), {@code drafts.expiry} (a positive
     * ISO 8601 period) and {@code fetch.interval} (a positive ISO 8601 duration) are required; every configured
     * duration, {@code fetch.interval}, {@code anchor.checkpoint-interval}, {@code anchor.retry-interval} and
     * {@code anchor.signed.max-clock-skew}, is at most 100 years (36 525 days); every other key has the
     * default its section documents, among them {@code commit.email} (a boolean, default
     * {@value Commit#DEFAULT_EMAIL}) and {@code commit.required-trailers} (a list of trailer keys, default none; an
     * entry outside the form of a trailer key, longer than 64 characters or reserved, {@code Actor},
     * {@code Transition}, {@code Stage}, {@code Identity-Verification} or {@code Source-Commit} without regard to
     * case, is malformed with the detail
     * {@code commit.required-trailers[<index>] is malformed}; more than 32 distinct keys, compared without regard to
     * case, are malformed with the detail {@code commit.required-trailers has more than 32 distinct keys}, because no
     * attestation carries more than 32 trailers), and {@code store.binaries.max-size} (a positive integer of bytes,
     * default {@value Binaries#DEFAULT_MAX_SIZE}, see {@link Binaries}); only an omitted key takes its default, a key
     * supplied with a {@code null} value is malformed. An unknown key in one of the sections {@code save},
     * {@code drafts}, {@code fetch}, {@code commit}, {@code signing}, {@code anchor} and {@code store}, or in an entry
     * of {@code repositories}, is refused before any value of them is read, with the detail
     * {@code <dotted key> is unknown}; a key of another section is ignored, a misspelled name of a section among them. A
     * missing required key, a malformed value (among them an {@code anchor.provider} outside {@code [a-z0-9-]+}, the
     * alphabet of a repository alias), a refused repository of the registry and an anchor key
     * equal to the commit-signing key are refused: {@link StoreOutcome#MALFORMED}, or the passed-on
     * {@link de.cuioss.git.document.core.GitOutcome#REFUSED_BY_POLICY} of the registry. The detail names the key or
     * the alias, never the value, and every refusal is logged once as {@code GIT_STORE-100}.
     * <p>
     * The anchor key equals the commit-signing key when {@code anchor.signed.key} equals {@code signing.key} under the
     * same effective key source ({@code anchor.signed.key-source}, an absent one taken as the default
     * {@value Signing#DEFAULT_KEY_SOURCE}). Comparing the public keys themselves needs the key source and is left to
     * the provider of the anchor key.
     *
     * @param tree   the configuration tree
     * @param policy the remote policy every registered remote must satisfy
     * @return {@link StoreOutcome#OK} with the configuration, or the first refusal
     * @throws NullPointerException if {@code tree} or {@code policy} is {@code null}
     */
    public static StoreResult<StoreConfiguration> from(Map<String, ?> tree, RemotePolicy policy) {
        Objects.requireNonNull(tree, "tree");
        Objects.requireNonNull(policy, "policy");
        var result = read(new ConfigurationTree(tree), policy);
        if (!result.isOk()) {
            LOGGER.warn(GitStoreLogMessages.WARN.START_REFUSED, result.detail());
        }
        return result;
    }

    private static StoreResult<StoreConfiguration> read(ConfigurationTree tree, RemotePolicy policy) {
        Optional<StoreResult<StoreConfiguration>> unknown = tree.unknownKey(KNOWN_KEYS, true);
        if (unknown.isPresent()) {
            return unknown.get();
        }
        var save = readSave(tree);
        if (!save.isOk()) {
            return retype(save);
        }
        var drafts = readDrafts(tree);
        if (!drafts.isOk()) {
            return retype(drafts);
        }
        var fetch = readFetch(tree);
        if (!fetch.isOk()) {
            return retype(fetch);
        }
        var signing = readSigning(tree);
        if (!signing.isOk()) {
            return retype(signing);
        }
        var anchor = readAnchor(tree);
        if (!anchor.isOk()) {
            return retype(anchor);
        }
        var directory = readDirectory(tree);
        if (!directory.isOk()) {
            return retype(directory);
        }
        var commit = readCommit(tree);
        if (!commit.isOk()) {
            return retype(commit);
        }
        var binaries = readBinaries(tree);
        if (!binaries.isOk()) {
            return retype(binaries);
        }
        var registry = readRegistry(tree, policy);
        if (!registry.isOk()) {
            return retype(registry);
        }
        Signing signingSection = Objects.requireNonNull(signing.value());
        Anchor anchorSection = Objects.requireNonNull(anchor.value());
        if (anchorKeyIsSigningKey(signingSection, anchorSection.signed())) {
            return StoreResult.of(StoreOutcome.MALFORMED, SIGNED_KEY + " equals the commit-signing key");
        }
        return StoreResult.ok(new StoreConfiguration(Objects.requireNonNull(registry.value()),
                Objects.requireNonNull(save.value()), Objects.requireNonNull(drafts.value()),
                Objects.requireNonNull(fetch.value()), signingSection, anchorSection,
                Objects.requireNonNull(directory.value()), Objects.requireNonNull(commit.value()),
                Objects.requireNonNull(binaries.value())));
    }

    private static StoreResult<Binaries> readBinaries(ConfigurationTree tree) {
        var maxSize = tree.longInteger(BINARIES_MAX_SIZE);
        if (!maxSize.isOk()) {
            return retype(maxSize);
        }
        long value = orDefault(maxSize.value(), Binaries.DEFAULT_MAX_SIZE);
        return value < 1 ? tree.malformed(BINARIES_MAX_SIZE) : StoreResult.ok(new Binaries(value));
    }

    private static boolean anchorKeyIsSigningKey(Signing signing, Anchor.Signed signed) {
        String anchorKeySource = orDefault(signed.keySource(), Signing.DEFAULT_KEY_SOURCE);
        String anchorKey = signed.key();
        return anchorKey != null && anchorKey.equals(signing.key()) && anchorKeySource.equals(signing.keySource());
    }

    private static StoreResult<Save> readSave(ConfigurationTree tree) {
        var maxAttempts = tree.integer(SAVE_MAX_ATTEMPTS);
        if (!maxAttempts.isOk()) {
            return retype(maxAttempts);
        }
        Integer attempts = maxAttempts.value();
        if (attempts == null) {
            return tree.missing(SAVE_MAX_ATTEMPTS);
        }
        return attempts < 1 || attempts > Save.MAX_ATTEMPTS ? tree.malformed(SAVE_MAX_ATTEMPTS)
                : StoreResult.ok(new Save(attempts));
    }

    /**
     * The value of an optional key, or its default when the key is absent.
     *
     * @param value    the value read, {@code null} for an absent key
     * @param fallback the default of the key
     * @param <T>      the value type
     * @return {@code value} when it is present, otherwise {@code fallback}
     */
    private static <T> T orDefault(@Nullable T value, T fallback) {
        return value == null ? fallback : value;
    }

    private static StoreResult<Commit> readCommit(ConfigurationTree tree) {
        var email = tree.bool(COMMIT_EMAIL);
        if (!email.isOk()) {
            return retype(email);
        }
        var required = tree.strings(COMMIT_REQUIRED_TRAILERS);
        if (!required.isOk()) {
            return retype(required);
        }
        List<String> keys = orDefault(required.value(), List.of());
        Set<String> distinct = new HashSet<>();
        for (int index = 0; index < keys.size(); index++) {
            String key = keys.get(index);
            if (!IdentityTrailers.isKey(key) || key.length() > IdentityTrailers.MAX_KEY_LENGTH
                    || IdentityTrailers.isReserved(key)) {
                return tree.malformed(COMMIT_REQUIRED_TRAILERS + "[" + index + "]");
            }
            distinct.add(key.toLowerCase(Locale.ROOT));
        }
        // no attestation carries more than MAX_TRAILERS trailers, so more required keys would refuse every save
        if (distinct.size() > IdentityTrailers.MAX_TRAILERS) {
            return StoreResult.of(StoreOutcome.MALFORMED, COMMIT_REQUIRED_TRAILERS + " has more than "
                    + IdentityTrailers.MAX_TRAILERS + " distinct keys");
        }
        return StoreResult.ok(new Commit(orDefault(email.value(), Commit.DEFAULT_EMAIL), keys));
    }

    private static StoreResult<Drafts> readDrafts(ConfigurationTree tree) {
        var expiry = tree.period(DRAFTS_EXPIRY);
        if (!expiry.isOk()) {
            return retype(expiry);
        }
        Period value = expiry.value();
        if (value == null) {
            return tree.missing(DRAFTS_EXPIRY);
        }
        return subtractable(value) ? StoreResult.ok(new Drafts(value)) : tree.malformed(DRAFTS_EXPIRY);
    }

    /**
     * Checks that a period can be subtracted from a representable time: subtracting it from the epoch
     * ({@link Instant#EPOCH} at {@link ZoneOffset#UTC}) must neither leave the range of {@link OffsetDateTime} nor
     * overflow. This bounds the configured period only: the draft expiry subtracts it from the {@code now} its caller
     * passes, and a {@code now} near the end of that range, such as {@link Instant#MAX}, can still leave it; the expiry
     * then ends as {@link StoreOutcome#MALFORMED} with the detail {@code now: out of range for drafts.expiry}, nothing
     * deleted ({@link DraftExpiry}).
     *
     * @param period the period
     * @return {@code true} when the period can be subtracted from the epoch
     */
    private static boolean subtractable(Period period) {
        OffsetDateTime epoch = Instant.EPOCH.atOffset(ZoneOffset.UTC);
        try {
            // a positive period, already checked, never yields a time after the epoch
            return !epoch.minus(period).isAfter(epoch);
        } catch (DateTimeException | ArithmeticException _) {
            return false;
        }
    }

    /**
     * Reads a positive ISO 8601 duration of at most {@link #MAX_DURATION}, so that adding it to a
     * {@link java.time.Instant} or
     * taking its nanoseconds for a schedule never overflows.
     *
     * @param tree the configuration tree
     * @param key  the dotted key
     * @return the duration, a success without value when absent, or {@link StoreOutcome#MALFORMED} naming the key for
     *         another type, an unparsable text, zero, a negative duration or one above {@link #MAX_DURATION}
     */
    private static StoreResult<Duration> boundedDuration(ConfigurationTree tree, String key) {
        var duration = tree.duration(key);
        @Nullable Duration value = duration.value();
        if (duration.isOk() && value != null && value.compareTo(MAX_DURATION) > 0) {
            return tree.malformed(key);
        }
        return duration;
    }

    private static StoreResult<Fetch> readFetch(ConfigurationTree tree) {
        var interval = boundedDuration(tree, FETCH_INTERVAL);
        if (!interval.isOk()) {
            return retype(interval);
        }
        Duration value = interval.value();
        return value == null ? tree.missing(FETCH_INTERVAL) : StoreResult.ok(new Fetch(value));
    }

    // S4449 does not reliably recognise the JSpecify @Nullable on record components (a false positive reported to
    // Sonar, see https://community.sonarsource.com/t/nullable-not-detected-for-java-records-when-parametersarenonnullbydefault-is-set-on-declaration/132442);
    // the nullable components are marked with the JSpecify @Nullable. The rule's own suggestion, the javax
    // annotation, would need a new dependency (AGENTS.md: no new dependency without the owner's approval). The cause,
    // a nullable value passed to a nullable component, cannot be removed; the defaults go through orDefault
    @SuppressWarnings("java:S4449")
    private static StoreResult<Signing> readSigning(ConfigurationTree tree) {
        var keySource = tree.string(SIGNING_KEY_SOURCE);
        if (!keySource.isOk()) {
            return retype(keySource);
        }
        var key = tree.string(SIGNING_KEY);
        if (!key.isOk()) {
            return retype(key);
        }
        var allowedSigners = tree.string(SIGNING_ALLOWED_SIGNERS);
        if (!allowedSigners.isOk()) {
            return retype(allowedSigners);
        }
        return StoreResult.ok(new Signing(orDefault(keySource.value(), Signing.DEFAULT_KEY_SOURCE),
                key.value(), allowedSigners.value()));
    }

    // S4449 does not reliably recognise the JSpecify @Nullable on record components, see readSigning; the cause, a
    // nullable value passed to the nullable component provider, cannot be removed without dropping the annotation
    @SuppressWarnings("java:S4449")
    private static StoreResult<Anchor> readAnchor(ConfigurationTree tree) {
        var provider = tree.string(ANCHOR_PROVIDER);
        if (!provider.isOk()) {
            return retype(provider);
        }
        String providerId = provider.value();
        if (providerId != null && (!RepositoryRegistry.ALIAS.matcher(providerId).matches()
                || StoreReferences.retainedCheckpoints().equals(StoreReferences.ANCHORING + providerId + "/"))) {
            // the id becomes part of the notes reference refs/notes/anchors/<id>, so it uses the alias alphabet; the id
            // checkpoints would keep its proofs below the kept checkpoints, whose repair deletes them
            return tree.malformed(ANCHOR_PROVIDER);
        }
        var versions = tree.bool(ANCHOR_VERSIONS);
        if (!versions.isOk()) {
            return retype(versions);
        }
        var checkpointInterval = boundedDuration(tree, ANCHOR_CHECKPOINT_INTERVAL);
        if (!checkpointInterval.isOk()) {
            return retype(checkpointInterval);
        }
        var retryInterval = boundedDuration(tree, ANCHOR_RETRY_INTERVAL);
        if (!retryInterval.isOk()) {
            return retype(retryInterval);
        }
        var signed = readSigned(tree);
        if (!signed.isOk()) {
            return retype(signed);
        }
        return StoreResult.ok(new Anchor(providerId, orDefault(versions.value(), true),
                orDefault(checkpointInterval.value(), Anchor.DEFAULT_CHECKPOINT_INTERVAL),
                orDefault(retryInterval.value(), Anchor.DEFAULT_RETRY_INTERVAL),
                Objects.requireNonNull(signed.value())));
    }

    // S4449 does not reliably recognise the JSpecify @Nullable on record components, see readSigning; the cause, a
    // nullable value passed to the nullable components keySource, key and allowedSigners, cannot be removed
    @SuppressWarnings("java:S4449")
    private static StoreResult<Anchor.Signed> readSigned(ConfigurationTree tree) {
        var keySource = tree.string(SIGNED_KEY_SOURCE);
        if (!keySource.isOk()) {
            return retype(keySource);
        }
        var key = tree.string(SIGNED_KEY);
        if (!key.isOk()) {
            return retype(key);
        }
        var allowedSigners = tree.string(SIGNED_ALLOWED_SIGNERS);
        if (!allowedSigners.isOk()) {
            return retype(allowedSigners);
        }
        var maxClockSkew = boundedDuration(tree, SIGNED_MAX_CLOCK_SKEW);
        if (!maxClockSkew.isOk()) {
            return retype(maxClockSkew);
        }
        return StoreResult.ok(new Anchor.Signed(keySource.value(), key.value(), allowedSigners.value(),
                orDefault(maxClockSkew.value(), Anchor.Signed.DEFAULT_MAX_CLOCK_SKEW)));
    }

    private static StoreResult<Directory> readDirectory(ConfigurationTree tree) {
        var personsProvider = tree.string(PERSONS_PROVIDER);
        if (!personsProvider.isOk()) {
            return retype(personsProvider);
        }
        return StoreResult.ok(new Directory(
                orDefault(personsProvider.value(), Directory.DEFAULT_PERSONS_PROVIDER)));
    }

    private static StoreResult<RepositoryRegistry> readRegistry(ConfigurationTree tree, RemotePolicy policy) {
        var sections = tree.sections(REPOSITORIES_KEY);
        if (!sections.isOk()) {
            return retype(sections);
        }
        List<StoreRepository> repositories = new ArrayList<>();
        for (ConfigurationTree section : orDefault(sections.value(), List.<ConfigurationTree>of())) {
            var repository = readRepository(section);
            if (!repository.isOk()) {
                return retype(repository);
            }
            repositories.add(Objects.requireNonNull(repository.value()));
        }
        return RepositoryRegistry.of(repositories, policy);
    }

    private static StoreResult<StoreRepository> readRepository(ConfigurationTree section) {
        Optional<StoreResult<StoreRepository>> unknown = section.unknownKey(REPOSITORY_KEYS, false);
        if (unknown.isPresent()) {
            return unknown.get();
        }
        var alias = required(section, ALIAS_KEY);
        if (!alias.isOk()) {
            return retype(alias);
        }
        var remote = required(section, REMOTE_KEY);
        if (!remote.isOk()) {
            return retype(remote);
        }
        var confidentiality = required(section, CONFIDENTIALITY_KEY);
        if (!confidentiality.isOk()) {
            return retype(confidentiality);
        }
        var retention = section.period(RETENTION_KEY);
        if (!retention.isOk()) {
            return retype(retention);
        }
        var path = section.text(PATH_KEY);
        if (!path.isOk()) {
            return retype(path);
        }
        var from = section.string(FROM_KEY);
        if (!from.isOk()) {
            return retype(from);
        }
        @Nullable LocalDate day = null;
        @Nullable String written = from.value();
        if (written != null) {
            try {
                day = LocalDate.parse(written);
            } catch (DateTimeParseException _) {
                return section.malformed(FROM_KEY);
            }
        }
        return StoreResult.ok(new StoreRepository(Objects.requireNonNull(alias.value()),
                Objects.requireNonNull(remote.value()), orDefault(path.value(), ""),
                Objects.requireNonNull(confidentiality.value()), retention.value(), day));
    }

    private static StoreResult<String> required(ConfigurationTree tree, String key) {
        var value = tree.string(key);
        if (value.isOk() && value.value() == null) {
            return tree.missing(key);
        }
        return value;
    }

    /**
     * The section {@code save}.
     *
     * @param maxAttempts the attempts of a save or of a push of notes ({@code save.max-attempts}), from 1 to
     *                    {@value #MAX_ATTEMPTS}
     * @since 0.1
     */
    public record Save(int maxAttempts) {

        /**
         * The largest number of attempts, {@value}: the upper bound of {@code save.max-attempts}, well above the 10
         * attempts GDR-NFR-2 needs, so that a misconfigured value cannot keep a save retrying without end.
         */
        public static final int MAX_ATTEMPTS = 100;

        /**
         * Checks the number of attempts.
         *
         * @param maxAttempts the attempts
         * @throws IllegalArgumentException if {@code maxAttempts} is less than 1 or greater than
         *                                  {@value #MAX_ATTEMPTS}
         */
        public Save {
            if (maxAttempts < 1) {
                throw new IllegalArgumentException("at least one attempt is required");
            }
            if (maxAttempts > MAX_ATTEMPTS) {
                throw new IllegalArgumentException("at most " + MAX_ATTEMPTS + " attempts are allowed");
            }
        }
    }

    /**
     * The section {@code drafts}.
     * <p>
     * {@link StoreConfiguration#from(Map, RemotePolicy)} accepts a {@code drafts.expiry} only when it is positive and
     * can be subtracted from the epoch in UTC without leaving the range of {@link OffsetDateTime}; any other period is
     * {@link StoreOutcome#MALFORMED} naming the key. The check covers the configured period, not every time the expiry
     * is later run with: {@link StoreWriter#expireDrafts} with a {@code now} from which the period cannot be subtracted
     * within that range, such as {@link Instant#MAX}, is {@link StoreOutcome#MALFORMED} with the detail
     * {@code now: out of range for drafts.expiry}, no draft deleted.
     *
     * @param expiry the period after which an unchanged draft is deleted ({@code drafts.expiry})
     * @since 0.1
     */
    public record Drafts(Period expiry) {

        /**
         * Checks that the expiry is present.
         *
         * @param expiry the expiry
         * @throws NullPointerException if {@code expiry} is {@code null}
         */
        public Drafts {
            Objects.requireNonNull(expiry, "expiry");
        }
    }

    /**
     * The section {@code fetch}.
     *
     * @param interval the interval of the periodic fetch ({@code fetch.interval})
     * @since 0.1
     */
    public record Fetch(Duration interval) {

        /**
         * Checks that the interval is present.
         *
         * @param interval the interval
         * @throws NullPointerException if {@code interval} is {@code null}
         */
        public Fetch {
            Objects.requireNonNull(interval, "interval");
        }
    }

    /**
     * The section {@code signing}: the commit-signing key.
     *
     * @param keySource      the id of the signing key source ({@code signing.key-source}), default
     *                       {@value #DEFAULT_KEY_SOURCE}
     * @param key            the key reference passed to the source ({@code signing.key}); {@code null} when absent
     * @param allowedSigners the allowed-signers file of the commit-signing keys ({@code signing.allowed-signers});
     *                       {@code null} when absent
     * @since 0.1
     */
    public record Signing(String keySource, @Nullable String key, @Nullable String allowedSigners) {

        /** The default id of the signing key source. */
        public static final String DEFAULT_KEY_SOURCE = "file";

        /**
         * Checks that the key source is present.
         *
         * @param keySource      the id of the key source
         * @param key            the key reference, or {@code null}
         * @param allowedSigners the allowed-signers file, or {@code null}
         * @throws NullPointerException if {@code keySource} is {@code null}
         */
        public Signing {
            Objects.requireNonNull(keySource, "keySource");
        }

        /**
         * Renders the section without the key reference (GDR-NFR-3), stating only whether one is set.
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "Signing[keySource=" + keySource + ", key=" + (key == null ? "absent" : "present")
                    + ", allowedSigners=" + allowedSigners + "]";
        }
    }

    /**
     * The section {@code anchor}.
     *
     * @param provider           the id of the active anchor provider ({@code anchor.provider}), of the form
     *                           {@code [a-z0-9-]+} and not {@code checkpoints} when read by
     *                           {@link StoreConfiguration#from(Map, RemotePolicy)};
     *                           {@code null} when none is active, so nothing is anchored
     * @param versions           whether the commit of every version is anchored ({@code anchor.versions}),
     *                           default {@code true}
     * @param checkpointInterval the interval between checkpoints ({@code anchor.checkpoint-interval}), default
     *                           {@code P1D}
     * @param retryInterval      the interval of the periodic due check and retry ({@code anchor.retry-interval}),
     *                           default {@code PT15M}
     * @param signed             the section {@code anchor.signed}
     * @since 0.1
     */
    public record Anchor(@Nullable String provider, boolean versions, Duration checkpointInterval,
    Duration retryInterval, Signed signed) {

        /** The default interval between checkpoints, {@code P1D}. */
        public static final Duration DEFAULT_CHECKPOINT_INTERVAL = Duration.ofDays(1);

        /** The default interval of the due check and retry, {@code PT15M}. */
        public static final Duration DEFAULT_RETRY_INTERVAL = Duration.ofMinutes(15);

        /**
         * Checks that the intervals and the section {@code signed} are present.
         *
         * @param provider           the id of the anchor provider, or {@code null}
         * @param versions           whether version commits are anchored
         * @param checkpointInterval the interval between checkpoints
         * @param retryInterval      the interval of the due check and retry
         * @param signed             the section {@code anchor.signed}
         * @throws NullPointerException if an interval or {@code signed} is {@code null}
         */
        public Anchor {
            Objects.requireNonNull(checkpointInterval, "checkpointInterval");
            Objects.requireNonNull(retryInterval, "retryInterval");
            Objects.requireNonNull(signed, "signed");
        }

        /**
         * The section {@code anchor.signed}: the anchor key of the provider {@code signed}, never the commit-signing
         * key.
         *
         * @param keySource      the id of the key source of the anchor key ({@code anchor.signed.key-source});
         *                       {@code null} when absent, then the default {@value Signing#DEFAULT_KEY_SOURCE}
         *                       applies
         * @param key            the key reference of the anchor key ({@code anchor.signed.key}); {@code null} when
         *                       absent
         * @param allowedSigners the allowed-signers file of the anchor keys
         *                       ({@code anchor.signed.allowed-signers}); {@code null} when absent
         * @param maxClockSkew   the largest delay of the provider's clock behind the commit time of a subject
         *                       ({@code anchor.signed.max-clock-skew}), default {@code PT5M}
         * @since 0.1
         */
        public record Signed(@Nullable String keySource, @Nullable String key, @Nullable String allowedSigners,
        Duration maxClockSkew) {

            /** The default largest clock delay, {@code PT5M}. */
            public static final Duration DEFAULT_MAX_CLOCK_SKEW = Duration.ofMinutes(5);

            /**
             * Checks that the largest clock delay is present.
             *
             * @param keySource      the id of the key source, or {@code null}
             * @param key            the key reference, or {@code null}
             * @param allowedSigners the allowed-signers file, or {@code null}
             * @param maxClockSkew   the largest clock delay
             * @throws NullPointerException if {@code maxClockSkew} is {@code null}
             */
            public Signed {
                Objects.requireNonNull(maxClockSkew, "maxClockSkew");
            }

            /**
             * Renders the section without the key reference (GDR-NFR-3), stating only whether one is set.
             *
             * @return the rendering
             */
            @Override
            public String toString() {
                return "Signed[keySource=" + keySource + ", key=" + (key == null ? "absent" : "present")
                        + ", allowedSigners=" + allowedSigners + ", maxClockSkew=" + maxClockSkew + "]";
            }
        }
    }

    /**
     * The section {@code directory}.
     *
     * @param personsProvider the id of the active person directory ({@code directory.persons.provider}), default
     *                        {@value #DEFAULT_PERSONS_PROVIDER}
     * @since 0.1
     */
    public record Directory(String personsProvider) {

        /** The default id of the person directory. */
        public static final String DEFAULT_PERSONS_PROVIDER = "git";

        /**
         * Checks that the provider id is present.
         *
         * @param personsProvider the id of the person directory
         * @throws NullPointerException if {@code personsProvider} is {@code null}
         */
        public Directory {
            Objects.requireNonNull(personsProvider, "personsProvider");
        }
    }

    /**
     * The section {@code commit}: the identity fields of the commits {@code git-store} writes.
     *
     * @param email            whether author and committer of every commit {@code git-store} writes carry an e-mail
     *                         address ({@code commit.email}), default {@value #DEFAULT_EMAIL}; {@code false} keeps both
     *                         e-mail fields empty, so that no address reaches the history (GDR-NFR-3)
     * @param requiredTrailers the keys of the trailers every save and version commit must carry
     *                         ({@code commit.required-trailers}), in configuration order, default none; the
     *                         {@link Attestation} of a save or finalize that lacks one ends it as
     *                         {@link StoreOutcome#MALFORMED} before anything is written. Only the presence of a key is
     *                         checked; what its value means is the application's convention
     * @since 0.1
     */
    public record Commit(boolean email, List<String> requiredTrailers) {

        /** The default of {@code commit.email}: no e-mail address in a commit. */
        public static final boolean DEFAULT_EMAIL = false;

        /**
         * Copies the required keys immutably.
         *
         * @param email            whether commits carry an e-mail address
         * @param requiredTrailers the required trailer keys
         * @throws NullPointerException if {@code requiredTrailers} or one of its keys is {@code null}
         */
        public Commit {
            requiredTrailers = List.copyOf(Objects.requireNonNull(requiredTrailers, "requiredTrailers"));
        }
    }

    /**
     * The section {@code store.binaries}: the binary content of the store (GDR-STORE-27). The key carries the prefix
     * {@code store.}, unlike the other keys of the store, as the owner decided.
     * <p>
     * {@code store.binaries.max-size} bounds every upload, checked against the declared length before a byte is read,
     * and every open of a file as a stream ({@link de.cuioss.git.document.store.Binaries#upload},
     * {@link de.cuioss.git.document.store.Binaries#open}). The configuration sets no upper bound of its own; the bound
     * below it is that of {@code git-core}: {@link de.cuioss.git.document.core.BlobStreams} refuses a declared length
     * above {@link de.cuioss.git.document.core.BlobStreams#MAX_BLOB_BYTES} ({@code Integer.MAX_VALUE - 8}, the cap of
     * the JGit 8.0.0 pack parser), whatever the configured size. A kind of document or a use lowers the limit for its own
     * uploads and never raises it
     * ({@link de.cuioss.git.document.store.Binaries#upload(java.io.InputStream, long, long, BinaryCheck)}).
     *
     * @param maxSize the largest binary in bytes ({@code store.binaries.max-size}), default
     *                {@value #DEFAULT_MAX_SIZE} (16 MiB); positive
     * @since 0.1
     */
    public record Binaries(long maxSize) {

        /** The default of {@code store.binaries.max-size}: 16 MiB. */
        public static final long DEFAULT_MAX_SIZE = 16L * 1024 * 1024;

        /**
         * Checks the size.
         *
         * @param maxSize the largest binary in bytes
         * @throws IllegalArgumentException if {@code maxSize} is less than 1
         */
        public Binaries {
            if (maxSize < 1) {
                throw new IllegalArgumentException("maxSize must be positive");
            }
        }
    }
}
