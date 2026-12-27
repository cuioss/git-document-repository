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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;


import de.cuioss.git.document.core.RepositoryReader;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevObject;
import org.eclipse.jgit.revwalk.RevTag;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The one rule that tells which Git tags are versions (GDR-STORE-6). A reference
 * {@code refs/tags/<collection>/<id>/v<n>} is a version exactly when it points at the version commit of that document
 * and number on {@code main}: a commit on the first-parent chain of {@code refs/heads/main} whose first paragraph is
 * the subject the finalize composes, {@code Finalize <collection>/<id> v<n>}. Only a finalize of the store writes
 * such a commit: every version commit lands on {@code main} as its new tip, and every save refuses a message with the
 * subject of a finalize of any document, onto {@code main} and onto every other branch, so also onto the working
 * branch whose commits the first version commit of a repository without {@code main} puts on that chain.
 * <p>
 * Every other reference of that name form is {@linkplain #foreign() foreign}: a tag pushed by another writer than the
 * store, onto a save commit for example. It is no version, so it bounds no rule that reads the versions, gives no
 * number to the next finalize but its taken name, is not anchored, and is what {@code VerifyAnchors} and the main
 * classes above the store report. A tag is read as it is in the repository given, so a clone answers for what it has
 * fetched.
 * <p>
 * An instance is the reading of one moment and immutable.
 *
 * @since 0.1
 */
public final class VersionTags {

    /**
     * A reference that is a version.
     *
     * @param reference the full name of the reference
     * @param commit    the version commit it points at
     * @param number    the number of the version, from 1
     */
    public record VersionTag(String reference, ObjectId commit, int number) {

        /**
         * Checks the components.
         *
         * @throws NullPointerException if a component is {@code null}
         */
        public VersionTag {
            Objects.requireNonNull(reference, "reference");
            Objects.requireNonNull(commit, "commit");
        }
    }

    /**
     * A reference of the name form of a version that is none.
     *
     * @param reference the full name of the reference
     * @param target    the object it points at, a tag object peeled to what it tags; {@code null} for a reference
     *                  without an object
     */
    public record ForeignTag(String reference, @Nullable ObjectId target) {

        /**
         * Checks the components.
         *
         * @throws NullPointerException if the reference is {@code null}
         */
        public ForeignTag {
            Objects.requireNonNull(reference, "reference");
        }
    }

    private static final String REPOSITORY = "repository";

    private static final Comparator<VersionTag> BY_NUMBER = Comparator.comparingInt(VersionTag::number);

    private final List<VersionTag> versions;
    private final List<ForeignTag> foreign;

    private VersionTags(List<VersionTag> versions, List<ForeignTag> foreign) {
        this.versions = List.copyOf(versions);
        this.foreign = List.copyOf(foreign);
    }

    /**
     * Reads every reference of the name form of a version.
     *
     * @param repository the repository
     * @return the versions and the foreign references, each in the order of the reference names
     * @throws IOException          if the references or a commit of {@code main} cannot be read; a reference that
     *                              points at an object the repository lacks or cannot parse is foreign and ends no
     *                              reading
     * @throws NullPointerException if the repository is {@code null}
     */
    public static VersionTags read(Repository repository) throws IOException {
        return below(Objects.requireNonNull(repository, REPOSITORY), StoreReferences.GIT_TAGS, StoreReferences.MAIN);
    }

    /**
     * Reads every reference of the name form of a version against the chain of another reference than
     * {@code refs/heads/main}: the anchoring reads the fetched {@code main} of a clone this way
     * ({@link StoreReferences#fetched}), which the store's own {@code main} is behind while it is held.
     *
     * @param repository the repository
     * @param main       the full name of the reference whose first-parent chain holds the version commits
     * @return the versions and the foreign references, each in the order of the reference names
     * @throws IOException as {@link #read(Repository)}
     */
    static VersionTags read(Repository repository, String main) throws IOException {
        return below(repository, StoreReferences.GIT_TAGS, main);
    }

    /**
     * Reads every reference of the name form of a version as the anchoring sees them: against the chain of
     * {@code refs/heads/main} and, in a clone of the store whose fetched {@code main}
     * ({@link StoreReferences#fetched}) is another commit, against that chain too. While {@code main} is held the
     * store's own one is behind, and a version above it is a version all the same (GDR-STORE-26); a repository without
     * a fetched {@code main}, a mirror clone for example, reads as {@link #read(Repository)}.
     *
     * @param repository the repository
     * @return the versions of either chain and the references that are a version of neither, each in the order of the
     *         reference names
     * @throws IOException as {@link #read(Repository)}
     */
    static VersionTags anchored(Repository repository) throws IOException {
        VersionTags own = read(repository);
        String fetched = StoreReferences.fetched(StoreReferences.MAIN);
        @Nullable Ref fetchedMain = repository.exactRef(fetched);
        @Nullable Ref main = repository.exactRef(StoreReferences.MAIN);
        if (fetchedMain == null || main != null && Objects.equals(main.getObjectId(), fetchedMain.getObjectId())) {
            return own;
        }
        SortedMap<String, VersionTag> versions = new TreeMap<>();
        own.versions.forEach(version -> versions.put(version.reference(), version));
        below(repository, StoreReferences.GIT_TAGS, fetched).versions
                .forEach(version -> versions.putIfAbsent(version.reference(), version));
        return new VersionTags(List.copyOf(versions.values()),
                own.foreign.stream().filter(tag -> !versions.containsKey(tag.reference())).toList());
    }

    /**
     * Reads the references of the name form of a version of one collection.
     *
     * @param repository the repository
     * @param collection the name of the collection
     * @return the versions and the foreign references of the documents of the collection, each in the order of the
     *         reference names
     * @throws IOException          as {@link #read(Repository)}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static VersionTags ofCollection(Repository repository, String collection) throws IOException {
        Objects.requireNonNull(collection, "collection");
        return below(Objects.requireNonNull(repository, REPOSITORY), StoreReferences.GIT_TAGS + collection + "/",
                StoreReferences.MAIN);
    }

    /**
     * Reads the references of the name form of a version of one document or entry.
     *
     * @param repository the repository
     * @param key        the document or entry
     * @return its versions in the order of their numbers, and its foreign references
     * @throws IOException          as {@link #read(Repository)}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static VersionTags of(Repository repository, DocumentKey key) throws IOException {
        VersionTags read = below(Objects.requireNonNull(repository, REPOSITORY), StoreReferences.versions(key),
                StoreReferences.MAIN);
        return new VersionTags(read.versions.stream().sorted(BY_NUMBER).toList(), read.foreign);
    }

    private static VersionTags below(Repository repository, String prefix, String main) throws IOException {
        List<Ref> candidates = new ArrayList<>();
        for (Ref ref : repository.getRefDatabase().getRefsByPrefix(prefix)) {
            if (StoreReferences.isVersionReference(ref.getName())) {
                candidates.add(ref);
            }
        }
        candidates.sort(Comparator.comparing(Ref::getName));
        List<VersionTag> found = new ArrayList<>();
        List<ForeignTag> others = new ArrayList<>();
        if (candidates.isEmpty()) {
            return new VersionTags(found, others);
        }
        Set<ObjectId> subjects = new HashSet<>();
        List<Pointed> targets = new ArrayList<>();
        for (Ref ref : candidates) {
            Pointed pointed = pointed(repository, ref);
            targets.add(pointed);
            @Nullable ObjectId target = pointed.target();
            if (pointed.named() && target != null) {
                subjects.add(target);
            }
        }
        Set<ObjectId> onMain = onMain(repository, main, subjects);
        for (int index = 0; index < candidates.size(); index++) {
            String name = candidates.get(index).getName();
            Pointed pointed = targets.get(index);
            @Nullable ObjectId target = pointed.target();
            // a commit of main may carry tags of other names: only the one its subject names is its version
            if (pointed.named() && target != null && onMain.contains(target)) {
                found.add(new VersionTag(name, target, numberOf(name)));
            } else {
                others.add(new ForeignTag(name, target));
            }
        }
        return new VersionTags(found, others);
    }

    /** What a reference points at, and whether it is a commit with the finalize subject the reference names. */
    private record Pointed(@Nullable ObjectId target, boolean named) {
    }

    /**
     * Reads what a reference points at, an annotated tag peeled, on a walk of {@link RepositoryReader}. A blob, a
     * tree, an object the repository lacks and an object that cannot be parsed are no version commit: the reference
     * is foreign, with the last object that could be named as its target, so one tag never ends the reading of the
     * others. Every reference is read on a walk of its own: JGit 8.0.0 {@code RevCommit.parseCanonical} enters the
     * tree id of a commit into the pool of its walk before it reads the parents, so a commit that cannot be parsed
     * leaves an object of the wrong type there, which a later read of that id on the same walk would be answered
     * with.
     */
    private static Pointed pointed(Repository repository, Ref ref) throws IOException {
        @Nullable ObjectId id = ref.getObjectId();
        if (id == null) {
            return new Pointed(null, false);
        }
        ObjectId target = id.copy();
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevObject object = RepositoryReader.parseAny(walk, target);
            while (object instanceof RevTag tag) {
                target = tag.getObject().copy();
                object = RepositoryReader.parseAny(walk, target);
            }
            if (!(object instanceof RevCommit commit)) {
                return new Pointed(target, false);
            }
            String message = RepositoryReader.read(commit, "commit", () -> {
                walk.parseBody(commit);
                return commit.getFullMessage();
            });
            commit.disposeBody();
            return new Pointed(target, subject(ref.getName()).equals(DocumentFinalization.firstParagraph(message)));
        } catch (MissingObjectException | IncorrectObjectTypeException | CorruptObjectException _) {
            // IncorrectObjectTypeException: an annotated tag that names its object with another type than it has
            return new Pointed(target, false);
        }
    }

    /** The subject of the version commit a reference names: {@code Finalize <collection>/<id> v<n>}. */
    private static String subject(String reference) {
        String name = reference.substring(StoreReferences.GIT_TAGS.length());
        int number = name.lastIndexOf('/');
        return "Finalize " + name.substring(0, number) + " " + name.substring(number + 1);
    }

    private static int numberOf(String reference) {
        OptionalInt number = StoreReferences.versionNumberOf(reference);
        return number.orElseThrow(() -> new IllegalStateException("a version reference carries a number"));
    }

    /**
     * Those of the given commits that lie on the first-parent chain of a reference, {@code main} or its fetched
     * counterpart; the chain is walked from the tip, on a walk of its own, until every commit is found or the chain
     * ends.
     */
    private static Set<ObjectId> onMain(Repository repository, String reference, Set<ObjectId> wanted)
            throws IOException {
        Set<ObjectId> found = new HashSet<>();
        @Nullable Ref main = repository.exactRef(reference);
        @Nullable ObjectId tip = main == null ? null : main.getObjectId();
        if (wanted.isEmpty() || tip == null) {
            return found;
        }
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            @Nullable RevCommit commit = RepositoryReader.parseCommit(walk, tip);
            while (commit != null && found.size() < wanted.size()) {
                if (wanted.contains(commit)) {
                    found.add(commit.copy());
                }
                commit = commit.getParentCount() == 0 ? null
                        : RepositoryReader.parseCommit(walk, commit.getParent(0));
            }
        }
        return found;
    }

    /**
     * The references that are versions.
     *
     * @return the versions, unmodifiable
     */
    public List<VersionTag> versions() {
        return versions;
    }

    /**
     * The references of the name form of a version that are none.
     *
     * @return the foreign references, unmodifiable
     */
    public List<ForeignTag> foreign() {
        return foreign;
    }

    /**
     * The version of the highest number.
     *
     * @return the latest version; {@code null} without a version
     */
    public @Nullable VersionTag latest() {
        return versions.stream().max(BY_NUMBER).orElse(null);
    }

    /**
     * The number the next finalize of a document takes, for the tags read by {@link #of(Repository, DocumentKey)}: the
     * lowest number above its highest version whose reference name no foreign reference holds.
     *
     * @return the next number, from 1; it may exceed {@link StoreReferences#MAX_VERSION_NUMBER}
     */
    public long nextNumber() {
        @Nullable VersionTag latest = latest();
        long next = latest == null ? 1 : latest.number() + 1L;
        Set<Long> taken = new HashSet<>();
        for (ForeignTag tag : foreign) {
            taken.add((long) numberOf(tag.reference()));
        }
        while (taken.contains(next)) {
            next++;
        }
        return next;
    }
}
