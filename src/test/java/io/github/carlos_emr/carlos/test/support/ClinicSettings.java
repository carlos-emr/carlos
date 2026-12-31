/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.support;

import java.util.HashMap;
import java.util.Map;

import io.github.carlos_emr.CarlosProperties;

/** Gives a test other settings than {@code carlos.properties} has, and puts the old ones back when it is closed. */
public final class ClinicSettings implements AutoCloseable {

    private final Map<String, String> before = new HashMap<>();

    /** @param value {@code null} for a clinic that does not have the setting */
    public ClinicSettings set(String name, String value) {
        if (!before.containsKey(name)) {
            before.put(name, CarlosProperties.getInstance().getProperty(name));
        }
        apply(name, value);
        return this;
    }

    @Override
    public void close() {
        before.forEach(ClinicSettings::apply);
    }

    private static void apply(String name, String value) {
        if (value == null) {
            CarlosProperties.getInstance().remove(name);
        } else {
            CarlosProperties.getInstance().setProperty(name, value);
        }
    }
}
