/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import org.apache.commons.lang3.StringUtils;

import java.util.regex.Pattern;

/** What may stand in the texts of a type of measurements: letters without accents, digits, white space and {@code , . ? _}. */
final class MeasurementText {

    private static final Pattern ACCEPTED = Pattern.compile("[\\w\\s,.?]*");

    private MeasurementText() {
    }

    /**
     * @param name    how the page names the field
     * @param longest the width of the column that stores the value
     */
    static void checkRequired(PageMessages messages, String name, String value, int longest) {
        if (StringUtils.isBlank(value)) {
            messages.addError("errors.required", name);
        } else {
            check(messages, name, value, longest);
        }
    }

    static void check(PageMessages messages, String name, String value, int longest) {
        if (value == null) {
            return;
        }
        if (!ACCEPTED.matcher(value).matches()) {
            messages.addError("errors.invalid", name + " " + value);
        }
        if (value.length() > longest) {
            messages.addError("errors.maxlength", name + " " + value, String.valueOf(longest));
        }
    }
}
