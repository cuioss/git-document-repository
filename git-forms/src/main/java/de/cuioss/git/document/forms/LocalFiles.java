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
package de.cuioss.git.document.forms;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;


import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.jspecify.annotations.Nullable;

/**
 * What the main classes of the module read from the local file system ({@link VerifyOutput}, {@link ListDocuments}): a
 * file given as an argument or named by the configuration, bounded and never through a symbolic link, and the
 * repository at a git directory, opened on a {@link RefusingFS}. Every refusal is a result whose detail names the
 * argument or the configured path and the problem, never content.
 */
final class LocalFiles {

    private LocalFiles() {
    }

    /**
     * Reads a file of at most a number of bytes, never through a symbolic link: a path of which a checked component,
     * the file or a parent directory, is a symbolic link is refused unread.
     *
     * @param base     the directory the file is named in, whose own path is taken as given and not checked for
     *                 links; {@code null} for a file named by an argument, every component of whose path is checked
     * @param file     the path of the file, below {@code base} when one is given
     * @param name     what a refusal names: the argument, or the path the configuration references the file by
     * @param maxBytes the largest size read; at most one byte more is read from the file
     * @return {@link FormsOutcome#OK} with the content, or the passed-on {@link StoreOutcome#MALFORMED} for a file
     *         that is missing, not readable, a symbolic link or reached through one, or larger than {@code maxBytes}
     */
    static FormsResult<byte[]> read(@Nullable Path base, Path file, String name, int maxBytes) {
        if (holdsSymbolicLink(base, file)) {
            return malformed(name, "a symbolic link, not read");
        }
        Path resolved = base == null ? file : base.resolve(file);
        byte[] content;
        try (SeekableByteChannel channel = Files.newByteChannel(resolved, StandardOpenOption.READ,
                     LinkOption.NOFOLLOW_LINKS); InputStream in = Channels.newInputStream(channel)) {
            content = in.readNBytes(maxBytes + 1);
        } catch (NoSuchFileException _) {
            return malformed(name, "missing file");
        } catch (IOException _) {
            return malformed(name, "not readable");
        }
        if (content.length > maxBytes) {
            return malformed(name, "too large, more than " + maxBytes + " bytes");
        }
        return FormsResult.ok(content);
    }

    /**
     * Reads a file the configuration references by a path relative to the configuration directory, as
     * {@link #read(Path, Path, String, int)} reads it: bounded, and never through a symbolic link below the directory.
     *
     * @param directory the configuration directory
     * @param reference the relative path of the file, which a refusal names
     * @param maxBytes  the largest size read
     * @return {@link FormsOutcome#OK} with the content, or the passed-on {@link StoreOutcome#MALFORMED}, also for a
     *         reference that is no path of the file system, which the detail does not carry
     */
    static FormsResult<byte[]> read(Path directory, String reference, int maxBytes) {
        Path file;
        try {
            file = Path.of(reference);
        } catch (InvalidPathException _) {
            return malformed("reference", "not a valid path");
        }
        return read(directory, file, reference, maxBytes);
    }

    /**
     * Whether a component of a path as given is a symbolic link: each prefix, from the first element of {@code file}
     * down to the file itself, is tested without following a link. The path is neither normalised nor resolved, which
     * would hide a link; a prefix that does not exist is no link, so a missing file stays a missing file.
     *
     * @param base the directory the prefixes start from, itself not tested; {@code null} to start from the root of
     *             {@code file}, or from its first element when it is relative
     * @param file the path whose components are tested
     * @return whether one of them is a symbolic link
     */
    static boolean holdsSymbolicLink(@Nullable Path base, Path file) {
        @Nullable Path prefix = base == null ? file.getRoot() : base;
        for (Path element : file) {
            prefix = prefix == null ? element : prefix.resolve(element);
            if (Files.isSymbolicLink(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Opens the repository at a git directory on a {@link RefusingFS}, which runs no hook and no external program.
     *
     * @param gitDir the git directory
     * @return the repository, which the caller closes; empty when the directory holds none or cannot be opened
     */
    static Optional<Repository> repository(Path gitDir) {
        try {
            return Optional.of(new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setFS(new RefusingFS())
                    .setMustExist(true).build());
        } catch (IOException | IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    private static <T> FormsResult<T> malformed(String name, String problem) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, name + ": " + problem));
    }
}
