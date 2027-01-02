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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The pages of the preventions")
@Tag("unit")
@Tag("fast")
@Tag("prevention")
class PreventionPageControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PreventionIndexViewModelAssembler indexAssembler = mock(PreventionIndexViewModelAssembler.class);
    private final AddPreventionViewModelAssembler addAssembler = mock(AddPreventionViewModelAssembler.class);
    private final PreventionDisambiguateViewModelAssembler disambiguateAssembler =
            mock(PreventionDisambiguateViewModelAssembler.class);

    private PreventionPageController controller() {
        return new PreventionPageController(indexAssembler, addAssembler, disambiguateAssembler);
    }

    @ParameterizedTest
    @CsvSource({"ViewPreventionIndex,index", "ViewAddPreventionData,AddPreventionData",
            "ViewAddPreventionDataDisambiguate,AddPreventionDataDisambiguate"})
    void shouldShowThePage_forItsAddress(String address, String page) throws Exception {
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        PreventionIndexViewModel indexModel = mock(PreventionIndexViewModel.class);
        AddPreventionViewModel addModel = mock(AddPreventionViewModel.class);
        PreventionDisambiguateViewModel disambiguateModel = mock(PreventionDisambiguateViewModel.class);
        when(indexAssembler.assemble(any(), anyString(), any(), anyString(), anyBoolean(), anyBoolean(), any()))
                .thenReturn(indexModel);
        when(addAssembler.assemble(any(), any(), any())).thenReturn(addModel);
        when(disambiguateAssembler.assemble(any(), any(), any(), any())).thenReturn(disambiguateModel);

        try (PageServletFixture pages = PageServletFixture.with(rights, PreventionPageController.class, this::controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/prevention/" + address);
            request.addParameter("demographic_no", "42");
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/prevention/" + page + ".jsp");
            assertThat(request.getAttribute("page")).isNotNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc"})
    void shouldRejectInvalidDemographicNumber_onPreventionIndex(String demographicNo) throws Exception {
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, PreventionPageController.class, this::controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/prevention/ViewPreventionIndex");
            if (!demographicNo.isEmpty()) {
                request.addParameter("demographic_no", demographicNo);
            }
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(indexAssembler);
        }
    }

    @Test
    void shouldNeedTheRightOfThePage_always() {
        PreventionPageController controller = controller();

        DeclaredRights.assertNeeds(controller, "showPreventions", SecurityInfoManager.READ, "_prevention");
        DeclaredRights.assertNeeds(controller, "showPrevention", SecurityInfoManager.WRITE, "_prevention");
        DeclaredRights.assertNeeds(controller, "choosePreventionType", SecurityInfoManager.READ, "_prevention");
    }
}
