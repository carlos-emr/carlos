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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link LabValuesGraphViewModel} for {@code lab/CA/ON/labValuesGraph.jsp}.
 *
 * <p>Preserves the #6325 rule: medication queries, selected {@code drug} parameters, and the medication
 * picker are all omitted unless {@code medicationsAllowed} is {@code true}.</p>
 *
 * @since 2027-01-01
 */
@Service
public class LabValuesGraphViewModelAssembler {

    /**
     * Assembles the lab test graph view model.
     *
     * @param user LoggedInInfo signed-in provider
     * @param labType String lab source type
     * @param demographicNo String patient identifier
     * @param testName String test name
     * @param rawIdentifier String optional identifier code
     * @param requestedDrugs List of requested drug regional identifiers
     * @param medicationsAllowed boolean controller-verified {@code _rx} read access
     * @param contextPath String servlet context path
     * @return LabValuesGraphViewModel immutable page model
     */
    public LabValuesGraphViewModel assemble(
            LoggedInInfo user,
            String labType,
            String demographicNo,
            String testName,
            String rawIdentifier,
            List<String> requestedDrugs,
            boolean medicationsAllowed,
            String contextPath) {
        String identifier = rawIdentifier == null ? "NULL" : rawIdentifier;
        Demographic demographic = new DemographicData().getDemographic(user, demographicNo);
        String ctx = contextPath == null ? "" : contextPath;
        LocalAddress graphAddress = LocalAddress.of(ctx + "/encounter/GraphMeasurementsLabResults")
                .with("demographic_no", demographicNo)
                .with("labType", labType)
                .with("identifier", identifier)
                .with("testName", testName);

        Set<String> selectedDrugs = new HashSet<>();
        List<LabValuesGraphViewModel.MedicationOption> medications = new ArrayList<>();
        if (medicationsAllowed) {
            if (requestedDrugs != null) {
                for (String drug : requestedDrugs) {
                    graphAddress.with("drug", drug);
                    selectedDrugs.add(drug);
                }
            }
            RxPrescriptionData prescriptData = new RxPrescriptionData();
            RxPrescriptionData.Prescription[] arr = prescriptData
                    .getUniquePrescriptionsByPatient(Integer.parseInt(demographicNo));
            if (arr != null) {
                for (RxPrescriptionData.Prescription drug : arr) {
                    if (drug.isArchived()) {
                        continue;
                    }
                    String regId = Objects.toString(drug.getRegionalIdentifier(), "");
                    String outline = Objects.toString(drug.getFullOutLine(), "").replace(";", " ");
                    medications.add(new LabValuesGraphViewModel.MedicationOption(
                            regId, outline, !regId.isEmpty() && selectedDrugs.contains(regId)));
                }
            }
        }

        return new LabValuesGraphViewModel(
                demographic == null ? "" : Objects.toString(demographic.getLastName(), ""),
                demographic == null ? "" : Objects.toString(demographic.getFirstName(), ""),
                demographic == null ? "" : Objects.toString(demographic.getSex(), ""),
                demographic == null ? "" : Objects.toString(DemographicData.getDob(demographic, "-"), ""),
                demographic == null ? "" : Objects.toString(demographic.getAge(), ""),
                graphAddress.toString(),
                medicationsAllowed,
                Objects.toString(labType, ""),
                Objects.toString(demographicNo, ""),
                Objects.toString(testName, ""),
                identifier,
                medications);
    }
}
