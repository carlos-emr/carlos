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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * Assembles {@link PreviousPrintsViewModel} for {@code /rx/ViewShowPreviousPrints} and
 * {@code /carlosrx/ViewShowPreviousPrints}.
 *
 * @since 2027-01-01
 */
@Service
public class PreviousPrintsViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;
    private final ProviderDao providerDao;

    /**
     * Creates a new assembler.
     *
     * @param securityInfoManager SecurityInfoManager for patient-scoped {@code _rx} checks
     * @param providerDao ProviderDao for resolving printing provider display names
     */
    public PreviousPrintsViewModelAssembler(SecurityInfoManager securityInfoManager, ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerDao = providerDao;
    }

    /**
     * Builds the print-history view model for the requested {@code scriptNo} in the authorized patient chart.
     *
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest carrying {@code scriptNo} and demographic parameters
     * @param carlosRx boolean true for the CARLOS Rx workspace
     * @return DrugProfileOutcome&lt;PreviousPrintsViewModel&gt; ready model, redirect, or 404 when missing
     */
    public DrugProfileOutcome<PreviousPrintsViewModel> assemble(LoggedInInfo user, HttpServletRequest request,
            boolean carlosRx) {
        String errorTarget = carlosRx ? "/carlosrx/error.html" : "/rx/error.html";
        RxSessionBean bean = RxSessionBeanResolver.resolve(request);
        if (bean == null || !bean.isValid() || user == null
                || !RxRequestedPatientAccess.mayAccessPatient(
                        securityInfoManager, user, bean.getDemographicNo(), "_rx", SecurityInfoManager.READ)) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }
        RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo());
        if (patient == null || (carlosRx && patient.getDemographicNo() != bean.getDemographicNo())) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }

        String scriptNo = request.getParameter("scriptNo");
        RxPrescriptionData.Prescription prescription = null;
        for (RxPrescriptionData.Prescription candidate : patient.getPrescribedDrugScripts()) {
            if (scriptNo != null && scriptNo.equals(candidate.getScript_no())) {
                prescription = candidate;
                if (carlosRx) {
                    break;
                }
            }
        }
        if (prescription == null) {
            return new DrugProfileOutcome.Error<>(404);
        }

        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        Date printDate = prescription.getPrintDate();
        String originalPrintDate = carlosRx
                ? (printDate == null ? "" : dateFormat.format(printDate))
                : DateUtils.formatDate(printDate, LocaleUtils.resolveBundleLocale(request));
        String originalProviderNo = prescription.getProviderNo();
        String originalProviderName = resolveProviderName(originalProviderNo, originalProviderNo);

        List<PreviousPrintsViewModel.PrintEntry> reprints = new ArrayList<>();
        String datesReprinted = Objects.toString(prescription.getDatesReprinted(), "");
        if (carlosRx) {
            for (String entry : datesReprinted.split(",")) {
                if (entry.isBlank()) {
                    continue;
                }
                String[] fields = entry.split(";", 2);
                String providerNo = fields.length > 1 ? fields[1].trim() : "";
                String providerName = providerNo.isBlank() ? "" : resolveProviderName(providerNo, providerNo);
                reprints.add(new PreviousPrintsViewModel.PrintEntry(fields[0], providerName));
            }
        } else {
            for (String entry : datesReprinted.split(",")) {
                String dateText = entry;
                String providerName = "";
                if (entry.indexOf(';') != -1) {
                    String[] fields = entry.split(";");
                    dateText = fields[0];
                    if (fields.length > 1) {
                        providerName = resolveProviderName(fields[1], "");
                    }
                }
                reprints.add(new PreviousPrintsViewModel.PrintEntry(dateText, providerName));
            }
        }

        Date dob = patient.getDOB();
        PreviousPrintsViewModel model = new PreviousPrintsViewModel(
                String.valueOf(bean.getDemographicNo()),
                Objects.toString(ChartProgramContext.token(request), ""),
                dateFormat.format(new Date()),
                patient.getFirstName(),
                patient.getSurname(),
                dob != null,
                dob == null ? "" : dateFormat.format(dob),
                originalPrintDate,
                originalProviderName,
                reprints);
        return new DrugProfileOutcome.Ready<>(model);
    }

    private String resolveProviderName(String providerNo, String fallback) {
        if (providerNo == null || providerNo.isBlank()) {
            return fallback;
        }
        Provider provider = providerDao.getProvider(providerNo);
        return provider == null ? fallback : provider.getFormattedName();
    }
}
