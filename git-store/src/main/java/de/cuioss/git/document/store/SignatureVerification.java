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

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.regex.Pattern;


import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.LargeObjectException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTag;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.eclipse.jgit.util.RawParseUtils;
import org.jspecify.annotations.Nullable;

/**
 * The signature verification of GDR-STORE-14: lists every commit reachable from a reference that has no signature valid
 * at its committer time under the {@link AllowedSigners} (checked against JGit 8.0.0).
 * <p>
 * A commit is valid when its {@code gpgsig} header holds a signature in the SSH signature format
 * (<a href="https://github.com/openssh/openssh-portable/blob/master/PROTOCOL.sshsig">PROTOCOL.sshsig</a>) that
 * verifies, in the namespace {@value SshSignatures#NAMESPACE_GIT}, over the commit without that header, and whose key
 * the allowed signers list for commits with a validity that includes the committer time, as Git checks it
 * ({@code git verify-commit} with {@code gpg.ssh.allowedSignersFile}, Git 2.35 or later). Every other commit is listed
 * once, with the first {@link Reason} that applies when the number of headers, the header, the format, the decoding,
 * the signature over the
 * commit, the key and then the paths of a restricted key are checked in this order: {@link Reason#UNSIGNED},
 * {@link Reason#NOT_SSH}, {@link Reason#MALFORMED}, {@link Reason#INVALID}, then {@link Reason#UNKNOWN_KEY} or
 * {@link Reason#OUTSIDE_VALIDITY}, and last {@link Reason#OUTSIDE_PATHS}. The committer time is read for a listed key
 * only; a commit of a listed key without a time that can be read is {@link Reason#OUTSIDE_VALIDITY}. The allowed
 * signers are those given, never a file of the repository.
 * <p>
 * A commit whose valid key is restricted to paths ({@code paths="..."}, GDR-STORE-26) is
 * {@link Reason#OUTSIDE_PATHS} when one of its changed paths lies outside them. The changed paths are every path that
 * differs from any parent, compared tree to tree without rename detection, so a rename changes both names; a root
 * commit changes every file. A path is inside when it equals a listed file or lies below a listed directory. A commit
 * whose changes pass the bound of a tree ({@link de.cuioss.git.document.core.TreeBound}) is outside as well. Stock
 * {@code git verify-commit} knows no such restriction and refuses the line of the file that carries it.
 * <p>
 * A walk that reaches a shallow commit (JGit 8.0.0 {@code ObjectDatabase.getShallowCommits}, whose parents
 * {@code RevWalk} treats as absent) is {@link StoreOutcome#INCOMPLETE}, never a success, because the commits beyond
 * the boundary cannot be checked. The shallow commits are read again after the walk; a boundary that changed while the
 * walk ran is {@link StoreOutcome#INCOMPLETE} as well.
 * <p>
 * The walk follows a version to its source (GDR-STORE-14): a version commit names the commit it was made from in its
 * trailer {@value IdentityTrailers#SOURCE_COMMIT}, and the version of a numbered entry has only {@code main} as its
 * parent, so no parent leads to that commit. Every commit a walked commit names in that trailer is checked like a
 * parent, with the commits behind it; a named commit the repository does not hold is listed as
 * {@link Reason#SOURCE_MISSING}, so a source that was removed never passes as verified. The trailer is read from the
 * message of every walked commit within {@link ExplicitSave#BLOB_LIMIT}, whoever wrote it.
 * <p>
 * A commit with more than one {@code gpgsig} header is {@link Reason#INVALID}: Git verifies the first and removes every
 * one from the signed payload, so a second header would travel along unverified.
 * <p>
 * The verification walks the history itself, newest commit time first like {@code RevWalk}, and reads every commit
 * for its check once: its size is asked first ({@link ObjectReader#getObjectSize}, the object header only in JGit 8.0.0), a commit
 * within {@link ExplicitSave#BLOB_LIMIT} is read bounded, parsed ({@code RevCommit.parse}), checked, and its body,
 * which that parse keeps in the pool of the walk, is released ({@code RevCommit.disposeBody}), so no commit body is
 * retained beyond its check and no commit above that limit is parsed. The message is read once more for the trailer
 * and released again. The walk itself still keeps one
 * {@code RevCommit} per visited commit in its pool, with its id, parents and commit time, so the memory of the
 * verification grows with the number of commits of the history, not with the size of their bodies, and the list of
 * failures grows with the number of failing commits. A larger commit is {@link Reason#MALFORMED}: its header is read as
 * a stream for its parents and its commit time only, so the commits behind it are still verified and the verification
 * goes on. A larger annotated tag the reference names is {@link Reason#MALFORMED} under its own id, read for its type
 * only; nothing behind it is reached. The store's hold of a branch and its check before a push judge a larger commit
 * differently when a key is restricted to paths: every path it changes counts as outside (GDR-STORE-26).
 * <p>
 * The one reader of the walk, through which every commit and every annotated tag of the walk is read, carries a stream
 * threshold just above {@link ExplicitSave#BLOB_LIMIT} ({@link ObjectReader#setStreamFileThreshold}, for this reader
 * only; checked against JGit 8.0.0.202612020050-r). In a repository on disk a larger commit stored as a loose object
 * is therefore streamed instead of loaded ({@code UnpackedObject.open}), and so is one stored as a whole object of a
 * pack when it is read itself ({@code Pack.load}). Two cases still load a larger commit whole: one stored as a delta in
 * a pack, and one stored whole in a pack that is the delta base of an object the walk reads, since loading a delta
 * loads its base. Source checked: {@code org/eclipse/jgit/internal/storage/file/Pack.java} of the sources jar of
 * JGit 8.0.0.202612020050-r (tag {@code v8.0.0.202612020050-r}), method {@code load(WindowCursor, long)}: a whole
 * object is inflated only when {@code delta != null || sz < curs.getStreamFileThreshold()}, so a delta base is
 * inflated whatever the threshold, and each delta is applied into a new {@code byte[]} of the result size, which fails
 * with {@code LargeObjectException.OutOfMemory} when that array cannot be allocated. The repository on disk keeps
 * its own threshold for every other reader.
 * <p>
 * The verification reads only: it changes no reference and writes no object. A finished verification is logged as
 * {@code GIT_STORE-6} with the counts only, never the reference, whose name may carry a document id. Nothing it logs
 * or returns names a key, a principal or a path (GDR-NFR-3).
 *
 * @since 0.1
 */
public final class SignatureVerification {

    private static final CuiLogger LOGGER = new CuiLogger(SignatureVerification.class);

    private static final byte[] GPGSIG = "gpgsig ".getBytes(US_ASCII);

    /** What a read of a commit names in the exception the one reader converts. */
    private static final String COMMIT = "commit";

    /** The first header line of a commit, before the id of its tree. */
    private static final String TREE = "tree ";

    /** The header line of a commit before the id of one of its parents. */
    private static final String PARENT = "parent ";

    /** The form of a full object id as a trailer carries it. */
    private static final Pattern FULL_ID = Pattern.compile("[0-9a-f]{40}");

    /** The detail, after the reference, of a history that reaches a shallow boundary. */
    static final String SHALLOW = "history is shallow";

    /** The detail of a verification by commit id whose text is no full commit id; it does not repeat the text. */
    static final String NO_FULL_COMMIT_ID = "commitId: not a full commit id";

    /** The detail, after the reference, of a shallow boundary that changed while the walk ran. */
    static final String SHALLOW_CHANGED = "shallow boundary changed";

    private SignatureVerification() {
    }

    /**
     * Why a commit has no valid signature: the closed list of the verification.
     *
     * @since 0.1
     */
    public enum Reason {
        /** The commit carries no {@code gpgsig} header. */
        UNSIGNED,
        /** The signature is not in the SSH signature format. */
        NOT_SSH,
        /** The SSH signature cannot be decoded. */
        MALFORMED,
        /** The key that made a verifying signature is not listed for commits. */
        UNKNOWN_KEY,
        /**
         * The key of a verifying signature is listed for commits, but not valid at the committer time, or the commit
         * carries no committer time that can be read.
         */
        OUTSIDE_VALIDITY,
        /**
         * The signature does not verify over the commit, or was made in another namespace, with another hash or with
         * another key type.
         */
        INVALID,
        /**
         * The key of a verifying signature is valid at the committer time, but restricted to paths, and the commit
         * changes a path outside them, or so many paths that they are not listed (GDR-STORE-26).
         */
        OUTSIDE_PATHS,
        /**
         * A commit names, in its trailer {@value IdentityTrailers#SOURCE_COMMIT}, a commit the verification cannot
         * check: the repository holds no commit of that id. It is listed under the id the trailer names, or under the
         * id of the commit that carries the trailer when the value is no full object id.
         */
        SOURCE_MISSING
    }

    /**
     * A commit without a valid signature.
     *
     * @param commitId the full id of the commit
     * @param reason   why its signature is not valid
     * @since 0.1
     */
    public record UnverifiedCommit(String commitId, Reason reason) {

        /**
         * Checks the components.
         *
         * @param commitId the full id of the commit
         * @param reason   the reason
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if {@code commitId} is no full object id
         */
        public UnverifiedCommit {
            Objects.requireNonNull(commitId, "commitId");
            Objects.requireNonNull(reason, "reason");
            if (!GitIdentity.isFullCommitId(commitId)) {
                throw new IllegalArgumentException("commitId: not a full object id");
            }
        }
    }

    /**
     * Verifies the signature of every commit reachable from a reference.
     *
     * @param repository     the repository, read only
     * @param reference      the full name of the reference, for example {@code refs/heads/main}
     * @param allowedSigners the trusted keys
     * @return {@link StoreOutcome#OK} with the commits without a valid signature in the order of the walk, newest
     *         first, and the sources that are missing ({@link Reason#SOURCE_MISSING}), empty when every commit is
     *         valid; {@link StoreOutcome#INCOMPLETE} with
     *         {@code <reference>: history is shallow} when the walk reaches a shallow commit, whose parents the
     *         repository lacks, so that no commit beyond the boundary can pass unchecked, or with
     *         {@code <reference>: shallow boundary changed} when the shallow commits read again after the walk differ
     *         from those read before it; the passed-on
     *         {@link GitOutcome#NOT_FOUND} with
     *         {@code <reference>: not found} for an unknown reference; the passed-on {@link GitOutcome#FAILED} with
     *         {@code <reference>: <simple class name of the exception>} when the repository cannot be read: an
     *         {@link IOException}, {@code CorruptObjectException} for a commit JGit cannot parse or an object too large
     *         to load (JGit's
     *         {@link LargeObjectException}, converted by {@link RepositoryReader})
     * @throws NullPointerException if an argument is {@code null}
     */
    public static StoreResult<List<UnverifiedCommit>> verify(Repository repository, String reference,
            AllowedSigners allowedSigners) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(allowedSigners, "allowedSigners");
        try {
            @Nullable Ref ref = RepositoryReader.reference(repository, reference).orElse(null);
            @Nullable ObjectId target = ref == null ? null : ref.getObjectId();
            return target == null ? notFound(reference) : walked(repository, reference, target, allowedSigners);
        }
        // a repository that cannot be read ends the verification as a result, naming the class of the failure only
        // (GDR-STORE-14, GDR-NFR-3): an IOException of a read, a malformed commit or tree and an object too large to
        // load included (every read goes through RepositoryReader, which converts JGit 8.0.0's unchecked parse
        // failures and its LargeObjectException into a CorruptObjectException); every other exception propagates
        catch (IOException e) {
            return unreadable(reference, e);
        }
    }

    /**
     * Verifies the signature of every commit reachable from a commit against trusted keys: the walk, the findings and
     * the limits of {@link #verify(Repository, String, AllowedSigners)}, started at the commit the caller names and
     * not at what a reference points to when the verification runs. A caller that verifies before it finalizes reads
     * the tip of the branch, verifies that commit and finalizes pinned to it
     * ({@link StoreWriter#finalizeVersion(Caller, Attestation, DocumentKey, String)}): the verification is then one of
     * the commit the finalize takes, whatever the branch does in between. No setting makes a finalize refuse a commit
     * that was not verified.
     *
     * @param repository     the repository, read only
     * @param commitId       the full id of the commit, 40 lower-case hexadecimal digits
     * @param allowedSigners the trusted keys
     * @return the results of {@link #verify(Repository, String, AllowedSigners)}, each detail naming the commit id in
     *         the place of the reference; {@link StoreOutcome#MALFORMED} with {@value #NO_FULL_COMMIT_ID} for a text
     *         that is no full commit id, which the detail does not repeat; the passed-on
     *         {@link GitOutcome#NOT_FOUND} with {@code <commit id>: not found} for an id the repository holds no
     *         commit under: an object it lacks, and a tree, a blob or an annotated tag
     * @throws NullPointerException if an argument is {@code null}
     */
    public static StoreResult<List<UnverifiedCommit>> verifyCommit(Repository repository, String commitId,
            AllowedSigners allowedSigners) {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(commitId, "commitId");
        Objects.requireNonNull(allowedSigners, "allowedSigners");
        if (!FULL_ID.matcher(commitId).matches()) {
            return StoreResult.of(StoreOutcome.MALFORMED, NO_FULL_COMMIT_ID);
        }
        try {
            @Nullable ObjectId commit;
            // the reader of the walk, whose bound holds for the look at the type of the object too
            try (RevWalk walk = walk(repository)) {
                commit = sourceCommit(walk.getObjectReader(), commitId);
            }
            return commit == null ? notFound(commitId) : walked(repository, commitId, commit, allowedSigners);
        } catch (IOException e) {
            // as for a reference: the class of the failure only
            return unreadable(commitId, e);
        }
    }

    /** The result for a reference or a commit id that names no commit of the repository. */
    private static StoreResult<List<UnverifiedCommit>> notFound(String named) {
        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.NOT_FOUND), null, named + ": not found");
    }

    /** The result for a repository that cannot be read, naming the class of the failure only. */
    private static StoreResult<List<UnverifiedCommit>> unreadable(String named, IOException e) {
        return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.FAILED), null,
                named + ": " + e.getClass().getSimpleName());
    }

    /**
     * The walk of a verification from an object: the target of a reference, annotated tags followed, or a commit.
     *
     * @param named  the reference or the commit id the details name
     * @param target the object the walk starts at
     */
    private static StoreResult<List<UnverifiedCommit>> walked(Repository repository, String named, ObjectId target,
            AllowedSigners allowedSigners) throws IOException {
        Set<ObjectId> shallow = Set.copyOf(repository.getObjectDatabase().getShallowCommits());
        // in the order found; a source several commits name is listed once
        Set<UnverifiedCommit> unverified = new LinkedHashSet<>();
        int commits = 0;
        try (RevWalk walk = walk(repository)) {
            ObjectReader reader = walk.getObjectReader();
            PriorityQueue<Walked> queue = new PriorityQueue<>(NEWEST_FIRST);
            Set<ObjectId> seen = new HashSet<>();
            ObjectId start = start(reader, walk, target);
            long sequence = 0;
            seen.add(start);
            queue.add(new Walked(check(walk, start, allowedSigners), sequence++));
            while (!queue.isEmpty()) {
                Walked commit = queue.poll();
                if (shallow.contains(commit.id())) {
                    // the parents of a shallow commit are absent, so the commits beyond it cannot be checked
                    return StoreResult.of(StoreOutcome.INCOMPLETE, named + ": " + SHALLOW);
                }
                commits++;
                @Nullable Reason reason = commit.reason();
                if (reason != null) {
                    unverified.add(new UnverifiedCommit(commit.id().name(), reason));
                }
                List<ObjectId> behind = new ArrayList<>(commit.parents());
                behind.addAll(sourceCommits(walk, commit.id(), unverified));
                for (ObjectId parent : behind) {
                    if (seen.add(parent)) {
                        queue.add(new Walked(check(walk, parent, allowedSigners), sequence++));
                    }
                }
            }
        }
        // the walk stops at the shallow boundary read before it; a boundary that changed in between may have let it
        // read parents a fetch has removed or skip ones it has added, so the verification fails closed
        if (!shallow.equals(Set.copyOf(repository.getObjectDatabase().getShallowCommits()))) {
            return StoreResult.of(StoreOutcome.INCOMPLETE, named + ": " + SHALLOW_CHANGED);
        }
        LOGGER.info(GitStoreLogMessages.INFO.SIGNATURES_VERIFIED, commits, unverified.size());
        return StoreResult.ok(List.copyOf(unverified));
    }

    /** The order of the walk: the newest commit time first, then the order in which the commits were reached. */
    private static final Comparator<Walked> NEWEST_FIRST = Comparator.comparingLong(Walked::time).reversed()
            .thenComparingLong(Walked::sequence);

    /**
     * A commit the walk reached, checked when it was reached.
     *
     * @param check    the check of the commit
     * @param sequence the order in which the walk reached it
     */
    private record Walked(CommitCheck check, long sequence) {

        ObjectId id() {
            return check.id();
        }

        long time() {
            return check.time();
        }

        List<ObjectId> parents() {
            return check.parents();
        }

        @Nullable
        Reason reason() {
            return check.reason();
        }
    }

    /**
     * The check of one commit, for the verification and for the store's hold of a branch (GDR-STORE-26).
     *
     * @param id           the commit
     * @param time         its commit time in seconds; 0 when a larger commit's committer line carries none
     * @param parents      its parents
     * @param reason       why its signature is not valid; {@code null} for a valid one
     * @param outsideRawPaths for {@link Reason#OUTSIDE_PATHS}, the changed paths outside the key's paths, each as the
     *                     bytes its trees hold, wrapping an array of its own; empty when the changed paths cannot be
     *                     listed, and for every other result. They are for the store's own comparison and never logged
     *                     or returned in a detail (GDR-NFR-3)
     * @param unrestricted whether the signature is valid and its key counts for every path at the committer time: no
     *                     valid entry of the key carries {@code paths}, or one valid entry carries none; {@code false}
     *                     for every unverified commit and for a valid one of a restricted key
     */
    record CommitCheck(ObjectId id, long time, List<ObjectId> parents, @Nullable Reason reason,
    List<ByteBuffer> outsideRawPaths, boolean unrestricted) {

        CommitCheck {
            parents = List.copyOf(parents);
            outsideRawPaths = List.copyOf(outsideRawPaths);
        }

        /**
         * The paths outside the key's paths, decoded as JGit 8.0.0 {@code TreeWalk.getPathString} decodes a path
         * ({@code RawParseUtils.decode}: UTF-8, else the platform default, else ISO-8859-1), sorted. A decoded path
         * does not identify a file.
         *
         * @return the decoded paths
         */
        List<String> outsidePaths() {
            return outsideRawPaths.stream().map(path -> RawParseUtils.decode(path.array())).sorted().toList();
        }

        @Override
        public String toString() {
            return "CommitCheck[id=" + id.name() + ", reason=" + reason + ", outsidePaths=" + outsideRawPaths.size()
                    + ", unrestricted=" + unrestricted + "]";
        }
    }

    /**
     * A walk set up as the verification reads: it retains no body (JGit 8.0.0 {@code RevWalk.setRetainBody(false)})
     * and its reader streams every object above {@link ExplicitSave#BLOB_LIMIT}, never raising a lower threshold the
     * repository already sets. {@link #check(RevWalk, ObjectId, AllowedSigners)} expects such a walk.
     *
     * @param repository the repository, read only
     * @return the walk, to be closed by the caller
     */
    static RevWalk walk(Repository repository) {
        RevWalk walk = RepositoryReader.walk(repository);
        walk.setRetainBody(false);
        ObjectReader reader = walk.getObjectReader();
        reader.setStreamFileThreshold(Math.min(reader.getStreamFileThreshold(), ExplicitSave.BLOB_LIMIT + 1));
        return walk;
    }

    /**
     * The commit the walk starts at: the target of the reference, annotated tags followed to the object they name. The
     * size of every object is asked before it is parsed, so an object larger than {@link ExplicitSave#BLOB_LIMIT} is
     * not loaded: it is returned as it is, so a larger commit is one finding, also behind tags, and so is a larger
     * annotated tag, whose target is then never reached. {@code RevWalk.peel} would parse the commit behind a tag
     * before its size is known.
     */
    private static ObjectId start(ObjectReader reader, RevWalk walk, ObjectId target) throws IOException {
        ObjectId current = target;
        // a malformed commit is parsed as read() parses it, through RepositoryReader, and converted the same way
        while (reader.getObjectSize(current, ObjectReader.OBJ_ANY) <= ExplicitSave.BLOB_LIMIT
                && RepositoryReader.parseAny(walk, current) instanceof RevTag tag) {
            current = tag.getObject().copy();
        }
        return current;
    }

    /**
     * Reads and checks one commit. Its size is asked first; a commit within {@link ExplicitSave#BLOB_LIMIT} is read
     * bounded, parsed, checked and its body released, a larger one is {@link Reason#MALFORMED}, and only its header is
     * read, as a stream, for its parents and its commit time. A larger object of another type, an annotated tag the
     * reference names, is {@link Reason#MALFORMED} as well, with no parents; only its type is read.
     * <p>
     * The stream threshold of the walk's reader keeps a larger commit stored as a loose object, or as a whole object of
     * a pack, from being loaded. It does not cover the delta-base case: a larger commit that a pack stores as a delta,
     * or that is the delta base of an object this method reads, is loaded whole, because {@code Pack.load(WindowCursor,
     * long)} inflates a delta base and applies a delta into one array whatever the threshold (source checked in the
     * class comment: {@code Pack.java} of JGit 8.0.0.202612020050-r; GDR-STORE-21, the limit accepted by the owner on
     * 2026-12-03).
     *
     * @param walk           a walk of {@link #walk(Repository)}, through whose reader the commit is read
     * @param id             the commit, or an annotated tag a reference names
     * @param allowedSigners the trusted keys
     * @return the check of the commit
     * @throws IOException if the commit is missing, is no commit, or its header names a parent that is no object id;
     *                     a {@code CorruptObjectException} for a commit JGit cannot parse, also a parent of a commit
     *                     of a restricted key whose tree line cannot be read
     */
    static CommitCheck check(RevWalk walk, ObjectId id, AllowedSigners allowedSigners) throws IOException {
        return check(walk, id, allowedSigners, false);
    }

    private static CommitCheck check(RevWalk walk, ObjectId id, AllowedSigners allowedSigners, boolean forHold)
            throws IOException {
        ObjectReader reader = walk.getObjectReader();
        if (reader.getObjectSize(id, Constants.OBJ_COMMIT) > ExplicitSave.BLOB_LIMIT) {
            // the delta-base case loads the object whole while it is opened; the one reader converts JGit's
            // LargeObjectException into the CorruptObjectException it means
            return RepositoryReader.read(id, COMMIT, () -> {
                ObjectLoader large = reader.open(id, ObjectReader.OBJ_ANY);
                if (large.getType() != Constants.OBJ_COMMIT) {
                    // an annotated tag or another object above the bound is not parsed, so nothing behind it is
                    // reached
                    return new CommitCheck(id, 0, List.of(), Reason.MALFORMED, List.of(), false);
                }
                try (InputStream in = new BufferedInputStream(large.openStream())) {
                    CommitHeader header = CommitHeader.read(id, in);
                    return new CommitCheck(id, header.time(), header.parents(), Reason.MALFORMED, List.of(), false);
                }
            });
        }
        // JGit 8.0.0 ObjectLoader.getBytes(int) raises LargeObjectException for a commit it cannot hold in memory, the
        // delta-base case; read through the one reader, which converts it
        byte[] raw = RepositoryReader.read(id, COMMIT,
                () -> reader.open(id, Constants.OBJ_COMMIT).getBytes(ExplicitSave.BLOB_LIMIT));
        // JGit 8.0.0 RevCommit.parse looks the commit up in the pool of the walk and keeps the raw buffer on it,
        // whatever setRetainBody says; the body is released once the commit is checked. A malformed commit is a
        // CorruptObjectException (RepositoryReader)
        RevCommit commit = RepositoryReader.parseRaw(walk, id, raw);
        try {
            List<ObjectId> parents = Arrays.stream(commit.getParents()).map(AnyObjectId::copy).toList();
            Verdict verdict = check(reader, raw, commit, allowedSigners, forHold);
            return new CommitCheck(id, commit.getCommitTime(), parents, verdict.reason(), verdict.outsideRawPaths(),
                    verdict.unrestricted());
        } finally {
            commit.disposeBody();
        }
    }

    /**
     * The commits the trailer {@value IdentityTrailers#SOURCE_COMMIT} of a commit names: the commits a version commit
     * was made from, which a version of a numbered entry does not reach by a parent. A value that names no commit of
     * the repository is added to the missing sources, once however many commits name it.
     */
    private static List<ObjectId> sourceCommits(RevWalk walk, ObjectId id, Set<UnverifiedCommit> missing)
            throws IOException {
        List<ObjectId> named = new ArrayList<>();
        for (String source : sources(walk, id)) {
            @Nullable ObjectId commit = sourceCommit(walk.getObjectReader(), source);
            if (commit == null) {
                missing.add(new UnverifiedCommit(FULL_ID.matcher(source).matches() ? source : id.name(),
                        Reason.SOURCE_MISSING));
            } else {
                named.add(commit);
            }
        }
        return named;
    }

    /**
     * The values of the trailer {@value IdentityTrailers#SOURCE_COMMIT} of a commit, each once. A commit above
     * {@link ExplicitSave#BLOB_LIMIT}, whose message is never read, and an annotated tag name none.
     */
    private static List<String> sources(RevWalk walk, ObjectId id) throws IOException {
        ObjectReader reader = walk.getObjectReader();
        ObjectLoader loader = reader.open(id);
        if (loader.getType() != Constants.OBJ_COMMIT || loader.getSize() > ExplicitSave.BLOB_LIMIT) {
            return List.of();
        }
        // the same bounded read as the check of the commit: JGit 8.0.0 RevWalk.parseBody and parseAny open an object
        // through getCachedBytes, which refuses one above core.streamFileThreshold however small the bound here is
        byte[] raw = RepositoryReader.read(id, COMMIT, () -> loader.getBytes(ExplicitSave.BLOB_LIMIT));
        RevCommit read = RepositoryReader.parseRaw(walk, id, raw);
        try {
            return RepositoryReader.read(read, COMMIT,
                    () -> read.getFooterLines(IdentityTrailers.SOURCE_COMMIT).stream().distinct().toList());
        } finally {
            read.disposeBody();
        }
    }

    /**
     * The commit a value of the trailer {@value IdentityTrailers#SOURCE_COMMIT} names; {@code null} for a value that
     * is no full object id, for an object the repository lacks and for one that is no commit.
     */
    private static @Nullable ObjectId sourceCommit(ObjectReader reader, String source) throws IOException {
        if (!FULL_ID.matcher(source).matches()) {
            return null;
        }
        ObjectId id = ObjectId.fromString(source);
        try {
            return RepositoryReader.read(id, COMMIT,
                    () -> reader.open(id, ObjectReader.OBJ_ANY).getType()) == Constants.OBJ_COMMIT ? id : null;
        } catch (MissingObjectException _) {
            return null;
        }
    }

    /**
     * The check of one commit for the store's hold of a branch and for its check before a push (GDR-STORE-26): that of
     * {@link #check(RevWalk, ObjectId, AllowedSigners)}, except for a commit above {@link ExplicitSave#BLOB_LIMIT},
     * whose signature is never verified. Whoever signed it, every path it changes counts as outside, so it is
     * {@link Reason#OUTSIDE_PATHS}; one that changes no file stays {@link Reason#MALFORMED}. Its body is not read. A
     * commit whose changed paths are to be compared and cannot be listed, because a tree is above the bound
     * ({@link BoundedTrees}) or cannot be read, is {@link Reason#OUTSIDE_PATHS} without a path.
     *
     * @param walk           a walk of {@link #walk(Repository)}
     * @param id             the commit
     * @param allowedSigners the trusted keys, at least one entry restricted
     * @return the check of the commit
     * @throws IOException if a commit cannot be read
     */
    static CommitCheck holdCheck(RevWalk walk, ObjectId id, AllowedSigners allowedSigners) throws IOException {
        CommitCheck check = check(walk, id, allowedSigners, true);
        ObjectReader reader = walk.getObjectReader();
        if (check.reason() != Reason.MALFORMED
                || reader.getObjectSize(id, Constants.OBJ_COMMIT) <= ExplicitSave.BLOB_LIMIT) {
            return check;
        }
        Optional<Set<ByteBuffer>> changed = BoundedTrees.readable(
                () -> changedRawPaths(reader, id, treeOf(reader, id), check.parents()));
        return changed.isPresent() && changed.get().isEmpty() ? check
                : new CommitCheck(id, check.time(), check.parents(), Reason.OUTSIDE_PATHS,
                List.copyOf(changed.orElse(Set.of())), false);
    }

    /**
     * A commit of any size reduced to the header lines JGit 8.0.0 {@code RevCommit.parseCanonical} reads: its tree, its
     * parents and its commit time, with an author and a committer of no name. The commit is read as a stream, its
     * header only.
     *
     * @param reader a reader that streams a commit above {@link ExplicitSave#BLOB_LIMIT}
     * @param id     the commit
     * @return the raw commit without its other headers and its message
     * @throws IOException if the commit cannot be read; a {@code CorruptObjectException} if it names no tree or a
     *                     parent that is no object id
     */
    static byte[] headerOnly(ObjectReader reader, AnyObjectId id) throws IOException {
        ObjectId tree = treeOf(reader, id);
        return RepositoryReader.read(id, COMMIT, () -> {
            try (InputStream in = new BufferedInputStream(reader.open(id, Constants.OBJ_COMMIT).openStream())) {
                CommitHeader header = CommitHeader.read(id.toObjectId(), in);
                var commit = new StringBuilder(TREE).append(tree.name()).append('\n');
                header.parents().forEach(parent -> commit.append(PARENT).append(parent.name()).append('\n'));
                String identity = " x <> " + header.time() + " +0000\n";
                commit.append("author").append(identity).append("committer").append(identity).append('\n');
                return commit.toString().getBytes(US_ASCII);
            }
        });
    }

    /**
     * The verdict on a commit within {@link ExplicitSave#BLOB_LIMIT}.
     *
     * @param reason       why its signature is not valid; {@code null} for a valid one
     * @param outsideRawPaths for {@link Reason#OUTSIDE_PATHS}, the changed paths outside the key's paths
     * @param unrestricted whether the signature is valid and its key counts for every path
     */
    private record Verdict(@Nullable Reason reason, List<ByteBuffer> outsideRawPaths, boolean unrestricted) {

        /** A valid signature of a key that counts for every path. */
        static final Verdict VALID = new Verdict(null, List.of(), true);

        /** A valid signature of a restricted key whose commit changes only paths inside its scope. */
        static final Verdict VALID_IN_SCOPE = new Verdict(null, List.of(), false);

        /** A valid signature of a restricted key whose changed paths cannot be listed: outside, naming no path. */
        static final Verdict PATHS_UNREAD = new Verdict(Reason.OUTSIDE_PATHS, List.of(), false);

        static Verdict of(Reason reason) {
            return new Verdict(reason, List.of(), false);
        }
    }

    /**
     * The verdict on a commit within {@link ExplicitSave#BLOB_LIMIT}.
     *
     * @param reader the reader of the walk, for the trees of a commit of a restricted key and of its parents
     * @param raw    the raw commit
     * @param commit the parsed commit
     * @param forHold whether the check is that of the hold ({@link #holdCheck})
     * @throws IOException if a tree of the commit or of a parent cannot be read for the path check
     */
    private static Verdict check(ObjectReader reader, byte[] raw, RevCommit commit, AllowedSigners allowedSigners,
            boolean forHold) throws IOException {
        if (gpgsigHeaders(raw) > 1) {
            // Git verifies the first gpgsig header and strips every one from the payload, so a second header would be
            // carried along unverified
            return Verdict.of(Reason.INVALID);
        }
        byte[] signature = commit.getRawGpgSignature();
        if (signature == null) {
            return Verdict.of(Reason.UNSIGNED);
        }
        String armored = new String(signature, US_ASCII).strip();
        if (!armored.startsWith(SshSignatures.BEGIN)) {
            return Verdict.of(Reason.NOT_SSH);
        }
        if (!(SshSignatures.decode(armored) instanceof SshSignatures.DecodedSignature decoded)) {
            return Verdict.of(Reason.MALFORMED);
        }
        if (!SshSignatures.verify(decoded, SshSignatures.NAMESPACE_GIT, unsignedPayload(raw))) {
            return Verdict.of(Reason.INVALID);
        }
        if (!allowedSigners.lists(decoded.publicKeyBlob())) {
            // whatever the committer line says: the time matters for a listed key only
            return Verdict.of(Reason.UNKNOWN_KEY);
        }
        Optional<Instant> time = committerTime(commit);
        if (time.isEmpty()) {
            return Verdict.of(Reason.OUTSIDE_VALIDITY);
        }
        AllowedSigners.CommitKey key = allowedSigners.checkCommit(decoded.publicKeyBlob(), time.get());
        AllowedSigners.@Nullable PathScope scope = key.scope();
        return switch (key.match()) {
            case VALID -> scope == null ? Verdict.VALID : scoped(reader, commit, scope, forHold);
            case UNKNOWN_KEY -> Verdict.of(Reason.UNKNOWN_KEY);
            case OUTSIDE_VALIDITY -> Verdict.of(Reason.OUTSIDE_VALIDITY);
        };
    }

    /**
     * The committer time of a commit; empty for a commit without a committer line, with one that is no identity or with
     * a time beyond {@link Instant}, which {@link RepositoryReader#committer} answers as corrupt.
     */
    private static Optional<Instant> committerTime(RevCommit commit) {
        try {
            return Optional.of(RepositoryReader.committer(commit).getWhenAsInstant());
        } catch (CorruptObjectException _) {
            return Optional.empty();
        }
    }

    /**
     * The verdict on a commit signed with a valid key restricted to a scope of paths. A commit whose changes pass the
     * bound of a tree is outside: nothing shows that every path lies inside. For the hold, so is one whose trees cannot
     * be read, since a failure would stop every other branch.
     */
    private static Verdict scoped(ObjectReader reader, RevCommit commit, AllowedSigners.PathScope scope,
            boolean forHold) throws IOException {
        Optional<Set<ByteBuffer>> changed = forHold
                ? BoundedTrees.readable(() -> changedRawPaths(reader, commit))
                : BoundedTrees.withinBound(() -> changedRawPaths(reader, commit));
        if (changed.isEmpty()) {
            return Verdict.PATHS_UNREAD;
        }
        List<ByteBuffer> outside = changed.get().stream().filter(path -> !scope.contains(path.array())).toList();
        return outside.isEmpty() ? Verdict.VALID_IN_SCOPE : new Verdict(Reason.OUTSIDE_PATHS, outside, false);
    }

    /**
     * The changed paths of a commit (GDR-STORE-26): every path that differs from any parent, compared tree to tree
     * without rename detection, so a rename changes both names; every file of a root commit. Each is the bytes its
     * trees hold ({@code TreeWalk.getRawPath}), wrapping an array of its own: the identity of a path, which its decoded
     * form loses for a name that is not UTF-8.
     *
     * @throws IOException if a tree cannot be read, or a parent's tree line cannot be read
     *                     ({@code CorruptObjectException}, also for a tree that ends inside an entry)
     */
    static Set<ByteBuffer> changedRawPaths(ObjectReader reader, RevCommit commit) throws IOException {
        return changedRawPaths(reader, commit, commit.getTree(), Arrays.asList(commit.getParents()));
    }

    /** The changed paths of a commit given by its id, its tree and its parents, as for a parsed commit. */
    private static Set<ByteBuffer> changedRawPaths(ObjectReader reader, AnyObjectId commit, AnyObjectId commitTree,
            List<? extends AnyObjectId> parents) throws IOException {
        // JGit 8.0.0 CanonicalTreeParser.parseEntry reads a tree that ends inside an entry past its end; the one reader
        // converts that into the CorruptObjectException it is
        return RepositoryReader.read(commit, "tree", () -> {
            Set<ByteBuffer> changed = new HashSet<>();
            if (parents.isEmpty()) {
                try (TreeWalk tree = RepositoryReader.treeWalk(reader)) {
                    tree.addTree(commitTree);
                    tree.setRecursive(true);
                    while (tree.next()) {
                        changed.add(ByteBuffer.wrap(tree.getRawPath()));
                    }
                }
                return changed;
            }
            for (AnyObjectId parent : parents) {
                try (TreeWalk tree = RepositoryReader.treeWalk(reader)) {
                    tree.addTree(treeOf(reader, parent));
                    tree.addTree(commitTree);
                    tree.setRecursive(true);
                    tree.setFilter(TreeFilter.ANY_DIFF);
                    while (tree.next()) {
                        changed.add(ByteBuffer.wrap(tree.getRawPath()));
                    }
                }
            }
            return changed;
        });
    }

    /**
     * The tree of a commit, read from the first line of its header as a stream, so a parent of any size is read
     * bounded and its body never enters the pool of the walk.
     *
     * @throws CorruptObjectException if the first line names no tree
     */
    private static ObjectId treeOf(ObjectReader reader, AnyObjectId commit) throws IOException {
        String id = RepositoryReader.read(commit, COMMIT, () -> {
            try (InputStream in = reader.open(commit, Constants.OBJ_COMMIT).openStream()) {
                String line = new String(in.readNBytes(TREE.length() + Constants.OBJECT_ID_STRING_LENGTH), US_ASCII);
                return line.startsWith(TREE) ? line.substring(TREE.length()) : "";
            }
        });
        if (!GitIdentity.isFullCommitId(id)) {
            throw new CorruptObjectException(commit, "tree");
        }
        return ObjectId.fromString(id);
    }

    /**
     * The raw commit without its {@code gpgsig} header and the continuation lines of that header: the bytes the
     * signature covers.
     *
     * @param raw the raw commit
     * @return the signed payload
     */
    static byte[] unsignedPayload(byte[] raw) {
        var out = new ByteArrayOutputStream(raw.length);
        int position = 0;
        boolean inSignature = false;
        while (position < raw.length) {
            int end = position;
            while (end < raw.length && raw[end] != '\n') {
                end++;
            }
            int next = Math.min(end + 1, raw.length);
            if (end == position) {
                out.write(raw, position, raw.length - position);
                break;
            }
            boolean continuation = raw[position] == ' ';
            if (!continuation) {
                inSignature = startsWith(raw, position, GPGSIG);
            }
            if (!inSignature) {
                out.write(raw, position, next - position);
            }
            position = next;
        }
        return out.toByteArray();
    }

    /**
     * The number of {@code gpgsig} headers of a raw commit: the header lines before the first empty line that start
     * with {@code gpgsig }, continuation lines not counted.
     *
     * @param raw the raw commit
     * @return the number of {@code gpgsig} headers
     */
    static int gpgsigHeaders(byte[] raw) {
        int count = 0;
        int position = 0;
        while (position < raw.length && raw[position] != '\n') {
            if (startsWith(raw, position, GPGSIG)) {
                count++;
            }
            while (position < raw.length && raw[position] != '\n') {
                position++;
            }
            position++;
        }
        return count;
    }

    private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
        return data.length - offset >= prefix.length
                && Arrays.equals(data, offset, offset + prefix.length, prefix, 0, prefix.length);
    }

    /**
     * The parents and the commit time of a commit, read from its header as a stream up to the first empty line. Of
     * every header line only its first and its last {@value #KEPT} bytes are kept, so a header line of any length, for
     * example a {@code gpgsig} header, allocates nothing: a {@code parent} line names its id in its first bytes, a
     * {@code committer} line its time in its last.
     */
    private static final class CommitHeader {

        private static final int KEPT = 64;
        private static final String COMMITTER = "committer ";

        private final ObjectId id;
        private final List<ObjectId> parents = new ArrayList<>();
        private final byte[] head = new byte[KEPT];
        private final byte[] tail = new byte[KEPT];
        private long length;
        private long time;

        private CommitHeader(ObjectId id) {
            this.id = id;
        }

        /**
         * Reads the header of a commit.
         *
         * @param id the commit, for the exception
         * @param in the raw commit
         * @return the parents and the commit time; the time 0 when the committer line carries none
         * @throws IOException if the stream fails or a {@code parent} line names no object id
         */
        static CommitHeader read(ObjectId id, InputStream in) throws IOException {
            var header = new CommitHeader(id);
            int next = in.read();
            while (next != -1 && header.accept(next)) {
                next = in.read();
            }
            return header;
        }

        List<ObjectId> parents() {
            return List.copyOf(parents);
        }

        long time() {
            return time;
        }

        /** Takes one byte of the header; {@code false} at the empty line that ends it. */
        private boolean accept(int value) throws CorruptObjectException {
            if (value != '\n') {
                if (length < KEPT) {
                    head[(int) length] = (byte) value;
                }
                tail[(int) (length % KEPT)] = (byte) value;
                length++;
                return true;
            }
            if (length == 0) {
                return false;
            }
            String start = new String(head, 0, (int) Math.min(length, KEPT), US_ASCII);
            if (start.startsWith(PARENT)) {
                String parent = start.substring(PARENT.length(),
                        Math.min(start.length(), PARENT.length() + Constants.OBJECT_ID_STRING_LENGTH));
                if (!GitIdentity.isFullCommitId(parent)) {
                    throw new CorruptObjectException(id, "parent");
                }
                parents.add(ObjectId.fromString(parent));
            } else if (start.startsWith(COMMITTER)) {
                time = committerTime();
            }
            length = 0;
            return true;
        }

        /** The commit time of the committer line just read: the second-to-last token of its last bytes. */
        private long committerTime() {
            int kept = (int) Math.min(length, KEPT);
            var end = new StringBuilder(kept);
            for (long index = length - kept; index < length; index++) {
                end.append((char) (tail[(int) (index % KEPT)] & 0xff));
            }
            String[] tokens = end.toString().strip().split(" ");
            try {
                return tokens.length < 2 ? 0 : Long.parseLong(tokens[tokens.length - 2]);
            } catch (NumberFormatException _) {
                return 0;
            }
        }
    }
}
