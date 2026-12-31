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

import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValue;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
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

    static List<PhoneFormValue> values(PatientFormFields fields, String home, String work,
                                       Map<String, DemographicExt> extras) {
        return List.of(value(fields, "phone", home, "hPhoneExt", shown(extras, "hPhoneExt"), "home"),
                value(fields, "phone2", work, "wPhoneExt", shown(extras, "wPhoneExt"), "work"),
                value(fields, "demo_cell", shown(extras, "demo_cell"), null, null, "cell"));
    }

    private static PhoneFormValue value(PatientFormFields fields, String name, String shown, String extName,
                                        String extShown, String preferred) {
        String table = name.equals("demo_cell") ? "demographicExt" : "demographic";
        String posted = fields.text(name);
        return new PhoneFormValue(PhoneFields.find(table, name).orElseThrow(), name, posted != null, shown,
                posted, extName, extShown, extName == null ? null : fields.text(extName), preferred,
                fields.text(preferred + "Preferred") != null);
    }

    private static String shown(Map<String, DemographicExt> extras, String key) {
        DemographicExt row = extras.get(key);
        return row == null ? null : row.storedValue();
    }

    static void applyNumbers(Demographic patient, Map<String, String> changes) {
        if (changes.containsKey("phone")) {
            patient.setPhone(changes.get("phone"));
        }
        if (changes.containsKey("phone2")) {
            patient.setPhone2(changes.get("phone2"));
        }
    }

    /** The preferred number after this form, empty for none, or {@code null} if the form leaves it as it is. */
    static String submittedPreference(PatientFormFields fields, PhoneFormResult result, String previous) {
        String preferred = result.preferred();
        String chosenNumber = switch (previous == null ? "" : previous) {
            case "home" -> "phone";
            case "work" -> "phone2";
            case "cell" -> "demo_cell";
            default -> "";
        };
        if (preferred == null || preferred.isEmpty()) {
            boolean clearedNumber = "".equals(result.toStore().get(chosenNumber));
            boolean submittedPreference = fields.text("phonePreferenceControls") != null
                    && !chosenNumber.isEmpty() && fields.text(chosenNumber) != null
                    && fields.text(previous + "Preferred") == null;
            // Disabled controls are omitted. Unchecking the previous editable number clears it
            // even when another phone is disabled.
            preferred = clearedNumber || submittedPreference ? "" : null;
        }
        return preferred;
    }
}
