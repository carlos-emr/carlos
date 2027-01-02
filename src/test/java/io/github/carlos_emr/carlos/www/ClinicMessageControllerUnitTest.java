/**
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
package io.github.carlos_emr.carlos.www;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemMessageDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("Clinic messages in the administration")
class ClinicMessageControllerUnitTest extends CarlosUnitTestBase {
    private static final String LIST = "/WEB-INF/jsp/admin/messages/clinicMessageList.jsp";
    private static final String FORM = "/WEB-INF/jsp/admin/messages/clinicMessageForm.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SystemMessageDao messages = mock(SystemMessageDao.class);
    private final SiteDao sites = mock(SiteDao.class);
    private MockedStatic<IsPropertiesOn> features;
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        features = mockStatic(IsPropertiesOn.class);
        var clinicMessages = new ClinicMessageManagerImpl(messages, sites, rights);
        servlet = PageServletFixture.with(rights, ClinicMessageController.class,
                () -> new ClinicMessageController(clinicMessages, new ClinicMessageSiteLoader(clinicMessages, sites), rights));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
        features.close();
    }

    private void grant(String object, String... levels) {
        for (String level : levels) {
            when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
        }
    }

    /** A clinic with two active sites and a closed one, and an administrator who belongs to the first. */
    private void sites(boolean restricted) {
        features.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
        if (restricted) {
            grant("_site_access_privacy", "r");
        }
        List<Site> all = List.of(site(10, "FAKE North", 1), site(20, "FAKE South", 1), site(30, "FAKE Closed", 0));
        when(sites.getAllSites()).thenReturn(all);
        when(sites.getAllActiveSites()).thenReturn(all.subList(0, 2));
        when(sites.getActiveSitesByProviderNo("999998")).thenReturn(all.subList(0, 1));
        for (Site site : all) {
            when(sites.getById(site.getSiteId())).thenReturn(site);
        }
    }

    private static Site site(int number, String name, int status) {
        Site site = new Site();
        site.setSiteId(number);
        site.setName(name);
        site.setStatus((byte) status);
        return site;
    }

    private SystemMessage stored(int id, Integer site) {
        SystemMessage message = new SystemMessage();
        message.setId(id);
        message.setMessage("FAKE stored");
        message.setSiteId(site);
        message.setExpiryDate(java.sql.Timestamp.valueOf("2099-02-03 04:05:00"));
        when(messages.find(Integer.valueOf(id))).thenReturn(message);
        return message;
    }

    private MockHttpServletRequest form(String... fields) {
        MockHttpServletRequest request = servlet.signedIn("POST", "/ClinicMessageSave");
        request.setParameter("id", "");
        request.setParameter("message", "FAKE notice");
        request.setParameter("expiryDate", "2099-12-31");
        request.setParameter("expiryTime", "23:58");
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return request;
    }

    private MockHttpServletRequest page(MockHttpServletRequest request, String jsp) throws Exception {
        MockHttpServletResponse response = servlet.send(request);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(jsp);
        return request;
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.systemMessage"})
    void shouldListTheMessages_withEitherReadRight(String right) throws Exception {
        grant(right, "r");
        SystemMessage message = stored(5, null);
        when(messages.findAll()).thenReturn(List.of(message));

        var request = page(servlet.signedIn("GET", "/ClinicMessage"), LIST);

        assertThat(request.getAttribute("clinicMessages")).isEqualTo(List.of(message));
        assertThat(request.getAttribute("siteNames")).isNull();
        assertThat(request.getAttribute("canWriteClinicMessages")).isEqualTo(Boolean.FALSE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.systemMessage"})
    void shouldAllowWriteControls_whenUserHoldsWriteRight(String right) throws Exception {
        grant(right, "r", "w");

        var request = page(servlet.signedIn("GET", "/ClinicMessage"), LIST);

        assertThat(request.getAttribute("canWriteClinicMessages")).isEqualTo(Boolean.TRUE);
    }

    @Test
    void shouldNameEachSite_atAClinicWithSites() throws Exception {
        grant("_admin", "r");
        sites(false);

        var names = page(servlet.signedIn("GET", "/ClinicMessage"), LIST).getAttribute("siteNames");

        assertThat(names).isEqualTo(java.util.Map.of(10, "FAKE North", 20, "FAKE South", 30, "FAKE Closed"));
    }

    @ParameterizedTest
    @CsvSource({"GET, /ClinicMessage, 'r'", "GET, /ClinicMessageEdit, 'w'", "POST, /ClinicMessageSave, 'w'",
        "POST, /ClinicMessageExpire, 'w'", "POST, /ClinicMessageDelete, 'w'"})
    void shouldRefuseTheUser_withoutTheRightOfTheOperation(String method, String address, String level) throws Exception {
        for (String object : List.of("_admin", "_admin.systemMessage")) {
            grant(object, level.equals("w") ? "r" : "w");
        }
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setParameter("id", "5");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(messages);
    }

    @ParameterizedTest
    @CsvSource({"GET, Save", "HEAD, Save", "GET, Expire", "HEAD, Expire", "GET, Delete", "HEAD, Delete"})
    void shouldChangeNothing_forAnotherMethodThanPost(String method, String operation) throws Exception {
        grant("_admin", "r", "w");
        MockHttpServletRequest request = servlet.signedIn(method, "/ClinicMessage" + operation);
        request.setParameter("id", "5");

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).contains("POST");
        verifyNoInteractions(messages);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "expire", "delete", "edit"})
    void shouldRefuseAnOperation_atTheAddressOfTheList(String operation) throws Exception {
        grant("_admin", "r", "w");
        MockHttpServletRequest request = servlet.signedIn("GET", "/ClinicMessage");
        request.setParameter("method", operation);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(messages);
    }

    @Test
    void shouldOfferAWeekUntilTheEndOfTheDay_forANewMessage() throws Exception {
        grant("_admin.systemMessage", "w");

        var form = (ClinicMessageForm) page(servlet.signedIn("GET", "/ClinicMessageEdit"), FORM).getAttribute("clinicMessage");

        assertThat(form.id()).isNull();
        assertThat(form.message()).isNull();
        assertThat(java.time.LocalDate.parse(form.expiryDate())).isBetween(
                java.time.LocalDate.now().plusDays(6), java.time.LocalDate.now().plusDays(7));
        assertThat(form.expiryTime()).isEqualTo("23:59");
    }

    @Test
    void shouldFillTheForm_withTheStoredMessage() throws Exception {
        grant("_admin", "w");
        stored(5, null);
        MockHttpServletRequest request = servlet.signedIn("GET", "/ClinicMessageEdit");
        request.setParameter("id", "5");

        assertThat(page(request, FORM).getAttribute("clinicMessage"))
                .isEqualTo(new ClinicMessageForm(5, "FAKE stored", null, "2099-02-03", "04:05"));
        assertThat(request.getAttribute("siteChoice")).isNull();
    }

    @Test
    void shouldShowTheListWithAnError_whenTheMessageIsGone() throws Exception {
        grant("_admin", "w");
        for (String operation : List.of("Edit", "Expire", "Delete")) {
            MockHttpServletRequest request = servlet.signedIn(operation.equals("Edit") ? "GET" : "POST",
                    "/ClinicMessage" + operation);
            request.setParameter("id", "77");
            grant("_admin", "r");

            assertThat(page(request, LIST).getAttribute("actionErrors")).asList()
                    .containsExactly("Clinic message was not found.");
        }
        verify(messages, never()).merge(any());
        verify(messages, never()).remove(any(SystemMessage.class));
    }

    @ParameterizedTest
    @CsvSource({"GET, Edit", "POST, Save", "POST, Expire", "POST, Delete"})
    void shouldRefuseANumberThatCannotBeRead_whateverTheOperation(String method, String operation) throws Exception {
        grant("_admin", "r", "w");
        MockHttpServletRequest request = servlet.signedIn(method, "/ClinicMessage" + operation);
        request.setParameter("id", "5x");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(messages);
    }

    @Test
    void shouldStoreANewMessageAndGoToTheList_withWhatTheFormSends() throws Exception {
        grant("_admin.systemMessage", "w");

        MockHttpServletResponse response = servlet.send(form("message", " FAKE clinic banner "));

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/ClinicMessage?done=saved");
        ArgumentCaptor<SystemMessage> saved = ArgumentCaptor.captor();
        verify(messages).persist(saved.capture());
        assertThat(saved.getValue().getMessage()).isEqualTo("FAKE clinic banner");
        assertThat(saved.getValue().getSiteId()).isNull();
        assertThat(new Date(saved.getValue().getExpiryDate().getTime()))
                .isEqualTo(new Date(java.sql.Timestamp.valueOf("2099-12-31 23:58:00").getTime()));
    }

    @Test
    void shouldChangeTheStoredMessage_whenTheFormHasItsNumber() throws Exception {
        grant("_admin", "w");
        SystemMessage message = stored(5, null);

        assertThat(servlet.send(form("id", "5")).getRedirectedUrl()).isEqualTo("/carlos/ClinicMessage?done=saved");

        verify(messages).merge(message);
        verify(messages, never()).persist(any());
        assertThat(message.getMessage()).isEqualTo("FAKE notice");
    }

    @ParameterizedTest
    @CsvSource({"saved, Clinic message saved.", "expired, Clinic message expired.", "deleted, Clinic message deleted."})
    void shouldSayWhatWasDone_onTheList(String done, String text) throws Exception {
        grant("_admin", "r");
        MockHttpServletRequest request = servlet.signedIn("GET", "/ClinicMessage");
        request.setParameter("done", done);

        assertThat(page(request, LIST).getAttribute("actionMessages")).asList().containsExactly(text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "expiryDate |            | Expiry date and time are required.",
        "expiryTime |            | Expiry date and time are required.",
        "expiryDate | 2099-02-30 | Expiry date/time must use YYYY-MM-DD and HH:mm (24-hour) format.",
        "expiryDate | 31/12/2099 | Expiry date/time must use YYYY-MM-DD and HH:mm (24-hour) format.",
        "expiryTime | 24:01      | Expiry date/time must use YYYY-MM-DD and HH:mm (24-hour) format.",
        "message    |            | Message text is required."})
    void shouldShowTheFormAgainWithWhatWasEntered_whenAValueIsNotAccepted(String field, String value, String text)
            throws Exception {
        grant("_admin", "w");
        String entered = value == null ? "" : value;

        MockHttpServletRequest request = page(form(field, entered), FORM);

        assertThat(request.getAttribute("actionErrors")).asList().containsExactly(text);
        var form = (ClinicMessageForm) request.getAttribute("clinicMessage");
        assertThat(form).isEqualTo(new ClinicMessageForm(null, field.equals("message") ? entered : "FAKE notice", null,
                field.equals("expiryDate") ? entered : "2099-12-31", field.equals("expiryTime") ? entered : "23:58"));
        verifyNoInteractions(messages);
    }

    @Test
    void shouldRefuseATextOverTheLimit_withoutStoringIt() throws Exception {
        grant("_admin", "w");

        assertThat(page(form("message", "F".repeat(4001)), FORM).getAttribute("actionErrors")).asList()
                .containsExactly("Message text exceeds maximum length.");
        verifyNoInteractions(messages);
    }

    @Test
    void shouldEndAMessage_withThePressOfExpireNow() throws Exception {
        grant("_admin", "w");
        SystemMessage message = stored(5, null);
        MockHttpServletRequest request = servlet.signedIn("POST", "/ClinicMessageExpire");
        request.setParameter("id", "5");

        assertThat(servlet.send(request).getRedirectedUrl()).isEqualTo("/carlos/ClinicMessage?done=expired");

        assertThat(message.getExpiryDate()).isBefore(new Date());
        verify(messages).merge(message);
    }

    @Test
    void shouldDeleteAMessage_withThePressOfDelete() throws Exception {
        grant("_admin", "w");
        SystemMessage message = stored(5, null);
        MockHttpServletRequest request = servlet.signedIn("POST", "/ClinicMessageDelete");
        request.setParameter("id", "5");

        assertThat(servlet.send(request).getRedirectedUrl()).isEqualTo("/carlos/ClinicMessage?done=deleted");

        verify(messages).remove(message);
    }

    @Test
    void shouldOfferTheOwnSitesOnly_toARestrictedAdministrator() throws Exception {
        grant("_admin.systemMessage", "w");
        sites(true);

        var choice = (ClinicMessageSiteLoader.SiteChoice) page(servlet.signedIn("GET", "/ClinicMessageEdit"), FORM)
                .getAttribute("siteChoice");

        assertThat(choice.restricted()).isTrue();
        assertThat(choice.sites()).extracting(Site::getSiteId).containsExactly(10);
        assertThat(choice.inactive()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"GET, Edit", "POST, Save", "POST, Expire", "POST, Delete"})
    void shouldRefuseTheMessageOfAnotherSite_toARestrictedAdministrator(String method, String operation) throws Exception {
        grant("_admin.systemMessage", "r", "w");
        sites(true);
        stored(5, 20);
        MockHttpServletRequest request = operation.equals("Save") ? form("siteId", "10")
                : servlet.signedIn(method, "/ClinicMessage" + operation);
        request.setParameter("id", "5");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        verify(messages, never()).merge(any());
        verify(messages, never()).remove(any(SystemMessage.class));
    }

    @Test
    void shouldKeepTheClosedSiteOfAStoredMessage_asItsOwnEntry() throws Exception {
        grant("_admin", "w");
        sites(false);
        stored(5, 30);
        MockHttpServletRequest request = servlet.signedIn("GET", "/ClinicMessageEdit");
        request.setParameter("id", "5");

        var choice = (ClinicMessageSiteLoader.SiteChoice) page(request, FORM).getAttribute("siteChoice");

        assertThat(choice.sites()).extracting(Site::getSiteId).containsExactly(10, 20);
        assertThat(choice.inactive().getName()).isEqualTo("FAKE Closed");
    }

    @Test
    void shouldNotNameASiteThatOnlyTheRequestNames_toARestrictedAdministrator() throws Exception {
        grant("_admin.systemMessage", "w");
        sites(true);

        MockHttpServletRequest request = page(form("siteId", "20", "message", ""), FORM);

        assertThat(((ClinicMessageSiteLoader.SiteChoice) request.getAttribute("siteChoice")).inactive()).isNull();
        verify(sites, never()).getById(20);
    }

    @Test
    void shouldRefuseAClosedSite_forANewMessage() throws Exception {
        grant("_admin", "w");
        sites(false);

        MockHttpServletRequest request = page(form("siteId", "30"), FORM);

        assertThat(request.getAttribute("actionErrors")).asList().containsExactly("Selected site is inactive.");
        assertThat(((ClinicMessageSiteLoader.SiteChoice) request.getAttribute("siteChoice")).inactive().getName())
                .isEqualTo("FAKE Closed");
        verifyNoInteractions(messages);
    }

    /** Opens the form for a new message and returns the token it was given. */
    private String openedForm(MockHttpSession session) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/ClinicMessageEdit");
        request.setSession(session);
        return (String) page(request, FORM).getAttribute("submissionToken");
    }

    private MockHttpServletResponse send(MockHttpSession session, String token, String... fields) throws Exception {
        MockHttpServletRequest request = form(fields);
        request.setSession(session);
        request.setParameter(FormSubmissionGuard.PARAMETER, token);
        return servlet.send(request);
    }

    private MockHttpSession session() {
        return (MockHttpSession) servlet.signedIn("GET", "/ClinicMessage").getSession();
    }

    @Test
    void shouldStoreOneMessage_whenTheFormIsSentTwice() throws Exception {
        grant("_admin", "w");
        MockHttpSession session = session();
        String token = openedForm(session);

        assertThat(send(session, token).getRedirectedUrl()).isEqualTo("/carlos/ClinicMessage?done=saved");
        assertThat(send(session, token).getRedirectedUrl()).isEqualTo("/carlos/ClinicMessage?done=saved");

        verify(messages).persist(any());
    }

    @Test
    void shouldAcceptTheCorrectedForm_afterARefusal() throws Exception {
        grant("_admin", "w");
        MockHttpSession session = session();
        String token = openedForm(session);
        MockHttpServletRequest refused = form("message", "", FormSubmissionGuard.PARAMETER, token);
        refused.setSession(session);

        String next = (String) page(refused, FORM).getAttribute("submissionToken");

        assertThat(send(session, next).getRedirectedUrl()).isEqualTo("/carlos/ClinicMessage?done=saved");
        verify(messages).persist(any());
    }

    @Test
    void shouldStoreNothing_forAFormThisSessionDidNotOpen() throws Exception {
        grant("_admin", "w");

        MockHttpServletResponse response = send(session(), "FAKE-unknown");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verifyNoInteractions(messages);
    }

    @Test
    void shouldGiveNoToken_toTheFormOfAStoredMessage() throws Exception {
        grant("_admin", "w");
        stored(5, null);
        MockHttpServletRequest request = servlet.signedIn("GET", "/ClinicMessageEdit");
        request.setParameter("id", "5");

        assertThat(page(request, FORM).getAttribute("submissionToken")).isNull();
    }
}
