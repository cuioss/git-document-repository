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

import static de.cuioss.git.document.core.GitCoreLogMessages.INFO;
import static de.cuioss.git.document.core.GitCoreLogMessages.WARN;

import java.io.File;
import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.net.Proxy;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.TransportConfigCallback;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.InvalidRefNameException;
import org.eclipse.jgit.api.errors.InvalidRemoteException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.errors.NoRemoteRepositoryException;
import org.eclipse.jgit.errors.NotSupportedException;
import org.eclipse.jgit.errors.RepositoryNotFoundException;
import org.eclipse.jgit.errors.TransportException;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefStorageFormat;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryCache;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.lib.SubmoduleConfig.FetchRecurseSubmodulesMode;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.CredentialItem;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.FetchResult;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RefLeaseSpec;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteConfig;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.transport.TagOpt;
import org.eclipse.jgit.transport.TrackingRefUpdate;
import org.eclipse.jgit.transport.Transport;
import org.eclipse.jgit.transport.TransportHttp;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.http.HttpConnection;
import org.eclipse.jgit.transport.http.HttpConnectionFactory;
import org.eclipse.jgit.transport.http.HttpConnectionFactory2;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.FileUtils;
import org.eclipse.jgit.util.SystemReader;
import org.jspecify.annotations.Nullable;

/**
 * The repository operations on JGit (checked against JGit 8.0.0).
 * <p>
 * Every repository is opened or created with a {@link RefusingFS}, so no operation starts a process through the
 * repository's {@code FS}; an operation that would run a present hook or a filter driver ends
 * {@link GitOutcome#REFUSED_BY_POLICY}. That is what GDR-CORE-1 is met by, with the one exception described below: the
 * JVM-wide {@code SystemReader}, which an embedding application closes by installing
 * {@link RefusingFS#systemReader(org.eclipse.jgit.util.SystemReader)}, the recommended setup. Transport
 * operations contact only remotes the {@link RemotePolicy} admits, checked against the effective URL after
 * {@code insteadOf} rewriting, before anything is sent (GDR-CORE-2). A refused authentication is
 * {@link GitOutcome#CREDENTIALS_INVALID}, every other transport failure {@link GitOutcome#UNREACHABLE} (GDR-CORE-7).
 * <p>
 * Details and log messages render a URL without user information and never carry a credential or a JGit message that
 * may carry one (GDR-NFR-3).
 * <p>
 * The operations change no process-wide JGit state. JGit 8.0.0 reads the user and system configuration of every
 * repository it constructs through the process-wide {@code SystemReader}, whose default locates the system
 * configuration by running {@code git} once per JVM; JGit offers no per-repository configuration source to avoid it.
 * That process is outside what {@link RefusingFS} can refuse, so an embedding application installs
 * {@link RefusingFS#systemReader(org.eclipse.jgit.util.SystemReader)} once at its start, before it constructs a
 * repository; that is the recommended setup, and the one under which no process is started at all.
 * <p>
 * Every transport, the fetch of a clone, a fetch and a push included, runs with the compiled
 * {@link #TRANSPORT_TIMEOUT_SECONDS} for each connect and read, and every transfer as a whole ends at a compiled
 * deadline: {@link #CLONE_DEADLINE_SECONDS} for the fetch of a clone, {@link #TRANSFER_DEADLINE_SECONDS} for every
 * other one. A transfer the deadline ends is {@link GitOutcome#UNREACHABLE} (GDR-CORE-7).
 * <p>
 * An existing clone or cache directory is used only when it belongs to the account of the process and nobody else may
 * write to it, unless the operations were created with {@link ForeignDirectories#ALLOWED} (GDR-CORE-3, GDR-CORE-8).
 *
 * @since 0.1
 */
public final class JGitRepositoryOperations implements RepositoryOperations {

    private static final CuiLogger LOGGER = new CuiLogger(JGitRepositoryOperations.class);

    /** The remote a clone is created with. */
    static final String ORIGIN = Constants.DEFAULT_REMOTE_NAME;

    /**
     * The fetch reference specifications of a clone, unmodifiable: branches, tags and notes are mirrored. A caller that
     * prunes a clone passes them to {@link #fetch(FetchInput)} explicitly, so that the prune deletes only references
     * below the mirrored namespaces and below the destination of a configured specification whose source is a mirrored
     * one: JGit 8.0.0 {@code Transport.fetch} falls back to the configured ones for an empty list and adds to a
     * non-empty list, for each requested specification, the first configured one, in configuration order, that has a
     * destination and whose source equals the requested one's, and {@code FetchProcess.deleteStaleTrackingRefs} deletes
     * the references matching the destination of any specification of the list.
     *
     * @since 0.1
     */
    public static final List<String> MIRROR_FETCH_REF_SPECS =
            List.of("+refs/heads/*:refs/heads/*", "+refs/tags/*:refs/tags/*", "+refs/notes/*:refs/notes/*");

    /**
     * The namespaces a clone mirrors, the destinations a push of a clone may write to: the destination of every
     * {@link #MIRROR_FETCH_REF_SPECS} up to its wildcard, so the two cannot drift apart.
     */
    private static final List<String> MIRRORED_NAMESPACES = MIRROR_FETCH_REF_SPECS.stream()
            .map(spec -> new RefSpec(spec).getDestination())
            .map(destination -> destination.substring(0, destination.indexOf('*')))
            .toList();

    /** The infix of the name of a clone's private staging directory, after the clone's own name. */
    private static final String STAGING_INFIX = ".staging-";

    /**
     * The compiled transport timeout of every transport operation, in seconds: the fetch of
     * {@link #cloneIfMissing(CloneInput)}, {@link #fetch(FetchInput)}, {@link #push(PushInput)} and
     * {@link #fetchCommit(GitFetchCommitInput)} (JGit 8.0.0 {@code TransportCommand.setTimeout} and
     * {@code Transport.setTimeout}). A remote that stops answering must not block a caller thread forever. The value
     * bounds the connect and every single read, not the total duration of the operation, which
     * {@link #TRANSFER_DEADLINE_SECONDS} and {@link #CLONE_DEADLINE_SECONDS} bound.
     */
    public static final int TRANSPORT_TIMEOUT_SECONDS = 60;

    /**
     * The compiled deadline of a whole transfer, in seconds, from its start to its end: {@link #fetch(FetchInput)},
     * {@link #push(PushInput)} and {@link #fetchCommit(GitFetchCommitInput)}. A remote that keeps answering, each
     * piece within {@link #TRANSPORT_TIMEOUT_SECONDS}, must not hold a caller thread without an end. A transfer the
     * deadline ends is {@link GitOutcome#UNREACHABLE} and logged as
     * {@link GitCoreLogMessages.WARN#TRANSFER_PAST_DEADLINE}.
     * <p>
     * It ends at the deadline or one {@link #TRANSPORT_TIMEOUT_SECONDS} later at most with the connections of JGit
     * 8.0.0 {@code JDKHttpConnectionFactory}, the factory of every HTTP transport unless an application sets another
     * one process-wide ({@code HttpTransport.setConnectionFactory}): the sockets of those connections are closed at
     * the deadline, and a connection through an HTTP proxy is disconnected while its tunnel is not made. A connection of another factory is refused every further step after the deadline, but a step of
     * it that is under way then ends by its own timeout only, a read within {@link #TRANSPORT_TIMEOUT_SECONDS} and a
     * blocked write not at all. An HTTP transport takes a server of the smart protocol only: a server that answers
     * the first request of a fetch otherwise is {@link GitOutcome#REFUSED_BY_POLICY} before an object is asked for,
     * since a fetch that walks the objects of such a server and is ended at the deadline would leave references on
     * objects the repository does not have.
     *
     * @since 0.1
     */
    public static final int TRANSFER_DEADLINE_SECONDS = 600;

    /**
     * The compiled deadline of the fetch of {@link #cloneIfMissing(CloneInput)}, in seconds: the first transfer of a
     * repository brings its whole history and is given more time than {@link #TRANSFER_DEADLINE_SECONDS}.
     *
     * @since 0.1
     */
    public static final int CLONE_DEADLINE_SECONDS = 3600;

    /**
     * Whether the operations use an existing clone or cache directory that belongs to another account than the one of
     * the process, or that others than its owner may write to.
     *
     * @since 0.1
     */
    public enum ForeignDirectories {

        /**
         * Such a directory is {@link GitOutcome#REFUSED_BY_POLICY} before its configuration is read; the default.
         */
        REFUSED,

        /**
         * Such a directory is used as any other. For a platform on which the account of the process changes with a
         * restart, as a container platform that assigns it; who may write to the directory is then the platform's to
         * ensure.
         */
        ALLOWED
    }

    /** The rendering of a path whose own rendering is blank, such as {@code Path.of("")}, in a detail. */
    static final String BLANK_PATH = "(blank path)";

    /** The rendering of a reference name that is blank in a detail. */
    static final String BLANK_REF = "(blank reference name)";

    /** The rendering of a remote name that can name no remote, such as a URL (GDR-NFR-3). */
    static final String NOT_A_REMOTE_NAME = "(not a remote name)";

    /** The references that keep the pinned commits of a cache repository reachable. */
    static final String PINNED_REFS = "refs/pinned/";

    /** The name of the input argument, reported by the null checks. */
    private static final String INPUT_ARGUMENT = "input";

    /** The prefix of a detail that names a remote. */
    private static final String REMOTE_PREFIX = "remote ";

    /** The detail of a transfer its deadline ended, between the remote and the deadline. */
    static final String PAST_DEADLINE = ": not complete within the deadline of ";

    /** The input field of the start revision of {@code log}. */
    private static final String REVISION = "revision";

    /** The input field of the local reference of {@code push}. */
    private static final String LOCAL_REF = "localRef";

    /**
     * The detail of a push whose {@code remoteRef} is no valid reference name below {@code refs/}: the field and the
     * rule, never the value (GDR-NFR-3).
     */
    static final String REFUSED_REMOTE_REF = "remoteRef: not a valid reference name below refs/";

    /** The input field of the lease of {@code push}. */
    private static final String EXPECTED_REMOTE_HEAD = "expectedRemoteHead";

    /** The detail suffix of a repository that is not bare, after its path. */
    private static final String NO_BARE_REPOSITORY = " is no bare repository";

    /** The input field of a pinned commit. */
    private static final String COMMIT = "commit";

    /** What the type probe of {@link #isCommit} names in the exception the one reader converts. */
    private static final String OBJECT = "object";

    /**
     * The detail of a fetch whose explicit destination is no valid reference name below {@code refs/}; the destinations
     * of the remote's configuration are reported with the prefix {@code configured}.
     */
    private static final String REFUSED_FETCH_DESTINATION = "refSpecs: not a fetch to a valid reference below refs/";

    /** The detail suffix of an input field whose value names nothing in the repository. */
    private static final String NOT_FOUND_SUFFIX = ": not found";

    /** The reason of a refused abbreviated revision. */
    private static final String ABBREVIATED_COMMIT_ID = "abbreviated commit id";

    /** The detail of a value that is no full commit id, after the field name. */
    private static final String NOT_A_FULL_COMMIT_ID = ": not a full commit id";

    /** git's {@code upload-pack} refusing a want it does not serve, lower case. */
    private static final String NOT_OUR_REF = "not our ref";

    /**
     * The message of a reference update a remote could not make because the reference moved or was locked: JGit 8.0.0
     * {@code ReceivePack} reports a {@code LOCK_FAILURE} with exactly this text.
     */
    private static final String REMOTE_LOCK_FAILURE = "failed to lock";

    /**
     * The message of a reference update a native Git remote refused because the old value the push sent no longer
     * matches the reference: the status text of the {@code ng} line of {@code receive-pack}, observed with Git 2.56.1
     * ({@code ! [remote rejected] <ref> (incorrect old value provided)}, the files backend), while the reason with
     * both ids ({@code cannot lock ref ...: is at ... but expected ...}) reaches the client as a sideband error line
     * only. JGit 8.0.0 {@code BasePackPushConnection.readStatusReport} turns the {@code ng} line into
     * {@code REJECTED_OTHER_REASON} with exactly this text as {@code RemoteRefUpdate.getMessage()}.
     */
    private static final String REMOTE_STALE_OLD_VALUE = "incorrect old value provided";

    /**
     * The message of a reference update an older native Git remote could not make: Git 2.49.0
     * {@code builtin/receive-pack.c} commits every command of a non-atomic push in its own transaction and answers a
     * failed commit, a reference that no longer holds the old value or whose lock another writer holds, with
     * {@code ng <ref> failed to update ref} ({@code execute_commands_non_atomic}, tag {@code v2.49.0}); Git 2.56.1
     * {@code update()} still answers a generic failure of {@code ref_transaction_update} with the same text (tag
     * {@code v2.56.1}).
     * <p>
     * The text names no cause, so a permanent failure worded so, such as a reference name that conflicts with an
     * existing one or a permission error, is a lost race too and ends {@link GitOutcome#LEASE_REFUSED}: an accepted
     * limit (owner's decision of 2026-12-09), the caller bounding its retries.
     */
    private static final String REMOTE_FAILED_TO_UPDATE_REF = "failed to update ref";

    /**
     * The message of a non-atomic push whose one batched reference transaction a native Git remote could not commit:
     * Git 2.56.1 {@code builtin/receive-pack.c} {@code execute_commands_non_atomic} answers every command of the failed
     * commit with {@code failed to update refs}, which the reftable backend causes when another writer holds the lock of
     * its stack ({@code refs/reftable-backend.c} {@code prepare_transaction_update}, {@code cannot lock references} as a
     * sideband error line only; tag {@code v2.56.1}).
     */
    private static final String REMOTE_FAILED_TO_UPDATE_REFS = "failed to update refs";

    /**
     * The message of a reference update a native Git remote rejected because the reference exists although the update
     * expected none, or because another writer holds its lock: Git 2.56.1 {@code refs.c}
     * {@code ref_transaction_error_msg} words {@code REF_TRANSACTION_ERROR_CREATE_EXISTS} so, which the files backend
     * reports for a {@code .lock} file that already exists ({@code refs/files-backend.c} {@code lock_raw_ref},
     * {@code EEXIST}) and the reftable backend for a reference created while the update expected none
     * ({@code refs/reftable-backend.c} {@code prepare_single_update}; tag {@code v2.56.1}).
     */
    private static final String REMOTE_REFERENCE_EXISTS = "reference already exists";

    /**
     * The message of a reference update a native Git remote rejected because the reference it expected at the old value
     * no longer exists: Git 2.56.1 {@code refs.c} {@code ref_transaction_error_msg} words
     * {@code REF_TRANSACTION_ERROR_NONEXISTENT_REF} so ({@code refs/reftable-backend.c} {@code prepare_single_update},
     * {@code reference is missing but expected}; tag {@code v2.56.1}).
     */
    private static final String REMOTE_REFERENCE_MISSING = "reference does not exist";

    /**
     * The message of a reference update a JGit remote refused because the reference no longer holds the old id the push
     * sent: JGit 8.0.0 {@code ReceivePack.validateCommands} answers an update or a deletion whose old id differs from
     * the reference with {@code JGitText.invalidOldIdSent}. A remote served over HTTP reads its references again for the
     * request that carries the push ({@code ReceivePackServlet} of {@code org.eclipse.jgit.http.server} creates a new
     * {@code ReceivePack} without a bidirectional pipe), so this is how it words a reference that moved after the
     * advertisement.
     */
    private static final String REMOTE_INVALID_OLD_ID = "invalid old id sent";

    /**
     * The message of a reference update a JGit remote refused because the push creates a reference that exists: JGit
     * 8.0.0 {@code ReceivePack.validateCommands} answers a creation of an existing reference with
     * {@code JGitText.refAlreadyExists}, over HTTP a reference created after the advertisement.
     */
    private static final String REMOTE_REF_ALREADY_EXISTS = "already exists";

    /**
     * The message of a reference update a JGit remote refused because the reference the push updates or deletes does
     * not exist: JGit 8.0.0 {@code ReceivePack.validateCommands} answers it with {@code JGitText.noSuchRef}, over HTTP a
     * reference deleted after the advertisement.
     */
    private static final String REMOTE_NO_SUCH_REF = "no such ref";

    /**
     * The recognised set of messages of a refused reference update that, on a leased push, mean a lost race on the
     * remote reference, in the wordings of JGit and of native Git.
     * <p>
     * Each wording is compared whole and with its case against the message of the refused update, never as a part of a
     * longer message; a leased push refused with one of them is {@link GitOutcome#LEASE_REFUSED}. A leased push that
     * the advertisement already refuses, because the remote reference differs from the lease, carries none of them and
     * is {@code LEASE_REFUSED} as well. A refusal with any other message, a non-fast-forward and a refused deletion are
     * {@link GitOutcome#REJECTED}. The set is immutable.
     * <p>
     * Classifying by the text has three accepted limits (owner's decision of 2026-12-09): a lost race worded otherwise
     * is {@code REJECTED}; a stale lock is {@code LEASE_REFUSED} like a live one; and a permanent failure worded
     * {@code failed to update ref} is {@code LEASE_REFUSED} as well.
     */
    static final Set<String> LOST_RACE_MESSAGES = Set.of(REMOTE_LOCK_FAILURE, REMOTE_STALE_OLD_VALUE,
            REMOTE_FAILED_TO_UPDATE_REF, REMOTE_FAILED_TO_UPDATE_REFS, REMOTE_REFERENCE_EXISTS,
            REMOTE_REFERENCE_MISSING, REMOTE_INVALID_OLD_ID, REMOTE_REF_ALREADY_EXISTS, REMOTE_NO_SUCH_REF);

    /** A remote refusing a want by its object id: JGit's {@code UploadPack} or a remote reporting it absent. */
    private static final Pattern WANT_REFUSED =
            Pattern.compile("(?i)\\bwant [0-9a-f]{40}(?:[0-9a-f]{24})? not (?:valid|found)\\b");

    /** The rendering of a value that cannot be shown as a URL without risking its user information (GDR-NFR-3). */
    static final String NOT_A_URL = "(not a URL)";

    /** The detail of a URL that is refused because it cannot be parsed or stored without its user information. */
    private static final String NOT_A_URL_DETAIL = "not a URL";

    /**
     * The largest blob {@link #readFile(ReadFileInput)} reads, in bytes: 16 MiB. The size is asked from the object
     * database before the blob is opened, so a larger blob is never loaded into memory (GDR-CORE-8).
     *
     * @since 0.1
     */
    public static final long READ_FILE_LIMIT_BYTES = 16L * 1024 * 1024;

    /** The detail of a blob larger than {@link #READ_FILE_LIMIT_BYTES}. */
    static final String LARGER_THAN_LIMIT = "path: larger than the limit of 16 MiB";

    /** The scheme credentials are sent over, as JGit 8.0.0 {@code URIish} reports it: it parses a lower-case scheme. */
    private static final String HTTPS = "https";

    /** The detail suffix of a transport whose own URL carries user information, after the URL without it. */
    static final String USER_INFORMATION_IN_URL = ": user information in the URL of the transport";

    /**
     * The detail suffix of an HTTP transport whose server does not answer in the smart protocol, after the URL of the
     * transport.
     */
    static final String NOT_SMART_HTTP = ": the server does not speak the smart HTTP protocol";

    /** The detail of a path that is no repository path. */
    private static final String NOT_A_VALID_PATH = "path: not a valid path";

    /** The detail of a pinned fetch with credentials whose URL is not {@code https}; it names no part of the URL. */
    static final String CREDENTIALS_HTTPS_ONLY = "credentials: sent over https only";

    /**
     * The start of a path that is an unparsed authority: a scheme of any case followed by {@code //}, or {@code //}
     * alone (see {@link #display(URIish)}).
     */
    private static final Pattern UNPARSED_AUTHORITY = Pattern.compile("(?:[A-Za-z][A-Za-z0-9+.-]*:)?//");

    private final FS fs;
    private final RemotePolicy remotePolicy;
    private final ForeignDirectories foreignDirectories;
    private final OwnDirectory.Owners owners;
    private final Duration transferDeadline;
    private final Duration cloneDeadline;

    /**
     * Creates the operations, which refuse a clone or cache directory of another account
     * ({@link ForeignDirectories#REFUSED}).
     *
     * @param remotePolicy the remotes the transport may contact
     * @throws NullPointerException if {@code remotePolicy} is {@code null}
     */
    public JGitRepositoryOperations(RemotePolicy remotePolicy) {
        this(remotePolicy, ForeignDirectories.REFUSED);
    }

    /**
     * Creates the operations.
     *
     * @param remotePolicy       the remotes the transport may contact
     * @param foreignDirectories whether an existing clone or cache directory of another account, or one others may
     *                           write to, is used
     * @throws NullPointerException if an argument is {@code null}
     */
    public JGitRepositoryOperations(RemotePolicy remotePolicy, ForeignDirectories foreignDirectories) {
        this(remotePolicy, foreignDirectories, OwnDirectory.FILE_SYSTEM,
                Duration.ofSeconds(TRANSFER_DEADLINE_SECONDS), Duration.ofSeconds(CLONE_DEADLINE_SECONDS));
    }

    /**
     * Creates the operations with given owners and deadlines, for the tests: a directory of another account needs no
     * second account of the host, and no test waits for a compiled deadline.
     *
     * @param remotePolicy       the remotes the transport may contact
     * @param foreignDirectories whether a clone or cache directory of another account is used
     * @param owners             gives the owner of a directory
     * @param transferDeadline   the deadline of a fetch, a push and the fetch of a commit, positive
     * @param cloneDeadline      the deadline of the fetch of a clone, positive
     */
    JGitRepositoryOperations(RemotePolicy remotePolicy, ForeignDirectories foreignDirectories,
            OwnDirectory.Owners owners, Duration transferDeadline, Duration cloneDeadline) {
        this.fs = new RefusingFS();
        this.remotePolicy = Objects.requireNonNull(remotePolicy, "remotePolicy");
        this.foreignDirectories = Objects.requireNonNull(foreignDirectories, "foreignDirectories");
        this.owners = owners;
        this.transferDeadline = transferDeadline;
        this.cloneDeadline = cloneDeadline;
    }

    @Override
    public GitResult<RepositoryInfo> open(Path root) {
        Objects.requireNonNull(root, "root");
        try (Repository repository = openRepository(root)) {
            return GitResult.ok(info(repository));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, shown(root));
        } catch (IOException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<RepositoryInfo> init(Path root, String initialBranch) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(initialBranch, "initialBranch");
        try (Repository repository = createRepository(root.toFile(), false, initialBranch)) {
            return GitResult.ok(info(repository));
        } catch (CapabilityRefusedException e) {
            return refusedCapability(e);
        } catch (InvalidRefNameException | IOException | JGitInternalException | IllegalArgumentException e) {
            // JGit 8.0.0 Config throws IllegalArgumentException for a value outside its type or range
            return failure(e);
        }
    }

    /**
     * {@inheritDoc}
     * <p>
     * The URL is refused as {@link GitOutcome#REFUSED_BY_POLICY} with the detail {@code not a URL} before anything is
     * created when it cannot be stored as an origin ({@link #storedOrigin(URIish)}): among them the two shapes JGit
     * 8.0.0 {@link URIish} parses as a local path although they start like an authority, an upper-case scheme followed
     * by {@code //} ({@code HTTPS://user:secret@host/repo.git}) and a value starting with {@code //} (the POSIX or UNC
     * form {@code //server/share/repo.git}). Both are refused under a local-only {@link RemotePolicy} as well, which
     * admits local paths; the refusal of the {@code //} form is the owner's decision.
     */
    @Override
    public GitResult<RepositoryInfo> cloneIfMissing(CloneInput input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        Path gitDir = input.gitDir();
        try {
            Optional<GitResult<RepositoryInfo>> existing = existingClone(gitDir);
            if (existing.isPresent()) {
                return existing.get();
            }
        } catch (IOException | IllegalArgumentException e) {
            // an invalid value in the configuration of the clone is an IllegalArgumentException of JGit 8.0.0 Config
            return failure(e);
        }
        URIish uri;
        try {
            Optional<URIish> origin = storedOrigin(new URIish(input.url()));
            if (origin.isEmpty()) {
                return GitResult.of(GitOutcome.REFUSED_BY_POLICY, NOT_A_URL_DETAIL);
            }
            uri = origin.get();
        } catch (URISyntaxException | IllegalArgumentException _) {
            // JGit 8.0.0 URIish parses a port with Integer.parseInt, so a port beyond int range is a
            // NumberFormatException, not a URISyntaxException
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, NOT_A_URL_DETAIL);
        }
        if (!remotePolicy.permits(uri)) {
            return refusedRemote(uri);
        }
        List<RefSpec> pushRefSpecs = new ArrayList<>();
        for (String spec : input.pushRefSpecs()) {
            Optional<RefSpec> mapped = pushRefSpec(spec);
            if (mapped.isEmpty()) {
                return GitResult.of(GitOutcome.REFUSED_BY_POLICY,
                        "pushRefSpecs: not a push to refs/heads/, refs/tags/ or refs/notes/");
            }
            pushRefSpecs.add(mapped.get());
        }
        Path staging = null;
        try {
            staging = createStaging(gitDir);
            GitResult<RepositoryInfo> result = createClone(staging, uri, pushRefSpecs, input);
            if (!result.isOk()) {
                return result;
            }
            if (!publish(staging, gitDir)) {
                // a concurrent attempt published its clone first
                return openExistingClone(gitDir);
            }
            staging = null;
            LOGGER.info(INFO.CLONE_CREATED, gitDir, display(uri));
            try (Repository repository = openGitDir(gitDir)) {
                return GitResult.ok(info(repository));
            }
        } catch (GitAPIException | IOException | JGitInternalException | URISyntaxException
                | IllegalArgumentException | RemoteRefusedException e) {
            return transportFailure(e, ORIGIN, display(uri));
        } finally {
            removeStaging(staging);
        }
    }

    /**
     * Creates the repository of {@code init}, of a clone and of the cache, or opens the one already there, as JGit
     * 8.0.0 {@code InitCommand.call} does, with one difference: a repository that is created has the {@code files}
     * reference format, whatever the host says (GDR-CORE-1). JGit 8.0.0 {@code FileRepository} takes the format of a
     * repository it creates from the environment variable {@code GIT_DEFAULT_REF_FORMAT} or, without it, from
     * {@code init.defaultRefFormat} of the user configuration, unless its builder requests one
     * ({@code BaseRepositoryBuilder.setRefStorageFormat}); {@code InitCommand} builds its own builder and offers no
     * option for the format, so the builder is driven here.
     * <p>
     * The format is requested only when the common directory holds no {@code config} file, the condition under which
     * {@code FileRepository} creates; the common directory is the git directory unless a {@code commondir} file in it
     * names another ({@code BaseRepositoryBuilder.setupCommonDir}). A requested format that differs from
     * the stored one of an existing repository fails its opening, and an existing repository of either format is
     * opened as it is.
     * <p>
     * The second difference is the environment: the builder does not read it. JGit 8.0.0
     * {@code BaseRepositoryBuilder.readEnvironment}, which {@code InitCommand.call} applies, takes {@code GIT_DIR},
     * {@code GIT_COMMON_DIR}, {@code GIT_OBJECT_DIRECTORY}, {@code GIT_ALTERNATE_OBJECT_DIRECTORIES},
     * {@code GIT_WORK_TREE}, {@code GIT_INDEX_FILE} and {@code GIT_CEILING_DIRECTORIES} for every directory the builder
     * was not given, each naming a directory or a file of a repository. Git exports them to the hooks it runs, so a
     * process started from one would create its clone or its cache inside another repository, or leave it without
     * objects. The directory the caller names decides alone: a repository with a working tree has its git directory at
     * {@code .git} below the working tree, a bare one is its own git directory, and the object directory and the common
     * directory are those of that git directory.
     * <p>
     * Everything else follows {@code InitCommand.call}: without an initial branch, {@code init.defaultBranch} of the
     * user configuration names it; the repository is created only when its object directory does not exist; and an
     * {@link IOException} or a {@link ConfigInvalidException} is rethrown as {@link JGitInternalException}.
     *
     * @param directory     the working-tree root of a repository with a working tree, the git directory of a bare one
     * @param bare          whether the repository is bare
     * @param initialBranch the initial branch; {@code null} or empty for the one of the user configuration
     * @return the repository, open; the caller closes it
     * @throws InvalidRefNameException if the initial branch is no valid branch name
     * @throws JGitInternalException    if the repository cannot be built or created or the user configuration is
     *                                  invalid
     * @throws IllegalArgumentException if the configuration of an existing repository holds a value outside its type
     *                                  or range, or cannot be parsed (JGit 8.0.0 {@code Config},
     *                                  {@code BaseRepositoryBuilder.loadConfig})
     */
    private Repository createRepository(File directory, boolean bare, @Nullable String initialBranch)
            throws InvalidRefNameException {
        var builder = new FileRepositoryBuilder().setFS(fs);
        if (bare) {
            builder.setBare();
            builder.setGitDir(directory);
        } else {
            builder.setWorkTree(directory);
            builder.setGitDir(new File(directory, Constants.DOT_GIT));
        }
        Repository repository = null;
        boolean complete = false;
        try {
            builder.setup();
            if (!fs.resolve(builder.getGitCommonDir(), Constants.CONFIG).exists()) {
                builder.setRefStorageFormat(RefStorageFormat.FILES);
            }
            builder.setInitialBranch(initialBranch == null || initialBranch.isEmpty()
                    ? SystemReader.getInstance().getUserConfig().getString(ConfigConstants.CONFIG_INIT_SECTION, null,
                    ConfigConstants.CONFIG_KEY_DEFAULT_BRANCH)
                    : initialBranch);
            repository = builder.build();
            if (!repository.getObjectDatabase().exists()) {
                repository.create(bare);
            }
            complete = true;
            return repository;
        } catch (IOException | ConfigInvalidException e) {
            throw new JGitInternalException(e.getMessage(), e);
        } finally {
            if (!complete && repository != null) {
                repository.close();
            }
        }
    }

    /**
     * Maps a push reference specification of a clone to the one configured, and refuses one the clone cannot restore
     * (GDR-CORE-3). A source-only specification, wildcard or not, pushes to the reference of the same name: JGit 8.0.0
     * {@code new RefSpec("refs/heads/*")} rejects a source-only wildcard, so {@code refs/heads/*} is configured as
     * {@code refs/heads/*:refs/heads/*}. The destination must lie in a namespace the clone mirrors
     * ({@link #MIRROR_FETCH_REF_SPECS}), otherwise a fresh clone would not fetch what was pushed, and it must be a
     * valid reference name once a wildcard is replaced, otherwise the first push would fail to create it.
     *
     * @param spec the caller's push reference specification
     * @return the specification to configure, empty when it is invalid, deletes, matches, leaves the mirrored
     *         namespaces or names no valid destination
     */
    static Optional<RefSpec> pushRefSpec(String spec) {
        try {
            var parsed = new RefSpec(spec, RefSpec.WildcardMode.ALLOW_MISMATCH);
            String source = parsed.getSource();
            if (parsed.isNegative() || parsed.isMatching() || source == null) {
                return Optional.empty();
            }
            String destination = parsed.getDestination() == null ? source : parsed.getDestination();
            // a wildcard stands for a valid name part; a destination JGit would refuse to create, such as one ending
            // in ".lock", is refused here instead of when the first push writes it
            if (MIRRORED_NAMESPACES.stream().noneMatch(destination::startsWith)
                    || !Repository.isValidRefName(destination.replace('*', 'x'))) {
                return Optional.empty();
            }
            return Optional.of(new RefSpec((parsed.isForceUpdate() ? "+" : "") + source + ":" + destination));
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    /**
     * The origin a clone is created with, stores in its configuration and fetches from, built from an allowlist of the
     * caller's URL as {@link #display(URIish)} builds its rendering: scheme, host, port and path. User information is
     * dropped, the credentials of a clone are the caller's provider only, and so are query data and a fragment, which
     * JGit 8.0.0 {@link URIish} keeps in its path and would write into the clone's configuration with it. The raw path
     * is kept, so the escaping of the path the transport uses is unchanged.
     * <p>
     * A local path without a scheme and without a host is stored as JGit 8.0.0 {@link URIish} parsed it: its
     * local-file pattern keeps the whole value literally as the path, so a {@code #}, a {@code ?} or a {@code %} is part
     * of a file name there, and cutting at the first {@code #} or {@code ?} or percent-decoding the path through
     * {@link URIish#setRawPath(String)} would store and clone another directory.
     * <p>
     * Two shapes that JGit 8.0.0 {@link URIish} parses as a local path without a host are no origin, so
     * {@link #cloneIfMissing(CloneInput)} ends them {@link GitOutcome#REFUSED_BY_POLICY} with the detail {@code not a URL}
     * even under a local-only {@link RemotePolicy}, which would admit a local path: an upper-case scheme followed by
     * {@code //}, such as {@code HTTPS://user:secret@host/repo.git} (any scheme that is not all lower case), and a value
     * starting with {@code //}, such as the POSIX or UNC form {@code //server/share/repo.git}. Both start like an
     * authority, so user information in them would be part of the path. The refusal of the {@code //} form is the
     * owner's decision: that form is not accepted as a local path.
     *
     * @param parsed the caller's URL
     * @return the origin; empty for a URL that JGit parsed as a local path although it starts like an authority, an
     *         upper-case scheme followed by {@code //} or a value starting with {@code //} (see
     *         {@link #display(URIish)}), whose user information is part of the path and cannot be told apart from it,
     *         and empty for an explicit port {@code 0}, which JGit 8.0.0 {@link URIish#setPort(int)} would turn into
     *         the default port, a port the caller did not give
     * @throws URISyntaxException if the raw path without its query data cannot be parsed
     */
    static Optional<URIish> storedOrigin(URIish parsed) throws URISyntaxException {
        if (isUnparsedAuthority(parsed)) {
            return Optional.empty();
        }
        if (parsed.getScheme() == null && parsed.getHost() == null) {
            return Optional.of(parsed);
        }
        // JGit 8.0.0 URIish parses an explicit port of digits only, so 0 is the one explicit port setPort maps to -1
        if (parsed.getPort() == 0) {
            return Optional.empty();
        }
        var origin = new URIish().setScheme(parsed.getScheme()).setHost(parsed.getHost()).setPort(parsed.getPort());
        String rawPath = parsed.getRawPath();
        if (rawPath == null) {
            return Optional.of(origin);
        }
        int end = indexOfQueryOrFragment(rawPath);
        return Optional.of(origin.setRawPath(end < 0 ? rawPath : rawPath.substring(0, end)));
    }

    /**
     * Creates the private staging directory of one clone attempt, beside the clone so the publishing move stays on
     * one file system.
     */
    private static Path createStaging(Path gitDir) throws IOException {
        Path parent = gitDir.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        return Files.createTempDirectory(parent, "." + gitDir.getFileName() + STAGING_INFIX);
    }

    /**
     * Publishes a complete clone by moving its staging directory to the clone's place in one atomic step, so the
     * clone's place holds either nothing, the empty directory the caller prepared, or a complete clone, never a
     * partial one. The move itself replaces the empty directory the caller prepared (POSIX {@code rename}, the only
     * platform of {@link RefusingFS}) and never a non-empty one, so a move that fails leaves that directory as it
     * was, and a clone published concurrently is never overwritten.
     *
     * @return {@code true} if this attempt published the clone, {@code false} if another one published first
     * @throws IOException if the move failed and the clone's place holds no complete clone
     */
    private boolean publish(Path staging, Path gitDir) throws IOException {
        try {
            Files.move(staging, gitDir, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (FileSystemException e) {
            // the move onto a clone another attempt published meanwhile fails with ENOTEMPTY, which the JDK reports
            // as a plain FileSystemException (FileAlreadyExistsException is a subclass); any other failure is kept
            if (RepositoryCache.FileKey.isGitRepository(gitDir.toFile(), fs)) {
                return false;
            }
            throw e;
        }
    }

    /** Removes the staging directory of this attempt, and only that one; a failure is logged with its path. */
    static void removeStaging(@Nullable Path staging) {
        if (staging == null) {
            return;
        }
        try {
            FileUtils.delete(staging.toFile(), FileUtils.RECURSIVE | FileUtils.SKIP_MISSING | FileUtils.RETRY);
        } catch (IOException e) {
            LOGGER.warn(WARN.STAGING_NOT_REMOVED, staging, failureName(e));
        }
    }

    /**
     * Answers for what exists at the place of a clone: nothing for a missing or an empty directory, which becomes the
     * clone of the call. A directory that cannot be listed is not shown to be empty, so the rule of an existing
     * directory decides before the listing is tried.
     */
    private Optional<GitResult<RepositoryInfo>> existingClone(Path gitDir) throws IOException {
        if (!Files.exists(gitDir)) {
            return Optional.empty();
        }
        if (!Files.isReadable(gitDir)) {
            Optional<GitResult<RepositoryInfo>> foreign = refusedDirectory(gitDir);
            if (foreign.isPresent()) {
                return foreign;
            }
        }
        return isEmptyDirectory(gitDir) ? Optional.empty() : Optional.of(openExistingClone(gitDir));
    }

    private GitResult<RepositoryInfo> openExistingClone(Path gitDir) throws IOException {
        Optional<GitResult<RepositoryInfo>> foreign = refusedDirectory(gitDir);
        if (foreign.isPresent()) {
            return foreign.get();
        }
        if (!RepositoryCache.FileKey.isGitRepository(gitDir.toFile(), fs)) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, gitDir + " is no repository");
        }
        try (Repository repository = openGitDir(gitDir)) {
            return repository.isBare() ? GitResult.ok(info(repository))
                    : GitResult.of(GitOutcome.NOT_A_REPOSITORY, gitDir + NO_BARE_REPOSITORY);
        }
    }

    /** Builds the complete clone in its staging directory: the bare repository, origin, and the fetch. */
    private GitResult<RepositoryInfo> createClone(Path staging, URIish uri, List<RefSpec> pushRefSpecs,
            CloneInput input) throws GitAPIException, IOException, URISyntaxException {
        try (Repository repository = createRepository(staging.toFile(), true, null); Git git = Git.wrap(repository)) {
            StoredConfig config = repository.getConfig();
            var remote = new RemoteConfig(config, ORIGIN);
            remote.addURI(uri);
            MIRROR_FETCH_REF_SPECS.forEach(spec -> remote.addFetchRefSpec(new RefSpec(spec)));
            pushRefSpecs.forEach(remote::addPushRefSpec);
            remote.update(config);
            if (input.unfetched()) {
                // written in the staging directory: no clone without its fetch is published without the value
                config.setBoolean(CloneInput.UNFETCHED_SECTION, null, CloneInput.UNFETCHED_KEY, true);
            }
            config.save();
            Optional<GitResult<RepositoryInfo>> refused = checkRemote(repository, ORIGIN, false);
            if (refused.isPresent()) {
                return refused.get();
            }
            if (input.unfetched()) {
                // the caller fetches: the clone holds its remote and no reference
                return GitResult.ok(info(repository));
            }
            // JGit 8.0.0 Transport.fetch ends with Repository.autoGC, which by default collects on a thread of its own
            // and takes gc.log.lock before it knows whether there is anything to collect: that thread would work in
            // the directory the publishing move takes away. In the staging directory it runs within the fetch.
            config.setBoolean(ConfigConstants.CONFIG_GC_SECTION, null, ConfigConstants.CONFIG_KEY_AUTODETACH, false);
            config.save();
            return withinDeadline(cloneDeadline, ORIGIN, display(uri), deadline -> {
                FetchResult fetched = git.fetch().setRemote(ORIGIN)
                        .setRecurseSubmodules(FetchRecurseSubmodulesMode.NO)
                        .setTimeout(TRANSPORT_TIMEOUT_SECONDS)
                        .setProgressMonitor(deadline.monitor())
                        .setTransportConfigCallback(guardedTransport(input.credentials(), deadline)).call();
                requireMirroredRefs(fetched);
                linkHead(repository, fetched.getAdvertisedRef(Constants.HEAD));
                // the section holds nothing else in a repository this call created
                config.unsetSection(ConfigConstants.CONFIG_GC_SECTION, null);
                config.save();
                return GitResult.ok(info(repository));
            });
        }
    }

    /** One transfer, run within its deadline. */
    @FunctionalInterface
    private interface Transfer<V> {

        GitResult<V> run(TransferDeadline deadline) throws GitAPIException, IOException, URISyntaxException;
    }

    /**
     * Runs one transfer within a deadline of its own, from here to its end (GDR-CORE-7). A transfer the deadline ends
     * is {@link GitOutcome#UNREACHABLE}, whatever exception JGit made of the end, and also when JGit returned after it
     * was told to cancel; every other failure is mapped by {@link #transportFailure(Exception, String, String)}, and a
     * refusal by the policy or of a capability stays that refusal.
     *
     * @param length   the time the transfer has
     * @param remote   the name of the remote
     * @param target   the remote as a detail names it
     * @param transfer the transfer
     * @return the result of the transfer
     */
    private static <V> GitResult<V> withinDeadline(Duration length, String remote, String target,
            Transfer<V> transfer) {
        TransferDeadline deadline = TransferDeadline.start(length);
        try (deadline) {
            GitResult<V> result = transfer.run(deadline);
            return deadline.cancelled() ? pastDeadline(deadline, target) : result;
        } catch (GitAPIException | IOException | JGitInternalException | URISyntaxException
                | IllegalArgumentException | RemoteRefusedException e) {
            return endedByDeadline(e, deadline) ? pastDeadline(deadline, target)
                    : transportFailure(e, remote, target);
        }
    }

    /** Whether a failure is the end of a transfer at its deadline, and no refusal the transport made before. */
    private static boolean endedByDeadline(Exception failure, TransferDeadline deadline) {
        return deadline.ended() && cause(failure, RemoteRefusedException.class).isEmpty()
                && cause(failure, CapabilityRefusedException.class).isEmpty();
    }

    /**
     * The result of a transfer its deadline ended, logged once. The detail names the remote, without user
     * information, and the deadline.
     */
    private static <V> GitResult<V> pastDeadline(TransferDeadline deadline, String target) {
        LOGGER.warn(WARN.TRANSFER_PAST_DEADLINE, target, deadline.length());
        return GitResult.of(GitOutcome.UNREACHABLE, target + PAST_DEADLINE + deadline.length());
    }

    /**
     * Refuses an existing clone or cache directory that breaks the rule of {@link OwnDirectory}, unless the operations
     * were created with {@link ForeignDirectories#ALLOWED}. The detail names the path the caller gave and the rule, no
     * account.
     *
     * @param directory the directory, existing
     * @return the refusal, or empty when the directory may be used
     * @throws IOException if the owner or the permissions of the directory cannot be read
     */
    private <V> Optional<GitResult<V>> refusedDirectory(Path directory) throws IOException {
        if (foreignDirectories == ForeignDirectories.ALLOWED) {
            return Optional.empty();
        }
        return OwnDirectory.brokenRule(directory, owners)
                .map(rule -> GitResult.of(GitOutcome.REFUSED_BY_POLICY, shown(directory) + rule));
    }

    /**
     * Requires every mirrored reference of a fetch to be written. JGit 8.0.0 {@code FetchProcess} downloads the objects
     * and returns the {@link FetchResult} even when a reference update failed, for example with {@code LOCK_FAILURE}
     * on the packed references lock, so a clone published without that check could lack its references and a retry
     * would open it without fetching again. A remote without references has no updates and is a complete clone.
     *
     * @throws IOException if a reference of the fetch was not written
     */
    private static void requireMirroredRefs(FetchResult fetched) throws IOException {
        for (TrackingRefUpdate update : fetched.getTrackingRefUpdates()) {
            if (notWritten(update).isPresent()) {
                throw new IOException("mirrored reference not written: " + update.getResult());
            }
        }
    }

    /**
     * Checks one reference update of {@link #fetch(FetchInput)} (GDR-CORE-7). JGit 8.0.0 {@code FetchProcess} returns
     * the {@link FetchResult} even when a reference update was not written, so every update is checked:
     * {@code NEW}, {@code FORCED}, {@code FAST_FORWARD} and {@code NO_CHANGE} are written; {@code REJECTED},
     * {@code REJECTED_CURRENT_BRANCH}, {@code REJECTED_MISSING_OBJECT} and {@code REJECTED_OTHER_REASON} end
     * {@link GitOutcome#REJECTED}; {@code LOCK_FAILURE}, {@code IO_FAILURE} and every other result end
     * {@link GitOutcome#FAILED}. The detail names the local reference and the result. An update without a result is
     * {@link GitOutcome#FAILED} as well: JGit 8.0.0 {@code TrackingRefUpdate} holds no result until its command was
     * applied, and nothing says it was written.
     *
     * @return the result of a reference update that was not written, empty when it was written
     */
    static <V> Optional<GitResult<V>> notWritten(TrackingRefUpdate update) {
        var result = update.getResult();
        if (result == null) {
            return Optional.of(GitResult.of(GitOutcome.FAILED, shownRef(update.getLocalName()) + ": no result"));
        }
        String detail = shownRef(update.getLocalName()) + ": " + result;
        return switch (result) {
            case NEW, FORCED, FAST_FORWARD, NO_CHANGE -> Optional.empty();
            case REJECTED, REJECTED_CURRENT_BRANCH, REJECTED_MISSING_OBJECT, REJECTED_OTHER_REASON ->
                Optional.of(GitResult.of(GitOutcome.REJECTED, detail));
            default -> Optional.of(GitResult.of(GitOutcome.FAILED, detail));
        };
    }

    /**
     * Points {@code HEAD} of a new clone at the branch the remote's {@code HEAD} points to, when it advertises one
     * the clone holds.
     * <p>
     * The target is a name the remote sent. It is linked only when it is a valid reference name below {@code refs/}:
     * JGit 8.0.0 {@code RefUpdate.link} throws {@link IllegalArgumentException} for a target outside {@code refs/}
     * and for one {@code Repository.isValidRefName} rejects, and {@code RefDirectory.exactRef} checks
     * no name, so a name with a {@code ..} component would be read as the file it resolves to. Any other target is
     * left out as a branch the clone does not hold is: the mirror fetch writes no reference of such a name either
     * ({@code FetchProcess.expandWildcard} skips it), and {@code HEAD} stays as the repository was created.
     *
     * @param repository the new clone
     * @param remoteHead the {@code HEAD} the remote advertised; {@code null} when it advertised none
     * @throws IOException if the clone cannot be read or {@code HEAD} cannot be written
     */
    static void linkHead(Repository repository, @Nullable Ref remoteHead) throws IOException {
        if (remoteHead == null || !remoteHead.isSymbolic()) {
            return;
        }
        String target = remoteHead.getTarget().getName();
        if (target.startsWith(Constants.R_REFS) && Repository.isValidRefName(target)
                && RepositoryReader.reference(repository, target).orElse(null) != null) {
            repository.updateRef(Constants.HEAD).link(target);
        }
    }

    @Override
    public GitResult<List<GitCommitInfo>> log(Path root, String revision, int maxCount) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(revision, REVISION);
        try (Repository repository = openAt(root); RevWalk walk = RepositoryReader.walk(repository)) {
            GitResult<ObjectId> start = resolveRevision(repository, revision, REVISION);
            if (!start.isOk()) {
                return withoutValue(start);
            }
            ObjectId startId = Objects.requireNonNull(start.value());
            walk.markStart(RepositoryReader.parseCommit(walk, startId));
            int limit = Math.max(1, maxCount);
            var commits = new ArrayList<GitCommitInfo>();
            // RepositoryReader.next (walk.next()), not the iterator: JGit 8.0.0 RevWalk.iterator() reads one commit
            // ahead of the one it returns and rethrows a read failure as the unchecked RevWalkException, so it would
            // read past the limit and let a missing commit there escape
            while (commits.size() < limit) {
                Optional<RevCommit> commit = RepositoryReader.next(walk, startId);
                if (commit.isEmpty()) {
                    break;
                }
                commits.add(toInfo(commit.get()));
            }
            return GitResult.ok(List.copyOf(commits));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, shown(root));
        } catch (IOException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<RefUpdate>> fetch(FetchInput input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        String target = REMOTE_PREFIX + shownRemote(input.remote());
        try (Repository repository = openAt(input.root()); Git git = Git.wrap(repository)) {
            Optional<GitResult<List<RefUpdate>>> refused = checkRemote(repository, input.remote(), false);
            if (refused.isPresent()) {
                return refused.get();
            }
            target = describeRemote(repository, input.remote(), false);
            List<RefSpec> refSpecs = input.refSpecs().stream().map(RefSpec::new).toList();
            var checked = new RemoteConfig(repository.getConfig(), input.remote());
            Optional<GitResult<List<RefUpdate>>> hostile = refusedDestination(checked, refSpecs);
            if (hostile.isPresent()) {
                return hostile.get();
            }
            return withinDeadline(transferDeadline, input.remote(), target, deadline -> fetched(git.fetch()
                    .setRemote(input.remote())
                    .setRefSpecs(refSpecs)
                    .setRemoveDeletedRefs(input.prune())
                    // JGit 8.0.0 FetchCommand fetches submodules of a working tree on demand, each from its own
                    // remote that the policy check above never saw
                    .setRecurseSubmodules(FetchRecurseSubmodulesMode.NO)
                    .setTimeout(TRANSPORT_TIMEOUT_SECONDS)
                    .setProgressMonitor(deadline.monitor())
                    .setTransportConfigCallback(checkedTransport(checked, input.credentials(), deadline))
                    .call()));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, shown(input.root()));
        } catch (IOException | JGitInternalException | URISyntaxException
                | IllegalArgumentException | RemoteRefusedException e) {
            return transportFailure(e, input.remote(), target);
        }
    }

    @Override
    public GitResult<SortedMap<String, String>> advertised(FetchInput input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        String target = REMOTE_PREFIX + shownRemote(input.remote());
        try (Repository repository = openAt(input.root()); Git git = Git.wrap(repository)) {
            Optional<GitResult<SortedMap<String, String>>> refused = checkRemote(repository, input.remote(), false);
            if (refused.isPresent()) {
                return refused.get();
            }
            target = describeRemote(repository, input.remote(), false);
            // no specification of the call: those the remote is configured with, as FetchInput.refSpecs says for a fetch
            List<RefSpec> refSpecs = input.refSpecs().isEmpty()
                    ? new RemoteConfig(repository.getConfig(), input.remote()).getFetchRefSpecs()
                    : input.refSpecs().stream().map(RefSpec::new).toList();
            // JGit 8.0.0 LsRemoteCommand opens the transport of the named remote and reads what it advertises
            // (api/LsRemoteCommand.java, execute); it fetches no object and writes no reference
            return withinDeadline(transferDeadline, input.remote(), target, deadline -> GitResult.ok(
                    asked(git.lsRemote().setRemote(input.remote()).setTimeout(TRANSPORT_TIMEOUT_SECONDS)
                            .setTransportConfigCallback(guardedTransport(input.credentials(), deadline))
                            .callAsMap(), refSpecs)));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, shown(input.root()));
        } catch (IOException | JGitInternalException | URISyntaxException
                | IllegalArgumentException | RemoteRefusedException e) {
            return transportFailure(e, input.remote(), target);
        }
    }

    /**
     * The advertised references a source of the specifications matches and no negative specification excludes, by
     * name, with a valid name and an id.
     */
    private static SortedMap<String, String> asked(Map<String, Ref> advertised, List<RefSpec> refSpecs) {
        SortedMap<String, String> asked = new TreeMap<>();
        advertised.forEach((name, ref) -> {
            @Nullable ObjectId id = ref.getObjectId();
            if (id != null && Repository.isValidRefName(name)
                    && refSpecs.stream().anyMatch(spec -> !spec.isNegative() && spec.matchSource(name))
                    && refSpecs.stream().noneMatch(spec -> spec.isNegative() && spec.matchSource(name))) {
                asked.put(name, id.name());
            }
        });
        return Collections.unmodifiableSortedMap(asked);
    }

    /** The reference updates of a fetch, or the first one that was not written ({@link #notWritten}). */
    private static GitResult<List<RefUpdate>> fetched(FetchResult result) {
        var updates = new ArrayList<RefUpdate>();
        for (TrackingRefUpdate update : result.getTrackingRefUpdates()) {
            Optional<GitResult<List<RefUpdate>>> notWritten = notWritten(update);
            if (notWritten.isPresent()) {
                return notWritten.get();
            }
            updates.add(RefUpdate.builder()
                    .ref(update.getLocalName())
                    .oldId(id(update.getOldObjectId()).orElse(null))
                    .newId(id(update.getNewObjectId()).orElse(null))
                    .status(update.getResult().name().toLowerCase(Locale.ROOT))
                    .build());
        }
        return GitResult.ok(List.copyOf(updates));
    }

    /**
     * Refuses a fetch that would write an explicit destination outside {@code refs/} or of no valid reference name
     * (GDR-CORE-7), before the transport is opened. JGit 8.0.0 {@code FetchProcess} checks a destination only where
     * the remote chooses part of it: {@code expandWildcard} and {@code wantTag} call {@code isValidFetchDestination},
     * while {@code expandSingle} passes the destination of an explicit specification to {@code want} unchecked.
     * Nothing further down checks the name:
     * {@code RefDirectory.fileFor} resolves it as it is, {@code HEAD} below the git directory and every other name
     * below the common directory, so a destination {@code refs/../x} is written as the file {@code x} beside
     * {@code refs}, and the destination {@code HEAD} moves the branch {@code HEAD} points to.
     * <p>
     * The specifications checked are the ones JGit 8.0.0 {@code Transport.fetch} hands to {@code FetchProcess}: the
     * requested ones; for an empty request the remote's configured ones; and for a non-empty request also, per
     * requested source, the first configured one with a destination whose source equals it, the one
     * {@code Transport.fetch} adds. A configured specification that is not handed over is not checked.
     * {@code FetchProcess} then writes a remote reference through the first specification that matches it
     * ({@code expandSingle} and {@code expandWildcard} add it to {@code matched} once), so one that is handed over can
     * still go unused; the guard does not follow that and checks every one handed over. A wildcard
     * specification is left to JGit's own check of each expanded destination, and a specification without a
     * destination writes none. The
     * configured specifications are those of the remote configuration the caller read; the fetch runs on the same
     * ones, because its transport is bound to that configuration ({@link #checkedTransport}).
     *
     * @param checked   the remote's configuration as the caller read it, which the transport of the fetch is bound to
     * @param requested the reference specifications of the input
     * @return the refusal, or empty when every explicit destination is a valid reference name below {@code refs/}
     */
    private static <V> Optional<GitResult<V>> refusedDestination(RemoteConfig checked, List<RefSpec> requested) {
        if (requested.stream().anyMatch(JGitRepositoryOperations::hasHostileDestination)) {
            return Optional.of(GitResult.of(GitOutcome.REFUSED_BY_POLICY, REFUSED_FETCH_DESTINATION));
        }
        List<RefSpec> configured = checked.getFetchRefSpecs();
        Stream<RefSpec> used = requested.isEmpty() ? configured.stream()
                : requested.stream().map(RefSpec::getSource).filter(Objects::nonNull).distinct()
                .flatMap(source -> configured.stream()
                        .filter(spec -> source.equals(spec.getSource()) && spec.getDestination() != null)
                        .limit(1));
        boolean configuredHostile = used.anyMatch(JGitRepositoryOperations::hasHostileDestination);
        return configuredHostile
                ? Optional.of(GitResult.of(GitOutcome.REFUSED_BY_POLICY, "configured " + REFUSED_FETCH_DESTINATION))
                : Optional.empty();
    }

    /**
     * Whether a fetch reference specification names an explicit destination a fetch must not write: one that does not
     * start with {@code refs/} or is no valid reference name, the rule of JGit 8.0.0
     * {@code FetchProcess.isValidFetchDestination}. {@code HEAD} and {@code FETCH_HEAD} are such destinations.
     *
     * @param spec the reference specification
     * @return {@code true} for an explicit destination outside {@code refs/} or of no valid name; {@code false} for a
     *         wildcard specification and for one without a destination
     */
    static boolean hasHostileDestination(RefSpec spec) {
        String destination = spec.getDestination();
        return destination != null && !spec.isWildcard()
                && !(destination.startsWith(Constants.R_REFS) && Repository.isValidRefName(destination));
    }

    @Override
    public GitResult<RefUpdate> push(PushInput input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        if (!isFullRefName(input.remoteRef())) {
            // JGit 8.0.0 Transport.findRemoteRefUpdatesFor completes a destination outside refs/ to a branch name and
            // then looks the lease up under the completed name, so the push would run without its lease
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, REFUSED_REMOTE_REF);
        }
        String target = REMOTE_PREFIX + shownRemote(input.remote());
        try (Repository repository = openAt(input.root()); Git git = Git.wrap(repository)) {
            Optional<GitResult<RefUpdate>> refused = checkRemote(repository, input.remote(), true);
            if (refused.isPresent()) {
                return refused.get();
            }
            target = describeRemote(repository, input.remote(), true);
            if (remoteUris(repository, input.remote(), true).size() > 1) {
                // JGit 8.0.0 PushCommand pushes to every push URL and reports one PushResult each, so destinations
                // could disagree; a push is refused before contact instead
                return GitResult.of(GitOutcome.REFUSED_BY_POLICY, target + ": more than one push destination");
            }
            GitResult<GitIdentity.Lookup> looked = GitIdentity.lookup(repository, input.localRef());
            if (!looked.isOk()) {
                return withoutValue(looked);
            }
            var lookup = Objects.requireNonNull(looked.value());
            Optional<GitResult<RefUpdate>> unsupported = refuseUnsupported(lookup, LOCAL_REF);
            if (unsupported.isPresent()) {
                return unsupported.get();
            }
            Optional<ObjectId> local = pushedObject(repository, lookup);
            if (local.isEmpty()) {
                return GitResult.of(GitOutcome.NOT_FOUND, LOCAL_REF + NOT_FOUND_SUFFIX);
            }
            String expectedRemoteHead = input.expectedRemoteHead();
            if (expectedRemoteHead != null && !ObjectId.isId(expectedRemoteHead)) {
                // JGit 8.0.0 resolves a lease that names nothing to no lease, which would push without one
                return GitResult.of(GitOutcome.NOT_FOUND, EXPECTED_REMOTE_HEAD + NOT_A_FULL_COMMIT_ID);
            }
            // JGit 8.0.0 Transport.findRemoteRefUpdatesFor looks a source up as a reference name first, so the id of
            // a reference is not passed: a reference named like that id would take its place. The full name of the
            // reference is looked up exactly; a full commit id that names no reference is passed as itself.
            String source = lookup.resolution() == GitIdentity.Resolution.REF ? lookup.target().orElseThrow()
                    : local.get().name();
            var command = git.push()
                    .setRemote(input.remote())
                    .setRefSpecs(new RefSpec(source + ":" + input.remoteRef()))
                    .setTimeout(TRANSPORT_TIMEOUT_SECONDS);
            if (expectedRemoteHead != null) {
                command.setRefLeaseSpecs(new RefLeaseSpec(input.remoteRef(), expectedRemoteHead));
            }
            return withinDeadline(transferDeadline, input.remote(), target, deadline -> {
                deadline.push();
                return pushed(command.setProgressMonitor(deadline.monitor())
                        .setTransportConfigCallback(guardedTransport(input.credentials(), deadline)).call(), input);
            });
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, shown(input.root()));
        } catch (IOException | JGitInternalException | URISyntaxException
                | IllegalArgumentException | RemoteRefusedException e) {
            return transportFailure(e, input.remote(), target);
        }
    }

    /** The result of the one reference update of a push, as the remote reported it. */
    private static GitResult<RefUpdate> pushed(Iterable<PushResult> results, PushInput input) {
        for (PushResult result : results) {
            RemoteRefUpdate update = result.getRemoteUpdate(input.remoteRef());
            if (update != null) {
                return toPushResult(update, result.getAdvertisedRef(input.remoteRef()), input.expectedRemoteHead());
            }
        }
        return GitResult.of(GitOutcome.FAILED, "remoteRef: no update reported");
    }

    /**
     * Whether a name is a valid reference name below {@code refs/}, the rule of JGit 8.0.0
     * {@code FetchProcess.isValidFetchDestination} that {@link #hasHostileDestination(RefSpec)} applies to the
     * destination of a fetch.
     *
     * @param name the name
     * @return whether the name starts with {@code refs/} and is a valid reference name
     */
    static boolean isFullRefName(String name) {
        return name.startsWith(Constants.R_REFS) && Repository.isValidRefName(name);
    }

    @Override
    public GitResult<Path> initCache(Path cache) {
        Objects.requireNonNull(cache, "cache");
        try {
            // a directory this call creates is its owner's alone from the start; one another call created first is
            // an existing one
            boolean existed = Files.exists(cache) || !OwnDirectory.create(cache);
            if (existed && Files.isDirectory(cache)) {
                // an empty one as well: the cache created in it would be refused by the next call
                Optional<GitResult<Path>> foreign = refusedDirectory(cache);
                if (foreign.isPresent()) {
                    return foreign.get();
                }
            }
            if (existed && !isEmptyDirectory(cache)) {
                return existingCache(cache);
            }
            createRepository(cache.toFile(), true, null).close();
            return GitResult.ok(cache.toRealPath());
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, shown(cache));
        } catch (CapabilityRefusedException e) {
            return refusedCapability(e);
        } catch (InvalidRefNameException | IOException | JGitInternalException | IllegalArgumentException e) {
            // JGit 8.0.0 Config throws IllegalArgumentException for a value outside its type or range
            return failure(e);
        }
    }

    private GitResult<Path> existingCache(Path cache) throws IOException {
        try (Repository repository = openGitDir(cache)) {
            return repository.isBare() ? GitResult.ok(cache.toRealPath())
                    : GitResult.of(GitOutcome.NOT_A_REPOSITORY, cache + NO_BARE_REPOSITORY);
        }
    }

    @Override
    public GitResult<String> fetchCommit(GitFetchCommitInput input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        URIish uri;
        try {
            // user information in the URL is removed before the transport sees it: the fetch is anonymous, or it
            // sends the credentials of the input and no other
            uri = new URIish(input.url()).setUser(null).setPass(null);
        } catch (URISyntaxException | IllegalArgumentException _) {
            // a port beyond int range is a NumberFormatException of JGit 8.0.0 URIish, see cloneIfMissing
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, NOT_A_URL_DETAIL);
        }
        if (input.credentials() != null && !HTTPS.equals(uri.getScheme())) {
            // before the policy: credentials never leave for a URL that is not https, whatever the policy admits
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, CREDENTIALS_HTTPS_ONLY);
        }
        if (!input.policy().permits(uri)) {
            return refusedRemote(uri);
        }
        if (!ObjectId.isId(input.commit())) {
            return GitResult.of(GitOutcome.NOT_FOUND, COMMIT + NOT_A_FULL_COMMIT_ID);
        }
        var commit = ObjectId.fromString(input.commit());
        try {
            if (Files.isDirectory(input.cache())) {
                Optional<GitResult<String>> foreign = refusedDirectory(input.cache());
                if (foreign.isPresent()) {
                    return foreign.get();
                }
            }
            return fetchIntoCache(input, uri, commit);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, shown(input.cache()));
        } catch (CapabilityRefusedException e) {
            return refusedCapability(e);
        } catch (RemoteRefusedException e) {
            return refused(e);
        } catch (TransportException e) {
            return unservedOrFailed(e, uri, commit);
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            // JGit 8.0.0 Config throws IllegalArgumentException for a value outside its type or range
            return transportFailure(e, display(uri), display(uri));
        }
    }

    /**
     * Answers a commit from the cache, or fetches and pins it.
     *
     * @throws RemoteRefusedException if the transport is outside the policy or its URL carries user information
     * @throws IOException            if the cache cannot be read or written, or the transfer failed
     */
    private GitResult<String> fetchIntoCache(GitFetchCommitInput input, URIish uri, ObjectId commit)
            throws IOException {
        try (Repository repository = openCache(input.cache())) {
            if (!repository.isBare()) {
                return noBareCache(input.cache());
            }
            // read first, also without a pin: a cached commit JGit cannot parse is a failure and is not fetched over
            if (holdsReadableCommit(repository, commit) && isPinned(repository, commit)) {
                // the pin is the sign of a complete fetch
                return GitResult.ok(commit.name());
            }
            // without the pin the commit is fetched, also when its object is there: a transfer that ended early
            // leaves the commit without all of its trees and blobs. JGit 8.0.0 FetchProcess walks the graph of a
            // wanted object it holds (askForIsComplete) and downloads only when something is missing. That walk
            // parses the objects of the cache outside the one reader, so it runs as a read of it: an ancestor or a
            // tree JGit cannot parse is the CorruptObjectException that ends the call as FAILED
            Optional<GitResult<String>> ended = fetchWithinDeadline(repository, uri, commit, input);
            if (ended.isPresent()) {
                // without the pin: the commit is fetched again by the next call
                return ended.get();
            }
            if (!isCommit(repository, commit)) {
                return GitResult.of(GitOutcome.UNSERVED, display(uri) + " did not serve " + commit.name());
            }
            pin(repository, commit);
            return GitResult.ok(commit.name());
        }
    }

    /**
     * Fetches one commit within the deadline of a transfer (GDR-CORE-8).
     *
     * @return the result of a transfer the deadline ended, empty for a transfer that ended itself
     * @throws RemoteRefusedException if the transport is outside the policy or its URL carries user information
     * @throws IOException            if the transfer failed for another reason than its deadline
     */
    private Optional<GitResult<String>> fetchWithinDeadline(Repository repository, URIish uri, ObjectId commit,
            GitFetchCommitInput input) throws IOException {
        TransferDeadline deadline = TransferDeadline.start(transferDeadline);
        try (deadline) {
            RepositoryReader.read(commit, OBJECT, () -> {
                fetchOverTransport(repository, uri, commit, input, deadline);
                return commit;
            });
        } catch (IOException | JGitInternalException e) {
            if (endedByDeadline(e, deadline)) {
                return Optional.of(pastDeadline(deadline, display(uri)));
            }
            throw e;
        }
        return deadline.cancelled() ? Optional.of(pastDeadline(deadline, display(uri))) : Optional.empty();
    }

    /**
     * Whether the cache holds the commit, parsed through the one reader: a cached commit JGit cannot parse is the
     * {@link CorruptObjectException} the caller maps to {@link GitOutcome#FAILED}, with and without its pin, before a
     * transport is opened. JGit 8.0.0 {@code FetchProcess.askForIsComplete} parses a wanted object the repository
     * holds itself, outside the reader.
     */
    private static boolean holdsReadableCommit(Repository repository, ObjectId commit) throws IOException {
        if (!isCommit(repository, commit)) {
            return false;
        }
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RepositoryReader.parseCommit(walk, commit);
        }
        return true;
    }

    /**
     * Whether {@code refs/pinned/<id>} points at the commit itself: the sign that a fetch of the commit completed,
     * since {@link #pin} writes it only after the fetch returned. A symbolic reference of that name, which the
     * operations never write, is no pin.
     */
    private static boolean isPinned(Repository repository, ObjectId commit) throws IOException {
        @Nullable Ref pin = RepositoryReader.reference(repository, PINNED_REFS + commit.name()).orElse(null);
        return pin != null && !pin.isSymbolic() && commit.equals(pin.getObjectId());
    }

    /**
     * Fetches one commit over a transport that carries exactly the credentials of the input, none for an anonymous
     * fetch. A transport whose own URL carries user information, which a rewrite of the configuration can add to the
     * URL of the input, is refused before it connects ({@link #guardedTransport}).
     *
     * @throws NotSupportedException  as {@code Transport.open} and {@code Transport.fetch}
     * @throws TransportException     as {@code Transport.open} and {@code Transport.fetch}
     * @throws RemoteRefusedException if the transport is outside the policy or its URL carries user information
     */
    private static void fetchOverTransport(Repository repository, URIish uri, ObjectId commit,
            GitFetchCommitInput input, TransferDeadline deadline) throws NotSupportedException, TransportException {
        try (Transport transport = Transport.open(repository, uri)) {
            // JGit 8.0.0 Transport starts with CredentialsProvider.getDefault(), the process-wide provider: the
            // guard sets exactly the credentials of the input, none for an anonymous fetch
            guardedTransport(input.policy(), input.credentials(), deadline).configure(transport);
            transport.setTimeout(TRANSPORT_TIMEOUT_SECONDS);
            transport.setTagOpt(TagOpt.NO_TAGS);
            transport.setCheckFetchedObjects(true);
            transport.fetch(deadline.monitor(),
                    List.of(new RefSpec("+" + commit.name() + ":" + PINNED_REFS + commit.name())));
        }
    }

    /**
     * Maps a transport failure of {@code fetchCommit}: a remote that answered by refusing the wanted commit is
     * {@link GitOutcome#UNSERVED}, unless the failure is the refusal of a destination by the policy, and every other
     * failure is mapped by {@link #transportFailure(Exception, String, String)}.
     */
    private static GitResult<String> unservedOrFailed(TransportException failure, URIish uri, ObjectId commit) {
        boolean unserved = cause(failure, RemoteRefusedException.class).isEmpty()
                && isUnservedWant(failure.getMessage());
        return unserved ? GitResult.of(GitOutcome.UNSERVED, display(uri) + " did not serve " + commit.name())
                : transportFailure(failure, display(uri), display(uri));
    }

    @Override
    public GitResult<byte[]> readFile(ReadFileInput input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        if (!ObjectId.isId(input.commit())) {
            return GitResult.of(GitOutcome.NOT_FOUND, COMMIT + NOT_A_FULL_COMMIT_ID);
        }
        if (!RepositoryReader.isRepositoryPath(input.path())) {
            // before the repository is opened, so that no failure of the repository reads as an invalid path
            return GitResult.of(GitOutcome.NOT_FOUND, NOT_A_VALID_PATH);
        }
        var commitId = ObjectId.fromString(input.commit());
        // any git directory is read, bare or not: the read opens no working tree, and openCache opens none either
        try (Repository repository = openCache(input.cache()); RevWalk walk = RepositoryReader.walk(repository)) {
            if (!isCommit(repository, commitId)) {
                return GitResult.of(GitOutcome.NOT_FOUND, "commit " + commitId.name() + " is not in the repository");
            }
            RevCommit commit = RepositoryReader.parseCommit(walk, commitId);
            ObjectReader objects = walk.getObjectReader();
            boolean isFile = RepositoryReader.findMode(objects, input.path(), commit.getTree())
                    .filter(mode -> (mode.getBits() & FileMode.TYPE_MASK) == FileMode.TYPE_FILE).isPresent();
            Optional<ObjectId> blob = isFile
                    ? RepositoryReader.findObjectId(objects, input.path(), commit.getTree())
                    : Optional.empty();
            if (blob.isEmpty()) {
                return GitResult.of(GitOutcome.PATH_NOT_FOUND, "path: no file at " + commitId.name());
            }
            return readBlob(objects, blob.get());
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, shown(input.cache()));
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            // the path was checked, so an IllegalArgumentException is JGit 8.0.0 Config refusing a value of the
            // configuration, or BaseRepositoryBuilder.loadConfig a config file it cannot parse
            return failure(e);
        }
    }

    /**
     * Reads a blob of at most {@link #READ_FILE_LIMIT_BYTES} through
     * {@link RepositoryReader#readBlob(ObjectReader, org.eclipse.jgit.lib.AnyObjectId, int)}, which asks the size
     * before it opens the blob, so a blob above the limit is never opened.
     *
     * @return the content, or {@link GitOutcome#REFUSED_BY_POLICY} for a blob above the limit
     * @throws CorruptObjectException if JGit cannot read the blob in one piece
     * @throws IOException            if the blob is missing or cannot be read
     */
    private static GitResult<byte[]> readBlob(ObjectReader objects, ObjectId blobId) throws IOException {
        return RepositoryReader.readBlob(objects, blobId, Math.toIntExact(READ_FILE_LIMIT_BYTES))
                .map(GitResult::ok)
                .orElseGet(() -> GitResult.of(GitOutcome.REFUSED_BY_POLICY, LARGER_THAN_LIMIT));
    }

    /**
     * Points {@code refs/pinned/<id>} at a fetched commit, so it stays reachable. JGit 8.0.0 ignores the destination
     * of a fetch reference specification whose source is an object id ({@code FetchProcess.expandSingle} only wants
     * the object), so the reference is written here. The reference is written without being dereferenced
     * ({@code updateRef(name, true)}), so a symbolic {@code refs/pinned/<id>} in a cache something else modified is
     * replaced by the pin and never moves the branch it points to. The update parses the commit, and the one the
     * reference stands on, through {@link RepositoryReader#update}, so a commit JGit cannot parse is the
     * {@link CorruptObjectException} the caller maps to {@link GitOutcome#FAILED}.
     */
    private static void pin(Repository repository, ObjectId commit) throws IOException {
        var update = repository.updateRef(PINNED_REFS + commit.name(), true);
        update.setNewObjectId(commit);
        update.setForceUpdate(true);
        var result = RepositoryReader.update(repository, update);
        if (result != org.eclipse.jgit.lib.RefUpdate.Result.NEW && result != org.eclipse.jgit.lib.RefUpdate.Result.FORCED
                && result != org.eclipse.jgit.lib.RefUpdate.Result.NO_CHANGE) {
            throw new IOException("pinned reference not written: " + result);
        }
    }

    /**
     * Opens a cache repository as its configuration describes it. JGit 8.0.0 {@code BaseRepositoryBuilder.setBare()}
     * would override {@code core.bare} and open the git directory of a working tree as bare, so the caller checks
     * {@link Repository#isBare()} instead.
     */
    private Repository openCache(Path cache) throws IOException {
        return new FileRepositoryBuilder().setFS(fs).setMustExist(true).setGitDir(cache.toFile()).build();
    }

    private static <V> GitResult<V> noBareCache(Path cache) {
        return GitResult.of(GitOutcome.NOT_A_REPOSITORY, cache + NO_BARE_REPOSITORY);
    }

    /**
     * Whether the repository holds the object and it is a commit. A type probe only: the commit is not parsed and its
     * size is not checked. The probe opens the object through {@link RepositoryReader#read}, so an unchecked JGit read
     * failure of the open is the {@link CorruptObjectException} of the one reader, which every caller maps to
     * {@link GitOutcome#FAILED} like any other {@link IOException}.
     *
     * @return {@code true} if the object is present and a commit
     * @throws CorruptObjectException if JGit fails unchecked on opening the object
     * @throws IOException            if the object cannot be read
     */
    static boolean isCommit(Repository repository, ObjectId id) throws IOException {
        if (!repository.getObjectDatabase().has(id)) {
            return false;
        }
        return RepositoryReader.read(id, OBJECT, () -> repository.open(id).getType()) == Constants.OBJ_COMMIT;
    }

    /**
     * Recognises the closed set of messages by which a remote that answered refuses to serve a wanted object; the test
     * ignores case. A transport failure with any other message is {@link GitOutcome#UNREACHABLE}.
     * <ul>
     * <li>{@code not our ref}: the wording of git's {@code upload-pack}, which GitHub and GitLab run, for a want it
     * does not advertise or no longer has, e.g. {@code upload-pack: not our ref <sha>} or
     * {@code remote error: upload-pack: not our ref <sha>}.</li>
     * <li>{@code want <object id> not valid}: the wording of JGit's {@code UploadPack}.</li>
     * <li>{@code want <object id> not found}: a want the remote reports as absent.</li>
     * </ul>
     *
     * @param message the message of a transport failure; {@code null} if it has none
     * @return {@code true} if the message is one of the set
     */
    static boolean isUnservedWant(@Nullable String message) {
        if (message == null) {
            return false;
        }
        return message.toLowerCase(Locale.ROOT).contains(NOT_OUR_REF) || WANT_REFUSED.matcher(message).find();
    }

    /**
     * Refuses a revision that is no supported identity (GDR-CORE-11): an ambiguous one with its candidates, an
     * abbreviated commit id, and everything else that is neither exactly one reference nor a full commit id, a
     * revision expression included. The detail names the field and the reason, never the caller's value (GDR-NFR-3);
     * the candidates of an ambiguity are references of the repository.
     *
     * @param field the name of the input field that carries the revision
     * @return the refusal, or empty when the revision may be resolved
     */
    static <V> Optional<GitResult<V>> refuseUnsupported(GitIdentity.Lookup lookup, String field) {
        if (GitIdentity.isAmbiguous(lookup.resolution())) {
            return Optional.of(GitResult.of(GitOutcome.AMBIGUOUS,
                    field + " names " + String.join(", ", lookup.candidates())));
        }
        if (lookup.resolution() == GitIdentity.Resolution.ABBREVIATED_COMMIT_ID) {
            return Optional.of(GitResult.of(GitOutcome.NOT_FOUND, field + ": " + ABBREVIATED_COMMIT_ID));
        }
        if (!lookup.isSupported()) {
            return Optional.of(GitResult.of(GitOutcome.NOT_FOUND, field + NOT_FOUND_SUFFIX));
        }
        return Optional.empty();
    }

    /**
     * Resolves a supported identity to its commit. A full commit id whose object is absent from the repository is not
     * found ({@link MissingObjectException}). The selected object, and a tag on the way to its commit, is parsed
     * through {@link RepositoryReader#parseCommit} on a walk of the reader, which peels as JGit 8.0.0
     * {@code Repository.resolve("<id>^{commit}")} does, so a commit JGit cannot parse is a
     * {@link org.eclipse.jgit.errors.CorruptObjectException}, also in a repository whose commit-graph file lists it:
     * {@code Repository.resolve} opens a walk of its own, which would answer such a commit from the file.
     *
     * @return the commit, or empty when the identity names no commit of the repository
     * @throws org.eclipse.jgit.errors.CorruptObjectException if JGit cannot parse an object of the resolution, with the
     *                                                        JGit exception as its cause
     * @throws IOException                                    for another failure to read the repository
     */
    static Optional<ObjectId> resolveCommit(Repository repository, GitIdentity.Lookup lookup)
            throws IOException {
        Optional<ObjectId> selected = selectedObject(repository, lookup);
        if (selected.isEmpty()) {
            return Optional.empty();
        }
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return Optional.of(RepositoryReader.parseCommit(walk, selected.get()).copy());
        } catch (MissingObjectException _) {
            return Optional.empty();
        }
    }

    /**
     * Reads the object a supported identity selects. A reference is read by its exact full name, never searched: a
     * reference that no longer exists is not replaced by a prefixed one, such as {@code refs/tags/refs/heads/main} for
     * {@code refs/heads/main} (JGit 8.0.0 {@code Repository.resolve} of a name goes through {@code findRef}, which
     * searches prefixes). A full commit id selects itself.
     *
     * @return the object id, empty when the reference no longer exists
     */
    private static Optional<ObjectId> selectedObject(Repository repository, GitIdentity.Lookup lookup)
            throws IOException {
        String target = lookup.target().orElseThrow();
        if (lookup.resolution() != GitIdentity.Resolution.REF) {
            return Optional.of(ObjectId.fromString(target));
        }
        @Nullable Ref ref = RepositoryReader.reference(repository, target).orElse(null);
        return ref == null ? Optional.empty() : Optional.ofNullable(ref.getObjectId());
    }

    /**
     * The object {@code push} sends: the one the identity selects, present in the repository, and a commit when the
     * caller gave a bare id, since the API accepts a reference or a full commit id only. A reference keeps the object
     * it names, an annotated tag included.
     *
     * @return the object id, empty when it is absent or a raw id names no commit
     */
    private static Optional<ObjectId> pushedObject(Repository repository, GitIdentity.Lookup lookup)
            throws IOException {
        Optional<ObjectId> selected = selectedObject(repository, lookup);
        if (selected.isEmpty() || !repository.getObjectDatabase().has(selected.get())) {
            return Optional.empty();
        }
        boolean rawId = lookup.resolution() == GitIdentity.Resolution.FULL_COMMIT_ID;
        return rawId && !isCommit(repository, selected.get()) ? Optional.empty() : selected;
    }

    /**
     * Whether the message of a refused update is one of the wordings of a lost race on the remote reference
     * ({@link #LOST_RACE_MESSAGES}), compared whole and with its case.
     */
    private static boolean lostRace(@Nullable String message) {
        return message != null && LOST_RACE_MESSAGES.contains(message);
    }

    /**
     * Maps the update of the pushed reference to the result.
     * <p>
     * JGit 8.0.0 {@code PushProcess} reports {@code UP_TO_DATE} as soon as the advertised id equals the new id, before
     * it compares the lease and before it sets the expected old id. An up-to-date update is therefore checked here
     * against the lease, from the advertised reference of the same push, and its old id is the advertised id: the
     * reference existed and was not created.
     * <p>
     * A leased update the remote refuses with {@link #REMOTE_LOCK_FAILURE} lost a race on the remote reference: the
     * lease held when the advertisement was read, and the reference moved, or another writer held its lock, before the
     * remote updated it. JGit 8.0.0 {@code ReceivePack} updates the reference against the advertised id, which equals
     * the lease, and answers both cases, a {@code LOCK_FAILURE} of {@code RefUpdate}, with {@code ng <ref> failed to
     * lock}; {@code BasePackPushConnection.readStatusReport} turns every {@code ng} into {@code REJECTED_OTHER_REASON}
     * with that text as the message. A native Git remote words the same lost race as {@link #REMOTE_STALE_OLD_VALUE}:
     * its {@code receive-pack} updates the reference expecting the old id the push sent and, when the reference no
     * longer holds it, answers {@code ng <ref> incorrect old value provided} (observed with Git 2.56.1, the files
     * backend; the ids reach the client only as a sideband error line). Native Git words other lost races, and the
     * same race in other versions and backends, as {@link #REMOTE_FAILED_TO_UPDATE_REF} (Git 2.49.0),
     * {@link #REMOTE_FAILED_TO_UPDATE_REFS} (Git 2.56.1, the reftable backend's stack held by another writer),
     * {@link #REMOTE_REFERENCE_EXISTS} (Git 2.56.1, a reference lock held by another writer on the files backend, or a
     * reference created meanwhile) and {@link #REMOTE_REFERENCE_MISSING} (Git 2.56.1, a reference deleted meanwhile);
     * their sources are named at each constant. Every message of {@link #LOST_RACE_MESSAGES} is compared whole, as
     * {@code getMessage()} returns it. Such an update is {@link GitOutcome#LEASE_REFUSED}, like a lease the
     * advertisement already refused; every other refusal, among them a protected branch, a refusing hook, a push that is
     * no fast-forward and a refused delete, stays {@link GitOutcome#REJECTED}, and so does every one of these messages on
     * a plain push, which carries no lease. The text cannot tell a stale lock left by an ended writer from a live one, so
     * a stale lock on the remote is {@link GitOutcome#LEASE_REFUSED} as well.
     *
     * @param update             the update of the pushed reference
     * @param advertised         the remote reference the push saw; {@code null} if the remote had none
     * @param expectedRemoteHead the lease; {@code null} for a plain push
     */
    private static GitResult<RefUpdate> toPushResult(RemoteRefUpdate update, @Nullable Ref advertised,
            @Nullable String expectedRemoteHead) {
        String status = update.getStatus().name().toLowerCase(Locale.ROOT);
        String remoteRef = shownRef(update.getRemoteName());
        boolean upToDate = update.getStatus() == RemoteRefUpdate.Status.UP_TO_DATE;
        Optional<String> advertisedId = advertised == null ? Optional.empty() : id(advertised.getObjectId());
        if (upToDate && expectedRemoteHead != null
                && !advertisedId.map(expectedRemoteHead::equalsIgnoreCase).orElse(false)) {
            return GitResult.of(GitOutcome.LEASE_REFUSED, remoteRef);
        }
        Optional<String> oldId = upToDate ? advertisedId.or(() -> id(update.getNewObjectId()))
                : id(update.getExpectedOldObjectId());
        var ref = RefUpdate.builder()
                .ref(update.getRemoteName())
                .oldId(oldId.orElse(null))
                .newId(id(update.getNewObjectId()).orElse(null))
                .status(status)
                .build();
        return switch (update.getStatus()) {
            case OK, UP_TO_DATE -> GitResult.ok(ref);
            case REJECTED_OTHER_REASON -> expectedRemoteHead != null && lostRace(update.getMessage())
                    ? GitResult.of(GitOutcome.LEASE_REFUSED, remoteRef)
                    : GitResult.of(GitOutcome.REJECTED, remoteRef + ": " + status);
            case REJECTED_NONFASTFORWARD, REJECTED_NODELETE ->
                GitResult.of(GitOutcome.REJECTED, remoteRef + ": " + status);
            case REJECTED_REMOTE_CHANGED -> GitResult.of(GitOutcome.LEASE_REFUSED, remoteRef);
            default -> GitResult.of(GitOutcome.FAILED, remoteRef + ": " + status);
        };
    }

    /**
     * Checks every effective URL of a remote against the policy, before anything is sent.
     *
     * @return the refusal, or empty when the remote may be contacted
     */
    private <V> Optional<GitResult<V>> checkRemote(Repository repository, String remote, boolean push)
            throws URISyntaxException {
        List<URIish> uris = remoteUris(repository, remote, push);
        if (uris.isEmpty()) {
            return Optional.of(GitResult.of(GitOutcome.NOT_FOUND, REMOTE_PREFIX + shownRemote(remote)));
        }
        for (URIish uri : uris) {
            if (!remotePolicy.permits(uri)) {
                return Optional.of(refusedRemote(uri));
            }
        }
        return Optional.empty();
    }

    /** The effective URLs of a remote, after {@code insteadOf} rewriting. */
    private static List<URIish> remoteUris(Repository repository, String remote, boolean push)
            throws URISyntaxException {
        var config = new RemoteConfig(repository.getConfig(), remote);
        return push && !config.getPushURIs().isEmpty() ? config.getPushURIs() : config.getURIs();
    }

    private static String describeRemote(Repository repository, String remote, boolean push)
            throws URISyntaxException {
        return REMOTE_PREFIX + shownRemote(remote) + " ("
                + remoteUris(repository, remote, push).stream().map(JGitRepositoryOperations::display)
                .collect(Collectors.joining(", "))
                + ")";
    }

    private static <V> GitResult<V> refusedRemote(URIish uri) {
        String shown = display(uri);
        LOGGER.warn(WARN.REMOTE_REFUSED, shown);
        return GitResult.of(GitOutcome.REFUSED_BY_POLICY, REMOTE_PREFIX + shown + " is outside the remote policy");
    }

    private static <V> GitResult<V> refusedCapability(CapabilityRefusedException refusal) {
        LOGGER.warn(WARN.CAPABILITY_REFUSED, refusal.getReason());
        return GitResult.of(GitOutcome.REFUSED_BY_POLICY, refusal.getReason());
    }

    /**
     * Maps the failure of a transport operation to its outcome. The detail names the remote and the failure class
     * only, never the failure's message, which may carry user information or a credential.
     */
    private static <V> GitResult<V> transportFailure(Exception failure, String remote, String target) {
        Optional<RemoteRefusedException> refusedDestination = cause(failure, RemoteRefusedException.class);
        if (refusedDestination.isPresent()) {
            return refused(refusedDestination.get());
        }
        Optional<CapabilityRefusedException> refusal = cause(failure, CapabilityRefusedException.class);
        if (refusal.isPresent()) {
            return refusedCapability(refusal.get());
        }
        if (failure instanceof URISyntaxException) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY,
                    REMOTE_PREFIX + shownRemote(remote) + " has no valid URL");
        }
        if (cause(failure, NoRemoteRepositoryException.class).isPresent()) {
            return GitResult.of(GitOutcome.UNREACHABLE, target + ": no repository");
        }
        if (failure instanceof InvalidRemoteException) {
            return GitResult.of(GitOutcome.NOT_FOUND, REMOTE_PREFIX + shownRemote(remote));
        }
        if (failure instanceof org.eclipse.jgit.api.errors.TransportException
                || cause(failure, TransportException.class).isPresent()) {
            GitOutcome outcome = TransportFailures.classify(failure);
            return GitResult.of(outcome, target + ": " + (outcome == GitOutcome.CREDENTIALS_INVALID
                    ? "authentication refused" : "transport failed"));
        }
        return GitResult.of(GitOutcome.FAILED, target + ": " + failureName(failure));
    }

    private static <T extends Throwable> Optional<T> cause(Throwable failure, Class<T> type) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return Optional.of(type.cast(current));
            }
        }
        return Optional.empty();
    }

    /**
     * Opens the repository at {@code root} or the one around it, for {@link #open(Path)} only: as
     * {@link #openAt(Path)}, otherwise the repository found by walking up from {@code root}.
     */
    private Repository openRepository(Path root) throws IOException {
        if (isRepositoryRoot(root)) {
            return openAt(root);
        }
        var builder = new FileRepositoryBuilder().setFS(fs).setMustExist(true);
        builder.findGitDir(root.toFile());
        if (builder.getGitDir() == null) {
            throw new RepositoryNotFoundException(root.toFile());
        }
        return builder.build();
    }

    /**
     * Opens the repository at {@code root} itself: the working tree containing a {@code .git} entry, or the repository
     * whose git directory {@code root} is. A path that is neither is no repository, also below a working tree. An
     * operation that reads, fetches or pushes never acts on a repository the caller did not name.
     */
    private Repository openAt(Path root) throws IOException {
        if (!isRepositoryRoot(root)) {
            throw new RepositoryNotFoundException(root.toFile());
        }
        return Files.exists(root.resolve(Constants.DOT_GIT))
                ? new FileRepositoryBuilder().setFS(fs).setMustExist(true).setWorkTree(root.toFile()).build()
                : openGitDir(root);
    }

    private boolean isRepositoryRoot(Path root) {
        return Files.exists(root.resolve(Constants.DOT_GIT))
                || RepositoryCache.FileKey.isGitRepository(root.toFile(), fs);
    }

    private Repository openGitDir(Path gitDir) throws IOException {
        return new FileRepositoryBuilder().setFS(fs).setMustExist(true).setGitDir(gitDir.toFile()).build();
    }

    private static RepositoryInfo info(Repository repository) throws IOException {
        Path gitDir = repository.getDirectory().toPath().toRealPath();
        Path commonDir = repository.getCommonDirectory().toPath().toRealPath();
        Ref head = repository.exactRef(Constants.HEAD);
        Optional<String> branch = head != null && head.isSymbolic()
                ? Optional.of(Repository.shortenRefName(head.getTarget().getName()))
                : Optional.empty();
        // the commit of the same HEAD observation as the branch; null on an unborn branch
        Optional<String> id = head == null ? Optional.empty() : id(head.getObjectId());
        return RepositoryInfo.builder()
                .worktreeRoot(repository.isBare() ? null : repository.getWorkTree().toPath().toRealPath())
                .gitDir(gitDir)
                .commonDir(commonDir)
                .head(id.orElse(null))
                .branch(branch.orElse(null))
                .linked(!gitDir.equals(commonDir))
                .build();
    }

    /**
     * Resolves the revision of a read to its commit (GDR-CORE-11), the one resolution {@code log},
     * {@link RepositoryReader#snapshot(Repository, String)} and
     * {@link RepositoryReader#history(Repository, String, String, int)} share: the revision is classified by
     * {@link GitIdentity#lookup(Repository, String)}, refused by {@link #refuseUnsupported(GitIdentity.Lookup, String)}
     * when it is no supported identity, and resolved by {@link #resolveCommit(Repository, GitIdentity.Lookup)}, an
     * annotated tag peeled to its commit. A full commit id that reaches another commit, such as the id of an annotated
     * tag, is a pin that does not hold.
     *
     * @param repository the repository
     * @param revision   a reference, short or full name, or a full commit id
     * @param field      the name of the input field that carries the revision
     * @return {@link GitOutcome#OK} with the commit; {@link GitOutcome#AMBIGUOUS}, {@link GitOutcome#NOT_FOUND} or
     *         {@link GitOutcome#IDENTITY_MISMATCH} with a detail naming the field; {@link GitOutcome#FAILED} when
     *         {@link GitIdentity#lookup(Repository, String)} could not read the repository
     * @throws IOException if the repository cannot be read while the identity is resolved to its commit
     */
    static GitResult<ObjectId> resolveRevision(Repository repository, String revision, String field)
            throws IOException {
        GitResult<GitIdentity.Lookup> looked = GitIdentity.lookup(repository, revision);
        if (!looked.isOk()) {
            return withoutValue(looked);
        }
        var lookup = Objects.requireNonNull(looked.value());
        Optional<GitResult<ObjectId>> refused = refuseUnsupported(lookup, field);
        if (refused.isPresent()) {
            return refused.get();
        }
        Optional<ObjectId> resolved = resolveCommit(repository, lookup);
        if (resolved.isEmpty()) {
            return GitResult.of(GitOutcome.NOT_FOUND, field + NOT_FOUND_SUFFIX);
        }
        ObjectId commit = resolved.get();
        if (lookup.resolution() == GitIdentity.Resolution.FULL_COMMIT_ID
                && !commit.name().equalsIgnoreCase(revision)) {
            return GitResult.of(GitOutcome.IDENTITY_MISMATCH, "the pin " + revision + " reached " + commit.name());
        }
        return GitResult.ok(commit);
    }

    /**
     * Carries a non-success over to a result of another value type; a non-success carries no value (GDR-GEN-3).
     *
     * @param nonSuccess the result that did not succeed
     * @param <V>        the value type of the new result
     * @return a result with the same outcome and detail
     * @throws IllegalArgumentException if {@code nonSuccess} is a success
     */
    static <V> GitResult<V> withoutValue(GitResult<?> nonSuccess) {
        return GitResult.of(nonSuccess.outcome(), Objects.requireNonNull(nonSuccess.detail(), "detail"));
    }

    /**
     * Parses a commit by its full id; empty when the id names no commit of the repository.
     * <p>
     * The object is parsed as it is ({@code RevWalk.parseAny}) and must be a commit itself: JGit 8.0.0
     * {@code RevWalk.parseCommit} peels an annotated tag to the commit it points at, so a caller that must act on the
     * addressed commit alone would act on the tagged commit. The object is read through
     * {@link RepositoryReader#parseAny}, so a commit JGit cannot parse is a {@link CorruptObjectException}.
     *
     * @param walk the walk that parses the object
     * @param id   the full id of the object
     * @return the commit, or empty when the object is missing or no commit
     * @throws CorruptObjectException if JGit cannot parse the commit, with the JGit exception as its cause
     * @throws IOException            if the repository cannot be read
     */
    static Optional<RevCommit> parseCommit(RevWalk walk, String id) throws IOException {
        try {
            return RepositoryReader.parseAny(walk, ObjectId.fromString(id)) instanceof RevCommit commit
                    ? Optional.of(commit) : Optional.empty();
        } catch (MissingObjectException | IncorrectObjectTypeException _) {
            return Optional.empty();
        }
    }

    /**
     * Converts a parsed commit into its description. Both identities are read through
     * {@link RepositoryReader#author(RevCommit)} and {@link RepositoryReader#committer(RevCommit)}.
     *
     * @param commit the commit, with its headers parsed
     * @return the id, the parents, author and committer with their times, and the full message
     * @throws CorruptObjectException if the commit has no author or committer line JGit 8.0.0 can read, or one whose
     *                                time lies outside the range of {@link java.time.Instant}
     */
    static GitCommitInfo toInfo(RevCommit commit) throws CorruptObjectException {
        var parents = Arrays.stream(commit.getParents()).map(RevCommit::name).toList();
        PersonIdent author = RepositoryReader.author(commit);
        PersonIdent committer = RepositoryReader.committer(commit);
        return GitCommitInfo.builder()
                .id(commit.name())
                .parents(parents)
                .author(new Identity(author.getName(), author.getEmailAddress()))
                .authoredAt(author.getWhenAsInstant())
                .committer(new Identity(committer.getName(), committer.getEmailAddress()))
                .committedAt(committer.getWhenAsInstant())
                .message(commit.getFullMessage())
                .build();
    }

    private static Optional<String> id(@Nullable ObjectId id) {
        return id == null || ObjectId.zeroId().equals(id) ? Optional.empty() : Optional.of(id.name());
    }

    /**
     * Renders a URL for a detail or a log message from an allowlist of its components: scheme, host, port and path.
     * User information is omitted, and so are query data and a fragment, which JGit 8.0.0 {@link URIish} keeps in its
     * path and renders. The URL the transport uses is not changed.
     * <p>
     * A URL that JGit parsed as a local path although it carries an authority is rendered as {@link #NOT_A_URL}: JGit
     * 8.0.0 {@code URIish} matches its scheme pattern {@code [a-z][a-z0-9+-]+://} in lower case only, so
     * {@code HTTPS://user:secret@host/repo.git} falls through to its local-file pattern, the whole string, user
     * information included, becomes the path, and the host stays {@code null}. Such a value is recognised by a path
     * that starts like an authority, with a scheme and {@code //} or with {@code //} alone.
     *
     * @param uri the parsed URL
     * @return the rendering, never carrying user information
     */
    static String display(URIish uri) {
        if (isUnparsedAuthority(uri)) {
            return NOT_A_URL;
        }
        String path = uri.getPath();
        if (path != null) {
            int end = indexOfQueryOrFragment(path);
            path = end < 0 ? path : path.substring(0, end);
        }
        return new URIish().setScheme(uri.getScheme()).setHost(uri.getHost()).setPort(uri.getPort()).setPath(path)
                .toString();
    }

    /**
     * Tells whether JGit parsed a URL as a local path although it starts like an authority: no host, and a path that
     * starts with a scheme and {@code //} or with {@code //} alone (see {@link #display(URIish)}).
     */
    private static boolean isUnparsedAuthority(URIish uri) {
        String path = uri.getPath();
        return uri.getHost() == null && path != null && UNPARSED_AUTHORITY.matcher(path).lookingAt();
    }

    private static int indexOfQueryOrFragment(String path) {
        int query = path.indexOf('?');
        int fragment = path.indexOf('#');
        if (query < 0) {
            return fragment;
        }
        return fragment < 0 ? query : Math.min(query, fragment);
    }

    /**
     * The configuration of every transport a named-remote command opens, applied before it connects.
     * <p>
     * It checks the transport's actual destination against the policy and refuses it with a
     * {@link RemoteRefusedException}: JGit 8.0.0 {@code FetchCommand} and {@code PushCommand} resolve the remote name
     * again, and {@code FileRepository.getConfig()} reloads a configuration saved after
     * {@link #checkRemote(Repository, String, boolean)} read it, so only the transport's own URL is the destination the
     * command uses. It then sets exactly the caller's credentials, none when the caller supplies none: JGit 8.0.0
     * {@code TransportCommand} starts with {@code CredentialsProvider.getDefault()} and keeps it when given
     * {@code null}.
     */
    private TransportConfigCallback guardedTransport(@Nullable CredentialsProvider credentials,
            TransferDeadline deadline) {
        return guardedTransport(remotePolicy, credentials, deadline);
    }

    /**
     * {@link #guardedTransport(CredentialsProvider)} under a given policy: that of the operations for a named remote,
     * that of the input for {@code fetchCommit}.
     * <p>
     * It is also what keeps credentials at the origin they are meant for. JGit 8.0.0 {@code TransportHttp.redirect}
     * drops the authentication method when a redirect names another host and keeps it for another port of the same
     * host. So a request that follows an authenticated one to that port would carry the {@code Authorization} header. A
     * {@code 401} of a new host would ask the provider again. A policy that admits remotes admits one origin, its port
     * included, and {@link #guard} opens no connection outside it, so no request is sent to either.
     * <p>
     * The transport is bound to the deadline of its transfer first ({@link TransferDeadline#bind}), so the factory of
     * the policy is the outer one and the one of the deadline opens only a connection the policy admitted.
     *
     * @param policy      the policy the transport is bound to
     * @param credentials the caller's credentials, or {@code null}
     * @param deadline    the deadline of the transfer
     * @return the configuration of the transport
     */
    private static TransportConfigCallback guardedTransport(RemotePolicy policy,
            @Nullable CredentialsProvider credentials, TransferDeadline deadline) {
        return transport -> {
            deadline.bind(transport);
            guard(transport, policy);
            transport.setCredentialsProvider(credentials == null ? null : new CallCredentials(credentials));
        };
    }

    /**
     * The credentials of one call as the transport sees them: every question goes to the caller's provider except the
     * one to trust a certificate.
     * <p>
     * JGit 8.0.0 {@code TransportHttp.trustInsecureSslConnection} asks the provider of a transport whose TLS handshake
     * failed at the certificate whether to trust it: an informational message and up to three
     * {@link CredentialItem.YesNoType} items, for this operation, for the repository and always. A yes switches the
     * check off for the transport, and JGit writes the second answer as {@code http.<origin>.sslVerify=false} into the
     * configuration of the repository and the third into the user configuration. A provider that confirms whatever it
     * is asked would so send the credentials to whoever answers under the admitted host name. No other question of an
     * HTTP transport carries a yes/no item, so a request with one is answered as not supported and never reaches the
     * caller's provider.
     */
    static final class CallCredentials extends CredentialsProvider {

        private final CredentialsProvider delegate;

        CallCredentials(CredentialsProvider delegate) {
            this.delegate = delegate;
        }

        /** The provider of the caller. */
        CredentialsProvider delegate() {
            return delegate;
        }

        @Override
        public boolean isInteractive() {
            return delegate.isInteractive();
        }

        @Override
        public boolean supports(CredentialItem... items) {
            return !asksToTrust(items) && delegate.supports(items);
        }

        @Override
        public boolean get(URIish uri, CredentialItem... items) {
            return !asksToTrust(items) && delegate.get(uri, items);
        }

        @Override
        public void reset(URIish uri) {
            delegate.reset(uri);
        }

        private static boolean asksToTrust(CredentialItem... items) {
            return Arrays.stream(items).anyMatch(CredentialItem.YesNoType.class::isInstance);
        }
    }

    /**
     * The configuration of the transport of a fetch from a named remote: {@link #guardedTransport}, on a transport
     * bound to the remote configuration whose destinations {@link #refusedDestination} checked.
     * <p>
     * JGit 8.0.0 {@code FetchCommand} opens its transport with {@code Transport.open(Repository, String)}, which reads
     * the remote from {@code FileRepository.getConfig()} again, and that reloads a configuration saved since the
     * check; {@code Transport.fetch} then takes the configured reference specifications from the transport. So the
     * checked configuration is applied to the transport before it connects ({@code Transport.applyConfig}, which sets
     * its reference specifications, its tag option, its pack commands and its timeout), and the fetch writes through
     * the specifications that were checked whatever was saved in between. {@code applyConfig} replaces the timeout
     * {@code TransportCommand.configure} set, so it is set again. The destination the transport connects to is the one
     * it was opened with, which {@link #guard} checks.
     *
     * @param checked     the remote's configuration whose destinations were checked
     * @param credentials the caller's credentials, or {@code null}
     * @param deadline    the deadline of the transfer
     * @return the configuration of the transport
     */
    private TransportConfigCallback checkedTransport(RemoteConfig checked, @Nullable CredentialsProvider credentials,
            TransferDeadline deadline) {
        TransportConfigCallback guarded = guardedTransport(credentials, deadline);
        return transport -> {
            transport.applyConfig(checked);
            transport.setTimeout(TRANSPORT_TIMEOUT_SECONDS);
            guarded.configure(transport);
        };
    }

    /**
     * Binds a transport to a policy before it connects, for the named remotes and for {@code fetchCommit} alike: its
     * destination must be admitted, and an HTTP transport opens every connection, a redirect target included, through
     * a {@link PolicyCheckedConnectionFactory}.
     * <p>
     * JGit 8.0.0 {@code TransportHttp} follows a redirect of the first request ({@code http.followRedirects},
     * default {@code initial}) and its {@code isValidRedirect} accepts any host of the same scheme, so an admitted
     * remote could send the request on to a host the policy refuses. The check sits in the connection factory of this
     * one transport ({@code TransportHttp.setHttpConnectionFactory}), not in the process-wide
     * {@code HttpTransport.setConnectionFactory}, and no repository or user configuration can switch it off.
     * <p>
     * A destination with user information is refused as well. JGit 8.0.0 {@code TransportHttp.connect} starts with
     * {@code authFromUri(currentUri)}: a user and a password in the URL are sent as HTTP Basic authentication with the
     * first request, before the provider of the call is asked. The URL of a transport is the one after the rewrites of
     * the configuration ({@code url.<base>.insteadOf}), so a user configuration can add user information to a URL that
     * has none; only the credentials of the call authenticate a transport.
     *
     * @throws RemoteRefusedException if the destination is outside the policy or carries user information
     */
    static void guard(Transport transport, RemotePolicy policy) {
        URIish destination = transport.getURI();
        if (!policy.permits(destination)) {
            throw new RemoteRefusedException(destination, false);
        }
        if (destination.getUser() != null || destination.getPass() != null) {
            throw RemoteRefusedException.userInformation(destination);
        }
        if (transport instanceof TransportHttp http) {
            http.setHttpConnectionFactory(new PolicyCheckedConnectionFactory(http.getHttpConnectionFactory(), policy));
        }
    }

    /**
     * Opens an HTTP connection only to a URL the policy admits, and refuses every other one before the request is
     * sent; the connections themselves come from the factory it wraps.
     * <p>
     * Every connection verifies the certificate of its server. JGit 8.0.0 {@code TransportHttp.httpOpen} hands
     * {@code http.sslVerify} of the Git configuration, or {@code false} once a provider answered its question to trust
     * a certificate with yes, to {@code GitSession.configure(connection, sslVerify)} of the factory, and the session of
     * {@code JDKHttpConnectionFactory} then accepts every certificate and every host name. The session of this factory
     * passes {@code true} whatever it is given. The JDK defaults such a connection would then start with are replaced
     * as well. {@link TransferDeadline} gives every {@code HttpsURLConnection} a socket factory on the trust store of
     * the JVM and a host name verifier that admits no other name. So a permissive default of the process does not reach
     * it. The credentials of a call therefore reach only a server whose certificate the trust store of the JVM covers
     * for the admitted host name. A certificate authority of the operator's own belongs into that trust store.
     */
    static final class PolicyCheckedConnectionFactory implements HttpConnectionFactory2 {

        private final HttpConnectionFactory delegate;
        private final RemotePolicy policy;

        PolicyCheckedConnectionFactory(HttpConnectionFactory delegate, RemotePolicy policy) {
            this.delegate = delegate;
            this.policy = policy;
        }

        @Override
        public HttpConnection create(URL url) throws IOException {
            return delegate.create(checked(url));
        }

        @Override
        public HttpConnection create(URL url, Proxy proxy) throws IOException {
            return delegate.create(checked(url), proxy);
        }

        @Override
        public GitSession newSession() {
            return new VerifyingSession(delegate instanceof HttpConnectionFactory2 sessions ? sessions.newSession()
                    : null);
        }

        /**
         * The session of a transport: it configures every connection as one whose certificate is verified, whatever
         * JGit asks for. Without a session of the wrapped factory a connection stays as that factory created it.
         */
        private static final class VerifyingSession implements GitSession {

            private final @Nullable GitSession session;

            VerifyingSession(@Nullable GitSession session) {
                this.session = session;
            }

            @Override
            public HttpConnection configure(HttpConnection connection, boolean sslVerify)
                    throws IOException, GeneralSecurityException {
                return session == null ? connection : session.configure(connection, true);
            }

            @Override
            public void close() {
                if (session != null) {
                    session.close();
                }
            }
        }

        /**
         * Requires a URL the policy admits. JGit 8.0.0 {@code URIish(URL)} throws a raw {@link RuntimeException} for a
         * URL that is no URI, as one with a blank or a {@code |} in its path. So that is asked first.
         */
        private URL checked(URL url) {
            try {
                url.toURI();
            } catch (URISyntaxException _) {
                throw RemoteRefusedException.notAUri();
            }
            var uri = new URIish(url);
            if (!policy.permits(uri)) {
                throw new RemoteRefusedException(uri, true);
            }
            return url;
        }
    }

    /**
     * Aborts a command whose transport would contact a destination outside the policy, or one whose URL is no URI,
     * before it connects, or whose HTTP server answered its first request in another protocol than the smart one.
     */
    static final class RemoteRefusedException extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        /** Why a destination is refused. */
        private enum Reason {
            /** The URL of the transport is outside the policy. */
            OUTSIDE_POLICY,
            /** An HTTP connection other than the transport's own URL, such as a redirect, is outside the policy. */
            REDIRECT,
            /** The URL of the transport carries user information. */
            USER_INFORMATION,
            /** The server of an HTTP transport does not speak the smart protocol. */
            NOT_SMART_HTTP,
            /** The URL of an HTTP connection is no URI. */
            NOT_A_URI
        }

        /** The refused destination. */
        private final URIish uri;

        private final Reason reason;

        RemoteRefusedException(URIish uri, boolean redirect) {
            this(uri, redirect ? Reason.REDIRECT : Reason.OUTSIDE_POLICY, "remote outside the remote policy");
        }

        private RemoteRefusedException(URIish uri, Reason reason, String message) {
            super(message, null, false, false);
            this.uri = uri;
            this.reason = reason;
        }

        /** The refusal of a transport whose own URL carries user information. */
        static RemoteRefusedException userInformation(URIish uri) {
            return new RemoteRefusedException(uri, Reason.USER_INFORMATION,
                    "user information in the URL of the transport");
        }

        /** The refusal of an HTTP transport whose server does not speak the smart protocol. */
        static RemoteRefusedException notSmartHttp(URIish uri) {
            return new RemoteRefusedException(uri, Reason.NOT_SMART_HTTP, "no server of the smart HTTP protocol");
        }

        /** The refusal of an HTTP connection whose URL is no URI; it holds no part of that URL. */
        static RemoteRefusedException notAUri() {
            return new RemoteRefusedException(new URIish(), Reason.NOT_A_URI, "the URL of a connection is no URI");
        }

        /** Whether the URL of the connection is no URI, so that {@link #uri()} names nothing. */
        boolean isNotAUri() {
            return reason == Reason.NOT_A_URI;
        }

        /** Whether the destination is refused for the user information of its URL, not by the policy. */
        boolean userInformation() {
            return reason == Reason.USER_INFORMATION;
        }

        /** Whether the server of the destination is refused for the protocol it answered in. */
        boolean notSmartHttp() {
            return reason == Reason.NOT_SMART_HTTP;
        }

        URIish uri() {
            return uri;
        }

        /** Whether the destination is an HTTP connection other than the transport's own URL, such as a redirect. */
        boolean redirect() {
            return reason == Reason.REDIRECT;
        }
    }

    /**
     * The refusal of a destination: a redirect is named by its host only, a URL with user information without it
     * (GDR-NFR-3), a server that does not speak the smart HTTP protocol by the URL of its transport, and a URL that is
     * no URI, such as one with a {@code |} in its path, by no part of it.
     */
    private static <V> GitResult<V> refused(RemoteRefusedException refusal) {
        if (refusal.isNotAUri()) {
            LOGGER.warn(WARN.REMOTE_REFUSED, NOT_A_URL);
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, NOT_A_URL_DETAIL);
        }
        if (refusal.userInformation()) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, display(refusal.uri()) + USER_INFORMATION_IN_URL);
        }
        if (refusal.notSmartHttp()) {
            return GitResult.of(GitOutcome.REFUSED_BY_POLICY, display(refusal.uri()) + NOT_SMART_HTTP);
        }
        if (!refusal.redirect()) {
            return refusedRemote(refusal.uri());
        }
        String host = String.valueOf(refusal.uri().getHost());
        LOGGER.warn(WARN.REMOTE_REFUSED, host);
        return GitResult.of(GitOutcome.REFUSED_BY_POLICY, "redirect to " + host + " is outside the remote policy");
    }

    private static boolean isEmptyDirectory(Path path) throws IOException {
        if (!Files.isDirectory(path)) {
            return false;
        }
        try (var entries = Files.list(path)) {
            return entries.findAny().isEmpty();
        } catch (UncheckedIOException e) {
            // the stream of Files.list reports a failure to read the directory further as UncheckedIOException
            throw e.getCause();
        }
    }

    /** The failure class only: the message of a failure may carry the caller's input (GDR-NFR-3). */
    static <V> GitResult<V> failure(Exception e) {
        return GitResult.of(GitOutcome.FAILED, failureName(e));
    }

    /**
     * The name of a failure's class for a detail, never blank: the simple name, or the binary name for an anonymous
     * class, whose simple name is empty.
     */
    static String failureName(Throwable failure) {
        String simpleName = failure.getClass().getSimpleName();
        return simpleName.isEmpty() ? failure.getClass().getName() : simpleName;
    }

    /**
     * Renders a path of the caller for a detail, never blank: {@code Path.of("")} renders empty, so a blank rendering
     * is replaced by {@link #BLANK_PATH}, and {@link GitResult#of(GitOutcome, String)} never meets a blank detail.
     */
    static String shown(Path path) {
        String rendered = path.toString();
        return rendered.isBlank() ? BLANK_PATH : rendered;
    }

    /**
     * Renders the remote name of a call for a detail or a rendering of its input. It is the name itself when it can
     * name a remote, otherwise {@link #NOT_A_REMOTE_NAME}. A caller that passes a URL where the name belongs passes its
     * user information with it. No URL with a scheme is a valid reference name below {@code refs/remotes/} (GDR-NFR-3).
     */
    static String shownRemote(String remote) {
        return Repository.isValidRefName(Constants.R_REMOTES + remote) ? remote : NOT_A_REMOTE_NAME;
    }

    /** Renders a reference name for a detail, never blank: a blank name is replaced by {@link #BLANK_REF}. */
    static String shownRef(@Nullable String name) {
        return name == null || name.isBlank() ? BLANK_REF : name;
    }

    /**
     * Classifies a transport failure (GDR-CORE-7): a refused authentication is
     * {@link GitOutcome#CREDENTIALS_INVALID}, every other transport failure {@link GitOutcome#UNREACHABLE}.
     * <p>
     * The refused authentication is recognised by the wordings JGit 8.0.0 uses for it (checked against
     * {@code JGitText.properties} and {@code TransportHttp}); the test ignores case:
     * <ul>
     * <li>{@code not authorized}: HTTP 401 after the credentials were tried ({@code notAuthorized}).</li>
     * <li>{@code authentication is required but no CredentialsProvider has been registered}: HTTP 401 without
     * credentials ({@code noCredentialsProvider}).</li>
     * <li>{@code authentication not supported}: HTTP 401 with no authentication method JGit supports
     * ({@code authenticationNotSupported}).</li>
     * <li>{@code <service> not permitted on '<url>'}: HTTP 403 ({@code serviceNotPermitted}).</li>
     * </ul>
     *
     * @since 0.1
     */
    static final class TransportFailures {

        /** The lower-case wordings of a refused authentication. */
        private static final List<String> REFUSED_AUTHENTICATION = List.of("not authorized",
                "authentication is required but no credentialsprovider has been registered",
                "authentication not supported", " not permitted on '");

        private TransportFailures() {
        }

        /**
         * Classifies a transport failure by the messages of its cause chain.
         *
         * @param failure the failure
         * @return {@link GitOutcome#CREDENTIALS_INVALID} if a message of the chain is a refused authentication,
         *         {@link GitOutcome#UNREACHABLE} otherwise
         */
        static GitOutcome classify(Throwable failure) {
            for (Throwable current = failure; current != null; current = current.getCause()) {
                if (isRefusedAuthentication(current.getMessage())) {
                    return GitOutcome.CREDENTIALS_INVALID;
                }
            }
            return GitOutcome.UNREACHABLE;
        }

        /**
         * Tells whether a transport message is a refused authentication.
         *
         * @param message the message; {@code null} if there is none
         * @return whether the message contains one of the wordings of a refused authentication
         */
        static boolean isRefusedAuthentication(@Nullable String message) {
            if (message == null) {
                return false;
            }
            String lower = message.toLowerCase(Locale.ROOT);
            return REFUSED_AUTHENTICATION.stream().anyMatch(lower::contains);
        }
    }
}
