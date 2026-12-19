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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeOrderWorkflow.text;

/** Authorized letterhead choices. The browser can choose a code, never submit an address for that code. */
final class NativeLetterheads {
    static final String FIELD = "letterhead";
    private static final String DEFAULT_CLINIC = "-1";

    private NativeLetterheads() {}

    record Entry(String code, String label, Map<String, String> details) {
        Entry(String code, String label, String clinic, String address, String city, String postal) {
            this(code, label, Map.of("clinicName", clinic, "clinicAddress", address, "clinicCity", city, "clinicPC", postal));
        }
        Entry {
            details = Map.copyOf(details);
            if (code == null || code.isBlank() || label == null || !details.keySet().equals(
                    java.util.Set.of("clinicName", "clinicAddress", "clinicCity", "clinicPC"))) {
                throw new IllegalArgumentException("Invalid letterhead");
            }
        }
        @Override public String toString() { return "Entry[redacted]"; }
    }

    static List<Entry> load() {
        var clinic = SpringUtils.getBean(ClinicDAO.class).getClinic();
        var name = text(clinic.getClinicName());
        var address = text(clinic.getClinicAddress());
        var city = text(clinic.getClinicCity());
        var province = text(clinic.getClinicProvince());
        var postal = text(clinic.getClinicPostal());
        var entries = new ArrayList<Entry>();
        entries.add(new Entry(DEFAULT_CLINIC, name, name, address, (city + " " + province).strip(), postal));
        for (var provider : new RxProviderData().getAllProviders()) {
            if (DEFAULT_CLINIC.equals(provider.getProviderNo())
                    || provider.getFirstName() == null && provider.getSurname() == null) continue;
            entries.add(new Entry(provider.getProviderNo(),
                    (text(provider.getFirstName()) + " " + text(provider.getSurname())).strip(), "",
                    text(provider.getClinicAddress()),
                    (text(provider.getClinicCity()) + " " + text(provider.getClinicProvince())).strip(),
                    text(provider.getClinicPostal())));
        }
        if (CarlosProperties.getInstance().getBooleanProperty("consultation_program_letterhead_enabled", "true")) {
            var fallback = (address + "  " + city + "   " + province + "  " + postal).strip();
            for (var program : SpringUtils.getBean(ProgramDao.class).getAllActivePrograms()) {
                var location = text(program.getAddress()).strip();
                entries.add(new Entry("prog_" + program.getId(), text(program.getName()), "",
                        location.isEmpty() ? fallback : location, "", ""));
            }
        }
        var seen = new HashSet<String>();
        if (entries.stream().anyMatch(entry -> !seen.add(entry.code()))) {
            throw new IllegalStateException("Ambiguous letterhead");
        }
        return List.copyOf(entries);
    }

    static void fingerprint(Map<String, String> metadata, List<Entry> entries) {
        for (var entry : entries) {
            var prefix = "letterhead." + entry.code() + ".";
            metadata.put(prefix + "label", entry.label());
            entry.details().forEach((key, value) -> metadata.put(prefix + key, value));
        }
    }

    static void apply(Map<String, String> candidate, List<Entry> choices, String code) {
        var selected = choices.stream().filter(item -> item.code().equals(code)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unavailable letterhead"));
        candidate.putAll(selected.details());
        candidate.put(FIELD, code);
    }
}
