/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;

/**
 * {@link LoggedInInfo#toString()} is what a log line prints for the signed-in user. It names only the
 * log-escaped provider number and the numeric facility id; the session, the security row and its
 * credential fields, which a reflective rendering would print, never appear.
 *
 * @since 2026-12-04
 */
@DisplayName("LoggedInInfo log rendering")
@Tag("unit")
@Tag("security")
class LoggedInInfoToStringUnitTest {

    @Test
    @DisplayName("should name only the provider number and facility id of a signed-in user")
    void shouldRenderProviderAndFacilityOnly_forSignedInUser() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        Facility facility = new Facility();
        facility.setId(7);
        Security security = new Security();
        security.setUserName("FAKE-user");
        security.setPassword("FAKE-password-hash");
        LoggedInInfo info = new LoggedInInfo(new MockHttpSession(), facility, provider, security, Locale.CANADA);

        assertThat(info.toString())
                .isEqualTo("LoggedInInfo[providerNo=999998, facilityId=7]")
                .doesNotContain("FAKE-user")
                .doesNotContain("FAKE-password-hash");
    }

    @Test
    @DisplayName("should render absent provider and facility as null")
    void shouldRenderNullFields_whenNoProviderOrFacilityIsSet() {
        assertThat(new LoggedInInfo().toString()).isEqualTo("LoggedInInfo[providerNo=null, facilityId=null]");
    }

    @Test
    @DisplayName("should escape a line break in the provider number so it cannot forge a log line")
    void shouldEscapeLineBreak_inProviderNumber() {
        Provider provider = new Provider();
        provider.setProviderNo("999998\nFAKE-forged-entry");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider);

        assertThat(info.toString())
                .isEqualTo("LoggedInInfo[providerNo=999998\\nFAKE-forged-entry, facilityId=null]")
                .doesNotContain("\n");
    }
}
