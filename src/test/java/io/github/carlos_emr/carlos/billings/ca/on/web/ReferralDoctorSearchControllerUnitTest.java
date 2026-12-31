/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.SearchRefDocViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReferralDoctorSuggestionLoader;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReferralDoctorSuggestionLoader.Suggestion;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.SearchRefDocViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The search for a referral doctor")
class ReferralDoctorSearchControllerUnitTest {

    private final SearchRefDocViewModelAssembler doctors = mock(SearchRefDocViewModelAssembler.class);
    private final ReferralDoctorSuggestionLoader suggestions = mock(ReferralDoctorSuggestionLoader.class);
    private final ReferralDoctorSearchController controller = new ReferralDoctorSearchController(doctors, suggestions);

    @ParameterizedTest
    @ValueSource(strings = {"show", "suggest"})
    void shouldNeedTheRightToReadBills_forBoth(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "r", "_billing");
    }

    @Test
    void shouldShowTheWindow_withTheDoctors() {
        ReferralDoctorSearchForm form = new ReferralDoctorSearchForm(null, null, null, null, null, null, "FAKE", null);
        SearchRefDocViewModel window = SearchRefDocViewModel.builder().build();
        when(doctors.assemble(form)).thenReturn(window);
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(controller.show(form, model)).isEqualTo("billing/CA/ON/searchRefDoc");

        assertThat(model.getAttribute("refDocModel")).isSameAs(window);
    }

    private MockHttpServletResponse suggest(String term) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        try (PageServletFixture pages =
                     PageServletFixture.with(rights, ReferralDoctorSearchController.class, () -> controller)) {
            var request = pages.signedIn("GET", "/billing/CA/ON/ViewSearchRefDocAjax");
            if (term != null) {
                request.setParameter("term", term);
            }
            return pages.send(request);
        }
    }

    @Test
    void shouldWriteTheNamesThatThePageReads_forASuggestion() throws Exception {
        when(suggestions.find("Smit")).thenReturn(List.of(
                new Suggestion("1001", "FAKE-Smith", "John", "Cardiology", "100 FAKE St", "416-555-0100", "1001")));

        MockHttpServletResponse response = suggest(" Smit ");

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("[{\"value\":\"1001\",\"lastName\":\"FAKE-Smith\","
                + "\"firstName\":\"John\",\"specialtyType\":\"Cardiology\",\"streetAddress\":\"100 FAKE St\","
                + "\"phoneNumber\":\"416-555-0100\",\"referralNo\":\"1001\"}]");
    }

    @Test
    void shouldWriteAnEmptyList_whenNothingWasTyped() throws Exception {
        assertThat(suggest(null).getContentAsString()).isEqualTo("[]");
    }
}
