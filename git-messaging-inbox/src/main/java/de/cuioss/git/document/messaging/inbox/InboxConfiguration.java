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
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The configuration of the inbox, read from the shared configuration tree: the key {@value #KEY_RETENTION}
 * (GDR-INBOX-4), and the alias of the repository of the persons, {@value #KEY_PERSONS_REPOSITORY}, by default
 * {@value #KEY_REPOSITORY} (GDR-INBOX-1). Every other key is ignored, as {@code git-messaging} ignores the keys of its
 * section it does not know.
 *
 * @param retention         how long a done message stays in the current record
 * @param personsRepository the alias the configuration names for the repository of the persons, or {@code null} for a
 *                          configuration that names none
 */
record InboxConfiguration(Period retention, @Nullable String personsRepository) {

    /** The key of the retention of done messages. */
    static final String KEY_RETENTION = "messaging.inbox.retention";

    /** The key of the alias of the directory's repository, the default of {@value #KEY_PERSONS_REPOSITORY}. */
    static final String KEY_REPOSITORY = "directory.repository";

    /** The key of the alias of the repository of the persons, which holds the inbox. */
    static final String KEY_PERSONS_REPOSITORY = "directory.persons.repository";

    /** The retention of a configuration without {@value #KEY_RETENTION}. */
    static final Period DEFAULT_RETENTION = Period.ofDays(90);

    /**
     * A key looked up in the tree.
     *
     * @param present whether the tree holds the key
     * @param value   its value, {@code null} for an absent key and for a key without a value
     */
    private record Found(boolean present, @Nullable Object value) {

        private static final Found ABSENT = new Found(false, null);
    }

    /**
     * Reads the configuration of the inbox.
     *
     * @param configuration the root of the configuration, nested maps keyed by segment
     * @return {@link StoreOutcome#OK} with the configuration, the default retention for an absent key and no alias for a
     *         configuration with neither repository key; or {@link StoreOutcome#MALFORMED} naming the key, or the
     *         section above it, that is no positive ISO 8601 period, no alias or no mapping
     * @throws NullPointerException if {@code configuration} is {@code null}
     */
    static StoreResult<InboxConfiguration> from(Map<String, ?> configuration) {
        Objects.requireNonNull(configuration, "configuration");
        StoreResult<Found> retention = find(configuration, KEY_RETENTION);
        if (!retention.isOk()) {
            return Inbox.passOn(retention);
        }
        StoreResult<Period> period = retention(Inbox.value(retention));
        if (!period.isOk()) {
            return Inbox.passOn(period);
        }
        for (String key : List.of(KEY_PERSONS_REPOSITORY, KEY_REPOSITORY)) {
            StoreResult<Found> alias = find(configuration, key);
            if (!alias.isOk()) {
                return Inbox.passOn(alias);
            }
            if (Inbox.value(alias).present()) {
                return Inbox.value(alias).value() instanceof String text && !text.isBlank()
                        ? StoreResult.ok(new InboxConfiguration(Inbox.value(period), text)) : malformed(key);
            }
        }
        return StoreResult.ok(new InboxConfiguration(Inbox.value(period), null));
    }

    /** Looks a key up, segment by segment; a section on the way that is no mapping is malformed. */
    private static StoreResult<Found> find(Map<?, ?> configuration, String key) {
        Map<?, ?> section = configuration;
        String[] segments = key.split("\\.");
        StringBuilder path = new StringBuilder();
        for (int index = 0;index < segments.length - 1;index++) {
            path.append(index == 0 ? "" : ".").append(segments[index]);
            if (!section.containsKey(segments[index])) {
                return StoreResult.ok(Found.ABSENT);
            }
            if (!(section.get(segments[index]) instanceof Map<?, ?> nested)) {
                return malformed(path.toString());
            }
            section = nested;
        }
        String leaf = segments[segments.length - 1];
        return StoreResult.ok(section.containsKey(leaf) ? new Found(true, section.get(leaf)) : Found.ABSENT);
    }

    private static StoreResult<Period> retention(Found found) {
        if (!found.present()) {
            return StoreResult.ok(DEFAULT_RETENTION);
        }
        if (!(found.value() instanceof String text)) {
            return malformed(KEY_RETENTION);
        }
        try {
            Period period = Period.parse(text);
            boolean negativePart = period.getYears() < 0 || period.getMonths() < 0 || period.getDays() < 0;
            return period.isZero() || negativePart ? malformed(KEY_RETENTION) : StoreResult.ok(period);
        } catch (DateTimeParseException | ArithmeticException _) {
            // weeks that overflow the days of a period leave Period.parse as an ArithmeticException
            return malformed(KEY_RETENTION);
        }
    }

    private static <V> StoreResult<V> malformed(String key) {
        return StoreResult.of(StoreOutcome.MALFORMED, key + " is malformed");
    }
}
