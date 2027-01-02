/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Privilege and method contract of {@link ChartSpaceBlockController}, serving the Allergies block, through
 * {@link CarlosWebTestBase}, with a deny-all default.
 *
 * <p>The request validator and the loader are real, wired to the base class's
 * mock {@code SecurityInfoManager}. {@code AllergyManager} is a mock: the real
 * bean receives its own {@code SecurityInfoManager} through a field that
 * {@code CarlosWebTestBase} does not re-inject, and H2 has no seeded
 * allergies, so a real manager would prove nothing here.</p>
 *
 * @since 2026-10-09
 */
@DisplayName("ChartSpaceBlockController tests")
@Tag("integration")
@Tag("chartspace")
class ChartSpaceBlockControllerIntegrationTest extends CarlosWebTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    private AllergyManager allergyManager;
    private CaseManagementManager caseManagementManager;
    private PageServletFixture pages;

    @BeforeEach
    void setUpAction() {
        // Deny-all default so each test must grant the specific privileges it relies on.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any()))
                .thenReturn(false);
        mockRequest = new MockHttpServletRequest("GET", "/carlos/encounter/chartspace/block");
        mockRequest.setContextPath("/carlos");
        mockRequest.setServletPath("/encounter/chartspace/block");
        mockRequest.setSession(mockSession);
        // Record access and program domain are allowed by default; _eChart r stays per-test.
        caseManagementManager = mock(CaseManagementManager.class);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        allowPrivilege("_demographic", "r");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), any())).thenReturn(true);
        when(caseManagementManager.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        addRequestParameter("demographicNo", "2");
        addRequestParameter("id", AllergyBlockLoader.BLOCK_ID);
        allergyManager = mock(AllergyManager.class);
        ChartSpaceBlockController controller = new ChartSpaceBlockController(
                new ChartSpaceRequestValidator(mockSecurityInfoManager, caseManagementManager),
                allergiesOnly(), mock(ChartSpaceWidgetResolver.class), ChartSpaceRoleChecks.legacy(mockSecurityInfoManager),
                mock(ChartSpaceAddActions.class));
        pages = PageServletFixture.with(mockSecurityInfoManager, ChartSpaceBlockController.class, () -> controller);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    private void send() throws Exception {
        mockResponse = pages.send(mockRequest);
    }

    /** A resolver holding only the real Allergies loader, wired to the deny-all security mock. */
    private ChartSpaceBlockResolver allergiesOnly() {
        return new ChartSpaceBlockResolver(java.util.List.of(
                new AllergyBlockLoader(mockSecurityInfoManager, allergyManager, mock(PartialDateDao.class))));
    }

    @Test
    @DisplayName("should return NO_ACCESS json when _eChart is granted but _allergy is denied")
    void shouldReturnNoAccessJson_whenEChartGrantedButAllergyDenied() throws Exception {
        allowPrivilege("_eChart", "r");

        send();

        assertThat(status()).isEqualTo("NO_ACCESS");
        verifyNoInteractions(allergyManager);
    }

    @Test
    @DisplayName("should return EMPTY json when both privileges are granted and there is no data")
    void shouldReturnEmptyJson_whenBothGrantedAndNoData() throws Exception {
        allowPrivilege("_eChart", "r");
        allowPrivilege("_allergy", "r");
        when(allergyManager.getActiveAllergies(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.eq(2)))
                .thenReturn(List.of());

        send();

        assertThat(status()).isEqualTo("EMPTY");
    }

    @Test
    @DisplayName("should return OK json with rows when both privileges are granted")
    void shouldReturnOkJson_whenBothGrantedAndData() throws Exception {
        allowPrivilege("_eChart", "r");
        allowPrivilege("_allergy", "r");
        Allergy latex = new Allergy();
        latex.setDescription("Latex");
        when(allergyManager.getActiveAllergies(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.eq(2)))
                .thenReturn(List.of(latex));

        send();

        JsonNode body = JSON.readTree(mockResponse.getContentAsString());
        assertThat(body.get("status").asText()).isEqualTo("OK");
        assertThat(body.get("items").get(0).get("description").asText()).isEqualTo("Latex");
    }

    @Test
    @DisplayName("should deny when _eChart read is missing, even with _allergy granted")
    void shouldThrowSecurityException_whenEChartReadMissing() throws Exception {
        allowPrivilege("_allergy", "r");

        send();

        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verifySecurityCheck("_eChart", "r");
        verifyNoInteractions(allergyManager);
    }

    @Test
    @DisplayName("should return 405 on POST")
    void shouldReturn405_onPost() throws Exception {
        allowPrivilege("_eChart", "r");
        allowPrivilege("_allergy", "r");
        mockRequest.setMethod("POST");

        send();

        assertThat(mockResponse.getStatus()).isEqualTo(405);
        verifyNoInteractions(allergyManager);
    }

    private String status() throws Exception {
        return JSON.readTree(mockResponse.getContentAsString()).get("status").asText();
    }
}
