/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.appt.web;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appt.service.AppointmentTypeService;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("AppointmentTypeController")
@Tag("unit")
@Tag("appointment")
class AppointmentTypeControllerUnitTest {

    private static final String LIST = "/appointment/appointmentTypeAction";
    private static final String PAGE = "/WEB-INF/jsp/appointment/appointmentTypeList.jsp";

    private final AppointmentTypeDao types = mock(AppointmentTypeDao.class);
    private final SiteDao sites = mock(SiteDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, AppointmentTypeController.class,
            () -> new AppointmentTypeController(types, sites, new AppointmentTypeService(types)));
    private final AppointmentType stored = new AppointmentType();
    private MockHttpServletRequest request;

    @BeforeEach
    void storeAType() {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        stored.setName("FAKE Consult");
        stored.setDuration(60);
        stored.setLocation("  FAKE Closed Site  ");
        // the DAO has a lookup for int, which the editor calls, and one for Integer, which the save calls
        when(types.find(42)).thenReturn(stored);
        when(types.find(Integer.valueOf(42))).thenReturn(stored);
    }

    @AfterEach
    void close() {
        CarlosProperties.getInstance().remove("multisites");
        pages.close();
    }

    @Test
    void shouldStoreANewType_withoutTheBlanksAroundItsTexts() throws Exception {
        assertSaved(save("name", "  FAKE Follow Up  ", "duration", " 30 ", "reason", " FAKE reason ", "notes", " FAKE notes ",
                "location", " FAKE Main ", "resources", " FAKE R1 "));

        AppointmentType type = added();
        assertThat(type.getName()).isEqualTo("FAKE Follow Up");
        assertThat(type.getDuration()).isEqualTo(30);
        assertThat(type.getReason()).isEqualTo("FAKE reason");
        assertThat(type.getNotes()).isEqualTo("FAKE notes");
        assertThat(type.getLocation()).isEqualTo("FAKE Main");
        assertThat(type.getResources()).isEqualTo("FAKE R1");
    }

    @Test
    void shouldChangeTheStoredType_whenItsNumberIsSent() throws Exception {
        assertSaved(save("id", "42", "name", "FAKE Renamed", "duration", "45"));

        verify(types).merge(stored);
        verify(types, never()).persist(any());
        assertThat(stored.getName()).isEqualTo("FAKE Renamed");
        assertThat(stored.getDuration()).isEqualTo(45);
    }

    @ParameterizedTest
    @ValueSource(strings = {"41", "0", "invalid"})
    void shouldAddNothing_whenTheTypeToChangeDoesNotExist(String number) throws Exception {
        assertRefused(save("id", number, "name", "FAKE Consult", "duration", "30"), "Appointment type does not exist");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "30:00", "abc", "-1", "1441", "2147483648"})
    void shouldShowTheTypedDurationAgain_whenItIsNoLengthOfAnAppointment(String duration) throws Exception {
        assertRefused(save("name", "FAKE Consult", "duration", duration),
                "Duration must be a whole number of minutes between 1 and 1440.");

        assertThat(Objects.toString(request.getAttribute("duration"), "")).isEqualTo(Objects.toString(duration, ""));
        assertThat(((AppointmentTypeForm) request.getAttribute("form")).name()).isEqualTo("FAKE Consult");
    }

    @Test
    void shouldAcceptEachText_whenItFillsItsColumn() throws Exception {
        assertSaved(save("name", "n".repeat(50), "duration", "1440", "reason", "r".repeat(80), "notes", "o".repeat(80),
                "location", "l".repeat(255), "resources", "x".repeat(10)));

        assertThat(added().getDuration()).isEqualTo(1440);
    }

    @ParameterizedTest
    @CsvSource({"name,51,Appointment type name is not correct", "reason,81,Reason must be 80 characters or fewer.",
            "notes,81,Notes must be 80 characters or fewer.", "location,256,Location must be 255 characters or fewer.",
            "resources,11,Resources must be 10 characters or fewer."})
    void shouldRefuseAText_whenItIsLongerThanItsColumn(String field, int length, String reason) throws Exception {
        assertRefused(save("name", "FAKE Consult", "duration", "15", field, "x".repeat(length)), reason);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void shouldRefuseAType_withoutAName(String name) throws Exception {
        assertRefused(save("name", name, "duration", "15"), "Appointment type name is not correct");
    }

    @Test
    void shouldRefuseType_whenNameIsUnicodeWhitespace() throws Exception {
        assertRefused(save("name", "\u3000", "duration", "15"), "Appointment type name is not correct");
    }

    @Test
    void shouldPreserveErrorOrder_whenMultipleFieldsAreInvalid() throws Exception {
        openSites("FAKE Open Site");

        MockHttpServletResponse response = save("name", "", "reason", "r".repeat(81), "notes", "n".repeat(81),
                "location", "l".repeat(256), "resources", "x".repeat(11), "duration", "0");

        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of(
                "Appointment type name is not correct",
                "Reason must be 80 characters or fewer.",
                "Notes must be 80 characters or fewer.",
                "Location must be 255 characters or fewer.",
                "Appointment type location should be one of the site locations",
                "Resources must be 10 characters or fewer.",
                "Duration must be a whole number of minutes between 1 and 1440."));
        assertThat(request.getAttribute("duration")).isEqualTo(0);
        verify(types, never()).persist(any());
        verify(types, never()).merge(any());
    }

    @Test
    void shouldKeepUnknownIdErrorOnly_whenIdIsInvalidAndOtherFieldsAreInvalid() throws Exception {
        assertRefused(save("id", "invalid", "name", "", "duration", "abc"), "Appointment type does not exist");
    }

    @ParameterizedTest
    @CsvSource({",''", ",' '", ",FAKE Open Site", "42,FAKE Closed Site"})
    void shouldAcceptTheLocation_whenItIsOpenOrTheStoredOneOrMissing(String id, String location) throws Exception {
        openSites(" FAKE Open Site ");

        assertSaved(save("id", id, "name", "FAKE Consult", "duration", "15", "location", location));
    }

    @ParameterizedTest
    @CsvSource({",0", ",FAKE Closed Site", "42,FAKE Other Site"})
    void shouldRefuseTheLocation_whenItIsNoSiteOfTheClinic(String id, String location) throws Exception {
        openSites("FAKE Open Site");

        assertRefused(save("id", id, "name", "FAKE Consult", "duration", "15", "location", location),
                "Appointment type location should be one of the site locations");
        assertThat(request.getAttribute("siteNames")).isEqualTo(List.of("FAKE Open Site"));
    }

    @Test
    void shouldAcceptAnyLocation_whenNoSiteIsOpen() throws Exception {
        openSites();

        assertSaved(save("name", "FAKE Consult", "duration", "15", "location", "FAKE Remote"));
    }

    @Test
    void shouldOfferTheStoredValues_whenATypeIsEdited() throws Exception {
        send("GET", "/appointment/appointmentTypeEdit", "no", "42");

        AppointmentTypeForm form = (AppointmentTypeForm) request.getAttribute("form");
        assertThat(form.name()).isEqualTo("FAKE Consult");
        assertThat(form.location()).as("compared with the names of the sites").isEqualTo("FAKE Closed Site");
        assertThat(request.getAttribute("duration")).isEqualTo(60);
    }

    @Test
    void shouldShowTheListWithTheReason_whenTheTypeToEditDoesNotExist() throws Exception {
        assertRefused(send("GET", "/appointment/appointmentTypeEdit", "no", "41"), "Appointment type does not exist");
    }

    @Test
    void shouldSayOnce_whatTheLastChangeDid() throws Exception {
        when(types.remove(42)).thenReturn(true);

        MockHttpServletResponse deleted = send("POST", "/appointment/appointmentTypeDelete", "no", "42");

        assertThat(deleted.getRedirectedUrl()).isEqualTo("/carlos" + LIST);
        assertThat(notesOfTheListThatFollows()).isEqualTo(List.of("Appointment type deleted."));
        assertThat(notesOfTheListThatFollows()).as("after a reload").isIn(null, List.of());
        assertSaved(save("name", "FAKE Consult", "duration", "15"));
        assertThat(notesOfTheListThatFollows()).isEqualTo(List.of("Appointment type saved."));
    }

    @Test
    void shouldSayWhy_whenATypeWasNotDeleted() throws Exception {
        assertRefused(send("POST", "/appointment/appointmentTypeDelete", "no", "41"), "Appointment type does not exist");

        when(types.remove(42)).thenThrow(new IllegalStateException("FAKE failure"));
        assertRefused(send("POST", "/appointment/appointmentTypeDelete", "no", "42"),
                "Appointment type could not be deleted.");
    }

    @ParameterizedTest
    @CsvSource({"GET,/appointment/appointmentTypeEdit", "POST,/appointment/appointmentTypeDelete"})
    void shouldAnswer400_whenNoTypeIsNamed(String method, String address) throws Exception {
        assertThat(send(method, address).getStatus()).isEqualTo(400);
        assertThat(send(method, address, "no", "x").getStatus()).isEqualTo(400);
        verify(types, never()).remove(any(Object.class));
    }

    private MockHttpServletResponse save(String... fields) throws Exception {
        return send("POST", "/appointment/appointmentTypeSave", fields);
    }

    /** Fields without a value are not sent. */
    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < fields.length; i += 2) {
            if (fields[i + 1] != null) {
                request.setParameter(fields[i], fields[i + 1]);
            }
        }
        return pages.send(request);
    }

    /** Opens the list in the session of the last request. */
    private Object notesOfTheListThatFollows() throws Exception {
        MockHttpServletRequest list = pages.request("GET", LIST);
        list.setSession(request.getSession());
        assertThat(pages.send(list).getForwardedUrl()).isEqualTo(PAGE);
        return list.getAttribute("actionMessages");
    }

    private void assertSaved(MockHttpServletResponse answer) {
        assertThat(request.getAttribute("actionErrors")).isIn(null, List.of());
        assertThat(answer.getRedirectedUrl()).isEqualTo("/carlos" + LIST);
    }

    private void assertRefused(MockHttpServletResponse answer, String reason) {
        assertThat(answer.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of(reason));
        verify(types, never()).persist(any());
        verify(types, never()).merge(any());
    }

    private AppointmentType added() {
        ArgumentCaptor<AppointmentType> type = ArgumentCaptor.forClass(AppointmentType.class);
        verify(types).persist(type.capture());
        return type.getValue();
    }

    private void openSites(String... names) {
        CarlosProperties.getInstance().setProperty("multisites", "on");
        List<Site> open = Stream.of(names).map(name -> {
            Site site = new Site();
            site.setName(name);
            return site;
        }).toList();
        when(sites.getAllActiveSites()).thenReturn(open);
    }
}
