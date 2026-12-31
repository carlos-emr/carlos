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
package io.github.carlos_emr.carlos.prescript.service;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.model.DemographicPharmacy;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The pharmacies of the clinic and of a patient")
@Tag("unit")
@Tag("prescription")
class RxPharmacyServiceUnitTest {

    private final PharmacyInfoDao pharmacyInfoDao = mock(PharmacyInfoDao.class);
    private final DemographicPharmacyDao demographicPharmacyDao = mock(DemographicPharmacyDao.class);
    private final RxPharmacyService pharmacies = new RxPharmacyService(pharmacyInfoDao, demographicPharmacyDao,
            mock(DemographicDao.class), mock(PlatformTransactionManager.class));

    @ParameterizedTest
    @ValueSource(strings = {"6", "1000000000", "2147483647"})
    void shouldReturnThePharmacy_forItsNumber(String number) {
        PharmacyInfo pharmacy = new PharmacyInfo();
        when(pharmacyInfoDao.getPharmacy(Integer.valueOf(number))).thenReturn(pharmacy);

        assertThat(pharmacies.getPharmacy(number)).isSameAs(pharmacy);
    }

    /**
     * The value comes from a request. {@code Integer.parseInt} would end most of these with a 500 page, and it would
     * accept the Arabic-Indic and the full-width digits.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"null", "abc", "6; DROP TABLE x", "-1", "+1", "0", "2147483648", "\u0661\u0662\u0663", "\uFF11\uFF12"})
    void shouldReturnNull_forAValueThatIsNoNumberOfAPharmacy(String value) {
        assertThat(pharmacies.getPharmacy(value)).isNull();

        verifyNoInteractions(pharmacyInfoDao);
    }

    @Test
    void shouldListThePharmaciesOfAPatient_inThePreferredOrder() {
        when(demographicPharmacyDao.findByDemographicId(42)).thenReturn(List.of(link(7, 2), link(8, 1)));
        when(pharmacyInfoDao.getPharmacies(List.of(7, 8))).thenReturn(new ArrayList<>(List.of(pharmacy(7), pharmacy(8))));

        assertThat(pharmacies.getPatientPharmacies(42)).extracting(PharmacyInfo::getId).containsExactly(8, 7);
    }

    private static DemographicPharmacy link(int pharmacyId, int preferredOrder) {
        DemographicPharmacy link = new DemographicPharmacy();
        link.setPharmacyId(pharmacyId);
        link.setPreferredOrder(preferredOrder);
        return link;
    }

    private static PharmacyInfo pharmacy(int id) {
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setId(id);
        return pharmacy;
    }
}
