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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link FirstNationsModuleViewModelAssembler} and {@link FirstNationsModuleViewModel}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("FirstNationsModuleViewModelAssembler unit tests")
class FirstNationsModuleViewModelAssemblerUnitTest {

    private static final String SHOW_BAND_NUMBER_ONLY = "showBandNumberOnly";

    private DemographicExtDao demographicExtDao;
    private LookupListManager lookupListManager;
    private LoggedInInfo user;
    private FirstNationsModuleViewModelAssembler assembler;
    private Object previousBandOnly;

    @BeforeEach
    void setUp() {
        demographicExtDao = mock(DemographicExtDao.class);
        lookupListManager = mock(LookupListManager.class);
        user = mock(LoggedInInfo.class);
        assembler = new FirstNationsModuleViewModelAssembler(demographicExtDao, lookupListManager);
        previousBandOnly = CarlosProperties.getInstance().get(SHOW_BAND_NUMBER_ONLY);
    }

    @AfterEach
    void restoreProperties() {
        CarlosProperties properties = CarlosProperties.getInstance();
        if (previousBandOnly == null) {
            properties.remove(SHOW_BAND_NUMBER_ONLY);
        } else {
            properties.put(SHOW_BAND_NUMBER_ONLY, previousBandOnly);
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "' 12 ', 12",
            "'-1', -1",
            "'1', 1",
            "'Metis', NULL",
            "'', NULL",
            "NULL, NULL"
    }, nullValues = "NULL")
    void shouldNormalizeEthnicityCode_whenValueIsParsed(String raw, Long expected) {
        assertThat(FirstNationsModuleViewModelAssembler.parseEthnicityCode(raw)).isEqualTo(expected);
    }

    @Test
    void shouldLoadExtensionsAndSkipCommunities_whenShowBandNumberOnlyIsTrue() {
        CarlosProperties.getInstance().setProperty(SHOW_BAND_NUMBER_ONLY, "true");
        Map<String, String> values = new HashMap<>();
        values.put("statusNum", "1234567890");
        values.put("ethnicity", " 12 ");
        values.put("fNationCom", null);
        when(demographicExtDao.getAllValuesForDemo(42)).thenReturn(values);

        FirstNationsModuleViewModel model = assembler.forPatient(user, 42);

        assertThat(model.showBandNumberOnly()).isTrue();
        assertThat(model.ethnicityCode()).isEqualTo(12L);
        assertThat(model.demoExt()).containsEntry("statusNum", "1234567890").containsEntry("fNationCom", null);
        assertThat(model.firstNationCommunities()).isNull();
        verifyNoInteractions(lookupListManager);
    }

    @Test
    void shouldLoadCommunities_whenShowBandNumberOnlyIsFalse() {
        CarlosProperties.getInstance().setProperty(SHOW_BAND_NUMBER_ONLY, "false");
        LookupList communities = new LookupList();
        when(lookupListManager.findLookupListByName(user, "firstNationCommunity")).thenReturn(communities);

        FirstNationsModuleViewModel model = assembler.forNewPatient(user);

        assertThat(model.showBandNumberOnly()).isFalse();
        assertThat(model.demoExt()).isEmpty();
        assertThat(model.ethnicityCode()).isNull();
        assertThat(model.firstNationCommunities()).isSameAs(communities);
        verifyNoInteractions(demographicExtDao);
        verify(lookupListManager).findLookupListByName(user, "firstNationCommunity");
    }

    @Test
    void shouldReturnEmptyExtensions_forNonPositiveDemographicNo() {
        CarlosProperties.getInstance().setProperty(SHOW_BAND_NUMBER_ONLY, "true");

        FirstNationsModuleViewModel model = assembler.forPatient(user, 0);

        assertThat(model.demoExt()).isEmpty();
        assertThat(model.ethnicityCode()).isNull();
        verifyNoInteractions(demographicExtDao, lookupListManager);
    }

    @Test
    void shouldReuseCallerValues_whenAssemblingDirectly() {
        CarlosProperties.getInstance().setProperty(SHOW_BAND_NUMBER_ONLY, "false");
        LookupList communities = new LookupList();

        FirstNationsModuleViewModel model = assembler.assemble(Map.of("ethnicity", "not-a-number"), communities);

        assertThat(model.ethnicityCode()).isNull();
        assertThat(model.firstNationCommunities()).isSameAs(communities);
        assertThat(model.showBandNumberOnly()).isFalse();
        verifyNoInteractions(demographicExtDao, lookupListManager);
    }
}
