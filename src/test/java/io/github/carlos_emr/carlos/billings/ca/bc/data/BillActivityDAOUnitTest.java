/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for how {@link BillActivityDAO} records the practitioners each Teleplan file covers.
 *
 * @since 2026-12-07
 */
@DisplayName("BillActivityDAO Teleplan practitioner recording")
@Tag("unit")
@Tag("billing")
@Tag("security")
class BillActivityDAOUnitTest extends CarlosUnitTestBase {

    private BillActivityDao activities;

    @BeforeEach
    void setUp() {
        activities = createAndRegisterMock(BillActivityDao.class);
        // The DAO returns the generated identifier, so persistence must assign one.
        doAnswer(invocation -> {
            BillActivity persisted = invocation.getArgument(0);
            ReflectionTestUtils.setField(persisted, "id", 7);
            return null;
        }).when(activities).persist(any(BillActivity.class));
    }

    @Test
    @DisplayName("should record the claim file's and the report's practitioners separately")
    void shouldRecordMspAndHtmlPractitionersSeparately_whenTheHeaderProviderHasNoClaimLine() {
        // A corrected invoice under provider 11111 whose only claim line belongs to 22222.
        BillActivity saved = save(Set.of("22222"), orderedSet("11111", "22222"));

        assertThat(saved.getTeleplanMspPractitioners()).containsExactly("22222");
        assertThat(saved.getTeleplanHtmlPractitioners()).containsExactlyInAnyOrder("11111", "22222");
        assertThat(saved.getProviderOhipNo()).isEmpty();
    }

    @Test
    @DisplayName("should name the single report practitioner in the display column")
    void shouldNameTheSingleReportPractitioner_whenOneProviderBilledTheBatch() {
        BillActivity saved = save(Set.of("11111"), Set.of("11111"));

        assertThat(saved.getTeleplanMspPractitioners()).containsExactly("11111");
        assertThat(saved.getTeleplanHtmlPractitioners()).containsExactly("11111");
        assertThat(saved.getProviderOhipNo()).isEqualTo("11111");
    }

    @Test
    @DisplayName("should leave both files unverified when the caller supplies no practitioners")
    void shouldRecordUnverifiedFiles_whenTheLegacyOverloadIsUsed() {
        int id = new BillActivityDAO().saveBillactivity("L", "1", "H.html", "H", "100001", "<html/>", "MSP", new Date(), 1, "10.00");

        assertThat(id).isEqualTo(7);

        BillActivity saved = captured();
        assertThat(saved.getTeleplanMspPractitioners()).isEmpty();
        assertThat(saved.getTeleplanHtmlPractitioners()).isEmpty();
        assertThat(saved.getProviderOhipNo()).isEmpty();
        assertThat(saved.getCreator()).isEqualTo("100001");
    }

    private BillActivity save(Set<String> msp, Set<String> html) {
        new BillActivityDAO().saveBillactivity("L", "1", "H.html", "H", "100001", msp, html,
                "<html/>", "MSP", new Date(), 1, "10.00");
        return captured();
    }

    private BillActivity captured() {
        ArgumentCaptor<BillActivity> persisted = ArgumentCaptor.forClass(BillActivity.class);
        verify(activities).persist(persisted.capture());
        return persisted.getValue();
    }

    private static Set<String> orderedSet(String... values) {
        return new LinkedHashSet<>(List.of(values));
    }
}
