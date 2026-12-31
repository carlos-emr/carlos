/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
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
