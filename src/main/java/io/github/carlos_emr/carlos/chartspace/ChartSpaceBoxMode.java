/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Arrays;
import java.util.Optional;

/**
 * How a box in a ChartSpace layout is shown (#4349). The {@link #id()} is what a stored layout
 * holds, so it must never change once released.
 *
 * <p>Patient data is never hidden silently: {@link #OFF} hides a box only while it is empty. A box
 * that is off but has data waits in the "More boxes" panel with its count, like {@link #TUCK}. The
 * page applies that rule, because only the page knows whether a box has data.</p>
 *
 * @since 2026-12-03
 */
public enum ChartSpaceBoxMode {

    /** Shown in its column; an empty box follows the clinic's empty-box rule. The default. */
    AUTO("auto"),
    /** Shown in its column even when it is empty. */
    ALWAYS("always"),
    /** Kept in the "More boxes" panel. */
    TUCK("tuck"),
    /** Not shown while it is empty; in the "More boxes" panel when it has data. */
    OFF("off");

    private final String id;

    ChartSpaceBoxMode(String id) {
        this.id = id;
    }

    /** @return the stored id, also the JSON value */
    @JsonValue
    public String id() {
        return id;
    }

    /**
     * @param id a stored or submitted id, compared exactly
     * @return the mode, or empty for {@code null} or an unknown id
     */
    public static Optional<ChartSpaceBoxMode> fromId(String id) {
        return Arrays.stream(values()).filter(mode -> mode.id.equals(id)).findFirst();
    }
}
