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

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * The rule of a clone or cache directory that exists (GDR-CORE-3, GDR-CORE-8): it belongs to the account of the
 * process, and nobody else may write to it. A directory of another account holds a configuration, references and
 * objects that account chose, and one others may write to can be given them at any time; the operations read all of
 * them once they open the repository, so the rule is checked before.
 * <p>
 * The rule reads the directory itself, through {@code java.nio.file.attribute}:
 * <ul>
 * <li>The owner of the directory ({@link Files#getOwner}, given by the {@link Owners} of the operations) must equal
 * the account of the process: the principal the file system of the directory looks up for the system property
 * {@code user.name}, which the JDK takes from the account the process runs as. An account without a name, as a
 * container platform assigns it, has no such principal; the directory is then refused, since nothing says whose it
 * is.</li>
 * <li>With a POSIX view of the directory ({@link PosixFileAttributeView}), neither its group nor others may have the
 * write permission. A file system without that view, as on Windows, states no such permission, and only the owner is
 * compared.</li>
 * </ul>
 * A symbolic link is followed: the rule is that of the directory the repository is opened in. The directories and
 * files below it, and the directory above it, are not read: who may replace the directory itself is decided by its
 * parent, which the application provides.
 */
final class OwnDirectory {

    /** The rule of a directory of another account, after its path. */
    static final String OTHER_ACCOUNT = ": belongs to another account than the one of the process";

    /** The rule of a directory others may write to, after its path. */
    static final String WRITABLE_BY_OTHERS = ": others than its owner may write to it";

    /** The rule of a directory while the account of the process has no name to compare, after its path. */
    static final String UNKNOWN_ACCOUNT = ": the account of the process cannot be compared with its owner";

    private static final Set<PosixFilePermission> WRITE_OF_OTHERS =
            EnumSet.of(PosixFilePermission.GROUP_WRITE, PosixFilePermission.OTHERS_WRITE);

    private static final Set<PosixFilePermission> OF_THE_OWNER = EnumSet.of(PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE);

    private OwnDirectory() {
    }

    /** Gives the owner of a directory; the one of the operations is {@link Files#getOwner}. */
    @FunctionalInterface
    interface Owners {

        /**
         * Reads the owner of a directory.
         *
         * @param directory the directory
         * @return its owner
         * @throws IOException if the owner cannot be read
         */
        UserPrincipal of(Path directory) throws IOException;
    }

    /** The owners as the file system states them. */
    static final Owners FILE_SYSTEM = Files::getOwner;

    /**
     * Checks an existing directory against the rule.
     *
     * @param directory the directory, existing
     * @param owners    gives the owner of the directory
     * @return the rule the directory breaks, to be put after its path in a detail; empty when it keeps the rule
     * @throws IOException if the owner or the permissions cannot be read
     */
    static Optional<String> brokenRule(Path directory, Owners owners) throws IOException {
        UserPrincipal process;
        try {
            process = directory.getFileSystem().getUserPrincipalLookupService()
                    .lookupPrincipalByName(System.getProperty("user.name", ""));
        } catch (UserPrincipalNotFoundException | UnsupportedOperationException _) {
            return Optional.of(UNKNOWN_ACCOUNT);
        }
        if (!process.equals(owners.of(directory))) {
            return Optional.of(OTHER_ACCOUNT);
        }
        var posix = Files.getFileAttributeView(directory, PosixFileAttributeView.class);
        if (posix != null && posix.readAttributes().permissions().stream().anyMatch(WRITE_OF_OTHERS::contains)) {
            return Optional.of(WRITABLE_BY_OTHERS);
        }
        return Optional.empty();
    }

    /**
     * Creates a directory, with its missing parents, for its owner alone: on a file system with POSIX permissions
     * it has none for its group and for others from the moment it exists, whatever the file mode creation mask of the
     * process is, so nobody else can put a file into it before a repository is created there. A file system without
     * them creates the directory with its defaults.
     *
     * @param directory the directory to create
     * @return {@code true} if this call created the directory, {@code false} if something exists at its path
     * @throws IOException if the directory or a parent cannot be created
     */
    static boolean create(Path directory) throws IOException {
        Path parent = directory.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try {
            if (directory.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(OF_THE_OWNER));
            } else {
                Files.createDirectory(directory);
            }
            return true;
        } catch (FileAlreadyExistsException _) {
            return false;
        }
    }
}
