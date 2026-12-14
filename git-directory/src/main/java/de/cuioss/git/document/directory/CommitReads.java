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


import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * The reads of a commit or a tree of the persons' clone that the directory takes from a remote it does not control,
 * with JGit's unchecked parse failures converted into the checked {@link CorruptObjectException} they mean (checked
 * against JGit 7.8.1.202611041320-r).
 * <p>
 * JGit 7.8.1 {@code RevCommit.parseCanonical}, which {@code RevWalk.parseCommit} and the walk of
 * {@code RevWalk.isMergedInto} reach for every commit they parse, reads a malformed commit unchecked: a tree or parent
 * line that is no object id raises {@link InvalidObjectIdException}, a commit that ends within its header lines raises
 * {@link ArrayIndexOutOfBoundsException}, and a tree or parent line that names an object the walk already holds as
 * another type raises {@link ClassCastException}. Its {@code CanonicalTreeParser} reads a tree that ends inside an
 * entry past its end, with {@link ArrayIndexOutOfBoundsException}. Each means the object is corrupt, so every reader
 * turns it into the {@link IOException} path that already ends its read as a result: the passed-on {@code FAILED} of
 * {@link MainTip#read} and of the person save ({@link PersonSave}), and the missing commit of
 * {@code GitPersonDirectory.contains}. The converted exception keeps the JGit exception as its cause: the constructor
 * {@code CorruptObjectException(AnyObjectId, String)} of JGit 7.8.1 sets none, so the cause is set by
 * {@link Throwable#initCause}. A reader names the class of the converted exception only, never a message
 * (GDR-NFR-3). Every other exception propagates.
 * <p>
 * {@code git-store} converts its own reads the same way in a package-private class; this module does not depend on it,
 * so the conversion is its own.
 */
final class CommitReads {

    private CommitReads() {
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
            var corrupt = new CorruptObjectException(id, type);
            corrupt.initCause(e);
            throw corrupt;
        }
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
        return read(id, "commit", () -> walk.parseCommit(id));
    }

    /**
     * Tells whether a commit is reachable from a tip, as {@code RevWalk.isMergedInto} does, which parses every commit
     * it walks.
     *
     * @param walk the walk
     * @param base the commit looked for
     * @param tip  the tip the walk starts at
     * @return whether {@code base} is reachable from {@code tip}
     * @throws CorruptObjectException if JGit cannot parse a commit of the walk, named by the tip, with the JGit
     *                                exception as its cause
     * @throws IOException            as {@code RevWalk.isMergedInto}, for a missing object
     */
    static boolean isMergedInto(RevWalk walk, RevCommit base, RevCommit tip) throws IOException {
        return read(tip, "commit", () -> walk.isMergedInto(base, tip));
    }
}
