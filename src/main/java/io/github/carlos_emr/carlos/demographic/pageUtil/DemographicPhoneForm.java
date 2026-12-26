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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValue;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;

/** The contact fields that the registration form and Master Record have in common. */
final class DemographicPhoneForm {
    static final String PREFERENCE = "phone_preference";
    static final Set<String> EXTRA_KEYS = Set.of("demo_cell", "hPhoneExt", "wPhoneExt", PREFERENCE);
    private static final String LABEL = "demographic.demographicaddrecordhtm.formPhone";
    static final Map<String, String> LABELS = Map.of("phone", LABEL + "Home", "phone2", LABEL + "Work",
            "demo_cell", LABEL + "Cell", "hPhoneExt", "web.record.details.homePhoneExt",
            "wPhoneExt", "web.record.details.workPhoneExt", PREFERENCE, "phone.preferred");

    private DemographicPhoneForm() {
    }

    /** What a new patient's home phone starts with. 905- is an Ontario area code, so no other province gets it. */
    static String clinicPrefix(CarlosProperties properties) {
        return properties.getProperty("phoneprefix", properties.isOntarioBillingRegion() ? "905-" : "");
    }

    static String notesLabel(HttpServletRequest request) {
        return LocaleUtils.getMessage(request, LABEL + "Comment");
    }

    static List<PhoneFormValue> values(HttpServletRequest request, String home, String work,
                                       Map<String, DemographicExt> extras) {
        return List.of(value(request, "phone", home, "hPhoneExt", shown(extras, "hPhoneExt"), "home"),
                value(request, "phone2", work, "wPhoneExt", shown(extras, "wPhoneExt"), "work"),
                value(request, "demo_cell", shown(extras, "demo_cell"), null, null, "cell"));
    }

    private static PhoneFormValue value(HttpServletRequest request, String name, String shown, String extName,
                                        String extShown, String preferred) {
        String table = name.equals("demo_cell") ? "demographicExt" : "demographic";
        String posted = request.getParameter(name);
        return new PhoneFormValue(PhoneFields.find(table, name).orElseThrow(), name, posted != null, shown,
                posted, extName, extShown, extName == null ? null : request.getParameter(extName), preferred,
                request.getParameter(preferred + "Preferred") != null);
    }

    private static String shown(Map<String, DemographicExt> extras, String key) {
        DemographicExt row = extras.get(key);
        return row == null ? null : row.storedValue();
    }

    /** The database's single-value index may equate keys that the editor must keep distinct. */
    static PhoneFormResult checkExtensionKeys(int patientNo, Map<String, DemographicExt> extras,
                                               PhoneFormResult result, DemographicExtDao dao) {
        if (result.refused()) return result;
        Map<String, String> conflicts = new LinkedHashMap<>();
        for (String key : List.of("hPhoneExt", "wPhoneExt", "demo_cell", PREFERENCE)) {
            boolean writes = PREFERENCE.equals(key) ? result.preferred() != null && !result.preferred().isEmpty()
                    : result.toStore().containsKey(key);
            if (!writes || extras.containsKey(key)) continue;
            DemographicExt existing = dao.getLatestDemographicExt(patientNo, key);
            if (existing != null && !key.equals(existing.getKey())) {
                conflicts.put(key, PREFERENCE.equals(key)
                        ? "phone.error.preferenceKeyConflict" : "phone.error.contactKeyConflict");
            }
        }
        return conflicts.isEmpty() ? result : new PhoneFormResult(Map.of(), conflicts, Map.of(), null, List.of());
    }

    static void applyNumbers(Demographic patient, Map<String, String> changes) {
        if (changes.containsKey("phone")) {
            patient.setPhone(changes.get("phone"));
        }
        if (changes.containsKey("phone2")) {
            patient.setPhone2(changes.get("phone2"));
        }
    }

    static String submittedPreference(HttpServletRequest request, PhoneFormResult result, String previous) {
        String preferred = result.preferred();
        String chosenNumber = switch (previous == null ? "" : previous) {
            case "home" -> "phone";
            case "work" -> "phone2";
            case "cell" -> "demo_cell";
            default -> "";
        };
        if (preferred == null || preferred.isEmpty()) {
            boolean clearedNumber = "".equals(result.toStore().get(chosenNumber));
            boolean submittedPreference = request.getParameter("phonePreferenceControls") != null
                    && !chosenNumber.isEmpty() && request.getParameter(chosenNumber) != null
                    && request.getParameter(previous + "Preferred") == null;
            // Disabled controls are omitted. Unchecking the previous editable number clears it
            // even when another phone is disabled.
            preferred = clearedNumber || submittedPreference ? "" : null;
        }
        return preferred;
    }

    /** Caller holds the chart transaction. Existing rows supply both their native values and physical keys. */
    static void saveExtrasAndOriginals(HttpServletRequest request, Demographic patient, String providerNo,
                                       Map<String, DemographicExt> extras, PhoneFormResult result,
                                       DemographicExtDao dao) {
        Map<String, String> changes = new LinkedHashMap<>();
        for (String key : List.of("hPhoneExt", "wPhoneExt", "demo_cell")) {
            if (result.toStore().containsKey(key)) {
                changes.put(key, result.toStore().get(key));
            }
        }
        String previous = shown(extras, PREFERENCE);
        String preferred = submittedPreference(request, result, previous);
        if (preferred != null && !preferred.equals(previous == null ? "" : previous)) {
            changes.put(PREFERENCE, preferred);
        }
        for (var entry : changes.entrySet()) {
            DemographicExt row = extras.get(entry.getKey());
            if (row == null) {
                row = new DemographicExt(providerNo, patient.getDemographicNo(), entry.getKey(), entry.getValue());
                extras.put(entry.getKey(), row);
            } else {
                row.setProviderNo(providerNo);
                row.setValue(entry.getValue());
            }
            dao.saveEntity(row);
        }

        for (PhoneOriginalRow fix : result.serverFixes()) {
            String rowKey;
            String after;
            if (fix.table().equals("demographic")) {
                rowKey = patient.getDemographicNo().toString();
                after = fix.field().equals("phone") ? patient.phoneAsNumber().stored() : patient.phone2AsNumber().stored();
            } else {
                DemographicExt row = extras.get(fix.field());
                rowKey = row.getId().toString();
                after = row.storedValue();
            }
            var original = new PhoneOriginalRow(fix.runId(), fix.route(), fix.kind(), fix.table(), fix.field(),
                    rowKey, fix.before(), after, fix.fix(), fix.detailJson());
            SpringUtils.getBean(PhoneOriginalDao.class).save(List.of(original), rowKey);
        }
    }
}
