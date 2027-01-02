/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Who may open the pages with the values of a patient, and which patient each of them takes. The table and the graph
 * of one test are in {@code LabValuesPatientLockUnitTest}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("lab")
class LabValuesControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final LabValuesController controller = new LabValuesController(rights,
            mock(DemographicLabViewModelAssembler.class),
            mock(LabValuesViewModelAssembler.class),
            mock(LabValuesGraphViewModelAssembler.class),
            mock(CumulativeLabValuesViewModelAssembler.class),
            mock(DisplayLabValueViewModelAssembler.class),
            mock(CumulativeLabValuesGridViewModelAssembler.class));
    private final IntegrationPages pages = IntegrationPages.around(controller, rights);

    @BeforeEach
    void openEveryRecord() {
        when(rights.hasPrivilege(any(), eq("_lab"), eq("r"), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"showReports", "showValues", "showGraph", "showCumulative", "showCumulativeRow",
            "showCumulativeGrid"})
    void shouldNeedTheRightToReadLabs_forEachPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.READ, "_lab");
    }

    @ParameterizedTest
    @CsvSource({"/lab/ViewCumulativeLabValues, demographic_no, lab/CumulativeLabValues",
            "/lab/ViewDisplayLabValue, demographicNo, lab/DisplayLabValue"})
    void shouldAskForTheRightForThePatient_whenAllTestsAreShown(String address, String parameter, String page)
            throws Exception {
        assertThat(pages.get(address, parameter, "42").getStatus()).isEqualTo(200);
        assertThat(pages.page()).isEqualTo(page);

        when(rights.hasPrivilege(any(), eq("_lab"), eq("r"), eq("42"))).thenReturn(false);
        assertThat(pages.get(address, parameter, "42").getStatus()).isEqualTo(403);
        assertThat(pages.refusal()).isEqualTo("missing required sec object (_lab)");
    }

    /** The pages read the text of the number themselves, so another spelling of 42 is none. */
    @ParameterizedTest
    @CsvSource({"/lab/ViewCumulativeLabValues, demographic_no", "/lab/ViewDisplayLabValue, demographicNo"})
    void shouldAnswer400_whenAllTestsAreAskedForWithoutAPatient(String address, String parameter) throws Exception {
        for (String patient : new String[] {null, "", "0", "-1", "042", "42x", "2147483648"}) {
            assertThat(pages.get(address, parameter, patient).getStatus()).as("patient %s", patient).isEqualTo(400);
        }
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    /** The script of the overview sends a POST for each row. */
    @Test
    void shouldAnswerAPost_forARowOfTheOverview() throws Exception {
        assertThat(pages.post("/lab/ViewDisplayLabValue", "demographicNo", "42").getStatus()).isEqualTo(200);
        assertThat(pages.post("/lab/ViewCumulativeLabValues", "demographic_no", "42").getStatus()).isEqualTo(405);
    }

    @Test
    void shouldAnswer400_whenTheListIsAskedForAnUnreadablePatient() throws Exception {
        assertThat(pages.get("/lab/ViewDemographicLab", "demographicNo", "42x").getStatus()).isEqualTo(400);
        assertThat(pages.get("/lab/ViewDemographicLab", "demographicNo", "0").getStatus()).isEqualTo(200);
        assertThat(pages.page()).isEqualTo("lab/DemographicLab");
    }

    @Test
    void shouldLeaveThePatientToThePage_whenTheGridIsShown() throws Exception {
        assertThat(pages.get("/lab/ViewCumulativeLabValues3", "demographic_no", "42").getStatus()).isEqualTo(200);
        assertThat(pages.page()).isEqualTo("lab/CumulativeLabValues3");
    }
}
