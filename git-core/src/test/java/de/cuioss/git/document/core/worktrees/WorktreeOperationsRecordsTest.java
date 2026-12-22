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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;


import de.cuioss.git.document.core.RepositoryOperations.Identity;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.GitCommitInput;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.Worktree;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.WorktreeAddInput;
import de.cuioss.git.document.core.worktrees.WorktreeOperations.WorktreeStatus;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The behaviour the value records of {@link WorktreeOperations} add: equality over every component, the builders
 * building the value the canonical constructor builds, the null checks naming the missing component, also through the
 * builder, and the sorted, unmodifiable defensive copy of the status sets. Every value is generated; the component
 * names the refusal tests assert are contract vocabulary rather than test data.
 */
@EnableGeneratorController
@DisplayName("WorktreeOperations value records")
class WorktreeOperationsRecordsTest {

    /** No text twice, so that generated paths of one test never collide. */
    private static final TypedGenerator<String> TEXTS = Generators.uniqueValues(Generators.letterStrings(1, 20));

    private static String text() {
        return TEXTS.next();
    }

    private static Path path() {
        return Path.of(text());
    }

    private static Identity identity() {
        return new Identity(text(), text());
    }

    @Test
    @DisplayName("worktrees are equal with equal hash codes exactly when every component is equal")
    void worktreeEqualsOverEveryComponent() {
        var path = path();
        var name = text();
        var branch = text();
        var head = text();
        var main = Generators.booleans().next();
        var locked = Generators.booleans().next();
        var prunable = Generators.booleans().next();
        var worktree = new Worktree(path, name, branch, head, main, locked, prunable);

        var built = Worktree.builder().path(path).name(name).branch(branch).head(head).main(main).locked(locked)
                .prunable(prunable).build();
        var differing = List.of(
                new Worktree(Path.of(path + text()), name, branch, head, main, locked, prunable),
                new Worktree(path, name + text(), branch, head, main, locked, prunable),
                new Worktree(path, name, branch + text(), head, main, locked, prunable),
                new Worktree(path, name, branch, head + text(), main, locked, prunable),
                new Worktree(path, name, branch, head, !main, locked, prunable),
                new Worktree(path, name, branch, head, main, !locked, prunable),
                new Worktree(path, name, branch, head, main, locked, !prunable),
                new Worktree(path, null, null, null, main, locked, prunable));

        assertAll(
                () -> assertEquals(worktree, built, "the builder builds the same worktree value"),
                () -> assertEquals(worktree.hashCode(), built.hashCode(), "equal worktrees have equal hash codes"),
                () -> assertAll(differing.stream().<Executable>map(other -> () -> assertNotEquals(worktree, other,
                        "a worktree differing in one component is not equal: " + other))));
    }

    @Test
    @DisplayName("GDR-CORE-14: statuses with the same paths are equal whatever the order or type of the input sets")
    void worktreeStatusEqualsOverPaths() {
        var paths = new HashSet<String>();
        while (paths.size() < 3) {
            paths.add(text());
        }
        var reversed = new TreeSet<String>(Comparator.reverseOrder());
        reversed.addAll(paths);
        var status = new WorktreeStatus(paths, Set.of(), paths, Set.of(), paths);

        var same = new WorktreeStatus(reversed, new HashSet<>(), reversed, new TreeSet<>(), reversed);
        var moved = new WorktreeStatus(Set.of(), paths, paths, Set.of(), paths);

        assertAll(
                () -> assertEquals(status, same, "the same paths make an equal status"),
                () -> assertEquals(status.hashCode(), same.hashCode(), "equal statuses have equal hash codes"),
                () -> assertEquals(List.copyOf(new TreeSet<>(paths)), List.copyOf(same.changed()),
                        "a reverse-ordered input is stored sorted by path"),
                () -> assertNotEquals(status, moved, "the same paths in another set make another status"));
    }

    @Test
    @DisplayName("the worktree builder refuses a missing path")
    void worktreeBuilderRefusesMissingPath() {
        var builder = Worktree.builder().name(text());

        var refusal = assertThrows(NullPointerException.class, builder::build, "the builder names the missing path");

        assertEquals("path", refusal.getMessage(), "the refusal names the missing path");
    }

    @Test
    @DisplayName("the worktree add builder builds the constructor value")
    void worktreeAddInputBuilderEqualsConstructor() {
        var root = path();
        var path = path();
        var branch = text();
        var createBranch = Generators.booleans().next();
        var startPoint = text();

        var built = WorktreeAddInput.builder()
                .root(root)
                .path(path)
                .branch(branch)
                .createBranch(createBranch)
                .startPoint(startPoint)
                .build();
        var constructed = new WorktreeAddInput(root, path, branch, createBranch, startPoint);

        assertEquals(constructed, built, "the builder builds the same add input");
    }

    @Test
    @DisplayName("the worktree add builder refuses a missing root")
    void worktreeAddInputBuilderRefusesMissingRoot() {
        var builder = WorktreeAddInput.builder()
                .path(path())
                .createBranch(false)
                .startPoint(text());

        var refusal = assertThrows(NullPointerException.class, builder::build, "the builder names the missing root");

        assertEquals("root", refusal.getMessage(), "the refusal names the missing root");
    }

    @Test
    @DisplayName("the worktree add input refuses a missing path and a missing start point")
    void worktreeAddInputRefusesMissingPathAndStartPoint() {
        var root = path();
        var path = path();
        var startPoint = text();

        var missingPath = assertThrows(NullPointerException.class,
                () -> new WorktreeAddInput(root, null, null, false, startPoint), "a missing path is refused");
        var missingStartPoint = assertThrows(NullPointerException.class,
                () -> new WorktreeAddInput(root, path, null, false, null), "a missing start point is refused");

        assertAll(
                () -> assertEquals("path", missingPath.getMessage(), "the refusal names the missing path"),
                () -> assertEquals("startPoint", missingStartPoint.getMessage(),
                        "the refusal names the missing start point"));
    }

    @Test
    @DisplayName("GDR-CORE-14: the working-tree status refuses every missing set and every missing path")
    void worktreeStatusRefusesMissingSets() {
        var paths = Set.of(text());
        var withNull = new HashSet<String>();
        withNull.add(null);

        var missingChanged = assertThrows(NullPointerException.class,
                () -> new WorktreeStatus(null, paths, paths, paths, paths), "missing changed paths are refused");
        var missingUntracked = assertThrows(NullPointerException.class,
                () -> new WorktreeStatus(paths, null, paths, paths, paths), "missing untracked paths are refused");
        var missingDeleted = assertThrows(NullPointerException.class,
                () -> new WorktreeStatus(paths, paths, null, paths, paths), "missing deleted paths are refused");
        var missingConflicting = assertThrows(NullPointerException.class,
                () -> new WorktreeStatus(paths, paths, paths, null, paths), "missing conflicting paths are refused");
        var missingIgnored = assertThrows(NullPointerException.class,
                () -> new WorktreeStatus(paths, paths, paths, paths, null), "missing ignored paths are refused");

        assertAll(
                () -> assertEquals("changed", missingChanged.getMessage(), "the refusal names the changed set"),
                () -> assertEquals("untracked", missingUntracked.getMessage(), "the refusal names the untracked set"),
                () -> assertEquals("deleted", missingDeleted.getMessage(), "the refusal names the deleted set"),
                () -> assertEquals("conflicting", missingConflicting.getMessage(),
                        "the refusal names the conflicting set"),
                () -> assertEquals("ignored", missingIgnored.getMessage(), "the refusal names the ignored set"),
                () -> assertThrows(NullPointerException.class,
                        () -> new WorktreeStatus(withNull, paths, paths, paths, paths), "a missing path is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new WorktreeStatus(paths, paths, paths, withNull, paths),
                        "a missing conflicting path is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new WorktreeStatus(paths, paths, paths, paths, withNull),
                        "a missing ignored path is refused"));
    }

    @Test
    @DisplayName("GDR-CORE-14: the working-tree status keeps a sorted copy that neither the caller nor a reader changes")
    void worktreeStatusCopiesSortedAndUnmodifiable() {
        var changed = new HashSet<String>();
        while (changed.size() < 3) {
            changed.add(text());
        }
        var expected = List.copyOf(new TreeSet<>(changed));

        var status = new WorktreeStatus(changed, new HashSet<>(changed), new HashSet<>(changed),
                new HashSet<>(changed), new HashSet<>(changed));
        // longer than every path of the set, so the input set changes for certain
        var longest = changed.stream().max(Comparator.comparingInt(String::length)).orElseThrow();
        changed.add(longest + text());
        var changedPaths = status.changed();
        var untrackedPaths = status.untracked();
        var deletedPaths = status.deleted();
        var conflictingPaths = status.conflicting();
        var ignoredPaths = status.ignored();
        var everyPath = status.all();
        var addition = text();
        var first = expected.getFirst();

        assertAll(
                () -> assertEquals(expected.size() + 1, changed.size(), "the input set has changed"),
                () -> assertEquals(expected, List.copyOf(changedPaths), "the copy is sorted and unchanged"),
                () -> assertEquals(expected, List.copyOf(untrackedPaths), "the untracked copy is sorted"),
                () -> assertEquals(expected, List.copyOf(deletedPaths), "the deleted copy is sorted"),
                () -> assertThrows(UnsupportedOperationException.class, () -> changedPaths.add(addition),
                        "the changed paths cannot be modified"),
                () -> assertThrows(UnsupportedOperationException.class, untrackedPaths::clear,
                        "the untracked paths cannot be modified"),
                () -> assertThrows(UnsupportedOperationException.class, () -> deletedPaths.remove(first),
                        "the deleted paths cannot be modified"),
                () -> assertEquals(expected, List.copyOf(conflictingPaths), "the conflicting copy is sorted"),
                () -> assertEquals(expected, List.copyOf(ignoredPaths), "the ignored copy is sorted"),
                () -> assertThrows(UnsupportedOperationException.class, () -> conflictingPaths.add(addition),
                        "the conflicting paths cannot be modified"),
                () -> assertThrows(UnsupportedOperationException.class, () -> ignoredPaths.add(addition),
                        "the ignored paths cannot be modified"),
                () -> assertEquals(expected, List.copyOf(everyPath), "the union holds each path once, sorted"),
                () -> assertThrows(UnsupportedOperationException.class, () -> everyPath.add(addition),
                        "the union cannot be modified"));
    }

    @Test
    @DisplayName("GDR-CORE-14: the union of a status is every path of its five sets")
    void worktreeStatusUnion() {
        var changed = text();
        var untracked = text();
        var deleted = text();
        var conflicting = text();
        var ignored = text() + "/";

        var status = new WorktreeStatus(Set.of(changed), Set.of(untracked, deleted), Set.of(deleted),
                Set.of(conflicting), Set.of(ignored));

        assertEquals(new TreeSet<>(Set.of(changed, untracked, deleted, conflicting, ignored)), status.all(),
                "each path of each set, a shared one once");
    }

    @Test
    @DisplayName("the commit input builder builds the constructor value")
    void commitInputBuilderEqualsConstructor() {
        var root = path();
        var message = text();
        var author = identity();
        var committer = identity();

        var built = GitCommitInput.builder()
                .root(root)
                .message(message)
                .author(author)
                .committer(committer)
                .build();
        var constructed = new GitCommitInput(root, message, author, committer);

        assertAll(
                () -> assertEquals(constructed, built, "the builder builds the same commit input"),
                () -> assertEquals(List.of(), built.paths(), "without a listed path: every change"),
                () -> assertEquals(new GitCommitInput(root, message, author, committer, List.of()), constructed,
                        "the constructor without paths lists none"));
    }

    @Test
    @DisplayName("GDR-CORE-20: the commit input takes its listed paths one at a time or as a collection, and copies them")
    void commitInputListedPaths() {
        var root = path();
        var message = text();
        var author = identity();
        var committer = identity();
        var first = text();
        var second = text();
        var given = new ArrayList<>(List.of(first, second));

        var constructed = new GitCommitInput(root, message, author, committer, given);
        var one = GitCommitInput.builder().root(root).message(message).author(author).committer(committer)
                .path(first).path(second).build();
        var all = GitCommitInput.builder().root(root).message(message).author(author).committer(committer)
                .paths(given).build();
        given.add(text());
        var listed = constructed.paths();
        var addition = text();

        assertAll(
                () -> assertEquals(List.of(first, second), listed, "the paths in the order given, a copy"),
                () -> assertEquals(constructed, one, "one path at a time builds the same input"),
                () -> assertEquals(constructed, all, "a collection builds the same input"),
                () -> assertThrows(UnsupportedOperationException.class, () -> listed.add(addition),
                        "the listed paths cannot be modified"));
    }

    @Test
    @DisplayName("the commit input refuses every missing component")
    void commitInputRefusesMissingComponents() {
        var root = path();
        var message = text();
        var author = identity();
        var committer = identity();

        var missingRoot = assertThrows(NullPointerException.class,
                () -> new GitCommitInput(null, message, author, committer), "a missing root is refused");
        var missingMessage = assertThrows(NullPointerException.class,
                () -> new GitCommitInput(root, null, author, committer), "a missing message is refused");
        var missingAuthor = assertThrows(NullPointerException.class,
                () -> new GitCommitInput(root, message, null, committer), "a missing author is refused");
        var missingCommitter = assertThrows(NullPointerException.class,
                () -> new GitCommitInput(root, message, author, null), "a missing committer is refused");

        var missingPaths = assertThrows(NullPointerException.class,
                () -> new GitCommitInput(root, message, author, committer, null), "missing paths are refused");
        var withNull = new ArrayList<String>();
        withNull.add(null);

        assertAll(
                () -> assertEquals("root", missingRoot.getMessage(), "the refusal names the missing root"),
                () -> assertEquals("message", missingMessage.getMessage(), "the refusal names the missing message"),
                () -> assertEquals("author", missingAuthor.getMessage(), "the refusal names the missing author"),
                () -> assertEquals("committer", missingCommitter.getMessage(),
                        "the refusal names the missing committer"),
                () -> assertEquals("paths", missingPaths.getMessage(), "the refusal names the missing paths"),
                () -> assertThrows(NullPointerException.class,
                        () -> new GitCommitInput(root, message, author, committer, withNull),
                        "a missing listed path is refused"));
    }
}
