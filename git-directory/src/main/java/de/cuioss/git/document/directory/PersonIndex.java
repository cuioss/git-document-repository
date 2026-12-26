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
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * One read of the person directory {@code git} from the persons' repository at one commit (GDR-DIR-2, GDR-DIR-4). The
 * value is immutable, so {@link GitPersonDirectory} publishes it whole and a read takes no lock.
 * <p>
 * Every file {@code persons/<pseudonym>.yaml} directly below {@value #PERSONS} is an entry: a mapping with
 * {@code subject-hash} (64 lowercase hex digits) and {@code confirmed} (an ISO 8601 calendar date), present together for
 * a bound entry and absent together for an unbound one, {@code name} (a non-blank string), {@code memberships} (a
 * sequence of mappings with the non-blank strings {@code team} and {@code role}, kept verbatim), the optional
 * {@code contacts} (a sequence of mappings with the non-blank strings {@code type} and {@code value} and the optional
 * boolean {@code preferred}, in their order), the optional {@code initials} (2 to 6 letters A-Z), the optional
 * {@code image} (a mapping with {@code format} and {@code id}, the 40 lowercase hex digits of the image blob; the index
 * holds this reference only, never the bytes), the optional {@code tags} (a sequence of strings, the tags of the person
 * as stored, GDR-DIR-12) and {@code since} (an ISO 8601 calendar date); an entry without
 * {@code contacts}, {@code initials}, {@code image} or {@code tags} reads with none. The index holds the tags as the
 * entry stores them and checks none: a {@code tags} that is no sequence reads as no tags and an item that is no string
 * is left out, so an entry with an invalid tag stays an entry; which of the stored tags the person holds,
 * {@link PersonTags} decides against the catalogs when the directory answers. The index keeps the initials of the current
 * members, the values {@link Initials} must not assign and a chosen value must not take (GDR-DIR-18); the reading does
 * not refuse an entry for initials another entry holds as well, which only a hand-written file can give it. Further
 * keys are ignored, since the operator may
 * extend the schema. An entry that breaks a
 * rule, whose file name is no pseudonym or whose file is larger than {@value DirectoryYaml#MAX_FILE_BYTES} bytes is left
 * out and logged as {@code GIT_DIRECTORY-100} with its path and the rule, or with {@value #UNNAMED_ENTRY} in place of
 * the path of a file whose name is no pseudonym, since that name may be a person's. Such a file is not a missing entry:
 * {@link #unreadable(String)} tells it for the pseudonym it is named by, and {@link #unreadableHolds(String)} for the
 * subject hash it holds, read from its mapping or, when that gives none, from its text. A file that names no subject
 * hash and is no prefilled entry, or that is too large, does not tell whose it is and is logged as
 * {@code GIT_DIRECTORY-104} besides. Of two entries with one subject hash the first
 * in path order holds it, logged as {@code GIT_DIRECTORY-103}, and the second stays resolvable by its pseudonym.
 * <p>
 * {@value #ERASURES} is a sequence of mappings with {@code pseudonym}, {@code date} (an ISO 8601 calendar date) and
 * {@code memberships}, one per erased pseudonym (GDR-DIR-6), read item by item: an item that breaks a rule, a duplicate
 * pseudonym included, is left out and logged as {@code GIT_DIRECTORY-100} with the path {@value #ERASURES}, its
 * position and the rule, and every other item stays a former member; of two items with one pseudonym the first holds
 * it. A file that is no sequence at its root, is no YAML or is too large, and an entry at the path that is no regular
 * file, is logged as {@code GIT_DIRECTORY-101} and gives no former member. While the file or one of its items does not
 * read, the index cannot tell whether a pseudonym without an entry was erased, and {@link #brokenErasuresRule()} names
 * the rule. A pseudonym with both an entry and an item of {@value #ERASURES} resolves to its entry, the member. No log
 * names a name, a subject hash or another value (GDR-NFR-3).
 * <p>
 * The image file {@code persons/<pseudonym>.<format>} an entry references is no entry file: the read takes only the
 * files ending in {@code .yaml}, so an image file is neither read, nor held, nor counted against
 * {@value #MAX_ENTRY_FILES}; {@link GitPersonDirectory#image(String)} opens it through the writer on demand.
 * <p>
 * At most {@value #MAX_ENTRY_FILES} entry files are read; a tip with more is a failed read. A read given the previous
 * index reuses what that index parsed of every entry file whose blob id is unchanged, and its former members when the
 * blob id of {@value #ERASURES} is unchanged, so a commit that touches no entry and not {@value #ERASURES} parses
 * nothing.
 */
final class PersonIndex {

    /** The directory of the person entries, as a path. */
    private static final String DIRECTORY = "persons";

    /** The directory of the person entries, as the prefix of their paths. */
    static final String PERSONS = DIRECTORY + "/";

    /** The list of the erased pseudonyms. */
    static final String ERASURES = "erasures.yaml";

    /**
     * The rule {@value #ERASURES} breaks when it does not read as a sequence, so that whether it records a pseudonym
     * cannot be told; it names no value.
     */
    static final String ERASURES_UNREADABLE = ERASURES + ": does not read as a sequence of at most "
            + DirectoryYaml.MAX_FILE_BYTES + " bytes";

    /**
     * The rule {@value #ERASURES} breaks when it reads as a sequence and one of its items does not read, so that
     * whether that item records a pseudonym cannot be told; it names no position and no value.
     */
    static final String ERASURE_ITEM_UNREADABLE = ERASURES + ": holds an item that does not read";

    /** The rule logged for {@value #ERASURES} when the tip holds a link or a directory at its path, not a file. */
    static final String NOT_A_FILE = "not a regular file";

    /** What the log names for an entry file whose name is no pseudonym, in place of its path. */
    static final String UNNAMED_ENTRY = PERSONS + "(file name is no pseudonym)";

    /** The most entry files a read takes; above it the read fails. */
    static final int MAX_ENTRY_FILES = 10_000;

    /** The detail of a read of a tip with more than {@value #MAX_ENTRY_FILES} entry files. */
    static final String TOO_MANY_ENTRIES = PERSONS + ": more than " + MAX_ENTRY_FILES + " entry files";

    /**
     * What a read of the person directory reads of a tip: the entry files directly below {@value #PERSONS}, bound
     * {@value #MAX_ENTRY_FILES}, and {@value #ERASURES}. The tip of {@link #read} is read with it, also where the
     * persons and the catalogs share one repository.
     */
    static final MainTip.Scope SCOPE = new MainTip.Scope(Map.of(DIRECTORY, MAX_ENTRY_FILES), Set.of(ERASURES));

    private static final CuiLogger LOGGER = new CuiLogger(PersonIndex.class);

    private static final String YAML = ".yaml";

    /** The rule of a file larger than the reading reads. */
    private static final String TOO_LARGE = "larger than " + DirectoryYaml.MAX_FILE_BYTES + " bytes";

    /*
     * The field names of an entry file and of an item of erasures.yaml: the one definition the reading here and the
     * writing of PersonYaml share, so a written entry always reads back.
     */

    /** The subject hash of a bound entry. */
    static final String SUBJECT_HASH = "subject-hash";

    /** The date of the last confirmation of a bound entry. */
    static final String CONFIRMED = "confirmed";

    /** The name of the person. */
    static final String NAME = "name";

    /** The memberships of an entry or of an item of {@value #ERASURES}. */
    static final String MEMBERSHIPS = "memberships";

    /** The date the entry was created. */
    static final String SINCE = "since";

    /** The erased pseudonym of an item of {@value #ERASURES}. */
    static final String PSEUDONYM = "pseudonym";

    /** The date of the erasure of an item of {@value #ERASURES}. */
    static final String DATE = "date";

    /** The team of a membership. */
    static final String TEAM = "team";

    /** The role of a membership. */
    static final String ROLE = "role";

    /** The contacts of an entry. */
    static final String CONTACTS = "contacts";

    /** The communication type of a contact. */
    static final String TYPE = "type";

    /** The value of a contact. */
    static final String VALUE = "value";

    /** Whether a contact is the preferred one of its type. */
    static final String PREFERRED = "preferred";

    /** The initials of an entry. */
    static final String INITIALS = "initials";

    /** The reference to the profile image of an entry. */
    static final String IMAGE = "image";

    /** The format of the profile image. */
    static final String FORMAT = "format";

    /** The blob id of the profile image. */
    static final String ID = "id";

    /** The key of the tags of a person. */
    static final String TAGS = "tags";

    /** The form of the format of a profile image. */
    private static final Pattern FORMAT_FORM = Pattern.compile("[a-z0-9]+");

    /** The form of the blob id of a profile image: 40 lowercase hex digits. */
    private static final Pattern BLOB_ID_FORM = Pattern.compile("[0-9a-f]{40}");

    /**
     * The key {@value #SUBJECT_HASH} in the text of an entry file that gives none as YAML, where a key can stand: at the
     * start of a line, behind indentation and the signs of a sequence or an explicit key, or behind a brace or a comma. So
     * neither a longer key that ends with it nor a comment is one.
     */
    private static final Pattern SUBJECT_HASH_KEY = Pattern.compile(
            "(?:(?<![^\\r\\n])[ \\t?-]*|[{,]\\s*)[\"']?" + SUBJECT_HASH + "[\"']?\\s*:");

    /**
     * The subject hash behind its key: 64 hex digits of either case on the same line, before a comment, a comma or a
     * brace, behind at most 64 other characters such as a quote or an anchor.
     */
    private static final Pattern SUBJECT_HASH_VALUE = Pattern.compile(
            "[^\\r\\n,#{}]{0,64}?(?<!\\p{XDigit})(\\p{XDigit}{64})(?!\\p{XDigit})");

    /** The UTF-8 byte order mark, its three bytes read as ISO 8859-1. */
    private static final String BYTE_ORDER_MARK = "\u00ef\u00bb\u00bf";

    /** The position of the root of an entry file, in a rule. */
    private static final String ROOT = "the root";

    private final @Nullable String commitId;
    private final Map<String, String> pseudonymBySubjectHash;
    private final Map<String, Entry> members;

    /** What the read made of {@value #ERASURES}; what a later read reuses while the file is unchanged. */
    private final Erasures erased;
    private final Map<Membership, Set<String>> holders;

    /** The pseudonyms of the current entries that store a tag, by the tag as stored. */
    private final Map<String, Set<String>> byTag;

    /** The current entries in ascending order of their pseudonyms. */
    private final List<Entry> ordered;

    /** The initials the current members hold, by their holder; former members hold none. */
    private final Map<String, String> initialsByHolder;

    /** What the read made of every entry file, by path; what a later read reuses. */
    private final Map<String, Parsed> parsed;

    /** The subject hashes the entry files hold that do not read. */
    private final Set<String> unreadableSubjectHashes;

    /** The blob id of {@value #ERASURES}, or {@code null} when the tip held none. */
    private final @Nullable String erasuresBlobId;

    private PersonIndex(@Nullable String commitId, Map<String, String> pseudonymBySubjectHash,
            Map<String, Entry> members, Erasures erased, Map<String, Parsed> parsed,
            @Nullable String erasuresBlobId) {
        this.commitId = commitId;
        this.pseudonymBySubjectHash = Map.copyOf(pseudonymBySubjectHash);
        this.members = Map.copyOf(members);
        this.erased = erased;
        this.parsed = Map.copyOf(parsed);
        this.erasuresBlobId = erasuresBlobId;
        this.unreadableSubjectHashes = parsed.values().stream()
                .flatMap(file -> file.reading().unreadableSubjectHashes().stream())
                .collect(Collectors.toUnmodifiableSet());
        Map<Membership, Set<String>> byMembership = new HashMap<>();
        Map<String, Set<String>> tagged = new HashMap<>();
        Map<String, String> initials = new HashMap<>();
        for (Entry entry : members.values()) {
            String pseudonym = entry.member().pseudonym();
            for (Membership membership : entry.member().memberships()) {
                byMembership.computeIfAbsent(membership, _ -> new HashSet<>()).add(pseudonym);
            }
            for (String tag : entry.member().tags()) {
                tagged.computeIfAbsent(tag, _ -> new HashSet<>()).add(pseudonym);
            }
            String held = entry.member().initials();
            if (held != null) {
                initials.put(pseudonym, held);
            }
        }
        this.initialsByHolder = Map.copyOf(initials);
        this.holders = Collections.unmodifiableMap(byMembership);
        this.byTag = Collections.unmodifiableMap(tagged);
        this.ordered = new TreeMap<>(members).values().stream().toList();
    }

    /**
     * Reads the person directory from a tip, reusing what the previous index parsed of every unchanged file. The tip
     * holds the files of {@link #SCOPE} only, at most one entry file beyond {@value #MAX_ENTRY_FILES}, so the read sorts
     * and filters the persons' paths and no other.
     *
     * @param tip      the tip of {@code main} of the persons' repository, read with {@link #SCOPE}
     * @param alias    the alias of the persons' repository, for the log
     * @param previous the index read before, or {@code null} for none
     * @return {@link StoreOutcome#OK} with the index, or {@link StoreOutcome#MALFORMED} with the detail
     *         {@value #TOO_MANY_ENTRIES} for a tip with more entry files
     * @throws IOException if a blob cannot be read
     */
    static StoreResult<PersonIndex> read(MainTip tip, String alias, @Nullable PersonIndex previous)
            throws IOException {
        List<String> paths = new TreeSet<>(tip.files().keySet()).stream().filter(PersonIndex::isEntryPath).toList();
        if (paths.size() > MAX_ENTRY_FILES) {
            return StoreResult.of(StoreOutcome.MALFORMED, TOO_MANY_ENTRIES);
        }
        Map<String, String> bySubjectHash = new HashMap<>();
        Map<String, String> pathBySubjectHash = new HashMap<>();
        Map<String, Entry> members = new HashMap<>();
        Map<String, Parsed> parsed = new HashMap<>();
        for (String path : paths) {
            String blobId = Objects.requireNonNull(tip.blobId(path));
            Parsed before = previous == null ? null : previous.parsed.get(path);
            Parsed current = before != null && before.blobId().equals(blobId) ? before
                    : new Parsed(blobId, logged(path, reading(path, tip.content(path).orElse(null))));
            parsed.put(path, current);
            Entry entry = current.reading().entry();
            if (entry != null) {
                members.put(entry.member().pseudonym(), entry);
                registerSubjectHash(entry, path, bySubjectHash, pathBySubjectHash);
            }
        }
        String erasuresBlobId = tip.blobId(ERASURES);
        // without a blob id the tip holds no file there, which is cheap to tell and is told on every read: the path
        // may hold nothing, or an entry that is no file
        Erasures erased = erasuresBlobId != null && previous != null
                && erasuresBlobId.equals(previous.erasuresBlobId) ? previous.erased : readErasures(tip, alias);
        return StoreResult.ok(new PersonIndex(tip.commitId(), bySubjectHash, members, erased, parsed,
                erasuresBlobId));
    }

    /** Tells whether a path is a file {@code <name>.yaml} directly below {@value #PERSONS}. */
    private static boolean isEntryPath(String path) {
        return path.startsWith(PERSONS) && path.indexOf('/', PERSONS.length()) < 0 && path.endsWith(YAML);
    }

    /** The name of an entry file without its suffix, the pseudonym of the entry when it is one. */
    private static String nameOf(String path) {
        return path.substring(PERSONS.length(), path.length() - YAML.length());
    }

    /**
     * Logs an entry file that does not read with the rule it breaks, and once more when it does not tell whose it is. A
     * file name that is no pseudonym is logged as {@value #UNNAMED_ENTRY}, never as the path.
     */
    private static Reading logged(String path, Reading reading) {
        if (reading.rule() != null) {
            // a file name that is no pseudonym may be a person's name or e-mail address (GDR-NFR-3)
            String named = Pseudonyms.isValid(nameOf(path)) ? path : UNNAMED_ENTRY;
            LOGGER.warn(GitDirectoryLogMessages.WARN.ENTRY_SKIPPED, named, reading.rule());
            if (reading.ownerUnknown()) {
                LOGGER.warn(GitDirectoryLogMessages.WARN.ENTRY_OWNER_UNKNOWN, named);
            }
        }
        return reading;
    }

    /**
     * Reads an entry file without logging: the one reading of the index and of a save step on a tip, so both leave out
     * the same files and find the same subject hashes in them.
     *
     * @param path    the repository-relative path of the entry file
     * @param content the content, or {@code null} for a file larger than {@value DirectoryYaml#MAX_FILE_BYTES} bytes,
     *                which is not read
     * @return what the reading makes of the file
     */
    static Reading reading(String path, byte @Nullable [] content) {
        String pseudonym = nameOf(path);
        boolean named = Pseudonyms.isValid(pseudonym);
        String nameRule = "the file name: not a pseudonym";
        if (content == null) {
            return new Reading(null, named ? TOO_LARGE : nameRule, Set.of(), true);
        }
        StoreResult<Object> read = DirectoryYaml.read(content);
        if (!read.isOk()) {
            Set<String> hashes = subjectHashesIn(textOf(content));
            return new Reading(null, named ? Objects.requireNonNull(read.detail()) : nameRule, hashes,
                    hashes.isEmpty());
        }
        Object root = Objects.requireNonNull(read.value());
        if (!named) {
            return leftOut(nameRule, root, content);
        }
        try {
            return new Reading(entry(root, pseudonym), null, Set.of(), false);
        } catch (Refused refused) {
            return leftOut(Objects.requireNonNull(refused.getMessage()), root, content);
        }
    }

    /**
     * The reading of a file that is YAML and no entry. A mapping with a subject hash of the form is the entry of its
     * pair, and one with neither {@value #SUBJECT_HASH} nor {@value #CONFIRMED}, whose text holds the key
     * {@value #SUBJECT_HASH} nowhere below either, that of a prefilled entry, which no person holds; of any other the
     * text decides.
     */
    private static Reading leftOut(String rule, Object root, byte[] content) {
        String text = textOf(content);
        if (root instanceof Map<?, ?> keys) {
            if (keys.get(SUBJECT_HASH) instanceof String hash && SubjectHash.FORM.matcher(hash).matches()) {
                return new Reading(null, rule, Set.of(hash), false);
            }
            if (!keys.containsKey(SUBJECT_HASH) && !keys.containsKey(CONFIRMED)
                    && !SUBJECT_HASH_KEY.matcher(text).find()) {
                return new Reading(null, rule, Set.of(), false);
            }
        }
        Set<String> hashes = subjectHashesIn(text);
        return new Reading(null, rule, hashes, hashes.isEmpty());
    }

    /**
     * The text of a file for the search of its subject hashes, without a byte order mark. The bytes are read as ISO
     * 8859-1, which maps every byte, so a file that is no UTF-8 is searched as well; the key and the digits are ASCII.
     */
    private static String textOf(byte[] content) {
        String text = new String(content, StandardCharsets.ISO_8859_1);
        return text.startsWith(BYTE_ORDER_MARK) ? text.substring(BYTE_ORDER_MARK.length()) : text;
    }

    /**
     * The subject hashes a text names behind the key {@value #SUBJECT_HASH}, in lower case: several for a file an
     * unfinished merge left with both sides.
     */
    private static Set<String> subjectHashesIn(String text) {
        Set<String> hashes = new HashSet<>();
        Matcher key = SUBJECT_HASH_KEY.matcher(text);
        Matcher value = SUBJECT_HASH_VALUE.matcher(text);
        while (key.find()) {
            if (value.region(key.end(), text.length()).lookingAt()) {
                hashes.add(value.group(1).toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(hashes);
    }

    /**
     * Registers the subject hash of a bound entry: the first path in path order holds it, a later one is logged as a
     * duplicate and stays resolvable by its pseudonym only.
     */
    private static void registerSubjectHash(Entry entry, String path, Map<String, String> bySubjectHash,
            Map<String, String> pathBySubjectHash) {
        String subjectHash = entry.subjectHash();
        if (subjectHash == null) {
            return;
        }
        String first = pathBySubjectHash.putIfAbsent(subjectHash, path);
        if (first == null) {
            bySubjectHash.put(subjectHash, entry.member().pseudonym());
        } else {
            LOGGER.warn(GitDirectoryLogMessages.WARN.SUBJECT_HASH_DUPLICATE, first, path);
        }
    }

    /**
     * What the read made of {@value #ERASURES}: the former members its readable items record, and the rule the file
     * breaks when it or one of its items does not read. While it breaks one, the former members are those the read
     * could tell, and whether a further pseudonym was erased cannot be told.
     *
     * @param formerMembers the former members by pseudonym
     * @param brokenRule    {@link #ERASURES_UNREADABLE} or {@link #ERASURE_ITEM_UNREADABLE}, or {@code null} when the
     *                      file and every item of it read
     */
    private record Erasures(Map<String, PersonEntry.FormerMember> formerMembers, @Nullable String brokenRule) {

        /** What a tip without the file records: nobody, and nothing that does not read. */
        static final Erasures NONE = new Erasures(Map.of(), null);

        Erasures {
            formerMembers = Map.copyOf(formerMembers);
        }
    }

    /**
     * Reads {@value #ERASURES} item by item. An item that breaks a rule is logged and left out, and the read records
     * {@link #ERASURE_ITEM_UNREADABLE}. A further item that breaks no other rule and names a pseudonym an earlier
     * item records is logged and left out as well; it hides no pseudonym, so the read records no rule for it. A file
     * that is no sequence of items is logged and gives no former member: it records {@link #ERASURES_UNREADABLE},
     * unless it holds no content at all, as {@link #recordsNobody(byte[])} tells, which records nobody. A symbolic
     * link, a submodule or a directory at the path is no file the read takes and is logged and recorded the same way;
     * only a tip that holds nothing there records nobody without a log.
     */
    private static Erasures readErasures(MainTip tip, String alias) throws IOException {
        if (!tip.has(ERASURES)) {
            if (!tip.holdsNoFileAt(ERASURES)) {
                return Erasures.NONE;
            }
            LOGGER.warn(GitDirectoryLogMessages.WARN.FILE_REFUSED, alias, ERASURES, NOT_A_FILE);
            return new Erasures(Map.of(), ERASURES_UNREADABLE);
        }
        byte @Nullable [] content = tip.content(ERASURES).orElse(null);
        List<?> items;
        try {
            if (!(yaml(content) instanceof List<?> sequence)) {
                throw new Refused(ROOT + ": not a sequence");
            }
            items = sequence;
        } catch (Refused refused) {
            LOGGER.warn(GitDirectoryLogMessages.WARN.FILE_REFUSED, alias, ERASURES, refused.getMessage());
            return content != null && recordsNobody(content) ? Erasures.NONE
                    : new Erasures(Map.of(), ERASURES_UNREADABLE);
        }
        Map<String, PersonEntry.FormerMember> formerMembers = new TreeMap<>();
        @Nullable String brokenRule = null;
        for (int index = 0; index < items.size(); index++) {
            String at = "[" + index + "]";
            try {
                PersonEntry.FormerMember formerMember = erasure(items.get(index), at);
                if (formerMembers.putIfAbsent(formerMember.pseudonym(), formerMember) != null) {
                    String duplicate = at + "." + PSEUDONYM + ": duplicate pseudonym";
                    LOGGER.warn(GitDirectoryLogMessages.WARN.ENTRY_SKIPPED, ERASURES, duplicate);
                }
            } catch (Refused refused) {
                LOGGER.warn(GitDirectoryLogMessages.WARN.ENTRY_SKIPPED, ERASURES, refused.getMessage());
                brokenRule = ERASURE_ITEM_UNREADABLE;
            }
        }
        return new Erasures(formerMembers, brokenRule);
    }

    /** Checks one item of {@value #ERASURES} and builds its former member. */
    private static PersonEntry.FormerMember erasure(@Nullable Object value, String at) {
        if (!(value instanceof Map<?, ?> item)) {
            throw new Refused(at + ": not a mapping");
        }
        if (!(item.get(PSEUDONYM) instanceof String pseudonym) || !Pseudonyms.isValid(pseudonym)) {
            throw new Refused(at + "." + PSEUDONYM + ": not a pseudonym");
        }
        date(item, DATE, at);
        Set<Membership> memberships = memberships(item.get(MEMBERSHIPS), at + "." + MEMBERSHIPS);
        return new PersonEntry.FormerMember(pseudonym, memberships);
    }

    /** Checks one entry and builds it. */
    private static Entry entry(Object value, String pseudonym) {
        if (!(value instanceof Map<?, ?> keys)) {
            throw new Refused(ROOT + ": not a mapping");
        }
        boolean hasSubjectHash = keys.containsKey(SUBJECT_HASH);
        if (hasSubjectHash != keys.containsKey(CONFIRMED)) {
            throw new Refused(ROOT + ": not both or neither of " + SUBJECT_HASH + " and " + CONFIRMED);
        }
        @Nullable String subjectHash = null;
        @Nullable LocalDate confirmed = null;
        if (hasSubjectHash) {
            if (!(keys.get(SUBJECT_HASH) instanceof String hash) || !SubjectHash.FORM.matcher(hash).matches()) {
                throw new Refused(SUBJECT_HASH + ": not 64 lowercase hex digits");
            }
            subjectHash = hash;
            confirmed = date(keys, CONFIRMED, ROOT);
        }
        if (!(keys.get(NAME) instanceof String name) || name.isBlank()) {
            throw new Refused(NAME + ": not a non-blank string");
        }
        Set<Membership> memberships = memberships(keys.get(MEMBERSHIPS), MEMBERSHIPS);
        List<PersonEntry.Contact> contacts = keys.containsKey(CONTACTS) ? contacts(keys.get(CONTACTS)) : List.of();
        @Nullable String initials = keys.containsKey(INITIALS) ? initials(keys.get(INITIALS)) : null;
        PersonEntry.@Nullable Image image = keys.containsKey(IMAGE) ? image(keys.get(IMAGE)) : null;
        LocalDate since = date(keys, SINCE, ROOT);
        return new Entry(subjectHash, confirmed, since,
                new PersonEntry.Member(pseudonym, name, memberships, contacts, initials, image,
                        tags(keys.get(TAGS))));
    }

    /**
     * Reads the tags of an entry as stored: the strings of a sequence, in their order. Another shape reads as no tags
     * and an item that is no string is left out, so an invalid tag never costs the entry (GDR-DIR-12).
     */
    private static List<String> tags(@Nullable Object value) {
        if (!(value instanceof List<?> items)) {
            return List.of();
        }
        List<String> tags = new ArrayList<>(items.size());
        for (Object item : items) {
            if (item instanceof String tag) {
                tags.add(tag);
            }
        }
        return List.copyOf(tags);
    }

    /**
     * Checks a sequence of contacts, each a mapping with the strings {@code type} and {@code value} and the optional
     * boolean {@code preferred}; the catalog of the types is checked by a write, not by the reading.
     */
    private static List<PersonEntry.Contact> contacts(@Nullable Object value) {
        if (!(value instanceof List<?> items)) {
            throw new Refused(CONTACTS + ": not a sequence");
        }
        List<PersonEntry.Contact> contacts = new ArrayList<>(items.size());
        for (int index = 0; index < items.size(); index++) {
            String at = CONTACTS + "[" + index + "]";
            if (!(items.get(index) instanceof Map<?, ?> item)) {
                throw new Refused(at + ": not a mapping");
            }
            if (!(item.get(TYPE) instanceof String type) || type.isBlank()) {
                throw new Refused(at + "." + TYPE + ": not a non-blank string");
            }
            if (!(item.get(VALUE) instanceof String text) || text.isBlank()) {
                throw new Refused(at + "." + VALUE + ": not a non-blank string");
            }
            @Nullable Object preferred = item.get(PREFERRED);
            if (item.containsKey(PREFERRED) && !(preferred instanceof Boolean)) {
                throw new Refused(at + "." + PREFERRED + ": not a boolean");
            }
            contacts.add(new PersonEntry.Contact(type, text, Boolean.TRUE.equals(preferred)));
        }
        return List.copyOf(contacts);
    }

    /** Checks the initials: 2 to 6 letters A to Z. */
    private static String initials(@Nullable Object value) {
        if (!(value instanceof String initials) || !Initials.isValid(initials)) {
            throw new Refused(INITIALS + ": not 2 to 6 letters A-Z");
        }
        return initials;
    }

    /** Checks the reference to the profile image: a mapping with the strings {@code format} and {@code id}. */
    private static PersonEntry.Image image(@Nullable Object value) {
        if (!(value instanceof Map<?, ?> keys)) {
            throw new Refused(IMAGE + ": not a mapping");
        }
        if (!(keys.get(FORMAT) instanceof String format) || !FORMAT_FORM.matcher(format).matches()) {
            throw new Refused(IMAGE + "." + FORMAT + ": not of the form " + FORMAT_FORM.pattern());
        }
        if (!(keys.get(ID) instanceof String id) || !BLOB_ID_FORM.matcher(id).matches()) {
            throw new Refused(IMAGE + "." + ID + ": not 40 lowercase hex digits");
        }
        return new PersonEntry.Image(format, id);
    }

    /**
     * Tells whether an entry file stores its tags as the reading returns them: it holds no key {@value #TAGS}, or a
     * sequence of strings only. Any other value, a scalar, a key without a value or a sequence with an item that is no
     * string, holds more than {@link #parse} returns of it, so a write of the tags must replace it also when the entry
     * reads as the tags given.
     *
     * @param content the content of {@code persons/<pseudonym>.yaml}
     * @return whether the stored tags are the tags read; {@code true} also for a file that is no YAML mapping, which
     *         the reading leaves out
     */
    static boolean storesTagsAsRead(byte[] content) {
        StoreResult<Object> read = DirectoryYaml.read(content);
        if (!read.isOk() || !(read.value() instanceof Map<?, ?> keys) || !keys.containsKey(TAGS)) {
            return true;
        }
        return keys.get(TAGS) instanceof List<?> items && items.stream().allMatch(String.class::isInstance);
    }

    /**
     * Parses the content of an entry file as the reading does, without logging, for a write that tells whether a content
     * reads as an entry.
     *
     * @param content   the content of {@code persons/<pseudonym>.yaml}
     * @param pseudonym the pseudonym the file is named by
     * @return the entry, or empty for a file the reading would leave out
     */
    static Optional<Entry> parse(byte[] content, String pseudonym) {
        if (content.length > DirectoryYaml.MAX_FILE_BYTES) {
            return Optional.empty();
        }
        StoreResult<Object> read = DirectoryYaml.read(content);
        if (!read.isOk()) {
            return Optional.empty();
        }
        try {
            return Optional.of(entry(Objects.requireNonNull(read.value()), pseudonym));
        } catch (Refused refused) {
            return Optional.empty();
        }
    }

    /** What {@value #ERASURES} says about a pseudonym. */
    enum Erasure {

        /** An item records the pseudonym. */
        RECORDED,

        /** No item records the pseudonym. */
        NOT_RECORDED,

        /** The file does not read as a sequence, so whether it records the pseudonym cannot be told. */
        UNREADABLE
    }

    /**
     * Tells what the content of {@value #ERASURES} says about a pseudonym, without logging; the check of a save step
     * that must not write an entry under an erased pseudonym. An item records the pseudonym when it is a mapping whose
     * {@code pseudonym} is that pseudonym, also an item the reading leaves out for another rule, so an erasure is never
     * undone by a broken date. A file that holds only blank lines, comments, directives and document start markers
     * records none. Any other file that gives the reading no former member, larger than
     * {@value DirectoryYaml#MAX_FILE_BYTES} bytes, no YAML or no sequence at its root, is {@link Erasure#UNREADABLE}.
     *
     * @param content   the content of {@value #ERASURES}
     * @param pseudonym the pseudonym
     * @return what the file says about it
     */
    static Erasure erasure(byte[] content, String pseudonym) {
        StoreResult<Object> read = DirectoryYaml.read(content);
        if (read.isOk() && read.value() instanceof List<?> items) {
            boolean recorded = items.stream()
                    .anyMatch(item -> item instanceof Map<?, ?> keys && pseudonym.equals(keys.get(PSEUDONYM)));
            return recorded ? Erasure.RECORDED : Erasure.NOT_RECORDED;
        }
        return recordsNobody(content) ? Erasure.NOT_RECORDED : Erasure.UNREADABLE;
    }

    /**
     * Tells whether a content of {@value #ERASURES} that is no sequence records nobody: it is within the bound of the
     * reading and holds only blank lines, comments, directives and document start markers.
     */
    private static boolean recordsNobody(byte[] content) {
        return content.length <= DirectoryYaml.MAX_FILE_BYTES && PersonYaml.holdsNoContent(content);
    }

    /** Checks a required ISO 8601 calendar date and returns it. */
    private static LocalDate date(Map<?, ?> keys, String key, String at) {
        String keyPath = ROOT.equals(at) ? key : at + "." + key;
        if (!(keys.get(key) instanceof String text)) {
            throw new Refused(keyPath + ": not an ISO 8601 calendar date");
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new Refused(keyPath + ": not an ISO 8601 calendar date");
        }
    }

    /** Checks a sequence of memberships, each a mapping with the non-blank strings {@code team} and {@code role}. */
    private static Set<Membership> memberships(@Nullable Object value, String keyPath) {
        if (!(value instanceof List<?> items)) {
            throw new Refused(keyPath + ": not a sequence");
        }
        Set<Membership> memberships = new LinkedHashSet<>();
        for (int index = 0; index < items.size(); index++) {
            String at = keyPath + "[" + index + "]";
            if (!(items.get(index) instanceof Map<?, ?> item)) {
                throw new Refused(at + ": not a mapping");
            }
            if (!(item.get(TEAM) instanceof String team) || team.isBlank()) {
                throw new Refused(at + "." + TEAM + ": not a non-blank string");
            }
            if (!(item.get(ROLE) instanceof String role) || role.isBlank()) {
                throw new Refused(at + "." + ROLE + ": not a non-blank string");
            }
            memberships.add(new Membership(team, role));
        }
        return memberships;
    }

    /** Reads the YAML of a content the tip gave; {@code null} is a file larger than the tip reads. */
    private static Object yaml(byte @Nullable [] content) {
        if (content == null) {
            throw new Refused(TOO_LARGE);
        }
        StoreResult<Object> read = DirectoryYaml.read(content);
        if (!read.isOk()) {
            throw new Refused(Objects.requireNonNull(read.detail()));
        }
        return Objects.requireNonNull(read.value());
    }

    /**
     * Returns the commit the index was read at.
     *
     * @return the full commit id, or {@code null} when the repository had no {@code main}
     */
    @Nullable
    String commitId() {
        return commitId;
    }

    /**
     * Returns the number of entries, bound and unbound.
     *
     * @return the number
     */
    int entryCount() {
        return members.size();
    }

    /**
     * Returns the number of erased pseudonyms.
     *
     * @return the number
     */
    int erasedCount() {
        return erased.formerMembers().size();
    }

    /**
     * Returns the rule {@value #ERASURES} breaks while it or one of its items does not read. While it breaks one, a
     * pseudonym for which {@link #entry(String)} is empty may have been erased: the index cannot tell.
     *
     * @return {@link #ERASURES_UNREADABLE} or {@link #ERASURE_ITEM_UNREADABLE}, or empty when the file and every item
     *         of it read
     */
    Optional<String> brokenErasuresRule() {
        return Optional.ofNullable(erased.brokenRule());
    }

    /**
     * Returns the pseudonym of the bound entry holding a subject hash.
     *
     * @param subjectHash the subject hash
     * @return the pseudonym, or empty when no entry holds it
     */
    Optional<String> pseudonymOf(String subjectHash) {
        return Optional.ofNullable(pseudonymBySubjectHash.get(subjectHash));
    }

    /**
     * Tells whether a bound entry holds a subject hash.
     *
     * @param subjectHash the subject hash
     * @return whether one does
     */
    boolean holdsSubjectHash(String subjectHash) {
        return pseudonymBySubjectHash.containsKey(subjectHash);
    }

    /**
     * Tells whether an entry file that does not read holds a subject hash. The person of that hash has an entry, though
     * {@link #pseudonymOf(String)} may be empty.
     *
     * @param subjectHash the subject hash
     * @return whether one does; {@code false} also while a file does not tell whose it is, which only the log says
     */
    boolean unreadableHolds(String subjectHash) {
        return unreadableSubjectHashes.contains(subjectHash);
    }

    /**
     * Tells whether the entry file of a pseudonym does not read. {@link #entry(String)} then gives no member for it,
     * though the pseudonym has a file.
     *
     * @param pseudonym the pseudonym
     * @return whether the tip holds a file of that name the read left out
     */
    boolean unreadable(String pseudonym) {
        Parsed file = parsed.get(PersonSave.path(pseudonym));
        return file != null && file.reading().entry() == null;
    }

    /**
     * Returns the entry of a pseudonym: the member, bound or unbound, or else the former member of
     * {@value #ERASURES}; a pseudonym with both resolves to the member. A reused entry file returns the very member the
     * previous index returned.
     *
     * @param pseudonym the pseudonym
     * @return the entry, or empty when the pseudonym has neither; while {@link #brokenErasuresRule()} names a rule,
     *         empty says only that the pseudonym has no current entry, and while {@link #unreadable(String)} is true,
     *         neither answer says what the file of the pseudonym holds
     */
    Optional<PersonEntry> entry(String pseudonym) {
        Entry member = members.get(pseudonym);
        if (member != null) {
            return Optional.of(member.member());
        }
        return Optional.ofNullable(erased.formerMembers().get(pseudonym));
    }

    /**
     * Returns the checked entry of a current member, with whether it is bound and its dates.
     *
     * @param pseudonym the pseudonym
     * @return the entry, or empty when no current entry has the pseudonym; a former member has none
     */
    Optional<Entry> member(String pseudonym) {
        return Optional.ofNullable(members.get(pseudonym));
    }

    /**
     * Returns the candidates of a person search (GDR-DIR-13): the current entries that hold at least one of the
     * memberships and store every tag of {@code allOf} and at least one of {@code anyOf}, read from the maps from a
     * membership and from a stored tag to the pseudonyms. An empty set and an empty list restrict nothing. The caller
     * decides on the tags a person holds of those stored, and on every other criterion.
     *
     * @param anyMembership the memberships a candidate holds at least one of, possibly none
     * @param tags          the tag criteria; {@code noneOf} is left to the caller
     * @return the candidates in ascending order of their pseudonyms, possibly none
     */
    List<Entry> candidates(Set<Membership> anyMembership, TagCriteria tags) {
        if (anyMembership.isEmpty() && tags.allOf().isEmpty() && tags.anyOf().isEmpty()) {
            return ordered;
        }
        @Nullable Set<String> pseudonyms = null;
        if (!anyMembership.isEmpty()) {
            pseudonyms = union(anyMembership, holders);
        }
        for (String tag : tags.allOf()) {
            pseudonyms = both(pseudonyms, byTag.getOrDefault(tag, Set.of()));
        }
        if (!tags.anyOf().isEmpty()) {
            pseudonyms = both(pseudonyms, union(tags.anyOf(), byTag));
        }
        return new TreeSet<>(Objects.requireNonNull(pseudonyms)).stream()
                .map(pseudonym -> Objects.requireNonNull(members.get(pseudonym))).toList();
    }

    /** Returns the pseudonyms a map holds for at least one of the keys. */
    private static <K> Set<String> union(Iterable<K> keys, Map<K, Set<String>> map) {
        Set<String> union = new HashSet<>();
        for (K key : keys) {
            union.addAll(map.getOrDefault(key, Set.of()));
        }
        return union;
    }

    /** Returns the pseudonyms of both sets; {@code null} stands for every pseudonym. */
    private static Set<String> both(@Nullable Set<String> first, Set<String> second) {
        if (first == null) {
            return new HashSet<>(second);
        }
        first.retainAll(second);
        return first;
    }

    /**
     * Returns what this index made of an entry file, a file it left out included, when its blob id is the given one: the
     * answer the reading gives for that file, so a save step that reuses it reads, sizes and hashes nothing of the file.
     *
     * @param path   the repository-relative path of the entry file
     * @param blobId the full blob id of the file on the tip
     * @return the reading, or empty when this index read another blob or none at the path
     */
    Optional<Reading> readingAt(String path, String blobId) {
        Parsed before = parsed.get(path);
        return before != null && before.blobId().equals(blobId) ? Optional.of(before.reading()) : Optional.empty();
    }

    /**
     * Tells whether a path is an entry file the reading takes.
     *
     * @param path the repository-relative path
     * @return whether it is a file {@code <name>.yaml} directly below {@value #PERSONS}
     */
    static boolean isEntryFile(String path) {
        return isEntryPath(path);
    }

    /**
     * Returns the initials the current members hold, bound and unbound, other than those of one entry (GDR-DIR-18): the
     * values an assignment and a chosen value must not take. Former members hold none, so an erasure frees the initials
     * of the erased entry.
     *
     * @param excluded the pseudonym of the entry whose own initials are not counted
     * @return the initials, possibly none
     */
    Set<String> initialsOtherThan(String excluded) {
        Set<String> taken = HashSet.newHashSet(initialsByHolder.size());
        initialsByHolder.forEach((holder, held) -> {
            if (!holder.equals(excluded)) {
                taken.add(held);
            }
        });
        return Collections.unmodifiableSet(taken);
    }

    /**
     * Renders the commit and the counts, never an entry.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "PersonIndex[commitId=" + commitId + ", entries=" + members.size() + ", erased="
                + erased.formerMembers().size() + "]";
    }

    /**
     * A checked entry.
     *
     * @param subjectHash the subject hash, {@code null} for an unbound entry
     * @param confirmed   the date of the last confirmation, {@code null} for an unbound entry
     * @param since       the date the entry was created
     * @param member      the entry as the person directory returns it
     */
    record Entry(@Nullable String subjectHash, @Nullable LocalDate confirmed, LocalDate since,
    PersonEntry.Member member) {

        /**
         * Tells whether the entry is bound to a subject.
         *
         * @return whether it holds a subject hash
         */
        boolean bound() {
            return subjectHash != null;
        }
    }

    /** What a read made of one entry file, with its blob id. */
    private record Parsed(String blobId, Reading reading) {
    }

    /**
     * What the reading makes of an entry file: its entry, or the rule it breaks and whose it is as far as it tells.
     *
     * @param entry                   the entry, or {@code null} for a file that does not read
     * @param rule                    the rule a file that does not read breaks, naming no value, else {@code null}
     * @param unreadableSubjectHashes the subject hashes a file that does not read holds, else none
     * @param ownerUnknown            whether the file does not read and does not tell whose it is: neither a subject
     *                                hash nor that it is a prefilled entry
     */
    record Reading(@Nullable Entry entry, @Nullable String rule, Set<String> unreadableSubjectHashes,
    boolean ownerUnknown) {

        Reading {
            unreadableSubjectHashes = Set.copyOf(unreadableSubjectHashes);
        }

        /** Renders whether the file reads and the rule, never the entry or a subject hash (GDR-NFR-3). */
        @Override
        public String toString() {
            return "Reading[reads=" + (entry != null) + ", rule=" + rule + "]";
        }
    }

    /** An entry or a file the reading refuses, carrying the rule, never a value. */
    private static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refused(String rule) {
            super(rule, null, false, false);
        }
    }
}
