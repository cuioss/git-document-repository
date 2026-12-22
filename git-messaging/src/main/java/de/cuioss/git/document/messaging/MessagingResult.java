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

import java.util.Objects;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import org.jspecify.annotations.Nullable;

/**
 * The result of a call of {@code git-messaging} (GDR-GEN-3), of the same shape as {@link StoreResult}: its outcome, the
 * value of a success, and a detail for every non-success.
 * <p>
 * The outcome is either one of the closed list {@link MessagingOutcome} or a non-success outcome of the store the call
 * passes on ({@link PassedOn}), which may itself be a Git outcome the store passed on. A call succeeds with
 * {@link MessagingOutcome#OK} only: the outcomes of the single deliveries of a send are in the {@link DeliveryReport}s
 * it carries.
 * <p>
 * A detail never carries anything GDR-NFR-3 and GDR-MSG-8 forbid: no subject, text or address of a message, no name,
 * no authority or subject of a person and no configured value. The result cannot check this: whoever calls the
 * canonical constructor or {@link #of(MessagingOutcome, String)} must pass a detail that is already safe, and
 * {@link #passOn(StoreResult)} keeps the detail of the store result it passes on.
 *
 * @param outcome the outcome
 * @param value   the value of a success; {@code null} for every non-success
 * @param detail  the detail of a non-success; {@code null} for a success
 * @param <V>     the type of the value
 * @since 0.1
 */
public record MessagingResult<V>(Outcome outcome, @Nullable V value, @Nullable String detail) {

    /**
     * The outcome of a call or of a delivery: one of the closed list {@link MessagingOutcome}, or a non-success outcome
     * of the store passed on as {@link PassedOn}.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits MessagingOutcome, PassedOn {

        /**
         * Tells whether this outcome is a success.
         *
         * @return whether the call ran or the delivery was made; never for an outcome passed on
         */
        boolean isSuccess();
    }

    /**
     * A non-success outcome of the store an operation of {@code git-messaging} passes on, for example
     * {@link StoreOutcome#MALFORMED} for a configuration it cannot read, or the outcome of a person directory that
     * cannot answer.
     *
     * @param store the outcome of the store, a non-success
     * @since 0.1
     */
    public record PassedOn(StoreResult.Outcome store) implements Outcome {

        /**
         * Checks that the outcome of the store is a non-success.
         *
         * @param store the outcome of the store
         * @throws NullPointerException     if {@code store} is {@code null}
         * @throws IllegalArgumentException if the outcome is {@link StoreOutcome#OK}
         */
        public PassedOn {
            Objects.requireNonNull(store, "store");
            if (store == StoreOutcome.OK) {
                throw new IllegalArgumentException("a success is not passed on");
            }
        }

        /**
         * Tells that an outcome passed on is no success.
         *
         * @return {@code false}
         */
        @Override
        public boolean isSuccess() {
            return false;
        }
    }

    /**
     * Checks the invariants of the result.
     *
     * @param outcome the outcome
     * @param value   the value, or {@code null}
     * @param detail  the detail, or {@code null}
     * @throws NullPointerException     if {@code outcome} is {@code null}
     * @throws IllegalArgumentException if the outcome is the success of a delivery, which only a {@link DeliveryReport}
     *                                  carries; if a success carries a detail; or if a non-success carries a value or
     *                                  no detail or a blank one
     */
    public MessagingResult {
        Objects.requireNonNull(outcome, "outcome");
        if (outcome == MessagingOutcome.OK) {
            if (detail != null) {
                throw new IllegalArgumentException("a success carries no detail");
            }
        } else {
            if (outcome.isSuccess()) {
                throw new IllegalArgumentException("the success of a call is OK: " + outcome);
            }
            if (detail == null || detail.isBlank()) {
                throw new IllegalArgumentException("a non-success needs a detail: " + outcome);
            }
            if (value != null) {
                throw new IllegalArgumentException("a non-success carries no value: " + outcome);
            }
        }
    }

    /**
     * Creates a success carrying a value.
     *
     * @param value the value
     * @param <V>   the type of the value
     * @return an {@link MessagingOutcome#OK} result with the value and no detail
     * @throws NullPointerException if {@code value} is {@code null}
     */
    public static <V> MessagingResult<V> ok(V value) {
        return new MessagingResult<>(MessagingOutcome.OK, Objects.requireNonNull(value, "value"), null);
    }

    /**
     * Creates a non-success of the {@code git-messaging} list.
     *
     * @param outcome the outcome, a non-success
     * @param detail  the detail, already safe
     * @param <V>     the type of the value
     * @return a result without value
     * @throws IllegalArgumentException if the outcome is a success
     */
    public static <V> MessagingResult<V> of(MessagingOutcome outcome, String detail) {
        if (outcome == MessagingOutcome.OK) {
            throw new IllegalArgumentException("use ok(value) for a success");
        }
        return new MessagingResult<>(outcome, null, detail);
    }

    /**
     * Passes on the non-success of a store result, keeping its outcome and its detail.
     *
     * @param result the non-success of the store
     * @param <V>    the type of the value
     * @return a result with the outcome {@link PassedOn} of the store outcome, the store detail and no value
     * @throws NullPointerException     if {@code result} is {@code null}
     * @throws IllegalArgumentException if the result is a success
     */
    public static <V> MessagingResult<V> passOn(StoreResult<?> result) {
        Objects.requireNonNull(result, "result");
        if (result.isOk()) {
            throw new IllegalArgumentException("a success is not passed on");
        }
        return new MessagingResult<>(new PassedOn(result.outcome()), null, result.detail());
    }

    /**
     * Tells whether the call succeeded.
     *
     * @return whether the outcome is {@link MessagingOutcome#OK}
     */
    public boolean isOk() {
        return outcome == MessagingOutcome.OK;
    }

    /**
     * Returns the name of an outcome as the log records of the module name it: the constant of
     * {@link MessagingOutcome}, or that of the store or Git outcome passed on.
     *
     * @param outcome the outcome
     * @return the name of the constant
     */
    static String name(Outcome outcome) {
        return switch (outcome) {
            case MessagingOutcome own -> own.name();
            case PassedOn(StoreResult.Outcome store) -> switch (store) {
                case StoreOutcome constant -> constant.name();
                case StoreResult.PassedOn(var git) -> git.name();
            };
        };
    }
}
