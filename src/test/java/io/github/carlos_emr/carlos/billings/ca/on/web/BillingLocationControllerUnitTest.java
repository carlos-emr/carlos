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
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingLocationViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingLocationViewModel.ClinicLocationRow;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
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
        Model model = new ExtendedModelMap();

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
    @DisplayName("should add the places that have a number and a description")
    void shouldAddThePlaces_withNumberAndDescription() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("location1", "1234");
        request.setParameter("location1desc", "Downtown");
        request.setParameter("location2", "1235");
        request.setParameter("location2desc", "");
        request.setParameter("location3desc", "Uptown");
        request.setParameter("location5", "1236");
        request.setParameter("location5desc", "Harbour");
        request.setParameter("location6", "1237");
        request.setParameter("location6desc", "Airport");

        assertThat(controller.add(request)).isEqualTo(LIST);

        ArgumentCaptor<List<ClinicLocation>> added = ArgumentCaptor.captor();
        verify(configuration).saveLocations(added.capture());
        assertThat(added.getValue())
                .extracting(ClinicLocation::getClinicNo, ClinicLocation::getClinicLocationNo, ClinicLocation::getClinicLocationName)
                .containsExactly(tuple(1, "1234", "Downtown"), tuple(1, "1236", "Harbour"));
    }
}
