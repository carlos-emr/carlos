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
import java.util.Objects;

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
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.StringUtils;

@PageController
public class EctDisplayContactsController extends EctDisplayController {

    private static final String CMD = "contacts";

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

    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO box) {
        try {
            boolean careTeam = showsCareTeam();
            String context = request.getContextPath();
            String patient = bean.demographicNo;
            String window = "AddContact" + patient;
            if (careTeam) {
                box.setLeftPopup(650, 400, "contact" + patient, context + "/demographic/ViewDisplayHealthCareTeam?view=detached&demographicNo=" + patient);
                box.setLeftHeading("Health Care Team");
                box.setRightPopup(700, 500, window, context + "/demographic/ViewManageHealthCareTeam?view=detached&demographicNo=" + patient);
            } else {
                box.setLeftPopup(650, 900, "contact" + patient, context + "/demographic/ViewProfessionalSpecialistSearch?keyword=&submit=Search");
                box.setLeftHeading(messages.text("global.contacts"));
                box.setRightPopup(800, 1000, window, context + "/demographic/Contact?demographic_no=" + patient);
            }
            box.setRightHeadingID(CMD);

            long popup = NavBarDisplayDAO.popupWindowHash(window);
            for (DemographicContact contact : demographicContactDao.findActiveByDemographicNo(Integer.parseInt(patient))) {
                if (!DemographicContact.CATEGORY_PERSONAL.equals(contact.getCategory())) {
                    box.addItem(item(contact, careTeam ? teamEditor(contact, popup, context) : contactEditor(contact, popup, request)));
                }
            }
            return true;
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("The contacts could not be shown in the chart: {}", LogSafe.exceptionTrace(failure));
            return false;
        }
    }

    private static boolean showsCareTeam() {
        return Boolean.parseBoolean(CarlosProperties.getInstance().getProperty("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM", "true"));
    }

    /** The person or the provider behind an entry; an entry of the directory that is gone has no name. */
    private record Person(String name, String specialty, String workPhone) {
        static final Person UNKNOWN = new Person("N/A", "", "");
    }

    private Person person(DemographicContact contact) {
        return switch (contact.getType()) {
            case DemographicContact.TYPE_CONTACT -> person(contactDao.find(Integer.parseInt(contact.getContactId())));
            case DemographicContact.TYPE_PROVIDER -> person(providerDao.getProvider(contact.getContactId()));
            case DemographicContact.TYPE_PROFESSIONALSPECIALIST ->
                    person(professionalSpecialistDao.find(Integer.parseInt(contact.getContactId())));
            default -> Person.UNKNOWN;
        };
    }

    private static Person person(Contact contact) {
        return contact == null ? Person.UNKNOWN
                : new Person(contact.getLastName() + "," + contact.getFirstName(), "", contact.getWorkPhone());
    }

    private static Person person(Provider provider) {
        return provider == null ? Person.UNKNOWN
                : new Person(provider.getFormattedName(), provider.getSpecialty(), provider.getWorkPhone());
    }

    private static Person person(ProfessionalSpecialist specialist) {
        return specialist == null ? Person.UNKNOWN : new Person(specialist.getFormattedName(),
                Objects.toString(specialist.getSpecialtyType(), ""), specialist.getPhoneNumber());
    }

    private NavBarDisplayDAO.Item item(DemographicContact contact, String url) {
        Person person = person(contact);
        String title = StringUtils.maxLenString(person.name(), 20, 17, ELLIPSES);
        if (person.specialty() != null && !person.specialty().isEmpty()) {
            title += StringUtils.maxLenString("  " + person.specialty(), 14, 11, ELLIPSES);
        }
        if (person.workPhone() != null && !person.workPhone().isEmpty()) {
            title += "  " + person.workPhone();
        }
        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
        item.setTitle(SafeEncode.forHtmlContent((contact.isConsentToContact() ? "" : "*") + title));
        item.setLinkTitle(person.name() + " " + person.specialty() + " " + person.workPhone() + " " + consent(contact));
        item.setURL(url);
        return item;
    }

    private static String consent(DemographicContact contact) {
        if (contact.getConsentToContact() == null) {
            return "Consent unknown";
        }
        return contact.isConsentToContact() ? "Ok to contact" : "Do not contact";
    }

    private static String teamEditor(DemographicContact contact, long popup, String context) {
        return contact.getType() == DemographicContact.TYPE_PROVIDER
                ? "alert('Edit internal provider from the provider menu');return false;"
                : popup(650, 500, popup, context + "/demographic/ContactEditTeamMember?id=" + contact.getId());
    }

    private static String contactEditor(DemographicContact contact, long popup, HttpServletRequest request) {
        String context = request.getContextPath();
        return switch (contact.getType()) {
            case DemographicContact.TYPE_CONTACT ->
                    popup(500, 900, popup, context + "/demographic/ContactEditProfessional?id=" + contact.getContactId());
            case DemographicContact.TYPE_PROVIDER -> request.getSession().getAttribute("userrole") instanceof String roles && roles.contains("admin")
                    ? popup(500, 900, popup, context + "/admin/ViewProviderUpdateProvider?keyword=" + SafeEncode.forUriComponent(contact.getContactId()))
                    : "alert('Cannot Edit');return false;";
            case DemographicContact.TYPE_PROFESSIONALSPECIALIST ->
                    popup(500, 900, popup, context + "/encounter/EditSpecialists?specId=" + contact.getContactId());
            default -> "";
        };
    }

    private static String popup(int height, int width, long name, String address) {
        return "popupPage(" + height + "," + width + ",'" + name + "','" + address + "'); return false;";
    }

    @Override
    public String getCmd() {
        return CMD;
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
