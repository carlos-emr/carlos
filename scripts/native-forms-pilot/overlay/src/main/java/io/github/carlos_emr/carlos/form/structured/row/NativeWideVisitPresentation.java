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

import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;

/** Presentation only. Neither the shortcut nor a page alias grants chart or write access. */
record NativeWideVisitPresentation(List<String> aliases, List<String> physicalWrap, String firstMessage,
                                   String otherLabel) {
    private static final String PROFILE = "/native-forms/rourke2009-spread.properties";
    private static final String SHA256 = "7862950811d68f10dceb1211732e20c183000d9a88ac342c8ce0ef3212da231b";

    NativeWideVisitPresentation {
        aliases = List.copyOf(aliases);
        physicalWrap = List.copyOf(physicalWrap);
    }

    static NativeWideVisitPresentation load() {
        try (var stream = NativeWideVisitPresentation.class.getResourceAsStream(PROFILE)) {
            if (stream == null) throw new StorageUnavailable();
            byte[] bytes = stream.readNBytes(4096);
            if (stream.read() != -1 || !SHA256.equals(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(bytes)))) throw new StorageUnavailable();
            var settings = new Properties();
            settings.load(new ByteArrayInputStream(bytes));
            // The profile selects a host capability, never a caller-supplied table, URL or chart.
            if (!"growth-0-36m".equals(settings.getProperty("linkedChart"))) throw new StorageUnavailable();
            return new NativeWideVisitPresentation(List.of(settings.getProperty("aliases").split(",")),
                    List.of(settings.getProperty("physicalWrap").split(",")),
                    settings.getProperty("linkedChart.firstMessage"), settings.getProperty("linkedChart.otherLabel"));
        } catch (IOException | NoSuchAlgorithmException _) {
            throw new StorageUnavailable();
        }
    }

    void verify(FormBindings bindings, int panels) throws IOException {
        if (aliases.size() != panels || Set.copyOf(aliases).size() != panels
                || physicalWrap.isEmpty() || Set.copyOf(physicalWrap).size() != physicalWrap.size()
                || firstMessage.isBlank() || otherLabel.isBlank()) throw new IOException("Invalid combined guide");
        for (String key : physicalWrap) {
            if (bindings.fields().stream().noneMatch(field -> field.key().equals(key)
                    && field.kind() == FormBindings.Kind.TEXTAREA && !field.readOnly())) {
                throw new IOException("Invalid wrapped answer");
            }
        }
    }

    OptionalInt initialPanel(String route) {
        int index = aliases.indexOf(route);
        return index < 0 ? OptionalInt.empty() : OptionalInt.of(index + 1);
    }

    void addShortcut(Map<String, Object> context, Locale locale, int patient, List<FormGrowth0To36Dao.Version> history) {
        if (history == null) throw new StorageUnavailable();
        if (history.isEmpty()) return;
        for (var row : history) {
            if (row == null || !Integer.valueOf(patient).equals(row.patient()) || row.id() == null || row.id() <= 0)
                throw new SecurityException("Invalid linked record");
        }
        var labels = new java.util.ArrayList<>(Collections.nCopies(aliases.size(), otherLabel));
        labels.set(0, firstLabel(locale));
        context.put("linkedChartLabels", List.copyOf(labels));
        context.put("linkedChartUrl", "/form/forwardshortcutname?formname=Growth%200-36m&demographic_no=" + patient);
    }

    private String firstLabel(Locale locale) {
        try {
            return ResourceBundle.getBundle("oscarResources", locale == null ? Locale.ENGLISH : locale,
                    ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)).getString(firstMessage);
        } catch (MissingResourceException _) {
            return ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString(firstMessage);
        }
    }
}
