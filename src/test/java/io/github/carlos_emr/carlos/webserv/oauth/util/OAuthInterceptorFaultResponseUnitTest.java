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

import io.github.carlos_emr.carlos.webserv.rest.RestServlet;
import io.github.carlos_emr.carlos.webserv.rest.RestApplication;
import io.github.carlos_emr.carlos.test.base.RestTestClient;
import org.springframework.mock.web.MockServletConfig;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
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
 * Drives the production pre-dispatch filter on the calling thread to verify the plain-text
 * rejection, the audit record and the order of authentication relative to entity binding.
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

        /** Takes an entity, so Jersey must run a body reader before it can call this method. */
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

    /** Records every time Jersey asks it to deserialize a request body. */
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

    private RestServlet servlet;
    private RestTestClient client;

    @AfterEach
    void tearDown() {
        if (client != null) client.close();
        if (servlet != null) servlet.destroy();
    }

    @Test
    @DisplayName("should answer an anonymous call with a plain 401 reason when the mapper is registered")
    void shouldAnswerPlainReason_whenMapperRegistered() throws Exception {
        RestTestClient client = clientFor(List.of(new OAuth1ExceptionMapper()), true);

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
    @DisplayName("should refuse an unauthenticated call before Jersey deserializes its request body")
    void shouldRefuseBeforeReadingBody_whenCallIsUnauthenticated() throws Exception {
        // The reader must never see the entity of an anonymous request.
        CountingBodyReader reader = new CountingBodyReader();
        RestTestClient client = clientFor(List.of(new OAuth1ExceptionMapper(), reader), true);

        try (Response response = client.path("/probe").type(PROBE_MEDIA_TYPE).post("anonymous payload")) {
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.readEntity(String.class)).isEqualTo("authentication_required");
        }
        assertThat(reader.reads).hasValue(0);
    }

    @Test
    @DisplayName("should read the body and reach the probe when no interceptor guards it")
    void shouldReadBodyIntoProbe_whenInterceptorAbsent() throws Exception {
        // Control for the test above: the same call reaches the reader and the resource method once
        // nothing stops it, so the zero read count there is the interceptor's doing.
        CountingBodyReader reader = new CountingBodyReader();
        RestTestClient client = clientFor(List.of(reader), false);

        try (Response response = client.path("/probe").type(PROBE_MEDIA_TYPE).post("anonymous payload")) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.readEntity(String.class)).isEqualTo("reached with body read 1");
        }
        assertThat(reader.reads).hasValue(1);
    }

    private RestTestClient clientFor(List<Object> providers, boolean guarded) throws Exception {
        servlet = new RestServlet(new RestApplication(List.of(new ProbeService()), providers,
                guarded ? List.of(new OAuthInterceptor()) : List.of()));
        servlet.init(new MockServletConfig("restServices"));
        client = RestTestClient.local("http://localhost/ws/services", servlet, new MockHttpServletRequest(), List.of());
        return client;
    }
}
