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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.BinaryContent;
import de.cuioss.git.document.store.BinaryRef;
import de.cuioss.git.document.store.Caller;
import de.cuioss.git.document.store.CommitListener;
import de.cuioss.git.document.store.DocumentKey;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The person directory {@value #PROVIDER_ID} (GDR-DIR-2), the default provider of the {@link PersonDirectory} of
 * {@code git-store}, with the resolution of a pseudonym to its entry (GDR-DIR-4), the person search (GDR-DIR-13):
 * {@link #find(PersonQuery)}, which answers the holders of a role in a team, the persons holding a tag, the unbound
 * entries and the entries due for their confirmation as criteria of one query record,
 * and the first login with its binding (GDR-DIR-3): {@link #login(String, String)},
 * {@link #create} and {@link #bind(String, String, String, String, Set, List, Attestation)}, and the prefilled entries
 * (GDR-DIR-7): {@link #saveUnbound(Caller, Attestation, String, Set, List)} and
 * {@link #save(Caller, Attestation, PersonEntry.Member)}, the periodic confirmation (GDR-DIR-5):
 * {@link #confirmationDueBefore()},
 * {@link #confirm(String, Caller, Attestation)}, {@link #confirm(String, Caller, Attestation, List)}, which confirms
 * the contacts as well, and {@link #confirm(String, Caller, Attestation, List, List)}, which confirms the contacts and
 * the tags, the change of the name and the memberships of a bound entry (GDR-DIR-2):
 * {@link #saveNameAndMemberships(Caller, Attestation, String, String, Set)} and
 * {@link #saveNameAndMemberships(Caller, Attestation, String, String, Set, List)}, which sets the tags as well, the
 * change of its contacts (GDR-DIR-16):
 * {@link #saveContacts(Caller, Attestation, String, List)}, the change of its tags (GDR-DIR-12):
 * {@link #saveTags(Caller, Attestation, String, List)}, the profile image (GDR-DIR-17):
 * {@link #saveImage(Caller, Attestation, String, InputStream, long)}, {@link #removeImage(Caller, Attestation, String)}
 * and its read {@link #image(String)}, the change of the initials (GDR-DIR-18):
 * {@link #saveInitials(Caller, Attestation, String, String)}, and the erasure (GDR-DIR-6):
 * {@link #erase(String, Caller, Attestation)}. Every write is an attested method of this class that saves
 * onto {@code main} of the persons' repository through the attached writer, which takes the {@link Caller} and resolves
 * the author pseudonym through its active person directory: the pair of the first login, without an address, for a
 * first login, the administrator for a prefilled entry and an erasure, and the person or an administrator for a
 * confirmation, the name and the memberships, the contacts and the tags of a bound entry, the image and the initials,
 * one write of the instance at a
 * time; after a save the published index is read again, so the next resolution returns the entry. Every write that
 * sets contacts checks them against the communication types of the catalogs ({@link Contacts}) before the save and on the tip of every attempt; no detail, log line or commit message names a
 * contact value. The tags of a person (GDR-DIR-12) are set by the saves of an unbound entry, by the confirmation
 * with tags, by the change of the name and the memberships with tags and, at any time and with nothing else, by
 * {@link #saveTags(Caller, Attestation, String, List)}, each
 * checked against the tag catalogs ({@link PersonTags}) before the save and on the tip of every attempt; a first
 * login takes none, a bind keeps those the prefilled entry stores, every write that sets no tags leaves the stored
 * ones as they are, and an erasure drops them with the entry. No detail, log line or commit message
 * names a tag, a name or a membership. A profile image is checked and
 * stripped of its metadata in memory ({@link ProfileImage}), uploaded through {@link StoreWriter#binaries()} and saved
 * as the file {@code persons/<pseudonym>.<format>} beside the entry, which references it as {@code image: {format, id}}
 * only; the index never holds an image byte.
 * <p>
 * Every entry holds initials unique among the current members (GDR-DIR-18), 2 to 6 letters A-Z: {@link #create} and
 * {@link #saveUnbound} assign them at creation by the order of {@link Initials}, against the published index before
 * the save and anew against the tip of an attempt that finds them taken meanwhile, so an assignment never fails and two
 * concurrent writes never end with the same initials; a bind keeps those of the prefilled entry. Every other attested
 * write of an entry that holds none, a file written by hand, assigns them on the tip of its attempt. A value the user
 * chooses is checked for the form and for a holder among the current members before the save and on the tip of every
 * attempt; an erasure frees the initials of the erased entry, since only current members count.
 * <p>
 * An application builds the provider with {@link #from(Map)} from the section {@code directory} of the shared
 * configuration map, passes it to {@code StoreProviders.select} as a candidate, where
 * {@code directory.persons.provider = git} selects it, and attaches it with
 * {@link #attach(StoreWriter, Repository, Catalogs)} to the writer of the persons' repository
 * ({@code directory.persons.repository}, default {@code directory.repository}), the JGit repository of its bare clone,
 * {@link StoreWriter#repository()}, and the catalogs of the directory's repository. The provider reads the entries
 * {@code persons/<pseudonym>.yaml} and
 * {@code erasures.yaml} of the tip of {@code main} at the attach and again whenever the store delivers a new commit of
 * {@code main}, through a {@link CommitListener}; each read is published whole as an immutable index and reuses what the
 * previous index parsed of every unchanged file. A read that fails, a tip with more than
 * {@value PersonIndex#MAX_ENTRY_FILES} entry files included, marks the directory stale and is logged
 * ({@code GIT_DIRECTORY-102}): while stale every read answers {@link StoreOutcome#UNAVAILABLE} with the detail
 * {@value #STALE} and no data of the previous index is served; the previous index is kept only for the reuse by the next
 * read, and the next successful read of {@code main} clears the mark, the read after a save of this instance
 * included. The store reports a save once the remote accepted it, also when the local {@code main} of the clone could
 * not be moved to it: when the read after a save does not observe the saved commit, the provider fetches and reads
 * again, and while {@code main} still lags the directory is stale ({@code GIT_DIRECTORY-102}), and only a read of a tip
 * that is or descends from the saved commit clears the mark, the read after the next commit of {@code main} the store
 * delivers; the save itself stays successful. A read fails as a result when the tip or a blob of it cannot be read; any
 * other exception of a read propagates unchanged, out of {@code attach} after its rollback and out of the
 * {@link CommitListener} to the caller of the fetch, save or finalize that delivered the commit; the read after a commit
 * marks the directory stale before the exception leaves, so the previous entries are never served as current. Closing
 * the subscription {@code attach} returns detaches the provider, so it can be attached again. The instance {@link java.util.ServiceLoader} creates
 * through the public no-argument constructor is unconfigured and cannot be attached.
 * <p>
 * Resolving a pseudonym assigns none and answers an entry only, but for the saves of {@link #create} and
 * {@link #bind} described below: {@link #pseudonym(String, String)} refuses a pair without an entry with the detail
 * {@value #NO_BOUND_ENTRY}, which names no value, on every thread, so a write the writer authors for such a pair writes
 * nothing. {@link #login(String, String)} holds a new pseudonym in memory for a
 * pair without a bound entry, at most {@value #MAX_HELD_IN_MEMORY} at once, and {@link #drop(String, String)} releases
 * one; that pseudonym authors the save of {@link #create} only, and a {@link #bind} authors its save under the chosen
 * pseudonym, each through a hold only the thread of the call sees. {@link #pseudonym(String, String)},
 * {@link #login(String, String)}, {@link #bind} and {@link #create} refuse in one order: an unavailable directory
 * first, then malformed input (the subject hash, the form of a pseudonym, the name, the memberships, the contacts),
 * then the state.
 * <p>
 * Before the attach every read answers {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED}. A
 * write refused or failed before its draft is written, by the checks before the save, a failed read of the tip, an
 * end on the fetched tip or a failed resolution of the author, leaves no draft. One refused or failed after the draft
 * was written leaves that draft in the writer's clone, never pushed; the store schedules no expiry, so it stays until
 * the application calls {@code StoreWriter.expireDrafts} and the draft is unchanged for {@code drafts.expiry}
 * (GDR-STORE-7), or until a later write of the same entry by the same pseudonym discards it
 * ({@code StoreWriter.discardDraft}) before it writes its own draft. A write therefore commits only what it changes
 * itself: a draft a failed image save or erasure left, with the deletion of an image file or of the entry, adds
 * nothing to a later write of that entry, also when the process that left it ended before it could settle it. No
 * detail, log or
 * rendering names a name, an authority, a subject or a subject hash (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class GitPersonDirectory implements PersonDirectory {

    /** The id of the provider, the value of {@code directory.persons.provider} that selects it. */
    public static final String PROVIDER_ID = "git";

    /** The unit that ends the details naming a size in bytes. */
    private static final String BYTES = " bytes";

    /** The detail of a read before {@link #attach(StoreWriter, Repository, Catalogs)}. */
    public static final String NOT_ATTACHED = Catalogs.NOT_ATTACHED;

    /** The detail of a read after the last read of {@code main} failed. */
    public static final String STALE = Catalogs.STALE;

    /** The most pseudonyms held in memory at once. */
    static final int MAX_HELD_IN_MEMORY = 10_000;

    /** The detail of a first login whose new pseudonym would be held beyond {@value #MAX_HELD_IN_MEMORY}. */
    static final String TOO_MANY_HELD = "pseudonym: too many held in memory";

    /** The detail of a create for a pair without a first login in progress; it names no value. */
    static final String NO_LOGIN = "pseudonym: no entry and no login in progress";

    /** The detail of a resolution of a pair without an entry; it names no value. */
    static final String NO_BOUND_ENTRY = "pseudonym: the pair has no entry";

    /** The detail of an attach of the unconfigured instance. */
    static final String NOT_CONFIGURED = "directory: not configured";

    /** The detail of a pseudonym outside the form. */
    static final String NOT_A_PSEUDONYM = "pseudonym: not of the form p-<26 Crockford base32 characters>";

    /** The detail of a pseudonym without an entry. */
    static final String NO_ENTRY = "pseudonym: no entry";

    /** The detail of a blank team or role. */
    static final String BLANK_MEMBERSHIP = "membership: a blank team or role";

    /** The detail of a first login of a pair without a bound entry. */
    static final String ENTRY_REQUIRED = "login: entry required";

    /** The detail of a bind to an entry that is bound or holds none of the entered memberships. */
    static final String NOT_BINDABLE_DETAIL = "pseudonym: not bindable";

    /** The detail of a blank or unwritable name. */
    static final String BLANK_NAME = "name: blank or not writable";

    /**
     * The detail of an entry whose file would be larger than the reading reads, so that it would be left out; it names
     * no value.
     */
    static final String ENTRY_TOO_LARGE = "entry: larger than " + DirectoryYaml.MAX_FILE_BYTES + BYTES;

    /**
     * The detail of a write into an entry file that cannot be edited line by line and whose rewrite in the canonical
     * form would drop a key or a comment the file holds beyond the keys the write owns; it names no key and no value.
     */
    static final String ENTRY_NOT_EDITABLE_DETAIL = "entry: not editable without dropping a further key or comment";

    /** The detail of a prefilled entry without a membership. */
    static final String NO_MEMBERSHIP = "memberships: at least one required";

    /**
     * The detail of a write of an entry whose file does not read, and of {@link #entry(String)} for its pseudonym; it
     * names no value.
     */
    static final String ENTRY_UNREADABLE_DETAIL = "entry: its file does not read";

    /**
     * The detail of a first login or an erasure of a pair whose subject hash an entry file holds that does not read; it
     * names no path and no value.
     */
    static final String PAIR_UNREADABLE_DETAIL = "entry: a file that does not read holds the subject hash of the pair";

    /** The detail of a change of a prefilled entry that is bound. */
    static final String ENTRY_BOUND_DETAIL = "entry: bound";

    /** The detail of a new pseudonym under which the tip holds an entry already. */
    static final String ENTRY_EXISTS_DETAIL = "pseudonym: entry exists";

    /** The detail of a new entry whose pseudonym {@code erasures.yaml} on the tip records; it names no value. */
    static final String ERASED_DETAIL = "pseudonym: erased";

    /** The detail of a confirmation of an unbound entry. */
    static final String NOT_BOUND_DETAIL = "entry: not bound";

    /**
     * The detail of an erasure whose {@code erasures.yaml} holds no block sequence at its root, or at whose path a
     * directory, a submodule or a symbolic link lies.
     */
    static final String ERASURES_DETAIL = PersonIndex.ERASURES + ": not a block sequence";

    /**
     * The detail of an erasure whose item would make {@code erasures.yaml} larger than the reader reads, so that every
     * former member would stop resolving.
     */
    static final String ERASURES_FULL_DETAIL = PersonIndex.ERASURES + ": larger than "
            + DirectoryYaml.MAX_FILE_BYTES + BYTES + " with the item";

    /**
     * The detail of a new entry while {@code erasures.yaml} on the tip does not read as a sequence, so that whether it
     * records the pseudonym of the entry cannot be told, and of {@link #entry(String)} for a pseudonym without an
     * entry while the file of the published tip does not read so; it names no value.
     */
    static final String ERASURES_UNREADABLE_DETAIL = PersonIndex.ERASURES_UNREADABLE;

    /**
     * The detail of {@link #entry(String)} for a pseudonym without an entry while an item of {@code erasures.yaml}
     * breaks a rule of the reading, so that whether the pseudonym was erased cannot be told; it names no value.
     */
    static final String ERASURE_ITEM_UNREADABLE_DETAIL = PersonIndex.ERASURE_ITEM_UNREADABLE;

    /**
     * The detail of a new entry that would bring the entry files on the tip above the most the reading takes, so that
     * the directory would stop reading; it names no value.
     */
    static final String TOO_MANY_ENTRIES_DETAIL = PersonIndex.PERSONS + ": more than " + PersonIndex.MAX_ENTRY_FILES
            + " entry files with the new entry";

    /**
     * The detail of a write whose contacts break a rule of the check against the communication types the catalogs
     * publish at an attempt of the save; it names no position, type or value.
     */
    static final String CONTACTS_REFUSED_DETAIL = PersonIndex.CONTACTS
            + ": refused by the communication types at the save";

    /**
     * The detail of a write that sets contacts while the catalogs that hold the communication types are detached or
     * stale at an attempt of the save.
     */
    static final String CONTACTS_UNAVAILABLE_DETAIL = PersonIndex.CONTACTS
            + ": the communication types are not available at the save";

    /**
     * The detail of a write whose tags break a rule of the check against the tag catalogs the catalogs publish at an
     * attempt of the save; it names no position and no tag.
     */
    static final String TAGS_REFUSED_DETAIL = PersonIndex.TAGS + ": refused by the tag catalogs at the save";

    /**
     * The detail of a write that sets tags while the catalogs that hold the tag catalogs are detached or stale, or a
     * tag catalog is unreadable, at an attempt of the save.
     */
    static final String TAGS_UNAVAILABLE_DETAIL = PersonIndex.TAGS
            + ": the tag catalogs are not available at the save";

    /** The detail of a search that widens a membership to the teams below its team while the team catalog is unreadable. */
    static final String SUB_TEAMS_UNREADABLE = "includeSubTeams: " + CatalogSnapshot.UNREADABLE;

    /** The position of the text criterion of a query, the prefix of the detail of its refusal. */
    static final String TEXT_POSITION = "text: ";

    /** The detail of a search whose membership criterion holds a team or role with an unpaired surrogate. */
    static final String MEMBERSHIP_NO_TEXT = "anyMembership: a team or role that is no well-formed text";

    /** The detail of an author whose pseudonym names no bound entry, so neither the entry's pair nor an administrator. */
    static final String AUTHOR_NOT_BOUND_DETAIL = "author: names no bound entry";

    /** The detail of an image read of an entry that references no image, or none of an accepted format. */
    static final String NO_IMAGE = "image: none";

    /** The detail of an image read whose file does not hold the blob the entry references. */
    static final String IMAGE_MISMATCH = "image: the file does not hold the referenced image";

    /** The detail of an image read whose file is larger than {@value ProfileImage#MAX_BYTES} bytes, not opened. */
    static final String IMAGE_FILE_TOO_LARGE = "image: the file is larger than " + ProfileImage.MAX_BYTES + BYTES;

    /** The detail of an image upload with a negative declared length. */
    static final String IMAGE_LENGTH_NEGATIVE = "image: the declared length is negative";

    /** The detail of an image upload whose stream ends before the declared length. */
    static final String IMAGE_STREAM_SHORT = "image: the stream is shorter than the declared length";

    /** The detail of an image upload whose stream holds more than the declared length. */
    static final String IMAGE_STREAM_LONG = "image: the stream is longer than the declared length";

    /** The detail of chosen initials another current member holds; it names no value. */
    static final String INITIALS_TAKEN_DETAIL = "initials: taken";

    private static final CuiLogger LOGGER = new CuiLogger(GitPersonDirectory.class);

    /** What a failed read is logged as. */
    private static final String WHAT = "person directory";

    /** The name of the pseudonym argument, for its null check. */
    private static final String PSEUDONYM_ARGUMENT = "pseudonym";

    /** The name of the authority argument, for its null check. */
    private static final String AUTHORITY_ARGUMENT = "authority";

    /** The name of the subject argument, for its null check. */
    private static final String SUBJECT_ARGUMENT = "subject";

    /** The name of the name argument, for its null check. */
    private static final String NAME_ARGUMENT = "name";

    /** The name of the memberships argument, for its null check. */
    private static final String MEMBERSHIPS_ARGUMENT = "memberships";

    /** The name of the attestation argument, for its null check. */
    private static final String ATTESTATION_ARGUMENT = "attestation";

    /** The name of the administrator argument, for its null check. */
    private static final String ADMINISTRATOR_ARGUMENT = "administrator";

    /** The name of the contacts argument, for its null check. */
    private static final String CONTACTS_ARGUMENT = "contacts";

    /** The name of the author argument, for its null check. */
    private static final String AUTHOR_ARGUMENT = "author";

    /** The keys a bind writes into the unbound entry; every other line of the file stays. */
    private static final Set<PersonYaml.Key> BIND_KEYS = Set.of(PersonYaml.Key.SUBJECT_HASH,
            PersonYaml.Key.CONFIRMED, PersonYaml.Key.NAME, PersonYaml.Key.MEMBERSHIPS, PersonYaml.Key.CONTACTS);

    /** The keys the administrator's change writes into an unbound entry; every other line of the file stays. */
    private static final Set<PersonYaml.Key> SAVE_KEYS = Set.of(PersonYaml.Key.NAME, PersonYaml.Key.MEMBERSHIPS,
            PersonYaml.Key.CONTACTS, PersonYaml.Key.TAGS);

    /** The key a change of the contacts writes into a bound entry; every other line of the file stays. */
    private static final Set<PersonYaml.Key> CONTACTS_KEYS = Set.of(PersonYaml.Key.CONTACTS);

    /** The key {@link #saveTags(Caller, Attestation, String, List)} writes. */
    private static final Set<PersonYaml.Key> TAGS_KEYS = Set.of(PersonYaml.Key.TAGS);

    /** The key a change of the profile image writes into an entry; every other line of the file stays. */
    private static final Set<PersonYaml.Key> IMAGE_KEYS = Set.of(PersonYaml.Key.IMAGE);

    /**
     * The key a change of the initials writes into an entry, and the key every other attested write adds to those it
     * owns when it assigns initials to an entry that holds none; every other line of the file stays.
     */
    private static final Set<PersonYaml.Key> INITIALS_KEYS = Set.of(PersonYaml.Key.INITIALS);

    private final @Nullable DirectoryConfiguration configuration;

    /** The source of a new pseudonym held in memory. */
    private final Supplier<String> newPseudonym;

    /**
     * The pseudonyms a first login holds in memory for pairs without a bound entry, by subject hash; {@link #create}
     * saves under it, and {@link #pseudonym(String, String)} answers it only to that save, through the hold below.
     */
    private final Map<String, String> heldInMemory = new ConcurrentHashMap<>();

    /**
     * The pseudonym a bind or a create holds for its pair while its save runs, by subject hash, together with the
     * thread that runs the call: the chosen one of a bind, the one a login holds of a create. Only a resolution on that
     * thread, the one the writer resolves the author of the save on, answers it; a resolution on any other thread does
     * not see it and refuses the pair.
     */
    private final Map<String, BindHold> heldForBind = new ConcurrentHashMap<>();

    /** The detail of a stale mark for commits of main the store could not read; it names no commit. */
    private static final String MAIN_UNREAD = MainTip.MAIN + ": new commits were not read";

    /** The published state, holding {@code null} until attached; a read is published whole. */
    private final AtomicReference<@Nullable Published> state = new AtomicReference<>();

    /**
     * The writer of the current attachment, which tells whether the clone lacks {@code main} unchecked
     * ({@link StoreWriter#takenOut()}) and how often that happened ({@link StoreWriter#timesTakenOut(String)}); holds
     * {@code null} until attached. Read without the monitor of the instance.
     */
    private final AtomicReference<@Nullable StoreWriter> attachedWriter = new AtomicReference<>();

    /** The subscription of the current attachment; {@code null} until attached. */
    private @Nullable Attachment attachment;

    /**
     * Runs in {@link #attach(StoreWriter, Repository, Catalogs)} between the subscription and the first read; nothing
     * outside a test, which uses it to move {@code main} in that window.
     */
    private final Runnable afterSubscribe;

    /** The clone the directory reads; {@code null} until attached. */
    private @Nullable Repository clone;

    /** The writer the directory writes through; {@code null} until attached. */
    private @Nullable StoreWriter writer;

    /** The catalogs of the directory's repository, the source of the communication types; {@code null} until attached. */
    private @Nullable Catalogs catalogs;

    /**
     * The commit a save of this instance reported saved that no read of {@code main} has observed yet, because the
     * local {@code main} of the clone lags behind it; {@code null} when none. While it is set the directory is stale,
     * and only a read of a tip that is or descends from it clears the mark. Guarded by the monitor of the instance.
     */
    private @Nullable String awaited;

    /** The clock that gives today, the date of a creation and of a confirmation. */
    private final Clock clock;

    /**
     * Runs in {@link #refresh()} between a failed read and the stale mark; nothing outside a test, which uses it to
     * publish a newer read in that window.
     */
    private final Runnable afterFailedRead;

    /**
     * Runs in a reader between its question whether {@code main} is out and the one how often it was; nothing outside a
     * test, which uses it to take {@code main} out and bring it back in that window.
     */
    private final Runnable beforeCount;

    /** Held by every write of the instance, so that one write runs at a time. */
    private final Object writeLock = new Object();

    /**
     * Creates the unconfigured instance {@link java.util.ServiceLoader} needs: every read answers
     * {@link StoreOutcome#UNAVAILABLE} and {@link #attach(StoreWriter, Repository, Catalogs)} refuses it. Use
     * {@link #from(Map)} for a configured provider.
     */
    public GitPersonDirectory() {
        this.configuration = null;
        this.newPseudonym = new Pseudonyms()::next;
        this.afterSubscribe = GitPersonDirectory::nothingInWindow;
        this.clock = Clock.systemUTC();
        this.afterFailedRead = GitPersonDirectory::nothingInWindow;
        this.beforeCount = GitPersonDirectory::nothingInWindow;
    }

    private GitPersonDirectory(DirectoryConfiguration configuration, Supplier<String> newPseudonym,
            Runnable afterSubscribe, Clock clock, Runnable afterFailedRead, Runnable beforeCount) {
        this.configuration = configuration;
        this.newPseudonym = newPseudonym;
        this.afterSubscribe = afterSubscribe;
        this.clock = clock;
        this.afterFailedRead = afterFailedRead;
        this.beforeCount = beforeCount;
    }

    /** The default of every seam of a test: nothing runs in the window. */
    private static void nothingInWindow() {
        // outside a test nothing runs between the subscription and the first read, between a failed read and its stale
        // mark, or between the two questions of a reader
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
        return from(tree, newPseudonym, GitPersonDirectory::nothingInWindow);
    }

    /**
     * Builds the provider from the configuration, unattached, with the source of its new pseudonyms and what runs in
     * {@link #attach(StoreWriter, Repository, Catalogs)} between the subscription and the first read; the seam of a test that
     * moves {@code main} in that window.
     *
     * @param tree           the root of the configuration
     * @param newPseudonym   the source of a new pseudonym held in memory
     * @param afterSubscribe what runs after the subscription and before the first read of an attach
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<GitPersonDirectory> from(Map<String, ?> tree, Supplier<String> newPseudonym,
            Runnable afterSubscribe) {
        return from(tree, newPseudonym, afterSubscribe, Clock.systemUTC());
    }

    /**
     * Builds the provider from the configuration, unattached, with every seam of a test: the source of its new
     * pseudonyms, what runs between the subscription and the first read of an attach, and the clock that gives today.
     *
     * @param tree           the root of the configuration
     * @param newPseudonym   the source of a new pseudonym held in memory
     * @param afterSubscribe what runs after the subscription and before the first read of an attach
     * @param clock          the clock whose date in UTC is today
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<GitPersonDirectory> from(Map<String, ?> tree, Supplier<String> newPseudonym,
            Runnable afterSubscribe, Clock clock) {
        return from(tree, newPseudonym, afterSubscribe, clock, GitPersonDirectory::nothingInWindow);
    }

    /**
     * Builds the provider from the configuration, unattached, with every seam of a test, among them what runs in
     * {@link #refresh()} between a failed read and the stale mark: the seam of a test that publishes a newer read in
     * that window.
     *
     * @param tree            the root of the configuration
     * @param newPseudonym    the source of a new pseudonym held in memory
     * @param afterSubscribe  what runs after the subscription and before the first read of an attach
     * @param clock           the clock whose date in UTC is today
     * @param afterFailedRead what runs after a failed read of a refresh and before the stale mark
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<GitPersonDirectory> from(Map<String, ?> tree, Supplier<String> newPseudonym,
            Runnable afterSubscribe, Clock clock, Runnable afterFailedRead) {
        return from(tree, newPseudonym, afterSubscribe, clock, afterFailedRead, GitPersonDirectory::nothingInWindow);
    }

    /**
     * Builds the provider from the configuration, unattached, with every seam of a test, among them what runs in a
     * reader between its question whether {@code main} is out and the one how often it was.
     *
     * @param tree            the root of the configuration
     * @param newPseudonym    the source of a new pseudonym held in memory
     * @param afterSubscribe  what runs after the subscription and before the first read of an attach
     * @param clock           the clock whose date in UTC is today
     * @param afterFailedRead what runs after a failed read of a refresh and before the stale mark
     * @param beforeCount     what runs in a reader between its two questions
     * @return as {@link #from(Map)}
     */
    static DirectoryResult<GitPersonDirectory> from(Map<String, ?> tree, Supplier<String> newPseudonym,
            Runnable afterSubscribe, Clock clock, Runnable afterFailedRead, Runnable beforeCount) {
        Objects.requireNonNull(newPseudonym, "newPseudonym");
        Objects.requireNonNull(afterSubscribe, "afterSubscribe");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(afterFailedRead, "afterFailedRead");
        Objects.requireNonNull(beforeCount, "beforeCount");
        StoreResult<DirectoryConfiguration> configuration = DirectoryConfiguration.from(tree);
        if (!configuration.isOk()) {
            return DirectoryResult.passOn(configuration);
        }
        return DirectoryResult.ok(new GitPersonDirectory(Objects.requireNonNull(configuration.value()), newPseudonym,
                afterSubscribe, clock, afterFailedRead, beforeCount));
    }

    /**
     * Attaches the provider to the writer of the persons' repository: reads the tip of {@code main} of its clone once,
     * publishes the entries, and subscribes to {@code main} so that every new commit of {@code main} the store delivers
     * after a fetch, save or finalize reads them again. A move of {@code main} that delivers no commit, a rewind or a
     * deletion, does not refresh, so the published entries stay until the next commit of {@code main}.
     * <p>
     * Closing the returned subscription ends the reads, removes the published entries, so that every read is
     * {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} again, and allows a new attach. A
     * {@code clone} that is not the very repository {@link StoreWriter#repository()} returns for {@code writer} is
     * refused before anything is reserved or subscribed.
     * <p>
     * The catalogs are the source of the communication types every write checks the contacts it sets against, before
     * the save and on the tip of every attempt (GDR-DIR-16); the persons' and the directory's repository are separate
     * (ADR 0012), so they are passed here and read in memory. A write that sets contacts while the catalogs are
     * detached or stale answers {@link StoreOutcome#UNAVAILABLE}; one that sets none does not read them.
     *
     * @param writer   the writer of the repository {@code directory.persons.repository} names
     * @param clone    the JGit repository of the writer's bare clone, {@link StoreWriter#repository()} of {@code writer}
     * @param catalogs the catalogs attached to the directory's repository ({@code directory.repository})
     * @return {@link DirectoryOutcome#OK} with the subscription, for the caller to close; the passed-on
     *         {@link StoreOutcome#MALFORMED} with the detail {@value Catalogs#FOREIGN_CLONE} for a {@code clone} that
     *         is not the writer's own; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail {@value #NOT_CONFIGURED} for the unconfigured instance; the
     *         passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@code directory.persons.repository: another repository} for a writer of another alias, or
     *         {@code directory.persons.repository: an alias with a path} for one whose alias has a path; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail {@code directory: already attached} for a second call; or the
     *         passed-on outcome of the first read, for example {@link GitOutcome#FAILED} naming the exception class of a
     *         blob that cannot be read; nothing is subscribed then, no index stays published and a later attach is
     *         possible
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalStateException if the call runs inside a {@link SaveStep} or an anchor provider of a writer of
     *                              the clone, where the subscription is refused ({@code StoreWriter.subscribe}), after
     *                              the same rollback
     * @throws java.io.UncheckedIOException if the clone holds no {@code main} yet and its branches cannot be listed
     *                              in full, as with a reference file that is no reference: the subscription is
     *                              refused ({@code StoreWriter.subscribe}), after the same rollback
     * @throws RuntimeException     any other unchecked exception of the first read, or of a read the subscription runs
     *                              before it returns, when it delivers a commit of {@code main} queued while it
     *                              started, propagates unchanged after the same rollback: nothing stays subscribed or
     *                              published and a later attach is possible; an exception of the rollback itself is
     *                              added to it as suppressed, never in its place
     */
    public DirectoryResult<CommitListener.Subscription> attach(StoreWriter writer, Repository clone,
            Catalogs catalogs) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(clone, "clone");
        Objects.requireNonNull(catalogs, "catalogs");
        if (clone != writer.repository()) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, Catalogs.FOREIGN_CLONE));
        }
        return attach(writer, clone, catalogs, listener -> writer.subscribe(MainTip.MAIN, listener));
    }

    /**
     * Attaches the provider like {@link #attach(StoreWriter, Repository, Catalogs)}, subscribing through the given
     * function; the seam of a test whose subscription delivers a commit of {@code main} before it returns, as the store
     * does with a commit queued while the subscription started, which no test of this module can queue in that window.
     *
     * @param writer    the writer of the repository {@code directory.persons.repository} names
     * @param clone     the JGit repository of the writer's bare clone
     * @param catalogs  the catalogs attached to the directory's repository
     * @param subscribe subscribes the listener to {@code main} of the writer and returns the subscription
     * @return as {@link #attach(StoreWriter, Repository, Catalogs)}
     */
    DirectoryResult<CommitListener.Subscription> attach(StoreWriter writer, Repository clone, Catalogs catalogs,
            Function<CommitListener, CommitListener.Subscription> subscribe) {
        Objects.requireNonNull(writer, "writer");
        Objects.requireNonNull(clone, "clone");
        Objects.requireNonNull(catalogs, "catalogs");
        Objects.requireNonNull(subscribe, "subscribe");
        DirectoryConfiguration section = configuration;
        if (section == null) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, NOT_CONFIGURED));
        }
        if (!section.personsRepository().equals(writer.alias())) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DirectoryConfiguration.KEY_PERSONS_REPOSITORY + ": another repository"));
        }
        if (!writer.path().isEmpty()) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    DirectoryConfiguration.KEY_PERSONS_REPOSITORY + Catalogs.WITH_PATH));
        }
        synchronized (this) {
            if (this.clone != null) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, "directory: already attached"));
            }
            this.clone = clone;
            this.writer = writer;
            attachedWriter.set(writer);
            this.catalogs = catalogs;
        }
        // the rollback covers the subscription as well: it may deliver a commit of main queued while it started and
        // throw with the read of that commit, after it published an index; a failed attachment, a failed result or a
        // propagating exception alike, leaves nothing reserved and no published state
        try (var rollback = new AttachRollback()) {
            var subscription = new Attachment(subscribe.apply(new MainListener()));
            rollback.subscribed(subscription);
            synchronized (this) {
                this.attachment = subscription;
            }
            afterSubscribe.run();
            StoreResult<PersonIndex> first = load();
            if (!first.isOk()) {
                return DirectoryResult.passOn(first);
            }
            rollback.attached();
            return DirectoryResult.ok(subscription);
        }
    }

    /**
     * The rollback of one {@link #attach(StoreWriter, Repository, Catalogs, Function)}, the resource of its
     * try-with-resources statement: on success the subscription passes to the caller and {@link #close()} does
     * nothing; otherwise it closes the subscription once made, which detaches the provider, or releases the reservation
     * when no subscription was made. Since it runs as the close of a resource, an exception of the rollback itself is
     * added as suppressed to an exception that propagates from the attach and never replaces it (JLS 21, 14.20.3.1);
     * the propagating exception is not caught.
     */
    private final class AttachRollback implements AutoCloseable {

        private @Nullable Attachment subscription;
        private boolean attached;

        /** Records the subscription the attach made, closed by the rollback unless the attach succeeds. */
        void subscribed(Attachment made) {
            subscription = made;
        }

        /** Marks that the attach succeeded: the subscription now belongs to the caller. */
        void attached() {
            attached = true;
        }

        @Override
        public void close() {
            @Nullable Attachment made = subscription;
            if (made == null) {
                release();
            } else if (!attached) {
                made.close();
            }
        }

        /** Releases the reservation of an attach whose subscription failed: no attachment holds the clone yet. */
        private void release() {
            synchronized (GitPersonDirectory.this) {
                clone = null;
                writer = null;
                attachedWriter.set(null);
                catalogs = null;
                awaited = null;
                state.set(null);
            }
        }
    }

    /**
     * Reads the entries again after a commit of {@code main}; a failed read, a result of {@link #load()}, marks the
     * directory stale and is logged. The read and the stale mark are one operation under the monitor of the instance, so
     * no other read publishes between them and a failed read never marks a newer index stale. An unchecked exception of
     * the read is not caught: a {@code finally} that sees the read not completed marks the directory stale before the
     * exception propagates unchanged out of the {@link CommitListener} and, since {@code git-store} isolates no listener,
     * to the caller of the fetch, save or finalize that delivered the commit. Every later read then answers
     * {@link StoreOutcome#UNAVAILABLE} until the next commit of {@code main} reads the entries again. Package-private as
     * the seam of a test that reads a tip of the clone no fetch delivers.
     */
    synchronized void refresh() {
        boolean completed = false;
        try {
            StoreResult<PersonIndex> read = load();
            completed = true;
            if (read.isOk()) {
                return;
            }
            afterFailedRead.run();
            if (markStale()) {
                LOGGER.warn(GitDirectoryLogMessages.WARN.LOAD_FAILED, personsRepository(), WHAT, read.detail());
            }
        } finally {
            if (!completed) {
                // an unchecked exception of the read: the published entries are no longer current
                markStale();
            }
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
            state.set(new Published(current.index(), true, current.timesOut()));
        }
        return true;
    }

    /**
     * Reads the tip of {@code main} and publishes the entries when the tip differs from the published one or the
     * directory is stale; the reads of one instance never overlap. A pseudonym held in memory for a subject hash that an
     * entry now holds is dropped.
     * <p>
     * The tip is read with {@link PersonIndex#SCOPE}, so the read walks the persons' files only, also where the
     * catalogs share the repository.
     * <p>
     * The failures of reading the tip are results: {@link MainTip#read(Repository, MainTip.Scope)} returns those of the
     * reference, the commit and the trees, a tip commit or tree JGit cannot parse included, and the blob read of
     * {@link MainTip#content(String)} fails with an {@link IOException}: {@link RepositoryReader#readBlob} of
     * {@code git-core} turns the unchecked {@code LargeObjectException} JGit 8.0.0 raises for a blob it cannot hold in
     * memory into a {@link org.eclipse.jgit.errors.CorruptObjectException}. Each becomes the passed-on
     * {@link GitOutcome#FAILED} naming the exception class. A malformed YAML file is a result as well:
     * {@code DirectoryYaml} turns every {@code YamlEngineException} of snakeyaml-engine into
     * {@link StoreOutcome#MALFORMED}.
     *
     * @throws RuntimeException any other unchecked exception, which propagates unchanged
     */
    private synchronized StoreResult<PersonIndex> load() {
        Repository repository = clone;
        if (repository == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        // the count first, then whether main is out, then the tip: when main is taken out after the count was read, the
        // count kept with the state differs from then on; when it was out before, the state is published stale
        long timesOut = timesMainTakenOut();
        boolean lacking = lacksMain();
        StoreResult<MainTip> tip = MainTip.read(repository, PersonIndex.SCOPE);
        if (!tip.isOk()) {
            return new StoreResult<>(tip.outcome(), null, tip.detail());
        }
        MainTip read = Objects.requireNonNull(tip.value());
        Published current = state.get();
        PersonIndex previous = current == null ? null : current.index();
        // not when main was out since the published read: no reader is answered from a state with an older count
        if (!lacking && current != null && !current.stale() && current.timesOut() == timesOut
                && Objects.equals(current.index().commitId(), read.commitId())) {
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
        // a tip that lacks the commit a save reported saved is published for the reuse only, still stale
        String saved = awaited;
        boolean behind = saved != null && !contains(repository, loaded.commitId(), saved);
        if (!behind) {
            awaited = null;
        }
        state.set(new Published(loaded, behind || lacking, timesOut));
        heldInMemory.keySet().removeIf(loaded::holdsSubjectHash);
        LOGGER.info(GitDirectoryLogMessages.INFO.PERSONS_LOADED, personsRepository(), loaded.commitId(),
                loaded.entryCount(), loaded.erasedCount());
        return StoreResult.ok(loaded);
    }

    /**
     * Tells whether a tip is a commit or descends from it; a tip or a commit the clone cannot read counts as lacking
     * it, so the directory stays stale rather than serve an index that may lack the commit. That includes a commit on
     * the way JGit cannot parse, which {@link RepositoryReader} of {@code git-core} converts into a
     * {@link org.eclipse.jgit.errors.CorruptObjectException}, and an id that is no object id. Package-private as the
     * seam of a test that walks a history of the clone no fetch delivers.
     */
    static boolean contains(Repository repository, @Nullable String tipId, String commitId) {
        if (tipId == null) {
            return false;
        }
        if (tipId.equals(commitId)) {
            return true;
        }
        // JGit 8.0.0 RevWalk.isMergedInto(base, tip): true when a path of commits leads from tip to base, the merge
        // base walk; it throws MissingObjectException, IncorrectObjectTypeException or IOException, caught here, and
        // RepositoryReader turns an unchecked parse failure of a commit on the way into CorruptObjectException, an
        // IOException; ObjectId.fromString throws an IllegalArgumentException for an id that is no object id
        try (var walk = RepositoryReader.walk(repository)) {
            return RepositoryReader.isMergedInto(walk,
                    RepositoryReader.parseCommit(walk, ObjectId.fromString(commitId)),
                    RepositoryReader.parseCommit(walk, ObjectId.fromString(tipId)));
        } catch (IOException | IllegalArgumentException _) {
            return false;
        }
    }

    /**
     * Tells whether the published index is not stale and holds a commit a save reported saved.
     *
     * @param commitId the full id of the saved commit
     * @return whether reads serve an index at or beyond the commit
     */
    private synchronized boolean observed(String commitId) {
        Published current = state.get();
        Repository repository = clone;
        return current != null && !current.stale() && repository != null
                && contains(repository, current.index().commitId(), commitId);
    }

    /**
     * Marks the directory stale until a read observes a commit a save reported saved, unless the published index holds
     * it by now; the check and the mark are one operation under the monitor of the instance.
     *
     * @param commitId the full id of the saved commit
     */
    private synchronized void awaitSaved(String commitId) {
        if (observed(commitId) || !markStale()) {
            return;
        }
        awaited = commitId;
        // cui-rewrite:disable CuiLogRecordPatternRecipe
        LOGGER.warn(GitDirectoryLogMessages.WARN.LOAD_FAILED, personsRepository(), WHAT,
                MainTip.MAIN + ": lacks the saved commit " + commitId);
    }

    /**
     * The result of a read of a published state that serves no data: before the attach, or while stale.
     *
     * @param current the state the read took
     * @return {@link StoreOutcome#UNAVAILABLE} with {@value #NOT_ATTACHED} or {@value #STALE}, or {@code null} when the
     *         state serves its index
     */
    private <V> @Nullable StoreResult<V> unavailable(@Nullable Published current) {
        if (current == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        if (current.stale()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        // main may be out now, or have been out and returned since the state was read; the count changes while main is
        // out, so a reader that meets main as returned in the first question meets the new count in the second
        if (lacksMain()) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
        }
        beforeCount.run();
        return timesMainTakenOut() == current.timesOut() ? null : StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
    }

    /**
     * The answer a reader gives from a published state, or that the state is no longer served: asked again after the
     * answer is computed, so a reader that was delayed while {@code main} was out, repaired and fetched does not give the
     * answer of before.
     *
     * @param current the state the answer comes from
     * @param answer  the answer
     * @return the answer, or {@link StoreOutcome#UNAVAILABLE} with {@value #STALE}
     */
    private <V> StoreResult<V> answered(@Nullable Published current, StoreResult<V> answer) {
        @Nullable StoreResult<V> meanwhile = unavailable(current);
        return meanwhile == null ? answer : meanwhile;
    }

    /**
     * {@link #answered(Published, StoreResult)} for an answer that also comes from the catalogs, which may lie in
     * another clone, whose {@code main} is taken out on its own.
     *
     * @param source      the catalogs the answer comes from, or {@code null} for none
     * @param catalogsOut how often their {@code main} had been taken out before the answer was computed
     */
    private <V> StoreResult<V> answered(@Nullable Published current, @Nullable Catalogs source, long catalogsOut,
            StoreResult<V> answer) {
        return source == null || source.timesMainTakenOut() == catalogsOut ? answered(current, answer)
                : StoreResult.of(StoreOutcome.UNAVAILABLE, STALE);
    }

    /** {@link #answered(Published, StoreResult)} for an answer of this module. */
    private <V> DirectoryResult<V> answered(@Nullable Published current, DirectoryResult<V> answer) {
        @Nullable StoreResult<V> meanwhile = unavailable(current);
        return meanwhile == null ? answer : DirectoryResult.passOn(meanwhile);
    }

    /**
     * Whether the clone lacks {@code main} because no hold of the store could check it (GDR-STORE-26): the open of a
     * writer of the clone took it out. A read of the clone then finds no {@code main}, as in a repository that has
     * none, so the published state is not served; the fetch that checks the branch again calls the listener with its
     * tip, which reads it.
     */
    private boolean lacksMain() {
        @Nullable StoreWriter attached = attachedWriter.get();
        return attached != null && attached.takenOut().contains(MainTip.MAIN);
    }

    /** How often {@code main} was taken out of the clone; 0 while detached, when no published state is left. */
    private long timesMainTakenOut() {
        @Nullable StoreWriter attached = attachedWriter.get();
        return attached == null ? 0 : attached.timesTakenOut(MainTip.MAIN);
    }

    /**
     * The listener of {@code main}: a commit reads the entries again, also the tip of a {@code main} that returned
     * after the clone lacked it, and commits the store could not read ({@link CommitListener#missed}) mark the
     * directory stale, since a commit that takes a role or a membership away may be among them; the store hands them
     * over once it reads them.
     */
    private final class MainListener implements CommitListener {

        @Override
        public void committed(String branch, String commitId) {
            refresh();
        }

        @Override
        public void missed(String branch) {
            if (markStale()) {
                LOGGER.warn(GitDirectoryLogMessages.WARN.LOAD_FAILED, personsRepository(), WHAT, MAIN_UNREAD);
            }
        }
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
     * Returns the pseudonym of an authority and a subject: that of the entry holding their subject hash, and nothing
     * else on any thread but one: on the thread that runs a {@link #bind} or a {@link #create} of the pair, while its
     * save runs, the pseudonym that save writes, so the writer authors that save, and only that save, under it. A pair
     * without an entry is refused, also while a {@link #login(String, String)} of it holds a pseudonym in memory and
     * on any other thread while a bind or create of it runs, so no write of the pair is authored under a pseudonym
     * that names no entry in the directory as last read: an erasure this instance has not fetched is not known to it. It
     * assigns none. An entry bound while the call runs wins: its pseudonym is returned. A pair
     * whose subject hash only an entry file holds that does not read has an entry, so the answer is not that it has
     * none.
     * <p>
     * The refusals come in one order, shared with {@link #login(String, String)}, {@link #bind} and {@link #create}:
     * an unavailable directory first, then a malformed pair, then the state.
     *
     * @param authority the authority the subject belongs to, without a line feed
     * @param subject   the subject within that authority
     * @return {@link StoreOutcome#OK} with the pseudonym; {@link StoreOutcome#UNAVAILABLE} with the detail
     *         {@value #NOT_ATTACHED} before {@link #attach(StoreWriter, Repository, Catalogs)}, or with the detail
     *         {@value #STALE} after a failed read, whatever the pair; {@link StoreOutcome#MALFORMED} with the detail
     *         {@code authority: contains a line feed}, or for an authority or a subject that contains an unpaired
     *         surrogate, or with the detail {@value #PAIR_UNREADABLE_DETAIL} for a pair whose entry does not read;
     *         {@link StoreOutcome#REFUSED} with the detail {@value #NO_BOUND_ENTRY}, which names no value,
     *         for a pair without an entry
     * @throws NullPointerException if an argument is {@code null}
     */
    @Override
    public StoreResult<String> pseudonym(String authority, String subject) {
        Objects.requireNonNull(authority, AUTHORITY_ARGUMENT);
        Objects.requireNonNull(subject, SUBJECT_ARGUMENT);
        Published current = state.get();
        StoreResult<String> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        return answered(current, pseudonym(Objects.requireNonNull(current).index(), authority, subject));
    }

    /** The answer of {@link #pseudonym(String, String)} from a published index. */
    private StoreResult<String> pseudonym(PersonIndex published, String authority, String subject) {
        StoreResult<String> hash = SubjectHash.of(authority, subject);
        if (!hash.isOk()) {
            return hash;
        }
        String subjectHash = Objects.requireNonNull(hash.value());
        Optional<String> bound = published.pseudonymOf(subjectHash);
        if (bound.isPresent()) {
            return StoreResult.ok(bound.get());
        }
        // only the thread-bound hold of a bind or a create answers for a pair without an entry; the pseudonym a login
        // holds in memory is not answered from there, so no write but that save, which writes the entry, is authored
        // under a pseudonym that names no entry
        String forSave = heldForThisBind(subjectHash);
        StoreResult<String> boundMeanwhile = boundMeanwhile(subjectHash);
        if (boundMeanwhile != null) {
            return boundMeanwhile;
        }
        if (forSave == null) {
            return StoreResult.of(StoreOutcome.REFUSED, NO_BOUND_ENTRY);
        }
        return StoreResult.ok(forSave);
    }

    /**
     * Returns the pseudonym a bind holds for a subject hash when the bind runs on the calling thread, so that only the
     * resolution of the author of the bind's own save answers it.
     *
     * @return the chosen pseudonym, or {@code null} when no bind of the pair runs on the calling thread
     */
    private @Nullable String heldForThisBind(String subjectHash) {
        BindHold hold = heldForBind.get(subjectHash);
        return hold != null && hold.thread() == Thread.currentThread() ? hold.pseudonym() : null;
    }

    /**
     * Decides a resolution against the index published after the lookup of the hold: an index published meanwhile may
     * bind the pair, so the bound entry always wins; a failed attach or a failed read running meanwhile makes the
     * instance answer as an unattached or stale one.
     *
     * @param subjectHash the subject hash of the pair
     * @return the unavailability, or {@link StoreOutcome#OK} with the pseudonym of the entry bound meanwhile, or
     *         {@link StoreOutcome#MALFORMED} when only an entry file that does not read holds the pair, or {@code null}
     *         when the pair is still unbound
     */
    private @Nullable StoreResult<String> boundMeanwhile(String subjectHash) {
        Published latest = state.get();
        StoreResult<String> unavailableMeanwhile = unavailable(latest);
        if (unavailableMeanwhile != null) {
            return unavailableMeanwhile;
        }
        Optional<String> bound = Objects.requireNonNull(latest).index().pseudonymOf(subjectHash);
        if (bound.isPresent()) {
            return StoreResult.ok(bound.get());
        }
        // an entry file that does not read holds the pair: it has an entry, which is not the same as none
        return latest.index().unreadableHolds(subjectHash)
                ? StoreResult.of(StoreOutcome.MALFORMED, PAIR_UNREADABLE_DETAIL) : null;
    }

    /**
     * Decides a login against the index published after its hold, as {@link #boundMeanwhile(String)} does a resolution,
     * but an entry file that does not read refuses the pair also beside the entry bound meanwhile
     * ({@link #holder(PersonIndex, String)}). Every answer comes from one published state. When a bound entry wins, the
     * pseudonym held for the pair is dropped, with {@code remove(key, value)}, so only the value the login saw goes.
     *
     * @param subjectHash the subject hash of the pair
     * @param held        the pseudonym the login holds for the pair, or {@code null}
     * @return the answer of the login, or {@code null} when no entry holds the pair
     */
    private @Nullable DirectoryResult<String> holderMeanwhile(String subjectHash, @Nullable String held) {
        Published latest = state.get();
        StoreResult<String> unavailableMeanwhile = unavailable(latest);
        if (unavailableMeanwhile != null) {
            return DirectoryResult.passOn(unavailableMeanwhile);
        }
        DirectoryResult<String> holder = holder(Objects.requireNonNull(latest).index(), subjectHash);
        if (held != null && holder != null && holder.isOk()) {
            heldInMemory.remove(subjectHash, held);
        }
        return holder;
    }

    /**
     * Returns the pseudonym a first login holds in memory for a subject hash, holding a new one when there is none and
     * the ceiling allows it.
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
     * first login of the pair without an entry; until a later {@link #login(String, String)} of the pair holds a new
     * one, {@link #create} refuses the pair. A bound entry is not touched.
     *
     * @param authority the authority the subject belongs to, without a line feed
     * @param subject   the subject within that authority
     * @return {@link StoreOutcome#OK} with whether a held pseudonym was released; {@link StoreOutcome#MALFORMED} as
     *         {@link #pseudonym(String, String)} answers it
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoreResult<Boolean> drop(String authority, String subject) {
        Objects.requireNonNull(authority, AUTHORITY_ARGUMENT);
        Objects.requireNonNull(subject, SUBJECT_ARGUMENT);
        StoreResult<String> hash = SubjectHash.of(authority, subject);
        if (!hash.isOk()) {
            return new StoreResult<>(hash.outcome(), null, hash.detail());
        }
        return StoreResult.ok(heldInMemory.remove(Objects.requireNonNull(hash.value())) != null);
    }

    /**
     * Returns the entry of a pseudonym (GDR-DIR-4): the member, bound or unbound, or the former member with the
     * memberships {@code erasures.yaml} records. A member holds the tags of the person (GDR-DIR-12): those the entry
     * stores without every invalid one, which is neither returned nor matched by {@link #find(PersonQuery)}; while
     * the catalogs are stale or the tag catalog of a stored tag is unreadable, that tag is returned unchecked.
     * <p>
     * While {@code erasures.yaml} of the published tip does not read as a sequence, or one of its items breaks a rule
     * of the reading, the directory cannot tell whether a pseudonym without an entry was erased. It then answers the
     * members and the former members of the items that read, and every other pseudonym as
     * {@link StoreOutcome#UNAVAILABLE}, which says nothing about the pseudonym, instead of the passed-on
     * {@link GitOutcome#NOT_FOUND}, which says that it has no entry. A further item that breaks no other
     * rule and names a pseudonym an earlier item records hides no pseudonym and changes no answer.
     * <p>
     * A pseudonym whose entry file does not read is {@link StoreOutcome#UNAVAILABLE} as well, also when an item of
     * {@code erasures.yaml} records it: it has an entry, and what that holds cannot be told.
     *
     * @param pseudonym the pseudonym
     * @return {@link StoreOutcome#OK} with the entry; {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #NOT_A_PSEUDONYM}; the passed-on {@link GitOutcome#NOT_FOUND} with the detail {@value #NO_ENTRY}
     *         for a pseudonym that has no entry and that no item of a readable {@code erasures.yaml} records;
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository, Catalogs)}, with the detail {@value #STALE} after a failed read,
     *         with the detail {@value #ENTRY_UNREADABLE_DETAIL} while the entry file of the pseudonym does not read, or,
     *         for a pseudonym without an entry, with the detail {@value #ERASURES_UNREADABLE_DETAIL} or
     *         {@value #ERASURE_ITEM_UNREADABLE_DETAIL} while the file or an item of it does not read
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
        Catalogs source = catalogs();
        long catalogsOut = source == null ? 0 : source.timesMainTakenOut();
        return answered(current, source, catalogsOut,
                entry(Objects.requireNonNull(current).index(), source, pseudonym));
    }

    /** The answer of {@link #entry(String)} from a published index. */
    private static StoreResult<PersonEntry> entry(PersonIndex published, @Nullable Catalogs source,
            String pseudonym) {
        if (!Pseudonyms.isValid(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM);
        }
        if (published.unreadable(pseudonym)) {
            // the pseudonym has a file, which would win over an item of erasures.yaml if it read
            return StoreResult.of(StoreOutcome.UNAVAILABLE, ENTRY_UNREADABLE_DETAIL);
        }
        Optional<PersonEntry> entry = published.entry(pseudonym);
        if (entry.isEmpty()) {
            // an unreadable list of erasures may record the pseudonym, so no entry is not known to be the answer
            return published.brokenErasuresRule()
                    .map(rule -> StoreResult.<PersonEntry>of(StoreOutcome.UNAVAILABLE, rule))
                    .orElseGet(() -> StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, NO_ENTRY)));
        }
        if (entry.get() instanceof PersonEntry.Member member) {
            return StoreResult.ok(holding(member, source));
        }
        return StoreResult.ok(entry.get());
    }

    /**
     * Returns a member with the tags the person holds of those the entry stores (GDR-DIR-12): an invalid stored tag
     * is left out, as {@link PersonTags#effective(List, Catalogs)} decides it.
     */
    private static PersonEntry.Member holding(PersonEntry.Member member, @Nullable Catalogs source) {
        if (member.tags().isEmpty()) {
            return member;
        }
        // a directory detached meanwhile has no declarations to check a tag against, so it answers none
        return member.withTags(source == null ? List.of() : PersonTags.effective(member.tags(), source));
    }

    /**
     * Returns the current entries that satisfy every criterion of a query (GDR-DIR-13), bound and unbound, from the
     * published index only; a former member never matches. The candidates come from the index's maps from a membership
     * and from a tag to the pseudonyms.
     * <ul>
     * <li>{@code anyMembership}: the entry holds at least one of the memberships, each as the entries record it. With
     * {@code includeSubTeams} a membership also matches every team of the catalog {@code team} whose chain of
     * {@code parent} reaches its team; the membership names its team by its reference {@code catalogs/team/<id>} or by its
     * bare id, and the teams below are matched in the same form. A team the catalog does not hold has no teams
     * below it. A query without a membership has no team to widen: {@code includeSubTeams} then changes nothing and
     * reads no catalog; the tag criteria of such a query read the catalogs as in any other.</li>
     * <li>{@code tags}: the tags the person holds, as {@link #entry(String)} returns them, satisfy the criteria. A
     * criterion must name a tag: a reference to an entry, a retired one included, of a tag catalog that applies to
     * persons.</li>
     * <li>{@code text}: the name or the initials contain the text, ignoring case and diacritics; the text is not blank,
     * at most {@value SearchText#MAX_LENGTH} characters long and holds no unpaired surrogate.</li>
     * <li>{@code binding}: the entry is bound, is unbound, or either. The unbound entries holding a membership are the
     * binding candidates of a first login (GDR-DIR-3).</li>
     * <li>{@code confirmedBefore}: the entry is bound and its {@code confirmed} lies before the date
     * (GDR-DIR-5); {@link #confirmationDueBefore()} gives the date of the configured interval.</li>
     * </ul>
     * No detail names a value of the query: a refusal names the position of its criterion.
     *
     * @param query the query record; its text and its tags are never logged or named in a detail
     * @return {@link StoreOutcome#OK} with the matches in ascending order of their pseudonyms, possibly none, each
     *         holding the tags of the person; {@link StoreOutcome#MALFORMED} with {@code text: } and the rule for a
     *         text that is blank, over-long or no well-formed text, with the detail {@value #MEMBERSHIP_NO_TEXT}, or
     *         with
     *         {@code tags.<list>[<index>]: } and the rule for a criterion that is no reference, names no tag catalog
     *         applying to persons or names no entry of its catalog;
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository, Catalogs)}, with the detail {@value #STALE} after a failed read,
     *         with the detail of the catalogs while they are stale and the query names a tag or asks for the teams
     *         below the team of a membership, with {@code tags.<list>[<index>]: catalog: unreadable} for a tag whose
     *         catalog cannot be read, or with {@value #SUB_TEAMS_UNREADABLE} while the catalog {@code team} cannot be
     *         read and the query asks for the teams below the team of a membership
     * @throws NullPointerException if {@code query} is {@code null}
     */
    @Override
    public StoreResult<List<PersonEntry.Member>> find(PersonQuery query) {
        Objects.requireNonNull(query, "query");
        Published current = state.get();
        StoreResult<List<PersonEntry.Member>> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        Catalogs source = catalogs();
        if (source == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        long catalogsOut = source.timesMainTakenOut();
        return answered(current, source, catalogsOut,
                find(Objects.requireNonNull(current).index(), source, query));
    }

    /** The answer of {@link #find(PersonQuery)} from a published index and the catalogs. */
    private static StoreResult<List<PersonEntry.Member>> find(PersonIndex index, Catalogs source, PersonQuery query) {
        // one snapshot of the catalogs answers the whole search: the check of the query, the teams below a team and
        // the tags of every candidate, so a reread between two candidates cannot judge one tag in two ways
        StoreResult<CatalogSnapshot> published = source.current();
        Optional<StoreResult<List<PersonEntry.Member>>> refused = refusal(query, source, published);
        if (refused.isPresent()) {
            return refused.get();
        }
        TagCriteria tags = query.tags();
        StoreResult<Set<Membership>> memberships = query.includeSubTeams()
                ? withSubTeams(query.anyMembership(), published) : StoreResult.ok(query.anyMembership());
        if (!memberships.isOk()) {
            return new StoreResult<>(memberships.outcome(), null, memberships.detail());
        }
        List<PersonIndex.Entry> candidates = index.candidates(
                Objects.requireNonNull(memberships.value()), tags);
        return StoreResult.ok(matching(candidates, query, source, published.isOk() ? published.value() : null));
    }

    /**
     * Returns the refusal of a query, or empty for one the search takes: its text first, then its memberships, then
     * its tags.
     */
    private static Optional<StoreResult<List<PersonEntry.Member>>> refusal(PersonQuery query, Catalogs source,
            StoreResult<CatalogSnapshot> published) {
        @Nullable String text = query.text();
        Optional<String> rule = text == null ? Optional.empty() : SearchText.refusal(text);
        if (rule.isPresent()) {
            return Optional.of(StoreResult.of(StoreOutcome.MALFORMED, TEXT_POSITION + rule.get()));
        }
        if (hasBlank(query.anyMembership())) {
            return Optional.of(StoreResult.of(StoreOutcome.MALFORMED, MEMBERSHIP_NO_TEXT));
        }
        return PersonTags.checkQuery(query.tags(), source, published);
    }

    /**
     * Returns the candidates that satisfy a query, each with the tags the person holds in the snapshot of the
     * search, in their order.
     */
    private static List<PersonEntry.Member> matching(List<PersonIndex.Entry> candidates, PersonQuery query,
            Catalogs source, @Nullable CatalogSnapshot snapshot) {
        @Nullable String text = query.text();
        @Nullable String folded = text == null ? null : SearchText.fold(text);
        List<PersonEntry.Member> matches = new ArrayList<>();
        for (PersonIndex.Entry entry : candidates) {
            if (matches(entry, query, folded)) {
                PersonEntry.Member member = entry.member();
                if (!member.tags().isEmpty()) {
                    member = member.withTags(PersonTags.effective(member.tags(), source, snapshot));
                }
                if (query.tags().matches(member.tags())) {
                    matches.add(member);
                }
            }
        }
        return List.copyOf(matches);
    }

    /** Tells whether an entry satisfies the binding, the confirmation date and the text of a query. */
    private static boolean matches(PersonIndex.Entry entry, PersonQuery query, @Nullable String folded) {
        boolean bound = switch (query.binding()) {
            case ANY -> true;
            case BOUND -> entry.bound();
            case UNBOUND -> !entry.bound();
        };
        @Nullable LocalDate before = query.confirmedBefore();
        @Nullable LocalDate confirmed = entry.confirmed();
        if (!bound || before != null && (confirmed == null || !confirmed.isBefore(before))) {
            return false;
        }
        if (folded == null) {
            return true;
        }
        @Nullable String initials = entry.member().initials();
        return SearchText.matches(entry.member().name(), folded)
                || initials != null && SearchText.matches(initials, folded);
    }

    /**
     * Widens memberships to the teams below their teams: for every membership also one per team of the catalog
     * {@code team} whose chain of parents reaches its team, with the same role, named as the membership names its
     * team, by its reference {@code catalogs/team/<id>} or by its bare id.
     */
    private static StoreResult<Set<Membership>> withSubTeams(Set<Membership> memberships,
            StoreResult<CatalogSnapshot> snapshot) {
        if (memberships.isEmpty()) {
            return StoreResult.ok(memberships);
        }
        if (!snapshot.isOk()) {
            return new StoreResult<>(snapshot.outcome(), null, snapshot.detail());
        }
        Map<String, CatalogEntry> teams = Objects.requireNonNull(snapshot.value())
                .entries(DirectoryConfiguration.TEAM);
        if (teams == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, SUB_TEAMS_UNREADABLE);
        }
        String prefix = CatalogSnapshot.TEAM_REFERENCE;
        Map<String, List<String>> below = new HashMap<>();
        for (CatalogEntry team : teams.values()) {
            String parent = team.parent();
            if (parent != null) {
                below.computeIfAbsent(parent.substring(prefix.length()), _ -> new ArrayList<>()).add(team.id());
            }
        }
        Set<Membership> widened = new HashSet<>(memberships);
        for (Membership membership : memberships) {
            String team = membership.team();
            // a team below is named as the membership names its team: by its reference or by its bare id
            String form = team.startsWith(prefix) ? prefix : "";
            List<String> open = new ArrayList<>(below.getOrDefault(team.substring(form.length()), List.of()));
            // the catalog holds no cycle of teams, so the walk ends
            while (!open.isEmpty()) {
                String sub = open.removeLast();
                widened.add(new Membership(form + sub, membership.role()));
                open.addAll(below.getOrDefault(sub, List.of()));
            }
        }
        return StoreResult.ok(widened);
    }

    /**
     * Returns the date the periodic confirmation is due before (GDR-DIR-5): today less
     * {@code directory.confirmation-interval}. A bound entry confirmed before it is due, so
     * {@code find(PersonQuery.confirmedBefore(date))} lists the entries to confirm.
     *
     * @return the date; or empty when no interval is configured, so no entry is ever due, or when the date lies before
     *         the earliest date, so no confirmation can be older than it
     */
    public Optional<LocalDate> confirmationDueBefore() {
        DirectoryConfiguration section = configuration;
        @Nullable Period interval = section == null ? null : section.confirmationInterval();
        if (interval == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.now(clock).minus(interval));
        } catch (DateTimeException | ArithmeticException _) {
            return Optional.empty();
        }
    }

    /**
     * Returns the profile image of the entry of a pseudonym (GDR-DIR-17): the file {@code persons/<pseudonym>.<format>}
     * the entry references, opened as a stream through {@link StoreWriter#binaries()} at the commit the published index
     * was read at, so the image belongs to the entry the index serves. The file is refused, closed again, when it is
     * larger than {@value ProfileImage#MAX_BYTES} bytes or does not hold the blob the entry references, as a file an
     * operator replaced by hand may. The caller closes the returned content.
     *
     * @param pseudonym the pseudonym
     * @return {@link StoreOutcome#OK} with the open content; {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #NOT_A_PSEUDONYM}, or with {@value #IMAGE_MISMATCH} for a file that does not hold the referenced
     *         blob; the passed-on {@link GitOutcome#NOT_FOUND} with the detail {@value #NO_ENTRY} for a pseudonym
     *         without a current entry, a former member included, with {@value #NO_IMAGE} for an entry without an image
     *         or with one of a format that is not accepted, or with the detail of the store for a referenced file the
     *         commit lacks; the passed-on {@link GitOutcome#REFUSED_BY_POLICY} with the detail
     *         {@value #IMAGE_FILE_TOO_LARGE}, or that of the store for a file above {@code store.binaries.max-size};
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before
     *         {@link #attach(StoreWriter, Repository, Catalogs)}, with the detail {@value #STALE} after a failed read, or
     *         with the detail {@value #ENTRY_UNREADABLE_DETAIL} while the entry file of the pseudonym does not read;
     *         the passed-on {@link GitOutcome#FAILED} for an I/O failure, naming the class of the exception only
     * @throws NullPointerException if {@code pseudonym} is {@code null}
     */
    @Override
    public StoreResult<BinaryContent> image(String pseudonym) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Published current = state.get();
        StoreResult<BinaryContent> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        StoreResult<BinaryContent> image = image(Objects.requireNonNull(current).index(), pseudonym);
        StoreResult<BinaryContent> answer = answered(current, image);
        @Nullable BinaryContent opened = image.value();
        return answer.isOk() || opened == null ? answer : closedRefusal(opened, answer);
    }

    /** The answer of {@link #image(String)} from a published index. */
    private StoreResult<BinaryContent> image(PersonIndex published, String pseudonym) {
        if (!Pseudonyms.isValid(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM);
        }
        if (published.unreadable(pseudonym)) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, ENTRY_UNREADABLE_DETAIL);
        }
        Optional<PersonIndex.Entry> entry = published.member(pseudonym);
        if (entry.isEmpty()) {
            return StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, NO_ENTRY));
        }
        PersonEntry.Image reference = entry.get().member().image();
        Optional<ProfileImage.Format> format = reference == null ? Optional.empty()
                : ProfileImage.Format.of(reference.format());
        String commitId = published.commitId();
        if (reference == null || format.isEmpty() || commitId == null) {
            return StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, NO_IMAGE));
        }
        StoreWriter target = attachedWriter();
        if (target == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        StoreResult<BinaryContent> opened = target.binaries().open(new DocumentKey(PersonSave.PERSONS, pseudonym),
                ProfileImage.path(pseudonym, format.get()), commitId);
        if (!opened.isOk()) {
            return opened;
        }
        BinaryContent content = Objects.requireNonNull(opened.value());
        if (content.size() > ProfileImage.MAX_BYTES) {
            return closedRefusal(content,
                    StoreResult.passOn(GitResult.of(GitOutcome.REFUSED_BY_POLICY, IMAGE_FILE_TOO_LARGE)));
        }
        if (!content.id().equals(reference.id())) {
            return closedRefusal(content, StoreResult.of(StoreOutcome.MALFORMED, IMAGE_MISMATCH));
        }
        return StoreResult.ok(content);
    }

    /**
     * Closes an opened image that is refused and returns the refusal, or the passed-on {@link GitOutcome#FAILED} naming
     * the class of the exception when it cannot be closed.
     */
    private static StoreResult<BinaryContent> closedRefusal(BinaryContent content,
            StoreResult<BinaryContent> refusal) {
        try {
            content.close();
        } catch (IOException e) {
            return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, "image: " + e.getClass().getSimpleName()));
        }
        return refusal;
    }

    /** Returns the writer of the attachment, or {@code null} before the attach. */
    private synchronized @Nullable StoreWriter attachedWriter() {
        return writer;
    }

    /**
     * The first login of a user (GDR-DIR-3): the pseudonym of the bound entry holding the subject hash of the pair, or
     * the report that an entry is required. For a pair without a bound entry the login holds a new pseudonym in memory,
     * the same one for every login of the pair until an entry holds its subject hash, {@link #drop(String, String)}
     * releases it or a {@link #create} is refused because {@code erasures.yaml} records it. The held pseudonym authors
     * nothing but the save of {@link #create}: {@link #pseudonym(String, String)} answers it only to that save, so every
     * other write of the pair is refused until the pair has an entry. The user gets the binding candidates from
     * {@link #find(PersonQuery)}, the unbound entries holding a membership the user entered, and completes the first
     * login with {@link #create}, under the held pseudonym, or
     * {@link #bind(String, String, String, String, Set, List, Attestation)}; the application keeps its own prefill. An
     * entry bound while the call runs wins: its pseudonym is returned and the pseudonym held for the pair is dropped.
     * <p>
     * A pair whose subject hash an entry file holds that does not read is refused, also when a further entry that reads
     * holds it: it has an entry, and a first login would give the person a second one. It logs in again once the file is
     * repaired. An entry file that does not tell whose it is refuses no login; it is logged as
     * {@code GIT_DIRECTORY-104}, and until it is repaired its person is taken for a new one.
     * <p>
     * The refusals come in the order of {@link #pseudonym(String, String)}: an unavailable directory first, then a
     * malformed pair, then the state.
     *
     * @param authority the authority the subject belongs to, without a line feed
     * @param subject   the subject within that authority
     * @return {@link DirectoryOutcome#OK} with the pseudonym of the bound entry; {@link DirectoryOutcome#ENTRY_REQUIRED}
     *         with the detail {@value #ENTRY_REQUIRED}, a pseudonym then held for the pair; the passed-on
     *         {@link StoreOutcome#MALFORMED} as {@link #pseudonym(String, String)} answers it, with the detail
     *         {@value #PAIR_UNREADABLE_DETAIL} while an entry file that does not read holds the pair; the
     *         passed-on {@link StoreOutcome#REFUSED} with the detail {@value #TOO_MANY_HELD} when a new pseudonym would be held
     *         beyond {@value #MAX_HELD_IN_MEMORY}, nothing held; the passed-on {@link StoreOutcome#UNAVAILABLE} before
     *         the attach or while stale
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> login(String authority, String subject) {
        Objects.requireNonNull(authority, AUTHORITY_ARGUMENT);
        Objects.requireNonNull(subject, SUBJECT_ARGUMENT);
        Published current = state.get();
        StoreResult<String> unavailable = unavailable(current);
        if (unavailable != null) {
            return DirectoryResult.passOn(unavailable);
        }
        return answered(current, login(Objects.requireNonNull(current).index(), authority, subject));
    }

    /** The answer of {@link #login(String, String)} from a published index. */
    private DirectoryResult<String> login(PersonIndex published, String authority, String subject) {
        StoreResult<String> hash = SubjectHash.of(authority, subject);
        if (!hash.isOk()) {
            return DirectoryResult.passOn(hash);
        }
        String subjectHash = Objects.requireNonNull(hash.value());
        DirectoryResult<String> holder = holder(published, subjectHash);
        if (holder != null) {
            return holder;
        }
        String held = held(subjectHash);
        // the hold and the check of the index published after it close the check-then-act window: a bound entry wins,
        // and a pair bound meanwhile is never refused for want of a slot it does not need
        DirectoryResult<String> holderMeanwhile = holderMeanwhile(subjectHash, held);
        if (holderMeanwhile != null) {
            return holderMeanwhile;
        }
        if (held == null) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, TOO_MANY_HELD));
        }
        return DirectoryResult.of(DirectoryOutcome.ENTRY_REQUIRED, ENTRY_REQUIRED);
    }

    /**
     * Completes a first login by a new bound entry (GDR-DIR-3): saves {@code persons/<pseudonym>.yaml} onto
     * {@code main} with the subject hash of the pair, the entered name and memberships, the initials assigned to it
     * (GDR-DIR-18), and {@code since} and {@code confirmed} today, under the pseudonym the
     * {@link #login(String, String)} of the pair holds in memory, which the create reads directly; the pair is the
     * caller of the commit, and from before its save until the save ends the create holds that pseudonym for the pair
     * on its own thread, the one the writer resolves the author of the save on, so the writer resolves it through its
     * person directory as the author and {@code Actor} of the commit, while a resolution of the pair on any other
     * thread is refused. Without a login of the pair in progress nothing is written. When an entry holds the
     * subject hash already, in the index published before the save
     * or on the tip of an attempt, nothing is written and the pseudonym of that entry is returned. When
     * {@code erasures.yaml} on the tip of an attempt records the pseudonym, an erasure published meanwhile, nothing is
     * written either, so an erased pseudonym never gets an entry again, and the held pseudonym is dropped: a create of
     * the pair is refused with {@value #NO_LOGIN} until its next {@link #login(String, String)} holds a new pseudonym,
     * which itself reveals no link to the erased one; what the history of the persons' repository links is stated at
     * {@link #erase(String, Caller, Attestation)}. While {@code erasures.yaml} on the tip of an attempt does not read
     * as a sequence, nothing is written and the held pseudonym is kept, so a create after an operator has repaired the
     * file saves under it. A new entry file is
     * refused when the tip of an attempt holds {@value PersonIndex#MAX_ENTRY_FILES} entry files already, since every
     * read of the directory would fail with one more; it may take the last of them. While an entry file that does not
     * read holds the subject hash, in the published index or on the tip of an attempt, nothing is written: the pair has
     * an entry, and a create would give it a second one.
     * <p>
     * The refusals come in the order of {@link #pseudonym(String, String)}: an unavailable directory first, then
     * malformed input (the subject hash, the name, the memberships, the contacts), then the state.
     *
     * @param authority   the authority the subject belongs to, without a line feed
     * @param subject     the subject within that authority
     * @param name        the name the user entered, non-blank
     * @param memberships the memberships the user entered
     * @param contacts    the contacts the user entered, possibly none, checked against the communication types before
     *                    the save and on the tip of every attempt
     * @param attestation what the application attests about the user
     * @return {@link DirectoryOutcome#OK} with the pseudonym of the entry; the passed-on {@link StoreOutcome#MALFORMED}
     *         with the detail {@value #BLANK_NAME}, {@value #BLANK_MEMBERSHIP}, {@value #ENTRY_TOO_LARGE},
     *         {@value #ERASURES_UNREADABLE_DETAIL}, {@value #PAIR_UNREADABLE_DETAIL} or
     *         {@value #CONTACTS_REFUSED_DETAIL}, with the detail of a contact
     *         {@link Contacts} refuses, or for a pair as {@link #pseudonym(String, String)} refuses it as malformed; the
     *         passed-on {@link StoreOutcome#REFUSED} with the detail
     *         {@value #NO_LOGIN} for a pair without a login in progress, with {@value #ERASED_DETAIL} for an erased
     *         pseudonym, which is no longer held then, or with {@value #TOO_MANY_ENTRIES_DETAIL}, nothing written;
     *         {@link DirectoryOutcome#NOT_BINDABLE} with the detail {@value #NOT_BINDABLE_DETAIL} when the tip of an
     *         attempt holds an entry file under the held pseudonym already, bound or not, which a manual edit or a
     *         restore can leave, nothing written; the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} before the attach or while stale, the directory or, for contacts, the
     *         catalogs; or the passed-on outcome of a save that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> create(String authority, String subject, String name, Set<Membership> memberships,
            List<PersonEntry.Contact> contacts, Attestation attestation) {
        Objects.requireNonNull(authority, AUTHORITY_ARGUMENT);
        Objects.requireNonNull(subject, SUBJECT_ARGUMENT);
        Objects.requireNonNull(name, NAME_ARGUMENT);
        Objects.requireNonNull(memberships, MEMBERSHIPS_ARGUMENT);
        Objects.requireNonNull(contacts, CONTACTS_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        synchronized (writeLock) {
            // one refusal order: an unavailable directory, then malformed input, then the state
            Published published = state.get();
            StoreResult<String> unavailable = unavailable(published);
            if (unavailable != null) {
                return DirectoryResult.passOn(unavailable);
            }
            StoreResult<String> hash = SubjectHash.of(authority, subject);
            if (!hash.isOk()) {
                return DirectoryResult.passOn(hash);
            }
            String subjectHash = Objects.requireNonNull(hash.value());
            StoreResult<String> refusal = checkEntered(name, memberships);
            if (refusal != null) {
                return DirectoryResult.passOn(refusal);
            }
            Catalogs source = catalogs();
            StoreResult<List<PersonEntry.Contact>> checked = checkedContacts(source, contacts, List.of());
            if (!checked.isOk()) {
                return DirectoryResult.passOn(checked);
            }
            List<PersonEntry.Contact> entered = Objects.requireNonNull(checked.value());
            DirectoryResult<String> before = holder(Objects.requireNonNull(published).index(), subjectHash);
            if (before != null) {
                return before;
            }
            // the hold of the login is read directly: pseudonym(...) does not answer it before the save holds it
            String pseudonym = heldInMemory.get(subjectHash);
            if (pseudonym == null) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, NO_LOGIN));
            }
            LocalDate today = LocalDate.now(clock);
            // an index published since the held lookup may hold the subject hash under another pseudonym: answer that
            PersonIndex current = index();
            DirectoryResult<String> holder = current == null ? null : holder(current, subjectHash);
            if (holder != null) {
                return holder;
            }
            var created = new PersonIndex.Entry(subjectHash, today, today, new PersonEntry.Member(pseudonym, name,
                    memberships, entered, assigned(current, name, pseudonym), null));
            byte[] content = PersonYaml.entry(created.subjectHash(), created.confirmed(), created.member(),
                    created.since());
            if (tooLarge(content)) {
                return entryTooLarge();
            }
            List<GitTreeEdit> edits = List.of(new GitTreeEdit.Put(PersonSave.path(pseudonym), content));
            return writtenUnderHold("create", Caller.of(authority, subject), subjectHash, pseudonym, edits, attestation,
                    tip -> createdOnTip(tip, subjectHash, created, source));
        }
    }

    /**
     * What an index answers for a pair before a first login: the refusal while an entry file that does not read holds
     * the pair, also beside an entry that reads, then the pseudonym of the entry bound to it.
     *
     * @return the answer, or {@code null} for a pair the index knows no entry of
     */
    private static @Nullable DirectoryResult<String> holder(PersonIndex index, String subjectHash) {
        if (index.unreadableHolds(subjectHash)) {
            return pairUnreadable();
        }
        return index.pseudonymOf(subjectHash).map(DirectoryResult::ok).orElse(null);
    }

    /**
     * The decision of a create on one attempt: no entry on the tip, one that does not read included, may hold the subject
     * hash, no file may lie at the path of the new entry and {@code erasures.yaml} must not record its pseudonym; the
     * contacts must pass the check against the communication types, and the tip must admit a further entry file.
     */
    private static PersonSave.Decision createdOnTip(PersonSave.TipView tip, String subjectHash,
            PersonIndex.Entry created, @Nullable Catalogs source) {
        if (tip.unreadableHolds(subjectHash)) {
            return new PersonSave.Refuse(PersonSave.Reason.PAIR_UNREADABLE, null);
        }
        Optional<String> bound = tip.holderOf(subjectHash);
        if (bound.isPresent()) {
            return new PersonSave.Refuse(PersonSave.Reason.SUBJECT_HASH_BOUND, bound.get());
        }
        PersonEntry.Member member = created.member();
        if (tip.content(PersonSave.path(member.pseudonym())).isPresent()) {
            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_BOUND, null);
        }
        return switch (tip.erasure(member.pseudonym())) {
            case RECORDED -> new PersonSave.Refuse(PersonSave.Reason.PSEUDONYM_ERASED, null);
            case UNREADABLE -> new PersonSave.Refuse(PersonSave.Reason.ERASURES_UNREADABLE, null);
            case NOT_RECORDED -> contactsOnTip(source, member.contacts(), List.of())
                    .orElseGet(() -> newEntryAdmitted(tip, created));
        };
    }

    /**
     * Completes a first login by binding a chosen unbound entry (GDR-DIR-3): writes the subject hash of the pair, the
     * entered name, memberships and contacts and {@code confirmed} today into {@code persons/<pseudonym>.yaml} in one
     * commit,
     * keeping its {@code since}, its initials and every other line of the file, so the keys and comments an operator
     * added stay, and assigning initials to an entry written by hand without them (GDR-DIR-18); a
     * file that would then be larger than the reading reads is refused as {@value #ENTRY_TOO_LARGE}, and one that can
     * neither be edited line by line nor be rewritten in the canonical form without dropping a further key or a comment
     * as {@value #ENTRY_NOT_EDITABLE_DETAIL}. The pair is the caller of the commit: from before its save until the save
     * ends the bind holds the chosen pseudonym for the pair on its own thread, the one the writer resolves the author of
     * the save on, so the writer resolves it through its person directory as the author and {@code Actor} of the
     * commit, also when a login of the pair holds another pseudonym, and no login of the pair is needed; a resolution
     * of the pair on another thread meanwhile does not get the chosen pseudonym. After a save that binds, the pseudonym
     * a login held for the pair is dropped. The step
     * checks the entry on the tip of every attempt: it must
     * exist, be unbound and hold at least one of the entered memberships, no other entry may hold the subject hash, a
     * file that does not read included, and the contacts must pass the check against the communication types, those the entry holds counting as kept.
     * <p>
     * The refusals come in the order of {@link #pseudonym(String, String)}: an unavailable directory first, then
     * malformed input (the subject hash, the form of the pseudonym, the name, the memberships, the contacts), then the
     * state. Every rule of the contacts that needs no entry is checked before the chosen entry is looked up; only
     * whether a type is retired is state, judged against the chosen entry, since the contacts it holds count as kept.
     *
     * @param pseudonym   the pseudonym of the chosen unbound entry
     * @param authority   the authority the subject belongs to, without a line feed
     * @param subject     the subject within that authority
     * @param name        the name the user entered, non-blank
     * @param memberships the memberships the user entered
     * @param contacts    the contacts the user entered, possibly none, which replace those of the entry; the
     *                    application offers those of the entry as its prefill
     * @param attestation what the application attests about the user
     * @return {@link DirectoryOutcome#OK} with the pseudonym the pair is bound to: the chosen one, or that of the entry
     *         that held the subject hash already, in which case nothing is written;
     *         {@link DirectoryOutcome#NOT_BINDABLE} with the detail {@value #NOT_BINDABLE_DETAIL} for an entry that is
     *         bound or holds none of the memberships; the passed-on {@link GitOutcome#NOT_FOUND} with the detail
     *         {@value #NO_ENTRY} for a missing entry; the passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #NOT_A_PSEUDONYM}, {@value #BLANK_NAME}, {@value #BLANK_MEMBERSHIP}, {@value #ENTRY_TOO_LARGE},
     *         {@value #PAIR_UNREADABLE_DETAIL}, {@value #ENTRY_UNREADABLE_DETAIL} for a chosen entry whose file does not
     *         read, or {@value #CONTACTS_REFUSED_DETAIL}, or with the detail of a contact {@link Contacts} refuses, nothing
     *         written and the unbound entry kept as it is, or as
     *         {@link #pseudonym(String, String)} answers it; the passed-on {@link StoreOutcome#REFUSED} with the detail
     *         {@value #ENTRY_NOT_EDITABLE_DETAIL}, nothing written; the passed-on {@link StoreOutcome#UNAVAILABLE}
     *         before the attach or while stale, the directory or, for contacts, the catalogs; or the passed-on outcome
     *         of a save that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    // the seven arguments are the chosen entry, the pair, what the user entered and the attestation, none derived
    @SuppressWarnings("java:S107")
    public DirectoryResult<String> bind(String pseudonym, String authority, String subject, String name,
            Set<Membership> memberships, List<PersonEntry.Contact> contacts, Attestation attestation) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(authority, AUTHORITY_ARGUMENT);
        Objects.requireNonNull(subject, SUBJECT_ARGUMENT);
        Objects.requireNonNull(name, NAME_ARGUMENT);
        Objects.requireNonNull(memberships, MEMBERSHIPS_ARGUMENT);
        Objects.requireNonNull(contacts, CONTACTS_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        synchronized (writeLock) {
            Published current = state.get();
            StoreResult<String> unavailable = unavailable(current);
            if (unavailable != null) {
                return DirectoryResult.passOn(unavailable);
            }
            // one refusal order: an unavailable directory, then malformed input, then the state
            StoreResult<String> hash = SubjectHash.of(authority, subject);
            if (!hash.isOk()) {
                return DirectoryResult.passOn(hash);
            }
            String subjectHash = Objects.requireNonNull(hash.value());
            if (!Pseudonyms.isValid(pseudonym)) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM));
            }
            StoreResult<String> refusal = checkEntered(name, memberships);
            if (refusal != null) {
                return DirectoryResult.passOn(refusal);
            }
            // every rule that needs no entry, so all entered contacts count as kept here; a retired type is state and
            // is judged against the chosen entry below
            Catalogs source = catalogs();
            StoreResult<List<PersonEntry.Contact>> wellFormed = checkedContacts(source, contacts, contacts);
            if (!wellFormed.isOk()) {
                return DirectoryResult.passOn(wellFormed);
            }
            PersonIndex published = Objects.requireNonNull(current).index();
            DirectoryResult<String> holder = holder(published, subjectHash);
            if (holder != null) {
                return holder;
            }
            Optional<PersonIndex.Entry> chosen = published.member(pseudonym);
            if (chosen.isEmpty()) {
                return prefillRefused(missing(published, pseudonym));
            }
            if (bindRefusal(chosen.get(), memberships) != null) {
                return DirectoryResult.of(DirectoryOutcome.NOT_BINDABLE, NOT_BINDABLE_DETAIL);
            }
            StoreResult<List<PersonEntry.Contact>> checked = checkedContacts(source, contacts,
                    chosen.get().member().contacts());
            if (!checked.isOk()) {
                return DirectoryResult.passOn(checked);
            }
            var entered = new Entered(name, memberships, Objects.requireNonNull(checked.value()), null);
            LocalDate today = LocalDate.now(clock);
            byte[] content = PersonYaml.entry(subjectHash, today, entered.applyTo(chosen.get().member()),
                    chosen.get().since());
            if (tooLarge(content)) {
                return entryTooLarge();
            }
            String path = PersonSave.path(pseudonym);
            List<GitTreeEdit> edits = List.of(new GitTreeEdit.Put(path, content));
            return writtenUnderHold("bind", Caller.of(authority, subject), subjectHash, pseudonym, edits, attestation,
                    tip -> boundOnTip(tip, subjectHash, pseudonym, entered, source, today));
        }
    }

    /**
     * Saves the edits of a first login like {@link #written}, holding the chosen pseudonym for the pair from before the
     * save until it ends, so the writer, which resolves the author of every draft and save on the thread that calls it
     * ({@code StoreWriter}), resolves it as the author and {@code Actor} of the commit, whatever a concurrent
     * {@link #drop(String, String)} and {@link #login(String, String)} of the pair hold meanwhile. Only this thread sees
     * the hold, so no concurrent write of the pair is authored under a pseudonym not bound yet (GDR-DIR-7); the write
     * lock admits one bind or create at a time, {@code putIfAbsent} never replaces another call's hold and
     * {@code remove(key, value)} drops only the hold of this call.
     */
    private DirectoryResult<String> writtenUnderHold(String operation, Caller caller, String subjectHash,
            String pseudonym, List<GitTreeEdit> edits, Attestation attestation, PersonSave.Check check) {
        var hold = new BindHold(pseudonym, Thread.currentThread());
        boolean holding = heldForBind.putIfAbsent(subjectHash, hold) == null;
        try {
            return written(operation, caller, subjectHash, pseudonym, edits, attestation, check);
        } finally {
            if (holding) {
                heldForBind.remove(subjectHash, hold);
            }
        }
    }

    /**
     * The decision of a bind on one attempt: the entry must exist on the tip, be unbound and hold at least one of the
     * entered memberships, no other entry may hold the subject hash, and the entered contacts must pass the check
     * against the communication types, those the entry holds on the tip counting as kept.
     */
    private static PersonSave.Decision boundOnTip(PersonSave.TipView tip, String subjectHash, String pseudonym,
            Entered entered, @Nullable Catalogs source, LocalDate today) {
        if (tip.unreadableHolds(subjectHash)) {
            return new PersonSave.Refuse(PersonSave.Reason.PAIR_UNREADABLE, null);
        }
        Optional<String> bound = tip.holderOf(subjectHash);
        if (bound.isPresent()) {
            return new PersonSave.Refuse(PersonSave.Reason.SUBJECT_HASH_BOUND, bound.get());
        }
        String path = PersonSave.path(pseudonym);
        Optional<byte[]> file = tip.entryContent(pseudonym);
        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
        if (file.isEmpty() || onTip.isEmpty()) {
            return missing(tip, pseudonym);
        }
        PersonSave.Reason refused = bindRefusal(onTip.get(), entered.memberships());
        if (refused != null) {
            return new PersonSave.Refuse(refused, null);
        }
        PersonEntry.Member member = onTip.get().member();
        return contactsOnTip(source, entered.contacts(), member.contacts())
                .orElseGet(() -> ownedKeysWrittenOn(tip, path, file.get(), new PersonIndex.Entry(subjectHash, today,
                        onTip.get().since(), entered.applyTo(member)), BIND_KEYS));
    }

    /**
     * What a write enters into an entry: the name, the memberships, the contacts and the tags, the contacts and the
     * tags checked already.
     *
     * @param name        the name
     * @param memberships the memberships
     * @param contacts    the contacts, in their given order
     * @param tags        the tags, in their given order, or {@code null} for a write that sets none and keeps those
     *                    the entry stores
     */
    private record Entered(String name, Set<Membership> memberships, List<PersonEntry.Contact> contacts,
    @Nullable List<String> tags) {

        /** Returns the member with what was entered, keeping the pseudonym, initials and image reference it holds. */
        PersonEntry.Member applyTo(PersonEntry.Member member) {
            return new PersonEntry.Member(member.pseudonym(), name, memberships, contacts, member.initials(),
                    member.image(), tags == null ? member.tags() : tags);
        }
    }

    /** Returns a member with new contacts, keeping everything else it holds. */
    private static PersonEntry.Member withContacts(PersonEntry.Member member, List<PersonEntry.Contact> contacts) {
        return new PersonEntry.Member(member.pseudonym(), member.name(), member.memberships(), contacts,
                member.initials(), member.image(), member.tags());
    }

    /**
     * Checks the tags a write sets (GDR-DIR-12) against the tag catalogs the catalogs publish.
     *
     * @param source the catalogs of the attachment, or {@code null} before the attach
     * @param tags   the tags to set, or {@code null} for a write that sets none and keeps those the entry stores
     * @param kept   the tags the entry stores already, which may stay although retired
     * @return the tags; {@link StoreOutcome#MALFORMED} with the position and the rule of the first invalid tag;
     *         {@link StoreOutcome#UNAVAILABLE} when the catalogs are detached or stale or a tag catalog is unreadable
     */
    private static StoreResult<List<String>> checkedTags(@Nullable Catalogs source, @Nullable List<String> tags,
            Collection<String> kept) {
        if (tags == null || tags.isEmpty()) {
            return StoreResult.ok(List.of());
        }
        if (source == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        return PersonTags.check(tags, kept, source);
    }

    /**
     * Checks the tags a write sets on the tip of an attempt, against the tag catalogs the catalogs publish then.
     *
     * @return the refusal {@link PersonSave.Reason#TAGS_REFUSED} or {@link PersonSave.Reason#TAGS_UNAVAILABLE}, or
     *         empty when the tags pass
     */
    private static Optional<PersonSave.Decision> tagsOnTip(@Nullable Catalogs source, @Nullable List<String> tags,
            Collection<String> kept) {
        StoreResult<List<String>> checked = checkedTags(source, tags, kept);
        if (checked.isOk()) {
            return Optional.empty();
        }
        PersonSave.Reason reason = checked.outcome() == StoreOutcome.UNAVAILABLE
                ? PersonSave.Reason.TAGS_UNAVAILABLE : PersonSave.Reason.TAGS_REFUSED;
        return Optional.of(new PersonSave.Refuse(reason, null));
    }

    /** Returns the catalogs of the attachment, or {@code null} before the attach. */
    private synchronized @Nullable Catalogs catalogs() {
        return catalogs;
    }

    /**
     * Checks the contacts a write sets before its save, against the communication types of the attached catalogs; a
     * write that sets none does not read them.
     *
     * @param source   the catalogs, or {@code null} before the attach
     * @param contacts the contacts the write sets
     * @param kept     the contacts the entry holds, whose types may be retired since
     * @return {@link StoreOutcome#OK} with an immutable copy of the contacts; the refusal of {@link Contacts}, naming
     *         the position and the rule and never a value; or {@link StoreOutcome#UNAVAILABLE} while the catalogs are
     *         detached or stale
     */
    private static StoreResult<List<PersonEntry.Contact>> checkedContacts(@Nullable Catalogs source,
            List<PersonEntry.Contact> contacts, List<PersonEntry.Contact> kept) {
        if (contacts.isEmpty()) {
            return StoreResult.ok(List.of());
        }
        if (source == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        StoreResult<CatalogSnapshot> snapshot = source.current();
        if (!snapshot.isOk()) {
            return new StoreResult<>(snapshot.outcome(), null, snapshot.detail());
        }
        return Contacts.check(contacts, kept, Objects.requireNonNull(snapshot.value()));
    }

    /**
     * Checks the contacts a write sets on the tip of an attempt, against the communication types the catalogs publish
     * then, so a type retired or removed since the check before the save is caught; the check reads the published
     * snapshot in memory, without a lock, as befits a save step.
     *
     * @param source   the catalogs the write took before its save, or {@code null}
     * @param contacts the contacts the write sets, checked before the save
     * @param kept     the contacts the entry holds on the tip, none for a new entry
     * @return the refusal {@link PersonSave.Reason#CONTACTS_REFUSED} or {@link PersonSave.Reason#CONTACTS_UNAVAILABLE},
     *         or empty when the contacts pass
     */
    private static Optional<PersonSave.Decision> contactsOnTip(@Nullable Catalogs source,
            List<PersonEntry.Contact> contacts, List<PersonEntry.Contact> kept) {
        StoreResult<List<PersonEntry.Contact>> checked = checkedContacts(source, contacts, kept);
        if (checked.isOk()) {
            return Optional.empty();
        }
        PersonSave.Reason reason = checked.outcome() == StoreOutcome.UNAVAILABLE
                ? PersonSave.Reason.CONTACTS_UNAVAILABLE : PersonSave.Reason.CONTACTS_REFUSED;
        return Optional.of(new PersonSave.Refuse(reason, null));
    }

    /**
     * The decision to write the keys an operation owns into the entry file on the tip, keeping every other line of it:
     * refused as {@link PersonSave.Reason#ENTRY_NOT_EDITABLE} when no other line can be kept, the file neither editable
     * line by line nor rewritable in the canonical form without loss, and as {@link PersonSave.Reason#ENTRY_TOO_LARGE}
     * when the result would be larger than the reading reads.
     */
    private static PersonSave.Decision ownedKeysWritten(String path, byte[] file, PersonIndex.Entry entry,
            Set<PersonYaml.Key> owned) {
        byte @Nullable [] content = PersonYaml.updated(file, entry, owned);
        if (content == null) {
            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_NOT_EDITABLE, null);
        }
        if (tooLarge(content)) {
            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_TOO_LARGE, null);
        }
        return new PersonSave.Proceed(List.of(new GitTreeEdit.Put(path, content)));
    }

    /**
     * Like {@link #ownedKeysWritten}, assigning initials first to an entry that holds none, a file written by hand
     * (GDR-DIR-18): they are assigned against the initials the other entries on the tip hold, and the key
     * {@code initials} joins the keys the operation owns. An entry that holds initials keeps them.
     */
    private static PersonSave.Decision ownedKeysWrittenOn(PersonSave.TipView tip, String path, byte[] file,
            PersonIndex.Entry entry, Set<PersonYaml.Key> owned) {
        if (entry.member().initials() != null) {
            return ownedKeysWritten(path, file, entry, owned);
        }
        Set<PersonYaml.Key> keys = new HashSet<>(owned);
        keys.addAll(INITIALS_KEYS);
        return ownedKeysWritten(path, file, withAssignedInitials(tip, entry), keys);
    }

    /**
     * Returns an entry as an attested write writes it on a tip (GDR-DIR-18): unchanged when it holds initials,
     * otherwise, a file written by hand, with initials assigned against those the other entries on the tip hold.
     */
    private static PersonIndex.Entry withAssignedInitials(PersonSave.TipView tip, PersonIndex.Entry entry) {
        PersonEntry.Member member = entry.member();
        if (member.initials() != null) {
            return entry;
        }
        String initials = Initials.assign(member.name(), member.pseudonym(),
                tip.initialsOtherThan(member.pseudonym()));
        return new PersonIndex.Entry(entry.subjectHash(), entry.confirmed(), entry.since(),
                withInitials(member, initials));
    }

    /**
     * The decision about a new entry file on an attempt: refused as {@link PersonSave.Reason#TOO_MANY_ENTRIES} when the
     * entry files would exceed {@value PersonIndex#MAX_ENTRY_FILES}, so that every read of the directory would fail.
     * The listing of the view is the tree the draft's changes produce on the tip ({@code SaveStep.Attempt.paths}), so
     * it already counts the new file, which may therefore take the last entry file the reading takes; an edit of an
     * existing entry or a deletion adds no file and is not checked here. When another entry on the tip holds the
     * initials assigned before the save, a write saved meanwhile, the initials are assigned anew against the tip and the
     * entry file is put with them, so two entries never end with the same initials and the assignment never fails
     * (GDR-DIR-18); an entry file the new initials would make larger than the reading reads is refused as
     * {@link PersonSave.Reason#ENTRY_TOO_LARGE}.
     *
     * @param created the new entry as the draft writes it, with the initials assigned before the save
     */
    private static PersonSave.Decision newEntryAdmitted(PersonSave.TipView tip, PersonIndex.Entry created) {
        if (tip.entryFileCount() > PersonIndex.MAX_ENTRY_FILES) {
            return new PersonSave.Refuse(PersonSave.Reason.TOO_MANY_ENTRIES, null);
        }
        PersonEntry.Member member = created.member();
        String initials = member.initials();
        Set<String> taken = tip.initialsOtherThan(member.pseudonym());
        if (initials != null && !taken.contains(initials)) {
            return new PersonSave.Proceed(List.of());
        }
        PersonEntry.Member reassigned = withInitials(member,
                Initials.assign(member.name(), member.pseudonym(), taken));
        byte[] content = PersonYaml.entry(created.subjectHash(), created.confirmed(), reassigned, created.since());
        if (tooLarge(content)) {
            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_TOO_LARGE, null);
        }
        return new PersonSave.Proceed(List.of(new GitTreeEdit.Put(PersonSave.path(member.pseudonym()), content)));
    }

    /**
     * Assigns the initials of a new entry against the initials the current members of the published index hold
     * (GDR-DIR-18); the step of its save assigns them anew when the tip holds them meanwhile.
     *
     * @param published the published index, or {@code null} before the attach, when no member counts
     */
    private static String assigned(@Nullable PersonIndex published, String name, String pseudonym) {
        Set<String> taken = published == null ? Set.of() : published.initialsOtherThan(pseudonym);
        return Initials.assign(name, pseudonym, taken);
    }

    /** Returns a member with new initials, keeping everything else it holds. */
    private static PersonEntry.Member withInitials(PersonEntry.Member member, String initials) {
        return new PersonEntry.Member(member.pseudonym(), member.name(), member.memberships(), member.contacts(),
                initials, member.image(), member.tags());
    }

    /** The reason an entry cannot be bound with the entered memberships, or {@code null} when it can. */
    private static PersonSave.@Nullable Reason bindRefusal(PersonIndex.Entry entry, Set<Membership> memberships) {
        if (entry.bound()) {
            return PersonSave.Reason.ENTRY_BOUND;
        }
        boolean matching = entry.member().memberships().stream().anyMatch(memberships::contains);
        return matching ? null : PersonSave.Reason.NO_MATCHING_MEMBERSHIP;
    }

    /** Checks the entered name and memberships; the refusal names the rule only, never a value. */
    private static @Nullable StoreResult<String> checkEntered(String name, Set<Membership> memberships) {
        if (name.isBlank() || PersonYaml.hasUnpairedSurrogate(name)) {
            return StoreResult.of(StoreOutcome.MALFORMED, BLANK_NAME);
        }
        if (hasBlank(memberships)) {
            return StoreResult.of(StoreOutcome.MALFORMED, BLANK_MEMBERSHIP);
        }
        return null;
    }

    /**
     * Tells whether an entry file is larger than the reading reads ({@value DirectoryYaml#MAX_FILE_BYTES} bytes), so that
     * it would be left out once saved.
     */
    private static boolean tooLarge(byte[] content) {
        return content.length > DirectoryYaml.MAX_FILE_BYTES;
    }

    /** The refusal of an entry file the reading would leave out; it names no value. */
    private static <V> DirectoryResult<V> entryTooLarge() {
        return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, ENTRY_TOO_LARGE));
    }

    /** Tells whether a membership has a blank or unwritable team or role. */
    private static boolean hasBlank(Set<Membership> memberships) {
        return memberships.stream().anyMatch(membership -> membership.team().isBlank() || membership.role().isBlank()
                || PersonYaml.hasUnpairedSurrogate(membership.team())
                || PersonYaml.hasUnpairedSurrogate(membership.role()));
    }

    /**
     * Saves an unbound entry prefilled by an administrator (GDR-DIR-7): {@code persons/<pseudonym>.yaml} under a new
     * pseudonym, with the name, the memberships, the initials assigned to it (GDR-DIR-18), {@code since} today, and
     * neither {@code subject-hash} nor
     * {@code confirmed}, onto {@code main}; the administrator is the author and the {@code Actor} of the commit. The
     * entry resolves like a bound one and is a binding candidate, a match of {@link #find(PersonQuery)} for the unbound
     * entries holding a membership, until a first login binds it. It holds no tags;
     * {@link #saveUnbound(Caller, Attestation, String, Set, List, List)} sets them.
     * The new entry file is refused when the tip of an attempt holds {@value PersonIndex#MAX_ENTRY_FILES} entry files
     * already, since every read of the directory would fail with one more; it may take the last of them.
     *
     * @param administrator the administrator who saves the entry, whose pseudonym the writer resolves through its
     *                      person directory; it must name a bound entry, before the save and on the tip of every
     *                      attempt, so neither the pseudonym of an unbound entry, which authors no save before its
     *                      binding, nor that of an entry erased meanwhile authors the save
     * @param attestation   what the application attests about the administrator
     * @param name          the name of the person, non-blank
     * @param memberships   the memberships, at least one
     * @param contacts      the contacts of the person, possibly none, checked against the communication types before
     *                      the save and on the tip of every attempt
     * @return {@link DirectoryOutcome#OK} with the new pseudonym; the passed-on non-success of the resolution of the
     *         administrator's pseudonym, nothing written; the passed-on {@link StoreOutcome#MALFORMED} with the
     *         detail {@value #BLANK_NAME}, {@value #NO_MEMBERSHIP}, {@value #BLANK_MEMBERSHIP},
     *         {@value #ENTRY_TOO_LARGE} or {@value #CONTACTS_REFUSED_DETAIL}, or with the detail of a contact
     *         {@link Contacts} refuses; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail {@value #AUTHOR_NOT_BOUND_DETAIL} for an administrator
     *         whose pseudonym names no bound entry, or with {@value #TOO_MANY_ENTRIES_DETAIL}, nothing written; the
     *         passed-on
     *         {@link StoreOutcome#UNAVAILABLE} before the attach or while stale, the directory or, for contacts, the
     *         catalogs; or the passed-on outcome of a save that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> saveUnbound(Caller administrator, Attestation attestation, String name,
            Set<Membership> memberships, List<PersonEntry.Contact> contacts) {
        return saveUnbound(administrator, attestation, name, memberships, contacts, List.of());
    }

    /**
     * Saves an unbound entry prefilled by an administrator together with the tags of the person (GDR-DIR-7,
     * GDR-DIR-12), as {@link #saveUnbound(Caller, Attestation, String, Set, List)} saves it. Each tag must be a
     * reference to an entry that is not retired of a tag catalog that applies to persons, none twice, and at most one
     * of a catalog of the cardinality {@code one}; the tags are checked before the save and on the tip of every
     * attempt, against the tag catalogs the catalogs publish then. A tag is personal data: no detail, log line or
     * commit message carries one, a refusal names its position and the rule.
     *
     * @param administrator the administrator who saves the entry
     * @param attestation   what the application attests about the administrator
     * @param name          the name of the person, non-blank
     * @param memberships   the memberships, at least one
     * @param contacts      the contacts of the person, possibly none
     * @param tags          the tags of the person, possibly none
     * @return as {@link #saveUnbound(Caller, Attestation, String, Set, List)}; and the passed-on
     *         {@link StoreOutcome#MALFORMED} with {@code tags[<index>]: } and the rule of the first tag
     *         {@link PersonTags} refuses, or with the detail {@value #TAGS_REFUSED_DETAIL} for tags refused on the tip
     *         of an attempt, or the passed-on {@link StoreOutcome#UNAVAILABLE} while the catalogs are detached or
     *         stale or the tag catalog of a tag is unreadable, nothing written
     * @throws NullPointerException if an argument is {@code null}, or a tag the check of the tags reaches
     */
    public DirectoryResult<String> saveUnbound(Caller administrator, Attestation attestation, String name,
            Set<Membership> memberships, List<PersonEntry.Contact> contacts, List<String> tags) {
        Objects.requireNonNull(administrator, ADMINISTRATOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(name, NAME_ARGUMENT);
        Objects.requireNonNull(memberships, MEMBERSHIPS_ARGUMENT);
        Objects.requireNonNull(contacts, CONTACTS_ARGUMENT);
        Objects.requireNonNull(tags, PersonIndex.TAGS);
        synchronized (writeLock) {
            Published current = state.get();
            StoreResult<String> unavailable = unavailable(current);
            if (unavailable != null) {
                return DirectoryResult.passOn(unavailable);
            }
            StoreResult<String> refusal = checkPrefilled(name, memberships);
            if (refusal != null) {
                return DirectoryResult.passOn(refusal);
            }
            Catalogs source = catalogs();
            StoreResult<List<PersonEntry.Contact>> checked = checkedContacts(source, contacts, List.of());
            if (!checked.isOk()) {
                return DirectoryResult.passOn(checked);
            }
            List<PersonEntry.Contact> entered = Objects.requireNonNull(checked.value());
            StoreResult<List<String>> checkedTags = checkedTags(source, tags, List.of());
            if (!checkedTags.isOk()) {
                return DirectoryResult.passOn(checkedTags);
            }
            List<String> set = Objects.requireNonNull(checkedTags.value());
            StoreResult<String> resolved = authorPseudonym(administrator);
            if (!resolved.isOk()) {
                return DirectoryResult.passOn(resolved);
            }
            String author = Objects.requireNonNull(resolved.value());
            if (!namesBound(Objects.requireNonNull(current).index(), author)) {
                return prefillRefused(PersonSave.Reason.AUTHOR_NOT_BOUND);
            }
            String pseudonym = newPseudonym.get();
            String path = PersonSave.path(pseudonym);
            var created = new PersonIndex.Entry(null, null, LocalDate.now(clock), new PersonEntry.Member(pseudonym,
                    name, memberships, entered, assigned(Objects.requireNonNull(current).index(), name, pseudonym),
                    null, set));
            byte[] content = PersonYaml.entry(null, null, created.member(), created.since());
            if (tooLarge(content)) {
                return entryTooLarge();
            }
            PersonSave.Result result = saved("saveUnbound", administrator.expecting(author), pseudonym,
                    List.of(new GitTreeEdit.Put(path, content)), attestation, tip -> {
                        if (!namesBound(tip, author)) {
                            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
                        }
                        if (tip.content(path).isPresent()) {
                            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_EXISTS, null);
                        }
                        return contactsOnTip(source, entered, List.of())
                                .or(() -> tagsOnTip(source, set, List.of()))
                                .orElseGet(() -> newEntryAdmitted(tip, created));
                    });
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(pseudonym);
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /**
     * Changes the name, the memberships, the contacts and the tags of an unbound entry (GDR-DIR-7, GDR-DIR-12), keeping
     * its pseudonym,
     * {@code since} and every other line of the file, so the keys and comments an operator added stay, in one commit on
     * {@code main} authored by the administrator; a file that would then be larger than the reading reads is refused as
     * {@value #ENTRY_TOO_LARGE}, and one that can neither be edited line by line nor be rewritten in the canonical form
     * without dropping a further key or a comment as {@value #ENTRY_NOT_EDITABLE_DETAIL}. The step checks the entry on
     * the tip of every attempt:
     * it must exist and be unbound, the contacts must pass the check against the communication types, those the
     * entry holds on the tip counting as kept, and the tags must pass the check against the tag catalogs: the save
     * writes exactly the tags of the given entry, so a tag the entry stores and the given entry lacks is dropped, and
     * a retired tag may stay only when the entry stores it on the tip. A bound entry is refused: its name and memberships change
     * through {@link #saveNameAndMemberships(Caller, Attestation, String, String, Set)}, its contacts through
     * {@link #saveContacts(Caller, Attestation, String, List)}.
     *
     * @param administrator the administrator who changes the entry, whose pseudonym the writer resolves through its
     *                      person directory; it must name a bound entry, before the save and on the tip of every
     *                      attempt
     * @param attestation   what the application attests about the administrator
     * @param entry         the entry with its pseudonym, the new name, non-blank, the new memberships, at least one,
     *                      the new contacts, possibly none, and the new tags, possibly none; its initials and image
     *                      reference are not written
     * @return {@link DirectoryOutcome#OK} with the entry as the save wrote it on the tip, with the initials it holds
     *         or, for a file written by hand without them, those the save assigned (GDR-DIR-18); the passed-on
     *         non-success of the resolution of the
     *         administrator's pseudonym, nothing written; the passed-on {@link StoreOutcome#REFUSED} with the
     *         detail {@value #ENTRY_BOUND_DETAIL} for an entry that is bound, before the save or meanwhile, with
     *         {@value #AUTHOR_NOT_BOUND_DETAIL} for an administrator whose pseudonym names no bound entry, or with
     *         {@value #ENTRY_NOT_EDITABLE_DETAIL}, nothing written and the entry kept as it is; the passed-on
     *         {@link GitOutcome#NOT_FOUND} with the detail {@value #NO_ENTRY};
     *         the passed-on {@link StoreOutcome#MALFORMED} with the detail {@value #NOT_A_PSEUDONYM},
     *         {@value #ENTRY_UNREADABLE_DETAIL} for an entry whose file does not read,
     *         {@value #BLANK_NAME}, {@value #NO_MEMBERSHIP}, {@value #BLANK_MEMBERSHIP}, {@value #ENTRY_TOO_LARGE},
     *         {@value #CONTACTS_REFUSED_DETAIL} or {@value #TAGS_REFUSED_DETAIL}, or with the detail of a contact
     *         {@link Contacts} refuses or of a tag {@link PersonTags} refuses, which names its position and the rule,
     *         nothing written and the entry kept as it is; the passed-on {@link StoreOutcome#UNAVAILABLE} before the
     *         attach or while stale, the directory or, for contacts and tags, the catalogs, or for a tag whose catalog
     *         is unreadable; or the passed-on outcome of a save that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<PersonEntry.Member> save(Caller administrator, Attestation attestation,
            PersonEntry.Member entry) {
        Objects.requireNonNull(administrator, ADMINISTRATOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(entry, "entry");
        synchronized (writeLock) {
            Published current = state.get();
            StoreResult<PersonEntry.Member> unavailable = unavailable(current);
            if (unavailable != null) {
                return DirectoryResult.passOn(unavailable);
            }
            String pseudonym = entry.pseudonym();
            if (!Pseudonyms.isValid(pseudonym)) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM));
            }
            StoreResult<String> refusal = checkPrefilled(entry.name(), entry.memberships());
            if (refusal != null) {
                return DirectoryResult.passOn(refusal);
            }
            StoreResult<String> resolved = authorPseudonym(administrator);
            if (!resolved.isOk()) {
                return DirectoryResult.passOn(resolved);
            }
            String author = Objects.requireNonNull(resolved.value());
            PersonIndex published = Objects.requireNonNull(current).index();
            if (!namesBound(published, author)) {
                return prefillRefused(PersonSave.Reason.AUTHOR_NOT_BOUND);
            }
            Optional<PersonIndex.Entry> before = published.member(pseudonym);
            if (before.isEmpty()) {
                return prefillRefused(missing(published, pseudonym));
            }
            if (before.get().bound()) {
                return prefillRefused(PersonSave.Reason.ENTRY_BOUND);
            }
            Catalogs source = catalogs();
            StoreResult<List<PersonEntry.Contact>> checked = checkedContacts(source, entry.contacts(),
                    before.get().member().contacts());
            if (!checked.isOk()) {
                return DirectoryResult.passOn(checked);
            }
            StoreResult<List<String>> checkedTags = checkedTags(source, entry.tags(), before.get().member().tags());
            if (!checkedTags.isOk()) {
                return DirectoryResult.passOn(checkedTags);
            }
            var entered = new Entered(entry.name(), entry.memberships(), Objects.requireNonNull(checked.value()),
                    Objects.requireNonNull(checkedTags.value()));
            String path = PersonSave.path(pseudonym);
            PersonEntry.Member changed = entered.applyTo(before.get().member());
            byte[] content = PersonYaml.entry(null, null, changed, before.get().since());
            if (tooLarge(content)) {
                return entryTooLarge();
            }
            // the entry as the attempt that lands writes it, its initials included when that attempt assigns them
            AtomicReference<PersonEntry.Member> written = new AtomicReference<>(changed);
            PersonSave.Result result = saved("save", administrator.expecting(author), pseudonym,
                    List.of(new GitTreeEdit.Put(path, content)), attestation,
                    tip -> prefilledOnTip(tip, pseudonym, author, source, entered, written));
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(written.get());
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /**
     * The decision of the administrator's change of an unbound entry on one attempt: the author's pseudonym must name
     * a bound entry, the entry must exist on the tip and be unbound, and the contacts must pass the check against
     * the communication types; then the name, the memberships and the contacts are written into the entry file,
     * keeping every other line of it, with the initials the save assigns to an entry that holds none.
     *
     * @param written receives the entry as this attempt writes it
     */
    private PersonSave.Decision prefilledOnTip(PersonSave.TipView tip, String pseudonym, String author,
            Catalogs source, Entered entered, AtomicReference<PersonEntry.Member> written) {
        if (!namesBound(tip, author)) {
            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
        }
        String path = PersonSave.path(pseudonym);
        Optional<byte[]> file = tip.entryContent(pseudonym);
        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
        if (file.isEmpty() || onTip.isEmpty()) {
            return missing(tip, pseudonym);
        }
        if (onTip.get().bound()) {
            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_BOUND, null);
        }
        PersonEntry.Member member = onTip.get().member();
        return contactsOnTip(source, entered.contacts(), member.contacts())
                .or(() -> tagsOnTip(source, entered.tags(), member.tags())).orElseGet(() -> {
            var onThisTip = new PersonIndex.Entry(null, null, onTip.get().since(), entered.applyTo(member));
            written.set(withAssignedInitials(tip, onThisTip).member());
            return ownedKeysWrittenOn(tip, path, file.get(), onThisTip, SAVE_KEYS);
        });
    }

    /** Checks the name and the memberships of a prefilled entry: as entered at a first login, and at least one. */
    private static @Nullable StoreResult<String> checkPrefilled(String name, Set<Membership> memberships) {
        StoreResult<String> refusal = checkEntered(name, memberships);
        if (refusal == null && memberships.isEmpty()) {
            return StoreResult.of(StoreOutcome.MALFORMED, NO_MEMBERSHIP);
        }
        return refusal;
    }

    /**
     * Resolves the pseudonym of the caller of an administrative write through the attached writer, as the store
     * resolves the author of the commit. The write then expects that pseudonym ({@link Caller#expecting(String)}), so
     * a directory that answers another one for the save ends it as a conflict instead of authoring it unchecked.
     *
     * @return {@link StoreOutcome#OK} with the pseudonym; the non-success of the resolution; or
     *         {@link StoreOutcome#UNAVAILABLE} with the detail {@value #NOT_ATTACHED} before the attach
     */
    private StoreResult<String> authorPseudonym(Caller caller) {
        StoreWriter target;
        synchronized (this) {
            target = writer;
        }
        if (target == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        return target.pseudonym(caller);
    }

    /** The result of a first login or an erasure of a pair an entry file holds that does not read. */
    private static <V> DirectoryResult<V> pairUnreadable() {
        return prefillRefused(PersonSave.Reason.PAIR_UNREADABLE);
    }

    /** The reason a write of an entry the published index does not give is refused: it is missing or does not read. */
    private static PersonSave.Reason missing(PersonIndex published, String pseudonym) {
        return published.unreadable(pseudonym) ? PersonSave.Reason.ENTRY_UNREADABLE : PersonSave.Reason.ENTRY_MISSING;
    }

    /** The refusal of a write of an entry the tip of an attempt does not give: it is missing or does not read. */
    private static PersonSave.Refuse missing(PersonSave.TipView tip, String pseudonym) {
        return new PersonSave.Refuse(tip.unreadable(pseudonym) ? PersonSave.Reason.ENTRY_UNREADABLE
                : PersonSave.Reason.ENTRY_MISSING, null);
    }

    /** Maps the reason an administrative write, a prefilled entry, a confirmation or an erasure, is refused. */
    private static <V> DirectoryResult<V> prefillRefused(PersonSave.Reason reason) {
        return switch (reason) {
            case ENTRY_MISSING -> DirectoryResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND,
                    NO_ENTRY)));
            case ENTRY_UNREADABLE -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    ENTRY_UNREADABLE_DETAIL));
            case PAIR_UNREADABLE -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    PAIR_UNREADABLE_DETAIL));
            case ENTRY_EXISTS -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, ENTRY_EXISTS_DETAIL));
            case PSEUDONYM_ERASED -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, ERASED_DETAIL));
            case ENTRY_UNBOUND -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, NOT_BOUND_DETAIL));
            case ENTRY_TOO_LARGE -> entryTooLarge();
            case ENTRY_NOT_EDITABLE -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED,
                    ENTRY_NOT_EDITABLE_DETAIL));
            case ERASURES_NOT_A_SEQUENCE -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    ERASURES_DETAIL));
            case ERASURES_TOO_LARGE -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED,
                    ERASURES_FULL_DETAIL));
            case ERASURES_UNREADABLE -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    ERASURES_UNREADABLE_DETAIL));
            case TOO_MANY_ENTRIES -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED,
                    TOO_MANY_ENTRIES_DETAIL));
            case CONTACTS_REFUSED -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED,
                    CONTACTS_REFUSED_DETAIL));
            case CONTACTS_UNAVAILABLE -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE,
                    CONTACTS_UNAVAILABLE_DETAIL));
            case TAGS_REFUSED -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, TAGS_REFUSED_DETAIL));
            case TAGS_UNAVAILABLE -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.UNAVAILABLE,
                    TAGS_UNAVAILABLE_DETAIL));
            case AUTHOR_NOT_BOUND -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED,
                    AUTHOR_NOT_BOUND_DETAIL));
            case INITIALS_TAKEN -> DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED,
                    INITIALS_TAKEN_DETAIL));
            case ENTRY_BOUND, SUBJECT_HASH_BOUND, NO_MATCHING_MEMBERSHIP ->
                DirectoryResult.passOn(StoreResult.of(StoreOutcome.REFUSED, ENTRY_BOUND_DETAIL));
        };
    }

    /**
     * Confirms a bound entry (GDR-DIR-5): sets its {@code confirmed} to today in one commit on {@code main}, keeping
     * every other line of the file. The author's pseudonym must name a bound entry, before the save and on the tip of
     * every attempt, so an author whose entry was erased or removed on {@code main} confirms nothing. The step checks
     * the entry on the tip of every attempt: it must exist and be bound,
     * the confirmed file must stay within the bound of the reading, {@value DirectoryYaml#MAX_FILE_BYTES} bytes, and a
     * file that can neither be edited line by line nor be rewritten in the canonical form without dropping a further
     * key or a comment is refused rather than rewritten.
     *
     * @param pseudonym   the pseudonym of the bound entry
     * @param author      the caller of the commit, the person who confirms or an administrator, whose pseudonym the
     *                    writer resolves through its person directory and must name a bound entry
     * @param attestation what the application attests about the author
     * @return {@link DirectoryOutcome#OK} with the pseudonym; the passed-on non-success of the resolution of the
     *         author's pseudonym, nothing written; the passed-on {@link GitOutcome#NOT_FOUND} with the detail
     *         {@value #NO_ENTRY} for a missing entry; the passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #ENTRY_UNREADABLE_DETAIL} for an entry whose file does not read; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail
     *         {@value #NOT_BOUND_DETAIL} for an unbound entry, {@value #AUTHOR_NOT_BOUND_DETAIL} for an author whose
     *         pseudonym names no bound entry, or {@value #ENTRY_NOT_EDITABLE_DETAIL}, nothing written; the passed-on
     *         {@link StoreOutcome#MALFORMED} with the detail {@value #NOT_A_PSEUDONYM}, or with
     *         {@value #ENTRY_TOO_LARGE} for a confirmed file the reading would leave out, nothing written; the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} before the attach or while stale; or the passed-on outcome of a save that
     *         failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> confirm(String pseudonym, Caller author, Attestation attestation) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        return confirmed(pseudonym, author, attestation, new Confirmed(null, null));
    }

    /**
     * Confirms a bound entry together with its contacts (GDR-DIR-5): sets its {@code confirmed} to today and its
     * {@code contacts} to the confirmed ones in one commit on {@code main}, keeping every other line of the file, so
     * the periodic confirmation covers the contacts as well. It checks as
     * {@link #confirm(String, Caller, Attestation)} does, the author's pseudonym included; the contacts must pass the
     * check against the communication types before the save and on the tip of every attempt, those the entry holds
     * counting as kept.
     *
     * @param pseudonym   the pseudonym of the bound entry
     * @param author      the caller of the commit, the person who confirms or an administrator, whose pseudonym the
     *                    writer resolves through its person directory
     * @param attestation what the application attests about the author
     * @param contacts    the confirmed contacts, possibly none, which replace those of the entry
     * @return as {@link #confirm(String, Caller, Attestation)}; and the
     *         passed-on {@link StoreOutcome#MALFORMED} with the detail {@value #CONTACTS_REFUSED_DETAIL} or with the
     *         detail of a contact {@link Contacts} refuses, or the passed-on {@link StoreOutcome#UNAVAILABLE} while the
     *         directory or the catalogs are detached or stale, nothing written
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> confirm(String pseudonym, Caller author, Attestation attestation,
            List<PersonEntry.Contact> contacts) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(contacts, CONTACTS_ARGUMENT);
        return confirmed(pseudonym, author, attestation, new Confirmed(contacts, null));
    }

    /**
     * Confirms a bound entry together with its contacts and its tags (GDR-DIR-5, GDR-DIR-12): sets its
     * {@code confirmed} to today, its {@code contacts} to the confirmed ones and its {@code tags} to the confirmed
     * ones in one commit on {@code main}, keeping every other line of the file, so the periodic confirmation covers
     * the tags as well. It checks as {@link #confirm(String, Caller, Attestation, List)} does. The tags must pass the
     * check against the tag catalogs before the save and on the tip of every attempt: each a reference to an entry of
     * a tag catalog that applies to persons, none twice, at most one of a catalog of the cardinality {@code one}, and
     * a retired tag only when the entry stores it already. The confirmation writes exactly the given tags, so a tag
     * the entry stores and the list lacks is dropped; a confirmation without tags,
     * {@link #confirm(String, Caller, Attestation)} or {@link #confirm(String, Caller, Attestation, List)}, keeps the
     * tags as the entry stores them.
     *
     * @param pseudonym   the pseudonym of the bound entry
     * @param author      the caller of the commit, the person who confirms or an administrator
     * @param attestation what the application attests about the author
     * @param contacts    the confirmed contacts, possibly none, which replace those of the entry
     * @param tags        the confirmed tags, possibly none, which replace those of the entry
     * @return as {@link #confirm(String, Caller, Attestation, List)}; and the passed-on {@link StoreOutcome#MALFORMED}
     *         with {@code tags[<index>]: } and the rule of the first tag {@link PersonTags} refuses, or with the detail
     *         {@value #TAGS_REFUSED_DETAIL} for tags refused on the tip of an attempt, or the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} while the catalogs are detached or stale or the tag catalog of a tag is
     *         unreadable, nothing written
     * @throws NullPointerException if an argument is {@code null}, or a tag the check of the tags reaches
     */
    public DirectoryResult<String> confirm(String pseudonym, Caller author, Attestation attestation,
            List<PersonEntry.Contact> contacts, List<String> tags) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(contacts, CONTACTS_ARGUMENT);
        Objects.requireNonNull(tags, PersonIndex.TAGS);
        return confirmed(pseudonym, author, attestation, new Confirmed(contacts, tags));
    }

    /**
     * What a confirmation writes beside the date: the contacts and the tags, each {@code null} when the confirmation
     * keeps what the entry holds on the tip.
     */
    private record Confirmed(@Nullable List<PersonEntry.Contact> contacts, @Nullable List<String> tags) {

        /** Returns the keys the confirmation writes. */
        Set<PersonYaml.Key> keys() {
            Set<PersonYaml.Key> keys = EnumSet.of(PersonYaml.Key.CONFIRMED);
            if (contacts != null) {
                keys.add(PersonYaml.Key.CONTACTS);
            }
            if (tags != null) {
                keys.add(PersonYaml.Key.TAGS);
            }
            return keys;
        }

        /** Returns a member with the confirmed contacts and tags, each kept when the confirmation names none. */
        PersonEntry.Member applyTo(PersonEntry.Member member) {
            return new PersonEntry.Member(member.pseudonym(), member.name(), member.memberships(),
                    contacts == null ? member.contacts() : contacts, member.initials(), member.image(),
                    tags == null ? member.tags() : tags);
        }
    }

    /**
     * Confirms a bound entry, with the confirmed contacts and tags or keeping those it holds.
     *
     * @param given what the confirmation writes beside the date: the contacts and the tags, each {@code null} to keep
     *              those of the entry
     */
    private DirectoryResult<String> confirmed(String pseudonym, Caller author, Attestation attestation,
            Confirmed given) {
        synchronized (writeLock) {
            StoreResult<String> resolved = authorPseudonym(author);
            if (!resolved.isOk()) {
                return DirectoryResult.passOn(resolved);
            }
            String authorPseudonym = Objects.requireNonNull(resolved.value());
            StoreResult<PersonIndex.Entry> found = administered(pseudonym, authorPseudonym);
            if (!found.isOk()) {
                return DirectoryResult.passOn(found);
            }
            PersonIndex.Entry before = Objects.requireNonNull(found.value());
            if (!before.bound()) {
                return prefillRefused(PersonSave.Reason.ENTRY_UNBOUND);
            }
            Catalogs source = catalogs();
            StoreResult<Confirmed> checked = checkedConfirmation(source, given, before.member());
            if (!checked.isOk()) {
                return DirectoryResult.passOn(checked);
            }
            // the contacts and tags the confirmation writes, each null when it keeps those the entry holds on the tip
            Confirmed written = Objects.requireNonNull(checked.value());
            LocalDate today = LocalDate.now(clock);
            String path = PersonSave.path(pseudonym);
            byte[] content = PersonYaml.entry(before.subjectHash(), today, written.applyTo(before.member()),
                    before.since());
            PersonSave.Result result = saved("confirm", author.expecting(authorPseudonym), pseudonym,
                    List.of(new GitTreeEdit.Put(path, content)), attestation,
                    tip -> confirmedOnTip(tip, pseudonym, authorPseudonym, source, today, written));
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(pseudonym);
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /** Checks the contacts and the tags a confirmation writes, those the entry holds counting as kept. */
    private static StoreResult<Confirmed> checkedConfirmation(@Nullable Catalogs source, Confirmed given,
            PersonEntry.Member held) {
        @Nullable List<PersonEntry.Contact> contacts = given.contacts();
        if (contacts != null) {
            StoreResult<List<PersonEntry.Contact>> checked = checkedContacts(source, contacts, held.contacts());
            if (!checked.isOk()) {
                return new StoreResult<>(checked.outcome(), null, checked.detail());
            }
            contacts = checked.value();
        }
        @Nullable List<String> tags = given.tags();
        if (tags != null) {
            StoreResult<List<String>> checked = checkedTags(source, tags, held.tags());
            if (!checked.isOk()) {
                return new StoreResult<>(checked.outcome(), null, checked.detail());
            }
            tags = checked.value();
        }
        return StoreResult.ok(new Confirmed(contacts, tags));
    }

    /**
     * The decision of a confirmation on one attempt: the author's pseudonym must name a bound entry, with or without
     * contacts and tags, and the entry must exist on the tip and be bound; then {@code confirmed} is set to today.
     * With contacts they must pass the check against the communication types, and with tags they must pass the check
     * against the tag catalogs, those the entry holds on the tip counting as kept; they are written with the date,
     * keeping every other line of the file.
     *
     * @param written what the confirmation writes beside the date: the contacts and the tags, each {@code null} to
     *                keep those of the entry
     */
    private PersonSave.Decision confirmedOnTip(PersonSave.TipView tip, String pseudonym, String author,
            Catalogs source, LocalDate today, Confirmed written) {
        if (!namesBound(tip, author)) {
            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
        }
        String path = PersonSave.path(pseudonym);
        Optional<byte[]> file = tip.entryContent(pseudonym);
        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
        if (file.isEmpty() || onTip.isEmpty()) {
            return missing(tip, pseudonym);
        }
        if (!onTip.get().bound()) {
            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_UNBOUND, null);
        }
        PersonIndex.Entry bound = onTip.get();
        @Nullable List<PersonEntry.Contact> contacts = written.contacts();
        Optional<PersonSave.Decision> refused = contacts == null ? Optional.empty()
                : contactsOnTip(source, contacts, bound.member().contacts());
        return refused.or(() -> tagsOnTip(source, written.tags(), bound.member().tags()))
                .orElseGet(() -> ownedKeysWrittenOn(tip, path, file.get(), new PersonIndex.Entry(bound.subjectHash(),
                        today, bound.since(), written.applyTo(bound.member())), written.keys()));
    }

    /**
     * Changes the contacts of a bound entry (GDR-DIR-2, GDR-DIR-16): sets its {@code contacts} in one commit on
     * {@code main}, keeping every other line of the file, so its name and memberships stay as they are. The person, the pair of the entry, or an administrator may call it at any time; the
     * author's pseudonym must name a bound entry, which the pair's own pseudonym does. The contacts are checked against
     * the communication types before the save and on the tip of every attempt, those the entry holds counting as kept.
     * The step also checks on the tip of every attempt that the entry exists and is bound and that the author's
     * pseudonym names a bound entry; a file that would then be larger than the reading reads is refused as
     * {@value #ENTRY_TOO_LARGE}, and one that can neither be edited line by line nor be rewritten in the canonical form
     * without dropping a further key or a comment as {@value #ENTRY_NOT_EDITABLE_DETAIL}. No detail, log line or
     * commit message names a contact value.
     *
     * @param author      the caller of the commit, the person of the entry or an administrator, whose pseudonym the
     *                    writer resolves through its person directory
     * @param attestation what the application attests about the author
     * @param pseudonym   the pseudonym of the bound entry
     * @param contacts    the contacts, possibly none, which replace those of the entry
     * @return {@link DirectoryOutcome#OK} with the pseudonym; the passed-on non-success of the resolution of the
     *         author's pseudonym, nothing written; the passed-on {@link GitOutcome#NOT_FOUND} with the detail
     *         {@value #NO_ENTRY} for a missing entry; the passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #ENTRY_UNREADABLE_DETAIL} for an entry whose file does not read; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail
     *         {@value #NOT_BOUND_DETAIL} for an unbound entry, {@value #AUTHOR_NOT_BOUND_DETAIL} for an author whose
     *         pseudonym names no bound entry, or {@value #ENTRY_NOT_EDITABLE_DETAIL}, nothing written; the passed-on
     *         {@link StoreOutcome#MALFORMED} with the detail {@value #NOT_A_PSEUDONYM}, {@value #ENTRY_TOO_LARGE} or
     *         {@value #CONTACTS_REFUSED_DETAIL}, or with the detail of a contact {@link Contacts} refuses, nothing
     *         written; the passed-on {@link StoreOutcome#UNAVAILABLE} before the attach or while stale, the directory
     *         or the catalogs; or the passed-on outcome of a save that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> saveContacts(Caller author, Attestation attestation, String pseudonym,
            List<PersonEntry.Contact> contacts) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(contacts, CONTACTS_ARGUMENT);
        synchronized (writeLock) {
            StoreResult<String> resolved = authorPseudonym(author);
            if (!resolved.isOk()) {
                return DirectoryResult.passOn(resolved);
            }
            String authorPseudonym = Objects.requireNonNull(resolved.value());
            StoreResult<PersonIndex.Entry> found = administered(pseudonym, authorPseudonym);
            if (!found.isOk()) {
                return DirectoryResult.passOn(found);
            }
            PersonIndex.Entry before = Objects.requireNonNull(found.value());
            if (!before.bound()) {
                return prefillRefused(PersonSave.Reason.ENTRY_UNBOUND);
            }
            PersonIndex published = index();
            if (published == null || !namesBound(published, authorPseudonym)) {
                return prefillRefused(PersonSave.Reason.AUTHOR_NOT_BOUND);
            }
            Catalogs source = catalogs();
            StoreResult<List<PersonEntry.Contact>> checked = checkedContacts(source, contacts,
                    before.member().contacts());
            if (!checked.isOk()) {
                return DirectoryResult.passOn(checked);
            }
            List<PersonEntry.Contact> written = Objects.requireNonNull(checked.value());
            String path = PersonSave.path(pseudonym);
            byte[] content = PersonYaml.entry(before.subjectHash(), before.confirmed(),
                    withContacts(before.member(), written), before.since());
            if (tooLarge(content)) {
                return entryTooLarge();
            }
            PersonSave.Result result = saved("saveContacts", author.expecting(authorPseudonym), pseudonym,
                    List.of(new GitTreeEdit.Put(path, content)), attestation, tip -> {
                        if (!namesBound(tip, authorPseudonym)) {
                            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
                        }
                        Optional<byte[]> file = tip.entryContent(pseudonym);
                        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
                        if (file.isEmpty() || onTip.isEmpty()) {
                            return missing(tip, pseudonym);
                        }
                        if (!onTip.get().bound()) {
                            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_UNBOUND, null);
                        }
                        PersonIndex.Entry bound = onTip.get();
                        return contactsOnTip(source, written, bound.member().contacts())
                                .orElseGet(() -> ownedKeysWrittenOn(tip, path, file.get(), new PersonIndex.Entry(
                                        bound.subjectHash(), bound.confirmed(), bound.since(),
                                        withContacts(bound.member(), written)), CONTACTS_KEYS));
                    });
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(pseudonym);
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /**
     * Changes the tags of a bound entry (GDR-DIR-12): sets its {@code tags} in one commit on {@code main}, keeping
     * every other line of the file, so its name, memberships, contacts and {@code confirmed} stay as they are and the
     * periodic confirmation is neither made nor reset. The person, the pair of the entry, or an administrator may call
     * it at any time; the author's pseudonym must name a bound entry, which the pair's own pseudonym does. The tags
     * must pass the check against the tag catalogs before the save and on the tip of every attempt: each a reference
     * to an entry of a tag catalog that applies to persons, none twice, at most one of a catalog of the cardinality
     * {@code one}, and a retired tag only when the entry stores it already. The write sets exactly the given tags: a
     * tag the entry stores and the list lacks is dropped, one the read ignores as invalid included, and an empty list
     * removes the field. Setting the tags the entry stores changes nothing and writes no commit, unless the stored
     * field holds more than the reading returns of it, a value that is no sequence or an item that is no string,
     * which the write replaces by the given tags. An entry written by hand without initials is assigned them with
     * the write, as every attested write of an entry does (GDR-DIR-18). The step also checks on the tip of every
     * attempt that the entry exists and is bound and that the author's pseudonym names a bound entry; a file that
     * would then be larger than the reading reads is refused as {@value #ENTRY_TOO_LARGE}, and one that can neither be
     * edited line by line nor be rewritten in the canonical form without dropping a further key or a comment as
     * {@value #ENTRY_NOT_EDITABLE_DETAIL}. No detail, log line or commit message names a tag: a refusal
     * names the position of the tag in the list and the rule it breaks.
     *
     * @param author      the caller of the commit, the person of the entry or an administrator, whose pseudonym the
     *                    writer resolves through its person directory
     * @param attestation what the application attests about the author
     * @param pseudonym   the pseudonym of the bound entry
     * @param tags        the tags, possibly none, which replace those of the entry
     * @return {@link DirectoryOutcome#OK} with the pseudonym; the passed-on non-success of the resolution of the
     *         author's pseudonym, nothing written; the passed-on {@link GitOutcome#NOT_FOUND} with the detail
     *         {@value #NO_ENTRY} for a missing entry; the passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #ENTRY_UNREADABLE_DETAIL} for an entry whose file does not read; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail
     *         {@value #NOT_BOUND_DETAIL} for an unbound entry,
     *         {@value #AUTHOR_NOT_BOUND_DETAIL} for an author whose pseudonym names no bound entry, or
     *         {@value #ENTRY_NOT_EDITABLE_DETAIL}, nothing written; the passed-on {@link StoreOutcome#MALFORMED} with
     *         the detail {@value #NOT_A_PSEUDONYM} or {@value #ENTRY_TOO_LARGE}, with {@code tags[<index>]: } and the
     *         rule of the first tag {@link PersonTags} refuses, or with the detail {@value #TAGS_REFUSED_DETAIL} for
     *         tags refused on the tip of an attempt, nothing written; the passed-on {@link StoreOutcome#UNAVAILABLE}
     *         before the attach or while stale, the directory or the catalogs, or while the tag catalog of a tag is
     *         unreadable; or the passed-on outcome of a save that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}, or a tag the check of the tags reaches
     */
    public DirectoryResult<String> saveTags(Caller author, Attestation attestation, String pseudonym,
            List<String> tags) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(tags, PersonIndex.TAGS);
        synchronized (writeLock) {
            StoreResult<String> resolved = authorPseudonym(author);
            if (!resolved.isOk()) {
                return DirectoryResult.passOn(resolved);
            }
            String authorPseudonym = Objects.requireNonNull(resolved.value());
            StoreResult<PersonIndex.Entry> found = administered(pseudonym, authorPseudonym);
            if (!found.isOk()) {
                return DirectoryResult.passOn(found);
            }
            PersonIndex.Entry before = Objects.requireNonNull(found.value());
            if (!before.bound()) {
                return prefillRefused(PersonSave.Reason.ENTRY_UNBOUND);
            }
            PersonIndex published = index();
            if (published == null || !namesBound(published, authorPseudonym)) {
                return prefillRefused(PersonSave.Reason.AUTHOR_NOT_BOUND);
            }
            Catalogs source = catalogs();
            StoreResult<List<String>> checked = checkedTags(source, tags, before.member().tags());
            if (!checked.isOk()) {
                return DirectoryResult.passOn(checked);
            }
            List<String> written = Objects.requireNonNull(checked.value());
            String path = PersonSave.path(pseudonym);
            byte[] content = PersonYaml.entry(before.subjectHash(), before.confirmed(),
                    before.member().withTags(written), before.since());
            PersonSave.Result result = saved("saveTags", author.expecting(authorPseudonym), pseudonym,
                    List.of(new GitTreeEdit.Put(path, content)), attestation,
                    tip -> tagsWrittenOnTip(tip, pseudonym, authorPseudonym, source, written));
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(pseudonym);
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /**
     * The decision of {@link #saveTags(Caller, Attestation, String, List)} on one attempt: the author's pseudonym must
     * name a bound entry, the entry must exist on the tip and be bound, and the tags must pass the check against the
     * tag catalogs published then, those the entry holds on the tip counting as kept; then they are written, keeping
     * every other line of the file, {@code confirmed} among them.
     *
     * @param source the catalogs of the attachment, or {@code null} before the attach
     * @param tags   the tags the write sets, checked before the save already
     */
    private PersonSave.Decision tagsWrittenOnTip(PersonSave.TipView tip, String pseudonym, String author,
            @Nullable Catalogs source, List<String> tags) {
        if (!namesBound(tip, author)) {
            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
        }
        String path = PersonSave.path(pseudonym);
        Optional<byte[]> file = tip.entryContent(pseudonym);
        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
        if (file.isEmpty() || onTip.isEmpty()) {
            return missing(tip, pseudonym);
        }
        if (!onTip.get().bound()) {
            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_UNBOUND, null);
        }
        PersonIndex.Entry bound = onTip.get();
        return tagsOnTip(source, tags, bound.member().tags())
                .orElseGet(() -> ownedKeysWrittenOn(tip, path, file.get(), new PersonIndex.Entry(bound.subjectHash(),
                        bound.confirmed(), bound.since(), bound.member().withTags(tags)), TAGS_KEYS));
    }

    /**
     * Changes the name and the memberships of a bound entry (GDR-DIR-2): sets its {@code name} and its
     * {@code memberships} in one commit on {@code main}, keeping every other line of the file, so the pseudonym, the
     * subject hash, {@code since}, the contacts, the initials, the image and the tags stay as they are. The person,
     * the pair of the entry, or an administrator may call it at any time; the author's pseudonym must name a bound
     * entry, which the pair's own pseudonym does. The name and the memberships are checked as a first login checks
     * them, and at least one membership must stay. A write the person of the entry authors is a confirmation
     * (GDR-DIR-5): it sets {@code confirmed} to today in the same commit; a write an administrator authors leaves
     * {@code confirmed} as it is. The initials stay when the name changes,
     * {@link #saveInitials(Caller, Attestation, String, String)} changes them; an entry written by hand without
     * initials is assigned them with the write, as every attested write of an entry does (GDR-DIR-18). The given
     * values are written onto the entry of the tip of every attempt, so a change of another field made meanwhile
     * stays. A write that changes no value writes no commit: the values the entry holds, by an administrator, or by
     * the person on the day of the last confirmation. The step also checks on the tip of every attempt that the entry
     * exists and is bound and that the author's pseudonym names a bound entry; a file that would then be larger than
     * the reading reads is refused as {@value #ENTRY_TOO_LARGE}, and one that can neither be edited line by line nor be
     * rewritten in the canonical form without dropping a further key or a comment as
     * {@value #ENTRY_NOT_EDITABLE_DETAIL}. No detail, log line or commit message names a name or a membership.
     *
     * @param author      the caller of the commit, the person of the entry or an administrator, whose pseudonym the
     *                    writer resolves through its person directory
     * @param attestation what the application attests about the author
     * @param pseudonym   the pseudonym of the bound entry
     * @param name        the name, non-blank
     * @param memberships the memberships, at least one, which replace those of the entry
     * @return {@link DirectoryOutcome#OK} with the date of the last confirmation the entry holds after the write,
     *         today for a write the person of the entry authors; the passed-on non-success of the resolution of the
     *         author's pseudonym, nothing written; the passed-on {@link GitOutcome#NOT_FOUND} with the detail
     *         {@value #NO_ENTRY} for a missing entry; the passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #ENTRY_UNREADABLE_DETAIL} for an entry whose file does not read; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail {@value #NOT_BOUND_DETAIL} for an unbound entry,
     *         {@value #AUTHOR_NOT_BOUND_DETAIL} for an author whose pseudonym names no bound entry, or
     *         {@value #ENTRY_NOT_EDITABLE_DETAIL}, nothing written; the passed-on {@link StoreOutcome#MALFORMED} with
     *         the detail {@value #NOT_A_PSEUDONYM}, {@value #BLANK_NAME}, {@value #NO_MEMBERSHIP},
     *         {@value #BLANK_MEMBERSHIP} or {@value #ENTRY_TOO_LARGE}, nothing written; the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} before the attach or while stale; or the passed-on outcome of a save
     *         that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<LocalDate> saveNameAndMemberships(Caller author, Attestation attestation, String pseudonym,
            String name, Set<Membership> memberships) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(name, NAME_ARGUMENT);
        Objects.requireNonNull(memberships, MEMBERSHIPS_ARGUMENT);
        return nameAndMembershipsSaved(author, attestation, pseudonym, new Renamed(name, memberships, null));
    }

    /**
     * Changes the name, the memberships and the tags of a bound entry in one commit (GDR-DIR-2, GDR-DIR-12): as
     * {@link #saveNameAndMemberships(Caller, Attestation, String, String, Set)}, and sets its {@code tags} as
     * {@link #saveTags(Caller, Attestation, String, List)} does. The tags must pass the check against the tag
     * catalogs before the save and on the tip of every attempt, those the entry holds counting as kept, and the write
     * sets exactly the given tags, so an empty list removes the field. No detail, log line or commit message names a
     * name, a membership or a tag.
     *
     * @param author      the caller of the commit, the person of the entry or an administrator, whose pseudonym the
     *                    writer resolves through its person directory
     * @param attestation what the application attests about the author
     * @param pseudonym   the pseudonym of the bound entry
     * @param name        the name, non-blank
     * @param memberships the memberships, at least one, which replace those of the entry
     * @param tags        the tags, possibly none, which replace those of the entry
     * @return as {@link #saveNameAndMemberships(Caller, Attestation, String, String, Set)}; and the passed-on
     *         {@link StoreOutcome#MALFORMED} with {@code tags[<index>]: } and the rule of the first tag
     *         {@link PersonTags} refuses, or with the detail {@value #TAGS_REFUSED_DETAIL} for tags refused on the tip
     *         of an attempt, or the passed-on {@link StoreOutcome#UNAVAILABLE} while the catalogs are detached or
     *         stale or the tag catalog of a tag is unreadable, nothing written
     * @throws NullPointerException if an argument is {@code null}, or a tag the check of the tags reaches
     */
    public DirectoryResult<LocalDate> saveNameAndMemberships(Caller author, Attestation attestation, String pseudonym,
            String name, Set<Membership> memberships, List<String> tags) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(name, NAME_ARGUMENT);
        Objects.requireNonNull(memberships, MEMBERSHIPS_ARGUMENT);
        Objects.requireNonNull(tags, PersonIndex.TAGS);
        return nameAndMembershipsSaved(author, attestation, pseudonym, new Renamed(name, memberships, tags));
    }

    /**
     * What a change of the name and the memberships writes: the name, the memberships and the tags.
     *
     * @param name        the name
     * @param memberships the memberships
     * @param tags        the tags, in their given order, or {@code null} for a write that sets none and keeps those
     *                    the entry stores
     */
    private record Renamed(String name, Set<Membership> memberships, @Nullable List<String> tags) {

        Renamed {
            memberships = Set.copyOf(memberships);
        }

        /** Returns this change with the checked tags. */
        Renamed withTags(@Nullable List<String> checked) {
            return new Renamed(name, memberships, checked);
        }

        /**
         * Returns the keys the change writes.
         *
         * @param confirming whether the change sets {@code confirmed} as well
         */
        Set<PersonYaml.Key> keys(boolean confirming) {
            Set<PersonYaml.Key> keys = EnumSet.of(PersonYaml.Key.NAME, PersonYaml.Key.MEMBERSHIPS);
            if (tags != null) {
                keys.add(PersonYaml.Key.TAGS);
            }
            if (confirming) {
                keys.add(PersonYaml.Key.CONFIRMED);
            }
            return keys;
        }

        /**
         * Returns an entry with the name, the memberships and, when given, the tags of the change, keeping everything
         * else it holds.
         *
         * @param confirmed the date of the last confirmation the entry holds afterwards
         */
        PersonIndex.Entry applyTo(PersonIndex.Entry entry, @Nullable LocalDate confirmed) {
            PersonEntry.Member member = entry.member();
            return new PersonIndex.Entry(entry.subjectHash(), confirmed, entry.since(),
                    new PersonEntry.Member(member.pseudonym(), name, memberships, member.contacts(),
                            member.initials(), member.image(), tags == null ? member.tags() : tags));
        }
    }

    /**
     * Changes the name and the memberships of a bound entry, with the given tags or keeping those it holds; the
     * person's own write sets {@code confirmed} to today.
     */
    private DirectoryResult<LocalDate> nameAndMembershipsSaved(Caller author, Attestation attestation,
            String pseudonym, Renamed given) {
        synchronized (writeLock) {
            return onBoundEntry(author, pseudonym, (authorPseudonym, before) -> nameAndMembershipsSaved(author,
                    attestation, authorPseudonym, before, given));
        }
    }

    /**
     * Runs a write of a bound entry behind the checks it shares with every attested write of an existing entry
     * ({@link #administered(String, String)}) and the refusal of an unbound entry.
     *
     * @param write the write, given the pseudonym of the author and the entry of the published index
     * @return the result of the write, or the refusal
     */
    private <V> DirectoryResult<V> onBoundEntry(Caller author, String pseudonym,
            BiFunction<String, PersonIndex.Entry, DirectoryResult<V>> write) {
        StoreResult<String> resolved = authorPseudonym(author);
        if (!resolved.isOk()) {
            return DirectoryResult.passOn(resolved);
        }
        String authorPseudonym = Objects.requireNonNull(resolved.value());
        StoreResult<PersonIndex.Entry> found = administered(pseudonym, authorPseudonym);
        if (!found.isOk()) {
            return DirectoryResult.passOn(found);
        }
        PersonIndex.Entry before = Objects.requireNonNull(found.value());
        return before.bound() ? write.apply(authorPseudonym, before)
                : prefillRefused(PersonSave.Reason.ENTRY_UNBOUND);
    }

    /**
     * The change of the name and the memberships of the bound entry {@code before} by the author of the pseudonym
     * {@code authorPseudonym}, called while the write lock is held.
     */
    private DirectoryResult<LocalDate> nameAndMembershipsSaved(Caller author, Attestation attestation,
            String authorPseudonym, PersonIndex.Entry before, Renamed given) {
        String pseudonym = before.member().pseudonym();
        StoreResult<String> refusal = checkPrefilled(given.name(), given.memberships());
        if (refusal != null) {
            return DirectoryResult.passOn(refusal);
        }
        Catalogs source = catalogs();
        @Nullable List<String> tags = given.tags();
        if (tags != null) {
            StoreResult<List<String>> checked = checkedTags(source, tags, before.member().tags());
            if (!checked.isOk()) {
                return DirectoryResult.passOn(checked);
            }
            tags = checked.value();
        }
        Renamed written = given.withTags(tags);
        // the person's own write is a confirmation; an administrator's leaves the date the entry holds
        @Nullable LocalDate today = authorPseudonym.equals(pseudonym) ? LocalDate.now(clock) : null;
        PersonIndex.Entry after = written.applyTo(before, today == null ? before.confirmed() : today);
        byte[] content = PersonYaml.entry(after.subjectHash(), after.confirmed(), after.member(), after.since());
        if (tooLarge(content)) {
            return entryTooLarge();
        }
        // the date the entry holds on the tip of the attempt that is saved
        AtomicReference<@Nullable LocalDate> confirmed = new AtomicReference<>(after.confirmed());
        PersonSave.Result result = saved("saveNameAndMemberships", author.expecting(authorPseudonym), pseudonym,
                List.of(new GitTreeEdit.Put(PersonSave.path(pseudonym), content)), attestation,
                tip -> nameAndMembershipsOnTip(tip, pseudonym, authorPseudonym, source, written, today,
                        confirmed));
        return switch (result) {
            case PersonSave.Saved _ -> DirectoryResult.ok(Objects.requireNonNull(confirmed.get(), "confirmed"));
            case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
            case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
        };
    }

    /**
     * The decision of a change of the name and the memberships on one attempt: the author's pseudonym must name a
     * bound entry, the entry must exist on the tip and be bound, and given tags must pass the check against the tag
     * catalogs published then, those the entry holds on the tip counting as kept; then the name, the memberships and
     * the given tags are written onto the entry of the tip, keeping every other line of the file, and
     * {@code confirmed} with them for the person's own write.
     *
     * @param source    the catalogs of the attachment, or {@code null} before the attach
     * @param written   the name, the memberships and the tags the write sets, checked before the save already
     * @param today     today for the person's own write, which confirms the entry, or {@code null} for a write that
     *                  leaves {@code confirmed}
     * @param confirmed receives the date of the last confirmation the entry holds after this attempt
     */
    // the seven arguments are the tip, the entry, the author, the catalogs, the change, its date and where it is told
    @SuppressWarnings("java:S107")
    private static PersonSave.Decision nameAndMembershipsOnTip(PersonSave.TipView tip, String pseudonym,
            String author, @Nullable Catalogs source, Renamed written, @Nullable LocalDate today,
            AtomicReference<@Nullable LocalDate> confirmed) {
        if (!namesBound(tip, author)) {
            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
        }
        Optional<byte[]> file = tip.entryContent(pseudonym);
        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
        if (file.isEmpty() || onTip.isEmpty()) {
            return missing(tip, pseudonym);
        }
        PersonIndex.Entry bound = onTip.get();
        if (!bound.bound()) {
            return new PersonSave.Refuse(PersonSave.Reason.ENTRY_UNBOUND, null);
        }
        PersonIndex.Entry after = written.applyTo(bound, today == null ? bound.confirmed() : today);
        confirmed.set(after.confirmed());
        return tagsOnTip(source, written.tags(), bound.member().tags())
                .orElseGet(() -> ownedKeysWrittenOn(tip, PersonSave.path(pseudonym), file.get(), after,
                        written.keys(today != null)));
    }

    /**
     * Changes the initials of an entry to a value the user chooses (GDR-DIR-18): sets its {@code initials} in one
     * commit on {@code main}, keeping every other line of the file. The person, the pair of the entry, or an
     * administrator may call it at any time, for a bound or an unbound entry; the author's pseudonym must name a bound
     * entry. The value must be of the form, 2 to 6 letters A-Z, and no other current member may hold it, checked
     * before the save against the published index and again on the tip of every attempt, so two concurrent writes
     * never end with the same initials; the initials of an erased entry are free again, since only current members
     * count. Setting the initials the entry holds changes nothing and writes no commit, also when a file written by hand
     * holds them in another form, such as unquoted, which is kept as written. The step also checks on the tip
     * of every attempt that the entry exists and that the author's pseudonym names a bound entry; a file that can
     * neither be edited line by line nor be rewritten in the canonical form without dropping a further key or a comment
     * is refused as {@value #ENTRY_NOT_EDITABLE_DETAIL}. No detail, log line or commit message names the initials.
     *
     * @param author      the caller of the commit, the person of the entry or an administrator, whose pseudonym the
     *                    writer resolves through its person directory
     * @param attestation what the application attests about the author
     * @param pseudonym   the pseudonym of the entry
     * @param initials    the chosen initials
     * @return {@link DirectoryOutcome#OK} with the pseudonym; the passed-on {@link StoreOutcome#MALFORMED} with the
     *         detail {@value #NOT_A_PSEUDONYM}, {@value Initials#MALFORMED} or {@value #ENTRY_TOO_LARGE}, nothing
     *         written; the passed-on non-success of the resolution of the author's pseudonym, nothing written; the
     *         passed-on {@link GitOutcome#NOT_FOUND} with the detail {@value #NO_ENTRY} for a missing entry; the
     *         passed-on {@link StoreOutcome#MALFORMED} with the detail {@value #ENTRY_UNREADABLE_DETAIL} for an entry
     *         whose file does not read; the
     *         passed-on {@link StoreOutcome#REFUSED} with the detail {@value #INITIALS_TAKEN_DETAIL} for initials
     *         another current member holds, before the save or meanwhile,
     *         {@value #AUTHOR_NOT_BOUND_DETAIL} or {@value #ENTRY_NOT_EDITABLE_DETAIL}, nothing written; the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} before the attach or while stale; or the passed-on outcome of a save that
     *         failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> saveInitials(Caller author, Attestation attestation, String pseudonym,
            String initials) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(initials, "initials");
        synchronized (writeLock) {
            StoreResult<String> unavailable = unavailable(state.get());
            if (unavailable != null) {
                return DirectoryResult.passOn(unavailable);
            }
            if (!Pseudonyms.isValid(pseudonym)) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM));
            }
            if (!Initials.isValid(initials)) {
                return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, Initials.MALFORMED));
            }
            StoreResult<String> resolved = authorPseudonym(author);
            if (!resolved.isOk()) {
                return DirectoryResult.passOn(resolved);
            }
            String authorPseudonym = Objects.requireNonNull(resolved.value());
            StoreResult<PersonIndex.Entry> found = administered(pseudonym, authorPseudonym);
            if (!found.isOk()) {
                return DirectoryResult.passOn(found);
            }
            PersonIndex published = index();
            if (published == null || !namesBound(published, authorPseudonym)) {
                return prefillRefused(PersonSave.Reason.AUTHOR_NOT_BOUND);
            }
            if (published.initialsOtherThan(pseudonym).contains(initials)) {
                return prefillRefused(PersonSave.Reason.INITIALS_TAKEN);
            }
            PersonIndex.Entry before = Objects.requireNonNull(found.value());
            String path = PersonSave.path(pseudonym);
            byte[] content = PersonYaml.entry(before.subjectHash(), before.confirmed(),
                    withInitials(before.member(), initials), before.since());
            if (tooLarge(content)) {
                return entryTooLarge();
            }
            PersonSave.Result result = saved("saveInitials", author.expecting(authorPseudonym), pseudonym,
                    List.of(new GitTreeEdit.Put(path, content)), attestation,
                    tip -> initialsOnTip(tip, pseudonym, authorPseudonym, initials));
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(pseudonym);
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /**
     * The decision of a change of the initials on one attempt: the author's pseudonym must name a bound entry, the
     * entry must exist on the tip and no other entry on the tip may hold the initials; then they are written into the
     * entry file, keeping every other line of it.
     */
    private static PersonSave.Decision initialsOnTip(PersonSave.TipView tip, String pseudonym, String author,
            String initials) {
        if (!namesBound(tip, author)) {
            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
        }
        String path = PersonSave.path(pseudonym);
        Optional<byte[]> file = tip.entryContent(pseudonym);
        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
        if (file.isEmpty() || onTip.isEmpty()) {
            return missing(tip, pseudonym);
        }
        if (tip.initialsOtherThan(pseudonym).contains(initials)) {
            return new PersonSave.Refuse(PersonSave.Reason.INITIALS_TAKEN, null);
        }
        PersonIndex.Entry entry = onTip.get();
        return ownedKeysWritten(path, file.get(), new PersonIndex.Entry(entry.subjectHash(), entry.confirmed(),
                entry.since(), withInitials(entry.member(), initials)), INITIALS_KEYS);
    }

    /**
     * Saves the profile image of an entry (GDR-DIR-17), replacing one it holds, also one of another format. The image is
     * read, at most {@value ProfileImage#MAX_BYTES} bytes, checked and stripped of its metadata in memory by
     * {@link ProfileImage}, and the stripped bytes are uploaded through {@link StoreWriter#binaries()} with that limit
     * and a check of their signature. One commit on {@code main} then puts the uploaded blob at
     * {@code persons/<pseudonym>.<format>} by its id, sets {@code image: {format, id}} in the entry file, keeping every
     * other line of it, and deletes the image file of every other accepted format and, when the entry on the tip names
     * an image of a format the module does not accept, such as {@code jpg} written by hand, the file of that format;
     * the entry file is never deleted. Putting the image the entry holds again writes no commit when nothing else
     * changes; it is a commit when an entry written by hand lacks initials, which it then gets, or when a manual edit
     * left an image file of another accepted format beside the entry, which it deletes. The person, the pair of the
     * entry, or an administrator may call it at any
     * time, for a bound or an unbound entry; the author's pseudonym must name a bound entry. The step checks on the tip
     * of every attempt that the entry exists and that the author's pseudonym names a bound entry. No detail, log line
     * or commit message names a byte of the image.
     * <p>
     * The upload is made right before each draft the save writes, so a save that changes nothing, or is refused before
     * its draft, uploads nothing, and the second run of a save, after a concurrent write left a draft the store finds
     * unchanged, uploads again instead of reusing the upload that draft consumed. An upload the save does not consume,
     * because the draft was refused, keeps its upload reference in the writer's clone until
     * {@code StoreWriter.expireDrafts} deletes it.
     *
     * @param author      the caller of the commit, the person of the entry or an administrator, whose pseudonym the
     *                    writer resolves through its person directory
     * @param attestation what the application attests about the author
     * @param pseudonym   the pseudonym of the entry
     * @param content     the image, read up to one byte past the declared length and never closed; the caller closes it
     * @param length      the length of the image in bytes, declared before it is read
     * @return {@link DirectoryOutcome#OK} with the image reference the entry holds now; the passed-on
     *         {@link StoreOutcome#MALFORMED} with the detail {@value #NOT_A_PSEUDONYM}, {@value #IMAGE_LENGTH_NEGATIVE},
     *         {@value #IMAGE_STREAM_SHORT}, {@value #IMAGE_STREAM_LONG}, {@value ProfileImage#TOO_LARGE},
     *         {@value ProfileImage#NOT_AN_IMAGE}, {@value ProfileImage#TOO_WIDE}, {@value ProfileImage#UNREADABLE} or
     *         {@value #ENTRY_TOO_LARGE}, nothing uploaded or written; the passed-on non-success of the resolution of the
     *         author's pseudonym, nothing written; the passed-on {@link GitOutcome#NOT_FOUND} with the detail
     *         {@value #NO_ENTRY} for a missing entry; the passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #ENTRY_UNREADABLE_DETAIL} for an entry whose file does not read; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail
     *         {@value #AUTHOR_NOT_BOUND_DETAIL} or {@value #ENTRY_NOT_EDITABLE_DETAIL},
     *         nothing written; the passed-on non-success of the upload; the passed-on {@link StoreOutcome#UNAVAILABLE}
     *         before the attach or while stale; the passed-on {@link GitOutcome#FAILED} for an I/O failure of the
     *         stream, naming the class of the exception only; or the passed-on outcome of a save that failed or
     *         conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<PersonEntry.Image> saveImage(Caller author, Attestation attestation, String pseudonym,
            InputStream content, long length) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(content, "content");
        StoreResult<PersonEntry.Image> unavailable = unavailable(state.get());
        if (unavailable != null) {
            return DirectoryResult.passOn(unavailable);
        }
        if (!Pseudonyms.isValid(pseudonym)) {
            return DirectoryResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM));
        }
        // the image is read before the write lock is taken, so a slow stream holds up no other write
        StoreResult<ProfileImage.Checked> read = readImage(content, length);
        if (!read.isOk()) {
            return DirectoryResult.passOn(read);
        }
        ProfileImage.Checked image = Objects.requireNonNull(read.value());
        byte[] stripped = image.content();
        var reference = new PersonEntry.Image(image.format().id(), blobId(stripped));
        String imagePath = ProfileImage.path(pseudonym, image.format());
        synchronized (writeLock) {
            StoreResult<ImageWrite> prepared = imageWrite(author, pseudonym, reference);
            if (!prepared.isOk()) {
                return DirectoryResult.passOn(prepared);
            }
            ImageWrite write = Objects.requireNonNull(prepared.value());
            // uploaded for each draft the save writes, since a draft consumes its upload: the second run of a save,
            // after a draft the store found unchanged, uploads again rather than reuse the consumed one
            PersonSave.Uploads uploads = () -> {
                StoreResult<BinaryRef> uploaded = write.writer().binaries().upload(
                        new ByteArrayInputStream(stripped), stripped.length, ProfileImage.MAX_BYTES,
                        ProfileImage.uploadCheck(image.format()));
                return uploaded.isOk() ? StoreResult.ok(Map.of(imagePath, Objects.requireNonNull(uploaded.value())))
                        : new StoreResult<>(uploaded.outcome(), null, uploaded.detail());
            };
            List<GitTreeEdit> otherFormats = imageDeletes(pseudonym, image.format());
            List<GitTreeEdit> edits = new ArrayList<>();
            edits.add(new GitTreeEdit.Put(PersonSave.path(pseudonym), write.content()));
            edits.add(new GitTreeEdit.PutBlob(imagePath, reference.id()));
            edits.addAll(otherFormats);
            PersonSave.Result result = saved("saveImage", author.expecting(write.author()), pseudonym, edits,
                    uploads, attestation, tip -> imageOnTip(tip, pseudonym, write.author(), reference, otherFormats));
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(reference);
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /**
     * Removes the profile image of an entry (GDR-DIR-17): one commit on {@code main} removes {@code image} from the entry
     * file, keeping every other line of it, and deletes the image file of every accepted format and, when the entry on
     * the tip names an image of a format the module does not accept, the file of that format; the entry file is never
     * deleted. For an entry without an image no commit is written when nothing else changes; it is a commit when an
     * entry written by hand lacks initials, which it then gets, or when a manual edit left an image file of an accepted
     * format beside the entry, which it deletes. Who may call it and what the step checks are as for
     * {@link #saveImage(Caller, Attestation, String, InputStream, long)}.
     *
     * @param author      the caller of the commit, the person of the entry or an administrator, whose pseudonym the
     *                    writer resolves through its person directory
     * @param attestation what the application attests about the author
     * @param pseudonym   the pseudonym of the entry
     * @return {@link DirectoryOutcome#OK} with the pseudonym; the passed-on non-success of the resolution of the
     *         author's pseudonym, nothing written; the passed-on {@link GitOutcome#NOT_FOUND} with the detail
     *         {@value #NO_ENTRY} for a missing entry; the passed-on {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #ENTRY_UNREADABLE_DETAIL} for an entry whose file does not read; the passed-on
     *         {@link StoreOutcome#REFUSED} with the detail
     *         {@value #AUTHOR_NOT_BOUND_DETAIL} or {@value #ENTRY_NOT_EDITABLE_DETAIL},
     *         nothing written; the passed-on {@link StoreOutcome#MALFORMED} with the detail {@value #NOT_A_PSEUDONYM}
     *         or {@value #ENTRY_TOO_LARGE}, nothing written; the passed-on {@link StoreOutcome#UNAVAILABLE} before the
     *         attach or while stale; or the passed-on outcome of a save that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> removeImage(Caller author, Attestation attestation, String pseudonym) {
        Objects.requireNonNull(author, AUTHOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        synchronized (writeLock) {
            StoreResult<ImageWrite> prepared = imageWrite(author, pseudonym, null);
            if (!prepared.isOk()) {
                return DirectoryResult.passOn(prepared);
            }
            ImageWrite write = Objects.requireNonNull(prepared.value());
            List<GitTreeEdit> imageFiles = imageDeletes(pseudonym, null);
            List<GitTreeEdit> edits = new ArrayList<>();
            edits.add(new GitTreeEdit.Put(PersonSave.path(pseudonym), write.content()));
            edits.addAll(imageFiles);
            PersonSave.Result result = saved("removeImage", author.expecting(write.author()), pseudonym, edits,
                    attestation, tip -> imageOnTip(tip, pseudonym, write.author(), null, imageFiles));
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(pseudonym);
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /**
     * Computes the id the blob of an image has in Git, without writing it. The formatter is closed after use, as every
     * {@link ObjectInserter} is {@link AutoCloseable}; in JGit 8.0.0.202612020050-r its {@code close()} declares no
     * checked exception and releases nothing.
     *
     * @param content the bytes of the blob
     * @return the hexadecimal blob id
     */
    private static String blobId(byte[] content) {
        try (var formatter = new ObjectInserter.Formatter()) {
            return formatter.idFor(Constants.OBJ_BLOB, content).name();
        }
    }

    /**
     * What a change of the profile image writes, decided before its save: the writer, the author's pseudonym and the
     * canonical entry file with the new image reference. Equality and the hash code compare the content by its bytes;
     * the rendering names no byte of it, since it is a person's entry.
     *
     * @param writer  the attached writer
     * @param author  the pseudonym of the author
     * @param content the canonical entry file with the new image reference
     */
    private record ImageWrite(StoreWriter writer, String author, byte[] content) {

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof ImageWrite(var otherWriter, var otherAuthor, var otherContent)
                    && writer.equals(otherWriter) && author.equals(otherAuthor)
                    && Arrays.equals(content, otherContent);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(writer, author) + Arrays.hashCode(content);
        }

        @Override
        public String toString() {
            return "ImageWrite[author=" + author + ", content=" + content.length + BYTES + "]";
        }
    }

    /**
     * The checks a change of the profile image makes before its save, the caller holding the write lock: the author's
     * pseudonym resolved and naming a bound entry, and the entry in the published index.
     *
     * @param image the new image reference, or {@code null} to remove it
     * @return {@link StoreOutcome#OK} with what the change writes, or the refusal
     */
    private StoreResult<ImageWrite> imageWrite(Caller author, String pseudonym, PersonEntry.@Nullable Image image) {
        StoreResult<String> resolved = authorPseudonym(author);
        if (!resolved.isOk()) {
            return new StoreResult<>(resolved.outcome(), null, resolved.detail());
        }
        String authorPseudonym = Objects.requireNonNull(resolved.value());
        StoreResult<PersonIndex.Entry> found = administered(pseudonym, authorPseudonym);
        if (!found.isOk()) {
            return new StoreResult<>(found.outcome(), null, found.detail());
        }
        PersonIndex published = index();
        if (published == null || !namesBound(published, authorPseudonym)) {
            return StoreResult.of(StoreOutcome.REFUSED, AUTHOR_NOT_BOUND_DETAIL);
        }
        StoreWriter target = attachedWriter();
        if (target == null) {
            return StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED);
        }
        PersonIndex.Entry before = Objects.requireNonNull(found.value());
        byte[] content = PersonYaml.entry(before.subjectHash(), before.confirmed(), withImage(before.member(), image),
                before.since());
        if (tooLarge(content)) {
            return StoreResult.of(StoreOutcome.MALFORMED, ENTRY_TOO_LARGE);
        }
        return StoreResult.ok(new ImageWrite(target, authorPseudonym, content));
    }

    /**
     * Reads an uploaded image of a declared length, at most {@value ProfileImage#MAX_BYTES} bytes, and checks it.
     *
     * @return {@link StoreOutcome#OK} with the checked image; {@link StoreOutcome#MALFORMED} for a negative length, a
     *         length above the limit, a stream shorter or longer than declared, or the refusal of {@link ProfileImage};
     *         the passed-on {@link GitOutcome#FAILED} for an I/O failure of the stream
     */
    private static StoreResult<ProfileImage.Checked> readImage(InputStream content, long length) {
        if (length < 0) {
            return StoreResult.of(StoreOutcome.MALFORMED, IMAGE_LENGTH_NEGATIVE);
        }
        if (length > ProfileImage.MAX_BYTES) {
            return StoreResult.of(StoreOutcome.MALFORMED, ProfileImage.TOO_LARGE);
        }
        byte[] bytes;
        try {
            // the length is at most the limit of 256 KiB, so it fits an int
            bytes = content.readNBytes((int) length);
            if (bytes.length < length) {
                return StoreResult.of(StoreOutcome.MALFORMED, IMAGE_STREAM_SHORT);
            }
            if (content.read() != -1) {
                return StoreResult.of(StoreOutcome.MALFORMED, IMAGE_STREAM_LONG);
            }
        } catch (IOException e) {
            return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, "image: " + e.getClass().getSimpleName()));
        }
        return ProfileImage.check(bytes);
    }

    /**
     * The decision of a change of the profile image on one attempt: the author's pseudonym must name a bound entry and
     * the entry must exist on the tip; then the image reference is written into the entry file, keeping every other
     * line of it, and the image files of the given deletes are deleted with it, and so is the file of a format the
     * module does not accept that the entry on the tip names ({@link #heldImageDelete}).
     *
     * @param image   the new image reference, or {@code null} to remove it
     * @param deletes the deletes of the image files that do not hold the new image
     */
    private static PersonSave.Decision imageOnTip(PersonSave.TipView tip, String pseudonym, String author,
            PersonEntry.@Nullable Image image, List<GitTreeEdit> deletes) {
        if (!namesBound(tip, author)) {
            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
        }
        String path = PersonSave.path(pseudonym);
        Optional<byte[]> file = tip.entryContent(pseudonym);
        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
        if (file.isEmpty() || onTip.isEmpty()) {
            return missing(tip, pseudonym);
        }
        PersonIndex.Entry entry = onTip.get();
        PersonSave.Decision written = ownedKeysWrittenOn(tip, path, file.get(), new PersonIndex.Entry(
                entry.subjectHash(), entry.confirmed(), entry.since(), withImage(entry.member(), image)), IMAGE_KEYS);
        if (written instanceof PersonSave.Proceed(List<GitTreeEdit> edits)) {
            List<GitTreeEdit> all = new ArrayList<>(edits);
            all.addAll(deletes);
            heldImageDelete(pseudonym, entry.member().image()).ifPresent(all::add);
            return new PersonSave.Proceed(all);
        }
        return written;
    }

    /**
     * The delete of the image file the entry on the tip names, when its format is none of the accepted ones, whose
     * files the deletes of {@link #imageDeletes} cover: an entry a manual edit gave an image of another format, such as
     * {@code jpg}, which the reading accepts as any {@code image.format} of lowercase letters and digits. A new image is
     * always of an accepted format, so its file is never the one deleted here; neither is the entry file itself, which a
     * format {@code yaml} would name.
     *
     * @param held the image reference the entry holds on the tip, or {@code null}
     * @return the delete, or empty when the entry holds no image, its format is accepted or it names the entry file
     */
    private static Optional<GitTreeEdit> heldImageDelete(String pseudonym, PersonEntry.@Nullable Image held) {
        if (held == null || ProfileImage.Format.of(held.format()).isPresent()) {
            return Optional.empty();
        }
        String heldPath = PersonIndex.PERSONS + pseudonym + "." + held.format();
        if (heldPath.equals(PersonSave.path(pseudonym))) {
            return Optional.empty();
        }
        return Optional.of(new GitTreeEdit.Delete(heldPath));
    }

    /**
     * The deletes of the image files of a pseudonym in every accepted format but one.
     *
     * @param kept the format whose file is kept, or {@code null} to delete every one
     * @return the deletes, a path that holds no file leaving the tree as it is
     */
    private static List<GitTreeEdit> imageDeletes(String pseudonym, ProfileImage.@Nullable Format kept) {
        return Arrays.stream(ProfileImage.Format.values()).filter(format -> format != kept)
                .<GitTreeEdit>map(format -> new GitTreeEdit.Delete(ProfileImage.path(pseudonym, format))).toList();
    }

    /** Returns a member with a new image reference, keeping everything else it holds. */
    private static PersonEntry.Member withImage(PersonEntry.Member member, PersonEntry.@Nullable Image image) {
        return new PersonEntry.Member(member.pseudonym(), member.name(), member.memberships(), member.contacts(),
                member.initials(), image, member.tags());
    }

    /** Tells whether the pseudonym of an author names a bound entry of the published index. */
    private static boolean namesBound(PersonIndex index, String author) {
        return index.member(author).map(PersonIndex.Entry::bound).orElse(false);
    }

    /** Tells whether the pseudonym of an author names a bound entry on the tip of an attempt. */
    private static boolean namesBound(PersonSave.TipView tip, String author) {
        return Pseudonyms.isValid(author) && tip.entry(author).map(PersonIndex.Entry::bound).orElse(false);
    }

    /**
     * Erases a person (GDR-DIR-6): deletes {@code persons/<pseudonym>.yaml} with every other file
     * {@code persons/<pseudonym>.<extension>} on the tip of the attempt, its profile image file among them, also one of a
     * format the module never writes that a manual edit left, so contacts and image leave the current record, and
     * appends the item with
     * the pseudonym,
     * today and the memberships the entry held, possibly none, to {@code erasures.yaml} in one commit on {@code main},
     * authored by the administrator; the commit message names the pseudonym only. Afterwards the pseudonym resolves to
     * the former member, and the pair of a bound entry gets a new pseudonym. The pseudonym itself reveals no link to
     * the erased one, and a reader of a repository that holds no person entries and never did sees none. The history
     * keeps the earlier versions of the entry; it is never rewritten. The subject hash depends on the authority and the
     * subject only, so the erased entry in that history and the new entry of the same pair carry the same line
     * {@code subject-hash}: the history of the persons' repository links the two pseudonyms through it until that
     * repository is rotated and the old repository, its clones and its backups are deleted. Every further entry that
     * holds the subject hash of a bound entry on the tip of an attempt, a duplicate a manual edit, a merge or a restore
     * left, is erased in the same commit: every file named after its pseudonym is deleted and its item, after that of
     * the entry, is appended as well, so the person stays bound through no entry; each of these pseudonyms resolves to
     * its former member afterwards. An entry whose file does not read is not erased, and neither is a bound entry while a
     * further file that does not read holds its subject hash, since the person would stay in that file: an operator
     * repairs the file first. A file that does not tell whose it is refuses no erasure. An {@code erasures.yaml} larger than the reading reads, also one beyond the store's
     * read limit, refuses the erasure before its content is read.
     *
     * @param pseudonym     the pseudonym of the entry, bound or unbound
     * @param administrator the administrator who erases, whose pseudonym the writer resolves through its person
     *                      directory; it must name a bound entry, before the save and on the tip of every attempt, so
     *                      an administrator erased meanwhile erases nobody
     * @param attestation   what the application attests about the administrator
     * @return {@link DirectoryOutcome#OK} with the given pseudonym, also when further entries were erased with it; the
     *         passed-on non-success of the resolution of the administrator's pseudonym, nothing written; the
     *         passed-on {@link GitOutcome#NOT_FOUND} with the detail
     *         {@value #NO_ENTRY} for an entry that is missing, before the save or deleted meanwhile; the passed-on
     *         {@link StoreOutcome#MALFORMED} with the detail {@value #ERASURES_DETAIL}, also when a directory, a submodule
     *         or a symbolic link lies at the path of {@code erasures.yaml}, {@value #ENTRY_UNREADABLE_DETAIL},
     *         {@value #PAIR_UNREADABLE_DETAIL} or {@value #NOT_A_PSEUDONYM}; the passed-on {@link StoreOutcome#REFUSED} with the detail
     *         {@value #AUTHOR_NOT_BOUND_DETAIL} for an administrator whose pseudonym names no bound entry, or with
     *         {@value #ERASURES_FULL_DETAIL} when {@code erasures.yaml} is or
     *         with the items would be larger than the reading reads, so the stored file stays readable; the passed-on
     *         {@link StoreOutcome#UNAVAILABLE} before the attach or while stale; or the passed-on outcome of a save
     *         that failed or conflicted
     * @throws NullPointerException if an argument is {@code null}
     */
    public DirectoryResult<String> erase(String pseudonym, Caller administrator, Attestation attestation) {
        Objects.requireNonNull(pseudonym, PSEUDONYM_ARGUMENT);
        Objects.requireNonNull(administrator, ADMINISTRATOR_ARGUMENT);
        Objects.requireNonNull(attestation, ATTESTATION_ARGUMENT);
        synchronized (writeLock) {
            StoreResult<String> resolved = authorPseudonym(administrator);
            if (!resolved.isOk()) {
                return DirectoryResult.passOn(resolved);
            }
            String author = Objects.requireNonNull(resolved.value());
            StoreResult<PersonIndex.Entry> found = administered(pseudonym, author);
            if (!found.isOk()) {
                return DirectoryResult.passOn(found);
            }
            String subjectHash = Objects.requireNonNull(found.value()).subjectHash();
            PersonIndex published = index();
            if (subjectHash != null && published != null && published.unreadableHolds(subjectHash)) {
                return pairUnreadable();
            }
            LocalDate today = LocalDate.now(clock);
            List<GitTreeEdit> edits = new ArrayList<>();
            edits.add(new GitTreeEdit.Delete(PersonSave.path(pseudonym)));
            edits.addAll(imageDeletes(pseudonym, null));
            PersonSave.Result result = saved("erase", administrator.expecting(author), pseudonym, edits, attestation,
                    tip -> {
                        if (!namesBound(tip, author)) {
                            return new PersonSave.Refuse(PersonSave.Reason.AUTHOR_NOT_BOUND, null);
                        }
                        Optional<PersonIndex.Entry> onTip = tip.entry(pseudonym);
                        if (onTip.isEmpty()) {
                            return missing(tip, pseudonym);
                        }
                        return erasureOf(tip, onTip.get(), today);
                    });
            return switch (result) {
                case PersonSave.Saved _ -> DirectoryResult.ok(pseudonym);
                case PersonSave.Refused(PersonSave.Reason reason, _) -> prefillRefused(reason);
                case PersonSave.Failed(StoreResult<?> failed) -> DirectoryResult.passOn(failed);
            };
        }
    }

    /**
     * The decision of an erasure on one attempt: the entry and every other entry on the tip that holds its subject hash,
     * which would keep the person bound, are erased together. Every file named after the pseudonym of one of them is
     * deleted ({@link #fileDeletes}), and the items of the entry and of each further entry, in path order, are appended
     * to {@code erasures.yaml} in one edit, refused as {@link PersonSave#appendErasure} refuses it; an unbound entry
     * holds no subject hash, so it is erased alone.
     */
    private static PersonSave.Decision erasureOf(PersonSave.TipView tip, PersonIndex.Entry erased, LocalDate today) {
        String pseudonym = erased.member().pseudonym();
        String subjectHash = erased.subjectHash();
        if (subjectHash != null && tip.unreadableHolds(subjectHash)) {
            return new PersonSave.Refuse(PersonSave.Reason.PAIR_UNREADABLE, null);
        }
        List<PersonIndex.Entry> others = subjectHash == null ? List.of()
                : tip.holdersOtherThan(subjectHash, pseudonym);
        var items = new ByteArrayOutputStream();
        items.writeBytes(PersonYaml.erasureItem(pseudonym, today, erased.member().memberships()));
        List<GitTreeEdit> edits = new ArrayList<>(fileDeletes(tip, pseudonym));
        for (PersonIndex.Entry other : others) {
            items.writeBytes(PersonYaml.erasureItem(other.member().pseudonym(), today, other.member().memberships()));
            edits.addAll(fileDeletes(tip, other.member().pseudonym()));
        }
        PersonSave.Decision appended = PersonSave.appendErasure(tip, items.toByteArray());
        if (appended instanceof PersonSave.Proceed(List<GitTreeEdit> erasures)) {
            edits.addAll(erasures);
            return new PersonSave.Proceed(edits);
        }
        return appended;
    }

    /**
     * The deletes of every file of an erased pseudonym on the tip of an attempt: the entry file, the image file of every
     * accepted format, and every further file {@code persons/<pseudonym>.<extension>} the tip lists, such as an image a
     * manual edit stored under a format the module never writes, so no file named after the pseudonym stays on
     * {@code main} (GDR-DIR-6).
     *
     * @return the deletes, each path once; a path that holds no file leaves the tree as it is
     */
    private static List<GitTreeEdit> fileDeletes(PersonSave.TipView tip, String pseudonym) {
        Set<String> paths = new LinkedHashSet<>();
        paths.add(PersonSave.path(pseudonym));
        imageDeletes(pseudonym, null).forEach(delete -> paths.add(delete.path()));
        paths.addAll(tip.filesOf(pseudonym));
        return paths.stream().<GitTreeEdit>map(GitTreeEdit.Delete::new).toList();
    }

    /**
     * The checks every attested write of an existing entry shares: attached and not stale, a pseudonym of the form, an
     * author whose pseudonym names a bound entry, and the entry in the published index, whose file must read.
     *
     * @return {@link StoreOutcome#OK} with the entry, or the refusal
     */
    private StoreResult<PersonIndex.Entry> administered(String pseudonym, String author) {
        Published current = state.get();
        StoreResult<PersonIndex.Entry> unavailable = unavailable(current);
        if (unavailable != null) {
            return unavailable;
        }
        if (!Pseudonyms.isValid(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, NOT_A_PSEUDONYM);
        }
        PersonIndex published = Objects.requireNonNull(current).index();
        if (!namesBound(published, author)) {
            return StoreResult.of(StoreOutcome.REFUSED, AUTHOR_NOT_BOUND_DETAIL);
        }
        if (published.unreadable(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, ENTRY_UNREADABLE_DETAIL);
        }
        return published.member(pseudonym).map(StoreResult::ok)
                .orElseGet(() -> StoreResult.passOn(GitResult.of(GitOutcome.NOT_FOUND, NO_ENTRY)));
    }

    /**
     * Saves the edits of a first login through the attached writer and maps the result: the pseudonym held for the
     * subject hash is dropped after a save, and so is the held pseudonym of a save refused because
     * {@code erasures.yaml} records it, with {@code remove(key, value)}, so the pair is no longer answered an erased
     * pseudonym and its next {@link #login(String, String)} holds a new one, which itself reveals no link to it
     * (GDR-DIR-6); the subject hash in the history of the persons' repository links the two, as
     * {@link #erase(String, Caller, Attestation)} states.
     */
    private DirectoryResult<String> written(String operation, Caller caller, String subjectHash, String pseudonym,
            List<GitTreeEdit> edits, Attestation attestation, PersonSave.Check check) {
        PersonSave.Result result = saved(operation, caller, pseudonym, edits, attestation, check);
        return switch (result) {
            case PersonSave.Saved _ -> {
                heldInMemory.remove(subjectHash);
                yield DirectoryResult.ok(pseudonym);
            }
            case PersonSave.Refused(PersonSave.Reason reason, String holder) -> {
                if (reason == PersonSave.Reason.PSEUDONYM_ERASED) {
                    heldInMemory.remove(subjectHash, pseudonym);
                }
                yield refusedSave(reason, holder);
            }
            case PersonSave.Failed(StoreResult<?> failed) -> failedSave(subjectHash, failed);
        };
    }

    /**
     * Maps a failed save of a first login. A save the store ended because the directory answers another pseudonym for
     * the pair than the one the draft was written under, a binding published meanwhile, answers the pseudonym of the
     * entry that holds the subject hash now, as a refused save of a held subject hash does; without such an entry the
     * conflict is the result. A directory that is stale after the read, or detached, keeps the conflict as well: it
     * answers no pseudonym, so the holder of a retained index is not recovered from it. Package-private for the test of
     * the cases of that mapping.
     */
    DirectoryResult<String> failedSave(String subjectHash, StoreResult<?> failed) {
        if (Caller.IDENTITY_CHANGED.equals(failed.detail())) {
            refresh();
            Published current = state.get();
            if (unavailable(current) == null) {
                PersonIndex published = Objects.requireNonNull(current).index();
                if (published.unreadableHolds(subjectHash)) {
                    return pairUnreadable();
                }
                Optional<String> holder = published.pseudonymOf(subjectHash);
                if (holder.isPresent()) {
                    return DirectoryResult.ok(holder.get());
                }
            }
        }
        return DirectoryResult.passOn(failed);
    }

    /**
     * Saves the edits of an entry through the attached writer: after a save the published index is read again, so the
     * next resolution returns the entry, and a save that wrote a commit is logged; edits that changed nothing are not.
     */
    private PersonSave.Result saved(String operation, Caller caller, String pseudonym, List<GitTreeEdit> edits,
            Attestation attestation, PersonSave.Check check) {
        return saved(operation, caller, pseudonym, edits, PersonSave.Uploads.NONE, attestation, check);
    }

    /**
     * Saves the edits of an entry with uploads through the attached writer, as {@link #saved(String, Caller, String,
     * List, Attestation, PersonSave.Check)} does; every {@link GitTreeEdit.PutBlob} among the edits names the blob of the
     * upload the uploads make for its path, once for each draft the save writes ({@link PersonSave#save(StoreWriter,
     * Repository, Caller, String, Attestation, List, PersonSave.Uploads, String, PersonIndex, PersonSave.Check)}).
     */
    // the seven arguments are the operation, the caller, the entry, its edits and uploads, the attestation and the check
    @SuppressWarnings("java:S107")
    private PersonSave.Result saved(String operation, Caller caller, String pseudonym, List<GitTreeEdit> edits,
            PersonSave.Uploads uploads, Attestation attestation, PersonSave.Check check) {
        StoreWriter target;
        Repository repository;
        synchronized (this) {
            target = writer;
            repository = clone;
        }
        if (target == null || repository == null) {
            return new PersonSave.Failed(StoreResult.of(StoreOutcome.UNAVAILABLE, NOT_ATTACHED));
        }
        PersonSave.Result result = PersonSave.save(target, repository, caller, pseudonym, attestation, edits, uploads,
                operation + " " + PersonSave.COLLECTION + "/" + pseudonym, index(), check);
        if (result instanceof PersonSave.Saved(String commitId, boolean written)) {
            refresh();
            if (!observed(commitId)) {
                // the store reports a save once the remote accepted it, also when the local main of the clone could
                // not be moved: fetch, whose commit listener reads again, and stay stale while main still lags
                target.fetch();
                refresh();
                awaitSaved(commitId);
            }
            if (written) {
                LOGGER.info(GitDirectoryLogMessages.INFO.PERSON_SAVED, operation, personsRepository(), pseudonym,
                        commitId);
            }
        }
        return result;
    }

    /** Maps the reason a first login is refused to the result of the operation. */
    private DirectoryResult<String> refusedSave(PersonSave.Reason reason, @Nullable String holder) {
        return switch (reason) {
            case SUBJECT_HASH_BOUND -> {
                refresh();
                yield DirectoryResult.ok(Objects.requireNonNull(holder, "holder"));
            }
            case ENTRY_BOUND, NO_MATCHING_MEMBERSHIP ->
                DirectoryResult.of(DirectoryOutcome.NOT_BINDABLE, NOT_BINDABLE_DETAIL);
            case ENTRY_MISSING, ENTRY_UNREADABLE, PAIR_UNREADABLE, ENTRY_EXISTS, PSEUDONYM_ERASED, ENTRY_UNBOUND,
                ENTRY_TOO_LARGE, ENTRY_NOT_EDITABLE, TOO_MANY_ENTRIES, ERASURES_NOT_A_SEQUENCE, ERASURES_TOO_LARGE,
                ERASURES_UNREADABLE, CONTACTS_REFUSED, CONTACTS_UNAVAILABLE, TAGS_REFUSED, TAGS_UNAVAILABLE,
                AUTHOR_NOT_BOUND, INITIALS_TAKEN ->
                prefillRefused(reason);
        };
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

    /**
     * A published index, whether the last read failed since, and how often {@code main} had been taken out of the clone
     * when the read began.
     */
    private record Published(PersonIndex index, boolean stale, long timesOut) {
    }

    /** The chosen pseudonym a bind holds for its pair and the thread that runs the bind. */
    private record BindHold(String pseudonym, Thread thread) {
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
            detach();
        }

        /** Resets the clone and the published state when this attachment is still the current one. */
        private void detach() {
            synchronized (GitPersonDirectory.this) {
                if (attachment == this) {
                    attachment = null;
                    clone = null;
                    writer = null;
                    attachedWriter.set(null);
                    catalogs = null;
                    awaited = null;
                    state.set(null);
                }
            }
        }
    }
}
