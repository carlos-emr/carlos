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
 * Modifications made by CARLOS Contributors in 2026: retain unknown contact consent through edits.
 */


package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.CtlRelationships;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryPersister;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.commn.service.PatientContactService;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister;

import io.github.carlos_emr.CarlosProperties;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class ContactController extends PageSupport {
    private static final String PERSONAL_CONTACT_PREFIX = "contact_";
    private static final String PROFESSIONAL_CONTACT_PREFIX = "procontact_";
    private static final String CONTACT_ID_PARAMETER = "contactId";
    private static final String CONTACT_WRITE_ACCESS_REQUIRED = "missing required sec object (_demographic)";

    private static final Logger logger = MiscUtils.getLogger();
    private final ContactDao contactDao;
    private final ProfessionalContactDao proContactDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ContactSpecialtyDao contactSpecialtyDao;
    private final SecurityInfoManager securityInfoManager;
    private final CtlRelationshipsDao relationshipDao;
    private final PatientContactService patientContacts;
    private final ContactDirectoryPersister directoryPersister;
    private final SpecialistContactEditPersister specialistContactEditPersister;
    private final ContactDirectoryService contactDirectoryService;

    public ContactController(ContactDao contactDao, ProfessionalContactDao proContactDao,
            ProfessionalSpecialistDao professionalSpecialistDao, ContactSpecialtyDao contactSpecialtyDao,
            SecurityInfoManager securityInfoManager, CtlRelationshipsDao relationshipDao,
            PatientContactService patientContacts, ContactDirectoryPersister directoryPersister,
            SpecialistContactEditPersister specialistContactEditPersister,
            ContactDirectoryService contactDirectoryService) {
        this.contactDao = contactDao;
        this.proContactDao = proContactDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.contactSpecialtyDao = contactSpecialtyDao;
        this.securityInfoManager = securityInfoManager;
        this.relationshipDao = relationshipDao;
        this.patientContacts = patientContacts;
        this.directoryPersister = directoryPersister;
        this.specialistContactEditPersister = specialistContactEditPersister;
        this.contactDirectoryService = contactDirectoryService;
    }

    /**
     * Dispatches on the {@code method} request parameter. Any other value, or
     * none, renders the read-only {@link #manage} view; the consultation
     * form's {@code method=manageContactList} link relies on that fallback.
     * <p>
     * Only targets with a caller in the web UI are routed. The flag and
     * pharmacy targets ({@code setEmergencyContact}, {@code setDNC},
     * {@code setMRP}, {@code addPharmacy}, {@code removePharmacy},
     * {@code addPharmacyInfo}, {@code editPharmacyInfo} and
     * {@code savePharmacyInfo}) were removed: nothing called them, the pharmacy
     * form views they returned were never mapped, and the writers changed
     * patient rows with no privilege check (issues #3509 and #4402). A request
     * naming one now falls through to {@link #manage} and writes nothing.
     * Reintroduce such a capability deliberately, with a UI caller, a
     * patient-scoped privilege check and unambiguous consent semantics, rather
     * than restoring the old methods.
     *
     * @return the Struts result of the selected target
     */
    @GetOrPostMapping("/demographic/Contact")
    @RequiresSignIn("checks _demographic, for the patient when the request names one")
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(name = "pForm", view = "/WEB-INF/jsp/demographic/addEditProfessionalContact.jsp")
    @Outcome(name = "cForm", view = "/WEB-INF/jsp/demographic/addEditContact.jsp")
    @Outcome(name = "view", view = "/WEB-INF/jsp/demographic/viewContact.jsp")
    @Outcome(name = "manage", view = "/WEB-INF/jsp/demographic/ManageContacts.jsp")
    @Outcome(name = "windowClose", view = "/WEB-INF/jsp/demographic/close.jsp")
    @Outcome(name = "ajax", view = "/WEB-INF/jsp/demographic/demographiceditdemographic.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        String method = request.getParameter("method");
        if ("saveManage".equals(method)) {
            return saveManage(request, response);
        } else if ("removeContact".equals(method)) {
            return removeContact(request, response);
        } else if ("addContact".equals(method)) {
            return addContact(request);
        } else if ("addProContact".equals(method)) {
            return addProContact(request);
        } else if ("editHealthCareTeam".equals(method)) {
            return editHealthCareTeam(request);
        } else if ("editContact".equals(method)) {
            return editContact(request);
        } else if ("viewContact".equals(method)) {
            return viewContact(request);
        } else if ("editProContact".equals(method)) {
            return editProContact(request);
        } else if ("saveContact".equals(method)) {
            return saveContact(request, response);
        } else if ("saveProContact".equals(method)) {
            return saveProContact(request, response);
        } else if ("searchAllContacts".equals(method)) {
            return searchAllContacts(request, response);
        }

        // Return the manage method by default
        return manage(request);
    }

    public String manage(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(request.getParameter("demographic_no"));
        if (demographicNo == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_demographic", "r");

        int patient = Integer.parseInt(demographicNo);
        request.setAttribute("contacts",
                patientContacts.contacts(loggedInInfo, patient, DemographicContact.CATEGORY_PERSONAL));
        request.setAttribute("procontacts",
                patientContacts.contacts(loggedInInfo, patient, DemographicContact.CATEGORY_PROFESSIONAL));
        request.setAttribute("demographic_no", demographicNo);
        return "manage";
    }

    /**
     * Saves personal and professional contact associations submitted by POST.
     * Checks patient write access, including reciprocal targets, and validates
     * both categories and removals before changing any association.
     *
     * @return {@code windowClose} or {@code ajax} on success; {@link #NONE} with
     *         HTTP 405 for other methods or HTTP 400 for malformed identifiers,
     *         row counts, or unsupported contact types
     * @throws SecurityException when write access is denied or an existing
     *         association does not belong to the submitted patient/category
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String saveManage(HttpServletRequest request, HttpServletResponse response) {
        if (!requireContactPost(request, response)) {
            return NONE;
        }
        try {
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
            int patient = authorizedContactPatientId(user, request.getParameter("demographic_no"));
            List<PatientContactService.Entry> professional = entries(request, PROFESSIONAL_CONTACT_PREFIX, "procontact_num");
            if ("ajax".equalsIgnoreCase(request.getParameter("postMethod"))) {
                for (PatientContactService.Entry member : professional) saveTeamMember(user, patient, member);
                return "ajax";
            }
            patientContacts.saveLists(user, patient, entries(request, PERSONAL_CONTACT_PREFIX, "contact_num"),
                    professional, removals(request));
            return "windowClose";
        } catch (org.springframework.dao.OptimisticLockingFailureException changed) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        } catch (IllegalArgumentException ex) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
    }

    private void saveTeamMember(LoggedInInfo user, int patient, PatientContactService.Entry member) {
        if (member.id() == 0) {
            patientContacts.addTeamMember(user, patient, member.type(), member.contactId(), member.role());
        } else {
            patientContacts.changeTeamRole(user, patient, member.id(), member.contactId(), member.role());
        }
    }

    private static List<PatientContactService.Entry> entries(HttpServletRequest request, String prefix, String countParameter) {
        int count = Integer.parseInt(request.getParameter(countParameter));
        if (count < 0 || count > 1000) throw new NumberFormatException("Invalid contact count");
        List<PatientContactService.Entry> entries = new ArrayList<>();
        for (int row = 1; row <= count; row++) {
            String field = prefix + row;
            String id = request.getParameter(field + ".id");
            String contactId = request.getParameter(field + ".contactId");
            if (id == null || StringUtils.isBlank(contactId) || "0".equals(contactId)) continue;
            int associationId = Integer.parseInt(id);
            if (associationId < 0) throw new NumberFormatException("Invalid association identifier");
            String type = request.getParameter(field + ".type");
            entries.add(new PatientContactService.Entry(associationId,
                    associationId > 0 ? null : type == null ? DemographicContact.TYPE_PROVIDER : Integer.valueOf(type),
                    contactId, request.getParameter(field + ".role"), request.getParameter(field + ".note"),
                    request.getParameter(field + ".sdm") != null, request.getParameter(field + ".ec") != null,
                    ContactConsentParser.parse(request.getParameter(field + ".consentToContact")),
                    !"0".equals(request.getParameter(field + ".active"))));
        }
        return entries;
    }

    private static List<Integer> removals(HttpServletRequest request) {
        List<Integer> ids = new ArrayList<>();
        for (String parameter : List.of("procontact.delete", "contact.delete")) {
            String[] values = request.getParameterValues(parameter);
            if (values == null) continue;
            for (String value : values) {
                if (StringUtils.isNotBlank(value)) ids.add(Integer.valueOf(value));
            }
        }
        return ids;
    }

    private int authorizedContactPatientId(LoggedInInfo loggedInInfo, String submittedPatient) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", submittedPatient)) {
            throw new SecurityException(CONTACT_WRITE_ACCESS_REQUIRED);
        }
        int demographicNo = positiveContactId(submittedPatient);
        String canonical = Integer.toString(demographicNo);
        if (!canonical.equals(submittedPatient)) {
            requireContactWriteAccess(loggedInInfo, canonical);
        } else if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("Patient record access denied");
        }
        return demographicNo;
    }

    private void requireContactWriteAccess(LoggedInInfo loggedInInfo, String demographicNo) {
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_demographic", "w");
    }

    private static int positiveContactId(String value) {
        int id = Integer.parseInt(value);
        if (id <= 0) throw new NumberFormatException("Invalid contact identifier");
        return id;
    }

    /**
     * Removes a contact of the patient, and shows the health care team again.
     *
     * @return {@code ajax}, or {@link #NONE} with HTTP 405/400 for unsupported methods/malformed IDs
     * @throws SecurityException when the patient context is missing, write access
     *         is denied, or an association belongs to another patient
     */
    public String removeContact(HttpServletRequest request, HttpServletResponse response) {
        if (!requireContactPost(request, response)) {
            return NONE;
        }

        String submittedPatient = StringUtils.trimToNull(request.getParameter("demographic_no"));
        if (submittedPatient == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        try {
            LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
            int demographicNo = authorizedContactPatientId(login, submittedPatient);
            patientContacts.remove(demographicNo, Integer.parseInt(request.getParameter(CONTACT_ID_PARAMETER)));
        } catch (NumberFormatException ex) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        return "ajax";
    }

    private boolean requireContactPost(HttpServletRequest request, HttpServletResponse response) {
        if ("POST".equals(request.getMethod())) {
            return true;
        }
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    /**
     * Refuses a directory view, search or form before it reads a contact row. The views and search
     * need patient-directory read; the add and edit forms lead only to {@link #saveContact} or
     * {@link #saveProContact}, so they need the write those saves check, as
     * {@link #editHealthCareTeam} does. A request without a session is refused with the same
     * exception before the rights lookup, which would otherwise log the missing identity as an error.
     *
     * @param right {@code r} or {@code w}
     * @throws SecurityException when there is no session or the caller lacks the right on {@code _demographic}
     */
    private void requireDirectoryRight(HttpServletRequest request, String right) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", right, null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    public String addContact(HttpServletRequest request) {
        requireDirectoryRight(request, SecurityInfoManager.WRITE);
        CarlosProperties prop = CarlosProperties.getInstance();
        List<CtlRelationships> relationships = relationshipDao.findAllActive();
        request.setAttribute("relationships", relationships);
        request.setAttribute("region", prop.getProperty("billregion"));
        request.setAttribute("contactRole", request.getParameter("contact.role"));
        return "cForm";
    }

    public String addProContact(HttpServletRequest request) {
        requireDirectoryRight(request, SecurityInfoManager.WRITE);
        List<ContactSpecialty> specialties = contactSpecialtyDao.findAll();
        CarlosProperties prop = CarlosProperties.getInstance();
        request.setAttribute("region", prop.getProperty("billregion"));
        request.setAttribute("specialties", specialties);
        request.setAttribute("pcontact.lastName", request.getParameter("keyword"));
        request.setAttribute("contactRole", request.getParameter("contactRole"));

        return "pForm";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String editHealthCareTeam(HttpServletRequest request) {

        String demographicContactId = request.getParameter(CONTACT_ID_PARAMETER);
        DemographicContact demographicContact = null;
        Integer contactType = null;
        String contactCategory = "";
        String contactId = "";
        ProfessionalSpecialist professionalSpecialist = null;
        String contactRole = "";
        List<ContactSpecialty> specialtyList = null;

        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(login, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if (StringUtils.isNotBlank(demographicContactId)) {

            specialtyList = contactSpecialtyDao.findAll();
            demographicContact = patientContacts.teamMember(login, Integer.parseInt(demographicContactId));
            contactType = demographicContact.getType();
            contactCategory = demographicContact.getCategory();
            contactId = demographicContact.getContactId();
            contactRole = demographicContact.getRole();

            if (DemographicContact.CATEGORY_PROFESSIONAL.equalsIgnoreCase(contactCategory)) {

                if (DemographicContact.TYPE_CONTACT == contactType) {

                    ProfessionalContact contact = proContactDao.find(Integer.parseInt(contactId));
                    request.setAttribute("pcontact", contact);

                } else if (DemographicContact.TYPE_PROFESSIONALSPECIALIST == contactType) {

                    professionalSpecialist = professionalSpecialistDao.find(Integer.parseInt(contactId));

                    if (professionalSpecialist != null) {
                        request.setAttribute("pcontact", DemographicContactCreator.buildContact(professionalSpecialist));
                        request.setAttribute("specialistEditVersion", io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion.of(professionalSpecialist));
                    }
                }
            }

            contactRole = specialtyChoice(contactRole, specialtyList);

            request.setAttribute("specialties", specialtyList);
            request.setAttribute("contactRole", contactRole);
            request.setAttribute("demographicContactId", demographicContactId);
            request.setAttribute("contactType", contactType);
        }

        return "pForm";
    }

    /**
     * What the editor window's specialty list selects for a team member's stored role: specialty should be from the
     * relational table via specialty id, so a role that is the name of a specialty is converted back to its id.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String specialtyChoice(String role, List<ContactSpecialty> specialties) {
        if (!StringUtils.isNumeric(role)) {
            for (ContactSpecialty specialty : specialties) {
                if (specialty.getSpecialty().trim().equalsIgnoreCase(role)) {
                    return specialty.getId() + "";
                }
            }
        }
        return role;
    }

    public String editContact(HttpServletRequest request) {
        requireDirectoryRight(request, SecurityInfoManager.WRITE);
        String id = request.getParameter("contact.id");
        Contact contact = null;
        List<CtlRelationships> relationships = relationshipDao.findAllActive();

        if (StringUtils.isNotBlank(id)) {
            contact = contactDao.find(Integer.parseInt(id.trim()));
        }

        request.setAttribute("relationships", relationships);
        request.setAttribute("contact", contact);

        return "cForm";
    }

    public String viewContact(HttpServletRequest request) {
        requireDirectoryRight(request, SecurityInfoManager.READ);
        String id = request.getParameter("contact.id");
        Contact contact = null;
        if (StringUtils.isNotBlank(id)) {
            id = id.trim();
            contact = contactDao.find(Integer.parseInt(id));
            request.setAttribute("contact", contact);
        }
        return "view";
    }

    public String editProContact(HttpServletRequest request) {
        requireDirectoryRight(request, SecurityInfoManager.WRITE);
        String id = request.getParameter("pcontact.id");
        ProfessionalContact contact = null;

        if (StringUtils.isNotBlank(id)) {
            id = id.trim();
            contact = proContactDao.find(Integer.parseInt(id));
            request.setAttribute("pcontact", contact);

            // Set specialties list for dropdown
            List<ContactSpecialty> specialties = contactSpecialtyDao.findAll();
            request.setAttribute("specialties", specialties);

            // Set contactRole from the contact's specialty for proper selection
            if (contact != null && StringUtils.isNotBlank(contact.getSpecialty())) {
                request.setAttribute("contactRole", contact.getSpecialty());
            }
        }
        return "pForm";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String saveContact(HttpServletRequest request, HttpServletResponse response) {
        // Directory writes are POST-only like saveManage and
        // removeContact: a GET or HEAD replay must not write (issue #3682).
        if (!requireContactPost(request, response)) {
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        String id = request.getParameter("contact.id");
        contact.setId(StringUtils.isEmpty(id) ? null : Integer.valueOf(id));
        Contact saved;
        try {
            saved = directoryPersister.savePerson(contact, request, "contact.");
        } catch (org.springframework.dao.OptimisticLockingFailureException removed) {
            return unavailableDirectoryContact(request, response, false);
        } catch (PhoneColumnForm.Refused refused) {
            return refused.respond(response);
        }
        if (saved == null) return missingDirectoryContact(response);
        // The returned editor is bound to the submitted object, not the persisted copy.
        // Its next save must update this same directory row.
        contact.setId(saved.getId());

        // slingshot the DemographicContact details back to the request.
        // the saveManage method is to difficult to re-engineer
        request.setAttribute(CONTACT_ID_PARAMETER, String.valueOf(saved.getId()));

        // forward from pop-up to forward page.
        request.setAttribute("demographicContactId", request.getParameter("demographicContactId"));
        request.setAttribute("contactRole", request.getParameter("contact.role"));
        request.setAttribute("contactType", DemographicContact.TYPE_CONTACT);
        request.setAttribute("contactName", contact.getFormattedName());

        return "cForm";
    }

    /**
     * Saves a new or edited ProfessionalSpecialist or ProfessionalContact.
     * <p>
     * Switches in the request parameters determine the action:
     * <p>
     * "contactType": DemographicContact.TYPE_PROFESSIONALSPECIALIST [3] = ProfessionalSpecialist, else ProfessionalContact
     * CONTACT_ID_PARAMETER: >0 = merge edited specialist by contactType, 0 = new specialist by contactType
     * "demographicContactId": the member of a patient's team for whom the window was opened, if any.
     * <p>
     * The incoming DynaForm is an abstract Contact entity as ProfessionalContact.
     * Contact entities are transferred to a ProfessionalSpecialst entity when required.
     * <p>
     * This method will return a ProfessionalSpecialist entity and Contact entity whenever a potential for
     * a duplicate ProfessionalSpecialist addition is caught.  This is controlled by the ProfessionalSpecialst.referralNo
     * property.
     * <p>
     * This method should be normalized into a Manager class in the future. It's like this because this method has/had
     * pre-existing dependents.
     */
    public String saveProContact(HttpServletRequest request, HttpServletResponse response) {
        // Directory writes are POST-only like saveManage and
        // removeContact: a GET or HEAD replay must not write (issue #3682).
        if (!requireContactPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // The same directory write right saveContact requires; this route writes
        // ProfessionalContact, ProfessionalSpecialist and DemographicContact rows
        // and previously checked nothing (issue #3682).
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        try {
            return saveProfessionalContact(request, response, loggedInInfo);
        } catch (org.springframework.dao.OptimisticLockingFailureException changed) {
            return unavailableDirectoryContact(request, response, true);
        } catch (PhoneColumnForm.Refused refused) {
            return refused.respond(response);
        } catch (NumberFormatException ex) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
    }

    private String saveProfessionalContact(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo) {
        ProfessionalContact contact = pcontact;
        String demographicContactId = request.getParameter("demographicContactId");
        DemographicContact demographicContact = null;
        int contactType = DemographicContact.TYPE_CONTACT;

        // what type did the user interface send
        String contactTypeString = request.getParameter("contactType");
        if (contactTypeString != null && !contactTypeString.isEmpty()) {
            contactType = Integer.parseInt(contactTypeString);
        }

        String contactRole = "";
        Integer contactId = contact.getId();

        if (demographicContactId == null) {
            demographicContactId = "";
        }

        if (contactId == null) {
            contactId = 0;
        }

        if (!demographicContactId.isEmpty() && !"0".equals(demographicContactId)) {
            demographicContact = patientContacts.teamMember(loggedInInfo, positiveContactId(demographicContactId));
            if (demographicContact.isDeleted()) return unavailableDirectoryContact(request, response, true);
            if (contactId != positiveContactId(demographicContact.getContactId())) {
                throw new SecurityException("Contact association does not match the stored contact");
            }
            contactType = demographicContact.getType();
        }
        if (contactType != DemographicContact.TYPE_CONTACT && contactType != DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
            throw new NumberFormatException("Unsupported professional contact type");
        }

        // If the ID (pcontact.id) has been set > 0 then the contact is being edited.
        if (contactId > 0) {

            logger.info("Editing a current Professional Contact with id " + contactId);

            // changes for the DemographicContact table
            // when a demographicContactId is provided this means that the linked information needs to
            // be changed as well.
            if (demographicContact == null) {
                // this is an indicator that this contact is being edited before
                // being linked with a demographic in the DemographicContact table.
                demographicContactId = "0";
            }

            // changes for the ProfessionalSpecialist table
            if (DemographicContact.TYPE_PROFESSIONALSPECIALIST == contactType) {
                // The window shows a member's role in this patient's team, not the specialty in the clinic's directory.
                String shownRole = demographicContact == null ? null : java.util.Objects.toString(
                        specialtyChoice(demographicContact.getRole(), contactSpecialtyDao.findAll()), "");
                // convert from a ProfessionalContact to ProfessionalSpecialist
                try {
                    ProfessionalSpecialist updated = specialistContactEditPersister
                            .update(loggedInInfo, contact, request.getParameter("specialistEditVersion"), request, shownRole);
                    request.setAttribute("specialistEditVersion", io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion.of(updated));
                } catch (java.util.ConcurrentModificationException | IllegalArgumentException rejectedEdit) {
                    response.setStatus(rejectedEdit instanceof java.util.ConcurrentModificationException ? 409 : 400);
                    request.setAttribute("pcontact", contact);
                    request.setAttribute("specialistEditVersion", request.getParameter("specialistEditVersion"));
                    request.setAttribute("specialistContactConflict", Boolean.TRUE);
                    request.setAttribute("specialties", contactSpecialtyDao.findAll());
                    request.setAttribute("contactRole", contact.getSpecialty());
                    request.setAttribute("demographicContactId", demographicContactId);
                    request.setAttribute("contactType", contactType);
                    return "pForm";
                }

                contactRole = contact.getSpecialty();

                // changes for the Contact table.
            } else {

                ProfessionalContact savedContact = directoryPersister.saveProfessional(contact, request, "pcontact.");
                if (savedContact == null) return missingDirectoryContact(response);
                contactRole = savedContact.getSpecialty();
            }

            // Otherwise this is a new contact
        } else {

            if (DemographicContact.TYPE_PROFESSIONALSPECIALIST == contactType) {

                ProfessionalSpecialist existing = professionalSpecialistDao.getByReferralNo(StringUtils.trim(contact.getCpso()));
                if (existing != null) {
                    // A duplicate is a correction form, never a successful hand-off.
                    request.setAttribute("contactType", contactType);
                    request.setAttribute("existing_contact_found", DemographicContactCreator.buildContact(existing));
                    request.setAttribute("specialties", contactSpecialtyDao.findAll());
                    return "pForm";
                }
                ProfessionalSpecialist professionalSpecialist = directoryPersister.addSpecialist(loggedInInfo, contact, request);
                contactId = professionalSpecialist.getId();
                contact.setId(contactId);
                request.setAttribute("specialistEditVersion",
                        io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion.of(professionalSpecialist));

                logger.info("Saved a new Professional Specialist with id " + contactId);

            } else {

                contactId = directoryPersister.saveProfessional(contact, request, "pcontact.").getId();
                contact.setId(contactId);
                contactType = DemographicContact.TYPE_CONTACT;

                logger.info("Saved a new Professional Contact with id " + contactId);
            }

            contactRole = contact.getSpecialty();

            // contact id of 0 indicates that this is a new contact
            // to be linked with a given Demographic number in the
            // DemographicContacts table (DemographicContacts.id)
            demographicContactId = "0";
        }

        // Set up attributes for form re-render and parent window communication
        request.setAttribute("specialties", contactSpecialtyDao.findAll());
        request.setAttribute("contactRole", contactRole);
        request.setAttribute(CONTACT_ID_PARAMETER, contactId);
        request.setAttribute("contactName", contact.getFormattedName());
        request.setAttribute("demographicContactId", demographicContactId);
        request.setAttribute("contactType", contactType);

        return "pForm";
    }


    private String unavailableDirectoryContact(HttpServletRequest request, HttpServletResponse response,
            boolean professional) {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        request.setAttribute("contactUnavailable", Boolean.TRUE);
        request.setAttribute("demographicContactId", request.getParameter("demographicContactId"));
        if (!professional) return "cForm";
        request.setAttribute("specialties", contactSpecialtyDao.findAll());
        request.setAttribute("contactType", request.getParameter("contactType"));
        return "pForm";
    }

    private String missingDirectoryContact(HttpServletResponse response) {
        // Do not return a successful popup result or link an association to a missing row.
        try {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Contact not found. Changes were not saved.");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return NONE;
    }

    /**
     * Searches all contacts in all contact tables (ProfessionalSpecialist, ProfessionalContact)
     * based on the "searchMode" request parameter.
     */
    public String searchAllContacts(HttpServletRequest request, HttpServletResponse response) {
        requireDirectoryRight(request, SecurityInfoManager.READ);

        String searchMode = request.getParameter("searchMode");
        String orderBy = request.getParameter("orderBy");
        String keyword = request.getParameter("term");

        List<Contact> contacts = contactDirectoryService.searchAllContacts(searchMode, orderBy, keyword);

        response.setContentType("application/json");
        ObjectMapper mapper = new ObjectMapper();
        try {
            mapper.writeValue(response.getWriter(), contacts);
        } catch (IOException e) {
            MiscUtils.getLogger().error("ERROR WRITING RESPONSE ", e);
        }

        return null;
    }

    @FormField
    private Contact contact;
    @FormField
    private ProfessionalContact pcontact;

    @PageAttribute
    public Contact getContact() {
        return contact;
    }

    public void setContact(Contact contact) {
        this.contact = contact;
    }

    @PageAttribute
    public ProfessionalContact getPcontact() {
        return pcontact;
    }

    public void setPcontact(ProfessionalContact pcontact) {
        this.pcontact = pcontact;
    }
}
