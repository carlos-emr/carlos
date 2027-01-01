/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.test.base.CarlosSoapTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProviderPropertyTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProviderTransfer;

/**
 * SOAP endpoint tests for {@link ProviderWs} using Metro.
 *
 * @since 2026-03-31
 * @see CarlosSoapTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("soap")
@DisplayName("ProviderWs SOAP endpoint tests")
class ProviderWsEndpointTest extends CarlosSoapTestBase {

    @Mock
    private ProviderManager2 mockProviderManager;

    @Mock
    private Provider mockProvider;

    private io.github.carlos_emr.carlos.managers.SecurityInfoManager billingPolicy;

    @Override
    protected Object getServiceBean() {
        billingPolicy = createAndRegisterMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        ProviderWs ws = new ProviderWs();
        injectDependency(ws, "providerManager", mockProviderManager);
        injectDependency(ws, "securityInfoManager", billingPolicy);
        return ws;
    }

    @Override
    protected Class<?> getServiceInterface() {
        return ProviderWs.class;
    }

    @BeforeEach
    void setUpProvider() {
        when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(mockProvider);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(billingPolicy.hasPrivilege(mockLoggedInInfo, "_pref", "r", null)).thenReturn(true);
        when(mockProvider.getProviderNo()).thenReturn("999998");
        when(billingPolicy.hasPrivilege(mockLoggedInInfo, "_admin", "r", null)).thenReturn(true);
        when(mockProvider.getComments()).thenReturn("<xml_p_slppassword>FAKE</xml_p_slppassword>");
        when(mockProvider.getFirstName()).thenReturn("Test");
        when(mockProvider.getLastName()).thenReturn("Doctor");
    }

    @Test
    @DisplayName("should return logged-in provider transfer via SOAP")
    void shouldReturnLoggedInProviderTransfer_viaSoap() {
        ProviderWs proxy = createClient(ProviderWs.class);
        ProviderTransfer result = proxy.getLoggedInProviderTransfer();

        assertThat(result).isNotNull();
        assertThat(result.getProviderNo()).isEqualTo("999998");
        assertThat(result.getLastName()).isEqualTo("Doctor");
    }

    @Test
    @DisplayName("should return all four billing identifiers on SOAP detail and list responses without billing read")
    void shouldReturnAllFourBillingIdentifiers_onSoapDetailAndListResponsesWithoutBillingRead() {
        // The caller can read its own provider profile and has no billing privilege.
        when(mockProvider.getBillingNo()).thenReturn("FAKE-BILLING");
        when(mockProvider.getOhipNo()).thenReturn("FAKE-OHIP");
        when(mockProvider.getRmaNo()).thenReturn("FAKE-RMA");
        when(mockProvider.getHsoNo()).thenReturn("FAKE-HSO");
        when(mockProviderManager.getProviders(any(LoggedInInfo.class), eq(true))).thenReturn(List.of(mockProvider));
        ProviderWs proxy = createClient(ProviderWs.class);
        for (ProviderTransfer response : List.of(proxy.getLoggedInProviderTransfer(), proxy.getProviders2(true)[0],
                proxy.getProviders(true)[0])) {
            assertThat(response.getProviderNo()).isEqualTo("999998");
            assertThat(response.getComments()).isNull();
            assertThat(response.getBillingNo()).isEqualTo("FAKE-BILLING");
            assertThat(response.getOhipNo()).isEqualTo("FAKE-OHIP");
            assertThat(response.getRmaNo()).isEqualTo("FAKE-RMA");
            assertThat(response.getHsoNo()).isEqualTo("FAKE-HSO");
        }
        verify(billingPolicy).hasPrivilege(eq(mockLoggedInInfo), eq("_pref"), eq("r"), isNull());
        verify(billingPolicy, org.mockito.Mockito.times(2)).hasPrivilege(mockLoggedInInfo, "_admin", "r", null);
        verifyNoMoreInteractions(billingPolicy);
    }

    @Test
    @DisplayName("should return active providers via SOAP")
    void shouldReturnActiveProviders_viaSoap() {
        Provider provider = new Provider();
        provider.setProviderNo("100");
        provider.setFirstName("Jane");
        provider.setLastName("Smith");
        when(mockProviderManager.getProviders(any(LoggedInInfo.class), eq(true)))
            .thenReturn(List.of(provider));

        ProviderWs proxy = createClient(ProviderWs.class);
        ProviderTransfer[] results = proxy.getProviders2(true);

        assertThat(results).hasSize(1);
        assertThat(results[0].getProviderNo()).isEqualTo("100");
    }

    @ParameterizedTest(name = "rights of the account: {0}")
    @ValueSource(strings = {"_demographic,_appointment,_edoc,_lab,_rx,_billing,_pref", "_demographic,_appointment", ""})
    @DisplayName("should return each provider in the short form to an account without the administrative right")
    void shouldReturnTheShortForm_forADoctorOrReceptionistAccount(String heldRights) {
        when(billingPolicy.hasPrivilege(any(), any(), any(), any()))
                .thenAnswer(call -> List.of(heldRights.split(",")).contains(call.<String>getArgument(1)));
        when(mockProviderManager.getProviders(any(LoggedInInfo.class), eq(true)))
                .thenReturn(List.of(wholeProvider("200", "1"), wholeProvider("100", "1")));
        when(mockProviderManager.getProviders(any(LoggedInInfo.class), eq(false)))
                .thenReturn(List.of(wholeProvider("300", "0")));

        ProviderWs proxy = createClient(ProviderWs.class);

        for (ProviderTransfer[] list : List.of(proxy.getProviders2(true), proxy.getProviders(true))) {
            assertThat(list).extracting(ProviderTransfer::getProviderNo).containsExactly("200", "100");
            assertThat(list).allSatisfy(provider -> assertShortForm(provider, "1"));
        }
        for (ProviderTransfer[] list : List.of(proxy.getProviders2(false), proxy.getProviders(false))) {
            assertThat(list).extracting(ProviderTransfer::getProviderNo).containsExactly("300");
            assertThat(list).allSatisfy(provider -> assertShortForm(provider, "0"));
        }
    }

    @Test
    @DisplayName("should return the whole record except comments to an administrator account")
    void shouldReturnTheWholeRecord_forAnAdministratorAccount() {
        when(mockProviderManager.getProviders(any(LoggedInInfo.class), eq(true)))
                .thenReturn(List.of(wholeProvider("200", "1")));

        ProviderTransfer provider = createClient(ProviderWs.class).getProviders2(true)[0];

        assertThat(provider).hasNoNullFieldsOrPropertiesExcept("comments");
        assertThat(provider.getComments()).isNull();
        assertThat(provider.getPractitionerNo()).isEqualTo("FAKE-LICENCE");
    }

    @Test
    @DisplayName("should refuse the provider list to a request without a signed-in account")
    void shouldRefuseTheProviderList_withoutASignedInAccount() {
        ProviderManager2 providers = mock(ProviderManager2.class);
        ProviderWs service = spy(new ProviderWs());
        injectDependency(service, "providerManager", providers);
        doReturn(null).when(service).getLoggedInInfo();

        assertThatThrownBy(() -> service.getProviders2(true)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.getProviders(true)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(providers);
    }

    private static Provider wholeProvider(String providerNo, String status) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setFirstName("FAKE-Jane");
        provider.setLastName("FAKE-Smith");
        provider.setSpecialty("FAKE-Specialty");
        provider.setStatus(status);
        provider.setTeam("FAKE-Team");
        provider.setProviderType("doctor");
        provider.setBillingNo("FAKE-BILLING");
        provider.setOhipNo("FAKE-OHIP");
        provider.setRmaNo("FAKE-RMA");
        provider.setHsoNo("FAKE-HSO");
        provider.setComments("FAKE-comments");
        provider.setPhone("555-0100");
        provider.setWorkPhone("555-0101");
        provider.setAddress("FAKE-1 Test Street");
        provider.setEmail("fake@example.invalid");
        provider.setSex("F");
        provider.setDob(new Date(0));
        provider.setTitle("Dr.");
        provider.setProviderActivity("FAKE-Activity");
        provider.setPractitionerNo("FAKE-LICENCE");
        provider.setPractitionerNoType("CPSO");
        provider.setSignedConfidentiality(new Date(0));
        return provider;
    }

    private static void assertShortForm(ProviderTransfer provider, String status) {
        assertThat(provider.getFirstName()).isEqualTo("FAKE-Jane");
        assertThat(provider.getLastName()).isEqualTo("FAKE-Smith");
        assertThat(provider.getSpecialty()).isEqualTo("FAKE-Specialty");
        assertThat(provider.getStatus()).isEqualTo(status);
        assertThat(provider.getTeam()).isEqualTo("FAKE-Team");
        assertThat(provider.getProviderType()).isEqualTo("doctor");
        assertThat(provider.getBillingNo()).isEqualTo("FAKE-BILLING");
        assertThat(provider.getOhipNo()).isEqualTo("FAKE-OHIP");
        assertThat(provider.getRmaNo()).isEqualTo("FAKE-RMA");
        assertThat(provider.getHsoNo()).isEqualTo("FAKE-HSO");
        assertThat(provider).hasAllNullFieldsOrPropertiesExcept("providerNo", "firstName", "lastName", "specialty",
                "status", "team", "providerType", "billingNo", "ohipNo", "rmaNo", "hsoNo", "class");
    }

    @Test
    @DisplayName("should return null or empty array when no providers match (JAXB empty array serialization)")
    void shouldReturnEmptyArray_whenNoProvidersMatch() {
        when(mockProviderManager.getProviders(any(LoggedInInfo.class), eq(false)))
            .thenReturn(Collections.emptyList());

        ProviderWs proxy = createClient(ProviderWs.class);
        ProviderTransfer[] results = proxy.getProviders2(false);

        assertThat(results).isNullOrEmpty();
    }

    @Test
    @DisplayName("should return provider properties via SOAP")
    void shouldReturnProviderProperties_viaSoap() {
        when(billingPolicy.hasPrivilege(mockLoggedInInfo, "_admin", "r", null)).thenReturn(true);
        Property property = new Property();
        property.setName("rxAddress");
        property.setValue("Synthetic clinic address");
        when(mockProviderManager.getProviderProperties(any(LoggedInInfo.class), eq("100"), eq("rxAddress")))
            .thenReturn(List.of(property));

        ProviderWs proxy = createClient(ProviderWs.class);
        ProviderPropertyTransfer[] results = proxy.getProviderProperties("100", "rxAddress");

        assertThat(results).hasSize(1);
        assertThat(results[0].getValue()).isEqualTo("Synthetic clinic address");
    }
}
