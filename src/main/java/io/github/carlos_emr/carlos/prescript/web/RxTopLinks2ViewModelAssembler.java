/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Assembles {@link RxTopLinks2ViewModel} for {@code /rx/TopLinks2Fragment} and
 * {@code /carlosrx/TopLinks2Fragment}.
 *
 * @since 2027-01-01
 */
@Service
public class RxTopLinks2ViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper PHARMACY_JSON = new ObjectMapper();

    private final SecurityInfoManager securityInfoManager;
    private final RxPharmacyService pharmacyService;

    /**
     * Creates a new assembler.
     *
     * @param securityInfoManager SecurityInfoManager used for patient-scoped {@code _rx} checks
     * @param pharmacyService RxPharmacyService used to load preferred pharmacies
     */
    public RxTopLinks2ViewModelAssembler(SecurityInfoManager securityInfoManager, RxPharmacyService pharmacyService) {
        this.securityInfoManager = securityInfoManager;
        this.pharmacyService = pharmacyService;
    }

    /**
     * Builds the view model for the prescribing workspace top header bar.
     *
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest carrying demographic parameters
     * @param carlosRx boolean true for the CARLOS Rx workspace
     * @return DrugProfileOutcome&lt;RxTopLinks2ViewModel&gt; ready view model or redirect outcome
     */
    public DrugProfileOutcome<RxTopLinks2ViewModel> assemble(LoggedInInfo user, HttpServletRequest request,
            boolean carlosRx) {
        String errorTarget = carlosRx ? "/carlosrx/error.html" : "/rx/error.html";
        RxSessionBean bean = RxSessionBeanResolver.resolve(request);
        if (bean == null || !bean.isValid() || user == null
                || !securityInfoManager.hasPrivilege(user, "_rx", SecurityInfoManager.READ, bean.getDemographicNo())
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, bean.getDemographicNo())) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }
        RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo());
        if (patient == null) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }

        String demoNo = String.valueOf(patient.getDemographicNo());
        boolean canWriteRx = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_rx", null, SecurityInfoManager.WRITE, demoNo);
        String dobPattern = carlosRx ? "yyyy-MM-dd" : "MMM d, yyyy";
        String formattedDob = RxUtil.DateToString(patient.getDOB(), dobPattern);

        List<PharmacyInfo> pharmacyList = pharmacyService.getPatientPharmacies(bean.getDemographicNo());
        List<RxTopLinks2ViewModel.PharmacyOption> options = new ArrayList<>();
        if (pharmacyList != null) {
            for (PharmacyInfo info : pharmacyList) {
                try {
                    String json = PHARMACY_JSON.writeValueAsString(info);
                    options.add(new RxTopLinks2ViewModel.PharmacyOption(
                            info.getName(), info.getAddress(), info.getCity(), info.getFax(), json));
                } catch (JsonProcessingException e) {
                    logger.warn("Unable to serialize pharmacy metadata: {}", LogSafe.exceptionTrace(e));
                }
            }
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String workspacePrefix = carlosRx ? "/carlosrx" : "/rx";
        RxTopLinks2ViewModel.StatusSettings statusSettings = new RxTopLinks2ViewModel.StatusSettings(
                request.getContextPath() + workspacePrefix + "/drugrefVersion",
                LocaleUtils.getMessage(locale, "oscarRx.drugrefUnavailable"),
                LocaleUtils.getMessage(locale, "oscarRx.drugrefUnavailableContact"),
                LocaleUtils.getMessage(locale, "oscarRx.drugrefUpdating"),
                !carlosRx);

        RxTopLinks2ViewModel model = new RxTopLinks2ViewModel(
                patient.getFirstName(),
                patient.getSurname(),
                patient.getSex(),
                patient.getAge(),
                formattedDob,
                demoNo,
                user.getLoggedInProviderNo(),
                canWriteRx,
                options,
                statusSettings);
        return new DrugProfileOutcome.Ready<>(model);
    }
}
