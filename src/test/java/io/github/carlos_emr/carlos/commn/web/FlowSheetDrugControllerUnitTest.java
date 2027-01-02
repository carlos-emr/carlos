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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDrugDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDxDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetDrug;
import io.github.carlos_emr.carlos.commn.model.FlowSheetDx;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The flowsheet's left panel links a diagnosis or a current drug to the flowsheet (issue #4974): the link is saved
 * once, the answer is a redirect back to the flowsheet, and the page shows a linked drug as linked instead of offering
 * it again.
 *
 * @since 2026-10-18
 */
@DisplayName("FlowSheetDrugController - flowsheet diagnosis and drug links")
@Tag("unit")
@Tag("clinical")
class FlowSheetDrugControllerUnitTest extends CarlosUnitTestBase {

    private static final String DRUG = "/encounter/oscarMeasurements/FlowSheetLinkDrug";
    private static final String DIAGNOSIS = "/encounter/oscarMeasurements/FlowSheetLinkDiagnosis";
    private static final String FLOWSHEET = "/carlos/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=10&template=";

    private FlowSheetDrugDao drugs;
    private FlowSheetDxDao diagnoses;
    private SecurityInfoManager security;
    private PageServletFixture pages;

    @BeforeEach
    void prepare() {
        drugs = createAndRegisterMock(FlowSheetDrugDao.class);
        diagnoses = createAndRegisterMock(FlowSheetDxDao.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), eq(10))).thenReturn(true);
        when(drugs.getFlowSheetDrugs(any(), any())).thenReturn(List.of());
        when(diagnoses.getFlowSheetDxMap(any(), any())).thenReturn(new HashMap<>());
        pages = PageServletFixture.withRegisteredMocks(FlowSheetDrugController.class);
    }

    @AfterEach
    void release() {
        pages.close();
    }

    private MockHttpServletResponse send(String verb, String address, Map<String, String> changed) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, address);
        Map.of("flowsheet", "diab2", "demographic", "10", "dxCode", "250", "dxCodeType", "icd9", "atcCode", "C10AA05")
                .forEach(request::setParameter);
        changed.forEach(request::setParameter);
        return pages.send(request);
    }

    @Test
    void shouldRedirectToTheFlowsheet_whenADiagnosisIsLinked() throws Exception {
        assertThat(send("POST", DIAGNOSIS, Map.of()).getRedirectedUrl()).isEqualTo(FLOWSHEET + "diab2");

        ArgumentCaptor<FlowSheetDx> saved = ArgumentCaptor.forClass(FlowSheetDx.class);
        verify(diagnoses).persist(saved.capture());
        assertThat(saved.getValue().getFlowsheet()).isEqualTo("diab2");
        assertThat(saved.getValue().getDemographicNo()).isEqualTo(10);
        assertThat(saved.getValue().getDxCode()).isEqualTo("250");
        assertThat(saved.getValue().getDxCodeType()).isEqualTo("icd9");
        assertThat(saved.getValue().getProviderNo()).isEqualTo("999998");
    }

    @Test
    void shouldRedirectToTheFlowsheet_whenADrugIsLinked() throws Exception {
        assertThat(send("POST", DRUG, Map.of()).getRedirectedUrl()).isEqualTo(FLOWSHEET + "diab2");

        ArgumentCaptor<FlowSheetDrug> saved = ArgumentCaptor.forClass(FlowSheetDrug.class);
        verify(drugs).persist(saved.capture());
        assertThat(saved.getValue().getFlowsheet()).isEqualTo("diab2");
        assertThat(saved.getValue().getDemographicNo()).isEqualTo(10);
        assertThat(saved.getValue().getAtcCode()).isEqualTo("C10AA05");
        assertThat(saved.getValue().getProviderNo()).isEqualTo("999998");
    }

    @Test
    void shouldEncodeTheFlowsheet_inTheRedirect() throws Exception {
        assertThat(send("POST", DRUG, Map.of("flowsheet", "my sheet&x=1")).getRedirectedUrl())
                .isEqualTo(FLOWSHEET + "my+sheet%26x%3D1");
    }

    @Test
    void shouldReturnToTheFlowsheet_whenTheDiagnosisIsLinkedAlready() throws Exception {
        when(diagnoses.getFlowSheetDxMap("diab2", 10)).thenReturn(new HashMap<>(Map.of("icd9250", "999998")));

        assertThat(send("POST", DIAGNOSIS, Map.of()).getRedirectedUrl()).isEqualTo(FLOWSHEET + "diab2");

        verify(diagnoses, never()).persist(any());
    }

    @Test
    void shouldReturnToTheFlowsheet_whenTheDrugIsLinkedAlready() throws Exception {
        FlowSheetDrug existing = new FlowSheetDrug();
        existing.setAtcCode("C10AA05");
        when(drugs.getFlowSheetDrugs("diab2", 10)).thenReturn(List.of(existing));

        assertThat(send("POST", DRUG, Map.of()).getRedirectedUrl()).isEqualTo(FLOWSHEET + "diab2");

        verify(drugs, never()).persist(any());
    }

    @Test
    void shouldLinkTheDrug_whenTheFlowsheetHasOnlyAnotherOne() throws Exception {
        FlowSheetDrug other = new FlowSheetDrug();
        other.setAtcCode("A10BA02");
        when(drugs.getFlowSheetDrugs("diab2", 10)).thenReturn(List.of(other));

        send("POST", DRUG, Map.of());

        verify(drugs).persist(any(FlowSheetDrug.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {DRUG, DIAGNOSIS})
    void shouldLinkNothing_whenTheRequestIsNoPostOrTheRecordIsClosed(String address) throws Exception {
        for (String verb : List.of("GET", "HEAD", "PUT")) {
            MockHttpServletResponse response = send(verb, address, Map.of());
            assertThat(response.getStatus()).as(verb).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), eq(10))).thenReturn(false);
        assertThat(send("POST", address, Map.of()).getStatus()).isEqualTo(403);
        assertThat(send("POST", address, Map.of("dxCode", " ", "atcCode", "")).getStatus()).as("before anything else").isEqualTo(403);

        verifyNoInteractions(drugs, diagnoses);
    }

    @ParameterizedTest
    @CsvSource({"demographic,''", "demographic,abc", "demographic,0", "demographic,-1", "demographic,10x", "flowsheet,' '",
            "atcCode,''", "dxCode,' '", "dxCodeType,''"})
    void shouldLinkNothing_whenAValueIsMissingOrUnreadable(String field, String value) throws Exception {
        String address = field.startsWith("dx") ? DIAGNOSIS : DRUG;

        assertThat(send("POST", address, Map.of(field, value)).getStatus()).isEqualTo(400);

        verifyNoInteractions(drugs, diagnoses);
    }

    @Test
    @DisplayName("should show a linked drug as linked on the flowsheet instead of offering it again")
    void shouldShowLinkedDrugAsLinked_onFlowsheetPage() throws Exception {
        String page = Files.readString(resolveProjectPath(Path.of("src", "main", "webapp", "WEB-INF", "jsp",
                "encounter", "oscarMeasurements", "TemplateFlowSheetPage.jspf")), StandardCharsets.UTF_8);
        int listing = page.indexOf("id=\"rxFullListing\"");
        int linkedCodes = page.indexOf("flowSheetDrugDao.getFlowSheetDrugs(temp, Integer.parseInt(demographic_no))",
                listing);
        int loop = page.indexOf("for (int i = 0; i < arr.length; i++){", listing);
        int linkedBranch = page.indexOf("linkedAtcCodes.contains(rxAtc)", loop);
        int blankBranch = page.indexOf("rxAtc == null || rxAtc.isBlank()", linkedBranch);
        int offerBranch = page.indexOf("<% } else { %>", blankBranch);
        int saveForm = page.indexOf("/encounter/oscarMeasurements/FlowSheetLinkDrug\"", listing);
        int listEnd = page.indexOf("</ul>", loop);

        assertThat(listing).isPositive();
        assertThat(page.substring(listing, listEnd))
                .contains("getCurrentUniquePrescriptionsByPatient(Integer.parseInt(demographic_no))")
                .doesNotContain(".isCurrent()");
        assertThat(linkedCodes).as("linked ATC codes are read before the drug list").isBetween(listing, loop);
        assertThat(linkedBranch).as("a linked drug is shown before any link is offered").isBetween(loop, saveForm);
        assertThat(blankBranch).as("a drug without an ATC code is not offered").isBetween(linkedBranch, saveForm);
        assertThat(offerBranch).as("the link form is offered only in the last branch").isBetween(blankBranch, saveForm);
        assertThat(saveForm).isLessThan(listEnd);
        assertThat(page.substring(linkedBranch, blankBranch)).contains("background-color: yellow;");
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of("").toAbsolutePath().normalize();
        for (int depth = 0; depth <= 8 && current != null; depth++) {
            Path candidate = current.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}
