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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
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
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingLocationViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingLocationViewModel.ClinicLocationRow;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The places that bills name")
@Tag("unit")
@Tag("billing")
class BillingLocationControllerUnitTest {

    private static final String LIST = "redirect:/billing/CA/ON/ManageBillingLocation";

    private final BillingFormConfigurationService configuration = mock(BillingFormConfigurationService.class);
    private final ClinicLocationDao locations = mock(ClinicLocationDao.class);
    private final BillingLocationController controller = new BillingLocationController(configuration, locations);
    private final Model model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messageKeys();

    @ParameterizedTest
    @CsvSource({"show", "add", "delete"})
    void shouldNeedTheRightToAdministerBilling_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin.billing");
    }

    @Test
    void shouldListThePlaces_ofTheClinic() {
        ClinicLocation location = new ClinicLocation();
        location.setClinicLocationNo("42");
        location.setClinicLocationName("Downtown");
        when(locations.findByClinicNo(1)).thenReturn(List.of(location));

        assertThat(controller.show(model)).isEqualTo("billing/CA/ON/manageBillingLocation");

        assertThat(model.getAttribute("manageLocationModel"))
                .isEqualTo(new ManageBillingLocationViewModel(List.of(new ClinicLocationRow("42", "Downtown"))));
    }

    @Test
    void shouldDeleteAPlace_byItsNumber() {
        assertThat(controller.delete("42")).isEqualTo(LIST);

        verify(configuration).deleteLocation("42");
    }

    @Test
    void shouldDeleteNothing_whenNoPlaceIsNamed() {
        assertThat(controller.delete("")).isEqualTo(LIST);

        verifyNoInteractions(configuration);
    }

    @Test
    void shouldAddThePlaces_withNumberAndDescription() throws Exception {
        assertThat(add(typed("1234", "Downtown", "", "", "", "", "", "", "1236", "Harbour"))).isEqualTo(LIST);

        ArgumentCaptor<List<ClinicLocation>> added = ArgumentCaptor.captor();
        verify(configuration).saveLocations(added.capture());
        assertThat(added.getValue())
                .extracting(ClinicLocation::getClinicNo, ClinicLocation::getClinicLocationNo, ClinicLocation::getClinicLocationName)
                .containsExactly(tuple(1, "1234", "Downtown"), tuple(1, "1236", "Harbour"));
    }

    @ParameterizedTest
    @DisplayName("should add none of the places and keep what was typed if one of them cannot be stored")
    @CsvSource(textBlock = """
            1235,             '',                                        billing.manageBillingLocation.msgIncomplete
            '',               Uptown,                                    billing.manageBillingLocation.msgIncomplete
            1234567890123456, Uptown,                                    billing.manageBillingLocation.msgTooLong
            1235,             12345678901234567890123456789012345678901, billing.manageBillingLocation.msgTooLong
            """)
    void shouldAddNothing_whenOneOfThePlacesCannotBeStored(String number, String description, String problem)
            throws Exception {
        NewBillingLocationsForm typed = typed("1234", "Downtown", number, description, "", "", "", "", "", "");

        assertThat(add(typed)).isEqualTo("billing/CA/ON/manageBillingLocation");

        assertThat(messages.errors()).containsExactly(problem + ":");
        assertThat(model.getAttribute("newLocations")).isEqualTo(typed.lines());
        verifyNoInteractions(configuration);
    }

    @Test
    void shouldStoreAPlace_whoseTextsFillTheColumns() throws Exception {
        NewBillingLocationsForm typed = typed("1".repeat(15), "x".repeat(40), "", "", "", "", "", "", "", "");

        assertThat(add(typed)).isEqualTo(LIST);

        verify(configuration).saveLocations(any());
    }

    /** As the page servlet does it: the rules of the form are checked before the handler runs. */
    private String add(NewBillingLocationsForm typed) throws Exception {
        return PageRequests.call(controller, "add", new MockHttpServletRequest(), new MockHttpServletResponse(), typed,
                messages, model);
    }

    private static NewBillingLocationsForm typed(String... fields) {
        return new NewBillingLocationsForm(fields[0], fields[1], fields[2], fields[3], fields[4], fields[5], fields[6],
                fields[7], fields[8], fields[9]);
    }
}
