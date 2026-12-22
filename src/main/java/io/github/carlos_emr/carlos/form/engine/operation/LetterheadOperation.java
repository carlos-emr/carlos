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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Senders that a letter or requisition can carry: the clinic, its practitioners and its programs. The codes and the
 * preferences of a practitioner are those of the consultation request.
 */
@Component
class LetterheadOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "directory.letterhead@1").needsOpenForm("r")
            .option(ValueType.TEXTS, "kinds")
            .gives(ValueType.TEXT, "code", "kind", "name", "address", "city", "province", "postal", "fullAddress").givesNumber(ValueType.TEXT, "phone", "fax").rows();
    private static final String CLINIC = "clinic";
    private static final String PROVIDER = "provider";
    private static final String PROGRAM = "program";
    private static final String CLINIC_CODE = "-1";
    private static final List<String> PREFERENCES = List.of("rxAddress", "rxCity", "rxProvince", "rxPostal", "rxPhone", "faxnumber");

    private final ClinicDAO clinics;
    private final ProviderDao providers;
    private final UserPropertyDAO preferences;
    private final ProgramDao programs;

    LetterheadOperation(SecurityInfoManager security, ClinicDAO clinics, ProviderDao providers, UserPropertyDAO preferences, ProgramDao programs) {
        super(CONTRACT, security);
        this.clinics = clinics;
        this.providers = providers;
        this.preferences = preferences;
        this.programs = programs;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        var kinds = input.values().containsKey("kinds") ? input.texts("kinds") : List.of(CLINIC, PROVIDER, PROGRAM);
        var clinic = Objects.requireNonNullElseGet(clinics.getClinic(), Clinic::new);
        var rows = new ArrayList<Map<String, Object>>();
        if (kinds.contains(CLINIC)) {
            rows.add(row(CLINIC_CODE, CLINIC, clinic.getClinicName()).text("address", clinic.getClinicAddress()).text("city", clinic.getClinicCity())
                    .text("province", clinic.getClinicProvince()).text("postal", clinic.getClinicPostal()).text("fullAddress", line(clinic))
                    .text("phone", clinic.getClinicPhone()).text("fax", clinic.getClinicFax()).map());
        }
        if (kinds.contains(PROVIDER)) rows.addAll(providers(clinic));
        if (kinds.contains(PROGRAM) && CarlosProperties.getInstance().getBooleanProperty("consultation_program_letterhead_enabled", "true")) rows.addAll(programs(clinic));
        if (rows.stream().map(row -> row.get("code")).distinct().count() != rows.size()) throw new IllegalStateException("Two letterheads have the same code");
        return rows;
    }

    private List<Map<String, Object>> providers(Clinic clinic) {
        var active = providers.getActiveProviders().stream()
                .filter(one -> !CLINIC_CODE.equals(one.getProviderNo()) && (one.getFirstName() != null || one.getLastName() != null)).toList();
        if (active.isEmpty()) return List.of();
        var numbers = active.stream().map(Provider::getProviderNo).toList();
        var chosen = new HashMap<String, Map<String, String>>();
        for (var preference : PREFERENCES) {
            chosen.put(preference, preferences.getAllProperties(preference, numbers).stream().filter(one -> Row.blankToNull(one.getValue()) != null)
                    .collect(Collectors.toMap(UserProperty::getProviderNo, UserProperty::getValue, (first, _) -> first)));
        }
        return active.stream().map(one -> provider(one, clinic, name -> chosen.get(name).get(one.getProviderNo()))).toList();
    }

    private static Map<String, Object> provider(Provider one, Clinic clinic, UnaryOperator<String> preference) {
        var first = Objects.toString(one.getFirstName(), "");
        var row = row(one.getProviderNo(), PROVIDER, (first.contains("Dr.") ? first : "Dr. " + first) + " " + Objects.toString(one.getLastName(), ""))
                .text("phone", first(preference.apply("rxPhone"), one.getWorkPhone(), clinic.getClinicPhone()))
                .text("fax", first(preference.apply("faxnumber"), SxmlMisc.getXmlContent(one.getComments(), "xml_p_fax"), clinic.getClinicFax()));
        var address = preference.apply("rxAddress");
        if (address != null) {
            var parts = Stream.of("rxCity", "rxProvince", "rxPostal").map(preference).map(part -> Objects.toString(part, "")).toList();
            return row.text("address", address).text("city", parts.get(0)).text("province", parts.get(1)).text("postal", parts.get(2))
                    .text("fullAddress", line(address, parts.get(0), parts.get(1), parts.get(2))).map();
        }
        // The address of a user account is one text that names the town itself.
        var own = Row.blankToNull(one.getAddress());
        return row.text("address", own == null ? clinic.getClinicAddress() : own).text("city", clinic.getClinicCity()).text("province", clinic.getClinicProvince())
                .text("postal", clinic.getClinicPostal()).text("fullAddress", own == null ? line(clinic) : own).map();
    }

    private List<Map<String, Object>> programs(Clinic clinic) {
        return programs.getAllActivePrograms().stream().map(one -> {
            var own = Row.blankToNull(one.getAddress());
            var address = own == null ? line(clinic) : own;
            return row("prog_" + one.getId(), PROGRAM, one.getName()).text("address", address).text("fullAddress", address)
                    .text("phone", first(one.getPhone(), clinic.getClinicPhone())).text("fax", first(one.getFax(), clinic.getClinicFax())).map();
        }).toList();
    }

    private static Row row(String code, String kind, String name) {
        return new Row().text("code", code).text("kind", kind).text("name", name);
    }

    private static String line(Clinic clinic) {
        return line(clinic.getClinicAddress(), clinic.getClinicCity(), clinic.getClinicProvince(), clinic.getClinicPostal());
    }

    /** Spaced as on the letters that CARLOS prints. */
    private static String line(String address, String city, String province, String postal) {
        return (Objects.toString(address, "") + "  " + Objects.toString(city, "") + "   " + Objects.toString(province, "") + "  " + Objects.toString(postal, "")).strip();
    }

    private static String first(String... texts) {
        return Stream.of(texts).map(Row::blankToNull).filter(Objects::nonNull).findFirst().orElse(null);
    }
}
