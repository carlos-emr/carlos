/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;

/**
 * {@link LoggedInInfo#toString()} is what a log line prints for the signed-in user. It names only the
 * log-escaped provider number; the session, the security row and its credential fields, which a
 * reflective rendering would print, never appear.
 *
 * @since 2026-12-04
 */
@DisplayName("LoggedInInfo log rendering")
@Tag("unit")
@Tag("security")
class LoggedInInfoToStringUnitTest {

    @Test
    @DisplayName("should name only the provider number of a signed-in user")
    void shouldRenderProviderOnly_forSignedInUser() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        Security security = new Security();
        security.setUserName("FAKE-user");
        security.setPassword("FAKE-password-hash");
        LoggedInInfo info = new LoggedInInfo(new MockHttpSession(), provider, security, Locale.CANADA);

        assertThat(info.toString())
                .isEqualTo("LoggedInInfo[providerNo=999998]")
                .doesNotContain("FAKE-user")
                .doesNotContain("FAKE-password-hash");
    }

    @Test
    @DisplayName("should render absent provider as null")
    void shouldRenderNullField_whenNoProviderIsSet() {
        assertThat(new LoggedInInfo()).hasToString("LoggedInInfo[providerNo=null]");
    }

    @Test
    @DisplayName("should escape a line break in the provider number so it cannot forge a log line")
    void shouldEscapeLineBreak_inProviderNumber() {
        Provider provider = new Provider();
        provider.setProviderNo("999998\nFAKE-forged-entry");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider);

        assertThat(info.toString())
                .isEqualTo("LoggedInInfo[providerNo=999998\\nFAKE-forged-entry]")
                .doesNotContain("\n");
    }
}
