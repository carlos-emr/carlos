/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.provider.web;

import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.entities.Provider;
import org.apache.struts2.ActionSupport;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.login.Login2Action;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PasswordPolicy;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.util.LabelValueBean;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import java.util.*;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

public class UserPreference2Action extends ActionSupport {
    private static final String VALUE_ATTRIBUTE_START = "\" value=\"";
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private Logger logger = MiscUtils.getLogger();
    protected SecurityDao securityDao = SpringUtils.getBean(SecurityDao.class);
    protected UserPropertyDAO userPropertyDao = SpringUtils.getBean(UserPropertyDAO.class);
    static Map<String, String> defaults = new HashMap<String, String>();
    protected Map<String, String> siteDefaults = new HashMap<String, String>();
    private boolean inited = false;

    private final SecurityManager securityManager = SpringUtils.getBean(SecurityManager.class);
	
    static {
        defaults.put("pref." + UserProperty.SCHEDULE_START_HOUR, "8");
        defaults.put("pref." + UserProperty.SCHEDULE_END_HOUR, "18");
        defaults.put("pref." + UserProperty.SCHEDULE_PERIOD, "15");
        defaults.put("pref." + UserProperty.NEW_CME, "Enabled");
        defaults.put("pref." + UserProperty.ENCOUNTER_FORM_LENGTH, "3");
    }

    public String getParameter(HttpServletRequest request, String name) {
        String val = request.getParameter(name);
        if (val == null) {
            return new String();
        }
        return val;
    }


    protected void init() {
        try {
            InputStream in = ServletActionContext.getServletContext().getResourceAsStream("/WEB-INF/classes/pref.defaults");
            Properties p = new Properties();
            p.load(in);

            Iterator<Object> i = p.keySet().iterator();
            while (i.hasNext()) {
                String key = (String) i.next();
                String value = p.getProperty(key);
                this.siteDefaults.put(key, value);

            }
            inited = true;
        } catch (IOException e) {
            logger.info("Error", e);
        }
    }

    @Override
    public String execute() {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        if ("saveGeneral".equals(request.getParameter("method"))) {
            return saveGeneral();
        }
        return form();
    }

    public String form() {
        if (!inited) init();
        Map<String, String> prefs = new HashMap<String, String>();

        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        List<UserProperty> userProperties = userPropertyDao.getDemographicProperties(providerNo);
        prefs.putAll(defaults);
        prefs.putAll(siteDefaults);
        prefs.putAll(UserProperty.displayedValues(userProperties));
        // This field is shared with the schedule and REST preferences. Prefer its
        // canonical key while retaining old prefixed values until the next save.
        if (prefs.containsKey(UserProperty.CONSULTATION_TIME_PERIOD_WARNING)) {
            prefs.put("pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING,
                    prefs.get(UserProperty.CONSULTATION_TIME_PERIOD_WARNING));
        }
        request.setAttribute("prefs", prefs);
        return "form";
    }

    public String saveGeneral() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String warning = request.getParameter("pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING);
        if (!io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod.isValid(warning)) {
            return refuseSave(getText("provider.consultationWarning.invalid"));
        }

        // The page checks the password policy in the browser, which is feedback only: the
        // configured policy is applied here, before anything is stored, as it is for a forced
        // reset and for the administrator's security record.
        String requestedPassword = getParameter(request, "new_password");
        if (!requestedPassword.isEmpty()) {
            PasswordPolicy.Validation policy = PasswordPolicy.validate(requestedPassword, CarlosProperties.getInstance());
            if (!policy.isValid()) {
                logger.info("Refused a preferences password change that breaks the configured policy: reason={}",
                        policy.auditReason());
                return refuseSave(policy.message(key -> Login2Action.message(request, key)));
            }
        }

        ProviderPhoneProperties phones = new ProviderPhoneProperties(userPropertyDao, providerNo);
        // The database may match a differently spelled parameter to an existing contact key.
        // Resolve aliases before any password or preference write, including a mixed-name request.
        var faxInputs = new LinkedHashSet<String>();
        var faxValues = new ArrayList<String>();
        for (var parameter : request.getParameterMap().entrySet()) {
            String input = parameter.getKey();
            if (!input.startsWith("pref.")) continue;
            if (!input.equals("pref.fax")) {
                UserProperty matched = userPropertyDao.getProp(providerNo, input);
                if (matched == null || !"pref.fax".equals(matched.getName())) continue;
            }
            faxInputs.add(input);
            Collections.addAll(faxValues, parameter.getValue());
        }
        if (!faxInputs.isEmpty()) {
            if (!inited) init();
            phones.add("pref.fax", faxInputs.iterator().next(), String.join(",", faxValues),
                    siteDefaults.getOrDefault("pref.fax", defaults.get("pref.fax")));
        }
        var phoneResult = phones.check();
        if (phoneResult.refused()) {
            phones.refuse(request, response, phoneResult);
            @SuppressWarnings("unchecked")
            List<String> messages = (List<String>) request.getAttribute("phoneFormMessages");
            String page = refuseSave(String.join(" ", messages));
            @SuppressWarnings("unchecked")
            Map<String, String> prefs = (Map<String, String>) request.getAttribute("prefs");
            prefs.put("pref.fax", String.join(",", faxValues));
            return page;
        }

        //Is there a password change?
        if (!getParameter(request, "new_password").isEmpty()) {
            try {
                changePassword(request);
            } catch (IllegalArgumentException e) {
                return refuseSave("Current password did not match.");
            } catch (RuntimeException e) {
                logger.error("Unable to save changed login credentials", e);
                return refuseSave("The password change could not be saved. Please retry.");
            }
        }

        Iterator<String> iter = request.getParameterMap().keySet().iterator();
        while (iter.hasNext()) {
            String key = iter.next();
            if (!key.startsWith("pref.") || faxInputs.contains(key)) continue;

            String value = request.getParameter(key);
            if (key.equals("pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING)) {
                value = io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod.normalized(value);
            }

            //a couple special cases
            if (key.equals("pref." + UserProperty.ENCOUNTER_FORM_NAME) || key.equals("pref." + UserProperty.EFORM_NAME)) {
                String[] values = request.getParameterValues(key);
                StringBuilder sb = new StringBuilder();
                for (int x = 0; x < values.length; x++) {
                    if (x > 0) sb.append(",");
                    sb.append(values[x]);
                }
                value = sb.toString();
            }

            String storageKey = key.equals("pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING)
                    ? UserProperty.CONSULTATION_TIME_PERIOD_WARNING : key;
            UserProperty up = userPropertyDao.getProp(providerNo, storageKey);
            if (up != null) {
                up.setValue(value);
                userPropertyDao.saveProp(up);
            } else {
                up = new UserProperty();
                up.setProviderNo(providerNo);
                up.setName(storageKey);
                up.setValue(value);
                userPropertyDao.saveProp(up);
            }
        }

        phones.save(phoneResult);
        return form();
    }

    /** Re-renders the form with the submitted preferences and a message; nothing has been saved. */
    private String refuseSave(String message) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        form();
        @SuppressWarnings("unchecked")
        Map<String, String> prefs = (Map<String, String>) request.getAttribute("prefs");
        request.getParameterMap().forEach((key, values) -> {
            if (key.startsWith("pref.") && values != null) prefs.put(key, String.join(",", values));
        });
        request.setAttribute("preferenceValidationError", message);
        return "form";
    }

    private static LoggedInInfo requireLoggedInInfo(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing logged-in provider");
        }
        return loggedInInfo;
    }

    private void changePassword(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        Security signedIn = loggedInInfo.getLoggedInSecurity();
        Security current = signedIn == null ? null : securityDao.find(signedIn.getId());
        String currentPassword = getParameter(request, "current_password");
        String newPassword = getParameter(request, "new_password");
        if (current == null || !Objects.equals(loggedInInfo.getLoggedInProviderNo(), current.getProviderNo())
                || !securityManager.matchesPassword(currentPassword, current.getPassword())) {
            throw new IllegalArgumentException("Current password did not match.");
        }
        String passwordHash = securityManager.encodePassword(newPassword);
        if (!SpringUtils.getBean(AccountAccessRevocationService.class)
                .updateOwnCredentials(loggedInInfo, current, passwordHash, null, request)) {
            throw new IllegalStateException("Login credentials changed. Please retry.");
        }
        logger.info("Provider changed their password");
    }

    public static String getTextData(Map<String, String> prefs, String key) {
        String val = prefs.get(key);
        if (val == null) {
            val = new String();
        }
        return "name=\"" + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(key)
                + VALUE_ATTRIBUTE_START + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(val) + "\"";
    }

    public static String getSelect(Map<String, String> prefs, String key) {
        StringBuilder sb = new StringBuilder();

        List<LabelValueBean> options = getOptions(key);
        String selectedValue = prefs.get(key);
        if (selectedValue == null) {
            selectedValue = new String();
        }
        sb.append("<select name=\"").append(SafeEncode.forHtmlAttribute(key)).append("\">");
        for (LabelValueBean option : options) {
            String value = option.getValue();
            String selected = Objects.equals(value, selectedValue) ? "selected=\"selected\"" : "";
            sb.append("<option value=\"").append(SafeEncode.forHtmlAttribute(value))
                    .append("\" ").append(selected).append(">")
                    .append(SafeEncode.forHtmlContent(option.getLabel())).append("</option>\n");
        }
        sb.append("</select>");
        return sb.toString();
    }

    private static List<LabelValueBean> getOptions(String key) {
        List<LabelValueBean> options = new ArrayList<LabelValueBean>();
        if (key.equals("pref." + UserProperty.SEX)) {
            options.add(new LabelValueBean("", ""));
            options.add(new LabelValueBean("Male", "M"));
            options.add(new LabelValueBean("Female", "F"));
        }
        if (key.equals("pref." + UserProperty.HC_TYPE)) {
            options.add(new LabelValueBean("", ""));
            options.addAll(constructProvinceList());
        }
        if (key.equals("pref." + UserProperty.WORKLOAD_MANAGEMENT)) {
            options.add(new LabelValueBean("none", ""));
            options.addAll(constructWorkloadManagementList());
        }
        if (key.equals("pref." + UserProperty.SCHEDULE_START_HOUR)) {
            options.addAll(constructScheduleHourList());
        }
        if (key.equals("pref." + UserProperty.SCHEDULE_END_HOUR)) {
            options.addAll(constructScheduleHourList());
        }
        if (key.equals("pref." + UserProperty.SCHEDULE_PERIOD)) {
            options.addAll(constructSchedulePeriodList());
        }
        if (key.equals("pref." + UserProperty.MYGROUP_NO)) {
            options.addAll(constructMyGroupList());
        }
        if (key.equals("pref." + UserProperty.NEW_CME)) {
            options.add(new LabelValueBean("Enabled", "Enabled"));
            options.add(new LabelValueBean("Disabled", "Disabled"));
        }
        if (key.equals("pref." + UserProperty.STALE_NOTEDATE)) {
            options.add(new LabelValueBean("All", "All"));
            for (int x = 1; x <= 36; x++) {
                options.add(new LabelValueBean(String.valueOf(x), String.valueOf(x)));
            }
        }
        if (key.equals("pref." + UserProperty.RX_SHOW_QR_CODE)) {
            options.add(new LabelValueBean("Yes", "yes"));
            options.add(new LabelValueBean("No", "no"));
        }
        if (key.equals("pref." + UserProperty.RX_PAGE_SIZE)) {
            options.add(new LabelValueBean("A4", "A4"));
            options.add(new LabelValueBean("A6", "A6"));
        }
        if (key.equals("pref." + UserProperty.RX_SHOW_PATIENT_DOB)) {
            options.add(new LabelValueBean("Yes", "yes"));
            options.add(new LabelValueBean("No", "no"));
        }
        if (key.equals("pref." + UserProperty.EFORM_FAVOURITE_GROUP)) {
            EFormGroupDao eFormGroupDao = (EFormGroupDao) SpringUtils.getBean(EFormGroupDao.class);
            options.add(new LabelValueBean("None", ""));
            List<String> groups = eFormGroupDao.getGroupNames();
            for (String group : groups) {
                options.add(new LabelValueBean(group, group));
            }
        }
        if (key.equals("pref." + UserProperty.CONSULTATION_TEAM_WARNING)) {
            options.add(new LabelValueBean("All", "-1"));
            options.addAll(constructProviderTeamList());
            options.add(new LabelValueBean("None", ""));
        }
        if (key.equals("pref." + UserProperty.CONSULTATION_REQ_PASTE_FMT)) {
            options.add(new LabelValueBean("Single Line", "single"));
            options.add(new LabelValueBean("Multi Line", "multi"));
        }
        if (key.equals("pref." + UserProperty.NEW_TICKLER_WARNING_WINDOW)) {
            options.add(new LabelValueBean("Yes", "yes"));
            options.add(new LabelValueBean("No", "no"));
        }
        if (key.equals("pref." + UserProperty.CAISI_DEFAULT_PMM)) {
            options.add(new LabelValueBean("Yes", "yes"));
            options.add(new LabelValueBean("No", "no"));
        }
        if (key.equals("pref." + UserProperty.CAISI_PREV_BILLING)) {
            options.add(new LabelValueBean("Yes", "yes"));
            options.add(new LabelValueBean("No", "no"));
        }
        if (key.equals("pref." + UserProperty.DEFAULT_BILLING_FORM)) {
            options.add(new LabelValueBean("-- no --", "no"));
            options.addAll(constructWorkloadManagementList());
        }
        if (key.equals("pref." + UserProperty.DEFAULT_REFERRAL_TYPE)) {
            options.add(new LabelValueBean("Refer To", "1"));
            options.add(new LabelValueBean("Refer By", "2"));
            options.add(new LabelValueBean("Neither", "3"));
        }
        if (key.equals("pref." + UserProperty.DEFAULT_PAYEE)) {
            options.add(new LabelValueBean("", "0"));
            options.addAll(constructPayeeList());
        }
        return options;
    }

    public static ArrayList<LabelValueBean> constructProvinceList() {

        ArrayList<LabelValueBean> provinces = new ArrayList<LabelValueBean>();

        provinces.add(new LabelValueBean("AB-Alberta", "AB"));
        provinces.add(new LabelValueBean("BC-British Columbia", "BC"));
        provinces.add(new LabelValueBean("MB-Manitoba", "MB"));
        provinces.add(new LabelValueBean("NB-New Brunswick", "NB"));
        provinces.add(new LabelValueBean("NL-Newfoundland", "NL"));
        provinces.add(new LabelValueBean("NT-Northwest Territory", "NT"));
        provinces.add(new LabelValueBean("NS-Nova Scotia", "NS"));
        provinces.add(new LabelValueBean("NU-Nunavut", "NU"));
        provinces.add(new LabelValueBean("ON-Ontario", "ON"));
        provinces.add(new LabelValueBean("PE-Prince Edward Island", "PE"));
        provinces.add(new LabelValueBean("QC-Quebec", "QC"));
        provinces.add(new LabelValueBean("SK-Saskatchewan", "SK"));
        provinces.add(new LabelValueBean("YT-Yukon", "YK"));
        provinces.add(new LabelValueBean("US resident", "US"));
        provinces.add(new LabelValueBean("US-AK-Alaska", "US-AK"));
        provinces.add(new LabelValueBean("US-AL-Alabama", "US-AL"));
        provinces.add(new LabelValueBean("US-AR-Arkansas", "US-AR"));
        provinces.add(new LabelValueBean("US-AZ-Arizona", "US-AZ"));
        provinces.add(new LabelValueBean("US-CA-California", "US-CA"));
        provinces.add(new LabelValueBean("US-CO-Colorado", "US-CO"));
        provinces.add(new LabelValueBean("US-CT-Connecticut", "US-CT"));
        provinces.add(new LabelValueBean("US-CZ-Canal Zone", "US-CZ"));
        provinces.add(new LabelValueBean("US-DC-District of Columbia", "US-DC"));
        provinces.add(new LabelValueBean("US-DE-Delaware", "US-DE"));
        provinces.add(new LabelValueBean("US-FL-Florida", "US-FL"));
        provinces.add(new LabelValueBean("US-GA-Georgia", "US-GA"));
        provinces.add(new LabelValueBean("US-GU-Guam", "US-GU"));
        provinces.add(new LabelValueBean("US-HI-Hawaii", "US-HI"));
        provinces.add(new LabelValueBean("US-IA-Iowa", "US-IA"));
        provinces.add(new LabelValueBean("US-ID-Idaho", "US-ID"));
        provinces.add(new LabelValueBean("US-IL-Illinois", "US-IL"));
        provinces.add(new LabelValueBean("US-IN-Indiana", "US-IN"));
        provinces.add(new LabelValueBean("US-KS-Kansas", "US-KS"));
        provinces.add(new LabelValueBean("US-KY-Kentucky", "US-KY"));
        provinces.add(new LabelValueBean("US-LA-Louisiana", "US-LA"));
        provinces.add(new LabelValueBean("US-MA-Massachusetts", "US-MA"));
        provinces.add(new LabelValueBean("US-MD-Maryland", "US-MD"));
        provinces.add(new LabelValueBean("US-ME-Maine", "US-ME"));
        provinces.add(new LabelValueBean("US-MI-Michigan", "US-MI"));
        provinces.add(new LabelValueBean("US-MN-Minnesota", "US-MN"));
        provinces.add(new LabelValueBean("US-MO-Missouri", "US-MO"));
        provinces.add(new LabelValueBean("US-MS-Mississippi", "US-MS"));
        provinces.add(new LabelValueBean("US-MT-Montana", "US-MT"));
        provinces.add(new LabelValueBean("US-NC-North Carolina", "US-NC"));
        provinces.add(new LabelValueBean("US-ND-North Dakota", "US-ND"));
        provinces.add(new LabelValueBean("US-NE-Nebraska", "US-NE"));
        provinces.add(new LabelValueBean("US-NH-New Hampshire", "US-NH"));
        provinces.add(new LabelValueBean("US-NJ-New Jersey", "US-NJ"));
        provinces.add(new LabelValueBean("US-NM-New Mexico", "US-NM"));
        provinces.add(new LabelValueBean("US-NU-Nunavut", "US-NU"));
        provinces.add(new LabelValueBean("US-NV-Nevada", "US-NV"));
        provinces.add(new LabelValueBean("US-NY-New York", "US-NY"));
        provinces.add(new LabelValueBean("US-OH-Ohio", "US-OH"));
        provinces.add(new LabelValueBean("US-OK-Oklahoma", "US-OK"));
        provinces.add(new LabelValueBean("US-OR-Oregon", "US-OR"));
        provinces.add(new LabelValueBean("US-PA-Pennsylvania", "US-PA"));
        provinces.add(new LabelValueBean("US-PR-Puerto Rico", "US-PR"));
        provinces.add(new LabelValueBean("US-RI-Rhode Island", "US-RI"));
        provinces.add(new LabelValueBean("US-SC-South Carolina", "US-SC"));
        provinces.add(new LabelValueBean("US-SD-South Dakota", "US-SD"));
        provinces.add(new LabelValueBean("US-TN-Tennessee", "US-TN"));
        provinces.add(new LabelValueBean("US-TX-Texas", "US-TX"));
        provinces.add(new LabelValueBean("US-UT-Utah", "US-UT"));
        provinces.add(new LabelValueBean("US-VA-Virginia", "US-VA"));
        provinces.add(new LabelValueBean("US-VI-Virgin Islands", "US-VI"));
        provinces.add(new LabelValueBean("US-VT-Vermont", "US-VT"));
        provinces.add(new LabelValueBean("US-WA-Washington", "US-WA"));
        provinces.add(new LabelValueBean("US-WI-Wisconsin", "US-WI"));
        provinces.add(new LabelValueBean("US-WV-West Virginia", "US-WV"));
        provinces.add(new LabelValueBean("US-WY-Wyoming", "US-WY"));

        return provinces;
    }

    public static ArrayList<LabelValueBean> constructWorkloadManagementList() {
        ArrayList<LabelValueBean> results = new ArrayList<LabelValueBean>();

        CtlBillingServiceDao ctlBillingServiceDao = (CtlBillingServiceDao) SpringUtils.getBean(CtlBillingServiceDao.class);
        List<io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow> cbsList =
                ctlBillingServiceDao.getUniqueServiceTypes();
        for (io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow cbs : cbsList) {
            // Note: legacy mapping read serviceTypeName as label and serviceType as value (cbs[1], cbs[0]).
            results.add(new LabelValueBean(cbs.serviceTypeName(), cbs.serviceType()));
        }
        return results;
    }

    public static ArrayList<LabelValueBean> constructScheduleHourList() {
        ArrayList<LabelValueBean> results = new ArrayList<LabelValueBean>();
        for (int x = 0; x < 23; x++) {
            results.add(new LabelValueBean(String.valueOf(x), (String.valueOf(x))));
        }
        return results;
    }

    public static ArrayList<LabelValueBean> constructSchedulePeriodList() {
        ArrayList<LabelValueBean> results = new ArrayList<LabelValueBean>();
        results.add(new LabelValueBean("5", "5"));
        results.add(new LabelValueBean("10", "10"));
        results.add(new LabelValueBean("15", "15"));
        results.add(new LabelValueBean("20", "20"));
        results.add(new LabelValueBean("30", "30"));
        results.add(new LabelValueBean("60", "60"));
        return results;
    }

    public static ArrayList<LabelValueBean> constructMyGroupList() {
        ArrayList<LabelValueBean> results = new ArrayList<LabelValueBean>();

        MyGroupDao myGroupDao = (MyGroupDao) SpringUtils.getBean(MyGroupDao.class);
        List<String> cbsList = myGroupDao.getGroups();
        for (String cbs : cbsList) {
            results.add(new LabelValueBean(cbs, cbs));
        }
        return results;
    }

    public static ArrayList<LabelValueBean> constructEncounterFormList() {
        ArrayList<LabelValueBean> results = new ArrayList<LabelValueBean>();

        EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        List<EncounterForm> forms = encounterFormDao.findAll();
        Collections.sort(forms, EncounterForm.FORM_NAME_COMPARATOR);
        for (EncounterForm form : forms) {
            results.add(new LabelValueBean(form.getFormName(), form.getFormName()));
        }

        return results;
    }

    public static String getEncounterFormHTML(Map<String, String> prefs, String key) {
        StringBuilder sb = new StringBuilder();
        List<LabelValueBean> forms = constructEncounterFormList();
        for (LabelValueBean lvb : forms) {
            String checked = new String();

            if (prefs.get(key) != null) {
                String[] savedValues = prefs.get(key).split(",");
                for (int x = 0; x < savedValues.length; x++) {
                    if (savedValues[x].equals(lvb.getValue())) {
                        checked = "checked=\"checked\"";
                    }
                }
            }
            sb.append("<input name=\"pref.").append(UserProperty.ENCOUNTER_FORM_NAME)
                    .append(VALUE_ATTRIBUTE_START).append(SafeEncode.forHtmlAttribute(lvb.getValue()))
                    .append("\" type=\"checkbox\" ").append(checked)
                    .append("/>").append(SafeEncode.forHtmlContent(lvb.getLabel())).append("\n");
            sb.append("<br/>\n");
        }
        return sb.toString();
    }

    public static ArrayList<LabelValueBean> constructEformList() {
        ArrayList<LabelValueBean> results = new ArrayList<LabelValueBean>();

        EFormDao eFormDao = (EFormDao) SpringUtils.getBean(EFormDao.class);
        List<EForm> forms = eFormDao.findAll(true);
        Collections.sort(forms, EForm.FORM_NAME_COMPARATOR);

        for (EForm form : forms) {
            results.add(new LabelValueBean(form.getFormName(), String.valueOf(form.getId())));
        }

        return results;
    }

    public static String getEformHTML(Map<String, String> prefs, String key) {
        StringBuilder sb = new StringBuilder();
        List<LabelValueBean> forms = constructEformList();
        for (LabelValueBean lvb : forms) {
            String checked = new String();

            if (prefs.get(key) != null) {
                String[] savedValues = prefs.get(key).split(",");
                for (int x = 0; x < savedValues.length; x++) {
                    if (savedValues[x].equals(lvb.getValue())) {
                        checked = "checked=\"checked\"";
                    }
                }
            }
            sb.append("<input name=\"pref.").append(UserProperty.EFORM_NAME)
                    .append(VALUE_ATTRIBUTE_START).append(SafeEncode.forHtmlAttribute(lvb.getValue()))
                    .append("\" type=\"checkbox\" ").append(checked)
                    .append("/>").append(SafeEncode.forHtmlContent(lvb.getLabel())).append("\n");
            sb.append("<br/>\n");
        }
        return sb.toString();
    }

    public static ArrayList<LabelValueBean> constructProviderTeamList() {
        ArrayList<LabelValueBean> results = new ArrayList<LabelValueBean>();

        ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);
        List<String> teams = providerDao.getUniqueTeams();
        for (String team : teams) {
            // provider.team is nullable and "select distinct" returns that NULL: one provider with no
            // team threw here and cut the User Preferences page off mid-render.
            if (team != null && !team.isBlank()) {
                results.add(new LabelValueBean(team, team));
            }
        }

        return results;
    }

    public static ArrayList<LabelValueBean> constructPayeeList() {
        ArrayList<LabelValueBean> results = new ArrayList<LabelValueBean>();

        MSPReconcile rec = new MSPReconcile();
        @SuppressWarnings("unchecked")
        List<Provider> providers = rec.getAllProviders();

        for (Provider provider : providers) {
            results.add(new LabelValueBean(provider.getLastName() + "," + provider.getFirstName(), provider.getProviderNo()));
        }

        return results;
    }
}
