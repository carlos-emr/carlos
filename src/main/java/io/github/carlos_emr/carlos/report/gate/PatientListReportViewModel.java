/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

/**
 * Immutable view model for {@code oscarReport/patientlist.jsp}.
 *
 * @param doctors List&lt;DoctorOption&gt; selectable doctor entries for the appointment export form
 * @since 2027-01-01
 */
public record PatientListReportViewModel(List<DoctorOption> doctors) {

    public PatientListReportViewModel {
        doctors = doctors == null ? List.of() : List.copyOf(doctors);
    }

    /**
     * One doctor option in the patient-list report selector.
     *
     * @param providerNo String provider identifier
     * @param name       String provider display name
     */
    public record DoctorOption(String providerNo, String name) {
        public DoctorOption {
            providerNo = providerNo == null ? "" : providerNo;
            name = name == null ? "" : name;
        }
    }
}
