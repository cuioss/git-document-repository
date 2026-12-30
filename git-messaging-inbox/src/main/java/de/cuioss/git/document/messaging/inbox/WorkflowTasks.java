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
package de.cuioss.git.document.messaging.inbox;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.forms.DocumentDefinition;
import de.cuioss.git.document.forms.DocumentEntry;
import de.cuioss.git.document.forms.DocumentIndex;
import de.cuioss.git.document.forms.DocumentQuery;
import de.cuioss.git.document.forms.DocumentUnits;
import de.cuioss.git.document.store.Finder;
import de.cuioss.git.document.store.Membership;
import de.cuioss.git.document.store.PersonDirectory;
import de.cuioss.git.document.store.PersonEntry;
import de.cuioss.git.document.store.PersonQuery;
import de.cuioss.git.document.store.StoreIndex;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.Repository;

/**
 * The tasks of the workflows of one repository (GDR-INBOX-6): every document in a state that declares
 * {@code notify <team>/<role>} is a task of every person who holds that role.
 * <p>
 * A holder is a person who has logged in: the search asks the person directory for the entries bound to a login
 * ({@link PersonQuery.Binding#BOUND}), so a prefilled entry nobody has logged in for holds no task and receives no
 * request.
 * <p>
 * A task is computed on every call and never stored. It ends when the document leaves the state, and nobody marks it
 * done. A due deadline and an open stage create none. The library names the holders of a role only, never those of a
 * right, which it does not know.
 * <p>
 * An application with documents in several repositories creates one search per repository. The search only reads and may
 * serve every thread, as far as the person directory does.
 *
 * @since 0.1
 */
public final class WorkflowTasks implements Finder<WorkflowTask, TaskQuery> {

    /** The detail of a request for the holders of a state no workflow of the kind has. */
    static final String UNKNOWN_STATE = "state: no state of the kind";

    private final WorkflowDocuments documents;
    private final StoreIndex<DocumentEntry> index;
    private final PersonDirectory persons;

    /**
     * Creates the task search of a repository.
     *
     * @param definitions the kinds the search covers, each with its workflow: kinds of one repository
     * @param index       the index of that repository, opened with {@link DocumentIndex#contributors(Collection)} of
     *                    the same kinds
     * @param clone       the bare clone of the writer the index reads, only read
     * @param persons     the active person directory, which names the holders of a role
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException for definitions {@link DocumentIndex} refuses
     */
    public WorkflowTasks(Collection<DocumentDefinition> definitions, StoreIndex<DocumentEntry> index, Repository clone,
            PersonDirectory persons) {
        this.documents = new WorkflowDocuments(definitions, index, clone);
        this.index = index;
        this.persons = Objects.requireNonNull(persons, "persons");
    }

    /**
     * Returns the tasks that satisfy the query.
     * <p>
     * A task whose role nobody holds has no holders: a search without a person returns it, so an application can find
     * documents that wait for no one. A role only entries without a login hold is such a role: its document is a task
     * without holders, and a task of the person with the first search after a login is bound to the entry.
     *
     * @param query the query
     * @return {@link StoreOutcome#OK} with the tasks by collection and id of the document; {@link StoreOutcome#MALFORMED}
     *         for a kind the search does not cover; or the non-success of the document search ({@link DocumentIndex#find})
     *         or of the person search ({@link PersonDirectory#find}), {@link StoreOutcome#NOT_SUPPORTED} of a provider
     *         that cannot tell the bound entries included, never a partial list
     * @throws NullPointerException if {@code query} is {@code null}
     */
    @Override
    public StoreResult<List<WorkflowTask>> find(TaskQuery query) {
        Objects.requireNonNull(query, "query");
        StoreResult<List<DocumentDefinition>> searched = documents.searched(query.kind());
        if (!searched.isOk()) {
            return Inbox.passOn(searched);
        }
        Map<Membership, StoreResult<List<String>>> holders = new HashMap<>();
        List<WorkflowTask> tasks = new ArrayList<>();
        for (DocumentDefinition definition : Inbox.value(searched)) {
            StoreResult<List<WorkflowTask>> found = tasks(definition, holders);
            if (!found.isOk()) {
                return found;
            }
            tasks.addAll(Inbox.value(found));
        }
        return StoreResult.ok(tasks.stream()
                .filter(task -> query.person() == null || task.holders().contains(query.person()))
                .sorted(Comparator.comparing(WorkflowTask::key, WorkflowDocuments.KEY_ORDER)).toList());
    }

    /** The tasks of a kind, the holders of each role asked for once per search. */
    private StoreResult<List<WorkflowTask>> tasks(DocumentDefinition definition,
            Map<Membership, StoreResult<List<String>>> holders) {
        DocumentUnits workflow = definition.units();
        // over a stale index the search below answers, so no kind hides that its source is not current
        if (!index.isStale() && workflow.states().stream().allMatch(state -> workflow.notify(state).isEmpty())) {
            return StoreResult.ok(List.of());
        }
        // one search of the kind reads one published index, so a document that moves is in one state only
        StoreResult<List<DocumentIndex.Hit>> hits = documents.find(DocumentQuery.kind(definition.kind().id()));
        if (!hits.isOk()) {
            return Inbox.passOn(hits);
        }
        List<WorkflowTask> tasks = new ArrayList<>();
        for (DocumentIndex.Hit hit : Inbox.value(hits)) {
            String state = Objects.requireNonNull(hit.entry().state(), "a match is readable");
            Optional<Membership> role = workflow.notify(state);
            if (role.isPresent()) {
                StoreResult<List<String>> notified = holders.computeIfAbsent(role.get(), this::holders);
                if (!notified.isOk()) {
                    return Inbox.passOn(notified);
                }
                tasks.add(new WorkflowTask(documents.link(hit.key()), hit.key(), state, role.get(),
                        Inbox.value(notified)));
            }
        }
        return StoreResult.ok(tasks);
    }

    /**
     * Returns the persons a request concerning a document in a state goes to, for example a request to finalize it: the
     * holders of the role the state names with {@code notify}. The application sends the request through
     * {@code Messaging.send}.
     * <p>
     * A holder is a person whose entry of the person directory names the role and is bound to a login. An entry no
     * login is bound to, such as a prefilled one, is no holder: a request sent before the binding would lie in an inbox
     * that whoever binds the entry later reads. A state whose role only such entries hold has no holders; after the
     * binding the person is one, and receives what is sent from then on.
     * <p>
     * A holder is a recipient, not a person with a right: with the provider {@code git} a user enters and changes the
     * memberships of the entry alone, and nobody confirms them. No right, approval or access derives from being a holder; where the workflow declares
     * a right on the transition or the state, the application's {@code AccessCheck} of {@code git-forms} decides it
     * from its own login and groups, and a transition without a right is open to every caller.
     *
     * @param kind  the id of the kind of the document
     * @param state the state of the document
     * @return {@link StoreOutcome#OK} with the pseudonyms in the order of the person directory, none for a state
     *         without {@code notify} and for a role no person who has logged in holds; {@link StoreOutcome#MALFORMED}
     *         for a kind the search does not cover or a state its workflow does not have; or the non-success of the
     *         person search, {@link StoreOutcome#NOT_SUPPORTED} of a provider that cannot tell the bound entries
     *         included
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoreResult<List<String>> holders(String kind, String state) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(state, "state");
        StoreResult<List<DocumentDefinition>> searched = documents.searched(kind);
        if (!searched.isOk()) {
            return Inbox.passOn(searched);
        }
        DocumentUnits workflow = Inbox.value(searched).getFirst().units();
        if (!workflow.states().contains(state)) {
            return StoreResult.of(StoreOutcome.MALFORMED, UNKNOWN_STATE);
        }
        return workflow.notify(state).map(this::holders).orElseGet(() -> StoreResult.ok(List.of()));
    }

    private StoreResult<List<String>> holders(Membership role) {
        StoreResult<List<PersonEntry.Member>> found = persons
                .find(PersonQuery.anyMembership(Set.of(role)).withBinding(PersonQuery.Binding.BOUND));
        return found.isOk() ? StoreResult.ok(Inbox.value(found).stream().map(PersonEntry.Member::pseudonym).toList())
                : Inbox.passOn(found);
    }
}
