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
 * The directory of the store: the closed outcome list {@link de.cuioss.git.document.directory.DirectoryOutcome} with
 * the result {@link de.cuioss.git.document.directory.DirectoryResult} and the log messages of {@code git-directory}
 * ({@link de.cuioss.git.document.directory.GitDirectoryLogMessages}). It holds the catalogs of GDR-DIR-1 with the
 * resolution of a reference {@code catalogs/<catalog>/<id>} ({@link de.cuioss.git.document.directory.Catalogs} and
 * {@link de.cuioss.git.document.directory.CatalogEntry}), and the read side of the person directory
 * ({@link de.cuioss.git.document.directory.GitPersonDirectory}, GDR-DIR-2 and GDR-DIR-4).
 */
@NullMarked
package de.cuioss.git.document.directory;

import org.jspecify.annotations.NullMarked;
