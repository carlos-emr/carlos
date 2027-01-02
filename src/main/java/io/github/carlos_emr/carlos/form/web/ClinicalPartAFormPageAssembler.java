/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.form.web;

import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalFormType;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.form.FrmchfRecord;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Assembles immutable view models for Clinical Forms Part A:
 * {@code formadfv2}, {@code formalpha}, {@code formchf}, {@code formConsultant},
 * {@code formCounseling}, {@code formimmunallergy}, and {@code formInvoice}.
 *
 * @since 2027-01-01
 */
@Service
public class ClinicalPartAFormPageAssembler {

    private static final String UNKNOWN_PROVIDER_NO = "999998";
    private static final String NOT_VALIDATED_KEY = "encounter.formIntakeHx.notValidated";

    private final ClinicalFormService clinicalFormService;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;

    public ClinicalPartAFormPageAssembler(
            ClinicalFormService clinicalFormService,
            @Qualifier("demographicDao") DemographicDao demographicDao,
            ProviderDao providerDao) {
        this.clinicalFormService = clinicalFormService;
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
    }

    /**
     * Resolves a view model for one of the seven Clinical Forms Part A views.
     *
     * @param request FormPageRequest immutable request context
     * @return Optional&lt;FormPageResolution&gt; resolved view model, or empty for any other view
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case "formadfv2", "formalpha", "formimmunallergy" ->
                    Optional.of(FormPageResolution.ofModel(assembleClinical(request)));
            case "formchf" ->
                    Optional.of(FormPageResolution.ofModel(assembleChf(request)));
            case "formConsultant" ->
                    Optional.of(FormPageResolution.ofModel(assembleConsultant(request)));
            case "formCounseling" ->
                    Optional.of(FormPageResolution.ofModel(assembleCounseling(request)));
            case "formInvoice" ->
                    Optional.of(FormPageResolution.ofModel(assembleInvoice(request)));
            default -> Optional.empty();
        };
    }

    private ClinicalPartAFormPageViewModel assembleClinical(FormPageRequest request) {
        ClinicalFormType<?> type = ClinicalForms.forView(request.view()).orElseThrow();
        Properties props = clinicalFormService.load(
                request.user(), type, request.demographicNo(), request.formId());
        String providerNo = "formalpha".equals(request.view()) ? request.paramOrDefault("provNo", "") : "";
        return new ClinicalPartAFormPageViewModel(
                request.view() + ".jsp",
                request.demographicNo(),
                request.formId(),
                providerNo,
                request.viewOnly(),
                FormPageAssemblerSupport.propertiesToMap(props));
    }

    private ChfFormPageViewModel assembleChf(FormPageRequest request) {
        ClinicalFormType<?> type = ClinicalForms.forView("formchf").orElseThrow();
        Properties props = clinicalFormService.load(
                request.user(), type, request.demographicNo(), request.formId());
        String recordSex = props.getProperty("sex", "");
        String chartSex = props.getProperty(FrmchfRecord.CHART_SEX_PROPERTY, "");
        String normalizedChartSex = FrmchfRecord.normalizeSex(chartSex);
        boolean sexMismatch = request.formId() > 0 && FrmchfRecord.needsSexVerification(recordSex, chartSex);
        String providerNo = request.user() == null ? "" : StringUtils.defaultString(request.user().getLoggedInProviderNo());
        return new ChfFormPageViewModel(
                "formchf.jsp",
                request.demographicNo(),
                request.formId(),
                providerNo,
                request.viewOnly(),
                recordSex,
                chartSex,
                normalizedChartSex,
                sexMismatch,
                FormPageAssemblerSupport.propertiesToMap(props));
    }

    private ConsultantFormPageViewModel assembleConsultant(FormPageRequest request) {
        ClinicalFormType<?> type = ClinicalForms.forView("formConsultant").orElseThrow();
        String providerNo = request.user() == null ? "" : StringUtils.defaultString(request.user().getLoggedInProviderNo());
        Properties props = clinicalFormService.load(
                request.user(), type, request.demographicNo(), request.formId());
        String doctorName = clinicalFormService.findConsultantProviderName(providerNo);
        if (request.formId() <= 0) {
            props = clinicalFormService.populateConsultantInitialRefDoc(props, request.demographicNo());
            String refdocNo = props.getProperty("refdocno", "");
            if (!refdocNo.isEmpty()) {
                props = clinicalFormService.populateConsultantSpecialist(props, refdocNo);
            }
            props.setProperty("doc_name", doctorName);
        }
        // New forms populate t_address from the specialist directory while saved forms store t_address1.
        String recipientAddress = props.getProperty("t_address", props.getProperty("t_address1", ""));
        props.setProperty("t_address1", recipientAddress);
        props.setProperty("formId", String.valueOf(request.formId()));
        props.setProperty("provNo", providerNo);
        String contextPath = request.contextPath();
        String projectHome = contextPath.startsWith("/") ? contextPath.substring(1) : contextPath;
        return new ConsultantFormPageViewModel(
                "formConsultant.jsp",
                request.demographicNo(),
                request.formId(),
                providerNo,
                projectHome,
                request.viewOnly(),
                FormPageAssemblerSupport.propertiesToMap(props));
    }

    private CounselingFormPageViewModel assembleCounseling(FormPageRequest request) {
        ClinicalFormType<?> type = ClinicalForms.forView("formCounseling").orElseThrow();
        Properties props = clinicalFormService.load(
                request.user(), type, request.demographicNo(), request.formId());
        Demographic demo = demographicDao.getDemographic(String.valueOf(request.demographicNo()));
        String providerNo = props.getProperty("provider_no", "");
        String providerName;
        if (providerNo != null && !providerNo.isEmpty() && !UNKNOWN_PROVIDER_NO.equals(providerNo)) {
            providerName = StringUtils.defaultString(providerDao.getProviderName(providerNo));
        } else {
            providerName = LocaleUtils.getMessage(request.locale(), NOT_VALIDATED_KEY);
        }
        props.setProperty("doc_name", providerName);

        String patientName = "";
        String addressLine1 = "";
        String addressLine2 = "";
        String phone = "";
        String birthdate = "";
        String healthCard = "";
        if (demo != null) {
            patientName = StringUtils.defaultString(demo.getFormattedName());
            addressLine1 = StringUtils.defaultString(demo.getAddress()) + ", " + StringUtils.defaultString(demo.getCity());
            addressLine2 = StringUtils.defaultString(demo.getProvince()) + ", " + StringUtils.defaultString(demo.getPostal());
            phone = StringUtils.defaultString(demo.getPhone());
            birthdate = StringUtils.defaultString(demo.getFormattedDob());
            healthCard = StringUtils.defaultString(demo.getHin());
        }
        return new CounselingFormPageViewModel(
                "formCounseling.jsp",
                request.demographicNo(),
                request.formId(),
                request.viewOnly(),
                patientName,
                addressLine1,
                addressLine2,
                phone,
                birthdate,
                healthCard,
                FormPageAssemblerSupport.propertiesToMap(props));
    }

    private InvoiceFormPageViewModel assembleInvoice(FormPageRequest request) {
        if (request.user() == null || StringUtils.isBlank(request.user().getLoggedInProviderNo())) {
            throw new SecurityException("missing required sec object (_form)");
        }
        String rawProviderNo = request.user().getLoggedInProviderNo().trim();
        String provNoText = rawProviderNo;
        if (rawProviderNo.matches("\\d+")) {
            try {
                provNoText = String.valueOf(Integer.parseInt(rawProviderNo));
            } catch (NumberFormatException ignored) {
                provNoText = rawProviderNo;
            }
        }
        String requestProvNo = request.paramOrDefault("provNo", "");

        FrmRecord record = new FrmRecordFactory().factory("Invoice");
        if (record == null) {
            throw new IllegalStateException("Invoice form record factory returned null");
        }
        Properties props;
        try {
            props = record.getFormRecord(request.user(), request.demographicNo(), request.formId());
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to load invoice form record", ex);
        }
        // Preserve the legacy per-provider ownership guard verbatim: saved invoices belong only to their creator.
        if (props != null && !props.getProperty("provider_no", provNoText).equals(provNoText)) {
            return new InvoiceFormPageViewModel(
                    "formInvoice.jsp",
                    request.demographicNo(),
                    request.formId(),
                    requestProvNo,
                    "",
                    true,
                    Map.of());
        }
        String providerName = StringUtils.defaultString(providerDao.getProviderName(rawProviderNo));
        if (props == null) {
            props = new Properties();
        }
        if (!props.containsKey("signature")) {
            props.setProperty("signature", providerName);
        }
        return new InvoiceFormPageViewModel(
                "formInvoice.jsp",
                request.demographicNo(),
                request.formId(),
                requestProvNo,
                providerName,
                false,
                FormPageAssemblerSupport.propertiesToMap(props));
    }
}
