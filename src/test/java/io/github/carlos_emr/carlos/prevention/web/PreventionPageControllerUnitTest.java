/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@DisplayName("The pages of the preventions")
@Tag("unit")
@Tag("fast")
@Tag("prevention")
class PreventionPageControllerUnitTest {

    private final SecurityInfoManager rights = Mockito.mock(SecurityInfoManager.class);

    @ParameterizedTest
    @CsvSource({"ViewPreventionIndex,index", "ViewAddPreventionData,AddPreventionData",
            "ViewAddPreventionDataDisambiguate,AddPreventionDataDisambiguate"})
    void shouldShowThePage_forItsAddress(String address, String page) throws Exception {
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, PreventionPageController.class, PreventionPageController::new)) {
            MockHttpServletResponse response = pages.send(pages.signedIn("GET", "/prevention/" + address));

            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/prevention/" + page + ".jsp");
        }
    }

    @Test
    void shouldNeedTheRightOfThePage_always() {
        PreventionPageController controller = new PreventionPageController();

        DeclaredRights.assertNeeds(controller, "showPreventions", SecurityInfoManager.READ, "_prevention");
        DeclaredRights.assertNeeds(controller, "showPrevention", SecurityInfoManager.WRITE, "_prevention");
        DeclaredRights.assertNeeds(controller, "choosePreventionType", SecurityInfoManager.READ, "_prevention");
    }
}
