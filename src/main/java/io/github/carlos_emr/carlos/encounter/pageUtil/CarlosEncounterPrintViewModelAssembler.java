/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026: extracted from encounter/encounterPrint.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link CarlosEncounterPrintViewModel} for {@code encounter/encounterPrint.jsp},
 * isolating each printed chart to the request's own authorized patient and revision (issue #4673).
 */
@Component
public class CarlosEncounterPrintViewModelAssembler {

    private final CarlosEchartHistoryPrintViewModelAssembler historyPrintAssembler;

    /**
     * Creates the assembler delegating patient-isolated revision loading to
     * {@link CarlosEchartHistoryPrintViewModelAssembler}.
     *
     * @param historyPrintAssembler CarlosEchartHistoryPrintViewModelAssembler loading header and revision fields
     */
    public CarlosEncounterPrintViewModelAssembler(CarlosEchartHistoryPrintViewModelAssembler historyPrintAssembler) {
        this.historyPrintAssembler = historyPrintAssembler;
    }

    /**
     * Builds the view model for the legacy encounter print popup, including optional heading
     * overrides from {@link CarlosProperties}.
     *
     * @param user           LoggedInInfo authenticated clinician
     * @param printedPatient String canonical positive demographic identifier
     * @param echartid       String optional historical {@code eChart} identifier
     * @return CarlosEncounterPrintViewModel ready for rendering
     * @throws IllegalArgumentException if {@code printedPatient} is not a positive integer identifier
     * @throws SecurityException        if the user may not access the requested patient record
     */
    public CarlosEncounterPrintViewModel assemble(LoggedInInfo user, String printedPatient, String echartid) {
        CarlosEchartHistoryPrintViewModel base = historyPrintAssembler.assemble(user, printedPatient, echartid);
        CarlosProperties properties = CarlosProperties.getInstance();
        return new CarlosEncounterPrintViewModel(
                base.eChartTimeStamp(),
                base.patientLastName(),
                base.patientFirstName(),
                base.patientSex(),
                base.patientAge(),
                base.familyDoctorName(),
                customLabel(properties, "otherMedications"),
                customLabel(properties, "medicalHistory"),
                customLabel(properties, "ongoingConcerns"),
                base.socialHistory(),
                base.familyHistory(),
                base.medicalHistory(),
                base.ongoingConcerns(),
                base.reminders(),
                base.encounterText());
    }

    private static String customLabel(CarlosProperties properties, String key) {
        String value = properties.getProperty(key, "");
        return value.length() > 1 ? value : null;
    }
}
