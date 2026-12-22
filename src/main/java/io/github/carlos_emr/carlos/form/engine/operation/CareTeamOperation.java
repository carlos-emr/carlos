/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Members of the patient's care team who have a given role, the one added last first. When the team names nobody, labels in
 * the note of the chart can be read instead, as in "Role: name, P: phone, F: fax".
 */
@Component
class CareTeamOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "careTeam.member@1").needs("_demographic", "r")
            .fixed(ValueType.TEXT, "role").option(ValueType.TEXT, "noteName", "notePhone", "noteFax")
            .gives(ValueType.TEXT, "name", "source").givesNumber(ValueType.TEXT, "phone", "fax").rows();

    private final DemographicContactDao team;
    private final ContactSpecialtyDao roles;
    private final ProviderDao providers;
    private final ProfessionalSpecialistDao specialists;
    private final ProfessionalContactDao contacts;
    private final DemographicCustDao notes;

    CareTeamOperation(SecurityInfoManager security, DemographicContactDao team, ContactSpecialtyDao roles, ProviderDao providers, ProfessionalSpecialistDao specialists,
                      ProfessionalContactDao contacts, DemographicCustDao notes) {
        super(CONTRACT, security);
        this.team = team;
        this.roles = roles;
        this.providers = providers;
        this.specialists = specialists;
        this.contacts = contacts;
        this.notes = notes;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var role = input.needed("role");
        var members = team.findByDemographicNoAndCategory(context.demographicNo(), DemographicContact.CATEGORY_PROFESSIONAL);
        // The role is the name of a specialty or its number in the list of the site.
        var names = members.stream().allMatch(member -> number(member.getRole()) == null) ? Map.<Integer, String>of()
                : roles.findAll().stream().collect(Collectors.toMap(ContactSpecialty::getId, one -> Objects.toString(one.getSpecialty(), "")));
        var found = members.stream()
                .filter(member -> role.equalsIgnoreCase(number(member.getRole()) == null ? Row.blankToNull(member.getRole()) : names.get(number(member.getRole()))))
                .sorted(Comparator.comparing(DemographicContact::getId).reversed()).map(this::row).filter(row -> row.containsKey("name")).toList();
        return found.isEmpty() && input.text("noteName") != null ? fromNote(context, input) : found;
    }

    /** The number of a member means something different for each kind of member. */
    private Map<String, Object> row(DemographicContact member) {
        var id = number(member.getContactId());
        var row = new Row().text("source", "team");
        switch (member.getType()) {
            case DemographicContact.TYPE_PROVIDER -> {
                var one = member.getContactId() == null ? null : providers.getProvider(member.getContactId().strip());
                if (one != null) row.text("name", ChartFacts.named(one.getLastName(), one.getFirstName())).text("phone", one.getWorkPhone()).text("fax", SxmlMisc.getXmlContent(one.getComments(), "xml_p_fax"));
            }
            case DemographicContact.TYPE_PROFESSIONALSPECIALIST -> {
                var one = id == null ? null : specialists.find(id);
                if (one != null) row.text("name", ChartFacts.named(one.getLastName(), one.getFirstName())).text("phone", one.getPhoneNumber()).text("fax", one.getFaxNumber());
            }
            case DemographicContact.TYPE_CONTACT -> {
                var one = id == null ? null : contacts.find(id);
                if (one != null) row.text("name", ChartFacts.named(one.getLastName(), one.getFirstName())).text("phone", one.getWorkPhone()).text("fax", one.getFax());
            }
            default -> { }
        }
        return row.map();
    }

    private static Integer number(String text) {
        return text != null && text.strip().matches("\\d{1,9}") ? Integer.valueOf(text.strip()) : null;
    }

    private List<Map<String, Object>> fromNote(OperationContext context, Input input) {
        var note = notes.findAllByDemographicNumber(context.demographicNo()).stream().map(one -> Objects.toString(one.getNotes(), "")).findFirst().orElse("");
        var row = new Row();
        for (var line : note.replaceAll("</?unotes>", "").split("\\R")) {
            // The numbers of a line belong to the person named before them. After any other label they are somebody else's.
            boolean belongs = false;
            for (var part : line.split(",")) {
                var pair = part.split(":", 2);
                if (pair.length < 2) continue;
                if (isLabel(pair[0], input.text("noteName"))) {
                    row = new Row().text("name", pair[1]);
                    belongs = true;
                } else if (isLabel(pair[0], input.text("notePhone"))) {
                    if (belongs) row.text("phone", pair[1]);
                } else if (isLabel(pair[0], input.text("noteFax"))) {
                    if (belongs) row.text("fax", pair[1]);
                } else belongs = false;
            }
        }
        return row.map().containsKey("name") ? List.of(row.text("source", "note").map()) : List.of();
    }

    /** Only letters and digits count. */
    private static boolean isLabel(String written, String label) {
        return label != null && written.replaceAll("\\W", "").equalsIgnoreCase(label.replaceAll("\\W", ""));
    }
}
