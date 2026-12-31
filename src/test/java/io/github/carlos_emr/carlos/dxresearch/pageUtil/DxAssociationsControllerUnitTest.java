/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.dxresearch.service.DxAssociationRebuildService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockMultipartHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The addresses of the associations; {@link DxAssociationsUploadJspIntegrationTest} sends files to their page. */
@Tag("unit")
@Tag("dxresearch")
class DxAssociationsControllerUnitTest extends CarlosUnitTestBase {

    private static final String BASE = "/oscarResearch/oscarDxResearch/";

    private SecurityInfoManager rights;
    private DxDao associations;
    private DxAssociationRebuildService rebuildService;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        associations = createAndRegisterMock(DxDao.class);
        rebuildService = createAndRegisterMock(DxAssociationRebuildService.class);
        pages = PageServletFixture.withRegisteredMocks(DxAssociationsController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    private void grant(String level) {
        when(rights.hasPrivilege(any(), eq("_dxresearch"), eq(level), isNull())).thenReturn(true);
    }

    private void grantAdministration() {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
    }

    private MockHttpServletResponse send(String method, String address) throws Exception {
        return pages.send(pages.signedIn(method, BASE + address));
    }

    @ParameterizedTest
    @CsvSource({"GET, dxResearchLoadAssociations, w", "GET, dxResearchListAssociations, w", "GET, dxResearchExportAssociations, w",
            "POST, dxResearchUploadAssociations, r", "POST, dxResearchRebuildAssociations, r", "POST, dxResearchClearAssociations, w"})
    void shouldRefuse_withoutTheRightOfTheOperation(String method, String address, String otherRight) throws Exception {
        grant(otherRight);
        grantAdministration();

        assertThat(send(method, address).getStatus()).isEqualTo(403);
        verifyNoInteractions(associations, rebuildService);
    }

    /** The list and the entries it makes belong to the whole clinic. */
    @ParameterizedTest
    @CsvSource({"dxResearchClearAssociations, u", "dxResearchRebuildAssociations, w"})
    void shouldRefuseClinicWideChanges_withoutTheRightToAdminister(String address, String right) throws Exception {
        grant(right);

        assertThat(send("POST", address).getStatus()).isEqualTo(403);
        verifyNoInteractions(associations, rebuildService);
        logActionMock.verifyNoInteractions();
    }

    /** A file takes the place of the stored list only when that is chosen, and only for an administrator. */
    @ParameterizedTest
    @CsvSource({"true, 403", ", 200"})
    void shouldStoreNothing_whenTheListMayNotBeReplaced(String replace, int status) throws Exception {
        grant("w");
        MockHttpServletRequest signedIn = pages.signedIn("POST", BASE + "dxResearchUploadAssociations");
        MockMultipartHttpServletRequest upload = new MockMultipartHttpServletRequest(signedIn.getServletContext());
        upload.setRequestURI(signedIn.getRequestURI());
        upload.setContextPath(signedIn.getContextPath());
        upload.setServletPath(signedIn.getServletPath());
        upload.setSession(signedIn.getSession());
        upload.addFile(new MockMultipartFile("file", "FAKE.csv", "text/csv",
                "Issue Type,Issue,Registry Type,Registry\r\nicd9,2500,icd9,250\r\n".getBytes(StandardCharsets.UTF_8)));
        if (replace != null) {
            upload.setParameter("replace", replace);
        }

        assertThat(pages.send(upload).getStatus()).isEqualTo(status);

        if (status == 200) {
            assertThat(upload.getAttribute("actionErrors")).asInstanceOf(LIST).hasSize(1);
        }
        verifyNoInteractions(associations, rebuildService);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldListEveryAssociation_withTheDescriptionsOfItsCodes() throws Exception {
        grant("r");
        when(associations.findAllAssociations()).thenReturn(List.of(association("icd10", "FAKE1", "icd9", "250")));
        when(associations.findCodingSystemDescription("icd9", "250"))
                .thenReturn(List.<Object[]>of(new Object[]{"250", "FAKE DIAGNOSIS"}));

        MockHttpServletResponse response = send("GET", "dxResearchListAssociations");

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("\"code\":\"FAKE1\"", "\"description\":null",
                "\"dxCode\":\"250\"", "\"dxDescription\":\"FAKE DIAGNOSIS\"");
    }

    @Test
    void shouldExportALineOfTitles_andOneForEachAssociation() throws Exception {
        grant("r");
        when(associations.findAllAssociations()).thenReturn(List.of(association("icd10", "FAKE1", "icd9", "250")));

        MockHttpServletResponse response = send("GET", "dxResearchExportAssociations");

        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"dx_associations.csv\"");
        assertThat(response.getContentAsString()).isEqualToNormalizingNewlines("""
                Issue List Code Type,Issue List Code,Disease Registry Code Type,Disease Registry Code
                icd10,FAKE1,icd9,250
                """);
    }

    @Test
    void shouldSayHowManyWereRemoved_whenTheListIsCleared() throws Exception {
        grant("u");
        grantAdministration();
        when(associations.removeAssociations()).thenReturn(3);

        assertThat(send("POST", "dxResearchClearAssociations").getContentAsString()).isEqualTo("{\"recordsUpdated\":3}");
        logActionMock.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq(LogConst.DELETE), eq("DxAssociation"),
                isNull(), isNull(), eq("clear removed=3")));
    }

    @Test
    void shouldSayHowManyIssuesMatched_whenTheRegistryEntriesAreRebuilt() throws Exception {
        grant("w");
        grantAdministration();
        when(rebuildService.rebuildAssociatedDiagnoses(argThat(user -> "999998".equals(user.getLoggedInProviderNo()))))
                .thenReturn(3);

        assertThat(send("POST", "dxResearchRebuildAssociations").getContentAsString()).isEqualTo("{\"recordsAdded\":3}");
    }

    private static DxAssociation association(String codeType, String code, String dxCodeType, String dxCode) {
        DxAssociation association = new DxAssociation();
        association.setCodeType(codeType);
        association.setCode(code);
        association.setDxCodeType(dxCodeType);
        association.setDxCode(dxCode);
        return association;
    }
}
