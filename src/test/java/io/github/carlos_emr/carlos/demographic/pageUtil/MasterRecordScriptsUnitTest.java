/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.demographic.gate.ViewDemographicEditDemographicJsController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class MasterRecordScriptsUnitTest extends CarlosWebTestBase {
    private final CarlosProperties settings = mock(CarlosProperties.class);

    @BeforeEach
    void configure() {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        setSessionAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", mockLoggedInInfo);
    }

    @Test
    void settingsAndProviderPreferencesArePerRequest() {
        when(settings.getProperty("skip_postal_code_validation", "false")).thenReturn("false", "true");
        when(settings.getProperty("SKIP_REFERRAL_NO_CHECK", "false")).thenReturn("false", "true");
        when(settings.getProperty("iso3166.2.enabled", "false")).thenReturn("true", "false");
        when(settings.getProperty("demographic.default_province", "")).thenReturn("CA-ON", "CA-BC");
        when(settings.getProperty("demographicExtJScript", "")).thenReturn("", (String) null);
        assertThat(MasterRecordScriptOptions.from(settings, true))
                .isEqualTo(new MasterRecordScriptOptions(true, true, true, "CA-ON", true, ""));
        assertThat(MasterRecordScriptOptions.from(settings, false))
                .isEqualTo(new MasterRecordScriptOptions(false, false, false, "CA-BC", false, ""));
    }

    @Test
    void clinicHookUsesTheExactLinkedBytesForRegistrationAndEdit() throws Exception {
        mockRequest.setParameter("asset", "extension");
        String source = "window.clinicLabel = 'Santé';";
        byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        String expected = "sha384-" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-384").digest(bytes));
        when(settings.getProperty("demographicExtJScript", "")).thenReturn(
                "<script type=\"text/javascript\">" + source + "</script>", source);
        assertThat(MasterRecordScriptOptions.from(settings, false).extensionIntegrity()).isEqualTo(expected);
        denyPrivilege("_demographic", "r");
        allowPrivilege("_demographic", "w");
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            assertThat(newController(ViewDemographicEditDemographicJsController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        }
        assertThat(mockResponse.getContentAsByteArray()).containsExactly(bytes);
        assertThat(mockResponse.getContentType()).startsWith("application/javascript");
        assertThat(mockResponse.getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void legacyRouteRetainsItsReadCheckAndResult() throws Exception {
        var action = newController(ViewDemographicEditDemographicJsController.class);
        allowPrivilege("_demographic", "r");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        denyPrivilege("_demographic", "r");
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class);
        mockRequest.setParameter("asset", "extension");
        denyPrivilege("_demographic", "w");
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class);
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }
}
