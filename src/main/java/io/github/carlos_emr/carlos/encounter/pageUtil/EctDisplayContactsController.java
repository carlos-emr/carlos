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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.StringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class EctDisplayContactsController extends EctDisplayController {

    private static final String cmd = "contacts";

    private final transient DemographicContactDao demographicContactDao;
    private final transient ContactDao contactDao;
    private final transient ProviderDao providerDao;
    private final transient ProfessionalSpecialistDao professionalSpecialistDao;

    public EctDisplayContactsController(SecurityInfoManager securityInfoManager,
            DemographicContactDao demographicContactDao,
            ContactDao contactDao,
            ProviderDao providerDao,
            ProfessionalSpecialistDao professionalSpecialistDao,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.demographicContactDao = demographicContactDao;
        this.contactDao = contactDao;
        this.providerDao = providerDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {
        try {

            String healthCareTeamEnabled = CarlosProperties.getInstance().getProperty("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM", "true").toString();
            //Set left hand module heading and link
            String winName = "contact" + bean.demographicNo;
            String pathview, pathedit;
            int width = 0;
            int height = 0;

            if ("true".equalsIgnoreCase(healthCareTeamEnabled)) {
                pathview = request.getContextPath() +
                        "/demographic/ViewDisplayHealthCareTeam?view=detached&demographicNo=" +
                        bean.demographicNo;
                pathedit = request.getContextPath() +
                        "/demographic/ViewManageHealthCareTeam?view=detached&demographicNo=" +
                        bean.demographicNo;
                width = 650;
                height = 400;
            } else {
                pathview = request.getContextPath() + "/demographic/ViewProfessionalSpecialistSearch?keyword=&submit=Search";
                pathedit = request.getContextPath() + "/demographic/Contact?method=manage&demographic_no=" + bean.demographicNo;
                width = 650;
                height = 900;
            }

            String url = "";
            Dao.setLeftPopup(width, height, winName, pathview);

            if ("true".equalsIgnoreCase(healthCareTeamEnabled)) {
                Dao.setLeftHeading("Health Care Team");
                width = 700;
                height = 500;
            } else {
                Dao.setLeftHeading(messages.text("global.contacts"));
                width = 800;
                height = 1000;
            }

            //set right hand heading link
            winName = "AddContact" + bean.demographicNo;
            Dao.setRightPopup(width, height, winName, pathedit);
            Dao.setRightHeadingID(cmd);

            List<DemographicContact> contacts = demographicContactDao.findActiveByDemographicNo(Integer.parseInt(bean.demographicNo));

            for (DemographicContact contact : contacts) {
                //only show professional contacts
                if (contact.getCategory().equals(DemographicContact.CATEGORY_PERSONAL))
                    continue;

                String name = "N/A";
                String specialty = "";
                String workPhone = "";
                //String consent = "";

                if (contact.getType() == DemographicContact.TYPE_CONTACT) {
                    Object o = contactDao.find(Integer.parseInt(contact.getContactId()));
                    if (o instanceof ProfessionalSpecialist) {
                        ProfessionalSpecialist c = (ProfessionalSpecialist) o;
                        name = c.getLastName() + "," + c.getFirstName();
                        //specialty = c.getSpecialty();
                        workPhone = c.getWorkPhone();
                    } else {
                        Contact c = (Contact) o;
                        name = c.getLastName() + "," + c.getFirstName();
                        workPhone = c.getWorkPhone();
                    }
                } else if (contact.getType() == DemographicContact.TYPE_PROVIDER) {
                    Provider p = providerDao.getProvider(contact.getContactId());
                    if (p != null) {
                        name = p.getFormattedName();
                        specialty = p.getSpecialty();
                        workPhone = p.getWorkPhone();
                    }
                } else if (contact.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
                    ProfessionalSpecialist p = professionalSpecialistDao.find(Integer.parseInt(contact.getContactId()));
                    if (p != null) {
                        name = p.getFormattedName();
                        specialty = p.getSpecialtyType() != null ? p.getSpecialtyType() : "";
                        workPhone = p.getPhoneNumber();
                    }
                }
                //contactDao.find(Integer.parseInt(contact.getContactId()));
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                //48.45
                String itemHeader = StringUtils.maxLenString(name, 20, 17, ELLIPSES) +
                        ((specialty != null && specialty.length() > 0) ? StringUtils.maxLenString("  " + specialty, 14, 11, ELLIPSES) : "") +
                        ((workPhone != null && workPhone.length() > 0) ? "  " + workPhone : "");
                item.setTitle(SafeEncode.forHtmlContent((contact.isConsentToContact() ? "" : "*") + itemHeader));
                String consent = contact.getConsentToContact() == null ? "Consent unknown"
                        : contact.isConsentToContact() ? "Ok to contact" : "Do not contact";
                item.setLinkTitle(name + " " + specialty + " " + workPhone + " " + consent);

                //item.setDate(contact.getUpdateDate());
                long hash = NavBarDisplayDAO.popupWindowHash(winName);

                if ("true".equalsIgnoreCase(healthCareTeamEnabled)) {

                    if (contact.getType() == DemographicContact.TYPE_PROVIDER) {
                        url = "alert('Edit internal provider from the provider menu');return false;";
                    } else {
                        url = "popupPage(650,500,'" + hash + "','" +
                                request.getContextPath() +
                                "/demographic/Contact?method=editHealthCareTeam&contactId=" +
                                contact.getId() + "&role=" +
                                contact.getRole() +
                                "'); return false;";
                    }

                } else {

                    if (contact.getType() == DemographicContact.TYPE_CONTACT) {
                        url = "popupPage(500,900,'" + hash + "','" + request.getContextPath() + "/demographic/Contact?method=editProContact&pcontact.id=" + contact.getContactId() + "'); return false;";
                    } else if (contact.getType() == DemographicContact.TYPE_PROVIDER) {
                        String roles = (String) request.getSession().getAttribute("userrole");
                        if (roles != null && roles.contains("admin"))
                            url = "popupPage(500,900,'" + hash + "','" + request.getContextPath() + "/admin/ViewProviderUpdateProvider?keyword=" + SafeEncode.forUriComponent(contact.getContactId()) + "'); return false;";
                        else
                            url = "alert('Cannot Edit');return false;";
                    } else if (contact.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
                        url = "popupPage(500,900,'" + hash + "','" + request.getContextPath() + "/encounter/EditSpecialists?specId=" + contact.getContactId() + "'); return false;";
                    }

                }

                item.setURL(url);
                Dao.addItem(item);
            }

        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            return false;
        }
        return true;

    }

    public String getCmd() {
        return cmd;
    }

    @GetOrPostMapping("/encounter/displayContacts")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayContacts(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
