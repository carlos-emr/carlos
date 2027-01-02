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
import io.github.carlos_emr.carlos.app.mvc.form.Label;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * A new type of measurements.
 *
 * @param validation the number of the rule that its values are checked with
 */
public record MeasurementTypeForm(
        @Label("encounter.oscarMeasurements.Measurements.headingType")
        @NotBlank(message = "errors.required")
        @Pattern(regexp = MeasurementText.ACCEPTED_PATTERN, message = "errors.invalid")
        @Size(max = MeasurementTypeForm.LONGEST_CODE, message = "errors.maxlength")
        String type,

        @Label("encounter.oscarMeasurements.Measurements.headingTypeDesc")
        @NotBlank(message = "errors.required")
        @Pattern(regexp = MeasurementText.ACCEPTED_PATTERN, message = "errors.invalid")
        @Size(max = MeasurementTypeForm.LONGEST_TEXT, message = "errors.maxlength")
        String typeDesc,

        @Label("encounter.oscarMeasurements.Measurements.headingDisplayName")
        @NotBlank(message = "errors.required")
        @Pattern(regexp = MeasurementText.ACCEPTED_PATTERN, message = "errors.invalid")
        @Size(max = MeasurementTypeForm.LONGEST_TEXT, message = "errors.maxlength")
        String typeDisplayName,

        @Label("encounter.oscarMeasurements.Measurements.headingMeasuringInstrc")
        @Pattern(regexp = MeasurementText.ACCEPTED_PATTERN, message = "errors.invalid")
        @Size(max = MeasurementTypeForm.LONGEST_TEXT, message = "errors.maxlength")
        String measuringInstrc,

        @Label("encounter.oscarMeasurements.Measurements.headingValidation")
        @NotBlank(message = "errors.required")
        @Pattern(regexp = MeasurementText.ACCEPTED_PATTERN, message = "errors.invalid")
        @Size(max = MeasurementTypeForm.LONGEST_RULE, message = "errors.maxlength")
        String validation) {

    static final int LONGEST_CODE = 50;
    static final int LONGEST_TEXT = 255;
    static final int LONGEST_RULE = 100;

    public MeasurementTypeForm {
        type = type == null ? null : type.trim();
    }

    /** The type as it is stored. Its code is in capital letters; the measurements of the patients refer to it by that. */
    // FindSecBugs IMPROPER_UNICODE: the code is no decision about access, and only codes of ASCII characters are stored.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "one stored form of the code, not a decision about access; only ASCII codes are stored")
    MeasurementType toType() {
        MeasurementType added = new MeasurementType();
        added.setType(type.toUpperCase(Locale.ROOT));
        added.setTypeDescription(typeDesc);
        added.setTypeDisplayName(typeDisplayName);
        added.setMeasuringInstruction(measuringInstrc);
        added.setValidation(validation);
        return added;
    }
}
