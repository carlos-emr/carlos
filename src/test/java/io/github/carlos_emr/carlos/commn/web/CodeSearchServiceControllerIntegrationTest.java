/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Runs the Episode form's code search against the real code tables and the real bean names. */
@DisplayName("Episode code search")
@Tag("integration")
@Tag("clinical")
@Transactional
class CodeSearchServiceControllerIntegrationTest extends CarlosWebTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @BeforeEach
    void grantOnlyTheEpisodeFormRights() {
        // The rights of a role that may open the Episode form; it holds no administration right.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), any())).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ichppccode", " ichppccode"})
    void shouldSuggestIchppcCodes_whenThatSystemIsChosen(String codingSystem) throws Exception {
        grantAdministration();
        entityManager.createNativeQuery(
                "INSERT INTO ichppccode (ichppccode, diagnostic_code, description) VALUES ('FK1', '780', 'FAKE fever')")
                .executeUpdate();

        JsonNode suggestions = search(codingSystem, "FAKE fever");

        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(suggestions).hasSize(1);
        assertThat(suggestions.get(0).path("label").asText()).isEqualTo("FAKE fever");
        assertThat(suggestions.get(0).path("value").asText()).isEqualTo("FK1");
    }

    @Test
    void shouldSuggestIcd9Codes_withoutAdministrationRights() throws Exception {
        // The test schema gives every ICD-9 code a synonym row.
        entityManager.createNativeQuery("INSERT INTO Icd9Synonym (id, dxCode, patientFriendly) VALUES (990001, 'FK9', 'FAKE asthma')")
                .executeUpdate();
        entityManager.createNativeQuery("INSERT INTO icd9 (id, icd9, description) VALUES (990001, 'FK9', 'FAKE asthma')")
                .executeUpdate();

        assertThat(search("icd9", "FAKE asthma").get(0).path("value").asText()).isEqualTo("FK9");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "securityInfoManager", "unknown"})
    void shouldAnswerBadRequest_whenTheCodingSystemIsMissingOrUnknown(String codingSystem) throws Exception {
        grantAdministration();
        try (PageServletFixture pages = PageServletFixture.with(mockSecurityInfoManager, CodeSearchController.class,
                () -> newController(CodeSearchController.class))) {
            MockHttpServletRequest request = pages.signedIn("GET", "/CodeSearch");
            if (codingSystem != null) {
                request.addParameter("codingSystem", codingSystem);
            }
            request.addParameter("term", "fever");

            assertThat(pages.send(request).getStatus()).isEqualTo(400);
        }
    }

    @Test
    void shouldRefuse_whenPatientReadAccessIsMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), any())).thenReturn(false);
        mockRequest.addParameter("codingSystem", "icd9");

        assertThatThrownBy(() -> DeclaredRights.check(newController(CodeSearchController.class), "suggest", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
    }

    private void grantAdministration() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), any())).thenReturn(true);
    }

    private JsonNode search(String codingSystem, String term) throws Exception {
        newController(CodeSearchController.class).suggest(codingSystem, term, mockResponse);
        return new ObjectMapper().readTree(mockResponse.getContentAsString());
    }
}
