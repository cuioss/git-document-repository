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

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.git.document.store.TagCatalog;
import de.cuioss.git.document.store.TagCatalog.Cardinality;
import de.cuioss.git.document.store.TagCatalog.Carrier;
import de.cuioss.git.document.store.TypedLink;
import org.jspecify.annotations.Nullable;

/**
 * The catalogs of the tests of tag fields, restricted link fields and the document search: a {@link CatalogResolver}
 * that answers from fixed entries, as a provider answers from its published snapshot. The tag catalogs
 * {@code company} (documents and persons, many: {@code gip}, {@code acme}, {@code former}), {@code priority}
 * (documents, one: {@code high}, {@code low}) and {@code skill} (persons only: {@code java}), and the plain catalogs
 * {@code team} ({@code payments}, {@code legacy}) and {@code role} ({@code reviewer}). A test retires an entry and
 * makes every read fail with an outcome, as a stale catalog does.
 */
class TestCatalogs implements CatalogResolver {

    private static final Map<String, Set<String>> ENTRIES = Map.of(
            "company", Set.of("gip", "acme", "former"),
            "priority", Set.of("high", "low"),
            "skill", Set.of("java"),
            "team", Set.of("payments", "legacy"),
            "role", Set.of("reviewer"));

    private static final Map<String, TagCatalog> TAG_CATALOGS = Map.of(
            "company", new TagCatalog("company", Set.of(Carrier.DOCUMENTS, Carrier.PERSONS), Cardinality.MANY),
            "priority", new TagCatalog("priority", Set.of(Carrier.DOCUMENTS), Cardinality.ONE),
            "skill", new TagCatalog("skill", Set.of(Carrier.PERSONS), Cardinality.MANY));

    private final Set<String> retired = ConcurrentHashMap.newKeySet();
    private volatile @Nullable StoreOutcome failing;

    /** Retires an entry, named as {@code catalogs/<catalog>/<id>}: it still resolves and is answered as retired. */
    void retire(String reference) {
        retired.add(reference);
    }

    /** Makes every resolution fail with the outcome, or answer again for {@code null}. */
    void fail(@Nullable StoreOutcome outcome) {
        failing = outcome;
    }

    @Override
    public StoreResult<Boolean> resolve(String catalog, String id) {
        @Nullable StoreOutcome outcome = failing;
        if (outcome != null) {
            return StoreResult.of(outcome, "catalogs: unreadable");
        }
        return StoreResult.ok(ENTRIES.getOrDefault(catalog, Set.of()).contains(id));
    }

    @Override
    public StoreResult<Boolean> retired(String catalog, String id) {
        @Nullable StoreOutcome outcome = failing;
        if (outcome != null) {
            return StoreResult.of(outcome, "catalogs: unreadable");
        }
        return StoreResult.ok(retired.contains(TypedLink.CATALOGS + "/" + catalog + "/" + id));
    }

    @Override
    public Optional<TagCatalog> tagCatalog(String catalog) {
        return Optional.ofNullable(TAG_CATALOGS.get(catalog));
    }
}
