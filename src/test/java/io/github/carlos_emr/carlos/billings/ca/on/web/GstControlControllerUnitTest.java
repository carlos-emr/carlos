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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code GstControlController} GST report action wiring and result behavior. */
@DisplayName("GstControlController")
@Tag("unit")
@Tag("billing")
class GstControlControllerUnitTest {

    private static final String NOT_SAVED =
            "Enter the GST percent as a whole number, for example 5 or 13. Nothing was saved.";
    private MockHttpServletRequest request;
    /** The form of the controller that was made last. */
    private GstControlForm form;

    private GstSettingsService newService() {
        GstSettingsService gstSettingsService = mock(GstSettingsService.class);
        when(gstSettingsService.getCurrentPercent()).thenReturn(new BigDecimal("13.00"));
        return gstSettingsService;
    }

    private GstControlController newAction(GstSettingsService service, String method, String percent) {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        request = new MockHttpServletRequest();
        request.setMethod(method);
        GstControlController action = new GstControlController(securityInfoManager, service);
        form = new GstControlForm();
        form.setGstPercent(percent);
        return action;
    }

    @Test
    void shouldAddError_whenPostedPercentIsBlank() {
        GstSettingsService service = newService();
        GstControlController action = newAction(service, "POST", "");
        PageMessages messages = PageRequests.messages();

        assertThat(action.execute(request, form, messages)).isEqualTo(PageSupport.SUCCESS);

        assertThat(messages.errors()).containsExactly(NOT_SAVED);
        verify(service, never()).setCurrentPercent(any(BigDecimal.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "13", "100"})
    void shouldPersist_whenPercentIsWholeNumberFromZeroToHundred(String value) {
        GstSettingsService service = newService();
        GstControlController action = newAction(service, "POST", value);
        PageMessages messages = PageRequests.messages();

        assertThat(action.execute(request, form, messages)).isEqualTo(PageSupport.SUCCESS);

        assertThat(messages.errors()).isEmpty();
        verify(service, times(1)).setCurrentPercent(new BigDecimal(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"101", "-1", "5.5", "1000", "1e2", "\u0663"})
    void shouldAddErrorAndNotPersist_whenPercentIsNotWholeNumberFromZeroToHundred(String value) {
        GstSettingsService service = newService();
        GstControlController action = newAction(service, "POST", value);
        PageMessages messages = PageRequests.messages();

        assertThat(action.execute(request, form, messages)).isEqualTo(PageSupport.SUCCESS);

        assertThat(messages.errors()).containsExactly(NOT_SAVED);
        verify(service, never()).setCurrentPercent(any(BigDecimal.class));
    }

    @Test
    void shouldSaveTypedNumber_whenPercentHasSurroundingWhitespace() {
        GstSettingsService service = newService();
        GstControlController action = newAction(service, "POST", " 13 ");
        PageMessages messages = PageRequests.messages();

        action.execute(request, form, messages);

        assertThat(messages.errors()).isEmpty();
        verify(service, times(1)).setCurrentPercent(new BigDecimal("13"));
    }

    @Test
    void shouldNotRewriteEnteredPercent_forPageContract() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/gstControl.jsp"));

        assertThat(jsp).doesNotContain("extractNums", "submitcheck", "replace(/\\D/g");
        assertThat(jsp).contains("inputmode=\"numeric\"");
    }

    @Test
    void shouldAddNoError_whenRequestIsGet() {
        GstControlController action = newAction(newService(), "GET", null);
        PageMessages messages = PageRequests.messages();

        action.execute(request, form, messages);

        assertThat(messages.errors()).isEmpty();
    }

    @Test
    void shouldRenderActionErrors_forPageContract() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/gstControl.jsp"));

        assertThat(jsp).contains("${not empty actionErrors}", "id=\"gstControlErrors\"");
    }

    @Test
    void shouldReturnValidationError_insteadOfThrowingForInvalidGstPercent() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        GstSettingsService gstSettingsService = mock(GstSettingsService.class);
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(gstSettingsService.getCurrentPercent()).thenReturn(new BigDecimal("13.00"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        GstControlController action = new GstControlController(securityInfoManager, gstSettingsService);
        GstControlForm actionForm = new GstControlForm();
        PageMessages messages = PageRequests.messages();
        actionForm.setGstPercent("not-a-number");

        String result = action.execute(request, actionForm, messages);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(messages.errors()).containsExactly(NOT_SAVED);
        assertThat(request.getAttribute("gstControlModel")).isNotNull();
        verify(gstSettingsService, never()).setCurrentPercent(any(BigDecimal.class));
    }

    @Test
    void shouldNotPersistGstPercent_whenRequestIsGet() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        GstSettingsService gstSettingsService = mock(GstSettingsService.class);
        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(gstSettingsService.getCurrentPercent()).thenReturn(new BigDecimal("13.00"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        GstControlController action = new GstControlController(securityInfoManager, gstSettingsService);
        GstControlForm actionForm = new GstControlForm();
        actionForm.setGstPercent("15.00");

        String result = action.execute(request, actionForm, PageRequests.messages());

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(gstSettingsService, never()).setCurrentPercent(any(BigDecimal.class));
        assertThat(request.getAttribute("gstControlModel")).isNotNull();
    }
}
