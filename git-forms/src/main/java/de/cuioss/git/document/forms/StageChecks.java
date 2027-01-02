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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitTreeEdit;
import de.cuioss.git.document.forms.TransitionCall.Operation;
import de.cuioss.git.document.forms.TransitionCall.StageOperation;
import de.cuioss.git.document.store.SaveStep;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The stage checks of one save of a document of a kind whose workflow declares stages (GDR-FORMS-5, GDR-FORMS-2), run
 * by {@link TransitionStep} on every attempt against the tip of that attempt, so a re-applied attempt evaluates the
 * statuses, the predecessors, {@code when} and {@code gdr.completion} again on its new tip.
 * <p>
 * The statuses are derived from the data of the tip joined with its parts ({@link #tipData}); a tip without the file of
 * the document has no data and every stage of it is open or does not apply. For a {@code complete} or {@code reopen}
 * ({@link #operate}) the part of the stage is written as the attempt holds it, with the edits of the author's draft, and
 * from the part of the tip only when the attempt holds no part file: with {@code gdr.completion} added
 * for {@code complete}, refused with {@link FormsOutcome#TRANSITION_REFUSED} when the stage does not apply or is already
 * completed and with {@link FormsOutcome#STAGES_OPEN} naming the open predecessors; without it for {@code reopen},
 * refused with {@link FormsOutcome#TRANSITION_REFUSED} when the part holds none. A {@code complete} is further refused
 * with {@link FormsOutcome#MANDATORY_FIELDS_MISSING} when a mandatory field of the part is missing, its JSON Pointers
 * all starting with the part ({@link #check}).
 * <p>
 * Every stage but the one operated on obeys two rules ({@link #check}), each a {@link Violation} that refuses the
 * attempt as {@link FormsOutcome#INVALID}: the part of a stage that holds {@code gdr.completion} on the tip and
 * each of its narrative fragments are read-only until reopened, also while the stage's {@code when} does not hold, the
 * part compared deeply and a fragment byte for byte, the violation at the pointer of the part with the message
 * {@value #READ_ONLY}; and {@code gdr.completion} of a part is added, changed or removed only by
 * {@code complete} and {@code reopen} of its stage, the violation at {@code /<part>/gdr/completion} with the message
 * {@value #COMPLETION_ONLY}. A detail and a violation name a stage, a part or a pointer, never data (GDR-NFR-3). The
 * data of the tip are read with every split part of the schema joined in ({@link #tipData}, through
 * {@link OutputCheck#data}, which reads each part of {@link FormSchema#splitProperties()}), not only the parts of the
 * stages; the read-only rule compares the parts and narrative fragments of the stages.
 * <p>
 * The gate of the transition out of the initial state and of every finalize (GDR-FORMS-2) is {@link #openStages}, the
 * open applicable stages that refuse it with {@link FormsOutcome#STAGES_OPEN}, and {@link #applicableOnly}, the
 * {@code required} check reduced to the document part and the parts of the applicable stages.
 */
final class StageChecks {

    /** The message of the violation of a changed part or fragment of a completed stage. */
    static final String READ_ONLY = "stage: completed, read-only until reopened";

    /** The message of the violation of a {@code gdr.completion} written by another save than its stage's. */
    static final String COMPLETION_ONLY = "stage: completion is written by complete and reopen only";

    private final Kit kit;
    private final String unit;
    private final @Nullable StageOperation operation;
    private final Map<String, @Nullable Object> completion;

    /**
     * Creates the stage checks of one save.
     *
     * @param kit        what the kind brings to the checks
     * @param unit       the ULID of the document
     * @param operation  the stage operation of a {@code complete} or {@code reopen}; {@code null} for every other save
     * @param completion the value of {@code gdr.completion} a {@code complete} writes; ignored otherwise
     */
    StageChecks(Kit kit, String unit, @Nullable StageOperation operation, Map<String, @Nullable Object> completion) {
        this.kit = kit;
        this.unit = unit;
        this.operation = operation;
        // a defensive copy; the order of the written keys is the codec's: schema declaration, then the rest sorted
        this.completion = Collections.unmodifiableMap(new LinkedHashMap<>(completion));
    }

    /**
     * Reads the data of the tip of an attempt, joined with its parts.
     *
     * @param attempt the attempt
     * @return {@link FormsOutcome#OK} with the data, empty when the tip holds no file of the document; the passed-on
     *         {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED} for a file or a part that cannot be read
     */
    FormsResult<Map<String, @Nullable Object>> tipData(SaveStep.Attempt attempt) {
        String documentPath = Objects.requireNonNull(kit.layout().document(unit).value(), "a key is a name segment");
        if (attempt.tipContent(documentPath).isEmpty()) {
            return FormsResult.ok(Map.of());
        }
        return kit.output().data(new TipFiles(attempt), unit);
    }

    /**
     * Writes the part of the stage of a {@code complete} or {@code reopen}: the part as the attempt holds it, that is
     * with the edits of the author's draft, else, when the attempt holds no part file, the part of the tip. The status,
     * the predecessors and, for {@code reopen}, the completion are read from the tip.
     *
     * @param tipData the data of the tip, joined with its parts
     * @param attempt the attempt, whose part file carries the draft's edits of the part
     * @return {@link FormsOutcome#OK} with the edit of the part file, empty when the save is no stage operation;
     *         {@link FormsOutcome#TRANSITION_REFUSED} for a stage that does not apply, is already completed or, for
     *         {@code reopen}, is not completed; {@link FormsOutcome#STAGES_OPEN} naming the open predecessors of a
     *         {@code complete}; the passed-on {@link de.cuioss.git.document.store.StoreOutcome#MALFORMED} for a part
     *         file of the attempt that cannot be decoded, and for a part whose YAML would be longer than the reader
     *         takes, each naming the file
     */
    FormsResult<Optional<GitTreeEdit.Put>> operate(Map<String, @Nullable Object> tipData, SaveStep.Attempt attempt) {
        StageOperation active = operation;
        if (active == null) {
            return FormsResult.ok(Optional.empty());
        }
        Stage stage = active.stage();
        String path = Objects.requireNonNull(kit.layout().part(unit, stage.part()).value(),
                "the part of a stage is a split part");
        if (active.operation() == Operation.COMPLETE) {
            StageStatus status = Stages.status(stage, tipData);
            if (status == StageStatus.NOT_APPLICABLE) {
                return FormsResult.of(FormsOutcome.TRANSITION_REFUSED, TransitionOutcomes.STAGE_DOES_NOT_APPLY);
            }
            if (status == StageStatus.COMPLETED) {
                return FormsResult.of(FormsOutcome.TRANSITION_REFUSED, TransitionOutcomes.STAGE_ALREADY_COMPLETED);
            }
            List<String> open = Stages.openPredecessors(kit.stages(), stage, tipData);
            if (!open.isEmpty()) {
                return FormsResult.of(FormsOutcome.STAGES_OPEN, TransitionOutcomes.stagesOpen(open));
            }
        } else if (!Reserved.has(partOf(tipData, stage.part()), Stages.COMPLETION)) {
            return FormsResult.of(FormsOutcome.TRANSITION_REFUSED, TransitionOutcomes.STAGE_NOT_COMPLETED);
        }
        return written(active, path, tipData, attempt);
    }

    /**
     * The edit of the part file of a stage operation that may run: the part with or without its completion.
     *
     * @return the edit, or the passed-on {@link StoreOutcome#MALFORMED} naming the file for a part file of the attempt
     *         that cannot be decoded and for a part whose YAML would be longer than the reader takes
     */
    private FormsResult<Optional<GitTreeEdit.Put>> written(StageOperation active, String path,
            Map<String, @Nullable Object> tipData, SaveStep.Attempt attempt) {
        String property = active.stage().part();
        YamlDocumentCodec partCodec = kit.codec().part(property);
        Map<String, @Nullable Object> part;
        Optional<byte[]> held = attempt.content(path);
        if (held.isPresent()) {
            StoreResult<Map<String, @Nullable Object>> decoded = partCodec.decode(held.get());
            if (!decoded.isOk()) {
                return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, path + ": " + decoded.detail()));
            }
            part = new LinkedHashMap<>(Objects.requireNonNull(decoded.value()));
        } else {
            part = partOf(tipData, property);
        }
        if (active.operation() == Operation.COMPLETE) {
            Reserved.put(part, Stages.COMPLETION, new LinkedHashMap<>(completion));
        } else {
            Reserved.remove(part, Stages.COMPLETION);
        }
        FormsResult<byte[]> encoded = partCodec.encode(part, path);
        if (!encoded.isOk()) {
            return new FormsResult<>(encoded.outcome(), null, encoded.detail());
        }
        return FormsResult.ok(Optional.of(new GitTreeEdit.Put(path, Objects.requireNonNull(encoded.value()),
                keptMode(attempt.mode(path)))));
    }

    /**
     * The mode a stage operation writes the file of its part with: an executable file stays one, since its mode is
     * content, which a stage operation does not change; every other part is a regular file.
     */
    static GitTreeEdit.Mode keptMode(Optional<GitTreeEdit.Mode> held) {
        return held.filter(GitTreeEdit.Mode.EXECUTABLE_FILE::equals).orElse(GitTreeEdit.Mode.REGULAR_FILE);
    }

    /**
     * Checks the data of an attempt against the tip: the read-only rule and the completion integrity rule of every
     * stage but the one operated on, then, for a {@code complete}, the mandatory fields of its part. The read-only rule
     * applies to every part of the tip that holds {@code gdr.completion}, whatever the applicability of its stage,
     * so a part completed before its {@code when} stopped holding stays read-only until reopened.
     *
     * @param tipData the data of the tip, joined with its parts
     * @param values  the data of the attempt, joined with its parts
     * @param attempt the attempt, for the narrative fragments of the tip and of the attempt
     * @return {@link ValidationResult.Invalid} with the violations of the two rules, or, for a {@code complete}, with
     *         the field whose match against a pattern was refused while its mandatory fields were checked
     *         ({@link SchemaValidator#required}), {@link ValidationResult.MandatoryFieldsMissing} with the missing
     *         fields of the part of a {@code complete}, or empty when the attempt passes
     */
    Optional<ValidationResult> check(Map<String, @Nullable Object> tipData, Map<String, @Nullable Object> values,
            SaveStep.Attempt attempt) {
        List<Violation> violations = new ArrayList<>();
        for (Stage stage : kit.stages()) {
            if (operation != null && operation.stage().name().equals(stage.name())) {
                continue;
            }
            String pointer = pointer(stage.part());
            @Nullable Object tipPart = tipData.get(stage.part());
            @Nullable Object attemptPart = values.get(stage.part());
            if (tipPart instanceof Map<?, ?> tipMap && Reserved.has(tipMap, Stages.COMPLETION)
                    && (!Objects.equals(tipPart, attemptPart) || fragmentsChanged(stage, attempt))) {
                violations.add(new Violation(pointer, READ_ONLY));
            }
            if (!sameCompletion(tipPart, attemptPart)) {
                violations.add(new Violation(pointer + "/" + Reserved.KEY + "/" + Stages.COMPLETION,
                        COMPLETION_ONLY));
            }
        }
        if (!violations.isEmpty()) {
            return Optional.of(new ValidationResult.Invalid(violations));
        }
        StageOperation active = operation;
        return active == null || active.operation() != Operation.COMPLETE ? Optional.empty()
                : mandatoryFields(active.stage(), values);
    }

    /** Checks the mandatory fields of the part of a stage; empty when none is missing. */
    private Optional<ValidationResult> mandatoryFields(Stage stage, Map<String, @Nullable Object> values) {
        ValidationResult mandatory = kit.validator().required(kit.schema(), values);
        if (!(mandatory instanceof ValidationResult.MandatoryFieldsMissing(List<String> missingPointers))) {
            return mandatory instanceof ValidationResult.Valid ? Optional.empty() : Optional.of(mandatory);
        }
        String pointer = pointer(stage.part());
        List<String> ofPart = missingPointers.stream().filter(missed -> inPart(missed, pointer)).toList();
        return ofPart.isEmpty() ? Optional.empty()
                : Optional.of(new ValidationResult.MandatoryFieldsMissing(ofPart));
    }

    /**
     * The open applicable stages of data, which the transition out of the initial state and every finalize refuse with
     * {@link FormsOutcome#STAGES_OPEN} (GDR-FORMS-2).
     *
     * @param values the data, joined with its parts
     * @return the names of the open stages, in workflow order; empty when none is open
     */
    List<String> openStages(Map<String, @Nullable Object> values) {
        return Stages.openStages(kit.stages(), values);
    }

    /**
     * Keeps of a {@code required} check only the JSON Pointers of the document part and of the parts of the applicable
     * stages (GDR-FORMS-2): a pointer whose first segment is the part of a stage that does not apply is dropped, every
     * other pointer, those of a split part that belongs to no stage included, is kept.
     *
     * @param required the result of the {@code required} check of the data
     * @param values   the data, joined with its parts
     * @return the result with the kept pointers; {@link ValidationResult.Valid} when none is kept
     */
    ValidationResult applicableOnly(ValidationResult required, Map<String, @Nullable Object> values) {
        if (!(required instanceof ValidationResult.MandatoryFieldsMissing(List<String> missingPointers))) {
            return required;
        }
        List<String> dropped = new ArrayList<>();
        for (Stage stage : kit.stages()) {
            if (Stages.status(stage, values) == StageStatus.NOT_APPLICABLE) {
                dropped.add(pointer(stage.part()));
            }
        }
        List<String> kept = missingPointers.stream()
                .filter(missed -> dropped.stream().noneMatch(part -> inPart(missed, part))).toList();
        return kept.isEmpty() ? new ValidationResult.Valid() : new ValidationResult.MandatoryFieldsMissing(kept);
    }

    /** Whether a JSON Pointer lies in a part, given by the pointer of its property. */
    private static boolean inPart(String pointer, String part) {
        return pointer.equals(part) || pointer.startsWith(part + "/");
    }

    /** Whether a narrative fragment of a stage differs between the tip and the attempt, byte for byte. */
    private boolean fragmentsChanged(Stage stage, SaveStep.Attempt attempt) {
        for (String name : stage.narrative()) {
            String path = Objects.requireNonNull(kit.layout().narrative(unit, name).value(),
                    "a narrative name is a name segment");
            if (!Arrays.equals(attempt.tipContent(path).orElse(null), attempt.content(path).orElse(null))) {
                return true;
            }
        }
        return false;
    }

    /** A mutable copy of the part of a stage in the data, empty when the data hold none. */
    private static Map<String, @Nullable Object> partOf(Map<String, @Nullable Object> data, String part) {
        Map<String, @Nullable Object> copy = new LinkedHashMap<>();
        if (data.get(part) instanceof Map<?, ?> held) {
            held.forEach((key, value) -> copy.put((String) key, value));
        }
        return copy;
    }

    /** Whether two parts hold the same {@code gdr.completion}: both none, or equal values. */
    private static boolean sameCompletion(@Nullable Object tipPart, @Nullable Object attemptPart) {
        boolean inTip = tipPart instanceof Map<?, ?> tip && Reserved.has(tip, Stages.COMPLETION);
        boolean inAttempt = attemptPart instanceof Map<?, ?> attempted && Reserved.has(attempted, Stages.COMPLETION);
        if (inTip != inAttempt) {
            return false;
        }
        return !inTip || Objects.equals(Reserved.get((Map<?, ?>) tipPart, Stages.COMPLETION),
                Reserved.get((Map<?, ?>) Objects.requireNonNull(attemptPart), Stages.COMPLETION));
    }

    /** The JSON Pointer (RFC 6901) of a top-level property. */
    private static String pointer(String property) {
        return "/" + property.replace("~", "~0").replace("/", "~1");
    }

    /**
     * What a kind brings to its stage checks.
     *
     * @param stages    the stages of the workflow, never empty
     * @param schema    the schema of the kind
     * @param validator the validator, for the mandatory fields of a part
     * @param layout    the layout of the kind, for the paths of the parts and the fragments
     * @param codec     the codec of the kind, for the part a stage operation writes
     * @param output    the output check of the kind, whose data path joins the tip with its parts
     */
    record Kit(List<Stage> stages, FormSchema schema, SchemaValidator validator, DocumentLayout layout,
    YamlDocumentCodec codec, OutputCheck output) {
    }

    /**
     * The files of the tip of an attempt, for a read of its data.
     *
     * @param attempt the attempt
     * @return the files of its tip, which list no directory
     */
    static OutputCheck.DocumentFiles tipFiles(SaveStep.Attempt attempt) {
        return new TipFiles(attempt);
    }

    /** The files of the tip of an attempt, read for its data; the data path lists no directory. */
    private static final class TipFiles implements OutputCheck.DocumentFiles {

        private final SaveStep.Attempt attempt;

        TipFiles(SaveStep.Attempt attempt) {
            this.attempt = attempt;
        }

        @Override
        public Optional<byte[]> content(String path) {
            return attempt.tipContent(path);
        }

        @Override
        public List<String> paths(String directory) {
            return List.of();
        }
    }
}
