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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFormViewModel;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code BillingOnFormSiteContextComposer} multisite context assembly rules. */
@DisplayName("BillingOnFormSiteContextComposer")
@Tag("unit")
@Tag("billing")
class BillingOnFormSiteContextComposerUnitTest {

    @Test
    void shouldNotThrow_whenPopulateCalledWithMockedDependencies() {
        // CarlosProperties is process-global, so each scenario snapshots and
        // restores the relevant switches instead of relying on test order.
        Object originalMultisites = CarlosProperties.getInstance().get("multisites");
        Object originalRma = CarlosProperties.getInstance().get("rma_enabled");
        try {
            CarlosProperties.getInstance().setProperty("multisites", "false");
            CarlosProperties.getInstance().setProperty("rma_enabled", "false");

            BillingOnFormViewModel.Builder builder = BillingOnFormViewModel.builder();
            new BillingOnFormSiteContextComposer(
                    mock(SiteDao.class),
                    mock(OscarAppointmentDao.class),
                    mock(ClinicNbrDao.class),
                    mock(ProviderDao.class))
                    .populate(builder, new MockHttpServletRequest(), "999998", null, null);

            BillingOnFormViewModel model = builder.build();
            assertThat(model).isNotNull();
            assertThat(model.getClinicNbrs()).isNotNull();
        } finally {
            restore("multisites", originalMultisites);
            restore("rma_enabled", originalRma);
        }
    }

    @Test
    void shouldFlagSiteContextDegraded_whenAppointmentDefaultLookupFails() {
        // This scenario exercises the multisite branch specifically; the
        // toggles steer the composer onto the fallback path under test.
        Object originalMultisites = CarlosProperties.getInstance().get("multisites");
        Object originalRma = CarlosProperties.getInstance().get("rma_enabled");
        try {
            CarlosProperties.getInstance().setProperty("multisites", "yes");
            CarlosProperties.getInstance().setProperty("rma_enabled", "false");

            SiteDao siteDao = mock(SiteDao.class);
            OscarAppointmentDao appointmentDao = mock(OscarAppointmentDao.class);
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(Collections.emptyList());
            when(appointmentDao.findAppointmentAndProviderByAppointmentNo(123))
                    .thenThrow(new RuntimeException("appointment unavailable"));

            BillingOnFormViewModel.Builder builder = BillingOnFormViewModel.builder();
            new BillingOnFormSiteContextComposer(
                    siteDao,
                    appointmentDao,
                    mock(ClinicNbrDao.class),
                    mock(ProviderDao.class))
                    .populate(builder, new MockHttpServletRequest(), "999998", "999998", "123");

            BillingOnFormViewModel model = builder.build();

            assertThat(model.isSiteContextDegraded()).isTrue();
            assertThat(model.getDegradationFlags()).contains(
                    BillingOnFormViewModel.DegradationFlag.SITE_CONTEXT_DEGRADED);
        } finally {
            restore("multisites", originalMultisites);
            restore("rma_enabled", originalRma);
        }
    }

    private static void restore(String key, Object original) {
        if (original == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().put(key, original);
        }
    }
}
