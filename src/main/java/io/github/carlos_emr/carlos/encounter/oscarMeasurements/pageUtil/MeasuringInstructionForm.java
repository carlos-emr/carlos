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

/**
 * One more measuring instruction for a type of measurements.
 *
 * @param typeDisplayName the name of the type
 * @param validation      the number of the rule that the values are checked with
 */
public record MeasuringInstructionForm(String typeDisplayName, String measuringInstrc, String validation) {

    private static final int LONGEST_INSTRUCTION = 255;

    void check(PageMessages messages) {
        if (StringUtils.isAnyEmpty(typeDisplayName, measuringInstrc)) {
            messages.addError("errors.invalid", "Display name and measuring instruction are required");
        } else {
            MeasurementText.check(messages, "The measuring instruction", measuringInstrc, LONGEST_INSTRUCTION);
        }
    }
}
