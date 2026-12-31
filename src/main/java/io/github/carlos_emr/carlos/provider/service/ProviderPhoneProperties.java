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
package io.github.carlos_emr.carlos.provider.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import io.github.carlos_emr.carlos.appointment.AppointmentCardContact;
import io.github.carlos_emr.carlos.appointment.AppointmentCardContact.Field;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneFormValue;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import org.apache.commons.lang3.StringUtils;

/**
 * Checks and stores the contact properties displayed on one provider preference form. One object serves one save, in the
 * transaction of the service that has made it.
 */
final class ProviderPhoneProperties {
    private final UserPropertyDAO dao;
    private final PhoneOriginalDao originals;
    private final String provider;
    private final List<PhoneFormValue> fields = new ArrayList<>();
    private final Map<String, UserProperty> rows = new LinkedHashMap<>();
    private final Map<String, String> labels = new LinkedHashMap<>();

    ProviderPhoneProperties(UserPropertyDAO dao, PhoneOriginalDao originals, String provider) {
        this.dao = dao;
        this.originals = originals;
        this.provider = provider;
    }

    void add(String key, String posted) {
        if (posted == null) return;
        UserProperty row = dao.getProp(provider, key);
        // The bulk display map distinguishes contact keys from similarly named settings.
        if (row != null && !key.equals(row.getName())) row = null;
        rows.put(key, row);
        Field card = cardField(key);
        String shown = row == null ? null : row.getValue();
        if (card != null && StringUtils.isBlank(shown)) {
            shown = AppointmentCardContact.shownValue(dao, provider, card);
        }
        String label = switch (key) {
            case "rxPhone" -> "provider.providerpreference.label.phoneNumber";
            case "appointmentCardPhone" -> "provider.appointmentCardPrefs.labelPhone";
            case "appointmentCardFax" -> "provider.appointmentCardPrefs.labelFax";
            default -> "provider.providerpreference.label.faxNumber";
        };
        labels.put(key, label);
        fields.add(new PhoneFormValue(PhoneFields.find("property", key).orElseThrow(), key, true, shown,
                posted, null, null, null, null, false));
    }

    private static Field cardField(String key) {
        return switch (key) {
            case "appointmentCardPhone" -> Field.PHONE;
            case "appointmentCardFax" -> Field.FAX;
            default -> null;
        };
    }

    PhoneFormResult check() {
        return PhoneFormValidator.check(fields, PhoneRoute.FORM, null);
    }

    /** @return the text key of each field that was added, for the page that shows what was refused */
    Map<String, String> labels() {
        return Map.copyOf(labels);
    }

    void save(PhoneFormResult result) {
        if (result.refused()) throw new IllegalArgumentException("Provider contact values were refused");
        result.toStore().forEach((key, value) -> save(key, value, result.serverFixes()));
    }

    private void save(String key, String value, List<PhoneOriginalRow> fixes) {
        Field card = cardField(key);
        if (card != null) updateFallback(card, value);
        UserProperty row = rows.get(key);
        if (row == null) {
            // An appointment-card clear already suppressed its legacy fallback above.
            if (value.isEmpty() && fixes.stream().noneMatch(fix -> fix.field().equals(key))) {
                return;
            }
            row = new UserProperty();
            row.setName(key);
            row.setProviderNo(provider);
            rows.put(key, row);
        } else if ("faxnumber".equals(key)) {
            saveCopies(row, value, fixes);
        }
        saveRow(row, value, fixes);
    }

    /**
     * The directory only offers providers whose fax rows agree. Keep matching copies in sync, leaving different numbers
     * untouched for manual review.
     */
    private void saveCopies(UserProperty row, String value, List<PhoneOriginalRow> fixes) {
        for (UserProperty copy : dao.getAllProperties(row.getName(), List.of(provider))) {
            if (row.getName().equals(copy.getName()) && provider.equals(copy.getProviderNo())
                    && !Objects.equals(copy.getId(), row.getId())
                    && PhoneColumn.unchanged(row.storedValue(), copy.storedValue(), PhoneFieldKind.FAX)) {
                saveRow(copy, value, fixes);
            }
        }
    }

    private void saveRow(UserProperty row, String value, List<PhoneOriginalRow> fixes) {
        row.setValue(value);
        dao.saveProp(row);
        for (PhoneOriginalRow fix : fixes) {
            if (!row.getName().equals(fix.field())) continue;
            String rowKey = row.getId().toString();
            var original = new PhoneOriginalRow(null, fix.route(), fix.kind(), fix.table(), fix.field(),
                    rowKey, fix.before(), row.storedValue(), fix.fix(), fix.detailJson());
            originals.save(List.of(original), rowKey);
        }
    }

    private void updateFallback(Field card, String value) {
        UserProperty suppression = dao.getProp(provider, card.suppressionKey());
        if (!value.isEmpty()) {
            if (suppression != null) dao.delete(suppression);
            return;
        }
        UserProperty legacy = dao.getProp(provider, card.legacyKey());
        if (legacy != null && StringUtils.isNotBlank(legacy.getValue())
                && (suppression == null || !"true".equals(suppression.getValue()))) {
            dao.saveProp(provider, card.suppressionKey(), "true");
        }
    }
}
