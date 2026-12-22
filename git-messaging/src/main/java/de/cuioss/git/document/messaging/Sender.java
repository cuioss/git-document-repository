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
package de.cuioss.git.document.messaging;

import de.cuioss.git.document.store.Attestation;
import de.cuioss.git.document.store.Caller;

/**
 * The sender of one send (GDR-MSG-3), as the send resolved it once: what a delivery of the type {@code internal}
 * carries, and the pseudonym every other delivery names the sender by.
 *
 * @param caller      the caller, expecting the pseudonym
 * @param attestation the attestation of the send
 * @param pseudonym   the pseudonym the person directory resolved the caller to
 */
record Sender(Caller caller, Attestation attestation, String pseudonym) {
}
