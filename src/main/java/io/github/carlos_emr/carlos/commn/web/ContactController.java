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
import java.util.Arrays;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.CtlRelationships;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.ContactIds;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.CarlosProperties;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class ContactController extends PageSupport {
    private static final String PERSONAL_CONTACT_PREFIX = "contact_";
    private static final String PROFESSIONAL_CONTACT_PREFIX = "procontact_";
    private static final String CONTACT_ID_SUFFIX = ".contactId";
    private static final String CONTACT_ID_PARAMETER = "contactId";
    private static final String CONTACT_ROLE_SUFFIX = ".role";
    private static final String CONTACT_TYPE_SUFFIX = ".type";
    private static final String CONTACT_NOTE_SUFFIX = ".note";
    private static final String CONTACT_WRITE_ACCESS_REQUIRED = "missing required sec object (_demographic)";

    private record ContactFields(String contactId, String role, String note, String sdm, String ec,
                                 Boolean consent, boolean active) {
        private ContactFields comparableFields() {
            return new ContactFields(contactId, StringUtils.defaultString(role),
                    StringUtils.replace(StringUtils.defaultString(note), "\r\n", "\n"), sdm, ec, consent, active);
        }

        private boolean matches(DemographicContact stored) {
            var saved = new ContactFields(stored.getContactId(), stored.getRole(), stored.getNote(),
                    "true".equals(stored.getSdm()) ? "true" : null, "true".equals(stored.getEc()) ? "true" : null,
                    stored.getConsentToContact(), stored.isActive());
            return comparableFields().equals(saved.comparableFields());
        }
    }

    private record ContactUpdate(int associationId, int type, ContactFields fields, String reverseRole,
                                 DemographicContact lockedAssociation) {}

    static Logger logger = MiscUtils.getLogger();
    private final ContactDao contactDao;
    private final ProfessionalContactDao proContactDao;
    private final DemographicContactDao demographicContactDao;
    private final DemographicDao demographicDao;
    private final DemographicManager demographicManager;
    private final ProviderDao providerDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ContactSpecialtyDao contactSpecialtyDao;
    private final SecurityInfoManager securityInfoManager;
    private final PlatformTransactionManager platformTransactionManager;
    private final CtlRelationshipsDao relationshipDao;
    private final SpecialistContactEditPersister specialistContactEditPersister;
    private final ContactDirectoryService contactDirectoryService;

    public ContactController(ContactDao contactDao, ProfessionalContactDao proContactDao,
            DemographicContactDao demographicContactDao, DemographicDao demographicDao,
            DemographicManager demographicManager, ProviderDao providerDao,
            ProfessionalSpecialistDao professionalSpecialistDao, ContactSpecialtyDao contactSpecialtyDao,
            SecurityInfoManager securityInfoManager, PlatformTransactionManager platformTransactionManager,
            CtlRelationshipsDao relationshipDao, SpecialistContactEditPersister specialistContactEditPersister,
            ContactDirectoryService contactDirectoryService) {
        this.contactDao = contactDao;
        this.proContactDao = proContactDao;
        this.demographicContactDao = demographicContactDao;
        this.demographicDao = demographicDao;
        this.demographicManager = demographicManager;
        this.providerDao = providerDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.contactSpecialtyDao = contactSpecialtyDao;
        this.securityInfoManager = securityInfoManager;
        this.platformTransactionManager = platformTransactionManager;
        this.relationshipDao = relationshipDao;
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
    @RequestMapping(path = "/demographic/Contact", method = {RequestMethod.GET, RequestMethod.POST})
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

    private Contact linkedContact(DemographicContact link) {
        Integer id = ContactIds.numeric(link.getContactId());
        return id == null ? null : contactDao.find(id.intValue());
    }

    public String manage(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String rawDemographicNo = request.getParameter("demographic_no");
        String demographicNo = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(rawDemographicNo);
        if (demographicNo == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_demographic", "r");

        int demographicId = Integer.parseInt(demographicNo);
        List<DemographicContact> dcs = demographicContactDao.findByDemographicNoAndCategory(demographicId, DemographicContact.CATEGORY_PERSONAL);
        for (DemographicContact dc : dcs) {
            if (dc.getType() == (DemographicContact.TYPE_DEMOGRAPHIC)) {
                dc.setContactName(relatedPatientName(loggedInInfo, dc));
            }
            if (dc.getType() == (DemographicContact.TYPE_CONTACT)) {
                Contact contact = linkedContact(dc);
                dc.setContactName(contact == null ? "Unknown" : contact.getFormattedName());
            }
        }

        request.setAttribute("contacts", dcs);
        request.setAttribute("contact_num", dcs.size());

        List<DemographicContact> pdcs = demographicContactDao.findByDemographicNoAndCategory(Integer.parseInt(demographicNo), DemographicContact.CATEGORY_PROFESSIONAL);
        for (DemographicContact dc : pdcs) {
            // workaround: UI allows to enter specialist with  a type that is not set, prevent NPE and display 'Unknown' as name
            // user then can choose to delete this entry
            String contactName = null;
            if (dc.getType() == (DemographicContact.TYPE_PROVIDER)) {
                Provider provider = providerDao.getProvider(dc.getContactId());
                contactName = (provider == null) ? "Unknown" : provider.getFormattedName();
            }
            if (dc.getType() == (DemographicContact.TYPE_CONTACT)) {
                Contact contact = linkedContact(dc);
                contactName = (contact == null) ? "Unknown" : contact.getFormattedName();
            }
            if (dc.getType() == (DemographicContact.TYPE_PROFESSIONALSPECIALIST)) {
                Integer id = ContactIds.numeric(dc.getContactId());
                ProfessionalSpecialist profSpecialist = id == null ? null : professionalSpecialistDao.find(id.intValue());
                contactName = (profSpecialist == null) ? "Unknown" : profSpecialist.getFormattedName();
            }
            StringUtils.trimToEmpty(contactName);
            dc.setContactName(contactName);
        }
        request.setAttribute("procontacts", pdcs);
        request.setAttribute("procontact_num", pdcs.size());

        if (request.getParameter("demographic_no") != null && request.getParameter("demographic_no").length() > 0)
            request.setAttribute("demographic_no", request.getParameter("demographic_no"));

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
            return contactTransaction().execute(status -> saveManagedContacts(request));
        } catch (org.springframework.dao.OptimisticLockingFailureException changed) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        } catch (NumberFormatException ex) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
    }

    // IMPROPER_UNICODE: "ajax" selects the response shape for the caller's own postMethod flag;
    // it is an internal domain value, not identity or authorization.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String saveManagedContacts(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException(CONTACT_WRITE_ACCESS_REQUIRED);
        }

        int demographicNo = authorizedContactPatientId(loggedInInfo, request.getParameter("demographic_no"));
        String forward = "windowClose";
        String postMethod = request.getParameter("postMethod");

        int maxContact = contactRowCount(request, "contact_num");
        int maxProContact = contactRowCount(request, "procontact_num");
        // Validate both categories and reciprocal writes before changing any row.
        List<ContactUpdate> personalUpdates = validateContactSaves(request,
                PERSONAL_CONTACT_PREFIX, maxContact, demographicNo, loggedInInfo);
        List<ContactUpdate> professionalUpdates = validateContactSaves(request,
                PROFESSIONAL_CONTACT_PREFIX, maxProContact, demographicNo, loggedInInfo);
        List<DemographicContact> removals = findContactRemovals(request, demographicNo);

        boolean ajax = "ajax".equalsIgnoreCase(postMethod);
        if (ajax) {
            forward = "ajax";
        }

        saveContactRows(personalUpdates, DemographicContact.CATEGORY_PERSONAL, demographicNo, loggedInInfo, ajax);
        saveContactRows(professionalUpdates, DemographicContact.CATEGORY_PROFESSIONAL, demographicNo, loggedInInfo, ajax);

        deleteContactAssociations(removals);

        return forward;
    }

    private int authorizedContactPatientId(LoggedInInfo loggedInInfo, String submittedPatient) {
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", submittedPatient)) {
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

    private void authorizeRelatedPatient(LoggedInInfo login, DemographicContact association) {
        if (association.getType() == DemographicContact.TYPE_DEMOGRAPHIC) {
            requirePatientContactRead(login, association.getContactId());
        }
    }

    private void requirePatientContactRead(LoggedInInfo login, String contactId) {
        PatientRecordAccess.require(securityInfoManager, login, Integer.toString(positiveContactId(contactId)),
                "_demographic", "r");
    }

    private String relatedPatientName(LoggedInInfo login, DemographicContact association) {
        String contactId = association.getContactId();
        try {
            requirePatientContactRead(login, contactId);
        } catch (SecurityException | NumberFormatException unavailable) {
            return "";
        }
        Demographic patient = demographicDao.getClientByDemographicNo(Integer.parseInt(contactId));
        return patient == null ? "" : patient.getFormattedName();
    }

    private String requireStoredOwnerWrite(LoggedInInfo login, DemographicContact association) {
        if (association == null || association.getDemographicNo() <= 0) {
            throw new SecurityException(CONTACT_WRITE_ACCESS_REQUIRED);
        }
        String owner = Integer.toString(association.getDemographicNo());
        requireContactWriteAccess(login, owner);
        return owner;
    }

    private TransactionTemplate contactTransaction() {
        return new TransactionTemplate(platformTransactionManager);
    }

    /** Missing or explicitly unknown consent never becomes a new permission on form submission. */
    static Boolean parseConsentToContact(String value) {
        return ContactConsentParser.parse(value);
    }

    /** Both the editor and its AJAX callback operate on the association locked during preflight. */
    private void updateTeamRole(DemographicContact member, int patient, String contactId, String role) {
        String storedId = member.getContactId();
        int type = member.getType();
        boolean directory = type == DemographicContact.TYPE_CONTACT || type == DemographicContact.TYPE_PROFESSIONALSPECIALIST;
        // A provider number is an opaque string. Only directory IDs can lose leading zeroes.
        if (!contactId.equals(storedId) && (!directory || positiveContactId(contactId) != positiveContactId(storedId))) {
            throw new org.springframework.dao.OptimisticLockingFailureException("Professional association changed");
        }
        demographicContactDao.updateTeamRole(member.getId(), patient, storedId, type, role);
        // Match the locked row by its stored spelling first, then keep the editor and team list in sync.
        member.setContactId(contactId);
    }

    private static boolean sameContactId(int type, String submittedId, String storedId) {
        if (submittedId.equals(storedId)) return true;
        boolean directory = type == DemographicContact.TYPE_CONTACT || type == DemographicContact.TYPE_PROFESSIONALSPECIALIST;
        if (!directory || storedId == null) return false;
        try {
            return positiveContactId(submittedId) == positiveContactId(storedId);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static String normalizeTeamRole(String role) {
        return StringUtils.trimToEmpty(role).toLowerCase(java.util.Locale.ROOT);
    }

    private void saveContactRows(List<ContactUpdate> updates, String category, int demographicNo, LoggedInInfo loggedInInfo, boolean ajax) {
        for (ContactUpdate update : updates) {
            ContactFields fields = update.fields();
            String contactId = fields.contactId();
            // The team popup only edits the role. Preserve every field it does not present.
            if (DemographicContact.CATEGORY_PROFESSIONAL.equals(category) && update.associationId() > 0 && ajax) {
                updateTeamRole(update.lockedAssociation(), demographicNo, contactId, fields.role());
                continue;
            }
            if (DemographicContact.CATEGORY_PROFESSIONAL.equals(category) && update.associationId() == 0 && ajax) {
                // A retry after a lost acknowledgement still carries zero. Reuse an existing
                // active team link with the same contact and role without overwriting consent,
                // while allowing a second role or adding an active link beside an inactive row.
                demographicDao.findForUpdate(demographicNo);
                String normalizedRole = normalizeTeamRole(fields.role());
                boolean linked = demographicContactDao.findByDemographicNoAndCategory(demographicNo, category)
                        .stream().anyMatch(link -> !link.isDeleted() && link.isActive()
                                && link.getType() == update.type()
                                && sameContactId(update.type(), contactId, link.getContactId())
                                && normalizedRole.equals(normalizeTeamRole(link.getRole())));
                if (linked) continue;
            }
            linkContactToDemographic(contactId, update.associationId(), demographicNo, fields.role(),
                    Integer.toString(update.type()), fields.note(), category, fields.sdm(), fields.ec(),
                    fields.consent(), fields.active(), loggedInInfo);

            // The preflight authorizes reciprocal writes before any mutation.
            // Recheck existence so repeated targets cannot create duplicate rows.
            String reverseRole = update.reverseRole();
            if (reverseRole != null && demographicContactDao.findPersonalPatientLinks(Integer.parseInt(contactId), demographicNo).isEmpty()) {
                linkContactToDemographic(Integer.toString(demographicNo), 0, Integer.parseInt(contactId),
                        reverseRole, Integer.toString(DemographicContact.TYPE_DEMOGRAPHIC),
                        fields.note(), DemographicContact.CATEGORY_PERSONAL,
                        null, null, // Reverse relationships do not grant SDM or emergency-contact status.
                        fields.consent(), fields.active(), loggedInInfo);
            }
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String getReverseRole(String roleName, int sourceDemographicNo) {
        if (roleName == null) return null;
        return switch (roleName) {
            case "Mother", "Father", "Parent" -> genderedReverseRole(sourceDemographicNo, "Son", "Daughter");
            case "Son", "Daughter" -> genderedReverseRole(sourceDemographicNo, "Father", "Mother");
            case "Brother", "Sister" -> genderedReverseRole(sourceDemographicNo, "Brother", "Sister");
            case "Wife" -> "Husband";
            case "Husband" -> "Wife";
            case "Partner" -> "Partner";
            default -> null;
        };
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "M/F domain codes select a relationship label; not identity or authorization")
    private String genderedReverseRole(int sourceDemographicNo, String maleRole, String femaleRole) {
        Demographic demographic = demographicDao.getDemographicById(sourceDemographicNo);
        // Do not infer a gendered relationship when the source patient's sex is unknown.
        if (demographic == null) return null;
        if ("M".equalsIgnoreCase(demographic.getSex())) return maleRole;
        if ("F".equalsIgnoreCase(demographic.getSex())) return femaleRole;
        return null;
    }

    private int contactRowCount(HttpServletRequest request, String parameter) {
        int count = Integer.parseInt(request.getParameter(parameter));
        if (count < 0 || count > 1000) throw new NumberFormatException("Invalid contact count");
        return count;
    }

    private static int positiveContactId(String value) {
        int id = Integer.parseInt(value);
        if (id <= 0) throw new NumberFormatException("Invalid contact identifier");
        return id;
    }

    private static void requireContactCategory(DemographicContact association, String category) {
        if (!category.equals(association.getCategory())) {
            throw new SecurityException("Contact association category does not match");
        }
    }

    /**
     * Removes owned contact associations submitted by POST after checking the
     * submitted and canonical patient ACLs and validating every removal ID.
     *
     * @return {@code ajax} for AJAX callers, {@code null} otherwise, or
     *         {@link #NONE} with HTTP 405/400 for unsupported methods/malformed IDs
     * @throws SecurityException when the patient context is missing, write access
     *         is denied, or an association belongs to another patient
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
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
            contactTransaction().executeWithoutResult(status -> deleteContactAssociations(findContactRemovals(request,
                    demographicNo)));
        } catch (NumberFormatException ex) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String postMethod = request.getParameter("postMethod");
        return "ajax".equalsIgnoreCase(postMethod) ? "ajax" : null;
    }

    private void deleteContactAssociations(List<DemographicContact> removals) {
        for (DemographicContact association : removals) {
            association.setDeleted(true);
            demographicContactDao.merge(association);
        }
    }

    private List<DemographicContact> findContactRemovals(HttpServletRequest request, int demographicNo) {
        List<String> ids = new ArrayList<>();
        for (String parameter : Arrays.asList("procontact.delete", "contact.delete")) {
            String[] values = request.getParameterValues(parameter);
            if (values != null) {
                for (String value : values) {
                    if (StringUtils.isNotBlank(value)) ids.add(value);
                }
            }
        }
        if (ids.isEmpty() && request.getParameter(CONTACT_ID_PARAMETER) != null) {
            ids.add(request.getParameter(CONTACT_ID_PARAMETER));
        }
        List<DemographicContact> removals = new ArrayList<>();
        for (String id : ids) {
            int associationId = Integer.parseInt(id);
            // An unsaved editor row has no persisted association to remove.
            if (associationId != 0) {
                // This operation only archives the owned association. Displaying or editing
                // a patient contact still requires access to the linked patient's chart.
                removals.add(requireOwnedContact(associationId, demographicNo));
            }
        }
        return removals;
    }

    private List<ContactUpdate> validateContactSaves(HttpServletRequest request,
            String prefix, int count, int demographicNo, LoggedInInfo login) {
        List<ContactUpdate> updates = new ArrayList<>();
        boolean personal = PERSONAL_CONTACT_PREFIX.equals(prefix);
        String category = personal ? DemographicContact.CATEGORY_PERSONAL : DemographicContact.CATEGORY_PROFESSIONAL;
        for (int row = 1; row <= count; row++) {
            String field = prefix + row;
            String id = request.getParameter(field + ".id");
            if (id == null) continue;
            int associationId = Integer.parseInt(id);
            if (associationId < 0) throw new NumberFormatException("Invalid association identifier");
            DemographicContact existing = associationId == 0 ? null : requireOwnedContact(associationId, demographicNo);
            if (existing != null) requireContactCategory(existing, category);

            String contactId = request.getParameter(field + CONTACT_ID_SUFFIX);
            if (StringUtils.isBlank(contactId) || "0".equals(contactId)) continue;
            ContactFields fields = contactFields(request, field, contactId, existing);
            // The form resubmits retained rows. The locked owner row is authoritative for
            // determining whether the linked patient's information is being used or changed.
            if (existing != null && !existing.isDeleted() && fields.matches(existing)) continue;

            int type = effectiveContactType(request, field, existing);
            if (existing == null) requireNewContactType(category, type);
            else authorizeRelatedPatient(login, existing);
            String reverseRole = null;
            if (type == DemographicContact.TYPE_DEMOGRAPHIC) {
                requirePatientContactRead(login, contactId);
                if (personal && demographicContactDao.findPersonalPatientLinks(positiveContactId(contactId), demographicNo).isEmpty()) {
                    reverseRole = getReverseRole(fields.role(), demographicNo);
                    if (reverseRole != null) authorizedContactPatientId(login, contactId);
                }
            } else if (type != DemographicContact.TYPE_PROVIDER) {
                positiveContactId(contactId);
            }
            updates.add(new ContactUpdate(associationId, type, fields, reverseRole, existing));
        }
        return updates;
    }

    private ContactFields contactFields(HttpServletRequest request,
            String field, String contactId, DemographicContact existing) {
        String role = request.getParameter(field + CONTACT_ROLE_SUFFIX);
        if (role == null && existing != null) role = existing.getRole();
        String note = request.getParameter(field + CONTACT_NOTE_SUFFIX);
        String sdm = request.getParameter(field + ".sdm");
        String ec = request.getParameter(field + ".ec");
        return new ContactFields(contactId, role, note, sdm == null ? null : "true", ec == null ? null : "true",
                parseConsentToContact(request.getParameter(field + ".consentToContact")),
                !"0".equals(request.getParameter(field + ".active")));
    }

    private static void requireNewContactType(String category, int type) {
        if (type == DemographicContact.TYPE_CONTACT) return;
        boolean supported = DemographicContact.CATEGORY_PERSONAL.equals(category)
                ? type == DemographicContact.TYPE_DEMOGRAPHIC
                : type == DemographicContact.TYPE_PROVIDER || type == DemographicContact.TYPE_PROFESSIONALSPECIALIST;
        if (!supported) throw new NumberFormatException("Contact type is not supported in this category");
    }

    private int effectiveContactType(HttpServletRequest request, String field, DemographicContact existing) {
        if (existing != null) return existing.getType();
        String submitted = request.getParameter(field + CONTACT_TYPE_SUFFIX);
        int type = submitted == null ? DemographicContact.TYPE_PROVIDER : Integer.parseInt(submitted);
        if (type < 0 || type > DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
            throw new NumberFormatException("Invalid contact type");
        }
        return type;
    }

    private DemographicContact requireOwnedContact(int associationId, int demographicNo) {
        DemographicContact association = demographicContactDao.findForUpdate(associationId);
        if (association == null || association.getDemographicNo() != demographicNo) {
            throw new SecurityException("Contact association does not belong to the requested patient");
        }
        return association;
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
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", right, null)) {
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
        if (login == null || !securityInfoManager.hasPrivilege(login, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if (StringUtils.isNotBlank(demographicContactId)) {

            specialtyList = contactSpecialtyDao.findAll();
            demographicContact = demographicContactDao.find(Integer.parseInt(demographicContactId));
            requireStoredOwnerWrite(login, demographicContact);
            requireContactCategory(demographicContact, DemographicContact.CATEGORY_PROFESSIONAL);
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
        String demographicContactId = request.getParameter("demographicContactId");
        Contact contact = null;
        List<CtlRelationships> relationships = relationshipDao.findAllActive();

        if (StringUtils.isNotBlank(demographicContactId)) {

            // The row belongs to one patient, and this form leads only to saveContact, which needs write on that
            // patient: check it here, against the stored row, before its details are read. A row that does not
            // exist is refused the same way, so the answer does not tell an existing row from a forbidden one.
            // An id that is not a number names no row and is refused like a missing one.
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            int associationId;
            try {
                associationId = Integer.parseInt(demographicContactId.trim());
            } catch (NumberFormatException e) {
                throw new SecurityException("missing required sec object (_demographic)");
            }
            DemographicContact owned = demographicContactDao.find(associationId);
            requireStoredOwnerWrite(loggedInInfo, owned);
            authorizeRelatedPatient(loggedInInfo, owned);
            DemographicContact demographicContact =
                    demographicManager.getPersonalEmergencyContactById(loggedInInfo, associationId);
            contact = demographicContact.getDetails();
            request.setAttribute("ecRelationship", demographicContact.getRole());
            request.setAttribute("demographicContactId", demographicContact.getId());

        } else if (StringUtils.isNotBlank(id)) {

            id = id.trim();
            contact = contactDao.find(Integer.parseInt(id));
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
        String postMethod = request.getParameter("postMethod");
        String forward = "cForm";

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if ("ajax".equalsIgnoreCase(postMethod)) {
            forward = "ajax";
        }

        //DynaValidatorForm dform = (DynaValidatorForm) form;
        //Contact contact = (Contact) dform.get("contact");
        String id = request.getParameter("contact.id");

        boolean editing = id != null && !id.isEmpty() && !"0".equals(id);
        Contact row = editing ? contactDao.find(Integer.parseInt(id)) : new Contact();
        if (row == null) return missingDirectoryContact(response);
        if (row.isDeleted()) return unavailableDirectoryContact(request, response, false);
        String error = saveDirectoryContact(request, response, "contact.", contact, row, () -> {
            if (editing) contactDao.mergeActive(row);
            else contactDao.persist(row);
        });
        if (error != null) return error;
        if (!editing) id = String.valueOf(row.getId());

        // slingshot the DemographicContact details back to the request.
        // the saveManage method is to difficult to re-engineer
        request.setAttribute(CONTACT_ID_PARAMETER, id);

        // forward from pop-up to forward page.
        request.setAttribute("demographicContactId", request.getParameter("demographicContactId"));
        request.setAttribute("contactRole", request.getParameter("contact.role"));
        request.setAttribute("contactType", DemographicContact.TYPE_CONTACT);
        request.setAttribute("contactName", contact.getFormattedName());

        return forward;
    }

    /**
     * Saves a new or edited ProfessionalSpecialist or ProfessionalContact.
     * <p>
     * Switches in the request parameters determine the action:
     * <p>
     * "contactType": DemographicContact.TYPE_PROFESSIONALSPECIALIST [3] = ProfessionalSpecialist, else ProfessionalContact
     * CONTACT_ID_PARAMETER: >0 = merge edited specialist by contactType, 0 = new specialist by contactType
     * "demographicContactId" plus "demographicNo" = when both >0 edit current DemographicContact entry.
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
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        try {
            return contactTransaction().execute(status -> saveProfessionalContact(request, response,
                    loggedInInfo, status));
        } catch (org.springframework.dao.OptimisticLockingFailureException changed) {
            return unavailableDirectoryContact(request, response, true);
        } catch (PhoneColumnForm.Refused refused) {
            // Finish the rollback requested by the specialist writer before redisplaying the form.
            return refused.respond(response);
        } catch (NumberFormatException ex) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
    }

    private String saveProfessionalContact(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, TransactionStatus status) {
        //DynaValidatorForm dform = (DynaValidatorForm) form;
        ProfessionalContact contact = pcontact;
        String demographic_no = request.getParameter("demographic_no");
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

        if (demographic_no == null) {
            demographic_no = "";
        }

        if (contactId == null) {
            contactId = 0;
        }

        if (!demographic_no.isEmpty()) {
            demographic_no = Integer.toString(authorizedContactPatientId(loggedInInfo, demographic_no));
        }
        if (!demographicContactId.isEmpty() && !"0".equals(demographicContactId)) {
            demographicContact = demographicContactDao.findForUpdate(positiveContactId(demographicContactId));
            if (demographicContact == null || demographicContact.isDeleted()) return unavailableDirectoryContact(request, response,
                    true);
            String owner = requireStoredOwnerWrite(loggedInInfo, demographicContact);
            requireContactCategory(demographicContact, DemographicContact.CATEGORY_PROFESSIONAL);
            if ((!demographic_no.isEmpty() && !demographic_no.equals(owner))
                    || contactId != positiveContactId(demographicContact.getContactId())) {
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
                    status.setRollbackOnly();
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

                ProfessionalContact savedContact = proContactDao.find(contactId);
                if (savedContact == null) return missingDirectoryContact(response);
                if (savedContact.isDeleted()) return unavailableDirectoryContact(request, response, true);
                String error = saveDirectoryContact(request, response, "pcontact.", contact, savedContact,
                        () -> contactDao.mergeActive(savedContact));
                if (error != null) return error;
                contactRole = savedContact.getSpecialty();
            }

            // Otherwise this is a new contact
        } else {

            if (DemographicContact.TYPE_PROFESSIONALSPECIALIST == contactType) {

                var professionalSpecialist = new ProfessionalSpecialist();
                var phones = DemographicContactCreator.specialistPhones(request, professionalSpecialist);
                var checked = phones.check();
                if (checked.refused()) return phones.refuse(checked, response);
                List<ProfessionalSpecialist> specialists = professionalSpecialistDao.findByReferralNo(StringUtils.trim(contact.getCpso()));

                if (specialists == null || specialists.isEmpty()) {
                    phones.save(checked, () -> {
                        DemographicContactCreator.copySpecialistDetails(loggedInInfo, contact, professionalSpecialist);
                        professionalSpecialistDao.persist(professionalSpecialist);
                    }, professionalSpecialist::getId);
                    contactId = professionalSpecialist.getId();
                    contact.setId(contactId);
                    request.setAttribute("specialistEditVersion",
                            io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion.of(professionalSpecialist));

                    logger.info("Saved a new Professional Specialist with id " + contactId);

                } else {
                    // A duplicate is a correction form, never a successful hand-off.
                    request.setAttribute("contactType", contactType);
                    request.setAttribute("existing_contact_found", DemographicContactCreator.buildContact(specialists.get(0)));
                    request.setAttribute("contact_submitted", contact);
                    request.setAttribute("specialties", contactSpecialtyDao.findAll());
                    return "pForm";
                }

            } else {

                ProfessionalContact row = new ProfessionalContact();
                String error = saveDirectoryContact(request, response,
                        "pcontact.", contact, row, () -> proContactDao.persist(row));
                if (error != null) return error;
                contactId = row.getId();
                contactType = DemographicContact.TYPE_CONTACT;

                logger.info("Saved a new Professional Contact with id " + contactId);
            }

            contactRole = contact.getSpecialty();

            // contact id of 0 indicates that this is a new contact
            // to be linked with a given Demographic number in the
            // DemographicContacts table (DemographicContacts.id)
            demographicContactId = "0";
        }

        // When a demographic number is provided and demographicContactId is set at 0: this NEW contact should be linked.
        // When a demographic number is provided and the demographicContactId is > 0: this demographicContact should be edited.
        if ((!demographic_no.isEmpty()) && (contactId > 0) && (!demographicContactId.isEmpty())) {

            if (demographicContact != null) {
                updateTeamRole(demographicContact, Integer.parseInt(demographic_no), contactId.toString(), contactRole);
            } else {
                demographicContact = linkContactToDemographic(contactId.toString(), 0, Integer.parseInt(demographic_no),
                        contactRole, Integer.toString(contactType), contact.getNote(), DemographicContact.CATEGORY_PROFESSIONAL,
                        null, null, Boolean.TRUE, Boolean.TRUE, loggedInInfo);
            }

            demographicContactId = demographicContact.getId() + "";

            logger.info("Linked a professional contact to the patient record");

            request.setAttribute("demographic_no", demographic_no);
            request.setAttribute("id", demographicContactId);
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

    private String saveDirectoryContact(HttpServletRequest request, HttpServletResponse response,
            String prefix, Contact bound, Contact row, Runnable write) {
        var phones = new PhoneColumnForm(request, "Contact", "demographic.contactForm.note");
        String label = "demographic.contactForm.";
        phones.add("residencePhone", prefix + "residencePhone", label + "resPhone", row.getResidencePhone(),
                row::setResidencePhone, () -> row.residencePhoneAsNumber().stored());
        phones.add("cellPhone", prefix + "cellPhone", label + "cellPhone", row.getCellPhone(),
                row::setCellPhone, () -> row.cellPhoneAsNumber().stored());
        phones.addWithExtension("workPhone", prefix + "workPhone", label + "workPhone", row.getWorkPhone(),
                row::setWorkPhone, row::storedWorkPhone,
                "workPhoneExtension", prefix + "workPhoneExtension", label + "ext",
                row.getWorkPhoneExtension(), row::setWorkPhoneExtension, row::getWorkPhoneExtension);
        phones.add("fax", prefix + "fax", label + "fax", row.getFax(), row::setFax, () -> row.faxAsNumber().stored());
        var checked = phones.check();
        if (checked.refused()) return phones.refuse(checked, response);
        try {
            phones.save(checked, () -> {
                // The phone alias writes residencePhone, and the professional organizationName alias writes firstName.
                BeanUtils.copyProperties(bound, row, "id", "deleted", "organizationName", "phone", "residencePhone",
                        "cellPhone", "workPhone", "workPhoneExtension", "fax");
                write.run();
            }, row::getId);
        } catch (org.springframework.dao.OptimisticLockingFailureException removed) {
            if (bound instanceof ProfessionalContact) throw removed;
            return unavailableDirectoryContact(request, response, false);
        }
        // The returned editor is bound to the submitted object, not the persisted copy.
        // Its next save must update this same directory row.
        bound.setId(row.getId());
        return null;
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

    /**
     * #---------------------------> HELPER METHODS #--------------------------->
     **/

    /*
     * Creates or updates a contact association owned by the supplied patient.
     * A zero association ID creates a row; a positive ID updates an owned row.
     * Existing rows retain their type. New rows use the supplied type or the model default.
     * Null sdm/ec values mean unselected; non-null values represent selected checkboxes.
     */
    private DemographicContact linkContactToDemographic(final String contactId, final Integer demographicContactId,
                                                                     final Integer demographic_no, final String role, final String type, final String note, final String category,
                                                                     final String sdm, final String ec, final Boolean consentToContact, final Boolean active, final LoggedInInfo loggedInInfo) {

        DemographicContact demographicContact;

        if (demographicContactId > 0) {
            demographicContact = requireOwnedContact(demographicContactId, demographic_no);
            requireContactCategory(demographicContact, category);
        } else {
            demographicContact = new DemographicContact();
            if (type != null) {
                demographicContact.setType(Integer.parseInt(type));
            }
        }

        demographicContact.setDemographicNo(demographic_no);
        demographicContact.setRole(role);

        demographicContact.setNote(note);
        demographicContact.setContactId(demographicContact.getType() == DemographicContact.TYPE_DEMOGRAPHIC
                ? Integer.toString(positiveContactId(contactId)) : contactId);

        demographicContact.setCategory(category);

        if (sdm != null) {
            demographicContact.setSdm("true");
        } else {
            demographicContact.setSdm("");
        }

        if (ec != null) {
            demographicContact.setEc("true");
        } else {
            demographicContact.setEc("");
        }

        demographicContact.setFacilityId(io.github.carlos_emr.carlos.utility.ClinicFacilityFallback.getDefaultFacilityId());
        demographicContact.setCreator(loggedInInfo.getLoggedInProviderNo());

        demographicContact.setConsentToContact(consentToContact);

        demographicContact.setActive(active);

        if (demographicContact.getId() == null) {
            demographicContactDao.persist(demographicContact);
        } else {
            demographicContactDao.merge(demographicContact);
        }

        return demographicContact;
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
