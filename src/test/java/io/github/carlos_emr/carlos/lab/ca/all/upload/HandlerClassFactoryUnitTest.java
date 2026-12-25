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

import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.CMLHandler;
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

    abstract static class AbstractStubHandler implements MessageHandler {
    }

    @Test
    @DisplayName("should parse short and fully-qualified allowed handler entries while skipping invalid ones")
    void shouldLoadAllowedConstructors_andSkipInvalidEntries() {
        assertThat(HandlerClassFactory.loadHandlerConstructors(null)).isEmpty();

        String malformed = "<message-configuration><unclosed>";
        assertThat(HandlerClassFactory.loadHandlerConstructors(
                new ByteArrayInputStream(malformed.getBytes(StandardCharsets.UTF_8)))).isEmpty();

        String xml = "<message-configuration>"
                + "<handler name=\"SHORT\" className=\"CMLHandler\"/>"
                + "<handler name=\"PHS\" className=\"io.github.carlos_emr.carlos.integration.hl7.handlers.upload.PhsStarHandler\"/>"
                + "<handler name=\"NO_CLASS\"/>"
                + "<handler className=\"CMLHandler\"/>"
                + "<handler name=\"OUTSIDE\" className=\"java.lang.String\"/>"
                + "<handler name=\"MISSING\" className=\"io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.NoSuchHandler\"/>"
                + "</message-configuration>";
        Map<String, Constructor<? extends MessageHandler>> loaded = HandlerClassFactory.loadHandlerConstructors(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        assertThat(loaded).containsOnlyKeys("SHORT", "PHS");
        assertThat(loaded.get("SHORT").getDeclaringClass()).isEqualTo(CMLHandler.class);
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
        assertThat(HandlerClassFactory.resolveHandlerConstructor(CMLHandler.class.getName())).isNotNull();
    }

    @Test
    @DisplayName("should fall back to DefaultHandler when constructor is missing or instantiation fails")
    void shouldFallbackToDefaultHandler_whenConstructorMissingOrFails() throws Exception {
        assertThat(HandlerClassFactory.instantiateHandler(null, "MISSING")).isInstanceOf(DefaultHandler.class);

        Constructor<AbstractStubHandler> abstractCtor = AbstractStubHandler.class.getDeclaredConstructor();
        assertThat(HandlerClassFactory.instantiateHandler(abstractCtor, "ABSTRACT"))
                .isInstanceOf(DefaultHandler.class);
    }
}
