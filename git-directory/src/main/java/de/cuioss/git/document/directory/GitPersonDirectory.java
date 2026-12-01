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
 * {@code main}, through a {@link CommitListener}; each read is published whole as an immutable index and reuses what the
 * previous index parsed of every unchanged file. A read that fails, a tip with more than
 * {@value PersonIndex#MAX_ENTRY_FILES} entry files included, marks the directory stale and is logged
 * ({@code GIT_DIRECTORY-102}): while stale every read answers {@link StoreOutcome#UNAVAILABLE} with the detail
 * {@value #STALE} and no data of the previous index is served; the previous index is kept only for the reuse by the next
 * read, and the next commit of {@code main} whose read succeeds clears the mark. Closing the subscription {@code attach}
 * returns detaches the provider, so it can be attached again. The instance {@link java.util.ServiceLoader} creates
 * through the public no-argument constructor is unconfigured and cannot be attached.
 * <p>
 * At most {@value #MAX_HELD_IN_MEMORY} pseudonyms are held in memory for pairs without a bound entry;
 * {@link #drop(String, String)} releases one.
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

    /** The detail of a read after the last read of {@code main} failed. */
    public static final String STALE = Catalogs.STALE;

    /** The most pseudonyms held in memory at once. */
    static final int MAX_HELD_IN_MEMORY = 10_000;

    /** The detail of a pseudonym that would be held beyond {@value #MAX_HELD_IN_MEMORY}. */
    static final String TOO_MANY_HELD = "pseudonym: too many held in memory";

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

    /** The published state, holding {@code null} until attached; a read is published whole. */
    private final AtomicReference<@Nullable Published> state = new AtomicReference<>();

    /** The subscription of the current attachment; {@code null} until attached. */
    private @Nullable Attachment attachment;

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
     * <p>
     * Closing the returned subscription ends the reads, removes the published entries, so that every read is
     * {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} again, and allows a new attach. The
     * provider does not check that {@code clone} is the writer's own clone: {@code git-store} offers no accessor for it,
     * so passing the writer's clone is the caller's obligation.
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
        var subscription = new Attachment(writer.subscribe(MainTip.MAIN, (branch, commitId) -> refresh()));
        synchronized (this) {
            this.attachment = subscription;
        }
        StoreResult<PersonIndex> first = firstRead();
        if (!first.isOk()) {
            // a commit of main between the subscription and the failed first read may have published an index: a
            // failed attachment leaves no published state
            subscription.close();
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

    /** Resets the clone and the published state when an attachment is still the current one. */
    private synchronized void detach(Attachment ended) {
        if (attachment == ended) {
            attachment = null;
            clone = null;
            state.set(null);
        }
    }

    /** The failed result of an unchecked failure of a read: the class name of the failure, never its text. */
    private static StoreResult<PersonIndex> unexpected(RuntimeException failure) {
        return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, WHAT + ": " + failure.getClass().getSimpleName()));
    }

    /**
     * Reads the entries again after a commit of {@code main}; a failure, an unchecked one included, marks the directory
     * stale and is logged. Package-private as the seam of a test that reads a tip of the clone no fetch delivers.
     */
    void refresh() {
        StoreResult<PersonIndex> read;
        try {
            read = load();
        } catch (RuntimeException e) {
            read = unexpected(e);
        }
        if (!read.isOk() && markStale()) {
            LOGGER.warn(GitDirectoryLogMessages.WARN.LOAD_FAILED, personsRepository(), WHAT, read.detail());
        }
    }

    /**
     * Marks the published index stale, keeping it for the reuse by the next read.
     *
     * @return whether the provider is attached and was marked; a detached instance marks nothing
     */
    private synchronized boolean markStale() {
        if (clone == null) {
            return false;
        }
        Published current = state.get();
        if (current != null) {
            state.set(new Published(current.index(), true));
        }
        return true;
    }

    /**
     * Reads the tip of {@code main} and publishes the entries when the tip differs from the published one or the
     * directory is stale; the reads of one instance never overlap. A pseudonym held in memory for a subject hash that an
     * entry now holds is dropped.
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
        Published current = state.get();
        PersonIndex previous = current == null ? null : current.index();
        if (current != null && !current.stale() && Objects.equals(current.index().commitId(), read.commitId())) {
            return StoreResult.ok(current.index());
        }
        StoreResult<PersonIndex> indexed;
        try {
            indexed = PersonIndex.read(read, personsRepository(), previous);
        } catch (IOException e) {
            return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, WHAT + ": " + e.getClass().getSimpleName()));
        }
        if (!indexed.isOk()) {
            return indexed;
        }
        PersonIndex loaded = Objects.requireNonNull(indexed.value());
        state.set(new Published(loaded, false));
        heldInMemory.keySet().removeIf(loaded::holdsSubjectHash);
        LOGGER.info(GitDirectoryLogMessages.INFO.PERSONS_LOADED, personsRepository(), loaded.commitId(),
                loaded.entryCount(), loaded.erasedCount());
        return StoreResult.ok(loaded);
    }

    /**
     * The result of a read of a published state that serves no data: before the attach, or while stale.
     *
     * @param current the state the read took
     * @return {@link StoreOutcome#UNAVAILABLE} with {@value #NOT_ATTACHED} or {@value #STALE}, or {@code null} when the
     *         state serves its index
     */
    private static <V> @Nullable StoreResult<V> unavailable(@Nullable Published current) {
        if (current == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        return current.stale() ? StoreResult.of(StoreOutcome.UNAVAILABLE, STALE) : null;
    }

    /**
     * Returns the published index, stale or not; the seam of a test that checks the reuse of an entry.
     *
     * @return the index, or {@code null} before the attach
     */
    @Nullable
    PersonIndex index() {
        Published current = state.get();
        return current == null ? null : current.index();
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
     *         surrogate; {@link StoreOutcome#REFUSED} with the detail {@value #TOO_MANY_HELD} when a new pseudonym
     *         would be held beyond {@value #MAX_HELD_IN_MEMORY}; {@link StoreOutcome#UNAVAILABLE} with the detail
     *         {@value #NOT_ATTACHED} before {@link #attach(StoreWriter, Repository)}, or with the detail
     *         {@value #STALE} after a failed read
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<String> pseudonym(String authority, String subject) {
        Objects.requireNonNull(authority, "authority");
        Objects.requireNonNull(subject, "subject");
        Published current = state.get();
        StoreResult<String> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        StoreResult<String> hash = SubjectHash.of(authority, subject);
        if (!hash.isOk()) {
            return hash;
        }
        String subjectHash = Objects.requireNonNull(hash.value());
        Optional<String> bound = Objects.requireNonNull(current).index().pseudonymOf(subjectHash);
        if (bound.isPresent()) {
            return StoreResult.ok(bound.get());
        }
        String held = held(subjectHash);
        if (held == null) {
            return StoreResult.of(StoreOutcome.REFUSED, TOO_MANY_HELD);
        }
        // an index published meanwhile may bind the pair: decide against the index read after the held lookup, so the
        // bound entry always wins and the held pseudonym it replaces is dropped
        // a failed attach or a failed read running meanwhile: the instance then answers as an unattached or stale one
        Published latest = state.get();
        StoreResult<String> unavailableMeanwhile = unavailable(latest);
        if (unavailableMeanwhile != null) {
            return unavailableMeanwhile;
        }
        Optional<String> boundMeanwhile = Objects.requireNonNull(latest).index().pseudonymOf(subjectHash);
        if (boundMeanwhile.isPresent()) {
            heldInMemory.remove(subjectHash, held);
            return StoreResult.ok(boundMeanwhile.get());
        }
        return StoreResult.ok(held);
    }

    /**
     * Returns the pseudonym held in memory for a subject hash, holding a new one when there is none and the ceiling
     * allows it.
     *
     * @return the held pseudonym, or {@code null} when a new one would exceed {@value #MAX_HELD_IN_MEMORY}
     */
    private @Nullable String held(String subjectHash) {
        String held = heldInMemory.get(subjectHash);
        if (held != null) {
            return held;
        }
        synchronized (heldInMemory) {
            held = heldInMemory.get(subjectHash);
            if (held == null) {
                if (heldInMemory.size() >= MAX_HELD_IN_MEMORY) {
                    return null;
                }
                held = newPseudonym.get();
                heldInMemory.put(subjectHash, held);
            }
            return held;
        }
    }

    /**
     * Releases the pseudonym held in memory for an authority and a subject, for example when the application ends the
     * first login of the pair without an entry; a later {@link #pseudonym(String, String)} of the pair holds a new one.
     * A bound entry is not touched.
     *
     * @param authority the authority the subject belongs to, without a line feed
     * @param subject   the subject within that authority
     * @return {@link StoreOutcome#OK} with whether a held pseudonym was released; {@link StoreOutcome#MALFORMED} as
     *         {@link #pseudonym(String, String)} answers it
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoreResult<Boolean> drop(String authority, String subject) {
        Objects.requireNonNull(authority, "authority");
        Objects.requireNonNull(subject, "subject");
        StoreResult<String> hash = SubjectHash.of(authority, subject);
        if (!hash.isOk()) {
            return new StoreResult<>(hash.outcome(), null, hash.detail());
        }
        return StoreResult.ok(heldInMemory.remove(Objects.requireNonNull(hash.value())) != null);
    }

    /**
     * Returns the entry of a pseudonym (GDR-DIR-4): the member, bound or unbound, or the former member with the
     * memberships {@code erasures.yaml} records.
     *
     * @param pseudonym the pseudonym
     * @return {@link StoreOutcome#OK} with the entry; {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #NOT_A_PSEUDONYM}; the passed-on {@link GitOutcome#NOT_FOUND} with the detail {@value #NO_ENTRY};
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository)}, or with the detail {@value #STALE} after a failed read
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    @Override
    public StoreResult<PersonEntry> entry(String pseudonym) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Published current = state.get();
        StoreResult<PersonEntry> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        if (!Pseudonyms.isValid(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM);
        }
        Optional<PersonEntry> entry = Objects.requireNonNull(current).index().entry(pseudonym);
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
     *         with the detail {@value #NOT_ATTACHED} before {@link #attach(StoreWriter, Repository)}, or with the
     *         detail {@value #STALE} after a failed read
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<List<String>> holders(String team, String role) {
        Objects.requireNonNull(team, "team");
        Objects.requireNonNull(role, "role");
        Published current = state.get();
        StoreResult<List<String>> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        if (team.isBlank() || role.isBlank()) {
            return StoreResult.of(StoreOutcome.MALFORMED, BLANK_MEMBERSHIP);
        }
        return StoreResult.ok(Objects.requireNonNull(current).index().holders(new Membership(team, role)));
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
        Published current = state.get();
        return "GitPersonDirectory[id=" + PROVIDER_ID + ", repository="
                + (section == null ? "unconfigured" : section.personsRepository()) + ", index="
                + (current == null ? null : current.index()) + ", stale=" + (current != null && current.stale()) + "]";
    }

    /** A published index and whether the last read failed since. */
    private record Published(PersonIndex index, boolean stale) {
    }

    /** The subscription of one attachment: closing it closes the store's subscription and detaches the provider. */
    private final class Attachment implements CommitListener.Subscription {

        private final CommitListener.Subscription subscription;

        Attachment(CommitListener.Subscription subscription) {
            this.subscription = subscription;
        }

        @Override
        public void close() {
            subscription.close();
            detach(this);
        }
    }
}
