/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Assembles {@link RxSelectPharmacyViewModel} and {@link RxPharmacyModalViewModel} for the three
 * pharmacy pages under both {@code /rx} and {@code /carlosrx}.
 *
 * @since 2027-01-01
 */
public final class RxPharmacyViewModelAssembler {

    private RxPharmacyViewModelAssembler() {
    }

    /**
     * Builds the view model for {@code SelectPharmacy2.jsp}.
     *
     * @param securityInfoManager SecurityInfoManager used to check {@code _rx.editPharmacy} write privilege
     * @param user LoggedInInfo authenticated caller
     * @param request HttpServletRequest current request
     * @param pharmacies List&lt;PharmacyInfo&gt; clinic pharmacies
     * @param basePath String route prefix ({@code "/rx"} or {@code "/carlosrx"})
     * @return RxSelectPharmacyViewModel immutable display state
     */
    public static RxSelectPharmacyViewModel selectView(SecurityInfoManager securityInfoManager, LoggedInInfo user,
            HttpServletRequest request, List<PharmacyInfo> pharmacies, String basePath) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        boolean sessionValid = bean != null && bean.isValid();
        boolean carlosRx = "/carlosrx".equals(basePath);
        int demographicNo = sessionValid ? bean.getDemographicNo() : 0;
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        String surname = "";
        String firstName = "";
        if (sessionValid) {
            RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request);
            if (patient != null) {
                surname = Objects.toString(patient.getSurname(), "");
                firstName = Objects.toString(patient.getFirstName(), "");
            }
        }
        boolean canEditPharmacy = user != null
                && securityInfoManager.hasPrivilege(user, "_rx.editPharmacy", SecurityInfoManager.WRITE, null);

        List<RxSelectPharmacyViewModel.PharmacyRow> rows = new ArrayList<>();
        if (pharmacies != null) {
            for (PharmacyInfo pharmacy : pharmacies) {
                if (pharmacy == null || pharmacy.getName() == null || pharmacy.getName().isEmpty()) {
                    continue;
                }
                rows.add(new RxSelectPharmacyViewModel.PharmacyRow(
                        pharmacy.getId(),
                        pharmacy.getName(),
                        Objects.toString(pharmacy.getAddress(), ""),
                        Objects.toString(pharmacy.getCity(), ""),
                        Objects.toString(pharmacy.getPostalCode(), ""),
                        Objects.toString(pharmacy.getPhone1(), ""),
                        Objects.toString(pharmacy.getFax(), "")));
            }
        }

        String contextPath = request.getContextPath();
        String returnUrl = contextPath + LocalAddress.of(carlosRx ? "/carlosrx/prescribe" : "/rx/choosePatient")
                .withOptional("demographicNo", demographicNo > 0 ? demographicNo : null);
        RxSelectPharmacyViewModel.Settings settings = new RxSelectPharmacyViewModel.Settings(
                basePath,
                contextPath + basePath + "/patientPharmacies",
                contextPath + basePath + "/unlinkPharmacy",
                contextPath + basePath + "/setPreferredPharmacy",
                contextPath + basePath + "/countPharmacyPatients",
                contextPath + basePath + "/deletePharmacy",
                contextPath + basePath + "/ViewManagePharmacy2?type=Add",
                contextPath + basePath + "/ViewManagePharmacy2?type=Edit&ID=",
                contextPath + basePath + "/ViewViewPharmacy?type=View&ID=",
                returnUrl,
                !carlosRx,
                contextPath + basePath + "/",
                LocaleUtils.getMessage(request, "RxPharmacy.js.updateIncomplete"),
                LocaleUtils.getMessage(request, "SearchDrug.js.requestRefused"));

        return new RxSelectPharmacyViewModel(
                sessionValid,
                demographicNo,
                chartContext,
                surname,
                firstName,
                canEditPharmacy,
                rows,
                settings);
    }

    /**
     * Builds the view model for {@code ManagePharmacy2.jsp} and {@code ViewPharmacy.jsp}.
     *
     * @param request HttpServletRequest current request
     * @param basePath String route prefix ({@code "/rx"} or {@code "/carlosrx"})
     * @param viewMode boolean {@code true} for {@code ViewPharmacy.jsp}, {@code false} for {@code ManagePharmacy2.jsp}
     * @return RxPharmacyModalViewModel immutable display state
     */
    public static RxPharmacyModalViewModel modalView(HttpServletRequest request, String basePath, boolean viewMode) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        boolean sessionValid = bean != null && bean.isValid();
        int demographicNo = sessionValid ? bean.getDemographicNo() : 0;
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        String type = request.getParameter("type");
        String requestedId = request.getParameter("ID");
        boolean hasId = requestedId != null;
        boolean editing = !"Add".equals(type);
        boolean shouldLoadDetails = hasId && (viewMode ? "View".equals(type) : "Edit".equalsIgnoreCase(type));
        boolean submitDisabled = !"Add".equals(type);

        String contextPath = request.getContextPath();
        RxPharmacyModalViewModel.Settings settings = new RxPharmacyModalViewModel.Settings(
                basePath,
                contextPath + basePath + "/pharmacyDetails",
                contextPath + basePath + "/savePharmacy",
                contextPath + basePath + "/addPharmacy",
                editing,
                shouldLoadDetails,
                hasId ? requestedId : "",
                LocaleUtils.getMessage(request, "RxPharmacy.js.updateIncomplete"),
                LocaleUtils.getMessage(request, "SearchDrug.js.requestRefused"),
                LocaleUtils.getMessage(request, "phone.required.fax"));

        return new RxPharmacyModalViewModel(
                sessionValid,
                demographicNo,
                chartContext,
                hasId,
                submitDisabled,
                settings);
    }
}
