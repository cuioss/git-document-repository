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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;


import de.cuioss.git.document.testing.LocalRemote;
import de.cuioss.git.document.testing.MalformedObjects;
import de.cuioss.git.document.testing.Remote;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.errors.InvalidObjectIdException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.RefSpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Cross-check of what {@link UnparsableBranchRemote} scripts: what the fetch of JGit 8.0.0 does behind a Git server
 * that serves a branch whose tip JGit cannot parse. The remote is served by the installed {@code git upload-pack},
 * which sends the commit as it is; the client is JGit itself, since the operations of {@code git-core} refuse to
 * run a server program. The fetch of both branches ends with JGit's unchecked
 * {@code InvalidObjectIdException}, which the operations answer as {@code FAILED} naming that class, and the fetch of the other branch alone succeeds.
 */
@DisplayName("NEW-STORE-D-1: the fetch of JGit behind git upload-pack, at a tip JGit cannot parse")
@EnableGeneratorController
class UnparsableTipBehindGitTest {

    private static final String ORIGIN = "origin";

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    @TempDir
    Path temp;


    @Test
    @DisplayName("the fetch of every branch ends at the commit, the fetch of the other branch alone succeeds")
    void fetchEndsAtTheCommit(@Remote LocalRemote remote) throws Exception {
        ExternalTools.assumeCrossCheck(ExternalTools.onPath("git").isPresent(), "git is not on the path");
        var source = remote.repository();
        var intact = Constants.R_HEADS + "b" + word();
        var broken = Constants.R_HEADS + "a" + word();
        ObjectId intactId = MalformedObjects.commit(source, MalformedObjects.emptyTree(source), "intact");
        MalformedObjects.writeLooseRef(source, intact, intactId);
        ObjectId brokenId;
        try (RevWalk walk = new RevWalk(source)) {
            brokenId = MalformedObjects.parentLikeLineCommit(source, walk.parseCommit(intactId).getTree());
        }
        MalformedObjects.writeLooseRef(source, broken, brokenId);

        try (Repository client = new FileRepositoryBuilder().setGitDir(temp.resolve("client.git").toFile()).setBare()
                     .build()) {
            client.create(true);
            var config = client.getConfig();
            config.setString("remote", ORIGIN, "url", remote.uri().toString());
            // JGit 8.0.0 TransportLocal.openFetch serves in process for "git-upload-pack" and "git upload-pack" and
            // runs every other value in a shell
            config.setString("remote", ORIGIN, "uploadpack", "exec git upload-pack");
            config.save();
            try (Git git = new Git(client)) {
                var both = git.fetch().setRemote(ORIGIN)
                        .setRefSpecs(new RefSpec("+refs/heads/*:refs/fetched/heads/*"));
                var alone = git.fetch().setRemote(ORIGIN)
                        .setRefSpecs(new RefSpec("+" + intact + ":refs/fetched/heads/alone"));

                var ended = assertThrows(IllegalArgumentException.class, both::call,
                        "the fetch of both branches ends at the commit");
                alone.call();

                assertAll(
                        () -> assertInstanceOf(InvalidObjectIdException.class, ended,
                                "with the exception of the commit JGit cannot parse"),
                        () -> assertNull(client.exactRef("refs/fetched/" + broken.substring(Constants.R_REFS.length())),
                                "the branch of the commit is not written"),
                        () -> assertEquals(intactId, client.exactRef("refs/fetched/heads/alone").getObjectId(),
                                "the other branch is fetched alone"));
            }
        }
    }
}
