/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.List;

/**
 * Whether DHDR can be used on this install right now, what is missing when it is switched on
 * but not set up, and the settings the answer was worked out from. A controller reads it once and
 * hands it on, so one request acts on one reading of the settings.
 *
 * @param state    State the answer
 * @param missing  List&lt;Missing&gt; what an administrator must fix, for {@link State#NOT_SET_UP}
 * @param settings DhdrSettings the settings as read; {@code null} for {@link State#NOT_ONTARIO}
 *                 and {@link State#SCHEMA_NOT_READY}
 * @since 2026-12-08
 */
public record DhdrAvailability(State state, List<Missing> missing, DhdrSettings settings) {

    /** The answer, most restrictive first. */
    public enum State {
        /** The install is not an Ontario one: every DHDR route answers 404. */
        NOT_ONTARIO,
        /** The DHDR tables could not be read: treated as disabled. */
        SCHEMA_NOT_READY,
        /** DHDR is switched off: the clinical routes answer 404. */
        DISABLED,
        /** DHDR is switched on but something it needs is missing: the page says what. */
        NOT_SET_UP,
        /** DHDR can be used. */
        AVAILABLE
    }

    /** One thing DHDR needs that is not there. */
    public enum Missing {
        /** The DHDR endpoint value. */
        ENDPOINT_VALUE,
        /** A query shape this release knows. */
        QUERY_PROFILE,
        /** An active ONE ID profile. */
        ONE_ID_PROFILE,
        /** The ONE ID gateway mode. */
        ONE_ID_GATEWAY,
        /** The ONE ID step-up mode, which "Connect ONE ID" uses. */
        ONE_ID_STEP_UP
    }

    /**
     * Copies the list and refuses an answer that contradicts itself.
     *
     * @throws IllegalArgumentException when a state that needs the settings has none, or when
     *                                  something is listed as missing for a state other than
     *                                  {@link State#NOT_SET_UP}
     */
    public DhdrAvailability {
        missing = missing == null ? List.of() : List.copyOf(missing);
        boolean needsSettings = state == State.DISABLED || state == State.NOT_SET_UP || state == State.AVAILABLE;
        if (state == null || (needsSettings && settings == null)) {
            throw new IllegalArgumentException("this DHDR availability needs its settings");
        }
        if ((state == State.NOT_SET_UP) == missing.isEmpty()) {
            throw new IllegalArgumentException("only a DHDR that is not set up lists what is missing");
        }
    }

    /**
     * @return DhdrAvailability the answer for an install that is not an Ontario one
     */
    public static DhdrAvailability notOntario() {
        return new DhdrAvailability(State.NOT_ONTARIO, List.of(), null);
    }

    /**
     * @return DhdrAvailability the answer when the DHDR tables could not be read
     */
    public static DhdrAvailability schemaNotReady() {
        return new DhdrAvailability(State.SCHEMA_NOT_READY, List.of(), null);
    }

    /**
     * @param settings DhdrSettings the settings as read
     * @return DhdrAvailability the answer while DHDR is switched off
     */
    public static DhdrAvailability disabled(DhdrSettings settings) {
        return new DhdrAvailability(State.DISABLED, List.of(), settings);
    }

    /**
     * @param missing  List&lt;Missing&gt; what is missing; at least one item
     * @param settings DhdrSettings the settings as read
     * @return DhdrAvailability the answer while DHDR is switched on but not set up
     */
    public static DhdrAvailability notSetUp(List<Missing> missing, DhdrSettings settings) {
        return new DhdrAvailability(State.NOT_SET_UP, missing, settings);
    }

    /**
     * @param settings DhdrSettings the settings as read
     * @return DhdrAvailability the answer when DHDR can be used
     */
    public static DhdrAvailability available(DhdrSettings settings) {
        return new DhdrAvailability(State.AVAILABLE, List.of(), settings);
    }

    /**
     * @return boolean whether the clinical routes exist at all: DHDR is switched on in Ontario
     */
    public boolean isEnabled() {
        return state == State.AVAILABLE || state == State.NOT_SET_UP;
    }

    /**
     * @return boolean whether the install is an Ontario one, whatever the state of its DHDR tables
     */
    public boolean isOntario() {
        return state != State.NOT_ONTARIO;
    }

    /**
     * @return boolean whether a search can be sent
     */
    public boolean isAvailable() {
        return state == State.AVAILABLE;
    }
}
