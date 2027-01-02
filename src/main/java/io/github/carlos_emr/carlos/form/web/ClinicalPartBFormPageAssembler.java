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
 */
package io.github.carlos_emr.carlos.form.web;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalFormType;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FrmCounsellorAssessmentRecord;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link ClinicalPartBFormPageViewModel} instances for the seven Part B clinical form
 * views: {@code formcounsellorassessment}, {@code formmmse}, {@code formpalliativecare},
 * {@code formperimenopausal}, {@code formPositionHazard}, {@code formreceptionassessment}, and
 * {@code formSelfAssessment}.
 *
 * <p>Six of the seven views are registered in {@link ClinicalForms} and loaded through
 * {@link ClinicalFormService}. {@code formcounsellorassessment} is not in {@link ClinicalForms}
 * and retains its legacy {@link FrmCounsellorAssessmentRecord} reader.</p>
 *
 * @since 2027-01-02
 */
@Service
public class ClinicalPartBFormPageAssembler {

    private static final String DEFAULT_RESOURCE_URL = "http://resource.oscarmcmaster.org/oscarResource/";
    private static final String PALLIATIVE_RESOURCE_SUFFIX = "PalliativeCare/";
    private static final String RESOURCE_PROPERTY_NAME = "resource";
    private static final String SYSTEM_PLACEHOLDER_PROVIDER = "999998";
    private static final String NOT_VALIDATED_KEY = "encounter.formCounseling.notValidated";

    private final ClinicalFormService clinicalForms;
    private final PropertyDao propertyDao;
    private final ProviderDao providerDao;

    /**
     * Creates the assembler with its clinical form service and lookup DAOs.
     *
     * @param clinicalForms ClinicalFormService loader for registered clinical forms
     * @param propertyDao   PropertyDao lookup for the Palliative Care {@code resource} URL property
     * @param providerDao   ProviderDao lookup for the Self Assessment {@code doc_name} label
     */
    public ClinicalPartBFormPageAssembler(
            ClinicalFormService clinicalForms,
            PropertyDao propertyDao,
            ProviderDao providerDao) {
        this.clinicalForms = clinicalForms;
        this.propertyDao = propertyDao;
        this.providerDao = providerDao;
    }

    /**
     * Resolves the view model for one of the seven owned Part B clinical form views.
     *
     * @param request FormPageRequest immutable request context
     * @return Optional&lt;FormPageResolution&gt; populated resolution, or empty for any other view
     * @throws SecurityException        if {@link ClinicalFormService} denies access to the patient or version
     * @throws IllegalArgumentException if {@link ClinicalFormService} rejects an invalid patient identifier
     * @throws IllegalStateException    if loading the legacy Counsellor Assessment record fails
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        String view = request.view();
        return switch (view) {
            case "formcounsellorassessment" -> Optional.of(counsellorAssessment(request, view));
            case "formmmse", "formperimenopausal", "formreceptionassessment" ->
                    Optional.of(standardClinicalForm(request, view));
            case "formpalliativecare" -> Optional.of(palliativeCare(request, view));
            case "formPositionHazard" -> Optional.of(positionHazard(request, view));
            case "formSelfAssessment" -> Optional.of(selfAssessment(request, view));
            default -> Optional.empty();
        };
    }

    private FormPageResolution counsellorAssessment(FormPageRequest request, String view) {
        Properties props = loadCounsellorAssessment(request.user(), request.demographicNo(), request.formId());
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(props);
        String provNo = StringUtils.defaultString(request.param("provNo"));
        return FormPageResolution.ofModel(new ClinicalPartBFormPageViewModel(
                view + ".jsp", request.formId(), request.viewOnly(), provNo, "", values));
    }

    private FormPageResolution standardClinicalForm(FormPageRequest request, String view) {
        Map<String, String> values = loadClinicalValues(request, view);
        String provNo = StringUtils.defaultString(request.param("provNo"));
        return FormPageResolution.ofModel(new ClinicalPartBFormPageViewModel(
                view + ".jsp", request.formId(), request.viewOnly(), provNo, "", values));
    }

    private FormPageResolution palliativeCare(FormPageRequest request, String view) {
        Map<String, String> values = loadClinicalValues(request, view);
        String provNo = StringUtils.defaultString(request.param("provNo"));
        String resourceUrl = loadPalliativeCareResourceUrl();
        return FormPageResolution.ofModel(new ClinicalPartBFormPageViewModel(
                view + ".jsp", request.formId(), request.viewOnly(), provNo, resourceUrl, values));
    }

    private FormPageResolution positionHazard(FormPageRequest request, String view) {
        Map<String, String> values = loadClinicalValues(request, view);
        boolean readOnly = request.viewOnly() || request.parameters().containsKey("readOnly");
        return FormPageResolution.ofModel(new ClinicalPartBFormPageViewModel(
                view + ".jsp", request.formId(), readOnly, "", "", values));
    }

    private FormPageResolution selfAssessment(FormPageRequest request, String view) {
        Map<String, String> loaded = loadClinicalValues(request, view);
        Map<String, String> values = new LinkedHashMap<>(loaded);
        String providerNo = values.getOrDefault("provider_no", "");
        values.put("doc_name", resolveSelfAssessmentProviderName(providerNo, request.locale()));
        return FormPageResolution.ofModel(new ClinicalPartBFormPageViewModel(
                view + ".jsp", request.formId(), request.viewOnly(), "", "", values));
    }

    private Map<String, String> loadClinicalValues(FormPageRequest request, String view) {
        ClinicalFormType<?> type = ClinicalForms.forView(view).orElseThrow();
        Properties props = clinicalForms.load(request.user(), type, request.demographicNo(), request.formId());
        return FormPageAssemblerSupport.propertiesToMap(props);
    }

    private String loadPalliativeCareResourceUrl() {
        String base = "";
        for (Property property : propertyDao.findByName(RESOURCE_PROPERTY_NAME)) {
            if (property != null) {
                base = StringUtils.trimToEmpty(property.getValue());
            }
        }
        if (base.isEmpty()) {
            base = DEFAULT_RESOURCE_URL;
        }
        return base + PALLIATIVE_RESOURCE_SUFFIX;
    }

    private String resolveSelfAssessmentProviderName(String providerNo, Locale locale) {
        if (StringUtils.isNotEmpty(providerNo) && !SYSTEM_PLACEHOLDER_PROVIDER.equals(providerNo)) {
            return StringUtils.defaultString(providerDao.getProviderName(providerNo));
        }
        return StringUtils.defaultString(LocaleUtils.getMessage(locale, NOT_VALIDATED_KEY));
    }

    /**
     * Reads a legacy Counsellor Assessment record. Kept package-private as a unit-test seam
     * because {@code CounsellorAssessment} is not yet registered in {@link ClinicalForms}.
     *
     * @param user          LoggedInInfo authenticated user
     * @param demographicNo int patient demographic identifier
     * @param formId        int saved revision identifier, or {@code 0} for a new form
     * @return Properties form values
     * @throws IllegalStateException when the legacy record reader fails
     */
    Properties loadCounsellorAssessment(LoggedInInfo user, int demographicNo, int formId) {
        try {
            return new FrmCounsellorAssessmentRecord().getFormRecord(user, demographicNo, formId);
        } catch (SQLException failure) {
            throw new IllegalStateException("Unable to load counsellor assessment form record", failure);
        }
    }
}
