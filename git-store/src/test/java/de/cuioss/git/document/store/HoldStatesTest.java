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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;


import de.cuioss.git.document.store.BranchHoldTest.Keys;
import de.cuioss.git.document.store.BranchHoldTest.Paths;
import de.cuioss.git.document.store.HoldStates.Held;
import de.cuioss.git.document.testing.HermeticGitConfiguration;
import de.cuioss.git.document.testing.LocalRepository;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The judgements of commits kept for the hold (GDR-STORE-26): over generated histories, with merges, unsigned commits,
 * offenses and repairs, a commit is judged the same whether its history was judged before in any order or is judged at
 * once, and by the list it is judged with.
 */
@HermeticGitConfiguration
@EnableGeneratorController
@DisplayName("HoldStates: judgements kept between calls (GDR-STORE-26)")
class HoldStatesTest {

    private static final int COMMITS = 30;

    @TempDir
    Path temp;

    private static String word() {
        return Generators.strings("abcdefghijklmnopqrstuvwxyz", 8, 16).next();
    }

    private AllowedSigners signers(List<String> lines) throws IOException {
        var file = Files.write(temp.resolve(word() + ".allowed"), lines);
        var read = AllowedSigners.from(BranchHoldTest.configuration(file));
        assertTrue(read.isOk(), () -> "the list is read: " + read.detail());
        return Objects.requireNonNull(read.value());
    }

    /**
     * Commits of up to three parents, each changing at most one of the files to one of two contents or removing it, so
     * offenses, conflicts and repairs all occur; a third of the commits share the committer time of the one before.
     */
    static List<ObjectId> history(Repository repository, Keys keys, Paths paths, Random random) throws IOException {
        List<ObjectId> commits = new ArrayList<>();
        List<Map<String, String>> trees = new ArrayList<>();
        var names = List.of(paths.inside(), paths.outside(), paths.other());
        var contents = List.of(word(), word());
        var signingKeys = new ArrayList<>(List.of(keys.restricted(), keys.unrestricted(), keys.unrestricted()));
        signingKeys.add(null);
        var time = Instant.ofEpochSecond(1_500_000_000);
        for (int index = 0; index < COMMITS; index++) {
            Set<Integer> parents = new LinkedHashSet<>();
            int count = index == 0 ? 0 : List.of(1, 1, 1, 2, 2, 3).get(random.nextInt(6));
            for (int parent = 0; parent < count; parent++) {
                parents.add(Math.max(0, index - 1 - random.nextInt(4)));
            }
            Map<String, String> files = new LinkedHashMap<>(
                    parents.isEmpty() ? Map.of() : trees.get(parents.iterator().next()));
            var name = names.get(random.nextInt(names.size()));
            switch (random.nextInt(5)) {
                case 0 -> files.remove(name);
                case 1 -> {
                    // the tree of the first parent
                }
                default -> files.put(name, contents.get(random.nextInt(contents.size())));
            }
            time = random.nextInt(3) == 0 ? time : time.plusSeconds(1);
            commits.add(BranchHoldTest.commit(repository, "refs/side/" + index, time,
                    signingKeys.get(random.nextInt(signingKeys.size())), files,
                    parents.stream().map(commits::get).toArray(ObjectId[]::new)));
            trees.add(files);
        }
        return commits;
    }

    @RepeatedTest(5)
    @DisplayName("GDR-STORE-26: a commit is judged the same after any earlier judgements as at once")
    void judgedTheSameInAnyOrder(@LocalRepository Repository repository) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var random = new Random(Generators.integers().next());
        var commits = history(repository, keys, paths, random);
        var signers = signers(keys.lines(paths));
        var inOrder = new HoldStates(repository, signers, new BoundedTrees(repository));
        var shuffled = new HoldStates(repository, signers, new BoundedTrees(repository));
        var order = new ArrayList<>(commits);
        Collections.shuffle(order, random);

        Map<ObjectId, Optional<Held>> once = new LinkedHashMap<>();
        for (ObjectId commit : commits) {
            once.put(commit, new HoldStates(repository, signers, new BoundedTrees(repository)).judge(commit));
        }
        Map<ObjectId, Optional<Held>> later = new LinkedHashMap<>();
        for (ObjectId commit : commits) {
            later.put(commit, inOrder.judge(commit));
        }
        Map<ObjectId, Optional<Held>> mixed = new LinkedHashMap<>();
        for (ObjectId commit : order) {
            mixed.put(commit, shuffled.judge(commit));
        }

        assertAll(
                () -> assertEquals(once, later, "in the order they were written"),
                () -> assertEquals(once, mixed, "in any other order"));
    }

    @Test
    @DisplayName("GDR-STORE-26: the judgements belong to the list they were made with")
    void judgedWithItsList(@LocalRepository Repository repository) throws Exception {
        var keys = Keys.generate();
        var paths = Paths.generate();
        var ref = "refs/side/" + word();
        var root = BranchHoldTest.commit(repository, ref, keys.unrestricted(), Map.of(paths.outside(), word()));
        var tip = BranchHoldTest.commit(repository, ref, keys.restricted(), Map.of(paths.outside(), word()), root);
        var lines = keys.lines(paths);
        var strict = signers(lines);
        var again = signers(lines);
        var looser = signers(List.of(lines.get(1), lines.get(2),
                word() + "@example.org " + paths.restricted() + " " + TestKeys.ed25519().publicKeyLine()));
        var states = new HoldStates(repository, strict, new BoundedTrees(repository));
        var ofLooser = new HoldStates(repository, looser, new BoundedTrees(repository));

        var held = states.judge(tip);
        var released = ofLooser.judge(tip);

        assertAll(
                () -> assertEquals(Optional.of(new Held(root, tip)), held, "held before the offending commit"),
                () -> assertTrue(states.offending(tip), "the tip is offending itself"),
                () -> assertEquals(Optional.empty(), released, "not offending under the other list"),
                () -> assertTrue(states.judgedWith(again), "the same lines are the same list"),
                () -> assertEquals(List.of(false, true), List.of(states.judgedWith(looser),
                        ofLooser.judgedWith(looser)), "other lines are another list"));
    }
}
