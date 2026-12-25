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
package de.cuioss.git.document.core.worktrees;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The installed {@code git} binary of the tests that compare the library with git or need a repository state only git
 * makes: a sparse checkout, a {@code reftable} repository with a linked working tree. Only a test starts a process,
 * never the library. A test that needs the binary is skipped through a JUnit assumption on {@link #installed()}.
 *
 * @param scratch the directory the output of each run is written to
 */
record InstalledGit(Path scratch) {

    /** The bound of every git process. */
    private static final long TIMEOUT_SECONDS = 30;

    /**
     * The exit code and the standard output of a git process that ended in time.
     *
     * @param exitCode the exit code
     * @param output   the standard output
     */
    record GitRun(int exitCode, String output) {
    }

    /**
     * Whether {@code git --version} runs and succeeds in time.
     *
     * @return whether a git binary is installed
     * @throws InterruptedException if the wait is interrupted
     */
    boolean installed() throws InterruptedException {
        try {
            return succeeds(List.of("--version"));
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * Whether a run ends in time with the exit code 0.
     *
     * @param arguments the arguments of git
     * @return whether git succeeded
     * @throws IOException          if the process cannot be started or its output cannot be read
     * @throws InterruptedException if the wait is interrupted
     */
    boolean succeeds(List<String> arguments) throws IOException, InterruptedException {
        return run(arguments).filter(result -> result.exitCode() == 0).isPresent();
    }

    /**
     * Runs git bounded by {@link #TIMEOUT_SECONDS}: its output goes to a file, so the deadline applies to the whole
     * run and a full pipe cannot block it, and a process that does not end in time or whose wait is interrupted is
     * terminated.
     *
     * @param arguments the arguments of git
     * @return the run, or empty if git did not end in time
     * @throws IOException          if the process cannot be started or its output cannot be read
     * @throws InterruptedException if the wait is interrupted
     */
    Optional<GitRun> run(List<String> arguments) throws IOException, InterruptedException {
        var output = Files.createTempFile(scratch, "git", ".out");
        var process = git(arguments).redirectOutput(output.toFile()).start();
        try {
            if (!process.waitFor(Duration.ofSeconds(TIMEOUT_SECONDS))) {
                return Optional.empty();
            }
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
        return Optional.of(new GitRun(process.exitValue(), Files.readString(output)));
    }

    /**
     * A git process isolated from the {@code GIT_*} environment of the build and from the system and user
     * configuration of the host ({@code GIT_CONFIG_NOSYSTEM}, and {@code GIT_CONFIG_GLOBAL} naming an empty file,
     * git-config(1)), with its errors discarded.
     */
    private ProcessBuilder git(List<String> arguments) throws IOException {
        var command = new ArrayList<String>();
        command.add("git");
        command.addAll(arguments);
        var builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().keySet().removeIf(key -> key.startsWith("GIT_"));
        var empty = scratch.resolve("empty.gitconfig");
        if (!Files.exists(empty)) {
            Files.createFile(empty);
        }
        builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
        builder.environment().put("GIT_CONFIG_GLOBAL", empty.toString());
        return builder;
    }
}
