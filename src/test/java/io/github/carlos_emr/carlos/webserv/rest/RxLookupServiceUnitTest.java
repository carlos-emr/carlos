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
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.managers.DrugLookUp;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.DrugLookupResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.DrugResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Field;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RxLookupService} privilege enforcement.
 *
 * <p>Verifies that the drug-lookup endpoints enforce the {@code _rx} security object
 * before performing any drug-product database lookup or instruction parsing.</p>
 *
 * @see RxLookupService
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("RxLookupService Unit Tests")
@Tag("unit")
@Tag("fast")
class RxLookupServiceUnitTest extends CarlosUnitTestBase {

    @Mock
    private DrugLookUp mockDrugLookUpManager;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    private RxLookupService service;

    // Public JSON properties of the released catalogue product and ingredient.
    private record ReleasedIngredient(String name, Double strength, String unit) {}
    private record ReleasedProduct(Integer id, Integer regionalId, String atc, String form, Boolean active,
            String name, Integer category, String genericName, java.util.List<ReleasedIngredient> components) {}

    @BeforeEach
    void setUp() throws Exception {
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("101");
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setIp("127.0.0.1");

        final LoggedInInfo capturedInfo = loggedInInfo;
        service = new RxLookupService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return capturedInfo;
            }
        };

        inject("drugLookUpManager", mockDrugLookUpManager);
        inject("securityInfoManager", mockSecurityInfoManager);
    }

    private void inject(String fieldName, Object value) throws Exception {
        Field field = RxLookupService.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(service, value);
    }

    @Test
    @DisplayName("should perform search when caller has _rx read privilege")
    @Tag("read")
    void shouldPerformSearch_whenCallerHasReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), any())).thenReturn(true);
        when(mockDrugLookUpManager.search("aspirin")).thenReturn(Collections.<DrugSearchTo1>emptyList());

        DrugLookupResponse response = service.search("aspirin");

        assertThat(response.isSuccess()).isTrue();
        verify(mockDrugLookUpManager).search("aspirin");
    }

    @Test
    @DisplayName("should deny search when caller lacks _rx read privilege")
    @Tag("read")
    void shouldDenySearch_whenCallerLacksReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.search("aspirin"))
            .isInstanceOf(SecurityException.class)
            .hasMessage("missing required sec object (_rx)");

        verify(mockDrugLookUpManager, never()).search(anyString());
    }

    @Test
    @DisplayName("should return details when caller has _rx read privilege")
    @Tag("read")
    void shouldReturnDetails_whenCallerHasReadPrivilege() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), any())).thenReturn(true);
        when(mockDrugLookUpManager.details("42")).thenReturn(mock(DrugSearchTo1.class));

        DrugLookupResponse response = service.details("42");

        assertThat(response.isSuccess()).isTrue();
        verify(mockDrugLookUpManager).details("42");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "includeMedicationDetails=false", "includeMedicationDetails=true"})
    void shouldExposeRecordedIngredientStrengthOnlyOnTheDetailedWire(String query) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), any())).thenReturn(true);
        var product = new DrugSearchTo1();
        var ingredient = new DrugSearchTo1.DrugComponentTo1();
        ingredient.setName("Test ingredient");
        ingredient.setStrength(10d);
        ingredient.setRawStrength("10.0");
        ingredient.setUnit("mg");
        product.addComponent(ingredient);
        product.setComponentDataComplete(true);
        when(mockDrugLookUpManager.details("42")).thenReturn(product);
        var message = new org.springframework.mock.web.MockHttpServletRequest();
        message.setQueryString(query);
        try (var chain = org.mockito.Mockito.mockStatic(RestRequestContext.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            chain.when(RestRequestContext::current).thenReturn(message);
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            var json = mapper.readTree(mapper.writeValueAsBytes(service.details("42"))).path("drugs").get(0);
            var component = json.path("components").get(0);
            assertThat(component.path("strength").doubleValue()).isEqualTo(10d);
            assertThat(component.path("unit").textValue()).isEqualTo("mg");
            if (query.endsWith("true")) {
                assertThat(component.path("rawStrength").textValue()).isEqualTo("10.0");
                assertThat(json.path("componentDataComplete").booleanValue()).isTrue();
            } else {
                assertThat(mapper.treeToValue(json, ReleasedProduct.class).components())
                        .containsExactly(new ReleasedIngredient("Test ingredient", 10d, "mg"));
                assertThat(component.has("rawStrength")).isFalse();
                assertThat(json.has("componentDataComplete")).isFalse();
            }
        }
    }

    @Test
    @DisplayName("should deny details when caller lacks _rx read privilege")
    @Tag("read")
    void shouldDenyDetails_whenCallerLacksReadPrivilege() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.details("42"))
            .isInstanceOf(SecurityException.class)
            .hasMessage("missing required sec object (_rx)");

        verify(mockDrugLookUpManager, never()).details(anyString());
    }

    @Test
    @DisplayName("should deny instruction parsing when caller lacks _rx read privilege")
    @Tag("read")
    void shouldDenyParseInstructions_whenCallerLacksReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.parseInstructions("1 tab po daily"))
            .isInstanceOf(SecurityException.class)
            .hasMessage("missing required sec object (_rx)");
    }

    @Test
    void shouldRejectOversizedInputBeforeWhitespaceFolding_whenParsingPostedInstructions() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), any())).thenReturn(true);
        assertThat(service.parseInstructions(" ".repeat(8000)).getDrug()).isNotNull();
        assertThatThrownBy(() -> service.parseInstructions(" ".repeat(8001)))
                .isInstanceOfSatisfying(RestBadRequestException.class,
                        failure -> assertThat(failure.getStatus()).isEqualTo(400));
    }

    @Test
    @DisplayName("should parse instructions when caller has _rx read privilege")
    @Tag("read")
    void shouldParseInstructions_whenCallerHasReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), any())).thenReturn(true);

        DrugResponse response = service.parseInstructions("1 tab po daily");

        assertThat(response).isNotNull();
        assertThat(response.getDrug()).isNotNull();
    }

    @Test
    @DisplayName("should log readable error messages without query text when DrugRef lookup throws")
    @Tag("read")
    void shouldLogReadableErrorMessages_whenLookupThrowsException() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), any())).thenReturn(true);
        when(mockDrugLookUpManager.search("sensitive-search")).thenThrow(
                new RuntimeException("backend error for sensitive-search", new IllegalArgumentException("26746")));
        when(mockDrugLookUpManager.details("26746")).thenThrow(new RuntimeException("details error for 26746"));

        try (LogCapture capture = LogCapture.forLogger(RxLookupService.class)) {
            DrugLookupResponse searchResp = service.search("sensitive-search");
            DrugLookupResponse detailsResp = service.details("26746");

            assertThat(searchResp.isSuccess()).isFalse();
            assertThat(searchResp.getMessage()).isEqualTo("Failed to complete lookup!");
            assertThat(detailsResp.isSuccess()).isFalse();
            assertThat(detailsResp.getMessage()).isEqualTo("Failed to complete lookup!");
            assertThat(capture.messages())
                .containsExactly("Drug lookup search failed", "Drug lookup details failed")
                .allSatisfy(msg -> assertThat(msg)
                    .doesNotContain("sensitive-search", "26746", "[Ljava.lang.StackTraceElement;"));
            assertThat(capture.events()).allSatisfy(event -> assertThat(event.getThrown())
                    .hasMessageContaining("RuntimeException")
                    .hasMessageNotContainingAny("sensitive-search", "26746"));
            assertThat(capture.events().getFirst().getThrown().getCause())
                    .hasMessageContaining("IllegalArgumentException").hasMessageNotContaining("26746");
        }
    }
}
