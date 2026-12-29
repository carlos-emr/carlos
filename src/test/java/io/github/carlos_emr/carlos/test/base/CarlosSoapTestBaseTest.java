/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.test.base;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.handler.MessageContext;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import jakarta.jws.WebService;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.AbstractWs;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;

/** Pins SOAP marshalling, static-mock visibility, fault propagation and endpoint isolation. */
class CarlosSoapTestBaseTest extends CarlosSoapTestBase {
    @Mock private ProbeDependency dependency;
    private final String identity = UUID.randomUUID().toString();

    @Override protected Object getServiceBean() {
        registerMock(ProbeDependency.class, dependency);
        return new ProbeService(identity);
    }
    @Override protected Class<?> getServiceInterface() { return ProbeService.class; }

    @Test
    void shouldInvokeStaticMockOnCallerThread_throughSoap() {
        Thread caller = Thread.currentThread();
        when(dependency.value()).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isSameAs(caller);
            return "soap-wire-marker";
        });
        assertThat(createClient(ProbeService.class).dependency()).isEqualTo("soap-wire-marker");
    }

    @Test
    void shouldInjectAuthenticatedRequest_throughSoap() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        assertThat(createClient(ProbeService.class).auth()).isEqualTo("999998");
    }

    @Test
    void shouldScopeRequestAndResponseHeadersToEachClientCall() {
        ProbeService client = createClient(ProbeService.class);
        var provider = (BindingProvider) client;
        provider.getRequestContext().put(MessageContext.HTTP_REQUEST_HEADERS,
                Map.of("x-carlos-xml-profile", List.of("moxy-legacy")));
        assertThat(client.profile()).isEqualTo("moxy-legacy");
        var headers = (Map<?, ?>) provider.getResponseContext().get(MessageContext.HTTP_RESPONSE_HEADERS);
        assertThat(headers.get(XmlWireProfile.HEADER)).isEqualTo(List.of("moxy-legacy"));
        assertThat(XmlWireProfile.current()).isEqualTo(XmlWireProfile.PUBLISHED);
        assertThat(createClient(ProbeService.class).profile()).isEqualTo("published");

        provider.getRequestContext().remove(MessageContext.HTTP_REQUEST_HEADERS);
        assertThat(client.profile()).isEqualTo("published");
        headers = (Map<?, ?>) provider.getResponseContext().get(MessageContext.HTTP_RESPONSE_HEADERS);
        assertThat(headers.get(XmlWireProfile.HEADER)).isEqualTo(List.of("published"));
    }

    @Test
    void shouldPropagateServiceFailure_asSoapFault() {
        when(dependency.value()).thenThrow(new IllegalStateException("deliberate fixture failure"));
        ProbeService proxy = createClient(ProbeService.class);
        assertThatThrownBy(proxy::dependency).isInstanceOf(SOAPFaultException.class)
                .hasMessageContaining("deliberate fixture failure");
    }

    @Test
    void shouldKeepTwoInstancesIsolated_andReleaseOnlyTheirOwnResources() throws Exception {
        CarlosSoapTestBaseTest other = new CarlosSoapTestBaseTest();
        try {
            other.setUpSoapEndpoint();
            assertThat(other.getServiceAddress()).isNotEqualTo(getServiceAddress());
            assertThat(createClient(ProbeService.class).instance()).isEqualTo(identity);
            assertThat(other.createClient(ProbeService.class).instance()).isEqualTo(other.identity);
        } finally {
            other.tearDownSoapEndpoint();
        }
        assertThat(createClient(ProbeService.class).instance()).isEqualTo(identity);
    }

    public interface ProbeDependency { String value(); }

    @WebService
    public static class ProbeService extends AbstractWs {
        private final String identity;
        public ProbeService() { this(""); }
        public ProbeService(String identity) { this.identity = identity; }
        public String dependency() { return SpringUtils.getBean(ProbeDependency.class).value(); }
        public String auth() { return getLoggedInInfo().getLoggedInProviderNo(); }
        public String profile() { return XmlWireProfile.current().wireName(); }
        public String instance() { return identity; }
    }
}
