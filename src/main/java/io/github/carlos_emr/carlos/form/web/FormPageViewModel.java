/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.Map;

/**
 * What the page of a medical form draws. A form that shows more has a record of its own with the same {@code values} and
 * {@code checked}, so that its page is written in the same way.
 *
 * @param formClass the name under which the form is saved
 * @param link      the name of the page, to come back to after saving
 * @param formId    the saved version, 0 for a new form
 * @param viewOnly  whether the page offers no save
 * @param values    the stored values by their column names, as texts; the state of a box is {@value #CHECKED}
 * @since 2026-12-31
 */
public record FormPageViewModel(String formClass, String link, int formId, boolean viewOnly, Map<String, String> values) {

    /** How the readers of the form records hand over a box that is ticked. */
    private static final String CHECKED = "checked='checked'";

    public FormPageViewModel {
        values = Map.copyOf(values);
    }

    /** The attribute of the box of this column, or nothing. */
    public String checked(String column) {
        return CHECKED.equals(values.get(column)) ? "checked" : "";
    }
}
