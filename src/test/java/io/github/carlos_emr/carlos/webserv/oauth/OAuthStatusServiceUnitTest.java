/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.ws.rs.core.HttpHeaders;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What {@code GET /ws/services/oauth/info} tells an outside application about the provider who
 * approved it. The route needs no scope, so its answer may hold nothing that a scope protects.
 */
@Tag("unit")
@Tag("security")
@Tag("oauth")
@DisplayName("OAuth status answer")
class OAuthStatusServiceUnitTest extends CarlosUnitTestBase {

    private final HttpHeaders headers = mock(HttpHeaders.class);
    private OAuthStatusService service;

    @BeforeEach
    void setUp() {
        Provider provider = new Provider();
        provider.setProviderNo("FAKE-41");
        provider.setFirstName("FAKE-Ada");
        provider.setLastName("FAKE-Nguyen");
        provider.setProviderType("doctor");
        provider.setOhipNo("WITHHELD-ohip");
        provider.setBillingNo("WITHHELD-billing");
        provider.setRmaNo("WITHHELD-rma");
        provider.setHsoNo("WITHHELD-hso");
        provider.setPractitionerNo("WITHHELD-practitioner");
        provider.setAddress("WITHHELD-address");
        provider.setPhone("WITHHELD-phone");
        provider.setWorkPhone("WITHHELD-workPhone");
        provider.setEmail("WITHHELD-email");
        provider.setComments("WITHHELD-comments");
        provider.setSupervisor("WITHHELD-supervisor");
        provider.setLastUpdateUser("WITHHELD-lastUpdateUser");
        provider.setSex("F");
        provider.setDob(new Date(0));

        LoggedInInfo caller = new LoggedInInfo();
        caller.setLoggedInProvider(provider);
        service = new OAuthStatusService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return caller;
            }
        };
        ServiceAccessToken token = new ServiceAccessToken();
        token.setScopes("appointment.read note.read");
        ServiceAccessTokenDao tokens = mock(ServiceAccessTokenDao.class);
        when(tokens.findByTokenId("fake-token")).thenReturn(token);
        injectDependency(service, "serviceAccessTokenDao", tokens);
        when(headers.getHeaderString("Authorization"))
                .thenReturn("OAuth oauth_consumer_key=\"fake-client\", oauth_token=\"fake-token\"");
    }

    @Test
    @DisplayName("should name the approving provider by number, name and type and hold nothing else of the record")
    void shouldGiveNumberNameAndTypeOnly_forTheApprovingProvider() throws Exception {
        String answer = service.oauthInfo(headers);

        JsonNode provider = new ObjectMapper().readTree(answer).path("providers");
        assertThat(provider.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "providerNo", "firstName", "lastName", "fullName", "formattedName", "providerType");
        assertThat(provider.path("providerNo").asText()).isEqualTo("FAKE-41");
        assertThat(provider.path("firstName").asText()).isEqualTo("FAKE-Ada");
        assertThat(provider.path("lastName").asText()).isEqualTo("FAKE-Nguyen");
        assertThat(provider.path("fullName").asText()).isEqualTo("FAKE-Ada FAKE-Nguyen");
        assertThat(provider.path("formattedName").asText()).isEqualTo("FAKE-Nguyen, FAKE-Ada");
        assertThat(provider.path("providerType").asText()).isEqualTo("doctor");
        assertThat(answer).doesNotContain("WITHHELD");
    }

    @Test
    @DisplayName("should still give the login and the scopes of the token")
    void shouldGiveLoginAndScopes_forTheTokenOfTheRequest() throws Exception {
        JsonNode answer = new ObjectMapper().readTree(service.oauthInfo(headers));

        assertThat(answer.fieldNames()).toIterable().containsExactlyInAnyOrder("providers", "login", "roles");
        assertThat(answer.path("login").asText()).isEqualTo("FAKE-41");
        assertThat(answer.path("roles")).extracting(JsonNode::asText).containsExactly("appointment.read", "note.read");
    }
}
