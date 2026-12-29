/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action that loads setup data for the demographic add (new patient) page
 * and sets it as request attributes for the JSP fragments under
 * {@code /WEB-INF/jsp/demographic/}.
 *
 * @since 2026-04-04
 */
@PageController
public class DemographicAddController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final MasterRecordCountries masterRecordCountries;
    private final UserPropertyDAO userPropertyDAO;
    private final ProviderDao providerDao;
    private final PatientConsentManager patientConsentManager;
    private final DemographicDao demographicDao;
    private final WaitingListNameDao waitingListNameDao;
    private final EFormDao eFormDao;
    private final ProgramDao programDao;
    private final ProgramManager programManager;
    private final ProgramManager2 programManager2;
    private final ProfessionalSpecialistDao professionalSpecialistDao;

    public DemographicAddController(SecurityInfoManager securityInfoManager,
            MasterRecordCountries masterRecordCountries, UserPropertyDAO userPropertyDAO, ProviderDao providerDao,
            PatientConsentManager patientConsentManager, DemographicDao demographicDao,
            WaitingListNameDao waitingListNameDao, EFormDao eFormDao, ProgramDao programDao,
            ProgramManager programManager, ProgramManager2 programManager2,
            ProfessionalSpecialistDao professionalSpecialistDao) {
        this.securityInfoManager = securityInfoManager;
        this.masterRecordCountries = masterRecordCountries;
        this.userPropertyDAO = userPropertyDAO;
        this.providerDao = providerDao;
        this.patientConsentManager = patientConsentManager;
        this.demographicDao = demographicDao;
        this.waitingListNameDao = waitingListNameDao;
        this.eFormDao = eFormDao;
        this.programDao = programDao;
        this.programManager = programManager;
        this.programManager2 = programManager2;
        this.professionalSpecialistDao = professionalSpecialistDao;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/demographic/DemographicAdd", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phonePostback", view = "/WEB-INF/jsp/demographic/phonePostback.jsp")
    @Outcome(view = "/WEB-INF/jsp/demographic/add.jsp")
    @Outcome(name = "logout", redirect = "/logoutPage")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            logger.warn("DemographicAddController: missing session");
            throw new SecurityException("missing required session");
        }

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            logger.warn("DemographicAddController: provider {} lacks _demographic write privilege",
                    loggedInInfo.getLoggedInProviderNo());
            throw new SecurityException("missing required sec object (_demographic)");
        }

        HttpSession session = request.getSession();
        if (session.getAttribute("user") == null) {
            return "logout";
        }

        String curUser_no = (String) session.getAttribute("user");
        CarlosProperties oscarProps = CarlosProperties.getInstance();
        String prov = StringUtils.trimToEmpty(oscarProps.getProperty("billregion", "")).toUpperCase();

        // --- Current date ---
        GregorianCalendar now = new GregorianCalendar();
        String curYear = Integer.toString(now.get(Calendar.YEAR));
        String curMonth = Integer.toString(now.get(Calendar.MONTH) + 1);
        if (curMonth.length() < 2) curMonth = "0" + curMonth;
        String curDay = Integer.toString(now.get(Calendar.DAY_OF_MONTH));
        if (curDay.length() < 2) curDay = "0" + curDay;

        String billingCentre = StringUtils.trimToEmpty(oscarProps.getProperty("billcenter", "")).toUpperCase();
        String defaultCity = "ON".equals(prov) && "N".equals(billingCentre) ? "Toronto" : "";

        // --- Country codes ---
        List<MasterRecordCountries.Option> countryList = masterRecordCountries.options();

        // --- HC Type ---
        String clinicHcType = StringUtils.defaultIfEmpty(oscarProps.getProperty("hctype", ""),
                oscarProps.getProperty("billregion", ""));
        String HCType = chosenPreference(userPropertyDAO, curUser_no, UserProperty.HC_TYPE, clinicHcType);
        String defaultProvince = HCType;
        String defaultSex = chosenPreference(userPropertyDAO, curUser_no, UserProperty.DEFAULT_SEX,
                oscarProps.getProperty("defaultsex", ""));

        // --- Province names ---
        ProvinceNames pNames = ProvinceNames.getInstance();

        // --- Provider lists ---
        List<Provider> doctors = providerDao.getActiveProvidersByRole("doctor");
        List<Provider> nurses = providerDao.getActiveProvidersByRole("nurse");
        List<Provider> midwifes = providerDao.getActiveProvidersByRole("midwife");

        // --- Privacy/consent ---
        String privateConsentEnabledProp = oscarProps.getProperty("privateConsentEnabled");
        boolean privateConsentEnabled = "true".equals(privateConsentEnabledProp);

        // --- Patient consent module ---
        if (oscarProps.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")) {
            var consentTypes = patientConsentManager.getActiveConsentTypes();
            request.setAttribute("consentTypes", consentTypes == null ? java.util.List.of()
                    : consentTypes.stream().filter(type -> !type.isRetiredProviderFilter()).toList());
        }

        String today = new SimpleDateFormat("yyyy-MM-dd").format(new Date());

        // --- Set request attributes ---
        request.setAttribute("curUser_no", curUser_no);
        request.setAttribute("oscarProps", oscarProps);
        request.setAttribute("recordScripts", MasterRecordScriptOptions.forRegistration(oscarProps));
        request.setAttribute("phonePrefix", DemographicPhoneForm.clinicPrefix(oscarProps));
        request.setAttribute("prov", prov);
        request.setAttribute("curYear", curYear);
        request.setAttribute("curMonth", curMonth);
        request.setAttribute("curDay", curDay);
        request.setAttribute("billingCentre", billingCentre);
        request.setAttribute("defaultCity", defaultCity);
        request.setAttribute("countryList", countryList);
        request.setAttribute("userPropertyDAO", userPropertyDAO);
        request.setAttribute("HCType", HCType);
        request.setAttribute("defaultProvince", defaultProvince);
        request.setAttribute("defaultSex", defaultSex);
        request.setAttribute("pNames", pNames);
        request.setAttribute("privateConsentEnabled", privateConsentEnabled);
        request.setAttribute("today", today);
        request.setAttribute("doctors", doctors);
        request.setAttribute("nurses", nurses);
        request.setAttribute("midwifes", midwifes);

        // DAOs/managers needed by JSP fragments
        request.setAttribute("providerDao", providerDao);
        request.setAttribute("demographicDao", demographicDao);
        request.setAttribute("waitingListNameDao", waitingListNameDao);
        request.setAttribute("eformDao", eFormDao);
        request.setAttribute("programDao", programDao);
        request.setAttribute("programManager", programManager);
        request.setAttribute("programManager2", programManager2);
        request.setAttribute("professionalSpecialistDao", professionalSpecialistDao);

        // Pass through appointment context parameters
        request.setAttribute("fromAppt", request.getParameter("fromAppt"));
        request.setAttribute("originalPage", request.getParameter("originalPage"));

        return request.getAttribute("phoneMessagesByInput") == null ? SUCCESS : "phonePostback";
    }

    /**
     * The user's own default, or the clinic's when the user has none. Preferences stores a row for
     * every field on each save, so a blank row means "no choice", as a missing one does.
     */
    private static String chosenPreference(UserPropertyDAO userPropertyDAO, String providerNo, String name,
                                           String clinicDefault) {
        UserProperty preference = userPropertyDAO.getProp(providerNo, name);
        return StringUtils.defaultIfBlank(preference == null ? null : preference.getValue(), clinicDefault);
    }
}
