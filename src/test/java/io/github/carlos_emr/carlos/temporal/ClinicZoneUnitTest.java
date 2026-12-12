/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ClinicZoneUnitTest {
    @Test
    void shouldRequireAllClinicalSettings_toMatchTheVerifiedZone() {
        String name = "America/Toronto";
        var jvm = ZoneId.of(name);
        var site = new ClinicZone(jvm);
        site.verifySettings(name, jvm, name, name);
        var winterOffset = ZoneOffset.ofHours(-5);
        var otherJvm = ZoneId.of("UTC");
        assertThrows(IllegalArgumentException.class, () -> new ClinicZone(winterOffset));
        assertThrows(IllegalStateException.class, () -> site.verifySettings(null, jvm, name, name));
        assertThrows(IllegalStateException.class, () -> site.verifySettings(name, otherJvm, name, name));
        assertThrows(IllegalStateException.class, () -> site.verifySettings(name, jvm, "", name));
        assertThrows(IllegalStateException.class, () -> site.verifySettings(name, jvm, name, "America/New_York"));
    }
}
