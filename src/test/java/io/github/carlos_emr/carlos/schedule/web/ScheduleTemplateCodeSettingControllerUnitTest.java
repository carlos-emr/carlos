/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.schedule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateCodeService;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@Tag("schedule")
@DisplayName("Template codes of the schedule")
class ScheduleTemplateCodeSettingControllerUnitTest {
    private static final String PAGE = "/WEB-INF/jsp/schedule/scheduletemplatecodesetting.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ScheduleTemplateCodeDao codes = mock(ScheduleTemplateCodeDao.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        servlet = PageServletFixture.with(rights, ScheduleTemplateCodeSettingController.class,
                () -> new ScheduleTemplateCodeSettingController(codes, new ScheduleTemplateCodeService(codes)));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private MockHttpServletRequest save(String colour) {
        return form("POST", "Save", colour);
    }

    private MockHttpServletRequest form(String method, String operation, String colour) {
        MockHttpServletRequest request =
                servlet.signedIn(method, "/schedule/TemplateCodeSetting" + operation);
        request.setParameter("code", "Q");
        request.setParameter("description", "FAKE quick");
        request.setParameter("duration", "15");
        request.setParameter("color", colour);
        request.setParameter("confirm", "Day");
        request.setParameter("bookinglimit", "2");
        return request;
    }

    @ParameterizedTest
    @CsvSource({"GET,", "GET,Edit", "POST,Edit", "POST,Save", "POST,Delete"})
    void shouldRefuseEverybody_withoutTheRightToWrite(String method, String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("r"), isNull())).thenReturn(true);
        MockHttpServletRequest request = servlet.signedIn(method,
                "/schedule/TemplateCodeSetting" + (operation == null ? "" : operation));
        request.setParameter("code", "Q");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(codes);
    }

    @ParameterizedTest
    @CsvSource({"GET,Save", "HEAD,Save", "PUT,Save", "GET,Delete", "HEAD,Delete", "DELETE,Delete"})
    void shouldChangeNothing_byAnotherMethodThanPost(String method, String operation) throws Exception {
        assertThat(servlet.send(form(method, operation, "white")).getStatus()).isEqualTo(405);
        verifyNoInteractions(codes);
    }

    @Test
    void shouldRefuseAnOperation_atTheAddressOfThePage() throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/schedule/TemplateCodeSetting");
        request.setParameter("dboperation", "Edit");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
    }

    @Test
    void shouldOpenTheChosenCode_withItsColourAsHex() throws Exception {
        ScheduleTemplateCode stored = new ScheduleTemplateCode();
        stored.setCode('Q');
        stored.setColor("EED2EE");
        when(codes.findByCode("Q")).thenReturn(stored);
        MockHttpServletRequest request = servlet.signedIn("GET", "/schedule/TemplateCodeSettingEdit");
        request.setParameter("code", "Q");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("opened")).isSameAs(stored);
        assertThat(request.getAttribute("colour")).isEqualTo("#EED2EE");
    }

    @Test
    void shouldAddTheCode_whenItIsNew() throws Exception {
        assertThat(servlet.send(save("#00aaCC")).getForwardedUrl()).isEqualTo(PAGE);

        ArgumentCaptor<ScheduleTemplateCode> added = ArgumentCaptor.captor();
        verify(codes).persist(added.capture());
        assertThat(added.getValue()).extracting(ScheduleTemplateCode::getCode, ScheduleTemplateCode::getDescription,
                        ScheduleTemplateCode::getDuration, ScheduleTemplateCode::getColor,
                        ScheduleTemplateCode::getConfirm, ScheduleTemplateCode::getBookinglimit)
                .containsExactly('Q', "FAKE quick", "15", "#00aaCC", "Day", 2);
    }

    /** The day sheet reads the codes from a cache. The object of the cache must not change before the save is complete. */
    @Test
    void shouldReadPastTheCache_whenTheCodeIsStored() throws Exception {
        ScheduleTemplateCode stored = new ScheduleTemplateCode();
        ReflectionTestUtils.setField(stored, "id", 23);
        stored.setCode('Q');
        stored.setDescription("FAKE before");
        when(codes.findByCodeUncached('Q')).thenReturn(stored);

        servlet.send(save("white"));

        ArgumentCaptor<ScheduleTemplateCode> changed = ArgumentCaptor.captor();
        verify(codes).merge(changed.capture());
        assertThat(changed.getValue().getId()).isEqualTo(23);
        assertThat(changed.getValue().getDescription()).isEqualTo("FAKE quick");
        verify(codes, never()).getByCode(anyChar());
        verify(codes, never()).persist(any());
    }

    @Test
    void shouldRemoveTheCode_whenItIsDeleted() throws Exception {
        ScheduleTemplateCode stored = new ScheduleTemplateCode();
        ReflectionTestUtils.setField(stored, "id", 23);
        when(codes.findByCodeUncached('Q')).thenReturn(stored);
        MockHttpServletRequest request = servlet.signedIn("POST", "/schedule/TemplateCodeSettingDelete");
        request.setParameter("code", "Q");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);
        verify(codes).remove(23);
    }

    @ParameterizedTest
    @CsvSource(value = {"code|", "code|QQ"}, delimiter = '|', ignoreLeadingAndTrailingWhitespace = false)
    void shouldRefuseDelete_withoutAUsableCode(String field, String value) throws Exception {
        MockHttpServletRequest request = form("POST", "Delete", "white");
        request.removeParameter(field);
        if (value != null) {
            request.setParameter(field, value);
        }

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(codes);
    }

    @ParameterizedTest
    @MethodSource("invalidSaveFields")
    void shouldShowThePageAgain_whenSaveFieldIsInvalid(String field, String value, String message) throws Exception {
        MockHttpServletRequest request = save("white");
        request.removeParameter(field);
        if (value != null) {
            request.setParameter(field, value);
        }

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("saveRefused")).isEqualTo(true);
        assertThat(request.getAttribute("colourRefused")).isNull();
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of(field, List.of(message)));
        verifyNoWrites();
    }

    private static Stream<Arguments> invalidSaveFields() {
        return Stream.of(
                Arguments.of("code", "", "Code is required"),
                Arguments.of("code", "QQ", "Code is invalid"),
                Arguments.of("code", "\t", "Code is invalid"),
                Arguments.of("code", "\uD83D\uDE00", "Code is invalid"),
                Arguments.of("bookinglimit", "", "Booking Limit is required"),
                Arguments.of("bookinglimit", "-1", "Booking Limit is invalid"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"two", "2.5"})
    void shouldShowThePageAgain_whenBookingLimitIsUnreadable(String value) throws Exception {
        MockHttpServletRequest request = save("white");
        request.setParameter("bookinglimit", value);

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("saveRefused")).isEqualTo(true);
        assertThat(request.getAttribute("colourRefused")).isNull();
        assertThat(request.getAttribute("fieldErrors"))
                .isEqualTo(Map.of("bookinglimit", List.of("The value in the field \"Booking Limit\" could not be read.")));
        verifyNoWrites();
    }

    @ParameterizedTest
    @CsvSource(value = {"code|Code is required", "bookinglimit|Booking Limit is required"}, delimiter = '|')
    void shouldShowThePageAgain_whenSaveFieldIsOmitted(String field, String message) throws Exception {
        MockHttpServletRequest request = save("white");
        request.removeParameter(field);

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("saveRefused")).isEqualTo(true);
        assertThat(request.getAttribute("colourRefused")).isNull();
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of(field, List.of(message)));
        verifyNoWrites();
    }

    @Test
    void shouldShowThePageAgain_whenColourIsOmitted() throws Exception {
        MockHttpServletRequest request = save("white");
        request.removeParameter("color");

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("saveRefused")).isEqualTo(true);
        assertThat(request.getAttribute("colourRefused")).isEqualTo(true);
        verifyNoWrites();
    }

    @Test
    void shouldNotSetColourRefused_whenCodeAndColourAreBothInvalid() throws Exception {
        MockHttpServletRequest request = save("url(x)");
        request.setParameter("code", "QQ");

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("saveRefused")).isEqualTo(true);
        assertThat(request.getAttribute("colourRefused")).isNull();
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of(
                "code", List.of("Code is invalid"),
                "color", List.of("Color: html code for background color.")));
        verifyNoWrites();
    }

    @Test
    void shouldRefuseInvalidSave_withoutTheRightToWrite() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("r"), isNull())).thenReturn(true);
        MockHttpServletRequest request = save("url(x)");
        request.setParameter("code", "QQ");
        request.setParameter("bookinglimit", "two");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(codes);
    }

    @Test
    void shouldAddTheCode_whenBookingLimitIsZero() throws Exception {
        MockHttpServletRequest request = save("white");
        request.setParameter("bookinglimit", "0");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        ArgumentCaptor<ScheduleTemplateCode> added = ArgumentCaptor.captor();
        verify(codes).persist(added.capture());
        assertThat(added.getValue().getBookinglimit()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"#12345", "#abc;", "blue ", "white\"", "red;x", "#", "rebeccapurple", "url(x)", "#ivory"})
    void shouldShowThePageAgain_forAnUnsafeColour(String colour) throws Exception {
        MockHttpServletRequest request = save(colour);

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("colourRefused")).isEqualTo(true);
        assertThat(request.getAttribute("saveRefused")).isEqualTo(true);
        assertThat(request.getAttribute("fieldErrors"))
                .isEqualTo(Map.of("color", List.of("Color: html code for background color.")));
        verifyNoWrites();
    }

    private void verifyNoWrites() {
        verify(codes, never()).findByCodeUncached(anyChar());
        verify(codes, never()).persist(any());
        verify(codes, never()).merge(any());
        verify(codes, never()).remove(any(Object.class));
        verify(codes, never()).remove(any(ScheduleTemplateCode.class));
    }

    /** The hint at the field offers names, and the Ontario data have hex numbers without the sign, and "green". */
    @ParameterizedTest
    @CsvSource({"ivory,ivory", "green,green", "EED2EE,#EED2EE", "FFF68F,#FFF68F", "#1b2c3d,#1b2c3d", "#abc,#abc", "'',''"})
    void shouldStoreLegacyAndNamedColours_withHexNormalized(String colour, String stored) throws Exception {
        servlet.send(save(colour));

        ArgumentCaptor<ScheduleTemplateCode> added = ArgumentCaptor.captor();
        verify(codes).persist(added.capture());
        assertThat(added.getValue().getColor()).isEqualTo(stored);
    }
}
