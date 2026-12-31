/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

package io.github.carlos_emr.carlos.tickler.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.log.LogActionTestHooks;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.tickler.dto.TicklerCommentDTO;
import io.github.carlos_emr.carlos.tickler.dto.TicklerLinkDTO;
import io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * One page of the list. The record of patient 7 is locked, that of patient 8 is open; what is attached belongs to its
 * patient and is readable, unless a test says otherwise.
 *
 * @since 2026-12-31
 */
@DisplayName("A page of the list of ticklers")
@Tag("unit")
@Tag("tickler")
@Tag("security")
class TicklerListLoaderUnitTest {

    private final TicklerManager ticklers = mock(TicklerManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TicklerAttachmentService attachments = mock(TicklerAttachmentService.class);
    private final TicklerListLoader loader = new TicklerListLoader(ticklers, rights, attachments);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final OscarLogDao log = mock(OscarLogDao.class);
    private final CustomFilter filter = new CustomFilter();
    private final ClinicSettings settings = new ClinicSettings().set("tickler_warn_period", "");

    @BeforeEach
    void open() {
        Security login = mock(Security.class);
        when(login.getSecurityNo()).thenReturn(42);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(user.getLoggedInProvider()).thenReturn(mock(Provider.class));
        when(user.getLoggedInSecurity()).thenReturn(login);
        when(rights.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(rights.hasPrivilegeReadOnly(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(8))).thenReturn(true);
        when(rights.getSecurityObjects(user)).thenReturn(
                List.of(new Secobjprivilege("doctor", "_eChart$7", "|o|", 0, "999998")));
        when(attachments.belongsToPatient(any(), any(), anyInt(), any(), any())).thenReturn(true);
        when(attachments.canReadDocument(any(), anyInt())).thenReturn(true);
        LogActionTestHooks.useOscarLogDao(log);
    }

    @AfterEach
    void close() {
        LogActionTestHooks.useOscarLogDao(null);
        settings.close();
    }

    private static TicklerListDTO tickler(int number, Integer patient, TicklerDocs... attached) {
        TicklerListDTO tickler = new TicklerListDTO();
        tickler.setId(number);
        tickler.setDemographicNo(patient);
        tickler.setLinks(Arrays.stream(attached).map(TicklerLinkDTO::fromTicklerDocs).toList());
        return tickler;
    }

    private static TicklerDocs attached(int item, String kind) {
        return new TicklerDocs(81, item, kind, "999998");
    }

    private TicklerListViewModel load(TicklerListDTO... stored) {
        when(ticklers.getTicklerDTOs(any(), any(), anyInt(), anyInt())).thenReturn(List.of(stored));
        return loader.load(user, new TicklerListQuery(filter, 1, 0, 25), Locale.CANADA);
    }

    /** What the script of the page gets. */
    private static JsonNode json(TicklerListViewModel page) throws JsonProcessingException {
        ObjectMapper mapper = new ObjectMapper();
        return mapper.readTree(mapper.writeValueAsString(page));
    }

    private static Date daysAgo(int days) {
        return Date.from(Instant.now().minus(Duration.ofDays(days)));
    }

    // Counting

    @Test
    void shouldCountAllAndTheFoundOnes_whenATextIsSearched() {
        filter.setSearchTerm("call");
        when(ticklers.getNumTicklers(eq(user), any())).thenAnswer(call -> {
            assertThat(((CustomFilter) call.getArgument(1)).getSearchTerm()).isNull();
            return 9;
        });
        when(ticklers.getNumTicklersFiltered(eq(user), argThat(asked -> "call".equals(asked.getSearchTerm())))).thenReturn(2);

        TicklerListViewModel page = load();

        assertThat(page.recordsTotal()).isEqualTo(9);
        assertThat(page.recordsFiltered()).isEqualTo(2);
    }

    @Test
    void shouldCountOnce_whenNoTextIsSearched() {
        when(ticklers.getNumTicklers(eq(user), any())).thenReturn(9);

        TicklerListViewModel page = load();

        assertThat(page.recordsTotal()).isEqualTo(9).isEqualTo(page.recordsFiltered());
        verify(ticklers, never()).getNumTicklersFiltered(any(), any());
    }

    /** To the query, a length of 0 would mean no limit. */
    @Test
    void shouldOnlyCount_whenThePageHasNoLength() {
        when(ticklers.getNumTicklers(eq(user), any())).thenReturn(3);

        TicklerListViewModel page = loader.load(user, new TicklerListQuery(filter, 1, 0, 0), Locale.CANADA);

        assertThat(page.recordsTotal()).isEqualTo(3);
        assertThat(page.data()).isEmpty();
        verify(ticklers, never()).getTicklerDTOs(any(), any(), anyInt(), anyInt());
        verify(log).persist(argThat((OscarLog entry) -> "TicklerList2Action".equals(entry.getAction())));
        verifyNoMoreInteractions(log);
    }

    @ParameterizedTest
    @CsvSource({"100, 100", "501, 500", "-1, 500"})
    void shouldReadAtMostFiveHundred_atOnce(int length, int read) {
        loader.load(user, new TicklerListQuery(filter, 1, 50, length), Locale.CANADA);

        verify(ticklers).getTicklerDTOs(user, filter, 50, read);
    }

    // Patients

    @Test
    void shouldLeaveOutThePatientsOfLockedRecords_andNoteWhatWasShown() throws Exception {
        TicklerListDTO hidden = tickler(71, 7);
        hidden.setMessage("FAKE-LOCKED-TICKLER");
        hidden.setComments(List.of(new TicklerCommentDTO(72, 71, "FAKE-LOCKED-COMMENT", new Date(), "Hidden", "Provider")));
        when(ticklers.getNumTicklers(eq(user), any())).thenAnswer(call -> {
            assertThat(((CustomFilter) call.getArgument(1)).getExcludedDemographicNos()).containsExactly(7);
            return 2;
        });

        TicklerListViewModel page = load(hidden, tickler(81, 8), tickler(91, null));

        assertThat(filter.getExcludedDemographicNos()).containsExactly(7);
        assertThat(page.data()).extracting(TicklerListViewModel.Row::id, TicklerListViewModel.Row::demographicNo)
                .containsExactly(tuple(81, 8), tuple(91, null));
        assertThat(json(page).toString()).doesNotContain("FAKE-LOCKED");

        verify(log).persist(argThat((OscarLog entry) -> "TicklerList2Action".equals(entry.getAction())
                && "draw=1,start=0,length=25,total=2".equals(entry.getData())));
        ArgumentCaptor<List<OscarLog>> reads = ArgumentCaptor.captor();
        verify(log).persistBatch(reads.capture());
        assertThat(reads.getValue()).extracting(OscarLog::getContentId, OscarLog::getDemographicId)
                .containsExactly(tuple("81", 8), tuple("91", null));
        assertThat(reads.getValue()).allSatisfy(read -> {
            assertThat(read).extracting(OscarLog::getAction, OscarLog::getContent, OscarLog::getProviderNo,
                    OscarLog::getSecurityId, OscarLog::getData).containsExactly("read", "tickler", "999998", 42, null);
            assertThat(read.getCreated()).isNotNull();
        });
        verifyNoMoreInteractions(log);
    }

    // What the page gets

    @Test
    void shouldSendTheFields_thatTheScriptOfThePageReads() throws Exception {
        TicklerListDTO tickler = tickler(81, 8);
        tickler.setMessage("FAKE <b>call</b>");
        tickler.setServiceDate(new Date(java.sql.Date.valueOf("2026-08-02").getTime()));
        tickler.setCreateDate(java.sql.Date.valueOf("2026-08-01"));
        tickler.setStatus(Tickler.STATUS.C);
        tickler.setPriority(Tickler.PRIORITY.High);
        tickler.setDemographicLastName("FAKE-Patient");
        tickler.setDemographicFirstName("Ann");
        tickler.setCreatorLastName("FAKE-Author");
        tickler.setCreatorFirstName("Bo");
        tickler.setAssigneeLastName("FAKE-Nurse");
        tickler.setAssigneeFirstName("Cy");

        JsonNode page = json(load(tickler));

        assertThat(page).isEqualTo(new ObjectMapper().readTree("""
                {"draw": 1, "recordsTotal": 0, "recordsFiltered": 0, "comments": {}, "data": [{"id": 81,
                 "message": "FAKE <b>call</b>", "serviceDate": "2026-08-02", "createDate": "2026-08-01", "status": "C",
                 "statusDesc": "Complete", "priority": "High", "demographicNo": 8,
                 "demographicName": "FAKE-Patient, Ann", "creatorName": "FAKE-Author, Bo",
                 "assigneeName": "FAKE-Nurse, Cy", "warning": false, "hasComments": false, "links": []}]}
                """));
    }

    @Test
    void shouldSendEmptyTexts_whereNothingIsStored() throws Exception {
        JsonNode row = json(load(tickler(91, null))).get("data").get(0);

        assertThat(row.get("demographicNo").isNull()).isTrue();
        assertThat(row.get("priority").asText()).isEqualTo("Normal");
        assertThat(List.of("message", "serviceDate", "createDate", "status", "statusDesc")).allSatisfy(field ->
                assertThat(row.get(field).asText("missing")).as(field).isEmpty());
    }

    @Test
    void shouldShowTheTimeOfACommentOfToday_andTheDayOfAnOlderOne() throws Exception {
        LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
        TicklerListDTO tickler = tickler(81, 8);
        tickler.setComments(List.of(
                new TicklerCommentDTO(1, 81, "FAKE old", java.sql.Date.valueOf("2026-01-02"), "FAKE-Nurse", "Cy"),
                new TicklerCommentDTO(2, 81, "FAKE new", Date.from(now.atZone(ZoneId.systemDefault()).toInstant()),
                        "FAKE-Nurse", "Cy")));

        JsonNode page = json(load(tickler, tickler(82, 8)));

        assertThat(page.get("data").get(0).get("hasComments").asBoolean()).isTrue();
        assertThat(page.get("comments")).isEqualTo(new ObjectMapper().readTree("""
                {"81": [{"id": 1, "message": "FAKE old", "updateDate": "2026-01-02", "providerName": "FAKE-Nurse, Cy",
                         "isToday": false},
                        {"id": 2, "message": "FAKE new", "updateDate": "%s", "providerName": "FAKE-Nurse, Cy",
                         "isToday": true}]}
                """.formatted(now.format(DateTimeFormatter.ofPattern("HH:mm")))));
    }

    @ParameterizedTest
    @CsvSource({"3, 4, true", "3, 3, true", "3, 2, false", "0, 100, false", "'', 100, false", "soon, 100, false"})
    void shouldWarnOfAnOverdueTickler_afterTheDaysOfTheClinic(String days, int age, boolean warning) {
        settings.set("tickler_warn_period", days);
        TicklerListDTO tickler = tickler(81, 8);
        tickler.setServiceDate(daysAgo(age));

        assertThat(load(tickler).data()).singleElement().extracting(TicklerListViewModel.Row::warning).isEqualTo(warning);
    }

    // Attachments

    private JsonNode links(TicklerListDTO tickler) throws JsonProcessingException {
        return json(load(tickler)).get("data").get(0).get("links");
    }

    private void assertClosed(JsonNode link, String kind) throws JsonProcessingException {
        assertThat(link).isEqualTo(new ObjectMapper().readTree("{\"tableName\": \"" + kind + "\", \"restricted\": true}"));
    }

    @Test
    void shouldHideTheNumber_whenTheUserMayNotReadItemsOfThisKind() throws Exception {
        when(rights.hasPrivilege(user, "_edoc", "r", "8")).thenReturn(false);
        TicklerDocs lab = attached(77, TicklerDocs.DOCTYPE_LAB);
        lab.setLabType("MDS");

        JsonNode links = links(tickler(81, 8, attached(11, TicklerDocs.DOCTYPE_DOC), lab));

        assertThat(links).hasSize(2);
        assertClosed(links.get(0), "DOC");
        assertThat(links.get(1).get("tableName").asText()).isEqualTo("MDS");
        assertThat(links.get(1).get("tableId").asInt()).isEqualTo(77);
        assertThat(links.get(1).has("restricted")).isFalse();
        verify(attachments, never()).canReadDocument(any(), anyInt());
    }

    @Test
    void shouldHideEveryNumber_whenTicklersOfThePatientAreClosed() throws Exception {
        when(rights.hasPrivilege(user, "_tickler", "r", "8")).thenReturn(false);
        TicklerListDTO tickler = tickler(81, 8, attached(11, TicklerDocs.DOCTYPE_DOC));
        TicklerLinkDTO withoutKind = new TicklerLinkDTO();
        withoutKind.setTableName("DOC");
        withoutKind.setTableId(12L);
        tickler.setLinks(List.of(tickler.getLinks().getFirst(), withoutKind));

        JsonNode links = links(tickler);

        assertClosed(links.get(0), "DOC");
        assertClosed(links.get(1), "DOC");
        verify(rights, never()).hasPrivilege(any(), eq("_edoc"), anyString(), anyString());
    }

    /** The right for documents of the patient is there; the program or the queue of this one is closed. */
    @Test
    void shouldHideTheNumberOfADocument_thatItsViewerWouldRefuse() throws Exception {
        when(attachments.canReadDocument(user, 11)).thenReturn(false);

        JsonNode links = links(tickler(81, 8, attached(11, TicklerDocs.DOCTYPE_DOC)));

        assertThat(links).hasSize(1);
        assertClosed(links.get(0), "DOC");
    }

    @Test
    void shouldLeaveOutAnItem_thatWasMovedToAnotherPatient() throws Exception {
        when(attachments.belongsToPatient(user, DocumentType.DOC, 11, null, 8)).thenReturn(false);
        TicklerDocs lab = attached(77, TicklerDocs.DOCTYPE_LAB);
        lab.setLabType("MDS");

        JsonNode links = links(tickler(81, 8, attached(11, TicklerDocs.DOCTYPE_DOC), lab));

        assertThat(links).hasSize(1);
        assertThat(links.get(0).get("tableId").asInt()).isEqualTo(77);
        verify(attachments).belongsToPatient(user, DocumentType.LAB, 77, "MDS", 8);
    }

    @Test
    void shouldAskEachQuestionOnce_forAllTicklersOfAPage() {
        TicklerDocs document = attached(11, TicklerDocs.DOCTYPE_DOC);

        load(tickler(81, 8, document), tickler(82, 8, document), tickler(83, 8, document));

        verify(attachments, times(1)).belongsToPatient(user, DocumentType.DOC, 11, null, 8);
        verify(attachments, times(1)).canReadDocument(user, 11);
        verify(rights, times(1)).hasPrivilege(user, "_tickler", "r", "8");
        verify(rights, times(1)).hasPrivilege(user, "_edoc", "r", "8");
    }

    @Test
    void shouldNameTheForm_thatIsAttached() throws Exception {
        when(attachments.formNamesByFormId(user, 8)).thenReturn(Map.of("12", "FAKE form"));

        JsonNode links = links(tickler(81, 8, attached(12, TicklerDocs.DOCTYPE_FORM), attached(13, TicklerDocs.DOCTYPE_FORM)));

        assertThat(links.get(0).get("formName").asText()).isEqualTo("FAKE form");
        assertThat(links.get(1).get("tableId").asInt()).isEqualTo(13);
        assertThat(links.get(1).has("formName")).as("the page then shows it without a link").isFalse();
        verify(attachments, times(1)).formNamesByFormId(user, 8);
    }

    @Test
    void shouldNotLookForFormNames_withoutAForm() {
        load(tickler(81, 8, attached(11, TicklerDocs.DOCTYPE_DOC)));

        verify(attachments, never()).formNamesByFormId(any(), any());
    }

    @Test
    void shouldAskNothingAboutAttachments_whenThereAreNone() {
        load(tickler(81, 8));

        verifyNoInteractions(attachments);
    }
}
