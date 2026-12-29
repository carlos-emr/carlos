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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prevention.gate;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for the prevention gate actions:
 * {@link ViewPreventionIndexController} (read),
 * {@link ViewAddPreventionDataController} (write-gated form view),
 * {@link ViewAddPreventionDataDisambiguateController} (read),
 * {@link ViewPreventionManagerController} (conditional-POST write),
 * {@link ViewPreventionListManagerController} (conditional-POST write).
 *
 * <p>Covers the three behaviors of {@link AbstractPreventionGateController}:
 * (1) privilege check against {@code _prevention}, (2) successful forwarding
 * to the gated JSP, and (3) conditional-POST enforcement rejecting GETs that
 * carry a {@code formAction} mutation parameter.
 *
 * @since 2026-04-13
 */
@DisplayName("prevention Gate 2Actions")
@Tag("unit")
@Tag("prevention")
class PreventionGateControllerTest extends CarlosWebTestBase {

    @Nested
    @DisplayName("ViewPreventionIndexController")
    class IndexGate {

        @Test
        @DisplayName("should return SUCCESS when _prevention read privilege granted")
        void shouldReturnSuccess_whenReadPrivilegeGranted() throws Exception {
            allowPrivilege("_prevention", "r");
            assertThat(executeAction(new ViewPreventionIndexController()))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should throw SecurityException when _prevention read privilege denied")
        void shouldThrowSecurityException_whenReadPrivilegeDenied() {
            denyPrivilege("_prevention", "r");
            assertThatThrownBy(() -> executeAction(new ViewPreventionIndexController()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_prevention");
        }
    }

    @Nested
    @DisplayName("ViewAddPreventionDataController")
    class AddPreventionDataGate {

        @Test
        @DisplayName("should return SUCCESS when _prevention write privilege granted")
        void shouldReturnSuccess_whenWritePrivilegeGranted() throws Exception {
            allowPrivilege("_prevention", "w");
            assertThat(executeAction(new ViewAddPreventionDataController()))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should throw SecurityException when _prevention write privilege denied")
        void shouldThrowSecurityException_whenWritePrivilegeDenied() {
            denyPrivilege("_prevention", "w");
            assertThatThrownBy(() -> executeAction(new ViewAddPreventionDataController()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_prevention");
        }
    }

    @Nested
    @DisplayName("ViewAddPreventionDataDisambiguateController")
    class DisambiguateGate {

        @Test
        @DisplayName("should return SUCCESS when _prevention read privilege granted")
        void shouldReturnSuccess_whenReadPrivilegeGranted() throws Exception {
            allowPrivilege("_prevention", "r");
            assertThat(executeAction(new ViewAddPreventionDataDisambiguateController()))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should throw SecurityException when _prevention read privilege denied")
        void shouldThrowSecurityException_whenReadPrivilegeDenied() {
            denyPrivilege("_prevention", "r");
            assertThatThrownBy(() -> executeAction(new ViewAddPreventionDataDisambiguateController()))
                    .isInstanceOf(SecurityException.class);
        }
    }

    @Nested
    @DisplayName("ViewPreventionManagerController (conditional POST)")
    class ManagerGate {

        @Test
        @DisplayName("should return SUCCESS for GET without formAction when write privilege granted")
        void shouldReturnSuccess_forGetWithoutFormAction() throws Exception {
            allowPrivilege("_prevention", "w");
            getMockRequest().setMethod("GET");
            assertThat(executeAction(new ViewPreventionManagerController()))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should return SUCCESS for POST with formAction when write privilege granted")
        void shouldReturnSuccess_forPostWithFormAction() throws Exception {
            allowPrivilege("_prevention", "w");
            getMockRequest().setMethod("POST");
            addRequestParameter("formAction", "update");
            assertThat(executeAction(new ViewPreventionManagerController()))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should return NONE and send 405 for GET with formAction")
        void shouldReturn405_forGetWithFormAction() throws Exception {
            allowPrivilege("_prevention", "w");
            getMockRequest().setMethod("GET");
            addRequestParameter("formAction", "update");

            String result = executeAction(new ViewPreventionManagerController());

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(getMockResponse().getStatus())
                    .isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        @Test
        @DisplayName("should throw SecurityException when _prevention write privilege denied")
        void shouldThrowSecurityException_whenWritePrivilegeDenied() {
            denyPrivilege("_prevention", "w");
            assertThatThrownBy(() -> executeAction(new ViewPreventionManagerController()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_prevention");
        }

        @Test
        @DisplayName("should return SUCCESS for GET with empty formAction parameter")
        void shouldReturnSuccess_forGetWithEmptyFormAction() throws Exception {
            allowPrivilege("_prevention", "w");
            getMockRequest().setMethod("GET");
            addRequestParameter("formAction", "");
            assertThat(executeAction(new ViewPreventionManagerController()))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should accept lowercase post as a valid POST method")
        void shouldReturnSuccess_forLowercasePost() throws Exception {
            allowPrivilege("_prevention", "w");
            getMockRequest().setMethod("post");
            addRequestParameter("formAction", "update");
            assertThat(executeAction(new ViewPreventionManagerController()))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Nested
    @DisplayName("ViewPreventionListManagerController (conditional POST)")
    class ListManagerGate {

        @Test
        @DisplayName("should return SUCCESS for GET without formAction when write privilege granted")
        void shouldReturnSuccess_forGetWithoutFormAction() throws Exception {
            allowPrivilege("_prevention", "w");
            getMockRequest().setMethod("GET");
            assertThat(executeAction(new ViewPreventionListManagerController()))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should return NONE and send 405 for GET with formAction")
        void shouldReturn405_forGetWithFormAction() throws Exception {
            allowPrivilege("_prevention", "w");
            getMockRequest().setMethod("GET");
            addRequestParameter("formAction", "update");

            String result = executeAction(new ViewPreventionListManagerController());

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(getMockResponse().getStatus())
                    .isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }
}
