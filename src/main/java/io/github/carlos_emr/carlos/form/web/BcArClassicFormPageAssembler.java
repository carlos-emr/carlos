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
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.form.graphic.FrmGraphicAR;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles view models for the classic BC Antenatal Record (2003) pages ({@code formbcar}, {@code formbcarpg1},
 * {@code formbcarpg2}, {@code formbcarpg3}) and the provider name lookup popup ({@code formbcarpg1namepopup}).
 *
 * @since 2027-01-02
 */
@Service
public class BcArClassicFormPageAssembler {

    private static final String FORM_CLASS = "BCAR";
    private static final String DEFAULT_PAGE = "pg1";
    private static final String DEFAULT_FIELD_NAME = "pg1_priCare";
    private static final String DEFAULT_RESOURCE_URL = "http://resource.oscarmcmaster.org/oscarResource/";
    private static final String HOSPITAL_SETTING = "BCAR_hospital";
    private static final Pattern LAST_VISITED_PATTERN = Pattern.compile("pg[1-3]");
    private static final Pattern FIELD_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_]+");
    private static final List<String> SYNC_FIELDS = List.of(
            "c_surname", "c_givenName", "c_address", "c_city", "c_province", "c_postal", "c_phn", "c_phone");

    private final ProviderDao providerDao;
    private final PropertyDao propertyDao;

    public BcArClassicFormPageAssembler(ProviderDao providerDao, PropertyDao propertyDao) {
        this.providerDao = providerDao;
        this.propertyDao = propertyDao;
    }

    /**
     * Resolves a classic BC-AR view request into its target view (for {@code formbcar}) and immutable view model.
     *
     * @param request FormPageRequest request context snapshot
     * @return Optional&lt;FormPageResolution&gt; resolved view model, or empty if the view does not belong here
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case "formbcar" -> Optional.of(resolveDispatcher(request));
            case "formbcarpg1" -> Optional.of(FormPageResolution.ofModel(assemblePage(request, "pg1", null)));
            case "formbcarpg2" -> Optional.of(FormPageResolution.ofModel(assemblePage(request, "pg2", null)));
            case "formbcarpg3" -> Optional.of(FormPageResolution.ofModel(assemblePage(request, "pg3", null)));
            case "formbcarpg1namepopup" -> Optional.of(FormPageResolution.ofModel(assembleNamePopup(request)));
            default -> Optional.empty();
        };
    }

    private FormPageResolution resolveDispatcher(FormPageRequest request) {
        if (request.formId() == 0) {
            return FormPageResolution.ofView("form/formbcarpg1", assemblePage(request, DEFAULT_PAGE, null));
        }
        Properties props = loadFormRecord(request.user(), request.demographicNo(), request.formId());
        String lastVisited = props.getProperty("c_lastVisited", "");
        if (!LAST_VISITED_PATTERN.matcher(lastVisited).matches()) {
            lastVisited = DEFAULT_PAGE;
        }
        return FormPageResolution.ofView("form/formbcar" + lastVisited, assemblePage(request, lastVisited, props));
    }

    private BcArClassicPageViewModel assemblePage(FormPageRequest request, String pageKey, Properties preloaded) {
        Properties props = preloaded != null ? copyProperties(preloaded)
                : loadFormRecord(request.user(), request.demographicNo(), request.formId());

        String resourceUrl = readResourceUrl();
        if ("pg1".equals(pageKey)) {
            resourceUrl = resourceUrl + "ob/riskinfo/";
            props.setProperty("c_lastVisited", "pg1");
        } else if ("pg2".equals(pageKey)) {
            if (props.getProperty("ar2_lmpDate", "").isEmpty()) {
                props.setProperty("ar2_lmpDate", props.getProperty("pg1_lmp", ""));
            }
            if (props.getProperty("ar2_age", "").isEmpty()) {
                props.setProperty("ar2_age", props.getProperty("pg1_ageAtEDD", ""));
            }
        }

        String contextPath = request.contextPath();
        String projectHome = contextPath.startsWith("/") ? contextPath.substring(1) : contextPath;
        boolean syncNeeded = computeSyncNeeded(pageKey, props);
        String provNo = request.user() != null && request.user().getLoggedInProviderNo() != null
                ? request.user().getLoggedInProviderNo() : "";
        String provNoParam = request.param("provNo") == null ? "" : request.param("provNo");
        String historyet = request.param("historyet") == null ? "" : request.param("historyet");
        String hospitalDefault = readHospitalDefault();
        String eddStartDate = ("pg2".equals(pageKey) || "pg3".equals(pageKey))
                ? computeEddStartDate(props.getProperty("c_EDD", "")) : "";
        String motherNameDefault = props.getProperty("pg1_moName",
                props.getProperty("c_surname", "") + ", " + props.getProperty("c_givenName", ""));

        Map<String, String> syncValues = new LinkedHashMap<>(SYNC_FIELDS.size());
        for (String field : SYNC_FIELDS) {
            syncValues.put(field, props.getProperty(field + "_cur", ""));
        }

        return new BcArClassicPageViewModel(
                pageKey,
                "formbcar" + pageKey + ".jsp",
                request.demographicNo(),
                request.formId(),
                provNo,
                provNoParam,
                request.viewOnly(),
                syncNeeded,
                projectHome,
                resourceUrl,
                hospitalDefault,
                eddStartDate,
                historyet,
                motherNameDefault,
                FormPageAssemblerSupport.propertiesToMap(props),
                syncValues);
    }

    private BcArNamePopupViewModel assembleNamePopup(FormPageRequest request) {
        String rawFieldName = request.param("fieldname");
        String fieldName = (rawFieldName != null && FIELD_NAME_PATTERN.matcher(rawFieldName).matches())
                ? rawFieldName : DEFAULT_FIELD_NAME;
        String rawOrder = request.param("orderby");
        String orderBy = ("first_name".equals(rawOrder) || "last_name".equals(rawOrder)) ? rawOrder : "";
        boolean nativeProvider = "1".equals(request.param("nativeProvider"));

        List<Provider> rawProviders = providerDao.getBillableProvidersInBC();
        List<BcArNamePopupViewModel.ProviderEntry> entries = new ArrayList<>();
        if (rawProviders != null) {
            for (Provider provider : rawProviders) {
                if (provider == null) {
                    continue;
                }
                String firstName = provider.getFirstName() != null ? provider.getFirstName() : "";
                String lastName = provider.getLastName() != null ? provider.getLastName() : "";
                entries.add(new BcArNamePopupViewModel.ProviderEntry(
                        provider.getProviderNo(),
                        firstName,
                        lastName,
                        firstName + " " + lastName,
                        provider.getFormattedName()));
            }
        }
        if (!orderBy.isEmpty()) {
            Collator collator = Collator.getInstance(request.locale());
            collator.setStrength(Collator.PRIMARY);
            Comparator<BcArNamePopupViewModel.ProviderEntry> comparator = "last_name".equals(orderBy)
                    ? Comparator.comparing(BcArNamePopupViewModel.ProviderEntry::lastName, collator)
                    : Comparator.comparing(BcArNamePopupViewModel.ProviderEntry::firstName, collator);
            entries.sort(comparator);
        }
        return new BcArNamePopupViewModel(fieldName, orderBy, nativeProvider, entries);
    }

    /**
     * Loads a {@code BCAR} record through {@link FrmRecordFactory}. Package-private so unit tests can substitute a
     * synthetic record reader without starting Spring.
     *
     * @param user          LoggedInInfo signed-in user context
     * @param demographicNo int patient demographic identifier
     * @param formId        int saved form revision identifier, or {@code 0}
     * @return Properties loaded form properties
     */
    Properties loadFormRecord(LoggedInInfo user, int demographicNo, int formId) {
        FrmRecord rec = new FrmRecordFactory().factory(FORM_CLASS);
        if (rec == null) {
            throw new IllegalStateException("BCAR form record reader unavailable");
        }
        try {
            Properties props = rec.getFormRecord(user, demographicNo, formId);
            return props == null ? new Properties() : props;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load BCAR form record", e);
        }
    }

    String readHospitalDefault() {
        return CarlosProperties.getInstance().getProperty(HOSPITAL_SETTING);
    }

    private String readResourceUrl() {
        String ret = "";
        List<Property> properties = propertyDao.findByName("resource");
        if (properties != null) {
            for (Property property : properties) {
                if (property != null) {
                    ret = StringUtils.trimToEmpty(property.getValue());
                }
            }
        }
        return ret.isEmpty() ? DEFAULT_RESOURCE_URL : ret;
    }

    private static boolean computeSyncNeeded(String pageKey, Properties props) {
        boolean allEqual = props.getProperty("c_surname_cur", "").equals(props.getProperty("c_surname", ""))
                && props.getProperty("c_givenName_cur", "").equals(props.getProperty("c_givenName", ""))
                && props.getProperty("c_address_cur", "").equals(props.getProperty("c_address", ""))
                && props.getProperty("c_city_cur", "").equals(props.getProperty("c_city", ""))
                && props.getProperty("c_province_cur", "").equals(props.getProperty("c_province", ""))
                && props.getProperty("c_postal_cur", "").equals(props.getProperty("c_postal", ""))
                && props.getProperty("c_phn_cur", "").equals(props.getProperty("c_phn", ""))
                && props.getProperty("c_phone_cur", "").trim().equals(props.getProperty("c_phone", "").trim());
        if ("pg3".equals(pageKey)) {
            return !allEqual;
        }
        return !props.getProperty("c_surname_cur", "").isEmpty() && !allEqual;
    }

    static String computeEddStartDate(String rawEdd) {
        if (StringUtils.isBlank(rawEdd)) {
            return "";
        }
        Date edbDate = UtilDateUtilities.StringToDate(rawEdd, "dd/MM/yyyy");
        String formatted = UtilDateUtilities.DateToString(edbDate, "yyyy/MM/dd");
        if (formatted == null || formatted.length() != 10) {
            return "";
        }
        FrmGraphicAR graphic = new FrmGraphicAR();
        Date start = graphic.getStartDate(formatted);
        if (start == null) {
            return "";
        }
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(start);
    }

    private static Properties copyProperties(Properties source) {
        Properties copy = new Properties();
        copy.putAll(source);
        return copy;
    }
}
