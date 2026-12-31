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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Who may open the pages of a lab report, and how they are answered. Which reports are closed to a user is in
 * {@code LabPatientReadSecurityUnitTest} and {@code LabSegmentDisplayPatientLockUnitTest}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("lab")
class LabDisplayControllerUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PatientLabRoutingDao routings = mock(PatientLabRoutingDao.class);
    private final LabDisplayController controller = new LabDisplayController(rights, routings);

    @ParameterizedTest
    @ValueSource(strings = {"show", "showInInbox", "showCml", "showPathNet", "showMds"})
    void shouldNeedTheRightToReadLabs_forEachReport(String handler) {
        DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.READ, "_lab");
    }

    /** The Inbox includes the pages with the method of its own request. */
    @ParameterizedTest
    @ValueSource(strings = {"showInInbox", "showCml", "showPathNet", "showMds"})
    void shouldAnswerGetAndPost_forReportsInTheInbox(String handler) {
        assertThat(DeclaredMethods.of(LabDisplayController.class, handler)).contains("GET", "POST");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/lab/CA/ALL/ViewLabDisplay", "/lab/CA/ALL/ViewLabDisplayAjax",
            "/lab/CA/ON/ViewCMLDisplay", "/lab/CA/BC/ViewLabDisplay", "/oscarMDS/ViewSegmentDisplay"})
    void shouldAnswer400_whenTheAddressNamesNoReport(String address) throws Exception {
        assertThat(signedIn().get(address, "segmentID", "seven").getStatus()).isEqualTo(400);

        verifyNoInteractions(routings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/lab/CA/ALL/ViewLabDisplay", "/lab/CA/ALL/ViewLabDisplayAjax",
            "/lab/CA/ON/ViewCMLDisplay", "/lab/CA/BC/ViewLabDisplay", "/oscarMDS/ViewSegmentDisplay"})
    void shouldAnswer403_whenTheReportIsFiledUnderAPatientWhoseRecordIsClosed(String address) throws Exception {
        when(routings.findByLabNoAndLabType(eq(77), anyString()))
                .thenAnswer(asked -> List.of(new PatientLabRouting(77, asked.getArgument(1), 123)));
        IntegrationPages pages = signedIn();

        assertThat(pages.get(address, "segmentID", "77").getStatus()).isEqualTo(403);

        assertThat(pages.page()).isEqualTo("error/securityError");
    }

    private IntegrationPages signedIn() {
        when(rights.hasPrivilege(any(), eq("_lab"), eq("r"), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(false);
        return IntegrationPages.of(controller, rights);
    }
}
