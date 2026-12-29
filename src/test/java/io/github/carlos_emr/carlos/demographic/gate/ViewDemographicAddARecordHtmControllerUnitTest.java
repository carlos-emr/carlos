/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.gate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * The gate in front of the Add a Record form: it opens the form only for a login with demographic write access,
 * and it takes its {@link SecurityInfoManager} from its constructor, as Spring builds the controller.
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("Add a Record gate")
class ViewDemographicAddARecordHtmControllerUnitTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LoggedInInfo> login;

    @BeforeEach
    void setUp() {
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        login.close();
        servlet.close();
    }

    @Test
    void shouldOpenTheForm_withDemographicWriteAccess() throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_demographic", "w", null)).thenReturn(true);

        assertThat(new ViewDemographicAddARecordHtmController(security).execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldRefuse_withoutDemographicWriteAccess() {
        when(security.hasPrivilege(loggedInInfo, "_demographic", "w", null)).thenReturn(false);

        ViewDemographicAddARecordHtmController action = new ViewDemographicAddARecordHtmController(security);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
    }
}
