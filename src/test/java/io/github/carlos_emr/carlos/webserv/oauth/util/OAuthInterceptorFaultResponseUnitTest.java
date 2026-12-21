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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.oauth.util;

import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.MessageBodyReader;

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.endpoint.Server;
import org.apache.cxf.jaxrs.JAXRSServerFactoryBean;
import org.apache.cxf.jaxrs.client.JAXRSClientFactoryBean;
import org.apache.cxf.jaxrs.client.WebClient;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.cxf.transport.local.LocalConduit;
import org.apache.cxf.transport.local.LocalTransportFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1ExceptionMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;

/**
 * What an anonymous {@code /ws/services} caller receives (#4438).
 *
 * <p>Runs the real {@link OAuthInterceptor} in a CXF JAX-RS server on the local transport with
 * {@link OAuth1ExceptionMapper}, the provider applicationContextREST.xml registers on that server. Without
 * it, CXF's {@code JAXRSDefaultFaultOutInterceptor} writes the rejection as an XMLFault whose faultstring is
 * {@code Throwable.toString()}, naming {@code ...OAuth1Exception}: a Java class name that
 * ResponseSanitizationFilter treats as a leaked stack trace, replaced and logged at ERROR for every anonymous
 * call. (The local transport cannot render that XMLFault path, so only the mapped shape is asserted here;
 * the deployed oauth-rest-surfaces check asserts the body over HTTP.)
 */
@DisplayName("OAuthInterceptor rejection body on /ws/services")
@Tag("unit")
@Tag("security")
class OAuthInterceptorFaultResponseUnitTest extends CarlosUnitTestBase {

    /** A data resource the interceptor must never let an anonymous call reach. */
    @Path("/probe")
    public static class ProbeService {
        @GET
        @Produces(MediaType.TEXT_PLAIN)
        public String probe() {
            return "reached";
        }

        /** Takes an entity, so CXF must run a body reader before it can call this method. */
        @POST
        @Consumes(PROBE_MEDIA_TYPE)
        @Produces(MediaType.TEXT_PLAIN)
        public String accept(ProbeBody body) {
            return "reached with body read " + body.readNumber();
        }
    }

    private static final String PROBE_MEDIA_TYPE = "application/x-carlos-probe";

    /** A request entity only {@link CountingBodyReader} can build; it carries that reader's count. */
    public record ProbeBody(int readNumber) {
    }

    /** Records every time CXF asks it to deserialize a request body. */
    @Consumes(PROBE_MEDIA_TYPE)
    public static final class CountingBodyReader implements MessageBodyReader<ProbeBody> {
        private final AtomicInteger reads = new AtomicInteger();

        @Override
        public boolean isReadable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
            return type == ProbeBody.class;
        }

        @Override
        public ProbeBody readFrom(Class<ProbeBody> type, Type genericType, Annotation[] annotations,
                                  MediaType mediaType, MultivaluedMap<String, String> httpHeaders,
                                  InputStream entityStream) {
            return new ProbeBody(reads.incrementAndGet());
        }
    }

    private final List<Bus> buses = new ArrayList<>();
    private final List<Server> servers = new ArrayList<>();

    @AfterEach
    void tearDown() {
        servers.forEach(Server::destroy);
        buses.forEach(bus -> bus.shutdown(true));
    }

    @Test
    @DisplayName("should answer an anonymous call with a plain 401 reason when the mapper is registered")
    void shouldAnswerPlainReason_whenMapperRegistered() {
        WebClient client = clientFor("local://oauth-fault-mapped", List.of(new OAuth1ExceptionMapper()));

        try (Response response = client.path("/probe").get()) {
            String body = response.readEntity(String.class);
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(body).isEqualTo("authentication_required");
            assertThat(body).doesNotContain("Exception").doesNotContain("reached");
        }
        // The refusal still reaches the audit trail (LogAction is mocked by CarlosUnitTestBase).
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(OscarLog.class)));
    }

    @Test
    @DisplayName("should refuse an unauthenticated call before CXF deserializes its request body")
    void shouldRefuseBeforeReadingBody_whenCallIsUnauthenticated() {
        // At PRE_INVOKE the interceptor ran after JAXRSInInterceptor (UNMARSHAL) had already picked the
        // resource method and handed the body to a MessageBodyReader, so anonymous callers reached the JSON,
        // XML and form readers. Authentication must come first.
        CountingBodyReader reader = new CountingBodyReader();
        WebClient client = clientFor("local://oauth-fault-body", List.of(new OAuth1ExceptionMapper(), reader));

        try (Response response = client.path("/probe").type(PROBE_MEDIA_TYPE).post("anonymous payload")) {
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.readEntity(String.class)).isEqualTo("authentication_required");
        }
        assertThat(reader.reads).hasValue(0);
    }

    @Test
    @DisplayName("should read the body and reach the probe when no interceptor guards it")
    void shouldReadBodyIntoProbe_whenInterceptorAbsent() {
        // Control for the test above: the same call reaches the reader and the resource method once
        // nothing stops it, so the zero read count there is the interceptor's doing.
        CountingBodyReader reader = new CountingBodyReader();
        WebClient client = clientFor("local://oauth-fault-body-control", List.of(reader), false);

        try (Response response = client.path("/probe").type(PROBE_MEDIA_TYPE).post("anonymous payload")) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.readEntity(String.class)).isEqualTo("reached with body read 1");
        }
        assertThat(reader.reads).hasValue(1);
    }

    private WebClient clientFor(String address, List<Object> providers) {
        return clientFor(address, providers, true);
    }

    private WebClient clientFor(String address, List<Object> providers, boolean guarded) {
        Bus bus = BusFactory.newInstance().createBus();
        buses.add(bus);
        // An HTTP request with no OAuth parameters: the interceptor's anonymous-call branch.
        MockHttpServletRequest anonymous = new MockHttpServletRequest("GET", "/carlos/ws/services/probe");
        anonymous.setPathInfo("/services/probe");

        JAXRSServerFactoryBean sf = new JAXRSServerFactoryBean();
        sf.setBus(bus);
        sf.setAddress(address);
        sf.setServiceBean(new ProbeService());
        sf.setProviders(providers);
        sf.getInInterceptors().add(new AbstractPhaseInterceptor<Message>(Phase.RECEIVE) {
            @Override
            public void handleMessage(Message message) {
                message.put(AbstractHTTPDestination.HTTP_REQUEST, anonymous);
            }
        });
        if (guarded) {
            sf.getInInterceptors().add(new OAuthInterceptor());
        }
        sf.setTransportId(LocalTransportFactory.TRANSPORT_ID);
        servers.add(sf.create());

        // Bound to the server's Bus: WebClient.create(address) could pick up another thread-default Bus
        // whose local-transport registry does not hold this server.
        JAXRSClientFactoryBean clientFactory = new JAXRSClientFactoryBean();
        clientFactory.setBus(bus);
        clientFactory.setAddress(address);
        WebClient client = clientFactory.createWebClient();
        WebClient.getConfig(client).getRequestContext().put(LocalConduit.DIRECT_DISPATCH, true);
        return client;
    }
}
