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
/**
 * The directory of the store (GDR-DIR): the catalogs of roles, teams, communication types and application entries, the
 * person directory {@code git} and the resolution of references to them.
 * <p>
 * The module requires {@code de.cuioss.git.document.forms} transitively, because its public API implements the
 * {@code CatalogResolver} of that module, returns the store's {@code StoreResult} and takes a JGit {@code Repository};
 * through it the module also reads {@code de.cuioss.git.document.store}, {@code de.cuioss.git.document.core}, JGit and
 * {@code de.cuioss.java.tools}, whose {@code LogRecord} the public holder {@code GitDirectoryLogMessages} exposes. It
 * requires {@code org.snakeyaml.engine} (snakeyaml-engine 3.2, the YAML library of {@code git-forms}) to read the list
 * files of the catalogs, whose root is a sequence; no type of it appears in the public API. It requires
 * {@code org.jspecify} statically for the null-safety annotations.
 * <p>
 * It provides the person directory {@code git} ({@code GitPersonDirectory}) to {@link java.util.ServiceLoader}. The
 * instance {@code ServiceLoader} creates through the public no-argument constructor is unconfigured and unattached:
 * every read answers {@code UNAVAILABLE}. An application builds the provider with {@code GitPersonDirectory.from} from
 * its configuration, hands it to {@code StoreProviders.select} as a candidate in place of the loaded one, and attaches
 * it to the writer of the persons' repository.
 */
module de.cuioss.git.document.directory {
    exports de.cuioss.git.document.directory;

    requires transitive de.cuioss.git.document.forms;
    requires org.snakeyaml.engine;
    requires static org.jspecify;

    provides de.cuioss.git.document.store.PersonDirectory
            with de.cuioss.git.document.directory.GitPersonDirectory;
}
