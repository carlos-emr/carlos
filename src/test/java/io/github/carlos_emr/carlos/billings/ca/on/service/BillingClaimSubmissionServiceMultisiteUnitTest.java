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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.BillingPatientNameLoader;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.CarlosProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The hospital shortcut's page 1 posts a bare provider number when multisites is on; the claim
 * header must take it as is, and still take the number before a pipe when one is posted.
 *
 * @since 2026-12-10
 */
@DisplayName("BillingClaimSubmissionService hospital header provider with multisites")
@Isolated("Temporarily sets multisites property")
@Tag("unit")
@Tag("billing")
class BillingClaimSubmissionServiceMultisiteUnitTest extends CarlosUnitTestBase {

    private static final List<BillingServiceLine> LINES =
            List.of(new BillingServiceLine("A007A", "Consultation", "1", "25.25"));

    private BillingClaimSubmissionService service;
    private String previousMultisites;

    @BeforeEach
    void setUp() {
        previousMultisites = CarlosProperties.getInstance().getProperty("multisites");
        CarlosProperties.getInstance().setProperty("multisites", "on");
        Demographic patient = new Demographic();
        patient.setDemographicNo(123);
        patient.setLastName("Doe");
        patient.setFirstName("Jane");
        DemographicManager patientManager = mock(DemographicManager.class);
        when(patientManager.getDemographic(any(), eq(123))).thenReturn(patient);
        service = new BillingClaimSubmissionService(mock(BillingOnClaimPersister.class),
                mock(BillingOnLookupService.class), mock(BillingServiceDao.class), new BillingPatientNameLoader(patientManager));
    }

    @AfterEach
    void tearDown() {
        if (previousMultisites == null) {
            CarlosProperties.getInstance().remove("multisites");
        } else {
            CarlosProperties.getInstance().setProperty("multisites", previousMultisites);
        }
    }

    private String headerProviderNo(String xmlProvider) {
        MockHttpServletRequest request = BillingClaimSubmissionServiceUnitTest.hospitalBillingRequest();
        request.setParameter("xml_provider", xmlProvider);
        return service.getHospitalSubmission(request, "2026-04-28", "25.25", LINES).header().providerNo();
    }

    @Test
    void shouldAcceptBareProviderNumber_whenMultisitesEnabled() {
        assertThat(headerProviderNo("999998")).isEqualTo("999998");
    }

    @Test
    void shouldTakeNumberBeforePipe_whenMultisitesEnabledAndPipePosted() {
        assertThat(headerProviderNo("999998|123456")).isEqualTo("999998");
    }

    @Test
    void shouldRefuseProviderStartingWithPipe_whenMultisitesEnabled() {
        assertThatThrownBy(() -> headerProviderNo("|123456"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("malformed xml_provider");
    }
}
