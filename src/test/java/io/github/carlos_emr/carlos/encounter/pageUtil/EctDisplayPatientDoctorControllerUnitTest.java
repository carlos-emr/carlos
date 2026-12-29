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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.display.EchartPatientDoctorResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Covers the Family Doctor and Referring Doctor left-navigation panels (OSCAR 19's fDoc/rDoc
 * widgets) and the Documents panel's folder naming.
 */
@Tag("unit")
@Tag("fast")
@Tag("encounter")
@DisplayName("eChart doctor panels and document folders")
class EctDisplayPatientDoctorControllerUnitTest extends CarlosUnitTestBase {

    /** The panels, like every left-navigation action, read the request when they are built. */
    @BeforeEach
    void openPageRequest() {
        PageRequests.open(new MockHttpServletRequest(), new MockHttpServletResponse());
    }

    @AfterEach
    void clearPageRequest() {
        PageRequests.clear();
    }

    @Test
    @DisplayName("should show the doctor's name as one row that opens the Master Record")
    void shouldShowName_asRowOpeningMasterRecord() {
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        EctDisplayPatientDoctorController.fillPanel(dao, "Family Doctor", "FAKE-Fam, FAKE-Fiona", "/carlos", "42", "fDoc");

        assertThat(dao.getLeftHeading()).isEqualTo("Family Doctor");
        assertThat(dao.getLeftPopup().url()).isEqualTo("/carlos/demographic/DemographicEdit?demographic_no=42");
        assertThat(dao.getRightPopup().url()).isEqualTo(dao.getLeftPopup().url());
        assertThat(dao.getRightHeadingID()).isEqualTo("fDoc");
        assertThat(dao.numItems()).isEqualTo(1);
        NavBarDisplayDAO.Item item = dao.getItem(0);
        assertThat(item.getTitle()).isEqualTo("FAKE-Fam, FAKE-Fiona");
        // JavaScript-string encoded, so the slashes arrive escaped.
        assertThat(item.getURL()).startsWith("popupPage(700,1024,'Master42','")
                .contains("\\/carlos\\/demographic\\/DemographicEdit?demographic_no=42");
        assertThat(item.isURLJavaScript()).isTrue();
        assertThat(item.getDate()).isNull();
    }

    @Test
    @DisplayName("should HTML-encode the name, which the renderer writes as markup")
    void shouldEncodeName_forMarkupRenderer() {
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        EctDisplayPatientDoctorController.fillPanel(dao, "Referring Doctor", "<img src=x onerror=alert(1)>", "/carlos", "7", "rDoc");

        assertThat(dao.getItem(0).getTitle()).doesNotContain("<img").contains("&lt;img");
        assertThat(dao.getItem(0).getLinkTitle()).isEqualTo("<img src=x onerror=alert(1)>");
    }

    @Test
    @DisplayName("should keep the heading but add no row when no doctor is recorded")
    void shouldAddNoRow_whenNoDoctorRecorded() {
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        EctDisplayPatientDoctorController.fillPanel(dao, "Referring Doctor", " ", "/carlos", "7", "rDoc");

        assertThat(dao.getLeftHeading()).isEqualTo("Referring Doctor");
        assertThat(dao.numItems()).isZero();
    }

    @Test
    @DisplayName("should give each panel its own OSCAR 19 command name")
    void shouldUseOscarCommandNames_forEachPanel() {
        assertThat(EctDisplayFamilyDoctorController.CMD).isEqualTo("fDoc");
        assertThat(EctDisplayReferringDoctorController.CMD).isEqualTo("rDoc");
    }

    @Test
    @DisplayName("should head the Family Doctor panel as such and ask the resolver for the family doctor")
    void shouldReadFamilyDoctor_inFamilyDoctorPanel() {
        EchartPatientDoctorResolver resolver = mock(EchartPatientDoctorResolver.class);
        LoggedInInfo viewer = mock(LoggedInInfo.class);
        Demographic patient = new Demographic();
        when(resolver.familyDoctorName(viewer, patient)).thenReturn("FAKE-Fam, FAKE-Fiona");
        createAndRegisterMock(SecurityInfoManager.class); // the base panel reads it from Spring
        EctDisplayFamilyDoctorController panel = newController(EctDisplayFamilyDoctorController.class, mock(DemographicManager.class), resolver);

        assertThat(panel.getCmd()).isEqualTo("fDoc");
        assertThat(panel.headingKey()).isEqualTo("demographic.procontact.role.familyDoctor");
        assertThat(panel.doctorName(resolver, viewer, patient)).isEqualTo("FAKE-Fam, FAKE-Fiona");
    }

    @Test
    @DisplayName("should head the Referring Doctor panel as such and ask the resolver for the referring doctor")
    void shouldReadReferringDoctor_inReferringDoctorPanel() {
        EchartPatientDoctorResolver resolver = mock(EchartPatientDoctorResolver.class);
        LoggedInInfo viewer = mock(LoggedInInfo.class);
        Demographic patient = new Demographic();
        when(resolver.referringDoctorName(viewer, patient)).thenReturn("FAKE-Ref, FAKE-Rory");
        createAndRegisterMock(SecurityInfoManager.class); // the base panel reads it from Spring
        EctDisplayReferringDoctorController panel = newController(EctDisplayReferringDoctorController.class, mock(DemographicManager.class), resolver);

        assertThat(panel.getCmd()).isEqualTo("rDoc");
        assertThat(panel.headingKey()).isEqualTo("demographic.procontact.role.referringDoctor");
        assertThat(panel.doctorName(resolver, viewer, patient)).isEqualTo("FAKE-Ref, FAKE-Rory");
    }

    @Test
    @DisplayName("should file a document under its type, or the shared folder when it has none")
    void shouldFileDocument_underTypeOrSharedFolder() {
        assertThat(EctDisplayDocsController.folderFor(" consult ", "Other")).isEqualTo("consult");
        assertThat(EctDisplayDocsController.folderFor("", "Other")).isEqualTo("Other");
        assertThat(EctDisplayDocsController.folderFor(null, "Other")).isEqualTo("Other");
    }

    @Test
    @DisplayName("should default a navigation row to no folder and to an unfiled panel")
    void shouldDefaultToNoFolder_andUnfiledPanel() {
        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
        item.setFolder(null);

        assertThat(item.getFolder()).isEmpty();
        assertThat(new NavBarDisplayDAO().isFiledInFolders()).isFalse();
    }
}
