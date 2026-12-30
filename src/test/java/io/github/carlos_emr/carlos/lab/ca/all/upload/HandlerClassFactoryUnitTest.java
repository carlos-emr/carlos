/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.lab.ca.all.upload;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.AlphaHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.DefaultHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for allowlisted constructor resolution and fallback behaviour in
 * {@link HandlerClassFactory}.
 *
 * @since 2026-12-25
 */
@DisplayName("HandlerClassFactory config parsing and allowlist validation")
@Tag("unit")
@Tag("security")
@Tag("fast")
class HandlerClassFactoryUnitTest {

    @Test
    void shouldUseDefaultHandler_whenRegisteredServiceHasNoFormat() {
        assertThat(HandlerClassFactory.getHandler(null)).isInstanceOf(DefaultHandler.class);
        assertThat(HandlerClassFactory.getHandler("")).isInstanceOf(DefaultHandler.class);
    }

    abstract static class AbstractStubHandler implements MessageHandler {
    }

    @Test
    @DisplayName("should retry a failed load and cache only a complete configuration")
    void shouldRetryConfiguration_whenFirstReadFails() {
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var registry = new HandlerClassFactory.HandlerRegistry(() -> {
            if (reads.incrementAndGet() == 1) {
                return null;
            }
            return xml("<handler name='ALPHA' className='AlphaHandler'/>");
        });

        MessageHandler refused = registry.handlerFor("ALPHA");
        assertThat(refused.parse(null, "test", "unused", 1, "127.0.0.1")).isNull();
        assertThat(refused.getRejectionReason()).contains("retry");
        MessageHandler recovered = registry.handlerFor("ALPHA");
        assertThat(recovered).isInstanceOf(AlphaHandler.class);
        assertThat(registry.handlerFor("ALPHA")).isInstanceOf(AlphaHandler.class).isNotSameAs(recovered);
        assertThat(reads.get()).isEqualTo(2);
    }

    private static ByteArrayInputStream xml(String entries) {
        return new ByteArrayInputStream(("<message-configuration>" + entries
                + "</message-configuration>").getBytes(StandardCharsets.UTF_8));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "", "<unclosed>", "<handler name='ALPHA'/>", "<handler className='AlphaHandler'/>",
            "<handler name='' className='AlphaHandler'/>", "<handler name='ALPHA' className=' '/>",
            "<handler name='ALPHA' className='AlphaHandler'/><handler name='BAD' className='Missing'/>",
            "<handler name='ALPHA' className='AlphaHandler'/><handler name='ALPHA' className='AlphaHandler'/>"
    })
    void shouldRejectUpload_whenMappingsAreInvalidOrPartial(String entries) {
        var registry = new HandlerClassFactory.HandlerRegistry(() -> xml(entries));
        assertThat(registry.handlerFor("ALPHA").getRejectionReason()).contains("unavailable");
    }

    @Test
    @DisplayName("should parse short and fully qualified handler names")
    void shouldLoadAllowedConstructors_whenAllEntriesAreValid() throws Exception {
        String xml = "<message-configuration>"
                + "<handler name=\"SHORT\" className=\"AlphaHandler\"/>"
                + "<handler name=\"PHS\" className=\"io.github.carlos_emr.carlos.integration.hl7.handlers.upload.PhsStarHandler\"/>"
                + "</message-configuration>";
        Map<String, Constructor<? extends MessageHandler>> loaded = HandlerClassFactory.loadHandlerConstructors(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        assertThat(loaded).containsOnlyKeys("SHORT", "PHS");
        assertThat(loaded.get("SHORT").getDeclaringClass()).isEqualTo(AlphaHandler.class);
        assertThat(loaded.get("PHS").getDeclaringClass().getName())
                .isEqualTo("io.github.carlos_emr.carlos.integration.hl7.handlers.upload.PhsStarHandler");
    }

    @Test
    @DisplayName("should reject null, outside-package, non-handler, and missing classes during constructor resolution")
    void shouldRejectDisallowedOrInvalidClasses_whenResolvingHandlerConstructor() {
        assertThat(HandlerClassFactory.resolveHandlerConstructor(null)).isNull();
        assertThat(HandlerClassFactory.resolveHandlerConstructor("java.lang.String")).isNull();
        assertThat(HandlerClassFactory.resolveHandlerConstructor(
                "io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.CMLHandlerUnitTest")).isNull();
        assertThat(HandlerClassFactory.resolveHandlerConstructor(
                "io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.NoSuchHandler")).isNull();
        assertThat(HandlerClassFactory.resolveHandlerConstructor(AlphaHandler.class.getName())).isNotNull();
    }

    @Test
    @DisplayName("should allow generic handling only for an unknown type in a valid configuration")
    void shouldRejectUpload_whenConfiguredConstructorFails() throws Exception {
        assertThat(HandlerClassFactory.instantiateHandler(null, "MISSING")).isInstanceOf(DefaultHandler.class);

        Constructor<AbstractStubHandler> abstractCtor = AbstractStubHandler.class.getDeclaredConstructor();
        assertThat(HandlerClassFactory.instantiateHandler(abstractCtor, "ABSTRACT").getRejectionReason())
                .contains("unavailable");
    }
}
