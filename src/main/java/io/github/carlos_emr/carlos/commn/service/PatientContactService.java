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
 * Modifications by CARLOS Contributors, 2026: rewritten from Contact2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ClinicFacilityFallback;
import io.github.carlos_emr.carlos.utility.ContactIds;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The contacts of a patient: the people the patient named ({@code personal}), and the health care team
 * ({@code professional}). A contact is a link from the patient's record to another patient, to a provider of the clinic,
 * or to an entry of the contact directory.
 */
@Service
public class PatientContactService {

    private static final String UNKNOWN = "Unknown";

    /**
     * A contact as the user entered it.
     *
     * @param id        the stored link, 0 for a new one
     * @param type      what a new link leads to; {@code null} for a stored link, which keeps its type
     * @param contactId the patient, the provider or the directory entry
     * @param role      {@code null} leaves the role of a stored link as it is
     * @param sdm       substitute decision maker
     * @param ec        emergency contact
     * @param consent   whether the contact may be called, {@code null} when that is not known
     */
    public record Entry(int id, Integer type, String contactId, String role, String note, boolean sdm, boolean ec,
                        Boolean consent, boolean active) {

        private Entry withRole(String otherRole) {
            return new Entry(id, type, contactId, otherRole, note, sdm, ec, consent, active);
        }

        private boolean matches(DemographicContact link) {
            return contactId.equals(link.getContactId())
                    && StringUtils.defaultString(role).equals(StringUtils.defaultString(link.getRole()))
                    && withPlainLineEnds(note).equals(withPlainLineEnds(link.getNote()))
                    && sdm == isSet(link.getSdm()) && ec == isSet(link.getEc())
                    && Objects.equals(consent, link.getConsentToContact()) && active == link.isActive();
        }

        private static boolean isSet(String flag) {
            return "true".equals(flag);
        }

        private static String withPlainLineEnds(String text) {
            return StringUtils.replace(StringUtils.defaultString(text), "\r\n", "\n");
        }
    }

    /** A checked entry with the link that it changes, and the role of the patient if the other record gets a link too. */
    private record Change(DemographicContact link, Entry entry, String roleOfPatient) { }

    private final DemographicContactDao linkDao;
    private final DemographicDao patientDao;
    private final ContactDao contactDao;
    private final ProviderDao providerDao;
    private final ProfessionalSpecialistDao specialistDao;
    private final SecurityInfoManager security;

    public PatientContactService(DemographicContactDao linkDao, DemographicDao patientDao, ContactDao contactDao,
            ProviderDao providerDao, ProfessionalSpecialistDao specialistDao, SecurityInfoManager security) {
        this.linkDao = linkDao;
        this.patientDao = patientDao;
        this.contactDao = contactDao;
        this.providerDao = providerDao;
        this.specialistDao = specialistDao;
        this.security = security;
    }

    /**
     * One list of the patient's contacts, with their names.
     *
     * @param category {@link DemographicContact#CATEGORY_PERSONAL} or {@link DemographicContact#CATEGORY_PROFESSIONAL}
     */
    public List<DemographicContact> contacts(LoggedInInfo user, int patient, String category) {
        List<DemographicContact> links = linkDao.findByDemographicNoAndCategory(patient, category);
        links.forEach(link -> link.setContactName(name(user, link)));
        return links;
    }

    private String name(LoggedInInfo user, DemographicContact link) {
        Integer id = ContactIds.numeric(link.getContactId());
        return switch (link.getType()) {
            case DemographicContact.TYPE_DEMOGRAPHIC -> patientName(user, link);
            case DemographicContact.TYPE_PROVIDER -> {
                Provider provider = providerDao.getProvider(link.getContactId());
                yield provider == null ? UNKNOWN : provider.getFormattedName();
            }
            case DemographicContact.TYPE_CONTACT -> {
                Contact contact = id == null ? null : contactDao.find(id.intValue());
                yield contact == null ? UNKNOWN : contact.getFormattedName();
            }
            case DemographicContact.TYPE_PROFESSIONALSPECIALIST -> {
                ProfessionalSpecialist specialist = id == null ? null : specialistDao.find(id.intValue());
                yield specialist == null ? UNKNOWN : specialist.getFormattedName();
            }
            default -> UNKNOWN;
        };
    }

    /** The name of a patient whose record the user may not open stays empty. */
    private String patientName(LoggedInInfo user, DemographicContact link) {
        int related;
        try {
            related = positive(link.getContactId());
            requireRecord(user, related, SecurityInfoManager.READ);
        } catch (SecurityException | NumberFormatException _) {
            return "";
        }
        Demographic patient = patientDao.getClientByDemographicNo(related);
        return patient == null ? "" : patient.getFormattedName();
    }

    /**
     * Saves both lists as the user left them. Everything is checked before the first change.
     *
     * @param removed links to remove; 0 stands for a row that was never saved
     * @throws SecurityException        when a link is not of this patient, or the user has no right to the record of
     *                                  another patient whom a changed link names
     * @throws IllegalArgumentException for a contact that its list cannot hold
     */
    @Transactional
    public void saveLists(LoggedInInfo user, int patient, List<Entry> personal, List<Entry> professional,
            List<Integer> removed) {
        // Colleagues save the same record. Nothing is read before their changes are complete.
        patientDao.lockForMerge(patient);
        List<Change> changes = new ArrayList<>();
        changes.addAll(check(user, patient, DemographicContact.CATEGORY_PERSONAL, personal));
        changes.addAll(check(user, patient, DemographicContact.CATEGORY_PROFESSIONAL, professional));
        List<DemographicContact> removals = removed.stream().filter(id -> id != 0).map(id -> owned(patient, id)).toList();

        changes.forEach(change -> save(user, change));
        removals.forEach(this::archive);
    }

    private List<Change> check(LoggedInInfo user, int patient, String category, List<Entry> entries) {
        List<Change> changes = new ArrayList<>();
        for (Entry entered : entries) {
            boolean stored = entered.id() != 0;
            DemographicContact link = stored ? owned(patient, entered.id(), category)
                    : newLink(patient, category, entered.type());
            Entry entry = entered.role() == null ? entered.withRole(link.getRole()) : entered;
            // The form sends every row. An unchanged one needs no right to the record of the patient it names.
            if (stored && !link.isDeleted() && entry.matches(link)) continue;
            if (stored) requireRelatedRecord(user, link);
            changes.add(new Change(link, entry, checkContact(user, link, entry)));
        }
        return changes;
    }

    /** Checks whom the link shall lead to, and returns the role that the patient gets in the record of that person. */
    private String checkContact(LoggedInInfo user, DemographicContact link, Entry entry) {
        // The number of a provider can be any text.
        if (link.getType() == DemographicContact.TYPE_PROVIDER) return null;
        int contact = positive(entry.contactId());
        if (link.getType() != DemographicContact.TYPE_DEMOGRAPHIC) return null;

        requireRecord(user, contact, SecurityInfoManager.READ);
        if (!DemographicContact.CATEGORY_PERSONAL.equals(link.getCategory())
                || !linkDao.findPersonalPatientLinks(contact, link.getDemographicNo()).isEmpty()) {
            return null;
        }
        String roleOfPatient = roleOfPatient(entry.role(), link.getDemographicNo());
        if (roleOfPatient != null) requireRecord(user, contact, SecurityInfoManager.WRITE);
        return roleOfPatient;
    }

    private void save(LoggedInInfo user, Change change) {
        Entry entry = change.entry();
        write(user, change.link(), entry);
        if (change.roleOfPatient() == null) return;

        int patient = change.link().getDemographicNo();
        int related = positive(entry.contactId());
        // Asked again, because the list can name the same person twice.
        if (linkDao.findPersonalPatientLinks(related, patient).isEmpty()) {
            // The link back makes nobody a decision maker or an emergency contact of the other patient.
            write(user, newLink(related, DemographicContact.CATEGORY_PERSONAL, DemographicContact.TYPE_DEMOGRAPHIC),
                    new Entry(0, DemographicContact.TYPE_DEMOGRAPHIC, Integer.toString(patient), change.roleOfPatient(),
                            entry.note(), false, false, entry.consent(), entry.active()));
        }
    }

    private void write(LoggedInInfo user, DemographicContact link, Entry entry) {
        link.setContactId(link.getType() == DemographicContact.TYPE_DEMOGRAPHIC
                ? Integer.toString(positive(entry.contactId())) : entry.contactId());
        link.setRole(entry.role());
        link.setNote(entry.note());
        link.setSdm(entry.sdm() ? "true" : "");
        link.setEc(entry.ec() ? "true" : "");
        link.setConsentToContact(entry.consent());
        link.setActive(entry.active());
        link.setFacilityId(ClinicFacilityFallback.getDefaultFacilityId());
        link.setCreator(user.getLoggedInProviderNo());
        if (link.getId() == null) {
            linkDao.persist(link);
        } else {
            linkDao.merge(link);
        }
    }

    /** Adds a member to the health care team, unless the member is on it already with the same role. */
    @Transactional
    public void addTeamMember(LoggedInInfo user, int patient, int type, String contactId, String role) {
        DemographicContact member = newLink(patient, DemographicContact.CATEGORY_PROFESSIONAL, type);
        if (type != DemographicContact.TYPE_PROVIDER) positive(contactId);

        // A page whose answer was lost sends the request again. The lock lets the second request see the first.
        patientDao.lockForMerge(patient);
        boolean present = linkDao.findByDemographicNoAndCategory(patient, DemographicContact.CATEGORY_PROFESSIONAL)
                .stream().anyMatch(other -> other.isActive() && other.getType() == type
                        && sameContact(type, contactId, other.getContactId())
                        && comparable(role).equals(comparable(other.getRole())));
        if (!present) write(user, member, new Entry(0, type, contactId, role, null, false, false, true, true));
    }

    /**
     * Changes the role of a team member. The consent, the note and the other values of the link stay as they are.
     *
     * @throws OptimisticLockingFailureException when the member was removed or is another contact
     */
    @Transactional
    public void changeTeamRole(LoggedInInfo user, int patient, int id, String contactId, String role) {
        DemographicContact member = owned(patient, id, DemographicContact.CATEGORY_PROFESSIONAL);
        requireRelatedRecord(user, member);
        if (!sameContact(member.getType(), contactId, member.getContactId())) {
            throw new OptimisticLockingFailureException("The team member is another contact");
        }
        linkDao.updateTeamRole(id, patient, member.getContactId(), member.getType(), role);
        // The page looks for the member by the id that it sent.
        member.setContactId(contactId);
    }

    /** Removes a contact from the patient's record. The person it leads to is not changed, and needs no right. */
    @Transactional
    public void remove(int patient, int id) {
        archive(owned(patient, id));
    }

    private void archive(DemographicContact link) {
        link.setDeleted(true);
        linkDao.merge(link);
    }

    /**
     * The team member whose directory entry the user wants to edit.
     *
     * @throws SecurityException when there is no such member, or the user may not change the patient's record
     */
    public DemographicContact teamMember(LoggedInInfo user, int id) {
        DemographicContact member = linkDao.find(id);
        // An unknown member is refused like one of a closed record, so the answer does not tell which ids exist.
        if (member == null || member.getDemographicNo() <= 0) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        requireRecord(user, member.getDemographicNo(), SecurityInfoManager.WRITE);
        requireCategory(member, DemographicContact.CATEGORY_PROFESSIONAL);
        return member;
    }

    /**
     * The team member whose directory entry the user saves.
     *
     * @param contactId the entry
     * @throws OptimisticLockingFailureException when the member was removed
     * @throws SecurityException also when the member is another contact
     */
    public DemographicContact teamMember(LoggedInInfo user, int id, Integer contactId) {
        DemographicContact member = teamMember(user, id);
        if (member.isDeleted()) throw new OptimisticLockingFailureException("The team member was removed");
        if (contactId == null || !contactId.equals(ContactIds.numeric(member.getContactId()))) {
            throw new SecurityException("Contact association does not match the stored contact");
        }
        return member;
    }

    private DemographicContact owned(int patient, int id, String category) {
        DemographicContact link = owned(patient, id);
        requireCategory(link, category);
        return link;
    }

    private DemographicContact owned(int patient, int id) {
        DemographicContact link = linkDao.findForUpdate(id);
        if (link == null || link.getDemographicNo() != patient) {
            throw new SecurityException("Contact association does not belong to the requested patient");
        }
        return link;
    }

    private static void requireCategory(DemographicContact link, String category) {
        if (!category.equals(link.getCategory())) {
            throw new SecurityException("Contact association category does not match");
        }
    }

    private void requireRelatedRecord(LoggedInInfo user, DemographicContact link) {
        if (link.getType() == DemographicContact.TYPE_DEMOGRAPHIC) {
            requireRecord(user, positive(link.getContactId()), SecurityInfoManager.READ);
        }
    }

    private void requireRecord(LoggedInInfo user, int patient, String right) {
        PatientRecordAccess.require(security, user, Integer.toString(patient), "_demographic", right);
    }

    private static DemographicContact newLink(int patient, String category, int type) {
        boolean fits = type == DemographicContact.TYPE_CONTACT
                || (DemographicContact.CATEGORY_PERSONAL.equals(category) ? type == DemographicContact.TYPE_DEMOGRAPHIC
                : type == DemographicContact.TYPE_PROVIDER || type == DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        if (!fits) throw new IllegalArgumentException("Contact type is not supported in this category");
        DemographicContact link = new DemographicContact();
        link.setDemographicNo(patient);
        link.setCategory(category);
        link.setType(type);
        return link;
    }

    /** Some ids of directory entries are stored with leading zeros. The number of a provider is a text. */
    private static boolean sameContact(int type, String contactId, String storedId) {
        if (contactId.equals(storedId)) return true;
        Integer id = ContactIds.numeric(contactId);
        return type != DemographicContact.TYPE_PROVIDER && id != null && id.equals(ContactIds.numeric(storedId));
    }

    private static String comparable(String role) {
        return StringUtils.trimToEmpty(role).toLowerCase(Locale.ROOT);
    }

    private static int positive(String contactId) {
        int id = Integer.parseInt(contactId);
        if (id <= 0) throw new NumberFormatException("Invalid contact identifier");
        return id;
    }

    private String roleOfPatient(String roleOfContact, int patient) {
        return switch (StringUtils.defaultString(roleOfContact)) {
            case "Mother", "Father", "Parent" -> bySex(patient, "Son", "Daughter");
            case "Son", "Daughter" -> bySex(patient, "Father", "Mother");
            case "Brother", "Sister" -> bySex(patient, "Brother", "Sister");
            case "Wife" -> "Husband";
            case "Husband" -> "Wife";
            case "Partner" -> "Partner";
            default -> null;
        };
    }

    /** No role is guessed for a patient whose sex is not known. */
    // FindSecBugs IMPROPER_UNICODE: "M" and "F" are codes of the patient record, not an identity or a right.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "M and F are codes of the patient record, not an identity or a right")
    private String bySex(int patient, String maleRole, String femaleRole) {
        Demographic record = patientDao.getDemographicById(patient);
        if (record == null) return null;
        if ("M".equalsIgnoreCase(record.getSex())) return maleRole;
        return "F".equalsIgnoreCase(record.getSex()) ? femaleRole : null;
    }
}
