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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.consultation.dto.ConsultantOptionDto;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ConsultantSearchController}, the Consultant type-ahead JSON endpoint of the
 * Consultations list (issue #3976).
 *
 * @since 2026-09-30
 */
@DisplayName("ConsultantSearchController")
@Tag("unit")
@Tag("consultation")
class ConsultantSearchControllerUnitTest {

    private static final String ADDRESS = "/encounter/consultation/searchConsultants";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ConsultationRequestDao consultations = mock(ConsultationRequestDao.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_con"), eq("r"), isNull())).thenReturn(true);
        when(consultations.searchDistinctConsultants(anyString(), anyInt())).thenReturn(List.of());
        pages = PageServletFixture.with(rights, ConsultantSearchController.class,
                () -> new ConsultantSearchController(consultations));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletResponse search(String keyword) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", ADDRESS);
        if (keyword != null) {
            request.setParameter("keyword", keyword);
        }
        return pages.send(request);
    }

    private JsonNode found(String keyword) throws Exception {
        MockHttpServletResponse response = search(keyword);
        assertThat(response.getContentType()).startsWith("application/json");
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    @Test
    @DisplayName("should reject a user without _con read before searching")
    void shouldAnswer403_whenConPrivilegeMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_con"), eq("r"), isNull())).thenReturn(false);

        assertThat(search("smith").getStatus()).isEqualTo(403);
        verifyNoInteractions(consultations);
    }

    @Test
    @DisplayName("should refuse without querying when nobody is signed in")
    void shouldAnswer403_whenNobodyIsSignedIn() throws Exception {
        MockHttpServletRequest request = pages.request("GET", ADDRESS);
        request.setParameter("keyword", "smith");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(consultations);
    }

    @Test
    @DisplayName("should write label/value JSON")
    void shouldWriteLabelValueJson_whenConsultantsMatch() throws Exception {
        when(consultations.searchDistinctConsultants("smith b", ConsultantSearchController.MAX_RESULTS))
                .thenReturn(List.of(new ConsultantOptionDto(12, "Smith", "Brian"),
                        new ConsultantOptionDto(13, "Smithers", null)));

        JsonNode json = found("  smith b ");

        assertThat(json.isArray()).isTrue();
        assertThat(json).hasSize(2);
        assertThat(json.get(0).get("label").asText()).isEqualTo("Smith, Brian");
        assertThat(json.get(0).get("value").asInt()).isEqualTo(12);
        assertThat(json.get(1).get("label").asText()).isEqualTo("Smithers");
    }

    @Test
    @DisplayName("should JSON-escape specialist names instead of emitting markup")
    void shouldEscapeNames_whenSpecialistNameContainsMarkupAndQuotes() throws Exception {
        when(consultations.searchDistinctConsultants(anyString(), anyInt()))
                .thenReturn(List.of(new ConsultantOptionDto(1, "</script><img src=x onerror=alert(1)>", "\"q\"")));

        assertThat(found("evil").get(0).get("label").asText())
                .isEqualTo("</script><img src=x onerror=alert(1)>, \"q\"");
        // Quotes are escaped so a name can never break out of its JSON string.
        assertThat(search("evil").getContentAsString()).contains("\\\"q\\\"");
    }

    @Test
    @DisplayName("should cap the response at 20 consultants even if the DAO returns more")
    void shouldCapResponse_atMaxResults() throws Exception {
        when(consultations.searchDistinctConsultants("sm", 20)).thenReturn(IntStream.rangeClosed(1, 25)
                .mapToObj(number -> new ConsultantOptionDto(number, "Smith" + number, "A")).toList());

        assertThat(found("sm")).hasSize(20);
        verify(consultations).searchDistinctConsultants("sm", 20);
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @NullSource
    @ValueSource(strings = {"", " ", "s", " s "})
    @DisplayName("should return an empty array without querying for keywords under two characters")
    void shouldReturnEmptyArray_whenKeywordMissingOrTooShort(String keyword) throws Exception {
        assertThat(search(keyword).getContentAsString()).isEqualTo("[]");
        verifyNoInteractions(consultations);
    }

    @Test
    @DisplayName("should return an empty array without querying when the keyword is too long")
    void shouldReturnEmptyArray_whenKeywordTooLong() throws Exception {
        assertThat(search("a".repeat(ConsultantSearchController.MAX_KEYWORD_LENGTH + 1)).getContentAsString()).isEqualTo("[]");
        verifyNoInteractions(consultations);
    }
}
