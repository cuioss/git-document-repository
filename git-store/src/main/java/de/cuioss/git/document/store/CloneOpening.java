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
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.InCoreWriter;
import de.cuioss.git.document.core.ReferenceUpdater;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.RemoteConfig;
import org.eclipse.jgit.transport.URIish;
import org.jspecify.annotations.Nullable;

/**
 * Opens the bare clone of one {@link StoreWriter}: checks the arguments of {@link StoreWriter#open}, builds the
 * {@link Providers} from the selected {@link StoreProviders}, clones the remote if the clone
 * does not exist yet, opens the clone on a {@link RefusingFS}, refuses declared collections that hold one name twice
 * and a clone whose {@code origin} is not the registered remote, and builds the parts that work on the opened clone
 * into a {@link StoreClone} with its {@link CloneWrites}, the {@link AuthoredWrites} over them and the active person
 * directory, and its {@link CloneSchedules}, which share the closed flag the
 * {@link ExplicitSave.Clone} carries, so a save or finalize reads it after a pause between two attempts: among them one {@link CommitSignatures} per clone over the
 * active signing key source and {@code signing.key}, whose presence is checked before anything is cloned, and the
 * {@link AnchorEngine} over the active anchor provider, the section {@code anchor}, that signing seam, the technical
 * user, the guard and the clock, and the {@link ExplicitSave} and {@link DocumentFinalization} with the {@link LeasePause}
 * of the arguments. Before the parts are built, the {@link BranchHold} of the clone checks every branch
 * ({@link BranchHold#open}, GDR-STORE-26) under the shared maintenance lock and the transport lock; a hold that fails
 * releases the clone and ends the open with its result. The hold is shared by every fetch, save, finalize and due
 * check of the clone. The branches the hold of the open moved are handed, once the locks are released, to the events
 * of every other writer open on the clone ({@link RepositoryGuard#attached()}), whose indexes and listeners read the
 * same branches; the opened writer's own events are attached then, and detached by its close.
 */
final class CloneOpening {

    private static final CuiLogger LOGGER = new CuiLogger(CloneOpening.class);

    /** The section of the clone's configuration that holds the mark of a clone created without its fetch. */
    private static final String UNFETCHED_SECTION = "gdr";

    /** The key of that mark. */
    private static final String UNFETCHED_KEY = "unfetched";

    private CloneOpening() {
    }

    /**
     * The providers a clone is opened with.
     *
     * @param signing the active signing key source
     * @param anchor  the active anchor provider; {@code null} when none is active, so nothing is anchored
     * @param persons the active person directory, which resolves the author of every draft, save and finalize
     */
    record Providers(SigningKeySource signing, @Nullable AnchorProvider anchor, PersonDirectory persons) {

        /**
         * Checks the signing key source and the person directory.
         *
         * @param signing the signing key source
         * @param anchor  the anchor provider, or {@code null}
         * @param persons the person directory
         * @throws NullPointerException if {@code signing} or {@code persons} is {@code null}
         */
        Providers {
            Objects.requireNonNull(signing, "signing");
            Objects.requireNonNull(persons, "persons");
        }
    }

    /**
     * The arguments of {@link StoreWriter#open}, as the caller passed them. The record checks
     * nothing itself: {@link CloneOpening} checks every argument, in the order of {@link StoreWriter#open}, after the
     * providers.
     *
     * @param storeRepository the repository of the registry
     * @param gitDir          the git directory of the bare clone
     * @param user            the technical user
     * @param configuration   the configuration of the store
     * @param collections     the declared collections of the repository, checked before anything is cloned
     * @param operations      the repository operations of {@code git-core}
     * @param clock           the clock of every commit time and of the due checks of the anchoring
     * @param pause           the pause of a save or finalize between two attempts after a lost lease;
     *                        {@link LeasePause#backoff()} for the public {@code open}, a pause that never sleeps for
     *                        the tests of the package
     */
    record Arguments(StoreRepository storeRepository, Path gitDir, TechnicalUser user,
    StoreConfiguration configuration, List<DocumentCollection> collections, RepositoryOperations operations,
    Clock clock, LeasePause pause) {

        /**
         * The arguments of the public {@link StoreWriter#open}, with the bounded backoff {@link LeasePause#backoff()}.
         *
         * @param storeRepository the repository of the registry
         * @param gitDir          the git directory of the bare clone
         * @param user            the technical user
         * @param configuration   the configuration of the store
         * @param collections     the declared collections of the repository
         * @param operations      the repository operations of {@code git-core}
         * @param clock           the clock of every commit time and of the due checks of the anchoring
         * @return the arguments
         */
        static Arguments withBackoff(StoreRepository storeRepository, Path gitDir, TechnicalUser user,
                StoreConfiguration configuration, List<DocumentCollection> collections, RepositoryOperations operations,
                Clock clock) {
            return new Arguments(storeRepository, gitDir, user, configuration, collections, operations, clock,
                    LeasePause.backoff());
        }

        /**
         * Opens the write path of a repository with these arguments and the providers selected at start, as
         * {@link CloneOpening#writer(Arguments, StoreProviders)} does, so the public {@link StoreWriter#open} names
         * these arguments only.
         *
         * @param providers the selected providers
         * @return the results of {@link StoreWriter#open}, with the writer as the value
         * @throws NullPointerException if an argument or a collection is {@code null}
         */
        StoreResult<StoreWriter> writer(StoreProviders providers) {
            return CloneOpening.writer(this, providers);
        }
    }

    /**
     * Opens the write path of a repository with the providers selected at start; see
     * {@link StoreWriter#open(StoreRepository, Path, TechnicalUser, StoreConfiguration, List, StoreProviders, RepositoryOperations, Clock)}.
     * The tests of the package pass the arguments with a pause that never sleeps.
     *
     * @param arguments the arguments of {@code open}, the pause included
     * @param providers the selected providers
     * @return the results of {@link StoreWriter#open}, with the writer as the value
     * @throws NullPointerException if an argument or a collection is {@code null}
     */
    static StoreResult<StoreWriter> writer(Arguments arguments, StoreProviders providers) {
        StoreResult<StoreClone> opened = open(arguments, providers);
        if (!opened.isOk()) {
            return new StoreResult<>(opened.outcome(), null, opened.detail());
        }
        return StoreResult.ok(new StoreWriter(new Binaries(Objects.requireNonNull(opened.value()))));
    }

    /**
     * Opens the bare clone of a repository with the providers selected at start; see
     * {@link StoreWriter#open(StoreRepository, Path, TechnicalUser, StoreConfiguration, List, StoreProviders, RepositoryOperations, Clock)}.
     *
     * @param arguments the shared arguments of {@code open}
     * @param providers the selected providers
     * @return the results of {@link StoreWriter#open}, with the clone as the value
     * @throws NullPointerException if an argument or a collection is {@code null}
     */
    static StoreResult<StoreClone> open(Arguments arguments, StoreProviders providers) {
        Objects.requireNonNull(providers, "providers");
        return open(arguments, new Providers(providers.signing(), providers.anchor(), providers.persons()));
    }

    private static StoreResult<StoreClone> open(Arguments arguments, Providers providers) {
        StoreRepository storeRepository = Objects.requireNonNull(arguments.storeRepository(), "storeRepository");
        Path gitDir = Objects.requireNonNull(arguments.gitDir(), "gitDir");
        TechnicalUser user = Objects.requireNonNull(arguments.user(), "user");
        StoreConfiguration configuration = Objects.requireNonNull(arguments.configuration(), "configuration");
        List<DocumentCollection> collections = Objects.requireNonNull(arguments.collections(), "collections");
        RepositoryOperations operations = Objects.requireNonNull(arguments.operations(), "operations");
        Clock clock = Objects.requireNonNull(arguments.clock(), "clock");
        LeasePause pause = Objects.requireNonNull(arguments.pause(), "pause");
        if (!StoreReferences.collections(collections).isOk()) {
            // the detail of StoreReferences names the collection; the writer names the argument only
            return StoreResult.of(StoreOutcome.MALFORMED, StoreWriter.COLLECTIONS_DECLARED_TWICE);
        }
        if (collections.stream().anyMatch(collection -> !collection.path().equals(storeRepository.path()))) {
            return StoreResult.of(StoreOutcome.MALFORMED, StoreWriter.COLLECTIONS_OTHER_PATH);
        }
        SigningKeySource signing = providers.signing();
        @Nullable AnchorProvider anchor = providers.anchor();
        String keyReference = configuration.signing().key();
        if (keyReference == null) {
            return StoreResult.of(StoreOutcome.MALFORMED, StoreWriter.SIGNING_KEY_MISSING);
        }
        var cloning = RepositoryOperations.CloneInput.builder()
                .gitDir(gitDir)
                .url(storeRepository.remote())
                .pushRefSpecs(StoreReferences.PUSH_REF_SPECS)
                .credentials(user.credentials());
        var cloned = operations.cloneIfMissing(cloning.build());
        // a clone whose fetch of every reference failed, as at one commit JGit cannot parse, is created without a
        // fetch, and the hold then fetches branch by branch, so the fault stays with its branch (GDR-STORE-26)
        boolean unfetched = false;
        if (cloned.outcome() == GitOutcome.FAILED) {
            var empty = operations.cloneIfMissing(cloning.unfetched(true).build());
            if (empty.isOk()) {
                cloned = empty;
                unfetched = true;
            }
        }
        if (!cloned.isOk()) {
            return StoreResult.passOn(cloned);
        }
        Path gitDirectory = Objects.requireNonNull(cloned.value()).gitDir();
        Repository repository;
        try {
            repository = new FileRepositoryBuilder().setGitDir(gitDirectory.toFile()).setFS(new RefusingFS())
                    .setMustExist(true).build();
        } catch (IOException e) {
            return StoreResult.passOn(DraftReferences.<StoreClone>failure(storeRepository.alias(),
                    storeRepository.alias(), e));
        }
        if (!transportsTo(repository, storeRepository.remote())) {
            repository.close();
            return new StoreResult<>(new StoreResult.PassedOn(GitOutcome.NOT_A_REPOSITORY), null,
                    storeRepository.alias() + ": " + StoreWriter.FOREIGN_CLONE);
        }
        boolean bounded = false;
        try {
            // per clone, never process-wide: the push and the collection of this clone read it (Uploads); an
            // unparsable old value is replaced there, and whatever still escapes leaves the repository closed
            Uploads.boundDeltaSearch(repository);
            unfetched = markedUnfetched(repository, unfetched);
            bounded = true;
        } catch (IOException e) {
            return StoreResult.passOn(DraftReferences.<StoreClone>failure(storeRepository.alias(),
                    storeRepository.alias(), e));
        } finally {
            if (!bounded) {
                repository.close();
            }
        }
        var identities = new CommitIdentities(configuration.commit(), user);
        var updater = new ReferenceUpdater(new InCoreWriter());
        int attempts = configuration.save().maxAttempts();
        var guard = RepositoryGuard.of(gitDirectory);
        // before the hold moves a branch: a lock file found by the first writer of the clone in the JVM is a leftover
        guard.atFirstOpen(() -> LeftoverLocks.remove(storeRepository.alias(), gitDirectory));
        // one closed flag per clone: the close sets it, the schedules, a save and a finalize read it
        var closed = new AtomicBoolean();
        var bareClone = new ExplicitSave.Clone(storeRepository.alias(), storeRepository.path(), repository,
                gitDirectory, guard, closed);
        var hold = new BranchHold(bareClone, operations, user, configuration);
        var listeners = new ListenerDispatch(storeRepository.alias(), repository,
                branch -> hold.held(branch).isPresent());
        var events = new StoreEvents(listeners, guard::insideCallback);
        var signatures = new CommitSignatures(storeRepository.alias(), signing, keyReference);
        var committing = new ExplicitSave.Committing(identities, signatures, clock);
        // the branches are held before the writer is returned, under the locks every fetch takes
        List<StoreEvents.Update> moved = new ArrayList<>();
        StoreResult<Boolean> held = openHold(guard, hold, moved, repository, unfetched);
        if (!held.isOk()) {
            // the moves the hold completed before it failed were handed to the other writers by openHold
            return new StoreResult<>(held.outcome(), null, held.detail());
        }
        if (unfetched) {
            clearUnfetched(repository);
        }
        var schedules = new CloneSchedules(bareClone,
                new CloneSchedules.Transport(operations, user, configuration.fetch().interval(),
                        configuration.anchor().retryInterval()),
                events, new AnchorEngine(bareClone, new AnchorEngine.Selection(anchor, configuration.anchor()),
                        operations, user, committing, attempts, events, hold),
                closed, hold);
        var uploads = new Uploads(storeRepository.alias(), repository, guard, clock,
                configuration.binaries().maxSize());
        var writes = new CloneWrites(bareClone, new CloneWrites.Parts(
                        new DraftReferences(storeRepository.alias(), repository, updater, identities, clock, attempts),
                        new ExplicitSave(bareClone, new SaveAttempt(bareClone, operations, user, committing, attempts,
                                hold), pause, events, new SaveBinaries(uploads)),
                        new DocumentFinalization(bareClone, operations, user, committing, attempts, pause, events,
                                hold),
                        new DraftExpiry(storeRepository.alias(), repository, guard, updater, configuration.drafts().expiry(),
                                attempts, uploads),
                        uploads),
                schedules::triggerDueCheck, configuration.commit().requiredTrailers());
        var authored = AuthoredWrites.over(writes, providers.persons());
        var opened = new StoreClone(storeRepository, collections, bareClone, events, listeners,
                new StoreClone.Parts(writes, authored, schedules, hold));
        publish(guard, events, moved, opened);
        return StoreResult.ok(opened);
    }

    /**
     * Marks a clone that was created without its fetch in its own configuration, and tells whether a clone carries
     * the mark: until an open fetched it, every open fetches first, so no writer is opened over a clone that holds
     * nothing of its remote.
     *
     * @param created whether this call created the clone without its fetch
     * @return whether the clone is still to be fetched
     */
    private static boolean markedUnfetched(Repository repository, boolean created) throws IOException {
        StoredConfig config = repository.getConfig();
        if (created) {
            config.setBoolean(UNFETCHED_SECTION, null, UNFETCHED_KEY, true);
            config.save();
            return true;
        }
        return config.getString(UNFETCHED_SECTION, null, UNFETCHED_KEY) != null;
    }

    /**
     * Removes the mark of {@link #markedUnfetched} once the clone was fetched. A mark that cannot be removed stays,
     * and the next open fetches once more.
     */
    private static void clearUnfetched(Repository repository) {
        StoredConfig config = repository.getConfig();
        config.unset(UNFETCHED_SECTION, null, UNFETCHED_KEY);
        try {
            config.save();
        } catch (IOException e) {
            LOGGER.debug("The mark of a clone without its fetch could not be removed: %s",
                    e.getClass().getSimpleName());
        }
    }

    /**
     * Opens the hold under the locks every fetch takes. The repository is closed when the hold refuses the open and
     * when it throws: {@link BranchHold#open} lets every exception it does not read as a result propagate (an
     * {@code IllegalStateException} for a held commit that reaches no offending commit, an unchecked JGit failure), and
     * the guard does not catch. The branches the hold moved before it failed stay moved, so they are handed to the
     * other writers of the clone once the locks were released, on either path; the opened writer is attached to
     * none. An exception an observer throws then is added as suppressed to the exception the hold threw; when the hold
     * only returned a failure, it propagates and replaces that returned failure, as an observer's exception
     * propagates from a successful open.
     */
    private static StoreResult<Boolean> openHold(RepositoryGuard guard, BranchHold hold,
            List<StoreEvents.Update> moved, Repository repository, boolean unfetched) {
        boolean opened = false;
        var handover = new Handover(guard, moved);
        try (handover) {
            StoreResult<Boolean> held = guard.shared(() -> guard.transport(
                    () -> unfetched ? hold.openFetching(moved) : hold.open(moved)));
            opened = held.isOk();
            if (opened) {
                handover.skip();
            }
            return held;
        } finally {
            if (!opened) {
                repository.close();
            }
        }
    }

    /**
     * Hands the branch moves of the hold of an open to the events of every other open writer of the clone, after every
     * lock was released, so their indexes and listeners read the branches as the hold left them; then attaches the
     * events of the opened writer, so the opens after it reach its observers. An exception an observer of another
     * writer throws propagates to the caller of the open, as it would to the caller of an operation of that writer
     * ({@link StoreEvents}), and the opened clone is closed first.
     */
    private static void publish(RepositoryGuard guard, StoreEvents events, List<StoreEvents.Update> moved,
            StoreClone opened) {
        List<StoreEvents> others = guard.attached();
        guard.attach(events);
        boolean published = false;
        try {
            deliver(others, moved);
            published = true;
        } finally {
            if (!published) {
                opened.close();
            }
        }
    }

    /**
     * Hands moves to the events of other writers of the clone. Every writer is marked outdated first, so the index of
     * one an exception of an earlier writer's observer keeps from its call is refreshed by the next operation of its
     * writer that emits (its listeners get the missed commits with the next move of their branch); then each is
     * emitted to, and an exception an observer throws propagates unchanged.
     */
    private static void deliver(List<StoreEvents> others, List<StoreEvents.Update> moved) {
        if (!moved.isEmpty()) {
            others.forEach(StoreEvents::invalidate);
            others.forEach(other -> other.emit(moved));
        }
    }

    /**
     * The moves of the hold of an open that failed, handed to the other writers of the clone when it is closed by a
     * try-with-resources around the open; skipped for an open that succeeded, whose {@link #publish} hands them on.
     */
    private static final class Handover implements AutoCloseable {

        private final RepositoryGuard guard;
        private final List<StoreEvents.Update> moved;
        private boolean skipped;

        private Handover(RepositoryGuard guard, List<StoreEvents.Update> moved) {
            this.guard = guard;
            this.moved = moved;
        }

        /** Skips the handover, for an open that succeeded. */
        private void skip() {
            skipped = true;
        }

        /** Hands the moves on, unless {@link #skip} was called. */
        @Override
        public void close() {
            if (!skipped) {
                // read when the locks were released, as publish does, so a writer attached meanwhile is reached
                deliver(guard.attached(), moved);
            }
        }
    }

    /**
     * Tells whether every fetch and push of the clone's {@code origin} goes to the registered remote: exactly one
     * fetch URL, and every push URL (the fetch URL when none is configured), equal to it. JGit 8.0.0
     * {@code RemoteConfig} applies {@code url.<base>.insteadOf} to the fetch URLs and {@code pushInsteadOf} to the
     * push URLs it derives, so the comparison sees the destinations a transport would contact.
     *
     * @param repository the opened clone
     * @param remote     the registered remote
     * @return whether every transport of {@code origin} goes to {@code remote}; {@code false} for an unparsable URL
     */
    private static boolean transportsTo(Repository repository, String remote) {
        try {
            var expected = new URIish(remote);
            var origin = new RemoteConfig(repository.getConfig(), Constants.DEFAULT_REMOTE_NAME);
            List<URIish> fetch = origin.getURIs();
            List<URIish> push = origin.getPushURIs().isEmpty() ? fetch : origin.getPushURIs();
            return fetch.size() == 1 && expected.equals(fetch.getFirst()) && push.stream().allMatch(expected::equals);
        } catch (URISyntaxException _) {
            return false;
        }
    }
}
