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

import java.net.URISyntaxException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RemotePolicy;
import org.eclipse.jgit.transport.URIish;
import org.jspecify.annotations.Nullable;

/**
 * The registry of the repositories the store manages (GDR-STORE-1), each addressed by a logical alias (GDR-STORE-30).
 * <p>
 * An entry maps an alias to a repository and a path inside it. Several aliases may share one repository when none of
 * their paths lies in another, and an alias may roll over: beside the one entry it starts with, it has an entry with a
 * day {@link StoreRepository#from() from} which its new documents are written to a further repository, and so on. The
 * registry is immutable and keeps the registration order. It is built by {@link #of(List, RemotePolicy)}, which checks
 * every entry against the rules of the registry and against the one {@link RemotePolicy} of the store: every
 * repository has a remote the policy permits (ADR-0002).
 *
 * @since 0.1
 */
public final class RepositoryRegistry {

    /**
     * The form of an alias, and of the id of an anchor provider ({@code anchor.provider}): lower-case letters, digits
     * and hyphens.
     */
    static final Pattern ALIAS = Pattern.compile("[a-z0-9-]+");

    /** The start of the detail of every refusal that names a repository by its alias. */
    private static final String DETAIL_PREFIX = "repository ";

    /** The start of the detail of every refusal that names an entry by its position. */
    private static final String POSITION_PREFIX = "repositories[";

    /** The entries in registration order. */
    private final List<StoreRepository> entries;

    /** The entries of every alias, the one it starts with first and the others by their day. */
    private final Map<String, List<StoreRepository>> byAlias;

    private RepositoryRegistry(List<StoreRepository> entries, Map<String, List<StoreRepository>> byAlias) {
        this.entries = entries;
        this.byAlias = byAlias;
    }

    /**
     * Builds a registry and checks every entry.
     * <p>
     * {@link StoreOutcome#MALFORMED}, with a detail that names the zero-based position of the entry
     * ({@code repositories[1]: duplicate alias}) and never a value:
     * <ul>
     * <li>an alias outside {@code [a-z0-9-]+}, or the alias {@value TypedLink#CATALOGS}, which is the first segment of
     * a catalog link ({@code reserved alias});</li>
     * <li>a path that is neither empty nor segments of the form {@code [a-z0-9-]+} separated by {@code /}
     * ({@code invalid path});</li>
     * <li>a second entry of an alias without a day, or with the day of another entry of the alias
     * ({@code duplicate alias});</li>
     * <li>an entry that shares its physical repository ({@link StoreRepository#physical()}) with an earlier one while
     * their paths are equal or one lies in the other ({@code a path that overlaps the path of an earlier entry of the
     * same repository});</li>
     * <li>an alias all of whose entries have a day, named by its first entry
     * ({@code a rollover of an alias without the repository it starts with}).</li>
     * </ul>
     * A blank confidentiality class, a remote that cannot be parsed as a Git URL and a remote that carries user
     * information are {@link StoreOutcome#MALFORMED} too; a remote the policy does not permit is the passed-on
     * {@link GitOutcome#REFUSED_BY_POLICY}. Their detail names the alias and never the remote.
     *
     * @param repositories the entries, in registration order; possibly empty
     * @param policy       the remote policy every remote must satisfy
     * @return {@link StoreOutcome#OK} with the registry, or the first refusal
     * @throws NullPointerException if {@code repositories}, one of its elements or {@code policy} is {@code null}
     */
    public static StoreResult<RepositoryRegistry> of(List<StoreRepository> repositories, RemotePolicy policy) {
        Objects.requireNonNull(repositories, "repositories");
        Objects.requireNonNull(policy, "policy");
        List<StoreRepository> registered = new ArrayList<>();
        Map<String, List<StoreRepository>> byAlias = new LinkedHashMap<>();
        for (int index = 0; index < repositories.size(); index++) {
            StoreRepository repository = Objects.requireNonNull(repositories.get(index), "repository");
            Optional<StoreResult<RepositoryRegistry>> refused = refusal(repository, index, registered, policy);
            if (refused.isPresent()) {
                return refused.get();
            }
            registered.add(repository);
            byAlias.computeIfAbsent(repository.alias(), _ -> new ArrayList<>()).add(repository);
        }
        for (int index = 0; index < registered.size(); index++) {
            if (byAlias.get(registered.get(index).alias()).stream().allMatch(entry -> entry.from() != null)) {
                return positioned(index, "a rollover of an alias without the repository it starts with");
            }
        }
        Map<String, List<StoreRepository>> ordered = new LinkedHashMap<>();
        byAlias.forEach((alias, entries) -> ordered.put(alias, entries.stream()
                .sorted(Comparator.comparing(StoreRepository::from, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList()));
        return StoreResult.ok(new RepositoryRegistry(List.copyOf(registered), ordered));
    }

    /** The refusal of one entry against the entries before it, or empty. */
    private static Optional<StoreResult<RepositoryRegistry>> refusal(StoreRepository repository, int index,
            List<StoreRepository> registered, RemotePolicy policy) {
        String alias = repository.alias();
        if (!ALIAS.matcher(alias).matches()) {
            return Optional.of(positioned(index, "invalid alias"));
        }
        if (TypedLink.CATALOGS.equals(alias)) {
            return Optional.of(positioned(index, "reserved alias"));
        }
        if (!StoreRepository.isPath(repository.path())) {
            return Optional.of(positioned(index, "invalid path"));
        }
        if (registered.stream().anyMatch(earlier -> earlier.alias().equals(alias)
                && Objects.equals(earlier.from(), repository.from()))) {
            return Optional.of(positioned(index, "duplicate alias"));
        }
        if (repository.confidentiality().isBlank()) {
            return Optional.of(StoreResult.of(StoreOutcome.MALFORMED, detail(alias, "blank confidentiality")));
        }
        URIish remote;
        try {
            remote = new URIish(repository.remote());
        } catch (URISyntaxException | NumberFormatException _) {
            // JGit 8.0.0 throws NumberFormatException, not URISyntaxException, for a port beyond int
            return Optional.of(StoreResult.of(StoreOutcome.MALFORMED, detail(alias, "malformed remote")));
        }
        if (remote.getUser() != null || remote.getPass() != null) {
            return Optional.of(StoreResult.of(StoreOutcome.MALFORMED,
                    detail(alias, "remote carries user information")));
        }
        if (!policy.permits(remote)) {
            return Optional.of(StoreResult.passOn(GitResult.of(GitOutcome.REFUSED_BY_POLICY,
                    detail(alias, "remote not permitted by the remote policy"))));
        }
        if (registered.stream().anyMatch(repository::overlaps)) {
            return Optional.of(positioned(index,
                    "a path that overlaps the path of an earlier entry of the same repository"));
        }
        return Optional.empty();
    }

    /** Builds the refusal of an entry named by its position: {@code repositories[<index>]: <problem>}. */
    private static StoreResult<RepositoryRegistry> positioned(int index, String problem) {
        return StoreResult.of(StoreOutcome.MALFORMED, POSITION_PREFIX + index + "]: " + problem);
    }

    /** Builds the detail of a refused repository: {@code repository <alias>: <problem>}, never naming the remote. */
    private static String detail(String alias, String problem) {
        return DETAIL_PREFIX + alias + ": " + problem;
    }

    /**
     * Returns the registered entries.
     *
     * @return the entries in registration order, unmodifiable
     */
    public List<StoreRepository> repositories() {
        return entries;
    }

    /**
     * Returns the repositories of a logical alias.
     *
     * @param alias the alias
     * @return the entries of the alias, the one it starts with first and each further one by its day; empty when no
     *         entry has that alias
     * @throws NullPointerException if {@code alias} is {@code null}
     */
    public List<StoreRepository> repositories(String alias) {
        return byAlias.getOrDefault(Objects.requireNonNull(alias, "alias"), List.of());
    }

    /**
     * Finds the repository an alias writes its new documents to at an instant: the entry with the latest day that is
     * not after the day of the instant in UTC, or the entry the alias starts with.
     *
     * @param alias the alias
     * @param now   the instant
     * @return the repository, or empty when no entry has that alias
     * @throws NullPointerException if an argument is {@code null}
     */
    public Optional<StoreRepository> current(String alias, Instant now) {
        LocalDate today = LocalDate.ofInstant(Objects.requireNonNull(now, "now"), ZoneOffset.UTC);
        @Nullable StoreRepository current = null;
        for (StoreRepository entry : repositories(alias)) {
            @Nullable LocalDate from = entry.from();
            if (from == null || !from.isAfter(today)) {
                current = entry;
            }
        }
        return Optional.ofNullable(current);
    }

    /**
     * Renders the registry by its entries, each without user information.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "RepositoryRegistry" + entries;
    }
}
