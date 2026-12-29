/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.login.Login2Action;
import io.github.carlos_emr.carlos.security.SelfServiceCredentialService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PasswordPolicy;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class UserPreferenceController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private Logger logger = MiscUtils.getLogger();
    private final UserPropertyDAO userPropertyDao;
    private final SelfServiceCredentialService selfServiceCredentialService;
    static Map<String, String> defaults = new HashMap<String, String>();
    protected Map<String, String> siteDefaults = new HashMap<String, String>();
    private boolean inited = false;

	
    static {
        defaults.put("pref." + UserProperty.SCHEDULE_START_HOUR, "8");
        defaults.put("pref." + UserProperty.SCHEDULE_END_HOUR, "18");
        defaults.put("pref." + UserProperty.SCHEDULE_PERIOD, "15");
        defaults.put("pref." + UserProperty.NEW_CME, "Enabled");
        defaults.put("pref." + UserProperty.ENCOUNTER_FORM_LENGTH, "3");
    }

    public UserPreferenceController(SecurityInfoManager securityInfoManager, UserPropertyDAO userPropertyDao,
            SelfServiceCredentialService selfServiceCredentialService) {
        this.securityInfoManager = securityInfoManager;
        this.userPropertyDao = userPropertyDao;
        this.selfServiceCredentialService = selfServiceCredentialService;
    }

    public String getParameter(HttpServletRequest request, String name) {
        String val = request.getParameter(name);
        if (val == null) {
            return new String();
        }
        return val;
    }


    protected void init(HttpServletRequest request) {
        try {
            InputStream in = request.getServletContext().getResourceAsStream("/WEB-INF/classes/pref.defaults");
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

    @RequestMapping(path = "/provider/UserPreference", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "form", view = "/WEB-INF/jsp/provider/UserPreferences.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        if ("saveGeneral".equals(request.getParameter("method"))) {
            return saveGeneral(request, response, messages);
        }
        return form(request);
    }

    public String form(HttpServletRequest request) {
        if (!inited) init(request);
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

    public String saveGeneral(HttpServletRequest request, HttpServletResponse response, PageMessages pageMessages) {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String warning = request.getParameter("pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING);
        if (!io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod.isValid(warning)) {
            return refuseSave(request, response, pageMessages.text("provider.consultationWarning.invalid"));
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
                return refuseSave(request, response, policy.message(key -> Login2Action.message(request, key)));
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
            if (!inited) init(request);
            phones.add("pref.fax", faxInputs.iterator().next(), String.join(",", faxValues),
                    siteDefaults.getOrDefault("pref.fax", defaults.get("pref.fax")));
        }
        var phoneResult = phones.check();
        if (phoneResult.refused()) {
            phones.refuse(request, response, phoneResult);
            @SuppressWarnings("unchecked")
            List<String> messages = (List<String>) request.getAttribute("phoneFormMessages");
            String page = refuseSave(request, response, String.join(" ", messages));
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
                return refuseSave(request, response, "Current password did not match.");
            } catch (RuntimeException e) {
                logger.error("Unable to save changed login credentials", e);
                return refuseSave(request, response, "The password change could not be saved. Please retry.");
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
        return form(request);
    }

    /** Re-renders the form with the submitted preferences and a message; nothing has been saved. */
    private String refuseSave(HttpServletRequest request, HttpServletResponse response, String message) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        form(request);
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
        if (!selfServiceCredentialService.changePreferencePassword(loggedInInfo, request)) {
            throw new IllegalArgumentException("Credential change refused");
        }
        logger.info("Provider changed their password");
    }
}
