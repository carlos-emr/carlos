/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.lab.service.ManualLabEntryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
@DisplayName("The boxes of one more test of a laboratory report")
class LabEntryControllerTestRowUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager rights;
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        rights = authorizeEndpoint("w", "_lab");
        createAndRegisterMock(ManualLabEntryService.class);
        pages = PageServletFixture.withRegisteredMocks(LabEntryController.class);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletResponse ask(String id) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/oscarMDS/ViewCreateLabTest");
        if (id != null) {
            request.setParameter("id", id);
        }
        return pages.send(request);
    }

    @Test
    void shouldRefuse_withoutTheRight() throws Exception {
        when(rights.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(false);

        assertThat(ask("3").getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"3", "999999999"})
    void shouldSendTheBoxes_withAValidNumber(String id) throws Exception {
        assertThat(ask(id).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarMDS/CreateLabTest.jsp");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "1);alert(1);//", "-5", "1234567890"})
    void shouldRefuse_withAnInvalidNumber(String id) throws Exception {
        assertThat(ask(id).getStatus()).isEqualTo(400);
    }
}
