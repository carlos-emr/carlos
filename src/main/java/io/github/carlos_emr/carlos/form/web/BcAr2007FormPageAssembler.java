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
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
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
import io.github.carlos_emr.carlos.form.graphic.FrmGraphicAR;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * Assembles view models for the BC Antenatal Record 2007 dispatcher and pages ({@code formbcar2007},
 * {@code formbcar2007pg1}, {@code formbcar2007pg2}, and {@code formbcar2007pg3}).
 *
 * @since 2027-01-01
 */
@Service
public class BcAr2007FormPageAssembler {

    static final String FORM_CLASS = "BCAR2007";
    private static final String DEFAULT_RESOURCE = "http://resource.oscarmcmaster.org/oscarResource/";
    private static final String PG1_RESOURCE_SUFFIX = "ob/riskinfo/";
    private static final Pattern VALID_PAGE_SUFFIX = Pattern.compile("pg[1-3]");
    private static final List<String> BLOOD_GROUP_OPTIONS = List.of("", "O", "A", "B", "AB");
    private static final List<String> SCREEN_OPTIONS = List.of("", "TMS", "IPS", "SIPS", "declined");
    private static final List<String> SYNC_FIELDS = List.of(
            "c_surname_cur",
            "c_givenName_cur",
            "c_address_cur",
            "c_city_cur",
            "c_province_cur",
            "c_postal_cur",
            "c_phn_cur",
            "c_phone_cur",
            "c_phoneAlt1_cur",
            "c_phoneAlt2_cur");

    private final PropertyDao propertyDao;

    public BcAr2007FormPageAssembler(PropertyDao propertyDao) {
        this.propertyDao = propertyDao;
    }

    /**
     * Resolves a BC-AR 2007 view request to its target page and immutable {@link BcAr2007PageViewModel}.
     *
     * @param request FormPageRequest request context
     * @return Optional&lt;FormPageResolution&gt; resolved view model, or empty for unrelated form views
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case "formbcar2007" -> Optional.of(resolveDispatch(request));
            case "formbcar2007pg1" -> Optional.of(FormPageResolution.ofModel(buildPageModel(request, "pg1", loadFormProperties(request))));
            case "formbcar2007pg2" -> Optional.of(FormPageResolution.ofModel(buildPageModel(request, "pg2", loadFormProperties(request))));
            case "formbcar2007pg3" -> Optional.of(FormPageResolution.ofModel(buildPageModel(request, "pg3", loadFormProperties(request))));
            default -> Optional.empty();
        };
    }

    /**
     * Creates the {@link FrmRecord} instance backing {@code BCAR2007}. Overridable in unit tests.
     *
     * @return FrmRecord BC-AR 2007 record handler
     */
    protected FrmRecord createRecord() {
        return new FrmRecordFactory().factory(FORM_CLASS);
    }

    private FormPageResolution resolveDispatch(FormPageRequest request) {
        if (request.formId() == 0) {
            BcAr2007PageViewModel model = buildPageModel(request, "pg1", loadFormProperties(request));
            return FormPageResolution.ofView("form/formbcar2007pg1", model);
        }
        Properties props = loadFormProperties(request);
        String lastVisited = props.getProperty("c_lastVisited", "");
        if (!VALID_PAGE_SUFFIX.matcher(lastVisited).matches()) {
            lastVisited = "pg1";
        }
        BcAr2007PageViewModel model = buildPageModel(request, lastVisited, props);
        return FormPageResolution.ofView("form/formbcar2007" + lastVisited, model);
    }

    private Properties loadFormProperties(FormPageRequest request) {
        FrmRecord record = createRecord();
        if (record == null) {
            throw new IllegalStateException("BCAR2007 form record handler is unavailable");
        }
        try {
            Properties props = record.getFormRecord(request.user(), request.demographicNo(), request.formId());
            return props == null ? new Properties() : props;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load BCAR2007 form record", e);
        }
    }

    private BcAr2007PageViewModel buildPageModel(FormPageRequest request, String pageKey, Properties props) {
        Properties working = new Properties();
        working.putAll(props);
        if ("pg1".equals(pageKey)) {
            working.setProperty("c_lastVisited", "pg1");
        } else {
            if (working.getProperty("ar2_age", "").isEmpty()) {
                working.setProperty("ar2_age", working.getProperty("pg1_ageAtEDD", ""));
            }
        }

        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(working);
        boolean syncRequired = isSyncRequired(values);
        String resource = loadResource();
        if ("pg1".equals(pageKey)) {
            resource = resource + PG1_RESOURCE_SUFFIX;
        }
        String contextPath = request.contextPath();
        String projectHome = contextPath.startsWith("/") ? contextPath.substring(1) : contextPath;
        String provNo = request.user() != null ? StringUtils.defaultString(request.user().getLoggedInProviderNo()) : "";
        String paramProvNo = StringUtils.defaultString(request.param("provNo"));
        String historyet = StringUtils.defaultString(request.param("historyet"));
        String stylesheetName = request.viewOnly() ? "bcArStyleView.css" : "bcAr2007Style.css";
        String defaultHospital = StringUtils.defaultString(CarlosProperties.getInstance().getProperty("BCAR_hospital"));
        boolean hasPg3Date1 = StringUtils.isNotEmpty(values.get("pg3_date1"));
        String gestationStartDate = "pg1".equals(pageKey) ? "" : computeGestationStartDate(values.get("c_EDD"));
        Map<String, String> syncValues = extractSyncValues(values);
        Map<String, String> epdsScores = "pg2".equals(pageKey) ? extractEpdsScores(values) : Map.of();

        return new BcAr2007PageViewModel(
                FORM_CLASS,
                "formbcar2007" + pageKey + ".jsp",
                pageKey,
                request.demographicNo(),
                request.formId(),
                provNo,
                paramProvNo,
                historyet,
                request.viewOnly(),
                syncRequired,
                stylesheetName,
                defaultHospital,
                resource,
                projectHome,
                hasPg3Date1,
                gestationStartDate,
                BLOOD_GROUP_OPTIONS,
                SCREEN_OPTIONS,
                values,
                syncValues,
                epdsScores);
    }

    private String loadResource() {
        String resource = "";
        if (propertyDao != null) {
            List<Property> props = propertyDao.findByName("resource");
            if (props != null) {
                for (Property property : props) {
                    if (property != null) {
                        resource = StringUtils.trimToEmpty(property.getValue());
                    }
                }
            }
        }
        return resource.isEmpty() ? DEFAULT_RESOURCE : resource;
    }

    private static boolean isSyncRequired(Map<String, String> values) {
        String currentSurname = values.getOrDefault("c_surname_cur", "");
        if (currentSurname.isEmpty()) {
            return false;
        }
        boolean exactMatch = currentSurname.equals(values.getOrDefault("c_surname", ""))
                && values.getOrDefault("c_givenName_cur", "").equals(values.getOrDefault("c_givenName", ""))
                && values.getOrDefault("c_address_cur", "").equals(values.getOrDefault("c_address", ""))
                && values.getOrDefault("c_city_cur", "").equals(values.getOrDefault("c_city", ""))
                && values.getOrDefault("c_province_cur", "").equals(values.getOrDefault("c_province", ""))
                && values.getOrDefault("c_postal_cur", "").equals(values.getOrDefault("c_postal", ""))
                && values.getOrDefault("c_phn_cur", "").equals(values.getOrDefault("c_phn", ""));
        boolean phoneMatch = values.getOrDefault("c_phone_cur", "").trim().equals(values.getOrDefault("c_phone", "").trim())
                && values.getOrDefault("c_phoneAlt1_cur", "").trim().equals(values.getOrDefault("c_phoneAlt1", "").trim())
                && values.getOrDefault("c_phoneAlt2_cur", "").trim().equals(values.getOrDefault("c_phoneAlt2", "").trim());
        return !(exactMatch && phoneMatch);
    }

    private static String computeGestationStartDate(String edd) {
        if (StringUtils.isBlank(edd)) {
            return "";
        }
        Date edbDate = UtilDateUtilities.StringToDate(edd, "dd/MM/yyyy");
        String formatted = UtilDateUtilities.DateToString(edbDate, "yyyy/MM/dd");
        if (formatted.length() != 10) {
            return "";
        }
        Date startDate = new FrmGraphicAR().getStartDate(formatted);
        return startDate == null ? "" : UtilDateUtilities.DateToString(startDate, "yyyy-MM-dd");
    }

    private static Map<String, String> extractSyncValues(Map<String, String> values) {
        Map<String, String> sync = new LinkedHashMap<>(SYNC_FIELDS.size());
        for (String field : SYNC_FIELDS) {
            sync.put(field, values.getOrDefault(field, ""));
        }
        return sync;
    }

    private static Map<String, String> extractEpdsScores(Map<String, String> values) {
        Map<String, String> scores = new LinkedHashMap<>(10);
        for (int i = 1; i <= 10; i++) {
            String key = "ar2_EPDS" + i;
            scores.put(key, values.getOrDefault(key, ""));
        }
        return scores;
    }
}
