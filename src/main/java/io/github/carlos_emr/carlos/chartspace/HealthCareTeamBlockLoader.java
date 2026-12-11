/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The ChartSpace Health Care Team box (#4349): the patient's active professional contacts, as the
 * legacy box lists them ({@code EctDisplayContacts2Action}): personal contacts are left out. A row
 * is the name, specialty and work phone, starred when the patient has not consented to contact;
 * the tooltip says the consent. A row opens the contact's editor, as on the legacy box (an internal
 * provider has none). Like the legacy box it has no privilege of its own beyond the chart's; the
 * shared endpoint has already checked {@code _eChart} and {@code _demographic} read.
 *
 * @since 2026-12-03
 */
@Service
public class HealthCareTeamBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "careTeam";

    private final DemographicContactDao demographicContacts;
    private final ContactDao contacts;
    private final ProviderDao providers;
    private final ProfessionalSpecialistDao specialists;
    private final SecurityInfoManager securityInfoManager;

    @Autowired
    public HealthCareTeamBlockLoader(DemographicContactDao demographicContacts, ContactDao contacts, ProviderDao providers,
                                     ProfessionalSpecialistDao specialists, SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
        this.demographicContacts = demographicContacts;
        this.contacts = contacts;
        this.providers = providers;
        this.specialists = specialists;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        // The patient's contacts are part of their demographic record: the box checks it for the
        // patient itself, beyond the endpoint's checks and the legacy navbar gate.
        if (!securityInfoManager.hasPrivilege(info, "_demographic", SecurityInfoManager.READ, String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        // The legacy box switches its links on this flag (default on): the health care team editor.
        boolean careTeam = !"false".equalsIgnoreCase(
                CarlosProperties.getInstance().getProperty("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM", "true").trim());
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (DemographicContact contact : demographicContacts.findActiveByDemographicNo(demographicNo)) {
            if (DemographicContact.CATEGORY_PERSONAL.equals(contact.getCategory())) {
                continue;
            }
            rows.add(row(contact, careTeam));
        }
        return RowBlockDto.of(rows);
    }

    private RowBlockDto.Row row(DemographicContact contact, boolean careTeam) {
        String name = "N/A";
        String specialty = "";
        String phone = "";
        Integer contactId = parse(contact.getContactId());
        if (contact.getType() == DemographicContact.TYPE_CONTACT && contactId != null) {
            Contact c = contacts.find(contactId.intValue());
            if (c != null) {
                name = c.getLastName() + "," + c.getFirstName();
                phone = c.getWorkPhone();
            }
        } else if (contact.getType() == DemographicContact.TYPE_PROVIDER) {
            Provider p = providers.getProvider(contact.getContactId());
            if (p != null) {
                name = p.getFormattedName();
                specialty = p.getSpecialty();
                phone = p.getWorkPhone();
            }
        } else if (contact.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST && contactId != null) {
            ProfessionalSpecialist p = specialists.find(contactId.intValue());
            if (p != null) {
                name = p.getFormattedName();
                specialty = p.getSpecialtyType();
                phone = p.getPhoneNumber();
            }
        }
        StringBuilder title = new StringBuilder(contact.isConsentToContact() ? "" : "* ").append(name);
        for (String part : new String[]{specialty, phone}) {
            if (part != null && !part.isBlank()) {
                title.append("  ").append(part.strip());
            }
        }
        String consent = contact.getConsentToContact() == null ? "Consent unknown"
                : contact.isConsentToContact() ? "Ok to contact" : "Do not contact";
        String hint = String.join(" ", name, specialty == null ? "" : specialty, phone == null ? "" : phone, consent)
                .replaceAll("\\s+", " ").strip();
        return new RowBlockDto.Row(title.toString(), "", "", hint, path(contact, careTeam), List.of());
    }

    /** The legacy box's editor for the contact; an internal provider is edited from the provider menu. */
    static String path(DemographicContact contact, boolean careTeam) {
        int type = contact.getType();
        if (type == DemographicContact.TYPE_PROVIDER) {
            return "";
        }
        if (careTeam) {
            return contact.getId() == null ? "" : "/demographic/Contact?method=editHealthCareTeam&contactId=" + contact.getId()
                    + "&role=" + URLEncoder.encode(contact.getRole() == null ? "" : contact.getRole(), StandardCharsets.UTF_8);
        }
        Integer id = parse(contact.getContactId());
        if (id == null) {
            return "";
        }
        return type == DemographicContact.TYPE_CONTACT ? "/demographic/Contact?method=editProContact&pcontact.id=" + id
                : type == DemographicContact.TYPE_PROFESSIONALSPECIALIST ? "/encounter/EditSpecialists?specId=" + id : "";
    }

    private static Integer parse(String id) {
        try {
            return id == null ? null : Integer.valueOf(id.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
