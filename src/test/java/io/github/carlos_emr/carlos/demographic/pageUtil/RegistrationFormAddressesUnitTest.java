/* Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The addresses beside the form for a new patient: the one that the search pages post to, and the windows for a card.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("demographic")
class RegistrationFormAddressesUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private PageServletFixture pages;

    @BeforeEach
    void openPages() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        for (Class<?> collaborator : DemographicAddController.class.getDeclaredConstructors()[0].getParameterTypes()) {
            createAndRegisterMock(collaborator);
        }
        pages = PageServletFixture.withRegisteredMocks(DemographicAddController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, ViewDemographicAddARecordHtm, w, /demographic/DemographicAdd",
            "POST, ViewDemographicAddARecordHtm, w, /demographic/DemographicAdd",
            "GET, ViewAddNewDemographicSwipe, w, /WEB-INF/jsp/demographic/addnewdemographicswipe.jsp",
            "GET, ViewZdemographicSwipe, r, /WEB-INF/jsp/demographic/zdemographicswipe.jsp"
    })
    void shouldOpenOnly_withTheRight(String method, String address, String right, String target) throws Exception {
        assertThat(pages.send(pages.signedIn(method, "/demographic/" + address)).getStatus()).isEqualTo(403);

        when(security.hasPrivilege(any(), eq("_demographic"), eq(right), isNull())).thenReturn(true);
        assertThat(pages.send(pages.signedIn(method, "/demographic/" + address)).getForwardedUrl()).isEqualTo(target);
    }
}
