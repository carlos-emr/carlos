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

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * One item a ChartSpace header row can hold (#4349), as OSCAR 19's eChart header shows them: the
 * patient's details, the page's own controls and links to the legacy patient pages. A layout places
 * them in up to {@link #MAX_ROWS} rows ({@link ChartSpaceLayout#header()}); each item appears at most
 * once, except {@link #SPACER}, which may appear once in each row.
 *
 * <p>The {@link #REQUIRED} items are in every layout: {@link #EDIT_LAYOUT}, without which a provider
 * could not get back into the layout editor, and the patient's {@link #NAME} and
 * {@link #DATE_OF_BIRTH}, which together tell whose chart is open. They may be moved, never removed;
 * a submitted layout without one is refused, and a stored one has it put back
 * ({@link ChartSpaceLayoutValidator}).</p>
 *
 * @since 2026-12-08
 */
public enum ChartSpaceHeaderItem {

    // The patient's details. Their values are built on the server (ChartSpaceHeaderViewModelAssembler).
    NAME("name", Kind.PATIENT),
    AGE("age", Kind.PATIENT),
    DATE_OF_BIRTH("dob", Kind.PATIENT),
    SEX("sex", Kind.PATIENT),
    GENDER("gender", Kind.PATIENT),
    PRONOUN("pronoun", Kind.PATIENT),
    HIN("hin", Kind.PATIENT),
    /** The legacy header's phone: the preferred number(s), else the home or (by preference) cell number. */
    PHONE("phone", Kind.PATIENT),
    CELL_PHONE("cellPhone", Kind.PATIENT),
    HOME_PHONE("homePhone", Kind.PATIENT),
    WORK_PHONE("workPhone", Kind.PATIENT),
    EMAIL("email", Kind.PATIENT),
    ADDRESS("address", Kind.PATIENT),
    CITY("city", Kind.PATIENT),
    PROVINCE("province", Kind.PATIENT),
    POSTAL("postal", Kind.PATIENT),
    MRP("mrp", Kind.PATIENT),
    NEXT_APPOINTMENT("nextAppointment", Kind.PATIENT),
    ROSTER_STATUS("rosterStatus", Kind.PATIENT),
    PATIENT_STATUS("patientStatus", Kind.PATIENT),
    CHART_NO("chartNo", Kind.PATIENT),
    LANGUAGE("language", Kind.PATIENT),

    // The page's own controls, drawn by chartSpace.jsp.
    LAYOUT_NAME("layoutName", Kind.PAGE),
    EDIT_LAYOUT("editLayout", Kind.PAGE),
    SEARCH("search", Kind.PAGE),
    LEGACY_CHART("legacyChart", Kind.PAGE),

    // Links to the legacy patient pages, as on the legacy eChart header. Each page checks its own rights.
    MASTER_RECORD("masterRecord", Kind.LINK),
    APPOINTMENT_HISTORY("appointmentHistory", Kind.LINK),
    CALCULATORS("calculators", Kind.LINK),

    /** Pushes the items after it to the end of its row. */
    SPACER("spacer", Kind.SPACER);

    /** What an item is. */
    public enum Kind {
        /** A detail of the patient, with a value from the server. */
        PATIENT,
        /** One of the page's own controls. */
        PAGE,
        /** A link to a legacy patient page. */
        LINK,
        /** Space, no content. */
        SPACER
    }

    /** The most header rows a layout may have. */
    public static final int MAX_ROWS = 3;

    /** The items every header holds, in the order they are put back where missing. */
    public static final List<ChartSpaceHeaderItem> REQUIRED = List.of(NAME, DATE_OF_BIRTH, EDIT_LAYOUT);

    /** The header every preset starts with: the patient bar ChartSpace has always shown, and the date of birth. */
    public static final List<List<String>> DEFAULT_ROWS = List.of(List.of(NAME.id, AGE.id, DATE_OF_BIRTH.id,
            LAYOUT_NAME.id, EDIT_LAYOUT.id, SPACER.id, SEARCH.id, LEGACY_CHART.id));

    private final String id;
    private final Kind kind;

    ChartSpaceHeaderItem(String id, Kind kind) {
        this.id = id;
        this.kind = kind;
    }

    /** @return the id stored in the layout and used by the page */
    public String id() {
        return id;
    }

    /** @return what the item is */
    public Kind kind() {
        return kind;
    }

    /** @return whether every header must hold this item */
    public boolean required() {
        return REQUIRED.contains(this);
    }

    /** @return the bundle key of the item's name, as the editor lists it and as a value's label */
    public String labelKey() {
        return "chartspace.header." + id;
    }

    /**
     * @param id a stored id
     * @return the item, or empty for an unknown id
     */
    public static Optional<ChartSpaceHeaderItem> fromId(String id) {
        return id == null ? Optional.empty() : Arrays.stream(values()).filter(item -> item.id.equals(id)).findFirst();
    }
}
