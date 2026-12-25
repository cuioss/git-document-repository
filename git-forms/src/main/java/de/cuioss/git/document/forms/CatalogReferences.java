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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.git.document.store.TagCriteria;
import de.cuioss.git.document.store.TypedLink;
import org.jspecify.annotations.Nullable;

/**
 * The checks of the fields of valid data that reference a document or a catalog entry, applied on every attempt of a
 * save: the link fields (GDR-FORMS-8), also those a schema restricts to named catalogs (GDR-FORMS-12), and the tag
 * fields (GDR-FORMS-10).
 * <p>
 * A field that breaks a rule is a {@link Violation} at its JSON Pointer with a fixed message; neither names the value
 * (GDR-NFR-3). A resolution that fails ends the check with its outcome passed on, so a catalog that is stale or cannot
 * be read refuses the save as that outcome and never as an invalid field. The catalogs are asked through the
 * {@link CatalogResolver}, which answers from its published snapshot: the check is not atomic with the push, so an
 * entry retired between the read and the push may be assigned once (GDR-DIR-11).
 * <p>
 * A retired entry is refused only where it is newly assigned: a field of the same kind of the tip of the attempt that
 * holds the value keeps it ({@link HeldFields}). An instance holds no state and serves every attempt.
 */
final class CatalogReferences {

    /** The message of the violation of a link field whose target does not exist (GDR-FORMS-8). */
    static final String NO_SUCH_TARGET = "link: no such target";

    /** The message of a link in a restricted field that references no catalog the schema names (GDR-FORMS-12). */
    static final String OTHER_CATALOG = "link: not an entry of a catalog the schema names";

    /** The message of a newly assigned link in a restricted field whose target is retired (GDR-FORMS-12). */
    static final String RETIRED_TARGET = "link: a retired entry, which is not newly assigned";

    /** The message of a tag field whose value is no reference {@code catalogs/<catalog>/<id>} (GDR-FORMS-10). */
    static final String NOT_A_TAG = "tag: not of the form catalogs/<catalog>/<id>";

    /** The message of a tag field that references no tag catalog applying to documents (GDR-FORMS-10). */
    static final String NOT_FOR_DOCUMENTS = "tag: no tag catalog that applies to documents";

    /** The message of a tag field that names no entry of its tag catalog (GDR-FORMS-10). */
    static final String NO_SUCH_TAG = "tag: no such entry";

    /** The message of a tag beyond the one a catalog of the cardinality {@code one} allows (GDR-FORMS-10). */
    static final String SECOND_TAG = "tag: more than one tag of a catalog of the cardinality one";

    /** The message of a newly assigned tag that is retired (GDR-FORMS-10). */
    static final String RETIRED_TAG = "tag: a retired entry, which is not newly assigned";

    private final LinkTargets links;
    private final CatalogResolver catalogs;

    /**
     * Creates the checks.
     *
     * @param links the resolution of the link targets, whose catalog resolver also answers for the tags
     */
    CatalogReferences(LinkTargets links) {
        this.links = links;
        this.catalogs = links.catalogs();
    }

    /**
     * Checks every link field (GDR-FORMS-8, GDR-FORMS-12): a text of neither link form, a link in a restricted field
     * that is no catalog link into a catalog every restriction of the field names, a link whose target does not exist,
     * and a newly assigned link of a restricted field whose target is retired, are violations.
     *
     * @param values  the valid data of the attempt
     * @param formats the {@code format} annotations of their evaluation
     * @param held    the comparison with the tip of the attempt
     * @return the violations, or the failure of a resolution
     */
    Checked links(Map<String, @Nullable Object> values, List<SchemaValidator.FormatAnnotation> formats,
            HeldFields held) {
        Map<String, List<Set<String>>> restrictions = LinkFields.restrictions(values, formats);
        List<LinkFields.Field> fields = LinkFields.collect(values, formats, LinkFields.LINK_FORMAT);
        List<Violation> violations = new ArrayList<>();
        List<Reference> restricted = new ArrayList<>();
        for (LinkFields.Field field : fields) {
            @Nullable FormsResult<?> failure = link(field, restrictions.getOrDefault(field.pointer(), List.of()),
                    violations, restricted);
            if (failure != null) {
                return Checked.failed(failure);
            }
        }
        return withRetired(violations, restricted, new Entered(fields, values, LinkFields.LINK_FORMAT, held),
                RETIRED_TARGET);
    }

    /**
     * Checks one link field: adds its violation, or it to {@code restricted} when it is an existing entry of a
     * restricted field.
     *
     * @return the failure of the resolution, which ends the check, or {@code null}
     */
    private @Nullable FormsResult<?> link(LinkFields.Field field, List<Set<String>> named, List<Violation> violations,
            List<Reference> restricted) {
        StoreResult<TypedLink> parsed = TypedLink.parse(field.text());
        if (!parsed.isOk()) {
            violations.add(new Violation(field.pointer(), Objects.requireNonNull(parsed.detail())));
            return null;
        }
        TypedLink link = Objects.requireNonNull(parsed.value());
        if (!allowed(link, named)) {
            violations.add(new Violation(field.pointer(), OTHER_CATALOG));
            return null;
        }
        FormsResult<Boolean> exists = links.exists(link);
        if (!exists.isOk()) {
            return exists;
        }
        if (!Boolean.TRUE.equals(exists.value())) {
            violations.add(new Violation(field.pointer(), NO_SUCH_TARGET));
        } else if (!named.isEmpty() && link instanceof TypedLink.CatalogLink(String catalog, String id)) {
            restricted.add(new Reference(field, catalog, id));
        }
        return null;
    }

    /** Whether a link satisfies every restriction of its field: a catalog link into a catalog each one names. */
    private static boolean allowed(TypedLink link, List<Set<String>> named) {
        if (named.isEmpty()) {
            return true;
        }
        return link instanceof TypedLink.CatalogLink(String catalog, _)
                && named.stream().allMatch(catalogs -> catalogs.contains(catalog));
    }

    /**
     * Checks every tag field (GDR-FORMS-10): a value that is no reference, a reference into a catalog that is no tag
     * catalog applying to documents, a reference to no entry of its catalog, a tag beyond the one a catalog of the
     * cardinality {@code one} allows across the tag fields of the document, and a newly assigned retired tag, are
     * violations.
     *
     * @param values  the valid data of the attempt
     * @param formats the {@code format} annotations of their evaluation
     * @param held    the comparison with the tip of the attempt
     * @return the violations, or the failure of a resolution
     */
    Checked tags(Map<String, @Nullable Object> values, List<SchemaValidator.FormatAnnotation> formats,
            HeldFields held) {
        List<LinkFields.Field> fields = LinkFields.collect(values, formats, LinkFields.TAG_FORMAT);
        List<Violation> violations = new ArrayList<>();
        List<Reference> tags = new ArrayList<>();
        Map<String, Integer> perCatalog = new HashMap<>();
        for (LinkFields.Field field : fields) {
            @Nullable FormsResult<?> failure = tag(field, perCatalog, violations, tags);
            if (failure != null) {
                return Checked.failed(failure);
            }
        }
        return withRetired(violations, tags, new Entered(fields, values, LinkFields.TAG_FORMAT, held), RETIRED_TAG);
    }

    /**
     * Checks one tag field: adds its violation, or it to {@code tags} when it is a tag the document may hold.
     *
     * @param perCatalog the tags counted so far, by catalog
     * @return the failure of the resolution, which ends the check, or {@code null}
     */
    private @Nullable FormsResult<?> tag(LinkFields.Field field, Map<String, Integer> perCatalog,
            List<Violation> violations, List<Reference> tags) {
        Optional<TypedLink.CatalogLink> reference = TagCriteria.reference(field.text());
        if (reference.isEmpty()) {
            violations.add(new Violation(field.pointer(), NOT_A_TAG));
            return null;
        }
        Reference tag = new Reference(field, reference.get().catalog(), reference.get().id());
        Optional<TagCatalog> declared = catalogs.tagCatalog(tag.catalog());
        if (declared.isEmpty() || !declared.get().appliesTo(TagCatalog.Carrier.DOCUMENTS)) {
            violations.add(new Violation(field.pointer(), NOT_FOR_DOCUMENTS));
            return null;
        }
        StoreResult<Boolean> resolved = catalogs.resolve(tag.catalog(), tag.id());
        if (!resolved.isOk()) {
            return FormsResult.passOn(resolved);
        }
        if (!Boolean.TRUE.equals(resolved.value())) {
            violations.add(new Violation(field.pointer(), NO_SUCH_TAG));
        } else if (declared.get().cardinality() == TagCatalog.Cardinality.ONE
                && perCatalog.merge(tag.catalog(), 1, Integer::sum) > 1) {
            violations.add(new Violation(field.pointer(), SECOND_TAG));
        } else {
            tags.add(tag);
        }
        return null;
    }

    /**
     * Adds the violation of every reference that is retired and newly assigned. The tip is compared only when a
     * reference is retired at all, so a save without one never reads it for this check.
     */
    private Checked withRetired(List<Violation> violations, List<Reference> references, Entered entered,
            String message) {
        Set<LinkFields.Field> retired = new HashSet<>();
        for (Reference reference : references) {
            StoreResult<Boolean> answered = catalogs.retired(reference.catalog(), reference.id());
            if (!answered.isOk()) {
                return Checked.failed(FormsResult.passOn(answered));
            }
            if (Boolean.TRUE.equals(answered.value())) {
                retired.add(reference.field());
            }
        }
        if (!retired.isEmpty()) {
            FormsResult<List<LinkFields.Field>> assigned = entered.held().entered(entered.fields(), entered.values(),
                    entered.format());
            if (!assigned.isOk()) {
                return Checked.failed(assigned);
            }
            for (LinkFields.Field field : Objects.requireNonNull(assigned.value())) {
                if (retired.contains(field)) {
                    violations.add(new Violation(field.pointer(), message));
                }
            }
        }
        return new Checked(violations, null);
    }

    /** A field that references an entry of a catalog. */
    private record Reference(LinkFields.Field field, String catalog, String id) {
    }

    /** What the comparison with the tip needs: every field of the format, the data and the comparison. */
    private record Entered(List<LinkFields.Field> fields, Map<String, @Nullable Object> values, String format,
    HeldFields held) {
    }

    /**
     * The result of one check.
     *
     * @param violations the violations, none for fields that pass; empty when {@code failure} is set
     * @param failure    the non-success of a resolution or of the read of the tip, which ends the check; else
     *                   {@code null}
     */
    record Checked(List<Violation> violations, @Nullable FormsResult<?> failure) {

        /** Copies the violations. */
        Checked {
            violations = List.copyOf(violations);
        }

        /** The check a failed resolution ended. */
        static Checked failed(FormsResult<?> failure) {
            return new Checked(List.of(), failure);
        }
    }
}
