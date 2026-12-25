/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalConfigurationException;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Which virus scanner the settings choose for myCarlos send (issue #282). */
@Tag("unit")
@Tag("patient-portal")
class VirusScannerSettingsUnitTest {
    private static VirusScanner scanner(String... pairs) {
        Map<String, String> settings = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            settings.put(pairs[i], pairs[i + 1]);
        }
        return VirusScannerSettings.scanner(settings::get);
    }

    @ParameterizedTest(name = "[{index}] scanner=''{0}''")
    @ValueSource(strings = {"", "   ", "none", " none "})
    @DisplayName("should hold files in quarantine when no scanner is set")
    void shouldChooseNoScanner_whenNoneIsSet(String value) {
        assertThat(scanner(VirusScannerSettings.SCANNER_KEY, value)).isSameAs(UnconfiguredVirusScanner.INSTANCE);
        assertThat(scanner()).isSameAs(UnconfiguredVirusScanner.INSTANCE);
    }

    @Test
    @DisplayName("should choose clamd on an absolute Unix socket")
    void shouldChooseClamd_withAUnixSocket() {
        VirusScanner chosen = scanner(VirusScannerSettings.SCANNER_KEY, "clamd",
                VirusScannerSettings.CLAMD_SOCKET_KEY, "/run/clamav/clamd.ctl");

        assertThat(chosen).isInstanceOf(ClamdScanClient.class);
        assertThat(chosen.isConfigured()).isTrue();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"127.0.0.1:3310", "127.0.0.2:3310", "[::1]:3310", "::1:3310"})
    @DisplayName("should choose clamd on a loopback port")
    void shouldChooseClamd_withALoopbackPort(String tcp) {
        assertThat(scanner(VirusScannerSettings.SCANNER_KEY, "clamd", VirusScannerSettings.CLAMD_TCP_KEY, tcp))
                .isInstanceOf(ClamdScanClient.class);
    }

    @ParameterizedTest(name = "[{index}] {0}={1}")
    @CsvSource(delimiter = '|', value = {
        VirusScannerSettings.CLAMD_TCP_KEY + "|10.0.0.5:3310",
        VirusScannerSettings.CLAMD_TCP_KEY + "|localhost:3310",
        VirusScannerSettings.CLAMD_TCP_KEY + "|clamd.example:3310",
        VirusScannerSettings.CLAMD_TCP_KEY + "|127.0.0.1",
        VirusScannerSettings.CLAMD_TCP_KEY + "|127.0.0.1:0",
        VirusScannerSettings.CLAMD_TCP_KEY + "|127.0.0.1:70000",
        VirusScannerSettings.CLAMD_TCP_KEY + "|127.0.0.1:x",
        VirusScannerSettings.CLAMD_SOCKET_KEY + "|run/clamav/clamd.ctl",
    })
    @DisplayName("should refuse a clamd address that is not local or not well formed")
    void shouldRefuse_forABadClamdAddress(String key, String value) {
        assertThatThrownBy(() -> scanner(VirusScannerSettings.SCANNER_KEY, "clamd", key, value))
                .isInstanceOf(PatientPortalConfigurationException.class);
    }

    @Test
    @DisplayName("should need exactly one of the socket and the port")
    void shouldNeedExactlyOneAddress_forClamd() {
        assertThatThrownBy(() -> scanner(VirusScannerSettings.SCANNER_KEY, "clamd"))
                .isInstanceOf(PatientPortalConfigurationException.class);
        assertThatThrownBy(() -> scanner(VirusScannerSettings.SCANNER_KEY, "clamd",
                        VirusScannerSettings.CLAMD_SOCKET_KEY, "/run/clamav/clamd.ctl",
                        VirusScannerSettings.CLAMD_TCP_KEY, "127.0.0.1:3310"))
                .isInstanceOf(PatientPortalConfigurationException.class);
    }

    @ParameterizedTest(name = "[{index}] timeout={0}")
    @ValueSource(strings = {"0", "-1", "3601", "ten", "1.5"})
    @DisplayName("should refuse a timeout outside 1 to 3600 whole seconds")
    void shouldRefuse_forABadTimeout(String timeout) {
        assertThatThrownBy(() -> scanner(VirusScannerSettings.SCANNER_KEY, "clamd",
                        VirusScannerSettings.CLAMD_SOCKET_KEY, "/run/clamav/clamd.ctl",
                        VirusScannerSettings.CLAMD_TIMEOUT_KEY, timeout))
                .isInstanceOf(PatientPortalConfigurationException.class);
    }

    @Test
    @DisplayName("should refuse a scanner it does not know, rather than run without one")
    void shouldRefuse_forAnUnknownScanner() {
        assertThatThrownBy(() -> scanner(VirusScannerSettings.SCANNER_KEY, "sophos"))
                .isInstanceOf(PatientPortalConfigurationException.class)
                .hasMessageContaining(VirusScannerSettings.SCANNER_KEY);
    }
}
