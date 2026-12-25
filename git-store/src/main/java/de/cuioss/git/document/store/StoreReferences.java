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

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The reference layout of a repository of the store (GDR-STORE-2): the finalized state, the working and collection
 * branches, the versions, each stored as a Git tag (GDR-STORE-6), the drafts, the applied drafts, the uploads, the push
 * reference specifications, and the clone-only fetched branches with the fetch reference specifications (GDR-STORE-26).
 * <p>
 * Every reference name is built from segments that contain no character git-check-ref-format(1) forbids, no dot and no
 * slash: the collection name ({@code [a-z0-9-]+}, {@link DocumentCollection}), the id ({@link DocumentKey}) and the
 * pseudonym ({@code [A-Za-z0-9-]+}); the id of a per-key collection is two such segments, {@code <key>/<ulid>}, and its
 * readable key alone names the branch. A collection has one kind, never two, because JGit refuses a
 * reference nested below an existing one and one that would contain an existing one ({@code RefDatabase
 * .isNameConflicting}, JGit 8.0.0), so {@code refs/heads/<collection>} and {@code refs/heads/<collection>/<id>} cannot
 * exist side by side; {@link #collections(List)} refuses a name declared twice.
 *
 * @since 0.1
 */
public final class StoreReferences {

    /** The branch of the finalized state, {@code refs/heads/main}. */
    public static final String MAIN = "refs/heads/main";

    /** The prefix of every draft reference, {@code refs/drafts/}; never pushed (ADR-0003). */
    public static final String DRAFTS = "refs/drafts/";

    /**
     * The prefix of every applied-draft reference, {@code refs/applied/}. The reference
     * {@code refs/applied/<pseudonym>/<collection>/<id>} points at the draft commit a save last applied while a newer
     * draft was kept, so the next save applies only what the draft changed since then. It lives in the clone only:
     * never pushed, never fetched.
     */
    public static final String APPLIED = "refs/applied/";

    /**
     * The prefix of the references a save writes before its push, {@code refs/applying/}. The reference
     * {@code refs/applying/<pseudonym>/<collection>/<id>/<save commit id>} points at the draft commit the save commit
     * applies, and stays when the save could not settle the draft: once the target branch holds that save commit, the
     * next save knows from it that the applied-draft reference is out of date ({@link SaveAttempt}). It lives in the
     * clone only: never pushed, never fetched.
     */
    static final String APPLYING = "refs/applying/";

    /**
     * The prefix of every upload reference, {@code refs/uploads/}. The reference {@code refs/uploads/<ulid>} points at
     * the blob of one upload ({@link Binaries#upload}) and keeps it reachable, so no garbage collection prunes it,
     * until the draft or save that consumes it references the blob from its commit and deletes the reference; the
     * draft expiry deletes one whose ULID time lies at or before its cutoff. It lives in the clone only, like
     * {@link #DRAFTS} and {@link #APPLIED}: outside {@link #PUSH_REF_SPECS} and the fetch reference specifications, so
     * it is never pushed, fetched or pruned by a fetch, and never listed by a checkpoint.
     */
    public static final String UPLOADS = "refs/uploads/";

    /**
     * The push reference specifications of the bare clone: the branches, the Git tags and the notes, each to the same name
     * on the remote. They never carry {@code refs/drafts/*}, so no draft reaches the remote (ADR-0003).
     */
    public static final List<String> PUSH_REF_SPECS =
            List.of("refs/heads/*:refs/heads/*", "refs/tags/*:refs/tags/*", "refs/notes/*:refs/notes/*");

    /**
     * The namespaces a checkpoint lists, derived from the source side of {@link #PUSH_REF_SPECS} without its wildcard:
     * the namespaces the clone pushes, which are those {@code JGitRepositoryOperations.MIRROR_FETCH_REF_SPECS} mirrors.
     */
    private static final List<String> LISTED_NAMESPACES = PUSH_REF_SPECS.stream()
            .map(spec -> spec.substring(0, spec.indexOf(':') - 1)).toList();

    /** The prefix of every Git tag, {@code refs/tags/}. */
    public static final String GIT_TAGS = "refs/tags/";

    /**
     * The prefix of every checkpoint tag, {@code refs/tags/checkpoints/} (GDR-STORE-16): {@code refs/tags/checkpoints/<n>}
     * with {@code n} from 1, never moved or deleted.
     */
    public static final String CHECKPOINTS = "refs/tags/checkpoints/";

    /**
     * The prefix of every notes reference of anchor proofs, {@code refs/notes/anchors/} (GDR-STORE-17):
     * {@code refs/notes/anchors/<provider>} per anchor provider.
     */
    public static final String ANCHOR_NOTES = "refs/notes/anchors/";

    /**
     * The prefix of the local-only references of the anchoring, {@code refs/anchoring/}: a proof or a checkpoint commit
     * whose push failed is kept here until the next due check pushes it. Outside {@code refs/heads/},
     * {@code refs/tags/} and {@code refs/notes/}, so it is never pushed, never fetched and never pruned by a fetch.
     */
    static final String ANCHORING = "refs/anchoring/";

    /** The prefix of every branch; the one home of the constant in {@code git-store}. */
    static final String HEADS = "refs/heads/";

    /**
     * The prefix of the clone-only references of the fetched branches, {@code refs/fetched/heads/} (GDR-STORE-26): every
     * fetch of the store writes the remote branch {@code refs/heads/<branch>} to {@code refs/fetched/heads/<branch>},
     * and only the store moves its own {@code refs/heads/<branch>}: while a key is restricted, the hold
     * ({@link BranchHold}) moves it to no commit from which an unresolved offending commit is reachable. Outside
     * {@code refs/heads/}, {@code refs/tags/} and {@code refs/notes/}, so it is never pushed and never listed by a
     * checkpoint.
     */
    static final String FETCHED_HEADS = "refs/fetched/heads/";

    /**
     * Returns the clone-only reference a fetch of the store writes a remote branch to (GDR-STORE-26). A branch of a
     * clone equals it after every fetch and every accepted push, unless the store holds the branch back; a reader
     * that must not answer from a branch held back compares the two.
     *
     * @param branch the full name of a branch, {@code refs/heads/<name>}
     * @return {@code refs/fetched/heads/<name>}
     * @throws NullPointerException     if {@code branch} is {@code null}
     * @throws IllegalArgumentException if the name does not start with {@code refs/heads/}
     */
    public static String fetched(String branch) {
        if (!Objects.requireNonNull(branch, "branch").startsWith(HEADS)) {
            throw new IllegalArgumentException("branch: not a branch");
        }
        return FETCHED_HEADS + branch.substring(HEADS.length());
    }

    /**
     * The fetch reference specifications of every fetch of the store's branches, Git tags and notes: the branches into
     * {@link #FETCHED_HEADS}, the Git tags and the notes mirrored to the same name, each forced. A pruning fetch with
     * them deletes references below these destinations and, through the configured {@code remote.origin.fetch}
     * specification of the clone, a branch the remote deleted ({@link BranchHold}), never a draft or an applied-draft
     * reference. Derived from {@link #PUSH_REF_SPECS}, so a namespace the clone pushes is the namespace it fetches and
     * prunes.
     */
    static final List<String> FETCH_REF_SPECS = PUSH_REF_SPECS.stream().map(StoreReferences::fetchSpec).toList();

    /**
     * The forced fetch specification of one push specification: its source, into {@link #FETCHED_HEADS} for the
     * branches and into the same name for every other namespace.
     */
    private static String fetchSpec(String pushSpec) {
        String source = pushSpec.substring(0, pushSpec.indexOf(':'));
        String destination = source.startsWith(HEADS) ? FETCHED_HEADS + source.substring(HEADS.length())
                : pushSpec.substring(pushSpec.indexOf(':') + 1);
        return "+" + source + ":" + destination;
    }

    /** The remote of every bare clone of the store; the one home of the constant in {@code git-store}. */
    static final String ORIGIN = "origin";

    /**
     * The highest number of a version, {@value}: the reference of a version carries at most nine digits, so
     * {@link #versionNumber(DocumentKey, String)} parses none above it and {@link #version(DocumentKey, int)} builds none
     * above it.
     */
    public static final int MAX_VERSION_NUMBER = 999_999_999;

    /** The number of a checkpoint, from 1 to 999999999 without leading zeros. */
    private static final Pattern CHECKPOINT_NUMBER = Pattern.compile("[1-9]\\d{0,8}");

    /**
     * The structure of the reference of a version, {@code refs/tags/<collection>/<id>/} followed by the last segment,
     * which {@link #VERSION_NUMBER} parses.
     */
    private static final Pattern VERSION_REFERENCE = Pattern.compile("refs/tags/[a-z0-9-]+/[A-Za-z0-9-]+/([^/]*)");

    /** The form of a pseudonym. */
    private static final Pattern PSEUDONYM = Pattern.compile("[A-Za-z0-9-]+");

    /**
     * The last segment of the reference of a version, {@code v<n>} with {@code n} from 1 to 999999999 without leading
     * zeros.
     */
    private static final Pattern VERSION_NUMBER = Pattern.compile("v([1-9]\\d{0,8})");

    /** The detail of a refused pseudonym; it never carries the pseudonym. */
    static final String INVALID_PSEUDONYM = "pseudonym: invalid";

    private StoreReferences() {
    }

    /**
     * Returns the branch a save of the document or entry targets.
     *
     * @param key the key of the document or entry
     * @return {@code refs/heads/<collection>/<id>} for a per-document collection, {@code refs/heads/<collection>} for a
     *         numbered collection, {@code refs/heads/<collection>/<key>} for a per-key collection, and {@value #MAIN}
     *         for content without versions
     * @throws NullPointerException if {@code key} is {@code null}
     */
    public static String target(DocumentKey key) {
        Objects.requireNonNull(key, "key");
        var collection = key.collection();
        return switch (collection.kind()) {
            case PER_DOCUMENT -> HEADS + collection.name() + "/" + key.id();
            case NUMBERED -> HEADS + collection.name();
            case MAIN -> MAIN;
            case PER_KEY -> branch(collection, key.readableKey().orElseThrow());
        };
    }

    /**
     * Returns the branch of one readable key of a per-key collection (GDR-STORE-29), the source an index holds its files
     * under.
     *
     * @param collection  the collection
     * @param readableKey the readable key
     * @return {@link StoreOutcome#OK} with {@code refs/heads/<collection>/<key>}, or {@link StoreOutcome#MALFORMED} with
     *         the detail {@code collection: not kept per key} for a collection of another kind or {@code key: invalid}
     *         for a readable key outside {@code [A-Za-z0-9-]+}; the detail never carries the key
     * @throws NullPointerException if {@code collection} or {@code readableKey} is {@code null}
     */
    public static StoreResult<String> target(DocumentCollection collection, String readableKey) {
        Objects.requireNonNull(collection, "collection");
        Objects.requireNonNull(readableKey, "readableKey");
        if (collection.kind() != DocumentCollection.Kind.PER_KEY) {
            return StoreResult.of(StoreOutcome.MALFORMED, "collection: not kept per key");
        }
        return DocumentKey.isReadableKey(readableKey) ? StoreResult.ok(branch(collection, readableKey))
                : StoreResult.of(StoreOutcome.MALFORMED, "key: invalid");
    }

    private static String branch(DocumentCollection collection, String readableKey) {
        return HEADS + collection.name() + "/" + readableKey;
    }

    /**
     * Returns the branch at whose tip a missing target branch of the document or entry starts: the first commit of a
     * draft and of a save have it as their parent.
     *
     * @param key the key of the document or entry
     * @return {@value #MAIN}, or empty for a per-key collection, whose branch starts empty (GDR-STORE-29)
     */
    static Optional<String> start(DocumentKey key) {
        return key.collection().kind() == DocumentCollection.Kind.PER_KEY ? Optional.empty() : Optional.of(MAIN);
    }

    /**
     * Returns the prefix of the references of every version of a document or entry (GDR-STORE-6); each version is
     * stored as a Git tag below it.
     *
     * @param key the key of the document or entry
     * @return {@code refs/tags/<collection>/<id>/}, ending in {@code /}
     * @throws NullPointerException if {@code key} is {@code null}
     */
    public static String versions(DocumentKey key) {
        Objects.requireNonNull(key, "key");
        return GIT_TAGS + key.collection().name() + "/" + key.id() + "/";
    }

    /**
     * Returns the reference of one version of a document or entry (GDR-STORE-6), the Git tag that stores it.
     *
     * @param key    the key of the document or entry
     * @param number the number {@code n} of the version, counted from 1 up to {@link #MAX_VERSION_NUMBER}
     * @return {@code refs/tags/<collection>/<id>/v<n>}
     * @throws NullPointerException     if {@code key} is {@code null}
     * @throws IllegalArgumentException if {@code number} is less than 1 or greater than {@link #MAX_VERSION_NUMBER}
     */
    public static String version(DocumentKey key, int number) {
        if (number < 1) {
            throw new IllegalArgumentException("number: less than 1");
        }
        if (number > MAX_VERSION_NUMBER) {
            throw new IllegalArgumentException("number: greater than " + MAX_VERSION_NUMBER);
        }
        return versions(key) + "v" + number;
    }

    /**
     * Parses the number of the reference of a version of a document or entry (GDR-STORE-6).
     *
     * @param key the key of the document or entry
     * @param ref the full name of a reference
     * @return the number {@code n} of {@code refs/tags/<collection>/<id>/v<n>}, or empty for any other reference,
     *         a number with a leading zero or one above 999999999 included
     * @throws NullPointerException if an argument is {@code null}
     */
    public static OptionalInt versionNumber(DocumentKey key, String ref) {
        Objects.requireNonNull(ref, "ref");
        String prefix = versions(key);
        if (!ref.startsWith(prefix)) {
            return OptionalInt.empty();
        }
        return numberOf(ref.substring(prefix.length()));
    }

    /**
     * Parses the version number of a version reference of any document.
     *
     * @param ref a full reference name
     * @return the number of {@code refs/tags/<collection>/<id>/v<n>}; empty for every other name
     * @throws NullPointerException if the reference is {@code null}
     */
    public static OptionalInt versionNumberOf(String ref) {
        var reference = VERSION_REFERENCE.matcher(Objects.requireNonNull(ref, "ref"));
        return reference.matches() ? numberOf(reference.group(1)) : OptionalInt.empty();
    }

    /** Parses the last segment of the reference of a version, {@code v<n>}; empty for any other segment. */
    private static OptionalInt numberOf(String segment) {
        var number = VERSION_NUMBER.matcher(segment);
        return number.matches() ? OptionalInt.of(Integer.parseInt(number.group(1))) : OptionalInt.empty();
    }

    /**
     * Tells whether a reference is the reference of a version of some document or entry,
     * {@code refs/tags/<collection>/<id>/v<n>} (GDR-STORE-6); a checkpoint tag is none.
     *
     * @param ref the full name of a reference
     * @return whether it has the form of the reference of a version
     * @throws NullPointerException if {@code ref} is {@code null}
     */
    public static boolean isVersionReference(String ref) {
        var reference = VERSION_REFERENCE.matcher(Objects.requireNonNull(ref, "ref"));
        return reference.matches() && numberOf(reference.group(1)).isPresent();
    }

    /**
     * Returns the tag of a checkpoint (GDR-STORE-16).
     *
     * @param number the number {@code n} of the checkpoint, counted from 1
     * @return {@code refs/tags/checkpoints/<n>}
     * @throws IllegalArgumentException if {@code number} is less than 1
     */
    public static String checkpoint(int number) {
        if (number < 1) {
            throw new IllegalArgumentException("number: less than 1");
        }
        return CHECKPOINTS + number;
    }

    /**
     * Parses the number of a checkpoint tag (GDR-STORE-16).
     *
     * @param ref the full name of a reference
     * @return the number {@code n} of {@code refs/tags/checkpoints/<n>}, or empty for any other reference, a number
     *         with a leading zero or one above 999999999 included
     * @throws NullPointerException if {@code ref} is {@code null}
     */
    public static OptionalInt checkpointNumber(String ref) {
        Objects.requireNonNull(ref, "ref");
        if (!ref.startsWith(CHECKPOINTS)) {
            return OptionalInt.empty();
        }
        String number = ref.substring(CHECKPOINTS.length());
        return CHECKPOINT_NUMBER.matcher(number).matches() ? OptionalInt.of(Integer.parseInt(number))
                : OptionalInt.empty();
    }

    /**
     * Returns the notes reference of the proofs of an anchor provider (GDR-STORE-17).
     *
     * @param provider the id of the provider, of the form {@code [a-z0-9-]+}
     * @return {@code refs/notes/anchors/<provider>}
     * @throws NullPointerException if {@code provider} is {@code null}
     */
    public static String anchorNotes(String provider) {
        return ANCHOR_NOTES + Objects.requireNonNull(provider, "provider");
    }

    /**
     * Returns the prefix of the local-only references of proofs whose note was not pushed yet.
     *
     * @param provider the id of the provider
     * @return {@code refs/anchoring/<provider>/proofs/}, followed by the full id of the anchored commit; each such
     *         reference points at a blob holding the id of the notes commit the proof extends (the zero id for none), a
     *         line feed and the proof
     */
    static String retainedProofs(String provider) {
        return ANCHORING + provider + "/proofs/";
    }

    /**
     * Returns the prefix of the local-only references of checkpoint commits whose tag was not pushed yet.
     *
     * @return {@code refs/anchoring/checkpoints/}, followed by the number of the checkpoint
     */
    static String retainedCheckpoints() {
        return ANCHORING + "checkpoints/";
    }

    /**
     * Tells whether a reference is listed by a checkpoint: a reference in a namespace of {@link #PUSH_REF_SPECS} (a
     * branch, a Git tag or a notes reference), but neither a checkpoint tag nor a notes reference of anchor proofs, which
     * the anchoring itself moves (GDR-STORE-16).
     *
     * @param ref the full name of a reference
     * @return whether a checkpoint lists it
     * @throws NullPointerException if {@code ref} is {@code null}
     */
    public static boolean listedByCheckpoint(String ref) {
        Objects.requireNonNull(ref, "ref");
        return LISTED_NAMESPACES.stream().anyMatch(ref::startsWith) && !ref.startsWith(CHECKPOINTS)
                && !ref.startsWith(ANCHOR_NOTES);
    }

    /**
     * Returns the draft reference of a user for a document or entry.
     *
     * @param pseudonym the pseudonym of the user
     * @param key       the key of the document or entry
     * @return {@link StoreOutcome#OK} with {@code refs/drafts/<pseudonym>/<collection>/<id>}, or
     *         {@link StoreOutcome#MALFORMED} with the detail {@code pseudonym: invalid} for a pseudonym outside
     *         {@code [A-Za-z0-9-]+}; the detail never carries the pseudonym
     * @throws NullPointerException if {@code pseudonym} or {@code key} is {@code null}
     */
    public static StoreResult<String> draft(String pseudonym, DocumentKey key) {
        Objects.requireNonNull(pseudonym, "pseudonym");
        Objects.requireNonNull(key, "key");
        if (!isPseudonym(pseudonym)) {
            return StoreResult.of(StoreOutcome.MALFORMED, INVALID_PSEUDONYM);
        }
        return StoreResult.ok(drafts(pseudonym) + key.collection().name() + "/" + key.id());
    }

    /**
     * Returns the prefix of every draft reference of a user, {@code refs/drafts/<pseudonym>/}.
     *
     * @param pseudonym the pseudonym, already checked by {@link #isPseudonym(String)}
     * @return the prefix, ending in {@code /}
     */
    static String drafts(String pseudonym) {
        return DRAFTS + pseudonym + "/";
    }

    /**
     * Returns the applied-draft reference that belongs to a draft reference.
     *
     * @param draftRef a draft reference, below {@value #DRAFTS}
     * @return the reference of the same name below {@value #APPLIED}
     * @throws IllegalArgumentException if {@code draftRef} is no draft reference
     */
    static String applied(String draftRef) {
        if (!draftRef.startsWith(DRAFTS)) {
            throw new IllegalArgumentException("not a draft reference");
        }
        return APPLIED + draftRef.substring(DRAFTS.length());
    }

    /**
     * Returns the draft reference an applied-draft reference belongs to.
     *
     * @param appliedRef an applied-draft reference, below {@value #APPLIED}
     * @return the reference of the same name below {@value #DRAFTS}
     * @throws IllegalArgumentException if {@code appliedRef} is no applied-draft reference
     */
    static String draftOf(String appliedRef) {
        if (!appliedRef.startsWith(APPLIED)) {
            throw new IllegalArgumentException("not an applied-draft reference");
        }
        return DRAFTS + appliedRef.substring(APPLIED.length());
    }

    /**
     * Returns the prefix of the references the saves of a draft write before their push.
     *
     * @param draftRef a draft reference, below {@value #DRAFTS}
     * @return the name of the draft below {@value #APPLYING}, ending in {@code /}, followed by the full id of a save
     *         commit
     * @throws IllegalArgumentException if {@code draftRef} is no draft reference
     */
    static String applyingPrefix(String draftRef) {
        return APPLYING + applied(draftRef).substring(APPLIED.length()) + "/";
    }

    /**
     * Returns the draft reference a reference written before a push belongs to.
     *
     * @param applyingRef a reference below {@value #APPLYING}
     * @return the reference of its name without the last segment below {@value #DRAFTS}; for a name of one segment,
     *         which the store never writes, that name below {@value #DRAFTS}, which is no draft either
     */
    static String draftOfApplying(String applyingRef) {
        String name = applyingRef.substring(APPLYING.length());
        int end = name.lastIndexOf('/');
        return DRAFTS + (end < 0 ? name : name.substring(0, end));
    }

    /**
     * Tells whether a text is a valid pseudonym segment, {@code [A-Za-z0-9-]+}.
     *
     * @param pseudonym the text
     * @return whether it is a valid pseudonym
     */
    static boolean isPseudonym(String pseudonym) {
        return PSEUDONYM.matcher(pseudonym).matches();
    }

    /**
     * Checks the declared collections of a repository.
     *
     * @param collections the declared collections, in declaration order
     * @return {@link StoreOutcome#OK} with an unmodifiable copy of the collections, or {@link StoreOutcome#MALFORMED}
     *         with the detail {@code collection <name>: declared twice} for the first name declared more than once,
     *         whatever the kinds, since a name cannot be both per-document and numbered
     * @throws NullPointerException if {@code collections} or one of its elements is {@code null}
     */
    public static StoreResult<List<DocumentCollection>> collections(List<DocumentCollection> collections) {
        Objects.requireNonNull(collections, "collections");
        Set<String> names = new HashSet<>();
        for (DocumentCollection collection : collections) {
            Objects.requireNonNull(collection, "collection");
            if (!names.add(collection.name())) {
                return StoreResult.of(StoreOutcome.MALFORMED, "collection " + collection.name() + ": declared twice");
            }
        }
        return StoreResult.ok(List.copyOf(collections));
    }
}
