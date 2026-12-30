/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.List;
import java.util.Vector;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("rx")
class RxAllergySearchJsonUnitTest {

    static Stream<Arguments> searches() {
        return Stream.of("/rx/searchAllergy", "/rx/searchAllergy2", "/carlosrx/searchAllergy", "/carlosrx/searchAllergy2")
                .flatMap(path -> Stream.of("GET", "POST").map(method -> Arguments.of(method, path)));
    }

    @ParameterizedTest
    @MethodSource("searches")
    void shouldRefuseANumberInsteadOfAnObject_beforeLookingUpAllergens(String method, String path) throws Exception {
        assertRefused(method, path, "1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "", "{", "{\"type1\":{}}", "{} 1"})
    void shouldRefuseUnreadableSearchCriteria_withoutFallingBackToTheForm(String json) throws Exception {
        assertRefused("POST", "/rx/searchAllergy", json);
    }

    private void assertRefused(String method, String path, String json) throws Exception {
        try (var references = mockConstruction(RxDrugRef.class)) {
            MockHttpServletResponse response = send(method, path, json);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(references.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @MethodSource("searches")
    void shouldUseTheJsonSearchAndIgnoreExtraReactionFields_whenBothFormsArePresent(String method, String path)
            throws Exception {
        String json = """
                {"searchString":"FAKE + & %","type2":true,"type3":true,"reactionDescription":"FAKE","submit":"Search"}
                """;
        try (var references = mockConstruction(RxDrugRef.class, (reference, context) ->
                when(reference.list_search_element_select_categories(any(), any(), anyBoolean()))
                        .thenReturn(new Vector<>()))) {
            MockHttpServletResponse response = send(method, path, json);

            assertThat(response.getStatus()).isEqualTo(200);
            String workspace = path.startsWith("/carlosrx/") ? "carlosrx" : "rx";
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + workspace + "/ChooseAllergy2.jsp");
            assertThat(references.constructed()).hasSize(1);
            verify(references.constructed().getFirst()).list_search_element_select_categories(
                    eq("FAKE + & %"), eq(new Vector<>(List.of("11", "12", "14"))), anyBoolean());
        }
    }

    private MockHttpServletResponse send(String method, String path, String json) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_allergy"), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, RxSearchAllergyController.class,
                RxSearchAllergyController::new)) {
            var request = pages.signedIn(method, path);
            request.setParameter("searchString", "FAKE ordinary form");
            request.setParameter("type1", "true");
            request.setParameter("jsonData", json);
            return pages.send(request);
        }
    }
}
