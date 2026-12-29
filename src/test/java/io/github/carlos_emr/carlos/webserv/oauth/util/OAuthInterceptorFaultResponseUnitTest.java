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
import io.github.carlos_emr.carlos.test.base.RestTestResponse;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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
    @RequestMapping("/probe")
    public static class ProbeService {
        @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
        public String probe() {
            return "reached";
        }

        /** Takes an entity, so Spring WebMVC must run a body converter before it can call this method. */
        @PostMapping(consumes = PROBE_MEDIA_TYPE, produces = MediaType.TEXT_PLAIN_VALUE)
        public String accept(@RequestBody ProbeBody body) {
            return "reached with body read " + body.readNumber();
        }
    }

    private static final String PROBE_MEDIA_TYPE = "application/x-carlos-probe";

    /** A request entity only {@link CountingBodyReader} can build; it carries that reader's count. */
    public record ProbeBody(int readNumber) {
    }

    /** Records every time Spring WebMVC asks it to deserialize a request body. */
    public static final class CountingBodyReader implements HttpMessageConverter<ProbeBody> {
        private static final MediaType MEDIA_TYPE = MediaType.parseMediaType(PROBE_MEDIA_TYPE);
        private final AtomicInteger reads = new AtomicInteger();

        @Override
        public boolean canRead(Class<?> clazz, MediaType mediaType) {
            return clazz == ProbeBody.class
                    && (mediaType == null || MEDIA_TYPE.isCompatibleWith(mediaType));
        }

        @Override
        public boolean canWrite(Class<?> clazz, MediaType mediaType) {
            return false;
        }

        @Override
        public List<MediaType> getSupportedMediaTypes() {
            return List.of(MEDIA_TYPE);
        }

        @Override
        public ProbeBody read(Class<? extends ProbeBody> clazz, HttpInputMessage inputMessage) {
            return new ProbeBody(reads.incrementAndGet());
        }

        @Override
        public void write(ProbeBody probeBody, MediaType contentType, HttpOutputMessage outputMessage) {
            throw new UnsupportedOperationException();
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

        try (RestTestResponse response = client.path("/probe").get()) {
            String body = response.readEntity(String.class);
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(body).isEqualTo("authentication_required");
            assertThat(body).doesNotContain("Exception").doesNotContain("reached");
        }
        // The refusal still reaches the audit trail (LogAction is mocked by CarlosUnitTestBase).
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(OscarLog.class)));
    }

    @Test
    @DisplayName("should refuse an unauthenticated call before Spring deserializes its request body")
    void shouldRefuseBeforeReadingBody_whenCallIsUnauthenticated() throws Exception {
        // The reader must never see the entity of an anonymous request.
        CountingBodyReader reader = new CountingBodyReader();
        RestTestClient client = clientFor(List.of(new OAuth1ExceptionMapper(), reader), true);

        try (RestTestResponse response = client.path("/probe").type(PROBE_MEDIA_TYPE).post("anonymous payload")) {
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

        try (RestTestResponse response = client.path("/probe").type(PROBE_MEDIA_TYPE).post("anonymous payload")) {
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
