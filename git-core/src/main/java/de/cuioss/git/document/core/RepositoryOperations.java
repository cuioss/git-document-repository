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
package de.cuioss.git.document.core;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.SortedMap;


import lombok.Builder;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.URIish;
import org.jspecify.annotations.Nullable;

/**
 * The operations on a repository: one method per operation, typed inputs, and results carrying the closed
 * {@link GitOutcome} (GDR-GEN-3).
 * <p>
 * Every repository an implementation opens or creates is built on {@link RefusingFS}, so no operation starts a
 * process through the repository's {@code FS} (GDR-CORE-1). The one process start outside it, the JVM-wide
 * {@code SystemReader} locating the system configuration, is closed by installing
 * {@link RefusingFS#systemReader(org.eclipse.jgit.util.SystemReader)}, the recommended setup of an embedding
 * application. Transport operations contact only remotes the {@link RemotePolicy} admits (GDR-CORE-2).
 * Credentials are passed per call as a JGit {@link CredentialsProvider} and are never stored, logged or put into a
 * result detail (GDR-CORE-7, GDR-NFR-3).
 * <p>
 * An implementation reports every expected failure as a {@link GitResult} with its {@link GitOutcome}: an I/O or
 * transport failure, a refusal of the policy, an invalid input or configuration value, each caught by its specific
 * type. Any other exception, an unexpected unchecked one of JGit or a programming error, is not turned into an outcome:
 * it propagates unchanged to the caller of the operation, and {@code git-core} catches none on the caller's behalf.
 * {@link JGitRepositoryOperations} behaves this way, checked against JGit 8.0.0.
 *
 * @since 0.1
 */
public interface RepositoryOperations {

    /**
     * Opens a repository: the one whose working tree contains {@code root}, or the bare repository whose git
     * directory is {@code root}. This operation alone searches the parent directories of {@code root}: {@link #log},
     * {@link #fetch}, {@link #advertised} and {@link #push} take the root itself, and a path below it is
     * {@link GitOutcome#NOT_A_REPOSITORY} there.
     *
     * @param root a directory in a working tree, or the git directory of a bare repository
     * @return {@link GitOutcome#OK} with the repository facts, {@link GitOutcome#NOT_A_REPOSITORY} or
     *         {@link GitOutcome#FAILED}
     */
    GitResult<RepositoryInfo> open(Path root);

    /**
     * Initialises an empty repository with a working tree, or opens the one at {@code root}. The repository lies at
     * {@code root} with its git directory {@code .git} below it: no Git variable of the environment that names a
     * directory ({@code GIT_DIR}, {@code GIT_COMMON_DIR}, {@code GIT_OBJECT_DIRECTORY} and the others of JGit 8.0.0
     * {@code BaseRepositoryBuilder.readEnvironment}) is read, here, for a clone or for a cache repository.
     *
     * @param root          the working-tree root to create
     * @param initialBranch the name of the initial branch, e.g. {@code main}
     * @return {@link GitOutcome#OK} with the repository facts, {@link GitOutcome#REFUSED_BY_POLICY} or
     *         {@link GitOutcome#FAILED}, also for a repository at {@code root} whose configuration JGit cannot use
     */
    GitResult<RepositoryInfo> init(Path root, String initialBranch);

    /**
     * Creates a bare clone of a remote if none exists at the git directory (GDR-CORE-3). An existing bare repository
     * there is opened and returned without contacting the remote. Otherwise a bare repository is initialised, its
     * remote {@code origin} is configured with the mirroring fetch reference specifications
     * {@code +refs/heads/*:refs/heads/*}, {@code +refs/tags/*:refs/tags/*} and {@code +refs/notes/*:refs/notes/*} and
     * the caller's push reference specifications, and it is fetched. A clone that could not be completed is removed.
     * <p>
     * An existing directory that is not empty is used only when it belongs to the account of the process and neither
     * its group nor others may write to it: the configuration of a repository decides where its transports connect.
     * Another one is {@link GitOutcome#REFUSED_BY_POLICY} before its configuration is read, with a detail naming the
     * path and the rule, unless the implementation was told to allow it. The fetch of a new clone ends at a deadline
     * for the whole transfer, beside the timeout per read: a clone that is not complete by then is
     * {@link GitOutcome#UNREACHABLE}, its detail naming the deadline and the remote, and leaves no partial clone: a
     * directory the caller prepared empty stays as it was.
     * <p>
     * The origin is stored without user information, query data and fragment: scheme, host, port and path of the URL
     * only, so no secret the caller passed in the URL reaches the clone's configuration. A URL that cannot be stored
     * that way is refused with the detail {@code not a URL}, among them the two shapes JGit reads as a local path
     * although they start like an authority, with any user information in the path: an upper-case scheme followed by
     * {@code //} ({@code HTTPS://user:secret@host/repo.git}) and a value starting with {@code //} (the POSIX or UNC form
     * {@code //server/share/repo.git}). Both are refused under a local-only {@link RemotePolicy} as well, which admits
     * local paths; the {@code //} form is not accepted as a local path.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the repository facts, {@link GitOutcome#NOT_A_REPOSITORY} if the directory
     *         holds anything but a bare repository, {@link GitOutcome#REFUSED_BY_POLICY} if the URL is no URL that can
     *         be stored without its user information, the existing directory belongs to another account or others may
     *         write to it, the policy does not admit the URL, the URL of the transport
     *         carries user information after the rewrites of the configuration (nothing was sent) or a
     *         capability was refused, {@link GitOutcome#UNREACHABLE},
     *         {@link GitOutcome#CREDENTIALS_INVALID} or {@link GitOutcome#FAILED}, also for a repository at the git
     *         directory whose configuration JGit cannot use
     */
    GitResult<RepositoryInfo> cloneIfMissing(CloneInput input);

    /**
     * The history of a revision, newest first. The revision is classified by {@link GitIdentity}: an ambiguous name is
     * refused with its candidates in the detail, and only a supported identity is resolved, exactly one reference or
     * a full commit id; an abbreviated commit id and a revision expression are never resolved (GDR-CORE-11).
     * <p>
     * No commit past {@code maxCount} is listed or read beyond the parents of the listed ones, which the walk reads to
     * order the history: a commit missing further back does not matter, and a missing parent of a listed commit ends
     * {@link GitOutcome#FAILED}.
     * <p>
     * Every commit the walk reads is read through {@link RepositoryReader}, so a commit JGit 8.0.0 parses unchecked, the
     * start commit or a parent the walk reaches (one that ends within its header lines, or whose tree or parent line
     * names an object the walk holds as another type), ends {@link GitOutcome#FAILED} with the detail
     * {@code CorruptObjectException}. The author and the committer of every commit the log lists are read through
     * {@link RepositoryReader#author} and {@link RepositoryReader#committer}, so a listed commit, the start commit or a
     * parent below it, without an author or committer line, with one that is no identity, or with a time outside the
     * range of {@link java.time.Instant} ends the log {@link GitOutcome#FAILED} with the detail
     * {@code CorruptObjectException} as well. The identities of a parent the walk reads only to order the history are
     * not read.
     *
     * @param root     a working-tree root or the git directory of a bare repository; no parent directory is searched
     * @param revision the start revision: {@code HEAD}, a reference by its short or full name, or a full commit id
     * @param maxCount the maximum number of commits; a value below 1 is taken as 1
     * @return {@link GitOutcome#OK} with the commits, {@link GitOutcome#NOT_FOUND} for an unknown, abbreviated or
     *         unsupported revision and for a full commit id absent from the repository, {@link GitOutcome#AMBIGUOUS},
     *         {@link GitOutcome#IDENTITY_MISMATCH},
     *         {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}
     */
    GitResult<List<GitCommitInfo>> log(Path root, String revision, int maxCount);

    /**
     * Fetches from a configured remote. Every reference update of the fetch is checked: the result is
     * {@link GitOutcome#OK} only when every one was written, and the first one that was not ends the fetch, its detail
     * naming the local reference and the update's result.
     * <p>
     * An explicit destination, one of a reference specification without a wildcard, must be a valid reference name
     * below {@code refs/}. A fetch with another one, {@code HEAD}, {@code FETCH_HEAD} and a name that climbs out of
     * {@code refs/} included, is {@link GitOutcome#REFUSED_BY_POLICY} before the remote is contacted and writes
     * nothing; the detail is {@code refSpecs: not a fetch to a valid reference below refs/}, with the prefix
     * {@code configured} when the destination is one of the remote's configured specifications. Those are checked
     * when the fetch uses them: all of them for an input without specifications, otherwise the ones whose source is a
     * requested source.
     * <p>
     * Only the credentials of the call authenticate the transport. A remote whose URL carries user information,
     * written in the configuration or added by a rewrite ({@code url.<base>.insteadOf}), is
     * {@link GitOutcome#REFUSED_BY_POLICY} before it connects, as for {@link #push(PushInput)} and the fetch of
     * {@link #cloneIfMissing(CloneInput)}; the detail names the URL without it. Every HTTPS connection verifies the
     * certificate of its server: {@code http.sslVerify} is ignored, and the credentials provider is never asked to
     * trust a certificate.
     * <p>
     * The fetch ends at a deadline for the whole transfer, beside the timeout per read: one that is not complete by
     * then is {@link GitOutcome#UNREACHABLE}, its detail naming the deadline and the remote, as for
     * {@link #push(PushInput)}, the fetch of {@link #cloneIfMissing(CloneInput)} and
     * {@link #fetchCommit(GitFetchCommitInput)}. Such a fetch may have written some of its references, as one that
     * ends at a reference update that was not written may have, and returns none of them; no reference is
     * written for objects whose transfer the deadline ended.
     * <p>
     * A remote reached over HTTP must speak the smart protocol: a server that answers the first request otherwise,
     * as one that only serves the files of a repository, is {@link GitOutcome#REFUSED_BY_POLICY} before an object is
     * asked for, its detail naming the URL, as for the fetch of {@link #cloneIfMissing(CloneInput)} and
     * {@link #fetchCommit(GitFetchCommitInput)}. Nothing is written.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the updated references, {@link GitOutcome#REJECTED} for a reference update
     *         that was rejected, {@link GitOutcome#FAILED} for one that failed (a lock or I/O failure included),
     *         {@link GitOutcome#REFUSED_BY_POLICY} (nothing was sent to the refused host),
     *         {@link GitOutcome#NOT_FOUND} for an unknown
     *         remote, {@link GitOutcome#UNREACHABLE}, also for an answer that cannot be used,
     *         {@link GitOutcome#CREDENTIALS_INVALID}, {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}
     *         for any other failure
     */
    GitResult<List<RefUpdate>> fetch(FetchInput input);

    /**
     * Lists the references a configured remote advertises that a fetch of the input would ask for: those the source
     * of one of its reference specifications matches. Nothing is fetched and nothing is written. A caller whose fetch
     * of several references failed learns their names from it and fetches them one by one, so the reference whose
     * fetch fails is named.
     * <p>
     * The remote is reached as {@link #fetch(FetchInput)} reaches it: under the remote policy, with the credentials
     * of the call only, verifying the certificate of an HTTPS server and over the smart protocol only. The deadline
     * of a transfer ends an advertisement over HTTP; over another transport, as to a local path, JGit 8.0.0
     * {@code LsRemoteCommand} takes no progress monitor, and the timeout per read alone bounds the call. An input
     * without a reference specification stands for those the remote is configured with, as for a fetch, and a
     * reference a negative specification matches is left out, as a fetch leaves it out. A name that is no valid
     * reference name is left out; {@code prune} of the input has no meaning here.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the object id of every such reference by its full name, sorted by name;
     *         otherwise the outcomes of {@link #fetch(FetchInput)} for a remote that is refused, unknown, unreachable
     *         or refuses the credentials, and {@link GitOutcome#FAILED} for any other failure
     */
    GitResult<SortedMap<String, String>> advertised(FetchInput input);

    /**
     * Pushes one reference to a configured remote, optionally bound to the expected remote head (lease). The local
     * reference is classified by {@link GitIdentity} as in {@link #log(Path, String, int)}: only exactly one reference
     * or a full commit id of the repository is pushed (GDR-CORE-11).
     * <p>
     * The push has exactly one destination: a remote with more than one push URL is refused before any contact, so
     * the outcome always describes the one remote reference there is. A lease holds only when the remote reference is
     * at the expected head, also when the remote reference is already at the pushed commit. The reference update's
     * old id is {@code null} only for a reference the push created; for one that was already up to date it is the id
     * the remote reference already had.
     * <p>
     * A leased push that loses a race on the remote reference is {@link GitOutcome#LEASE_REFUSED} whether the
     * advertisement already showed another head or the remote could not lock the reference for the update because it
     * moved, was created or deleted, or another writer held it, after the advertisement; a caller may fetch and try
     * again. The remote's message is recognised whole, as one of the set
     * {@code JGitRepositoryOperations.LOST_RACE_MESSAGES}: {@code failed to lock}, {@code invalid old id sent},
     * {@code already exists} and {@code no such ref} (a JGit 8.0.0 remote),
     * {@code incorrect old value provided}, {@code failed to update refs}, {@code reference already exists} and
     * {@code reference does not exist} (native Git 2.56.1) and {@code failed to update ref} (native Git 2.49.0). Every
     * other refusal of the remote, for example a protected branch, a refusing hook or a push that is no fast-forward,
     * is {@link GitOutcome#REJECTED} and does not go away on a retry; a plain push without a lease is
     * {@link GitOutcome#REJECTED} for a lost race as well.
     * <p>
     * The text is all there is to classify by, so three limits are accepted (owner's decision of 2026-12-09): a lost
     * race the remote words otherwise than the set is {@link GitOutcome#REJECTED}; a stale lock on the remote cannot be
     * told from a live one and is {@link GitOutcome#LEASE_REFUSED}; and a permanent failure the remote words
     * {@code failed to update ref}, such as a reference name that conflicts with an existing one or a permission error,
     * is {@link GitOutcome#LEASE_REFUSED} as well, because native Git answers a failed reference update with that text
     * whatever its cause. A caller that retries on {@link GitOutcome#LEASE_REFUSED} bounds its attempts.
     * <p>
     * A refusal by the policy, of a URL with user information, of a remote reference that is no valid reference name
     * below {@code refs/} or by more than one push destination happens before any contact with the refused host, so
     * nothing is sent to it. A refused redirect was sent by the admitted host. JGit 8.0.0
     * {@code Transport.findRemoteRefUpdatesFor} completes a remote reference outside {@code refs/} to a branch and then
     * finds no lease for it, so such a push would run without its lease. A refused pre-push hook is different: JGit
     * 8.0.0 {@code PushProcess} runs the hook after it read the remote's reference advertisement, so the remote was
     * contacted, but before any reference update or object is sent.
     * <p>
     * The push ends at a deadline for the whole transfer, as {@link #fetch(FetchInput)} does. A push that is
     * {@link GitOutcome#UNREACHABLE}, by the deadline or otherwise, may have reached the remote: the outcome says that
     * its answer did not arrive, not that nothing was written.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the reference update, {@link GitOutcome#REJECTED} for a permanent refusal,
     *         {@link GitOutcome#LEASE_REFUSED} for a leased push that lost a race on the remote reference,
     *         {@link GitOutcome#REFUSED_BY_POLICY} (a URL outside the policy or with user information, a remote
     *         reference that is no valid reference name below {@code refs/} or more
     *         than one push destination, nothing was sent to the refused host; or a refused pre-push hook, after the
     *         advertisement was read and before any update was sent), {@link GitOutcome#AMBIGUOUS} for
     *         an ambiguous local reference, {@link GitOutcome#NOT_FOUND}
     *         for an unknown remote or an unknown, abbreviated or unsupported local reference,
     *         {@link GitOutcome#UNREACHABLE}, {@link GitOutcome#CREDENTIALS_INVALID},
     *         {@link GitOutcome#NOT_A_REPOSITORY} or {@link GitOutcome#FAILED}
     */
    GitResult<RefUpdate> push(PushInput input);

    /**
     * Creates the bare cache repository at the path, or opens the one there (GDR-CORE-8). A cache repository holds the
     * pinned commits of a source outside every working tree. An existing directory is used only when it belongs to the
     * account of the process and neither its group nor others may write to it, as for
     * {@link #cloneIfMissing(CloneInput)}.
     *
     * @param cache the git directory of the cache repository
     * @return {@link GitOutcome#OK} with the canonical git directory, {@link GitOutcome#NOT_A_REPOSITORY} if the path
     *         holds anything but a bare repository, {@link GitOutcome#REFUSED_BY_POLICY} if the directory belongs to
     *         another account or others may write to it, or {@link GitOutcome#FAILED}, also for a repository there whose
     *         configuration JGit cannot use
     */
    GitResult<Path> initCache(Path cache);

    /**
     * Fetches one commit, by its full id, from a URL into a cache repository and pins it under
     * {@code refs/pinned/<id>}, within a transport timeout per read and a deadline for the whole transfer
     * (GDR-CORE-8). A fetch the deadline ends is {@link GitOutcome#UNREACHABLE} and writes no pin. The cache is used
     * only when its directory belongs to the account of the process and neither its group nor others may write to it,
     * as for {@link #cloneIfMissing(CloneInput)}. The pin is the sign of a complete
     * fetch: a commit with its pin is not fetched again, and no remote is contacted for it; a commit without it is
     * fetched, also when the cache holds its object, so a call that is {@link GitOutcome#OK} holds a commit
     * {@link #readFile(ReadFileInput)} can read, in a cache only this operation writes. The fetch is not shallow: the remote sends the history of the commit
     * along, and neither the number nor the size of the fetched objects is bounded. Only the fetched commit is pinned.
     * {@link GitOutcome#OK} for a pinned commit therefore does not show that this URL serves the commit or that these
     * credentials may read it. Callers with different rights must not share a cache.
     * <p>
     * The fetch is anonymous unless the input carries credentials (GDR-CORE-21): user information in the URL is
     * removed before the transport sees it, and the process-wide credentials provider of JGit is never used. The
     * credentials of the input are those of this one call. They are sent over {@code https} only: with credentials, a
     * URL of any other scheme, a local path included, is refused before the policy is asked and before anything is
     * opened. They go to the host of the URL only. The policy of the input admits one origin, and the transport opens
     * every connection through it. A redirect to another host or port is refused before a request is sent there. So
     * neither the credentials nor the question for them reaches it.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the commit id, {@link GitOutcome#REFUSED_BY_POLICY} if the directory of the
     *         cache belongs to another account or others may write to it, the policy does not admit the URL, the input carries credentials for a URL that is not {@code https}, the URL of the
     *         transport carries user information after the rewrites of the configuration, or the transport would
     *         start a process (nothing was sent), or if the remote redirects to a host outside the policy (nothing was
     *         sent to that host), {@link GitOutcome#NOT_FOUND} if
     *         the commit is no full commit id, {@link GitOutcome#UNSERVED} if the remote does not serve the commit,
     *         {@link GitOutcome#UNREACHABLE} if the remote did not answer, its answer cannot be used (no repository, an
     *         incomplete answer or an object JGit's object check refuses) or the fetch was not complete within the
     *         deadline, {@link GitOutcome#CREDENTIALS_INVALID} if
     *         the remote refuses the credentials or asks for some and the input carries none,
     *         {@link GitOutcome#NOT_A_REPOSITORY} if the cache is no repository, or {@link GitOutcome#FAILED}
     */
    GitResult<String> fetchCommit(GitFetchCommitInput input);

    /**
     * Reads the raw blob of a path at a commit of a repository, as it is stored: no filter runs, so a file kept
     * in Git LFS is read as its pointer (GDR-CORE-8).
     * <p>
     * The repository is named by its git directory and may be any: a bare one, such as a cache repository, or the
     * {@code .git} directory of a working tree (GDR-CORE-22). The read opens the object database only: it reads no
     * working tree and no index, and runs no filter, hook or other process. The root of a working tree is no git
     * directory and is {@link GitOutcome#NOT_A_REPOSITORY}.
     * <p>
     * A blob is read only up to a size of 16 MiB ({@link JGitRepositoryOperations#READ_FILE_LIMIT_BYTES}), a blob of
     * exactly that size included. The size is checked before the content is read, so a larger blob is never loaded into
     * memory and ends {@link GitOutcome#REFUSED_BY_POLICY}.
     *
     * @param input the input
     * @return {@link GitOutcome#OK} with the bytes, {@link GitOutcome#REFUSED_BY_POLICY} if the blob is larger than
     *         16 MiB, {@link GitOutcome#NOT_FOUND} if the commit is no full commit id, is not in the repository, or
     *         the path is no repository path ({@link RepositoryReader#isRepositoryPath(String)}, checked before the
     *         repository is opened), {@link GitOutcome#PATH_NOT_FOUND} if the commit holds no regular or
     *         executable file at the path: nothing, a directory, a symbolic link or a gitlink,
     *         {@link GitOutcome#NOT_A_REPOSITORY} if the directory is no git directory, or
     *         {@link GitOutcome#FAILED}: with the detail {@code CorruptObjectException} for a commit or tree JGit cannot
     *         parse ({@link RepositoryReader}), and with the class of the failure as detail for a repository whose
     *         configuration JGit cannot use and for any other failure
     */
    GitResult<byte[]> readFile(ReadFileInput input);

    /**
     * Input of {@link #fetchCommit(GitFetchCommitInput)}.
     *
     * @param cache       the git directory of the cache repository
     * @param url         the URL of the repository the commit is fetched from
     * @param commit      the full id of the commit
     * @param policy      the remotes the fetch may contact
     * @param credentials the credentials of this call, sent over {@code https} and to the host of the URL only;
     *                    {@code null} for an anonymous fetch
     * @since 0.1
     */
    @Builder
    record GitFetchCommitInput(Path cache, String url, String commit, RemotePolicy policy,
    @Nullable CredentialsProvider credentials) {

        /**
         * Requires every value but the credentials.
         *
         * @param cache       the git directory of the cache repository
         * @param url         the URL
         * @param commit      the commit id
         * @param policy      the remote policy
         * @param credentials the credentials; {@code null} when none
         * @throws NullPointerException if a value other than the credentials is {@code null}
         */
        public GitFetchCommitInput {
            Objects.requireNonNull(cache, "cache");
            Objects.requireNonNull(url, "url");
            Objects.requireNonNull(commit, "commit");
            Objects.requireNonNull(policy, "policy");
        }

        /**
         * Renders the cache, the commit and the URL, the URL through its display without user information, query and
         * fragment (GDR-NFR-3); a URL that cannot be parsed is not rendered at all, and neither is one that JGit 8.0.0
         * parses as a local path although it carries an authority, such as one with an upper-case scheme. The
         * credentials are not rendered, neither their content nor whether the input carries any.
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            String shownUrl;
            try {
                shownUrl = JGitRepositoryOperations.display(new URIish(url));
            } catch (URISyntaxException | IllegalArgumentException _) {
                // a port beyond int range is a NumberFormatException of JGit 8.0.0 URIish
                shownUrl = JGitRepositoryOperations.NOT_A_URL;
            }
            return "GitFetchCommitInput[cache=" + cache + ", commit=" + commit + ", url=" + shownUrl + "]";
        }

        /**
         * The builder of the input; Lombok generates its methods.
         */
        public static class GitFetchCommitInputBuilder {

            /**
             * Renders the name of the builder and none of its values, so neither credentials nor the user
             * information of a URL (GDR-NFR-3).
             *
             * @return the rendering
             */
            @Override
            public String toString() {
                return "GitFetchCommitInput.GitFetchCommitInputBuilder";
            }
        }
    }

    /**
     * Input of {@link #readFile(ReadFileInput)}.
     *
     * @param cache  the git directory of the repository, bare or not: a cache repository, or the {@code .git}
     *               directory of a working tree
     * @param commit the full id of the commit
     * @param path   the repository-relative path of the file
     * @since 0.1
     */
    record ReadFileInput(Path cache, String commit, String path) {

        /**
         * Requires every value.
         *
         * @param cache  the git directory of the cache repository
         * @param commit the commit id
         * @param path   the path
         * @throws NullPointerException if a value is {@code null}
         */
        public ReadFileInput {
            Objects.requireNonNull(cache, "cache");
            Objects.requireNonNull(commit, "commit");
            Objects.requireNonNull(path, "path");
        }
    }

    /**
     * Facts of an opened repository.
     *
     * @param worktreeRoot the canonical working-tree root; {@code null} for a bare repository
     * @param gitDir       the canonical git directory
     * @param commonDir    the canonical common git directory
     * @param head         the {@code HEAD} commit id; {@code null} for an unborn branch
     * @param branch       the branch {@code HEAD} points to; {@code null} when detached
     * @param linked       whether this is a linked working tree
     * @since 0.1
     */
    @Builder
    record RepositoryInfo(@Nullable Path worktreeRoot, Path gitDir, Path commonDir, @Nullable String head,
    @Nullable String branch, boolean linked) {

        /**
         * Requires the git directories.
         *
         * @param worktreeRoot the working-tree root
         * @param gitDir       the git directory
         * @param commonDir    the common git directory
         * @param head         the head commit id
         * @param branch       the branch
         * @param linked       whether this is a linked working tree
         * @throws NullPointerException if {@code gitDir} or {@code commonDir} is {@code null}
         */
        public RepositoryInfo {
            Objects.requireNonNull(gitDir, "gitDir");
            Objects.requireNonNull(commonDir, "commonDir");
        }
    }

    /**
     * A person of a commit.
     *
     * @param name  the name
     * @param email the e-mail address
     * @since 0.1
     */
    record Identity(String name, String email) {

        /**
         * Requires every value.
         *
         * @param name  the name
         * @param email the e-mail address
         * @throws NullPointerException if a value is {@code null}
         */
        public Identity {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(email, "email");
        }
    }

    /**
     * A commit.
     *
     * @param id          the full commit id
     * @param parents     the full ids of the parents
     * @param author      the author
     * @param authoredAt  the author time
     * @param committer   the committer
     * @param committedAt the commit time
     * @param message     the full message
     * @since 0.1
     */
    @Builder
    record GitCommitInfo(String id, List<String> parents, Identity author, Instant authoredAt, Identity committer,
    Instant committedAt, String message) {

        /**
         * Requires every value and copies the parents.
         *
         * @param id          the commit id
         * @param parents     the parent ids
         * @param author      the author
         * @param authoredAt  the author time
         * @param committer   the committer
         * @param committedAt the commit time
         * @param message     the message
         * @throws NullPointerException if a value is {@code null}
         */
        public GitCommitInfo {
            Objects.requireNonNull(id, "id");
            parents = List.copyOf(Objects.requireNonNull(parents, "parents"));
            Objects.requireNonNull(author, "author");
            Objects.requireNonNull(authoredAt, "authoredAt");
            Objects.requireNonNull(committer, "committer");
            Objects.requireNonNull(committedAt, "committedAt");
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * A reference changed by a transport operation.
     *
     * @param ref    the local tracking or remote reference
     * @param oldId  the previous id; {@code null} when the reference was created
     * @param newId  the new id; {@code null} when the reference was deleted
     * @param status the status in lower case, e.g. {@code new}, {@code fast_forward}, {@code ok} or
     *               {@code up_to_date}
     * @since 0.1
     */
    @Builder
    record RefUpdate(String ref, @Nullable String oldId, @Nullable String newId, String status) {

        /**
         * Requires the reference and the status.
         *
         * @param ref    the reference
         * @param oldId  the previous id
         * @param newId  the new id
         * @param status the status
         * @throws NullPointerException if {@code ref} or {@code status} is {@code null}
         */
        public RefUpdate {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(status, "status");
        }
    }

    /**
     * Input of {@link #fetch(FetchInput)}.
     *
     * @param root        a working-tree root or the git directory of a bare repository
     * @param remote      the configured remote name, e.g. {@code origin}
     * @param refSpecs    the reference specifications; empty for the remote's configured ones. An explicit
     *                    destination must be a valid reference name below {@code refs/}, see
     *                    {@link #fetch(FetchInput)}
     * @param credentials the credentials of this call; {@code null} when none
     * @param prune       whether the fetch also deletes every local reference that lies in the destination of one of
     *                    its reference specifications and whose source the remote no longer advertises (JGit 8.0.0
     *                    {@code FetchCommand.setRemoveDeletedRefs}, carried out by
     *                    {@code FetchProcess.deleteStaleTrackingRefs}); a reference outside every destination is never
     *                    deleted; {@code false} by default
     * @since 0.1
     */
    @Builder
    record FetchInput(Path root, String remote, List<String> refSpecs, @Nullable CredentialsProvider credentials,
    boolean prune) {

        /**
         * Requires the repository, the remote and the reference specifications, and copies the latter.
         *
         * @param root        the repository
         * @param remote      the remote name
         * @param refSpecs    the reference specifications
         * @param credentials the credentials
         * @param prune       whether stale local references of the destinations are deleted
         * @throws NullPointerException if {@code root}, {@code remote} or {@code refSpecs} is {@code null}
         */
        public FetchInput {
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(remote, "remote");
            refSpecs = List.copyOf(Objects.requireNonNull(refSpecs, "refSpecs"));
        }

        /**
         * Renders the input without the credentials, neither their content nor whether the input carries any
         * (GDR-NFR-3). A remote that is no remote name, such as a URL, is not rendered.
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "FetchInput[root=" + root + ", remote=" + JGitRepositoryOperations.shownRemote(remote)
                    + ", refSpecs=" + refSpecs + ", prune=" + prune + "]";
        }

        /**
         * The builder of the input; Lombok generates its methods.
         */
        public static class FetchInputBuilder {

            /**
             * Renders the name of the builder and none of its values, so neither credentials nor the user
             * information of a URL (GDR-NFR-3).
             *
             * @return the rendering
             */
            @Override
            public String toString() {
                return "FetchInput.FetchInputBuilder";
            }
        }
    }

    /**
     * Input of {@link #push(PushInput)}.
     *
     * @param root               a working-tree root or the git directory of a bare repository
     * @param remote             the configured remote name, e.g. {@code origin}
     * @param localRef           the local reference to push: a short or full reference name, {@code HEAD}, or a full
     *                           commit id; a revision expression such as {@code HEAD~1} is not resolved
     * @param remoteRef          the full remote reference, e.g. {@code refs/heads/feature}: a valid reference name
     *                           below {@code refs/}; another value is {@link GitOutcome#REFUSED_BY_POLICY}
     * @param expectedRemoteHead the full id the remote reference is expected at (lease); {@code null} for a plain push
     * @param credentials        the credentials of this call; {@code null} when none
     * @since 0.1
     */
    @Builder
    record PushInput(Path root, String remote, String localRef, String remoteRef, @Nullable String expectedRemoteHead,
    @Nullable CredentialsProvider credentials) {

        /**
         * Requires the repository, the remote and both references.
         *
         * @param root               the repository
         * @param remote             the remote name
         * @param localRef           the local reference
         * @param remoteRef          the remote reference
         * @param expectedRemoteHead the expected remote head
         * @param credentials        the credentials
         * @throws NullPointerException if {@code root}, {@code remote}, {@code localRef} or {@code remoteRef} is
         *                              {@code null}
         */
        public PushInput {
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(remote, "remote");
            Objects.requireNonNull(localRef, "localRef");
            Objects.requireNonNull(remoteRef, "remoteRef");
        }

        /**
         * Renders the input without the credentials, neither their content nor whether the input carries any
         * (GDR-NFR-3). A remote that is no remote name, such as a URL, is not rendered.
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "PushInput[root=" + root + ", remote=" + JGitRepositoryOperations.shownRemote(remote)
                    + ", localRef=" + localRef + ", remoteRef=" + remoteRef + ", expectedRemoteHead="
                    + expectedRemoteHead + "]";
        }

        /**
         * The builder of the input; Lombok generates its methods.
         */
        public static class PushInputBuilder {

            /**
             * Renders the name of the builder and none of its values, so neither credentials nor the user
             * information of a URL (GDR-NFR-3).
             *
             * @return the rendering
             */
            @Override
            public String toString() {
                return "PushInput.PushInputBuilder";
            }
        }
    }

    /**
     * Input of {@link #cloneIfMissing(CloneInput)}.
     *
     * @param gitDir       the git directory of the bare clone
     * @param url          the URL of the remote; its user information, a user name and a password, is never stored:
     *                     the origin URL of the clone carries none, and the credentials of a call come from
     *                     {@code credentials} only
     * @param pushRefSpecs the push reference specifications of remote {@code origin}; empty for none
     * @param credentials  the credentials of this call; {@code null} when none
     * @param unfetched    whether a clone that is created fetches nothing: it then holds its remote and no reference,
     *                     the remote is not contacted, and its caller fetches; its configuration holds the value
     *                     {@code gdr.unfetched = true} ({@link #UNFETCHED_SECTION}, {@link #UNFETCHED_KEY}) from
     *                     before the clone appears at {@code gitDir}, for the caller to remove once it fetched, so a
     *                     caller that ends before its fetch leaves a clone that tells so; {@code false} by default
     * @since 0.1
     */
    @Builder
    record CloneInput(Path gitDir, String url, List<String> pushRefSpecs, @Nullable CredentialsProvider credentials,
    boolean unfetched) {

        /** The configuration section of the value a clone created without its fetch holds. */
        public static final String UNFETCHED_SECTION = "gdr";

        /** The configuration key of the value a clone created without its fetch holds. */
        public static final String UNFETCHED_KEY = "unfetched";

        /**
         * Requires the git directory, the URL and the push reference specifications, and copies the latter.
         *
         * @param gitDir       the git directory
         * @param url          the URL
         * @param pushRefSpecs the push reference specifications
         * @param credentials  the credentials
         * @param unfetched    whether a created clone fetches nothing
         * @throws NullPointerException if {@code gitDir}, {@code url} or {@code pushRefSpecs} is {@code null}
         */
        public CloneInput {
            Objects.requireNonNull(gitDir, "gitDir");
            Objects.requireNonNull(url, "url");
            pushRefSpecs = List.copyOf(Objects.requireNonNull(pushRefSpecs, "pushRefSpecs"));
        }

        /**
         * Renders the input without the URL's user information and without the credentials.
         *
         * @return the rendering
         */
        @Override
        public String toString() {
            return "CloneInput[gitDir=" + gitDir + ", pushRefSpecs=" + pushRefSpecs + ", unfetched=" + unfetched
                    + "]";
        }

        /**
         * The builder of the input; Lombok generates its methods.
         */
        public static class CloneInputBuilder {

            /**
             * Renders the name of the builder and none of its values, so neither credentials nor the user
             * information of a URL (GDR-NFR-3).
             *
             * @return the rendering
             */
            @Override
            public String toString() {
                return "CloneInput.CloneInputBuilder";
            }
        }
    }
}
