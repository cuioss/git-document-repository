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
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;


import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.tools.logging.CuiLogger;
import org.jspecify.annotations.Nullable;

/**
 * One read of the person directory {@code git} from the persons' repository at one commit (GDR-DIR-2, GDR-DIR-4). The
 * value is immutable, so {@link GitPersonDirectory} publishes it whole and a read takes no lock.
 * <p>
 * Every file {@code persons/<pseudonym>.yaml} directly below {@value #PERSONS} is an entry: a mapping with
 * {@code subject-hash} (64 lowercase hex digits) and {@code confirmed} (an ISO 8601 calendar date), present together for
 * a bound entry and absent together for an unbound one, {@code name} (a non-blank string), {@code memberships} (a
 * sequence of mappings with the non-blank strings {@code team} and {@code role}, kept verbatim) and {@code since} (an
 * ISO 8601 calendar date); further keys are ignored, since the operator may extend the schema. An entry that breaks a
 * rule, whose file name is no pseudonym or whose file is larger than {@value DirectoryYaml#MAX_FILE_BYTES} bytes is left
 * out and logged as {@code GIT_DIRECTORY-100} with its path and the rule, or with {@value #UNNAMED_ENTRY} in place of
 * the path of a file whose name is no pseudonym, since that name may be a person's; of two entries with one subject hash the first
 * in path order holds it, logged as {@code GIT_DIRECTORY-103}, and the second stays resolvable by its pseudonym.
 * <p>
 * {@value #ERASURES} is read only: a sequence of mappings with {@code pseudonym}, {@code date} (an ISO 8601 calendar
 * date) and {@code memberships}, one per erased pseudonym (GDR-DIR-6). A file that breaks a rule is logged as
 * {@code GIT_DIRECTORY-101} and read as empty. No log names a name, a subject hash or another value (GDR-NFR-3).
 */
final class PersonIndex {

    /** The directory of the person entries. */
    static final String PERSONS = "persons/";

    /** The list of the erased pseudonyms. */
    static final String ERASURES = "erasures.yaml";

    /** What the log names for an entry file whose name is no pseudonym, in place of its path. */
    static final String UNNAMED_ENTRY = PERSONS + "(file name is no pseudonym)";

    private static final CuiLogger LOGGER = new CuiLogger(PersonIndex.class);

    private static final String YAML = ".yaml";
    private static final String SUBJECT_HASH = "subject-hash";
    private static final String CONFIRMED = "confirmed";
    private static final String NAME = "name";
    private static final String MEMBERSHIPS = "memberships";
    private static final String SINCE = "since";
    private static final String PSEUDONYM = "pseudonym";
    private static final String DATE = "date";
    private static final String TEAM = "team";
    private static final String ROLE = "role";

    /** The position of the root of an entry file, in a rule. */
    private static final String ROOT = "the root";

    private final @Nullable String commitId;
    private final Map<String, String> pseudonymBySubjectHash;
    private final Map<String, PersonEntry.Member> members;
    private final Map<String, PersonEntry.FormerMember> formerMembers;
    private final Map<Membership, List<String>> holders;

    private PersonIndex(@Nullable String commitId, Map<String, String> pseudonymBySubjectHash,
            Map<String, PersonEntry.Member> members, Map<String, PersonEntry.FormerMember> formerMembers) {
        this.commitId = commitId;
        this.pseudonymBySubjectHash = Map.copyOf(pseudonymBySubjectHash);
        this.members = Map.copyOf(members);
        this.formerMembers = Map.copyOf(formerMembers);
        Map<Membership, Set<String>> byMembership = new HashMap<>();
        for (PersonEntry.Member member : members.values()) {
            for (Membership membership : member.memberships()) {
                byMembership.computeIfAbsent(membership, key -> new TreeSet<>()).add(member.pseudonym());
            }
        }
        Map<Membership, List<String>> sorted = new HashMap<>();
        byMembership.forEach((membership, pseudonyms) -> sorted.put(membership, List.copyOf(pseudonyms)));
        this.holders = Collections.unmodifiableMap(sorted);
    }

    /**
     * Reads the person directory from a tip.
     *
     * @param tip   the tip of {@code main} of the persons' repository
     * @param alias the alias of the persons' repository, for the log
     * @return the index
     * @throws IOException if a blob cannot be read
     */
    static PersonIndex read(MainTip tip, String alias) throws IOException {
        Map<String, String> bySubjectHash = new HashMap<>();
        Map<String, String> pathBySubjectHash = new HashMap<>();
        Map<String, PersonEntry.Member> members = new HashMap<>();
        for (String path : new TreeSet<>(tip.files().keySet())) {
            if (isEntryPath(path)) {
                Optional<Entry> checked = checkedEntry(tip, path);
                if (checked.isPresent()) {
                    Entry entry = checked.get();
                    members.put(entry.member().pseudonym(), entry.member());
                    registerSubjectHash(entry, path, bySubjectHash, pathBySubjectHash);
                }
            }
        }
        return new PersonIndex(tip.commitId(), bySubjectHash, members, erasures(tip, alias));
    }

    /** Tells whether a path is a file {@code <name>.yaml} directly below {@value #PERSONS}. */
    private static boolean isEntryPath(String path) {
        return path.startsWith(PERSONS) && path.indexOf('/', PERSONS.length()) < 0 && path.endsWith(YAML);
    }

    /**
     * Reads and checks the entry of a path; a refused entry is logged and left out. A file name that is no pseudonym is
     * logged as {@value #UNNAMED_ENTRY}, never as the path.
     */
    private static Optional<Entry> checkedEntry(MainTip tip, String path) throws IOException {
        String pseudonym = path.substring(PERSONS.length(), path.length() - YAML.length());
        boolean named = Pseudonyms.isValid(pseudonym);
        try {
            if (!named) {
                throw new Refused("the file name: not a pseudonym");
            }
            return Optional.of(entry(yaml(tip, path), pseudonym));
        } catch (Refused refused) {
            // a file name that is no pseudonym may be a person's name or e-mail address (GDR-NFR-3)
            LOGGER.warn(GitDirectoryLogMessages.WARN.ENTRY_SKIPPED, named ? path : UNNAMED_ENTRY,
                    refused.getMessage());
            return Optional.empty();
        }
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

    /** Reads {@value #ERASURES}; a file that breaks a rule is logged and read as empty. */
    private static Map<String, PersonEntry.FormerMember> erasures(MainTip tip, String alias) throws IOException {
        if (!tip.has(ERASURES)) {
            return Map.of();
        }
        try {
            if (!(yaml(tip, ERASURES) instanceof List<?> items)) {
                throw new Refused(ROOT + ": not a sequence");
            }
            Map<String, PersonEntry.FormerMember> formerMembers = new TreeMap<>();
            for (int index = 0; index < items.size(); index++) {
                String at = "[" + index + "]";
                if (!(items.get(index) instanceof Map<?, ?> item)) {
                    throw new Refused(at + ": not a mapping");
                }
                if (!(item.get(PSEUDONYM) instanceof String pseudonym) || !Pseudonyms.isValid(pseudonym)) {
                    throw new Refused(at + "." + PSEUDONYM + ": not a pseudonym");
                }
                date(item, DATE, at);
                Set<Membership> memberships = memberships(item.get(MEMBERSHIPS), at + "." + MEMBERSHIPS);
                if (formerMembers.putIfAbsent(pseudonym, new PersonEntry.FormerMember(pseudonym, memberships)) != null) {
                    throw new Refused(at + "." + PSEUDONYM + ": duplicate pseudonym");
                }
            }
            return formerMembers;
        } catch (Refused refused) {
            LOGGER.warn(GitDirectoryLogMessages.WARN.FILE_REFUSED, alias, ERASURES, refused.getMessage());
            return Map.of();
        }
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
        if (hasSubjectHash) {
            if (!(keys.get(SUBJECT_HASH) instanceof String hash) || !SubjectHash.FORM.matcher(hash).matches()) {
                throw new Refused(SUBJECT_HASH + ": not 64 lowercase hex digits");
            }
            subjectHash = hash;
            date(keys, CONFIRMED, ROOT);
        }
        if (!(keys.get(NAME) instanceof String name) || name.isBlank()) {
            throw new Refused(NAME + ": not a non-blank string");
        }
        Set<Membership> memberships = memberships(keys.get(MEMBERSHIPS), MEMBERSHIPS);
        date(keys, SINCE, ROOT);
        return new Entry(subjectHash, new PersonEntry.Member(pseudonym, name, memberships));
    }

    /** Checks a required ISO 8601 calendar date. */
    private static void date(Map<?, ?> keys, String key, String at) {
        String keyPath = ROOT.equals(at) ? key : at + "." + key;
        if (!(keys.get(key) instanceof String text)) {
            throw new Refused(keyPath + ": not an ISO 8601 calendar date");
        }
        try {
            LocalDate.parse(text);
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

    /** Reads the YAML of a file of the tip, bounded. */
    private static Object yaml(MainTip tip, String path) throws IOException {
        Optional<byte[]> content = tip.content(path);
        if (content.isEmpty()) {
            throw new Refused("larger than " + DirectoryYaml.MAX_FILE_BYTES + " bytes");
        }
        StoreResult<Object> read = DirectoryYaml.read(content.get());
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
        return formerMembers.size();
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
     * Returns the entry of a pseudonym: the member, bound or unbound, or else the former member of
     * {@value #ERASURES}.
     *
     * @param pseudonym the pseudonym
     * @return the entry, or empty when the pseudonym has neither
     */
    Optional<PersonEntry> entry(String pseudonym) {
        PersonEntry.Member member = members.get(pseudonym);
        if (member != null) {
            return Optional.of(member);
        }
        return Optional.ofNullable(formerMembers.get(pseudonym));
    }

    /**
     * Returns the pseudonyms of the current entries holding a membership, former members excluded.
     *
     * @param membership the membership
     * @return the pseudonyms in ascending order, possibly empty
     */
    List<String> holders(Membership membership) {
        return holders.getOrDefault(membership, List.of());
    }

    /**
     * Renders the commit and the counts, never an entry.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "PersonIndex[commitId=" + commitId + ", entries=" + members.size() + ", erased=" + formerMembers.size()
                + "]";
    }

    /** A checked entry with its subject hash, {@code null} for an unbound entry. */
    private record Entry(@Nullable String subjectHash, PersonEntry.Member member) {
    }

    /** An entry or a file the reading refuses, carrying the rule, never a value. */
    private static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refused(String rule) {
            super(rule, null, false, false);
        }
    }
}
