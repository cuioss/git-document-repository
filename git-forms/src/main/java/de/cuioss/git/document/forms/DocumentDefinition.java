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

import java.time.Clock;
import java.time.Period;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.RepositoryRegistry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreRepository;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.StoreWriter;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The definition of a kind of document: the kind, its schema, the unit of its states and transitions
 * ({@link DocumentUnits}), its stages and deadlines ({@link StageSet}) and its template.
 * <p>
 * A deadline names a state of the unit. The stages are checked against the schema and the template (GDR-FORMS-5): a
 * numbered kind has
 * no stages, the part of every stage is a split part of the schema (a top-level property of type {@code object}
 * with {@value FormSchema#SPLIT} {@code true}), and every narrative name of a stage is a fragment the template
 * inserts with {@code {{>name}}}, a kind without a template inserting none. A stage that breaks one of these rules
 * is a configuration the application read, so {@link #of} returns it as a result; a template given to a kind
 * without one, or none given to a kind with one, is a wiring error of the caller and is thrown.
 *
 * @since 0.1
 */
public final class DocumentDefinition {

    private static final String FORMAT = "format";

    /** The problem of a {@code when} that needs a field the structure of the schema rules out. */
    private static final String UNREACHABLE = "a field the schema cannot hold";

    private static final String MARKED = "marked with " + FormSchema.PERSONAL + ", whose value the index would hold";

    private final Kind kind;
    private final FormSchema schema;
    private final DocumentUnits units;
    private final StageSet stages;
    private final @Nullable DocumentTemplate template;
    private final RunningNumbers.@Nullable Earlier earlier;
    private final RunningNumbers.@Nullable Rollover rollover;

    private DocumentDefinition(Parts parts, RunningNumbers.@Nullable Earlier earlier,
            RunningNumbers.@Nullable Rollover rollover) {
        this.kind = parts.kind();
        this.schema = parts.schema();
        this.units = parts.units();
        this.stages = parts.stages();
        this.template = parts.template();
        this.earlier = earlier;
        this.rollover = rollover;
    }

    /** What a definition is created from. */
    private record Parts(Kind kind, FormSchema schema, DocumentUnits units, StageSet stages,
    @Nullable DocumentTemplate template) {
    }

    private Parts parts() {
        return new Parts(kind, schema, units, stages, template);
    }

    /**
     * Returns this definition for a repository its alias rolled over to (GDR-FORMS-24): the first running number
     * allocated there continues after the counter the earlier repository reached. The counter is read once per
     * attempt of a save that finds no counter file in its own repository; from the first allocation on, the
     * counter file of the later repository decides, also for an instance whose clone does not hold it yet: a
     * transition that is refused for this counter fetches and is decided again. {@link
     * RunningNumbers#earlier(Repository, Kind)} answers the counter of an earlier repository only once it is closed
     * ({@link RunningNumbers#close}), so the first allocation of the later repository is refused until then. A
     * repository that is closed before it allocated a number is closed at that counter, so the repository after it
     * continues the numbers of the alias.
     *
     * @param earlier the counter of the earlier repository of the alias, such as
     *                {@link RunningNumbers#earlier(Repository, Kind)}
     * @return the definition with that counter and everything else unchanged
     * @throws NullPointerException     if {@code earlier} is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered
     */
    public DocumentDefinition continuing(RunningNumbers.Earlier earlier) {
        Objects.requireNonNull(earlier, "earlier");
        if (!kind.isNumbered()) {
            throw new IllegalArgumentException("kind: a per-document kind has no running numbers");
        }
        return new DocumentDefinition(parts(), earlier, rollover);
    }

    /**
     * Returns this definition for the repository of one entry of an alias that rolls over (GDR-FORMS-24), with
     * the system clock in UTC; see {@link #within(RepositoryRegistry, StoreRepository, Clock)}.
     *
     * @param registry the registry that holds the entries of the alias
     * @param entry    the entry of the repository the definition is used in
     * @return the definition with that registry and entry and everything else unchanged
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered, or if the entry is not the entry of the
     *                                  registry the kind lies in
     */
    public DocumentDefinition within(RepositoryRegistry registry, StoreRepository entry) {
        return within(registry, entry, Clock.systemUTC());
    }

    /**
     * Returns this definition for the repository of one entry of an alias that rolls over (GDR-FORMS-24): a
     * running number is allocated there only while that entry is the one the alias writes its new documents to
     * ({@link RepositoryRegistry#current(String, java.time.Instant)}). A transition that would allocate a
     * number asks the registry before it writes its draft, and every attempt of its save asks again: in a
     * repository that is not the current one the transition ends with the passed-on
     * {@link StoreOutcome#REFUSED}. A later repository of the alias
     * allocates its first number only with the counter of the earlier one
     * ({@link #continuing(RunningNumbers.Earlier)}); without it the transition ends with the passed-on
     * {@link StoreOutcome#MALFORMED}, once the clone holds no counter file of that repository after a fetch
     * either, so no numbering starts again at 1. A branch the store holds back stays behind its fetched tip after a
     * fetch ({@link StoreWriter#heldBranches()}), so the refusal then says nothing about the remote. The entries a
     * repository holds keep their saves, transitions and attached files. The definition is used with the writer of
     * that entry only ({@link StoreWriter#entry()}): {@link DocumentTransitions} and {@link RunningNumbers#close}
     * refuse another one, and the closing refuses the repository that is the current one.
     *
     * @param registry the registry that holds the entries of the alias
     * @param entry    the entry of the repository the definition is used in: its alias and its path are those of
     *                 the kind
     * @param clock    the clock the instant of an allocation and of a closing is read from
     * @return the definition with that registry, entry and clock and everything else unchanged
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the kind is not numbered, or if the entry is not the entry of the
     *                                  registry the kind lies in
     */
    public DocumentDefinition within(RepositoryRegistry registry, StoreRepository entry, Clock clock) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(clock, "clock");
        if (!kind.isNumbered()) {
            throw new IllegalArgumentException("kind: a per-document kind has no running numbers");
        }
        if (!entry.alias().equals(kind.repository()) || !entry.path().equals(kind.path())
                || !registry.repositories(entry.alias()).contains(entry)) {
            throw new IllegalArgumentException("entry: not the entry of the registry the kind lies in");
        }
        return new DocumentDefinition(parts(), earlier, new RunningNumbers.Rollover(registry, entry, clock));
    }

    /**
     * The counter of an earlier repository of the alias.
     *
     * @return the counter, or {@code null} for a kind whose alias has no earlier repository
     */
    RunningNumbers.@Nullable Earlier earlier() {
        return earlier;
    }

    /**
     * The registry and the entry the definition is used within.
     *
     * @return them, or {@code null} for a definition that was not given a registry
     */
    RunningNumbers.@Nullable Rollover rollover() {
        return rollover;
    }

    /**
     * Creates the definition of a kind, checking its deadlines against the unit and its stages against the kind, the
     * schema and the template (GDR-FORMS-5).
     *
     * @param kind     the kind of document
     * @param schema   the schema of the kind
     * @param units    the unit of the states and transitions of the kind
     * @param stages   the stages and deadlines of the kind
     * @param template the template of the kind, {@code null} exactly when the kind declares none
     * @return {@link FormsOutcome#OK} with the definition; or the passed-on
     *         {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED} for a deadline whose state the unit does
     *         not have, with the detail {@code deadlines[<n>].state: names no state of the workflow}, and for a
     *         stage that does not match, with the detail {@code stages: a numbered kind has no stages},
     *         {@code stages[<n>].part: not a split object property of the schema},
     *         {@code stages[<n>].narrative[<m>]: a fragment the template does not insert} or, for a {@code when}
     *         that can never hold, since the structure of the schema rules out the field of a condition, of every
     *         alternative of an {@code any} or of one condition of an {@code all}, so that
     *         the stage would never apply, {@code stages[<n>].when: a field the schema cannot hold} (a schema that
     *         permits
     *         further properties rules no field out), the same for the {@code when} of a deadline
     *         ({@code deadlines[<n>].when: ...}), and for a deadline with
     *         an {@code offset} whose field the schema declares neither with {@code "format": "date-time"} nor,
     *         for an offset of whole days, with {@code "format": "date"} (GDR-FORMS-6, detail
     *         {@code deadlines[<n>].offset: ...}), and for a field the schema marks with
     *         {@value FormSchema#PERSONAL} although a deadline is computed from it or it is a tag field
     *         (GDR-FORMS-21, detail {@code deadlines[<n>].field: ...} or the path of the schema file with the JSON
     *         Pointer of the tag field), naming the key path and the rule, never a value
     * @throws NullPointerException     if an argument other than {@code template} is {@code null}
     * @throws IllegalArgumentException if a template is given for a kind without one or none for a kind with one
     */
    public static FormsResult<DocumentDefinition> of(Kind kind, FormSchema schema, DocumentUnits units,
            StageSet stages, @Nullable DocumentTemplate template) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(units, "units");
        Objects.requireNonNull(stages, "stages");
        if ((kind.template() == null) != (template == null)) {
            throw new IllegalArgumentException("template: given exactly when the kind declares one");
        }
        return unknownState(units, stages).or(() -> stageMismatch(kind, schema, stages, template))
                .or(() -> unreachableWhen(schema, stages))
                .or(() -> offsetMismatch(schema, stages))
                .or(() -> markedField(schema, stages))
                .<FormsResult<DocumentDefinition>>map(detail -> FormsResult.passOn(
                        StoreResult.of(StoreOutcome.MALFORMED, detail)))
                .orElseGet(() -> FormsResult.ok(
                        new DocumentDefinition(new Parts(kind, schema, units, stages, template), null, null)));
    }

    /** The first deadline whose state the unit does not have. */
    private static Optional<String> unknownState(DocumentUnits units, StageSet stageSet) {
        List<Deadline> deadlines = stageSet.deadlines();
        for (int index = 0; index < deadlines.size(); index++) {
            if (!units.states().contains(deadlines.get(index).state())) {
                return Optional.of(deadline(index) + ".state: names no state of the workflow");
            }
        }
        return Optional.empty();
    }

    private static Optional<String> stageMismatch(Kind kind, FormSchema schema, StageSet stageSet,
            @Nullable DocumentTemplate template) {
        List<Stage> stages = stageSet.stages();
        if (!stages.isEmpty() && kind.isNumbered()) {
            return Optional.of("stages: a numbered kind has no stages");
        }
        Set<String> inserted = template == null ? Set.of() : template.fragmentNames();
        for (int index = 0; index < stages.size(); index++) {
            Stage stage = stages.get(index);
            String path = "stages[" + index + "]";
            if (!schema.splitProperties().contains(stage.part())) {
                return Optional.of(path + ".part: not a split object property of the schema");
            }
            for (int position = 0; position < stage.narrative().size(); position++) {
                if (!inserted.contains(stage.narrative().get(position))) {
                    return Optional.of(path + ".narrative[" + position
                            + "]: a fragment the template does not insert");
                }
            }
        }
        return Optional.empty();
    }

    /**
     * The first {@code when} of a stage, then of a deadline, that can never hold ({@link Condition#canHold}),
     * since it needs a field the structure of the schema rules out ({@link FormSchema#reaches}): the stage would
     * never apply and leave the gate of the finalize, and the deadline would never be due. A condition that can
     * hold through another alternative of an {@code any} is not refused.
     */
    private static Optional<String> unreachableWhen(FormSchema schema, StageSet stageSet) {
        List<Stage> stages = stageSet.stages();
        for (int index = 0; index < stages.size(); index++) {
            if (namesUnreachable(schema, stages.get(index).when())) {
                return Optional.of("stages[" + index + "].when: " + UNREACHABLE);
            }
        }
        List<Deadline> deadlines = stageSet.deadlines();
        for (int index = 0; index < deadlines.size(); index++) {
            if (namesUnreachable(schema, deadlines.get(index).when())) {
                return Optional.of(deadline(index) + ".when: " + UNREACHABLE);
            }
        }
        return Optional.empty();
    }

    private static boolean namesUnreachable(FormSchema schema, @Nullable Condition when) {
        return when != null && !Condition.canHold(when, schema::reaches);
    }

    /**
     * The first deadline with an offset whose field the schema does not declare as a date (GDR-FORMS-6): the
     * property the name or the pointer leads to must carry {@code "format": "date-time"}, in its own schema or one
     * it reaches through references, or {@code "format": "date"} for an offset of whole days, a {@link Period}.
     */
    private static Optional<String> offsetMismatch(FormSchema schema, StageSet stageSet) {
        List<Deadline> deadlines = stageSet.deadlines();
        for (int index = 0; index < deadlines.size(); index++) {
            if (deadlines.get(index).rule() instanceof Deadline.FieldOffset(String field, var offset)) {
                Set<@Nullable Object> formats = formats(schema, field);
                if (!formats.contains("date-time") && !(formats.contains("date") && offset instanceof Period)) {
                    return Optional.of(deadline(index) + ".offset: the field is not declared with the "
                            + "format date-time, or with the format date for an offset of whole days");
                }
            }
        }
        return Optional.empty();
    }

    /**
     * The first field that is marked as personal data and whose value the index holds (GDR-FORMS-21): the field a
     * deadline is computed from, then a tag field. The field of {@code met-by} may be marked: the index holds only
     * whether it is set.
     */
    private static Optional<String> markedField(FormSchema schema, StageSet stageSet) {
        List<Deadline> deadlines = stageSet.deadlines();
        for (int index = 0; index < deadlines.size(); index++) {
            @Nullable String field = switch (deadlines.get(index).rule()) {
                case Deadline.DateField(String name) -> name;
                case Deadline.FieldOffset(String name, var _) -> name;
                case Deadline.Within _, Deadline.ReviewInterval _ -> null;
            };
            if (field != null && schema.marksField(field)) {
                return Optional.of(deadline(index) + ".field: " + MARKED);
            }
        }
        return schema.markedTagField()
                .map(location -> schema.path() + ": " + location + ": a tag field " + MARKED);
    }

    /**
     * The values of {@code format} the field of a deadline declares: in its own schema and in every schema it
     * reaches through references. Each step of a pointer is followed through {@code properties} of the schemas so
     * reached; an item of a list and a property another keyword describes declare no format here. A segment
     * that may name an item of a list ends the walk ({@link #namesProperty}).
     */
    private static Set<@Nullable Object> formats(FormSchema schema, String field) {
        List<String> path = DataField.path(field);
        List<Map<?, ?>> reached = withReferenced(schema, List.of(schema.schema()));
        for (int depth = 0; depth < path.size(); depth++) {
            String name = path.get(depth);
            // the data are a mapping, so the first segment is always a property
            if (depth > 0 && !namesProperty(reached, name)) {
                return Set.of();
            }
            List<Map<?, ?>> below = new ArrayList<>();
            for (Map<?, ?> holding : reached) {
                if (holding.get("properties") instanceof Map<?, ?> properties
                        && properties.get(name) instanceof Map<?, ?> property) {
                    below.add(property);
                }
            }
            reached = withReferenced(schema, below);
        }
        Set<@Nullable Object> formats = new HashSet<>();
        reached.forEach(declaring -> formats.add(declaring.get(FORMAT)));
        return formats;
    }

    /**
     * Whether a segment of a pointer into a value names a property of an object and no item of a list, by the
     * {@code type} of the schemas applied to the value. The data say nothing here, so a segment that can be an
     * index names a property only where a type rules out a list.
     */
    private static boolean namesProperty(List<Map<?, ?>> applied, String segment) {
        return applied.stream().allMatch(schema -> permits(schema, "object"))
                && (SchemaResources.itemIndex(segment) < 0
                || applied.stream().anyMatch(schema -> !permits(schema, "array")));
    }

    /** Whether the {@code type} of a schema permits a type of value; a schema that declares none permits each. */
    private static boolean permits(Map<?, ?> schema, String name) {
        @Nullable Object type = schema.get("type");
        return type == null || name.equals(type) || type instanceof List<?> types && types.contains(name);
    }

    /**
     * The schemas with every schema they reach through references, also a reference of a referenced schema. Each is
     * read once, so references that lead back end.
     */
    private static List<Map<?, ?>> withReferenced(FormSchema schema, List<Map<?, ?>> schemas) {
        List<Map<?, ?>> read = new ArrayList<>(schemas);
        for (int index = 0; index < read.size(); index++) {
            for (Map<?, ?> referenced : schema.referencedSchemas(read.get(index))) {
                if (read.stream().noneMatch(seen -> seen == referenced)) {
                    read.add(referenced);
                }
            }
        }
        return read;
    }

    /**
     * The kind of document.
     *
     * @return the kind
     */
    public Kind kind() {
        return kind;
    }

    /**
     * The schema of the kind.
     *
     * @return the schema
     */
    public FormSchema schema() {
        return schema;
    }

    /**
     * The unit of the states and transitions of the kind.
     *
     * @return the units
     */
    public DocumentUnits units() {
        return units;
    }

    /**
     * The stages and deadlines of the kind.
     *
     * @return the stage set
     */
    public StageSet stages() {
        return stages;
    }

    /**
     * The template of the kind.
     *
     * @return the template, {@code null} exactly when the kind declares none
     */
    public @Nullable DocumentTemplate template() {
        return template;
    }

    /** The key path of a deadline of the stages file, for the detail of a refusal. */
    private static String deadline(int index) {
        return "deadlines[" + index + "]";
    }
}
