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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Resolves dispatcher views and builds {@link BcNewbornPageViewModel} instances for the BC Newborn 2003 and 2008
 * form pages.
 *
 * @since 2027-01-02
 */
@Service
public class BcNewbornFormPageAssembler {

    private static final String FORM_CLASS_2003 = "BCNewBorn";
    private static final String FORM_CLASS_2008 = "BCNewBorn2008";
    private static final String PREFIX_2003 = "formbcnewborn";
    private static final String PREFIX_2008 = "formBCNewBorn2008";
    private static final String DEFAULT_RESOURCE = "http://resource.oscarmcmaster.org/oscarResource/";
    private static final Pattern LAST_VISITED_PATTERN = Pattern.compile("pg[1-3]");

    private final PropertyDao propertyDao;

    /**
     * Creates the BC Newborn form page assembler.
     *
     * @param propertyDao PropertyDao DAO used to read the configured {@code resource} property
     */
    public BcNewbornFormPageAssembler(PropertyDao propertyDao) {
        this.propertyDao = propertyDao;
    }

    /**
     * Resolves a BC Newborn dispatcher or page request into its target view and immutable view model.
     *
     * @param request FormPageRequest request context for the form page
     * @return Optional&lt;FormPageResolution&gt; populated for the 8 BC Newborn views, or empty for other views
     * @throws IllegalStateException when loading the form record fails or the form class is unsupported
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case PREFIX_2003 -> Optional.of(resolveDispatcher(request, FORM_CLASS_2003, PREFIX_2003));
            case PREFIX_2008 -> Optional.of(resolveDispatcher(request, FORM_CLASS_2008, PREFIX_2008));
            case "formbcnewbornpg1" -> Optional.of(resolvePage(request, FORM_CLASS_2003, "formbcnewbornpg1"));
            case "formbcnewbornpg2" -> Optional.of(resolvePage(request, FORM_CLASS_2003, "formbcnewbornpg2"));
            case "formbcnewbornpg3" -> Optional.of(resolvePage(request, FORM_CLASS_2003, "formbcnewbornpg3"));
            case "formBCNewBorn2008pg1" -> Optional.of(resolvePage(request, FORM_CLASS_2008, "formBCNewBorn2008pg1"));
            case "formBCNewBorn2008pg2" -> Optional.of(resolvePage(request, FORM_CLASS_2008, "formBCNewBorn2008pg2"));
            case "formBCNewBorn2008pg3" -> Optional.of(resolvePage(request, FORM_CLASS_2008, "formBCNewBorn2008pg3"));
            default -> Optional.empty();
        };
    }

    private FormPageResolution resolveDispatcher(FormPageRequest request, String formClass, String viewPrefix) {
        Properties props = loadRecord(request.user(), formClass, request.demographicNo(), request.formId());
        String lastVisited = "pg1";
        if (request.formId() != 0) {
            String candidate = props == null ? "" : props.getProperty("c_lastVisited", "");
            if (candidate != null && LAST_VISITED_PATTERN.matcher(candidate).matches()) {
                lastVisited = candidate;
            }
        }
        String targetView = viewPrefix + lastVisited;
        BcNewbornPageViewModel model = buildViewModel(request, formClass, targetView, props);
        return FormPageResolution.ofView("form/" + targetView, model);
    }

    private FormPageResolution resolvePage(FormPageRequest request, String formClass, String targetView) {
        Properties props = loadRecord(request.user(), formClass, request.demographicNo(), request.formId());
        BcNewbornPageViewModel model = buildViewModel(request, formClass, targetView, props);
        return FormPageResolution.ofModel(model);
    }

    private Properties loadRecord(LoggedInInfo user, String formClass, int demographicNo, int formId) {
        try {
            return loadFormRecord(user, formClass, demographicNo, formId);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load " + formClass + " record", e);
        }
    }

    /**
     * Loads form record properties through {@link FrmRecordFactory}. Package-private seam for unit tests.
     *
     * @param user          LoggedInInfo signed-in user context
     * @param formClass     String whitelisted form class name
     * @param demographicNo int patient demographic ID
     * @param formId        int saved revision ID, or {@code 0} for a new record
     * @return Properties loaded form record values
     * @throws SQLException if the legacy record reader fails
     */
    Properties loadFormRecord(LoggedInInfo user, String formClass, int demographicNo, int formId)
            throws SQLException {
        FrmRecord record = new FrmRecordFactory().factory(formClass);
        if (record == null) {
            throw new IllegalStateException("Unsupported form class: " + formClass);
        }
        return record.getFormRecord(user, demographicNo, formId);
    }

    /**
     * Reads the {@code BCAR_hospital} default setting from {@link CarlosProperties}. Package-private seam for unit tests.
     *
     * @return String configured hospital name, or {@code null} when unset
     */
    String readBcarHospital() {
        return CarlosProperties.getInstance().getProperty("BCAR_hospital");
    }

    private BcNewbornPageViewModel buildViewModel(
            FormPageRequest request, String formClass, String targetView, Properties props) {
        Map<String, String> values = normalizeValues(targetView, FormPageAssemblerSupport.propertiesToMap(props));
        String contextPath = request.contextPath();
        String projectHome = contextPath.startsWith("/") ? contextPath.substring(1) : contextPath;
        String providerNo = request.user() == null ? "" : StringUtils.trimToEmpty(request.user().getLoggedInProviderNo());
        String historyet = StringUtils.defaultString(request.param("historyet"));
        String resource = loadResource();
        boolean syncRequired = isSyncRequired(values);
        String bcarHospital = readBcarHospital();

        BcNewbornPageViewModel.SyncData syncData = new BcNewbornPageViewModel.SyncData(
                values.getOrDefault("c_surname_cur", ""),
                values.getOrDefault("c_givenName_cur", ""),
                values.getOrDefault("c_address_cur", ""),
                values.getOrDefault("c_city_cur", ""),
                values.getOrDefault("c_province_cur", ""),
                values.getOrDefault("c_postal_cur", ""),
                values.getOrDefault("c_phone_cur", ""));
        BcNewbornPageViewModel.ClientSettings settings =
                new BcNewbornPageViewModel.ClientSettings(targetView, syncData);

        return new BcNewbornPageViewModel(
                formClass,
                targetView + ".jsp",
                targetView,
                request.demographicNo(),
                request.formId(),
                providerNo,
                request.viewOnly(),
                syncRequired,
                historyet,
                resource,
                projectHome,
                bcarHospital,
                values,
                settings);
    }

    private static Map<String, String> normalizeValues(String targetView, Map<String, String> rawValues) {
        if (!"formBCNewBorn2008pg1".equals(targetView)) {
            return rawValues;
        }
        boolean needsDateFallback = !rawValues.containsKey("Section8DATE") && rawValues.containsKey("Section8Date");
        boolean needsSigFallback = !rawValues.containsKey("Section8SIGNATURE") && rawValues.containsKey("Section8Signature");
        if (!needsDateFallback && !needsSigFallback) {
            return rawValues;
        }
        Map<String, String> normalized = new LinkedHashMap<>(rawValues);
        if (needsDateFallback) {
            normalized.put("Section8DATE", normalized.get("Section8Date"));
        }
        if (needsSigFallback) {
            normalized.put("Section8SIGNATURE", normalized.get("Section8Signature"));
        }
        return Collections.unmodifiableMap(normalized);
    }

    private String loadResource() {
        String ret = "";
        if (propertyDao != null) {
            for (Property property : propertyDao.findByName("resource")) {
                if (property != null) {
                    ret = StringUtils.trimToEmpty(property.getValue());
                }
            }
        }
        return ret.isEmpty() ? DEFAULT_RESOURCE : ret;
    }

    private static boolean isSyncRequired(Map<String, String> values) {
        String surnameCur = values.getOrDefault("c_surname_cur", "");
        if (surnameCur.isEmpty()) {
            return false;
        }
        return !(surnameCur.equals(values.getOrDefault("c_surname", ""))
                && values.getOrDefault("c_givenName_cur", "").equals(values.getOrDefault("c_givenName", ""))
                && values.getOrDefault("c_address_cur", "").equals(values.getOrDefault("c_address", ""))
                && values.getOrDefault("c_city_cur", "").equals(values.getOrDefault("c_city", ""))
                && values.getOrDefault("c_province_cur", "").equals(values.getOrDefault("c_province", ""))
                && values.getOrDefault("c_postal_cur", "").equals(values.getOrDefault("c_postal", ""))
                && values.getOrDefault("c_phone_cur", "").trim().equals(values.getOrDefault("c_phone", "").trim()));
    }
}
