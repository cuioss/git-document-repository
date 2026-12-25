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
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;


import org.eclipse.jgit.transport.URIish;
import org.jspecify.annotations.Nullable;

/**
 * The key of the physical repository a remote names ({@link StoreRepository#physical()}): two remotes with one key
 * are one repository, so their aliases share its tree and its branch namespace (GDR-STORE-30).
 */
final class RemoteKey {

    /** The leading {@code <scheme>://} of a remote, in any case. */
    private static final Pattern SCHEME = Pattern.compile("([A-Za-z][A-Za-z0-9+.-]*)://");

    /** The scheme of a local repository's key, and of a {@code file} URL. */
    private static final String FILE_SCHEME = "file";

    /** A run of separators in a local path. */
    private static final Pattern REPEATED_SEPARATOR = Pattern.compile("/{2,}");

    /** The scheme the scp-like {@code [user@]host:path} is read with. */
    private static final String SSH_SCHEME = "ssh";

    /** The schemes whose path ends at its first {@code ?} or {@code #}: a query or a fragment of a URL. */
    private static final Set<String> CUT_SCHEMES = Set.of("http", "https");

    /** The default port of each scheme a Git remote uses, dropped from a normalised remote. */
    private static final Map<String, Integer> DEFAULT_PORTS = Map.of("http", 80, "https", 443, SSH_SCHEME, 22,
            "git", 9418);

    private RemoteKey() {
    }

    /**
     * The form of a remote two spellings of one repository share, derived from JGit's {@link URIish}, the parser the
     * registry and {@code RemotePolicy.permits} read a remote with, never from {@link java.net.URI}: a remote that
     * {@code java.net.URI} rejects, such as one with a space in its path, is normalised like any other.
     * <p>
     * The key conflates these spellings only: case, a default port, a trailing {@code .git} or {@code /}, the scp-like
     * form, a {@code file} URL of a local path, a run of {@code /} in a local path, percent-encoding in a URL, a user,
     * and for {@code http} and {@code https} a query or a fragment. It
     * does not conflate a relative and an absolute path, {@code ..}, doubled {@code /} segments of a remote with a
     * host, symbolic links, host aliases or {@code https} against {@code ssh}: each of these stays a remote of its
     * own. The one exception is the scp-like form, whose relative and absolute path are one key; no {@code RemotePolicy} permits such a remote, so the
     * registry holds none.
     * <p>
     * A local repository, a plain path or a {@code file} URL without a host, has the key {@code file:} and its path, so
     * {@code /repos/x} and {@code file:///repos/x} are one repository. JGit 8.0.0 takes a plain path literally (its
     * pattern {@code LOCAL_FILE}, no unescaping), so a {@code #} or {@code ?} in it is part of the path, and
     * {@code /repos/a#b} and {@code /repos/a} stay two repositories; it unescapes the path of a {@code file} URL
     * ({@code %20} is a space), as Git does. Any other remote has the key {@code <scheme>://<host>[:<port>]<path>}: the
     * scheme and the host lower-cased, the default port of the scheme dropped, the user dropped, the scp-like
     * {@code [user@]host:path}, which {@code URIish} reads with no scheme, read as {@code ssh://host/path}, and for
     * {@code http} and {@code https} the path cut at its first {@code ?} or {@code #} of the raw path, a query or a
     * fragment no Git server reads as part of the repository. In every key a trailing {@code /} and {@code .git} are
     * removed from the path, in any order, and the path is lower-cased. The path is compared case-insensitively on
     * purpose, the safe direction: two remotes a case-sensitive server tells apart are then refused as one namespace,
     * which costs a configuration a rename, while the opposite error would let two kinds share the branches of one
     * repository.
     * <p>
     * JGit 8.0.0 recognises a scheme in lower case only ({@code SCHEME_P} {@code [a-z][a-z0-9+-]+}) and would read
     * {@code HTTPS://host/x} as a relative local path, so the scheme is lower-cased before the remote is parsed. A remote
     * {@code URIish} does not parse, which the registry never holds, is compared lower-cased as it is.
     * <p>
     * The remote is not stripped: the registry holds it verbatim and parses it with {@code new URIish(remote)}, and the
     * key follows what the registry holds. JGit 8.0.0 {@code URIish(String)} trims nothing either, so whitespace stays
     * part of the remote: {@code /repos/x} and {@code "/repos/x "} are two local paths (its pattern {@code LOCAL_FILE}
     * keeps the trailing space in the path) and two repositories; {@code "https://host/x "} keeps the space in its path
     * (pattern {@code FULL_URI}); a remote with leading whitespace never matches {@code FULL_URI}, whose scheme starts at
     * the first character, so {@code " https://host/x"} is read as a relative local path, as the registry reads it, and
     * is not one repository with {@code https://host/x}; and the scp-like {@code " host:x"} keeps the space in its host
     * (pattern {@code RELATIVE_SCP_URI}), so it is not one repository with {@code host:x}.
     *
     * @param remote the remote as registered
     * @return the normalised form, used only for the comparison and never in a detail (GDR-NFR-3)
     */
    static String of(String remote) {
        String spelled = withLowerCaseScheme(remote);
        URIish uri;
        try {
            uri = new URIish(spelled);
        } catch (URISyntaxException | NumberFormatException _) {
            // JGit 8.0.0 throws NumberFormatException, not URISyntaxException, for a port beyond int
            return trimmedPath(spelled.toLowerCase(Locale.ROOT));
        }
        @Nullable String scheme = uri.getScheme();
        @Nullable String host = uri.getHost();
        String path = Objects.requireNonNullElse(uri.getPath(), "");
        if (host == null || host.isEmpty()) {
            String local = scheme == null || FILE_SCHEME.equals(scheme) ? FILE_SCHEME + ":" : scheme + "://";
            // a file system reads a run of separators as one, a server need not
            String single = REPEATED_SEPARATOR.matcher(path.toLowerCase(Locale.ROOT))
                    .replaceAll("/"); // NOSONAR java:S1075 - the separator of a path, not a delimiter to configure
            return local + trimmedPath(single);
        }
        String effective = scheme == null ? SSH_SCHEME : scheme;
        if (CUT_SCHEMES.contains(effective)) {
            try {
                path = Objects.requireNonNullElse(
                        uri.setRawPath(withoutQueryAndFragment(Objects.requireNonNullElse(uri.getRawPath(), "")))
                                .getPath(),
                        "");
            } catch (URISyntaxException _) {
                // the raw path parsed once already; a cut prefix of it unescapes as well
                return trimmedPath(spelled.toLowerCase(Locale.ROOT));
            }
        }
        if (!path.startsWith("/")) {
            path = "/" + path; // NOSONAR java:S1075 - the separator of a URI path, not a file-system delimiter
        }
        int port = uri.getPort();
        String lowerHost = host.toLowerCase(Locale.ROOT);
        String authority = port < 0 || port == DEFAULT_PORTS.getOrDefault(effective, -1) ? lowerHost
                : lowerHost + ":" + port;
        return effective + "://" + authority + trimmedPath(path.toLowerCase(Locale.ROOT));
    }

    /** A remote whose leading {@code <scheme>://} is lower-cased, as JGit 8.0.0 {@link URIish} requires. */
    private static String withLowerCaseScheme(String remote) {
        var scheme = SCHEME.matcher(remote);
        if (!scheme.lookingAt()) {
            return remote;
        }
        return scheme.group(1).toLowerCase(Locale.ROOT) + remote.substring(scheme.group(1).length());
    }

    /** A raw path before its first {@code ?} or {@code #}. */
    private static String withoutQueryAndFragment(String rawPath) {
        int end = rawPath.length();
        for (int i = 0; i < rawPath.length(); i++) {
            char c = rawPath.charAt(i);
            if (c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        return rawPath.substring(0, end);
    }

    /** A path without its trailing {@code /} and {@code .git}, in any order and repetition. */
    private static String trimmedPath(String path) {
        String trimmed = path;
        boolean changed = true;
        while (changed) {
            changed = false;
            if (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
                changed = true;
            }
            if (trimmed.endsWith(".git")) {
                trimmed = trimmed.substring(0, trimmed.length() - ".git".length());
                changed = true;
            }
        }
        return trimmed;
    }
}
