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

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.store.CommitListener;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The person directory {@value #PROVIDER_ID} (GDR-DIR-2), the default provider of the {@link PersonDirectory} of
 * {@code git-store}, with the resolution of a pseudonym to its entry and of a role in a team to its holders (GDR-DIR-4).
 * This version implements the read side; the write operations follow in PLAN-16 (GDR-DIR-3, GDR-DIR-6, GDR-DIR-7).
 * <p>
 * An application builds the provider with {@link #from(Map)} from the section {@code directory} of the shared
 * configuration map, passes it to {@code StoreProviders.select} as a candidate, where
 * {@code directory.persons.provider = git} selects it, and attaches it with {@link #attach(StoreWriter, Repository)}
 * to the writer of the persons' repository ({@code directory.persons.repository}, default {@code directory.repository})
 * and the JGit repository of its bare clone. The provider reads the entries {@code persons/<pseudonym>.yaml} and
 * {@code erasures.yaml} of the tip of {@code main} at the attach and again whenever the store delivers a new commit of
 * {@code main}, after a save, release or fetch, through a {@link CommitListener}; a rewind or deletion of {@code main}
 * delivers none and leaves the published value until the next commit. Each read is published whole as an immutable index, and a read that fails
 * keeps the previous index ({@code GIT_DIRECTORY-102}). The instance {@link java.util.ServiceLoader} creates through
 * the public no-argument constructor is unconfigured and cannot be attached.
 * <p>
 * Before the attach every read answers {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED}. The
 * write operations {@code save}, {@code saveUnbound}, {@code unbound}, {@code bind} and {@code erase} answer
 * {@link StoreOutcome#REFUSED} with a detail naming the operation and PLAN-16, and write nothing. No detail, log or
 * rendering names a name, an authority, a subject or a subject hash (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class GitPersonDirectory implements PersonDirectory {

    /** The id of the provider, the value of {@code directory.persons.provider} that selects it. */
    public static final String PROVIDER_ID = "git";

    /** The detail of a read before {@link #attach(StoreWriter, Repository)}. */
    public static final String NOT_ATTACHED = Catalogs.NOT_ATTACHED;

    /** The detail of an attach of the unconfigured instance. */
    static final String NOT_CONFIGURED = "directory: not configured";

    /** The detail of a pseudonym outside the form. */
    static final String NOT_A_PSEUDONYM = "pseudonym: not of the form p-<26 Crockford base32 characters>";

    /** The detail of a pseudonym without an entry. */
    static final String NO_ENTRY = "pseudonym: no entry";

    /** The detail of a blank team or role. */
    static final String BLANK_MEMBERSHIP = "membership: a blank team or role";

    /** The detail of a write operation, after the name of the operation. */
    static final String WRITE_REFUSED = ": the write side of the person directory git follows in PLAN-16";

    private static final CuiLogger LOGGER = new CuiLogger(GitPersonDirectory.class);

    /** What a failed read is logged as. */
    private static final String WHAT = "person directory";

    /** The name of the pseudonym argument, for its null check. */
    private static final String PSEUDONYM_ARGUMENT = "pseudonym";

    private final @Nullable DirectoryConfiguration configuration;

    /** The source of a new pseudonym held in memory. */
    private final Supplier<String> newPseudonym;

    /** The pseudonyms held in memory for pairs without a bound entry, by subject hash. */
    private final Map<String, String> heldInMemory = new ConcurrentHashMap<>();

    /** The published index, holding {@code null} until attached; a read is published whole. */
    private final AtomicReference<@Nullable PersonIndex> index = new AtomicReference<>();

    /**
     * Runs in {@link #attach(StoreWriter, Repository)} between the subscription and the first read; nothing outside a
     * test, which uses it to move {@code main} in that window.
     */
    private final Runnable afterSubscribe;

    /** The clone the directory reads; {@code null} until attached. */
    private @Nullable Repository clone;

    /**
     * Creates the unconfigured instance {@link java.util.ServiceLoader} needs: every read answers
     * {@link StoreOutcome#UNAVAILABLE} and {@link #attach(StoreWriter, Repository)} refuses it. Use {@link #from(Map)}
     * for a configured provider.
     */
    public GitPersonDirectory() {
        this.configuration = null;
        this.newPseudonym = new Pseudonyms()::next;
        this.afterSubscribe = GitPersonDirectory::nothingAfterSubscribe;
    }

    private GitPersonDirectory(DirectoryConfiguration configuration, Supplier<String> newPseudonym,
            Runnable afterSubscribe) {
        this.configuration = configuration;
        this.newPseudonym = newPseudonym;
        this.afterSubscribe = afterSubscribe;
    }

    /** The default of {@link #afterSubscribe}: nothing runs between the subscription and the first read. */
    private static void nothingAfterSubscribe() {
        // outside a test nothing runs in the window between the subscription and the first read
    }

    /**
     * Builds the provider from the configuration, unattached.
     *
     * @param tree the root of the configuration, nested maps keyed by segment, as handed to
     *             {@code StoreConfiguration.from}
     * @return {@link DirectoryOutcome#OK} with the provider, or the passed-on {@link StoreOutcome#MALFORMED} naming the
     *         key path and the rule, never a value
     * @throws NullPointerException if {@code tree} is {@code null}
     */
    public static DirectoryResult<GitPersonDirectory> from(Map<String, ?> tree) {
        return from(tree, new Pseudonyms()::next);
    }

    /**
     * Builds the provider from the configuration, unattached, with the source of its new pseudonyms.
     *
     * @param tree         the root of the configuration
     * @param newPseudonym the source of a new pseudonym held in memory
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<GitPersonDirectory> from(Map<String, ?> tree, Supplier<String> newPseudonym) {
        return from(tree, newPseudonym, GitPersonDirectory::nothingAfterSubscribe);
    }

    /**
     * Builds the provider from the configuration, unattached, with the source of its new pseudonyms and what runs in
     * {@link #attach(StoreWriter, Repository)} between the subscription and the first read; the seam of a test that
     * moves {@code main} in that window.
     *
     * @param tree           the root of the configuration
     * @param newPseudonym   the source of a new pseudonym held in memory
     * @param afterSubscribe what runs after the subscription and before the first read of an attach
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<GitPersonDirectory> from(Map<String, ?> tree, Supplier<String> newPseudonym,
            Runnable afterSubscribe) {
        Objects.requireNonNull(newPseudonym, "newPseudonym");
        Objects.requireNonNull(afterSubscribe, "afterSubscribe");
        StoreResult<DirectoryConfiguration> configuration = DirectoryConfiguration.from(tree);
        if (!configuration.isOk()) {
            return DirectoryResult.passOn(configuration);
        }
        return DirectoryResult.ok(new GitPersonDirectory(Objects.requireNonNull(configuration.value()), newPseudonym,
                afterSubscribe));
    }

    /**
     * Attaches the provider to the writer of the persons' repository: reads the tip of {@code main} of its clone once,
     * publishes the entries, and subscribes to {@code main} so that every new commit of {@code main} the store delivers
     * after a fetch, save or release reads them again. A move of {@code main} that delivers no commit, a rewind or a
     * deletion, does not refresh, so the published entries stay until the next commit of {@code main}.
     *
     * @param writer the writer of the repository {@code directory.persons.repository} names
     * @param clone  the JGit repository of the writer's bare clone
     * @return {@link DirectoryOutcome#OK} with the subscription, for the caller to close; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail {@value #NOT_CONFIGURED} for the unconfigured instance; the
     *         passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@code directory.persons.repository: another repository} for a writer of another alias; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail {@code directory: already attached} for a second call; or the
     *         passed-on outcome of the first read, for example {@link GitOutcome#FAILED} naming the exception class, an
     *         unchecked failure of the first read included; nothing is subscribed then, no index stays published and
     *         a later attach is possible
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<CommitListener.Subscription> attach(StoreWriter writer, Repository clone) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(clone, "clone");
        DirectoryConfiguration section = configuration;
        if (section == null) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, NOT_CONFIGURED));
        }
        if (!section.personsRepository().equals(writer.alias())) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DirectoryConfiguration.KEY_PERSONS_REPOSITORY + ": another repository"));
        }
        synchronized (this) {
            if (this.clone != null) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, "directory: already attached"));
            }
            this.clone = clone;
        }
        CommitListener.Subscription subscription = writer.subscribe(MainTip.MAIN, (branch, commitId) -> refresh());
        StoreResult<PersonIndex> first = firstRead();
        if (!first.isOk()) {
            // a commit of main between the subscription and the failed first read may have published an index: a
            // failed attachment leaves no published state
            rollBack(subscription);
            return DirectoryResult.passOn(first);
        }
        return DirectoryResult.ok(subscription);
    }

    /**
     * Runs what a test put between the subscription and the first read, then the first read; an unchecked failure is
     * the failed result of the read, so that {@link #attach(StoreWriter, Repository)} rolls back and never throws.
     */
    private StoreResult<PersonIndex> firstRead() {
        try {
            afterSubscribe.run();
            return load();
        } catch (RuntimeException e) {
            return unexpected(e);
        }
    }

    /** Closes the subscription of a failed attachment and resets the clone and the published index. */
    private void rollBack(CommitListener.Subscription subscription) {
        subscription.close();
        synchronized (this) {
            this.clone = null;
            this.index.set(null);
        }
    }

    /** The failed result of an unchecked failure of a read: the class name of the failure, never its text. */
    private static StoreResult<PersonIndex> unexpected(RuntimeException failure) {
        return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, WHAT + ": " + failure.getClass().getSimpleName()));
    }

    /**
     * Reads the entries again after a commit of {@code main}; a failure, an unchecked one included, keeps the previous
     * index and is logged.
     */
    private void refresh() {
        StoreResult<PersonIndex> read;
        try {
            read = load();
        } catch (RuntimeException e) {
            read = unexpected(e);
        }
        if (!read.isOk()) {
            LOGGER.warn(GitDirectoryLogMessages.WARN.LOAD_FAILED, personsRepository(), WHAT, read.detail());
        }
    }

    /**
     * Reads the tip of {@code main} and publishes the entries when the tip differs from the published one; the reads of
     * one instance never overlap. A pseudonym held in memory for a subject hash that an entry now holds is dropped.
     */
    private synchronized StoreResult<PersonIndex> load() {
        Repository repository = clone;
        if (repository == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        StoreResult<MainTip> tip = MainTip.read(repository);
        if (!tip.isOk()) {
            return new StoreResult<>(tip.outcome(), null, tip.detail());
        }
        MainTip read = Objects.requireNonNull(tip.value());
        PersonIndex current = index.get();
        if (current != null && Objects.equals(current.commitId(), read.commitId())) {
            return StoreResult.ok(current);
        }
        PersonIndex loaded;
        try {
            loaded = PersonIndex.read(read, personsRepository());
        } catch (IOException e) {
            return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, WHAT + ": " + e.getClass().getSimpleName()));
        }
        index.set(loaded);
        heldInMemory.keySet().removeIf(loaded::holdsSubjectHash);
        LOGGER.info(GitDirectoryLogMessages.INFO.PERSONS_LOADED, personsRepository(), loaded.commitId(),
                loaded.entryCount(), loaded.erasedCount());
        return StoreResult.ok(loaded);
    }

    /** The alias of the persons' repository; only called on a configured instance. */
    private String personsRepository() {
        return Objects.requireNonNull(configuration).personsRepository();
    }

    @Override
    public String id() {
        return PROVIDER_ID;
    }

    /**
     * Returns the pseudonym of an authority and a subject: that of the bound entry holding their subject hash, or else a
     * new pseudonym held in memory only, the same one for every call with the pair until an entry holds its subject
     * hash. An entry bound while the call runs wins: a held pseudonym is never returned for a pair whose entry the
     * index read after the held lookup holds.
     *
     * @param authority the authority the subject belongs to, without a line feed
     * @param subject   the subject within that authority
     * @return {@link StoreOutcome#OK} with the pseudonym; {@link StoreOutcome#MALFORMED} with the detail
     *         {@code authority: contains a line feed}, or for an authority or a subject that contains an unpaired
     *         surrogate; {@link StoreOutcome#UNAVAILABLE} with the detail
     *         {@value #NOT_ATTACHED} before {@link #attach(StoreWriter, Repository)}
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<String> pseudonym(String authority, String subject) {
        Objects.requireNonNull(authority, "authority");
        Objects.requireNonNull(subject, "subject");
        PersonIndex current = index.get();
        if (current == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        StoreResult<String> hash = SubjectHash.of(authority, subject);
        if (!hash.isOk()) {
            return hash;
        }
        String subjectHash = Objects.requireNonNull(hash.value());
        Optional<String> bound = current.pseudonymOf(subjectHash);
        if (bound.isPresent()) {
            return StoreResult.ok(bound.get());
        }
        String held = heldInMemory.get(subjectHash);
        if (held == null) {
            String created = newPseudonym.get();
            String raced = heldInMemory.putIfAbsent(subjectHash, created);
            held = raced == null ? created : raced;
        }
        // an index published meanwhile may bind the pair: decide against the index read after the held lookup, so the
        // bound entry always wins and the held pseudonym it replaces is dropped
        // a failed attach running meanwhile resets the index: the instance then answers as an unattached one
        PersonIndex latest = index.get();
        if (latest == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        Optional<String> boundMeanwhile = latest.pseudonymOf(subjectHash);
        if (boundMeanwhile.isPresent()) {
            heldInMemory.remove(subjectHash, held);
            return StoreResult.ok(boundMeanwhile.get());
        }
        return StoreResult.ok(held);
    }

    /**
     * Returns the entry of a pseudonym (GDR-DIR-4): the member, bound or unbound, or the former member with the
     * memberships {@code erasures.yaml} records.
     *
     * @param pseudonym the pseudonym
     * @return {@link StoreOutcome#OK} with the entry; {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #NOT_A_PSEUDONYM}; the passed-on {@link GitOutcome#NOT_FOUND} with the detail {@value #NO_ENTRY};
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository)}
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    @Override
    public StoreResult<PersonEntry> entry(String pseudonym) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        PersonIndex current = index.get();
        if (current == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        if (!Pseudonyms.isValid(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM);
        }
        Optional<PersonEntry> entry = current.entry(pseudonym);
        if (entry.isEmpty()) {
            return StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, NO_ENTRY));
        }
        return StoreResult.ok(entry.get());
    }

    /**
     * Returns the pseudonyms of the current entries holding a role in a team (GDR-DIR-4), former members excluded.
     *
     * @param team the team, as the entries record it
     * @param role the role, as the entries record it
     * @return {@link StoreOutcome#OK} with the pseudonyms in ascending order, possibly empty;
     *         {@link StoreOutcome#MALFORMED} with the detail {@value #BLANK_MEMBERSHIP}; {@link StoreOutcome#UNAVAILABLE}
     *         with the detail {@value #NOT_ATTACHED} before {@link #attach(StoreWriter, Repository)}
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<List<String>> holders(String team, String role) {
        Objects.requireNonNull(team, "team");
        Objects.requireNonNull(role, "role");
        PersonIndex current = index.get();
        if (current == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        if (team.isBlank() || role.isBlank()) {
            return StoreResult.of(StoreOutcome.MALFORMED, BLANK_MEMBERSHIP);
        }
        return StoreResult.ok(current.holders(new Membership(team, role)));
    }

    /**
     * Refuses to save an entry: the write side follows in PLAN-16 (GDR-DIR-3).
     *
     * @param entry the entry
     * @return {@link StoreOutcome#REFUSED} with a detail naming the operation and PLAN-16; nothing is written
     * @throws NullPointerException if {@code entry} is {@code null}
     */
    @Override
    public StoreResult<PersonEntry.Member> save(PersonEntry.Member entry) {
        Objects.requireNonNull(entry, "entry");
        return refused("save");
    }

    /**
     * Refuses to save an unbound entry: the write side follows in PLAN-16 (GDR-DIR-7).
     *
     * @param name        the name of the person
     * @param memberships the memberships
     * @return {@link StoreOutcome#REFUSED} with a detail naming the operation and PLAN-16; nothing is written
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<String> saveUnbound(String name, Set<Membership> memberships) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(memberships, "memberships");
        return refused("saveUnbound");
    }

    /**
     * Refuses to list the unbound entries: the binding candidates follow in PLAN-16 (GDR-DIR-3).
     *
     * @param memberships the memberships
     * @return {@link StoreOutcome#REFUSED} with a detail naming the operation and PLAN-16
     * @throws NullPointerException if {@code memberships} is {@code null}
     */
    @Override
    public StoreResult<List<PersonEntry.Member>> unbound(Set<Membership> memberships) {
        Objects.requireNonNull(memberships, "memberships");
        return refused("unbound");
    }

    /**
     * Refuses to bind an entry: the write side follows in PLAN-16 (GDR-DIR-3).
     *
     * @param pseudonym the pseudonym of the unbound entry
     * @param authority the authority the subject belongs to
     * @param subject   the subject within that authority
     * @return {@link StoreOutcome#REFUSED} with a detail naming the operation and PLAN-16; nothing is written
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<String> bind(String pseudonym, String authority, String subject) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(authority, "authority");
        Objects.requireNonNull(subject, "subject");
        return refused("bind");
    }

    /**
     * Refuses to erase a person: the write side follows in PLAN-16 (GDR-DIR-6).
     *
     * @param pseudonym the pseudonym
     * @return {@link StoreOutcome#REFUSED} with a detail naming the operation and PLAN-16; nothing is written
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    @Override
    public StoreResult<String> erase(String pseudonym) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        return refused("erase");
    }

    private static <V> StoreResult<V> refused(String operation) {
        return StoreResult.of(StoreOutcome.REFUSED, operation + WRITE_REFUSED);
    }

    /**
     * Renders the id, the alias of the persons' repository and the published index, never an entry.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        DirectoryConfiguration section = configuration;
        return "GitPersonDirectory[id=" + PROVIDER_ID + ", repository="
                + (section == null ? "unconfigured" : section.personsRepository()) + ", index=" + index.get() + "]";
    }
}
