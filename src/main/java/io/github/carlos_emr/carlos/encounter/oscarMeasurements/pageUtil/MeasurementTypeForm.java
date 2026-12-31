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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import org.apache.commons.lang3.StringUtils;

import java.util.Locale;

/**
 * A new type of measurements.
 *
 * @param validation the number of the rule that its values are checked with
 */
public record MeasurementTypeForm(String type, String typeDesc, String typeDisplayName, String measuringInstrc,
        String validation) {

    private static final int LONGEST_CODE = 50;
    private static final int LONGEST_TEXT = 255;
    private static final int LONGEST_RULE = 100;

    void check(PageMessages messages) {
        if (StringUtils.isBlank(type)) {
            messages.addError("errors.invalid", "Measurement type is required");
            return;
        }
        MeasurementText.check(messages, "The type", type.trim(), LONGEST_CODE);
        MeasurementText.checkRequired(messages, "The type description", typeDesc, LONGEST_TEXT);
        MeasurementText.checkRequired(messages, "The display name", typeDisplayName, LONGEST_TEXT);
        MeasurementText.check(messages, "The measuring instruction", measuringInstrc, LONGEST_TEXT);
        MeasurementText.checkRequired(messages, "The validation", validation, LONGEST_RULE);
    }

    /** The type as it is stored. Its code is in capital letters; the measurements of the patients refer to it by that. */
    // FindSecBugs IMPROPER_UNICODE: the code is no decision about access, and only codes of ASCII characters are stored.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "one stored form of the code, not a decision about access; only ASCII codes are stored")
    MeasurementType toType() {
        MeasurementType added = new MeasurementType();
        added.setType(type.trim().toUpperCase(Locale.ROOT));
        added.setTypeDescription(typeDesc);
        added.setTypeDisplayName(typeDisplayName);
        added.setMeasuringInstruction(measuringInstrc);
        added.setValidation(validation);
        return added;
    }
}
