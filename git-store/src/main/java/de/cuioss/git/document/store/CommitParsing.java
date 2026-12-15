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
import java.time.DateTimeException;


import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevObject;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The parse of a commit the store reads from a repository it does not control, with JGit's unchecked parse failures
 * converted into the checked {@link CorruptObjectException} they mean (checked against JGit 7.8.1.202611041320-r).
 * <p>
 * JGit 7.8.1 {@code RevCommit.parseCanonical}, which {@code RevWalk.parseCommit}, {@code RevWalk.parseAny},
 * {@code RevCommit.parse}, {@code RevWalk.next} and the walk of {@code RevWalk.isMergedInto} reach for every commit they
 * parse, reads a
 * malformed commit unchecked: a tree or parent line that is no object id raises {@link InvalidObjectIdException}
 * ({@code MutableObjectId.fromString}), a commit that ends within its header lines raises
 * {@link ArrayIndexOutOfBoundsException} (the read of {@code raw[ptr]}), and a tree or parent line that names an
 * object the walk already holds as another type raises {@link ClassCastException} ({@code RevWalk.lookupTree} and
 * {@code RevWalk.lookupCommit} cast the pooled object unchecked). All three mean the commit is corrupt, so every
 * caller turns them into the {@link IOException} path that already ends its operation as a result: the passed-on
 * {@code FAILED} of {@link SignatureVerification}, {@link AnchorVerification}, {@link DraftExpiry}, the listing of
 * {@link DraftReferences}, the save of {@link ExplicitSave} and the finalize of {@link DocumentFinalization},
 * {@link StoreOutcome#INCOMPLETE} of the due check of {@link AnchorEngine}, the unread source of {@link StoreIndex} and
 * the walk of {@link ListenerDispatch} that delivers nothing. A tree of such a commit that ends inside an entry, which
 * the {@code CanonicalTreeParser} of JGit 7.8.1 reads past its end with {@link ArrayIndexOutOfBoundsException}, is
 * converted by {@link #read} where {@link ExplicitSave} and {@link DocumentFinalization} walk it. A committer line JGit
 * cannot read ({@code RevCommit.getCommitterIdent} returns {@code null}) or whose time lies outside the range of
 * {@link java.time.Instant} ({@code RawParseUtils} hands the seconds to {@code Instant.ofEpochSecond}, which throws
 * {@link DateTimeException}) is converted the same way by {@link #committer}. Every other exception propagates.
 * <p>
 * Every {@link CorruptObjectException} a conversion creates carries the JGit or JDK exception it replaces as its cause:
 * the constructor {@code CorruptObjectException(AnyObjectId, String)} of JGit 7.8.1 sets none, so the cause is set by
 * {@link Throwable#initCause}. A caller logs or reports the class of the converted exception only, never its message or
 * the message of its cause (GDR-NFR-3).
 */
final class CommitParsing {

    /** The type a read of a commit names in the exception it converts. */
    private static final String COMMIT = "commit";

    private CommitParsing() {
    }

    /**
     * A read of one or more objects that JGit may parse unchecked.
     *
     * @param <T> the result of the read
     */
    @FunctionalInterface
    interface ObjectRead<T extends @Nullable Object> {

        /**
         * Runs the read.
         *
         * @return its result
         * @throws IOException for a missing object or an I/O failure
         */
        T read() throws IOException;
    }

    /**
     * Runs a read of an object, a tree walk or a commit walk among them, and converts JGit's unchecked parse failures
     * into the {@link CorruptObjectException} they mean, naming the object.
     *
     * @param <T>  the result of the read
     * @param id   the object the read starts at, which names the exception
     * @param type the type of the object, for the message of the exception
     * @param read the read
     * @return the result of the read
     * @throws CorruptObjectException if JGit cannot parse an object of the read, with the JGit exception as its cause
     * @throws IOException            as the read, for a missing object or an I/O failure
     */
    static <T extends @Nullable Object> T read(AnyObjectId id, String type, ObjectRead<T> read) throws IOException {
        try {
            return read.read();
        } catch (InvalidObjectIdException | ArrayIndexOutOfBoundsException | ClassCastException e) {
            throw corrupt(id, type, e);
        }
    }

    /**
     * The {@link CorruptObjectException} of an object JGit could not parse, with the exception JGit or the JDK raised
     * as its cause.
     *
     * @param id    the object
     * @param type  the type of the object, for the message
     * @param cause the exception raised while parsing it
     * @return the exception
     */
    static CorruptObjectException corrupt(AnyObjectId id, String type, RuntimeException cause) {
        var corrupt = new CorruptObjectException(id, type);
        corrupt.initCause(cause);
        return corrupt;
    }

    /**
     * Parses a commit, an annotated tag peeled, as {@code RevWalk.parseCommit} does.
     *
     * @param walk the walk
     * @param id   the commit or the tag
     * @return the parsed commit
     * @throws CorruptObjectException if JGit cannot parse a commit on the way, with the JGit exception as its cause
     * @throws IOException            as {@code RevWalk.parseCommit}, for a missing object or one that is no commit
     */
    static RevCommit parseCommit(RevWalk walk, AnyObjectId id) throws IOException {
        return read(id, COMMIT, () -> walk.parseCommit(id));
    }

    /**
     * Parses an object of any type, as {@code RevWalk.parseAny} does.
     *
     * @param walk the walk
     * @param id   the object
     * @return the parsed object
     * @throws CorruptObjectException if JGit cannot parse the object, with the JGit exception as its cause
     * @throws IOException            as {@code RevWalk.parseAny}, for a missing object
     */
    static RevObject parseAny(RevWalk walk, AnyObjectId id) throws IOException {
        return read(id, "object", () -> walk.parseAny(id));
    }

    /**
     * Parses the raw bytes of a commit already read, as {@code RevCommit.parse(RevWalk, byte[])} does.
     *
     * @param walk the walk whose pool keeps the commit
     * @param id   the id of the commit, for the exception
     * @param raw  the raw commit
     * @return the parsed commit
     * @throws CorruptObjectException if JGit cannot parse the commit, with the JGit exception as its cause
     * @throws IOException            as {@code RevCommit.parse}, which declares it
     */
    static RevCommit parse(RevWalk walk, AnyObjectId id, byte[] raw) throws IOException {
        return read(id, COMMIT, () -> RevCommit.parse(walk, raw));
    }

    /**
     * Tells whether a commit is reachable from a tip, as {@code RevWalk.isMergedInto} does, which parses every commit
     * it walks.
     *
     * @param walk the walk, reset by the caller
     * @param base the commit looked for
     * @param tip  the tip the walk starts at
     * @return whether {@code base} is reachable from {@code tip}
     * @throws CorruptObjectException if JGit cannot parse a commit of the walk, named by the tip, with the JGit
     *                                exception as its cause
     * @throws IOException            as {@code RevWalk.isMergedInto}, for a missing object
     */
    static boolean isMergedInto(RevWalk walk, RevCommit base, RevCommit tip) throws IOException {
        return read(tip, COMMIT, () -> walk.isMergedInto(base, tip));
    }

    /**
     * The next commit of a walk, as {@code RevWalk.next} does, which parses every commit it reaches.
     *
     * @param walk  the walk, started by the caller
     * @param start the commit the walk was started at, which names the exception
     * @return the next commit; {@code null} when the walk is done
     * @throws CorruptObjectException if JGit cannot parse a commit of the walk, named by the start, with the JGit
     *                                exception as its cause
     * @throws IOException            as {@code RevWalk.next}, for a missing object
     */
    static @Nullable RevCommit next(RevWalk walk, AnyObjectId start) throws IOException {
        return read(start, COMMIT, walk::next);
    }

    /**
     * The committer of a parsed commit.
     *
     * @param commit the commit
     * @return its committer
     * @throws CorruptObjectException if the commit has no committer line JGit can read, or one whose time lies outside
     *                                the range of {@link java.time.Instant}, then with the {@link DateTimeException} as
     *                                its cause
     */
    static PersonIdent committer(RevCommit commit) throws CorruptObjectException {
        // JGit 7.8.1 RevCommit.getCommitterIdent returns null for a missing or malformed committer line, and
        // RawParseUtils.parsePersonIdent passes the seconds of the line, parsed as a long, to Instant.ofEpochSecond,
        // which throws DateTimeException for a value outside Instant.MIN to Instant.MAX (an invalid zone offset is read
        // as UTC by parseZoneOffset and raises nothing)
        PersonIdent committer;
        try {
            committer = commit.getCommitterIdent();
        } catch (DateTimeException e) {
            throw corrupt(commit, "committer", e);
        }
        if (committer == null) {
            throw new CorruptObjectException(commit, "committer");
        }
        return committer;
    }
}
