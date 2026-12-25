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
import java.time.LocalDate;
import java.time.Period;
import java.util.Arrays;
import java.util.Objects;
import java.util.regex.Pattern;


import org.eclipse.jgit.transport.URIish;
import org.jspecify.annotations.Nullable;

/**
 * A repository of the registry (GDR-STORE-1), as one logical alias names it (GDR-STORE-30): the alias, the remote, the
 * path inside the repository below which the content of the alias lies, the confidentiality class, the optional
 * retention period and, for a repository an alias rolls over to, the day from which it takes the new documents.
 * <p>
 * Several aliases may name one remote with paths of which none lies in another, and one alias may name several
 * repositories, one without {@code from} and each further one with a {@code from} of its own. The record checks only
 * that the alias, the remote, the path and the confidentiality class are present; the rules of the registry (the form
 * and the uniqueness of the alias, the form of the path, the overlap of two paths, the remote and the remote policy)
 * are checked by {@link RepositoryRegistry#of(java.util.List, de.cuioss.git.document.core.RemotePolicy)}. The store only
 * reports the retention period; the operator deletes the repository after it.
 *
 * @param alias           the logical alias, used to address the content and in links
 * @param remote          the remote: an {@code https} URL or the path of a local bare repository
 * @param path            the path inside the repository below which the content of the alias lies: segments of the
 *                        form {@code [a-z0-9-]+} separated by {@code /}, or the empty text for the root
 * @param confidentiality the confidentiality class, a name the application maps to access rules
 * @param retention       the retention period; {@code null} when the repository has none
 * @param from            the day, in UTC, from which the alias writes its new documents to this repository;
 *                        {@code null} for the repository the alias starts with
 * @since 0.1
 */
public record StoreRepository(String alias, String remote, String path, String confidentiality,
@Nullable Period retention, @Nullable LocalDate from) {

    /** The form of a segment of a path: lower-case letters, digits and hyphens. */
    private static final Pattern SEGMENT = Pattern.compile("[a-z0-9-]+");

    /**
     * Checks that the alias, the remote, the path and the confidentiality class are present.
     *
     * @param alias           the alias
     * @param remote          the remote
     * @param path            the path
     * @param confidentiality the confidentiality class
     * @param retention       the retention period, or {@code null}
     * @param from            the day of the rollover, or {@code null}
     * @throws NullPointerException if {@code alias}, {@code remote}, {@code path} or {@code confidentiality} is
     *                              {@code null}
     */
    public StoreRepository {
        Objects.requireNonNull(alias, "alias");
        Objects.requireNonNull(remote, "remote");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(confidentiality, "confidentiality");
    }

    /**
     * Creates the repository an alias starts with, its content at the root of the repository.
     *
     * @param alias           the alias
     * @param remote          the remote
     * @param confidentiality the confidentiality class
     * @param retention       the retention period, or {@code null}
     * @throws NullPointerException if {@code alias}, {@code remote} or {@code confidentiality} is {@code null}
     */
    public StoreRepository(String alias, String remote, String confidentiality, @Nullable Period retention) {
        this(alias, remote, "", confidentiality, retention, null);
    }

    /**
     * Tells whether a text is a path of a registry entry.
     *
     * @param path the text
     * @return whether it is empty, the root, or segments of the form {@code [a-z0-9-]+} separated by {@code /}
     * @throws NullPointerException if {@code path} is {@code null}
     */
    public static boolean isPath(String path) {
        // the limit keeps a leading, a doubled and a trailing separator as an empty segment, which is none
        return path.isEmpty()
                || Arrays.stream(path.split("/", -1)).allMatch(segment -> SEGMENT.matcher(segment).matches());
    }

    /**
     * Returns the key of the physical repository the remote names: two entries with one key are one repository, also
     * when their remotes differ in case, a default port, a trailing {@code .git} or {@code /}, the scp-like form, a
     * {@code file} URL of a local path, percent-encoding in a URL, a user, or for {@code http} and {@code https} a
     * query or a fragment.
     *
     * @return the key, for comparison only: it is derived from the remote and never part of a detail or a log record
     *         (GDR-NFR-3)
     */
    public String physical() {
        return RemoteKey.of(remote);
    }

    /**
     * Tells whether this entry and another share files: they name one physical repository, and their paths are equal
     * or one lies in the other. The root lies around every path.
     *
     * @param other the other entry
     * @return whether the content of the two would lie in one directory
     * @throws NullPointerException if {@code other} is {@code null}
     */
    public boolean overlaps(StoreRepository other) {
        Objects.requireNonNull(other, "other");
        return physical().equals(other.physical()) && (within(path, other.path) || within(other.path, path));
    }

    /** Whether a path is another one or lies below it. */
    private static boolean within(String path, String around) {
        return around.isEmpty() || path.equals(around) || path.startsWith(around + "/");
    }

    /**
     * Renders the repository with its remote reduced to scheme, host, port and path (GDR-NFR-3): the user, the
     * password, the query and the fragment of the remote are never rendered, so a token carried in any of them does
     * not reach a log record. A remote that cannot be parsed, or whose {@code ?} or {@code #} precedes an {@code @}
     * before the first {@code /}, is rendered as {@code (malformed)}.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "StoreRepository[alias=" + alias + ", remote=" + rendered(remote) + ", path=" + path
                + ", confidentiality=" + confidentiality + ", retention=" + retention + ", from=" + from + "]";
    }

    /**
     * Renders a remote as scheme, host, port and path only.
     * <p>
     * JGit 8.0.0 {@link URIish} knows no query and no fragment: it keeps both in its path, and in its host when no
     * {@code /} precedes them ({@code https://host?token=secret}). A remote with a scheme is therefore reduced before it
     * is parsed ({@link #withoutSecrets}), and one whose {@code ?} or {@code #} precedes an {@code @} before the first
     * {@code /} is ambiguous and rendered as {@code (malformed)}; the path of any other remote is cut at its first
     * {@code ?} or {@code #} before it is rendered. Encoded delimiters ({@code %3F}, {@code %23}) are part of the path
     * and stay.
     *
     * @param remote the remote
     * @return the scheme, host, port and path of the remote, or {@code (malformed)} when it cannot be parsed or is
     *         ambiguous
     */
    private static String rendered(String remote) {
        try {
            URIish parsed = new URIish(withoutSecrets(remote));
            // URIish.toString renders the raw path of a URL with a scheme and the decoded path of any other remote
            String path = parsed.getScheme() != null ? parsed.getRawPath() : parsed.getPath();
            return parsed.setUser(null).setPass(null).setPath(withoutQueryAndFragment(path)).toString();
        } catch (URISyntaxException | NumberFormatException _) {
            // JGit 8.0.0 throws NumberFormatException, not URISyntaxException, for a port beyond int
            return "(malformed)";
        }
    }

    /**
     * Reduces a remote with a scheme ({@code <scheme>://}) to scheme, host, port and path before it is parsed.
     * <p>
     * The authority ends at the first {@code /}, {@code ?} or {@code #} after the scheme, and the user information,
     * everything of the authority up to its last {@code @}, is looked for inside the authority only and dropped, so an
     * {@code @} of a query or a fragment is never read as the end of user information. Where a {@code ?} or {@code #}
     * precedes an {@code @} that lies before the first {@code /}, the text is ambiguous (a password holding the
     * delimiter, or a query holding an {@code @}) and the remote is refused as malformed rather than rendering any text
     * after the delimiter. The rest is cut at its first {@code ?} or {@code #}. A remote without a scheme is returned
     * unchanged.
     *
     * @param remote the remote
     * @return the remote without user information, query and fragment
     * @throws URISyntaxException if a {@code ?} or {@code #} precedes an {@code @} before the first {@code /}
     */
    private static String withoutSecrets(String remote) throws URISyntaxException {
        int scheme = remote.indexOf("://");
        if (scheme <= 0 || !remote.substring(0, scheme).matches("[A-Za-z][A-Za-z0-9+.-]*")) {
            return remote;
        }
        int authority = scheme + 3;
        int slash = remote.indexOf('/', authority);
        int beforePath = slash < 0 ? remote.length() : slash;
        int at = remote.lastIndexOf('@', beforePath - 1);
        int delimiter = firstQueryOrFragment(remote, authority, beforePath);
        if (at >= authority && delimiter >= 0 && delimiter < at) {
            // the input is not named: it may carry the secret
            throw new URISyntaxException("remote", "ambiguous user information");
        }
        int hostStart = at >= authority ? at + 1 : authority;
        String rest = remote.substring(hostStart);
        return remote.substring(0, authority) + withoutQueryAndFragment(rest);
    }

    /**
     * Finds the first {@code ?} or {@code #} of a text between two positions.
     *
     * @param text  the text
     * @param start the first position searched
     * @param end   the position after the last one searched
     * @return the position of the first {@code ?} or {@code #}, or {@code -1} when there is none
     */
    private static int firstQueryOrFragment(String text, int start, int end) {
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (c == '?' || c == '#') {
                return i;
            }
        }
        return -1;
    }

    /**
     * Cuts a path at its first {@code ?} or {@code #}.
     *
     * @param path the path, or {@code null}
     * @return the path before its query and fragment, or {@code null} for a {@code null} path
     */
    private static @Nullable String withoutQueryAndFragment(@Nullable String path) {
        if (path == null) {
            return null;
        }
        int end = path.length();
        int query = path.indexOf('?');
        if (query >= 0) {
            end = query;
        }
        int fragment = path.indexOf('#');
        if (fragment >= 0 && fragment < end) {
            end = fragment;
        }
        return path.substring(0, end);
    }
}
