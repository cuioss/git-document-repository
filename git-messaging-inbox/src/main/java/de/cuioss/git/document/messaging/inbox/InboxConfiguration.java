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

import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;

/**
 * The configuration of the inbox: the key {@value #KEY_RETENTION} of the shared configuration tree (GDR-INBOX-4). Every
 * other key is ignored, as {@code git-messaging} ignores the keys of its section it does not know.
 *
 * @param retention how long a done message stays in the current record
 */
record InboxConfiguration(Period retention) {

    /** The key of the retention of done messages. */
    static final String KEY_RETENTION = "messaging.inbox.retention";

    /** The retention of a configuration without {@value #KEY_RETENTION}. */
    static final Period DEFAULT_RETENTION = Period.ofDays(90);

    /**
     * Reads the retention from a configuration.
     *
     * @param configuration the root of the configuration, nested maps keyed by segment
     * @return {@link StoreOutcome#OK} with the configuration, the default for an absent key; or
     *         {@link StoreOutcome#MALFORMED} naming the key, or the section above it, that is no positive ISO 8601
     *         period or no mapping
     * @throws NullPointerException if {@code configuration} is {@code null}
     */
    static StoreResult<InboxConfiguration> from(Map<String, ?> configuration) {
        Map<?, ?> section = Objects.requireNonNull(configuration, "configuration");
        String[] segments = KEY_RETENTION.split("\\.");
        StringBuilder path = new StringBuilder();
        for (int index = 0;index < segments.length - 1;index++) {
            path.append(index == 0 ? "" : ".").append(segments[index]);
            if (!section.containsKey(segments[index])) {
                return StoreResult.ok(new InboxConfiguration(DEFAULT_RETENTION));
            }
            if (!(section.get(segments[index]) instanceof Map<?, ?> nested)) {
                return malformed(path.toString());
            }
            section = nested;
        }
        String leaf = segments[segments.length - 1];
        if (!section.containsKey(leaf)) {
            return StoreResult.ok(new InboxConfiguration(DEFAULT_RETENTION));
        }
        return section.get(leaf) instanceof String text ? retention(text) : malformed(KEY_RETENTION);
    }

    private static StoreResult<InboxConfiguration> retention(String text) {
        try {
            Period period = Period.parse(text);
            boolean negativePart = period.getYears() < 0 || period.getMonths() < 0 || period.getDays() < 0;
            return period.isZero() || negativePart ? malformed(KEY_RETENTION)
                    : StoreResult.ok(new InboxConfiguration(period));
        } catch (DateTimeParseException | ArithmeticException _) {
            // weeks that overflow the days of a period leave Period.parse as an ArithmeticException
            return malformed(KEY_RETENTION);
        }
    }

    private static StoreResult<InboxConfiguration> malformed(String key) {
        return StoreResult.of(StoreOutcome.MALFORMED, key + " is malformed");
    }
}
