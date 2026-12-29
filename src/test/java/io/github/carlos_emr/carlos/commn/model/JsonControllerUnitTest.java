/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.commn.model;

import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThatCode;

@DisplayName("JsonController response context")
@Tag("unit")
class JsonControllerUnitTest {

    @Test
    @DisplayName("should not throw outside a page request")
    void shouldNotThrow_outsideAPageRequest() {
        TestJsonAction action = new TestJsonAction();
        ObjectNode json = JsonController.objectMapper.createObjectNode().put("ok", true);

        assertThatCode(() -> action.write(json)).doesNotThrowAnyException();
        assertThatCode(() -> action.write("{\"ok\":true}")).doesNotThrowAnyException();
    }

    private static final class TestJsonAction extends JsonController {
        void write(ObjectNode json) {
            jsonResponse(new MockHttpServletResponse(), json);
        }

        void write(String json) {
            jsonResponse(new MockHttpServletResponse(), json);
        }
    }
}
