/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.Icd10Dao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.commn.model.Icd10;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** Each search of diagnosis codes has an address, and any page that shares them may ask. */
@Tag("unit")
@Tag("dxresearch")
class DxCodeSearchJsonControllerUnitTest {

    private final Icd9Dao icd9 = mock(Icd9Dao.class);
    private final Icd10Dao icd10 = mock(Icd10Dao.class);
    private final DiagnosticCodeDao msp = mock(DiagnosticCodeDao.class);
    private final CodingSystemManager codingSystems = mock(CodingSystemManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;

    @BeforeEach
    void start() {
        pages = PageServletFixture.with(rights, DxCodeSearchJsonController.class,
                () -> new DxCodeSearchJsonController(icd9, icd10, msp, codingSystems));
        grant("_dxresearch");
    }

    @AfterEach
    void stop() {
        pages.close();
    }

    private void grant(String right) {
        when(rights.hasPrivilege(any(), eq(right), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);
    }

    private MockHttpServletResponse ask(String method, String address, String... keywordAndSystem) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        if (keywordAndSystem.length > 0) {
            request.setParameter("keyword", keywordAndSystem[0]);
        }
        if (keywordAndSystem.length > 1) {
            request.setParameter("codeSystem", keywordAndSystem[1]);
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    @DisplayName("should list the codes of the system that the address names")
    void shouldListCodes_ofTheSystemOfTheAddress(String method) throws Exception {
        when(icd9.getIcd9("fake")).thenReturn(List.of(new Icd9("401", "FAKE HYPERTENSION")));
        Icd10 tenth = new Icd10();
        tenth.setCode("I10");
        tenth.setDescription("FAKE TENTH");
        when(icd10.searchCode("fake")).thenReturn(List.of(tenth));
        DiagnosticCode billed = new DiagnosticCode();
        billed.setCode("25B");
        billed.setDescription("FAKE BILLED");
        when(msp.search("fake")).thenReturn(List.of(billed));

        MockHttpServletResponse ninth = ask(method, "/dxCodeSearchICD9JSON", " fake ");

        assertThat(ninth.getContentType()).startsWith("application/json");
        assertThat(ninth.getContentAsString()).startsWith("[{").contains("\"code\":\"401\"", "FAKE HYPERTENSION")
                .doesNotContain("hibernateLazyInitializer");
        assertThat(ask(method, "/dxCodeSearchICD10JSON", " fake ").getContentAsString()).contains("I10", "FAKE TENTH");
        assertThat(ask(method, "/dxCodeSearchMSPJSON", " fake ").getContentAsString()).contains("25B", "FAKE BILLED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/dxCodeSearchICD9JSON", "/dxCodeSearchICD10JSON", "/dxCodeSearchMSPJSON"})
    @DisplayName("should answer with an empty object, which the scripts take for an empty list")
    void shouldAnswerEmptyObject_whenNothingIsFound(String address) throws Exception {
        assertThat(ask("POST", address, "fake").getContentAsString()).isEqualTo("{}");
        assertThat(ask("POST", address).getContentAsString()).isEqualTo("{}");
    }

    @Test
    @DisplayName("should say whether a code system knows a code")
    void shouldSayWhetherCodeExists_forTheChosenSystem() throws Exception {
        when(codingSystems.isCodeAvailable("msp", "25B")).thenReturn(true);

        assertThat(ask("POST", "/dxCodeValidateJSON", " 25B ", "msp").getContentAsString()).isEqualTo("{\"dxvalid\":true}");
        assertThat(ask("POST", "/dxCodeValidateJSON", "25B", "icd9").getContentAsString()).isEqualTo("{\"dxvalid\":false}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_rx", "_billing", "_report", "_admin.reporting"})
    @DisplayName("should answer everybody who may open one of the pages that share the searches")
    void shouldAnswer_forTheRightOfAnyPage(String right) throws Exception {
        when(rights.hasPrivilege(any(), eq("_dxresearch"), any(), isNull())).thenReturn(false);
        assertThat(ask("POST", "/dxCodeSearchICD9JSON", "fake").getStatus()).isEqualTo(403);
        assertThat(ask("POST", "/dxCodeValidateJSON", "401", "icd9").getStatus()).isEqualTo(403);
        verifyNoInteractions(icd9, codingSystems);

        grant(right);

        assertThat(ask("POST", "/dxCodeSearchICD9JSON", "fake").getContentAsString()).isEqualTo("{}");
    }
}
