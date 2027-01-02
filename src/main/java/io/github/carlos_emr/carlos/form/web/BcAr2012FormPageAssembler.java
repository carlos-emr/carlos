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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles view models and resolves the dispatched page for the British Columbia Antenatal Record 2012
 * ({@code formbcar2012}, {@code formbcar2012pg1}, {@code formbcar2012pg2}, {@code formbcar2012pg3}).
 *
 * @since 2027-01-02
 */
@Service
public class BcAr2012FormPageAssembler {

    private static final String FORM_CLASS = "BCAR2012";
    private static final String VIEW_PREFIX = "formbcar2012";
    private static final String DEFAULT_RESOURCE = "http://resource.oscarmcmaster.org/oscarResource/";
    private static final Pattern LAST_VISITED_PATTERN = Pattern.compile("pg[1-3]");
    private static final List<String> BLOOD_GROUP_OPTIONS = List.of("", "O", "A", "B", "AB");
    private static final List<String> AFP_SCREEN_OPTIONS = List.of("", "TMS", "IPS", "SIPS", "declined");
    private static final List<String> SYNC_FIELDS = List.of(
            "c_surname", "c_givenName", "c_address", "c_city", "c_province",
            "c_postal", "c_phn", "c_phone", "c_phoneAlt1", "c_phoneAlt2");

    private final PropertyDao propertyDao;

    /**
     * Creates the BC-AR 2012 page assembler.
     *
     * @param propertyDao PropertyDao DAO used to read the configured {@code resource} property
     */
    public BcAr2012FormPageAssembler(PropertyDao propertyDao) {
        this.propertyDao = propertyDao;
    }

    /**
     * Resolves a BC-AR 2012 form view request into its target view (when dispatching from {@code formbcar2012})
     * and immutable {@link BcAr2012PageViewModel}.
     *
     * @param request FormPageRequest immutable request context
     * @return Optional&lt;FormPageResolution&gt; populated for BC-AR 2012 views, or empty for other views
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case VIEW_PREFIX -> Optional.of(resolveDispatcher(request));
            case "formbcar2012pg1" -> Optional.of(FormPageResolution.ofModel(
                    assemblePage(request, "pg1", loadFormRecord(request.user(), request.demographicNo(), request.formId()))));
            case "formbcar2012pg2" -> Optional.of(FormPageResolution.ofModel(
                    assemblePage(request, "pg2", loadFormRecord(request.user(), request.demographicNo(), request.formId()))));
            case "formbcar2012pg3" -> Optional.of(FormPageResolution.ofModel(
                    assemblePage(request, "pg3", loadFormRecord(request.user(), request.demographicNo(), request.formId()))));
            default -> Optional.empty();
        };
    }

    private FormPageResolution resolveDispatcher(FormPageRequest request) {
        Properties props = loadFormRecord(request.user(), request.demographicNo(), request.formId());
        String pageKey = "pg1";
        if (request.formId() != 0) {
            String lastVisited = props.getProperty("c_lastVisited", "");
            if (LAST_VISITED_PATTERN.matcher(lastVisited).matches()) {
                pageKey = lastVisited;
            }
        }
        BcAr2012PageViewModel model = assemblePage(request, pageKey, props);
        return FormPageResolution.ofView("form/" + VIEW_PREFIX + pageKey, model);
    }

    private BcAr2012PageViewModel assemblePage(FormPageRequest request, String pageKey, Properties loaded) {
        Properties props = loaded == null ? new Properties() : loaded;
        boolean isPg1 = "pg1".equals(pageKey);
        boolean isPg2 = "pg2".equals(pageKey);

        String resource = loadResource();
        if (isPg1) {
            resource = resource + "ob/riskinfo/";
            props.setProperty("c_lastVisited", "pg1");
        } else {
            if (props.getProperty("ar2_age", "").isEmpty()) {
                props.setProperty("ar2_age", props.getProperty("pg1_ageAtEDD", ""));
            }
        }

        String contextPath = request.contextPath();
        String projectHome = contextPath.startsWith("/") ? contextPath.substring(1) : contextPath;
        String providerNo = resolveProviderNo(request.user());
        String requestProvNo = StringUtils.defaultString(request.param("provNo"));
        String historyet = StringUtils.defaultString(request.param("historyet"));
        String bcarHospital = StringUtils.defaultString(resolveBcarHospital());
        boolean warningHistory = isPg1 && "history".equals(request.param("warning"));
        boolean syncAvailable = computeSyncAvailable(props);
        boolean hasPg3Date1 = StringUtils.isNotEmpty(props.getProperty("pg3_date1", ""));

        String moName = props.containsKey("pg1_moName") && props.getProperty("pg1_moName") != null
                ? props.getProperty("pg1_moName")
                : props.getProperty("c_surname", "") + ", " + props.getProperty("c_givenName", "");

        String eddStartDate = isPg1 ? "" : computeEddStartDate(props.getProperty("c_EDD", ""));
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(props);
        Map<String, String> syncValues = extractSyncValues(props);
        Map<String, String> epdsScores = isPg2 ? extractEpdsScores(props) : Map.of();

        return new BcAr2012PageViewModel(
                FORM_CLASS,
                VIEW_PREFIX + pageKey + ".jsp",
                pageKey,
                request.demographicNo(),
                request.formId(),
                providerNo,
                requestProvNo,
                request.viewOnly(),
                syncAvailable,
                warningHistory,
                hasPg3Date1,
                projectHome,
                resource,
                historyet,
                bcarHospital,
                moName,
                eddStartDate,
                BLOOD_GROUP_OPTIONS,
                AFP_SCREEN_OPTIONS,
                values,
                syncValues,
                epdsScores);
    }

    /**
     * Loads the {@code BCAR2012} record properties via {@link FrmRecordFactory}.
     *
     * @param user          LoggedInInfo signed-in user context
     * @param demographicNo int canonical patient demographic ID
     * @param formId        int saved revision ID, or {@code 0} for a new record
     * @return Properties loaded form properties
     */
    protected Properties loadFormRecord(LoggedInInfo user, int demographicNo, int formId) {
        FrmRecord record = new FrmRecordFactory().factory(FORM_CLASS);
        if (record == null) {
            throw new IllegalStateException("BCAR2012 form record factory returned no record handler");
        }
        try {
            Properties props = record.getFormRecord(user, demographicNo, formId);
            return props == null ? new Properties() : props;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to load BCAR2012 form record", ex);
        }
    }

    /**
     * Reads the configured {@code BCAR_hospital} property from {@link CarlosProperties}.
     *
     * @return String configured hospital default, or {@code null} when unset
     */
    protected String resolveBcarHospital() {
        return CarlosProperties.getInstance().getProperty("BCAR_hospital");
    }

    private String loadResource() {
        String ret = "";
        List<Property> properties = propertyDao == null ? List.of() : propertyDao.findByName("resource");
        if (properties != null) {
            for (Property property : properties) {
                if (property != null) {
                    ret = StringUtils.trimToEmpty(property.getValue());
                }
            }
        }
        return ret.isEmpty() ? DEFAULT_RESOURCE : ret;
    }

    private static String resolveProviderNo(LoggedInInfo user) {
        return user == null ? "" : StringUtils.defaultString(user.getLoggedInProviderNo());
    }

    private static boolean computeSyncAvailable(Properties props) {
        String surnameCur = props.getProperty("c_surname_cur", "");
        if (surnameCur.isEmpty()) {
            return false;
        }
        boolean matches = surnameCur.equals(props.getProperty("c_surname", ""))
                && props.getProperty("c_givenName_cur", "").equals(props.getProperty("c_givenName", ""))
                && props.getProperty("c_address_cur", "").equals(props.getProperty("c_address", ""))
                && props.getProperty("c_city_cur", "").equals(props.getProperty("c_city", ""))
                && props.getProperty("c_province_cur", "").equals(props.getProperty("c_province", ""))
                && props.getProperty("c_postal_cur", "").equals(props.getProperty("c_postal", ""))
                && props.getProperty("c_phn_cur", "").equals(props.getProperty("c_phn", ""))
                && props.getProperty("c_phone_cur", "").trim().equals(props.getProperty("c_phone", "").trim())
                && props.getProperty("c_phoneAlt1_cur", "").trim().equals(props.getProperty("c_phoneAlt1", "").trim())
                && props.getProperty("c_phoneAlt2_cur", "").trim().equals(props.getProperty("c_phoneAlt2", "").trim());
        return !matches;
    }

    private static Map<String, String> extractSyncValues(Properties props) {
        Map<String, String> sync = new LinkedHashMap<>(SYNC_FIELDS.size());
        for (String field : SYNC_FIELDS) {
            sync.put(field, props.getProperty(field + "_cur", ""));
        }
        return Map.copyOf(sync);
    }

    private static Map<String, String> extractEpdsScores(Properties props) {
        Map<String, String> scores = new LinkedHashMap<>(10);
        for (int item = 1; item <= 10; item++) {
            String key = "ar2_EPDS" + item;
            scores.put(key, props.getProperty(key, ""));
        }
        return Map.copyOf(scores);
    }

    private static String computeEddStartDate(String rawEdd) {
        if (StringUtils.isEmpty(rawEdd)) {
            return "";
        }
        Date edbDate = UtilDateUtilities.StringToDate(rawEdd, "dd/MM/yyyy");
        String formatted = UtilDateUtilities.DateToString(edbDate, "yyyy/MM/dd");
        if (formatted == null || formatted.length() != 10) {
            return "";
        }
        Date startDate = new FrmGraphicAR().getStartDate(formatted);
        return StringUtils.defaultString(UtilDateUtilities.DateToString(startDate, "yyyy-MM-dd"));
    }
}
