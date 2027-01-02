/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.oscarWorkflow;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("List of the Rh pregnancies")
class WorkFlowListControllerUnitTest {

    private static final String LIST = "/oscarWorkflow/WorkFlowList";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture servlet;

    @BeforeEach
    void setUp() {
        WorkFlowListViewModelAssembler assembler = mock(WorkFlowListViewModelAssembler.class);
        servlet = PageServletFixture.with(rights, WorkFlowListController.class,
                () -> new WorkFlowListController(assembler));
    }

    @AfterEach
    void tearDown() {
        servlet.close();
    }

    @Test
    void shouldShowTheList_whenPrescriptionsMayBeRead() throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);

        assertThat(servlet.send(servlet.signedIn("GET", LIST)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/oscarWorkflow/WorkFlowList.jsp");
    }

    @Test
    void shouldRefuse_withoutTheRightOrASession() throws Exception {
        assertThat(servlet.send(servlet.signedIn("GET", LIST)).getStatus()).isEqualTo(403);
        assertThat(servlet.send(servlet.request("GET", LIST)).getStatus()).isEqualTo(403);
    }

    @Test
    void shouldAnswerOnlyToReading_atItsAddress() throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);

        MockHttpServletResponse response = servlet.send(servlet.signedIn("POST", LIST));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }
}
