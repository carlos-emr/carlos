/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.commn.service.EpisodeService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class EpisodeControllerUnitTest {
    private static final String FORM = "/WEB-INF/jsp/episode/episodeForm.jsp";
    private static final String CLOSING_PAGE = "/WEB-INF/jsp/episode/success.jsp";

    private final EpisodeDao dao = mock(EpisodeDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PageServletFixture pages = PageServletFixture.with(EpisodeController.class,
            () -> new EpisodeController(new EpisodeService(dao), rights));
    private final Map<String, String> submitted = new HashMap<>(Map.of("demographicNo", "10",
            "description", "Synthetic episode", "status", "Current", "startDate", "2026-01-02"));
    private MockHttpServletRequest request;

    @BeforeEach void grantEverything() {
        when(rights.hasPrivilege(any(), eq("_demographic"), anyString(), anyInt())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_eChart"), anyString(), anyString())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
    }

    @AfterEach void close() {
        pages.close();
    }

    private Episode stored(int patient) {
        Episode stored = new Episode();
        stored.setId(7);
        stored.setDemographicNo(patient);
        stored.setDescription("Original description");
        stored.setNotes("Notes of a pregnancy");
        when(dao.find(7)).thenReturn(stored);
        when(dao.findForUpdate(7)).thenReturn(stored);
        submitted.put("id", "7");
        return stored;
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> values) throws Exception {
        request = pages.signedIn(method, address);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private MockHttpServletResponse list() throws Exception {
        return send("GET", "/Episode", Map.of("demographicNo", "10"));
    }

    private MockHttpServletResponse edit(Map<String, String> values) throws Exception {
        return send("GET", "/EpisodeEdit", values);
    }

    private MockHttpServletResponse save() throws Exception {
        return send("POST", "/EpisodeSave", submitted);
    }

    @Test void shouldDenyRead_whenPatientAccessMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), eq(10))).thenReturn(false);
        assertThat(edit(Map.of("demographicNo", "10", "id", "7")).getStatus()).isEqualTo(403);
        verifyNoInteractions(dao);
        assertThat(request.getAttribute("episode")).isNull();
    }

    @ParameterizedTest @ValueSource(strings = {"chart right missing", "record restricted"})
    void shouldDenyEveryOperation_whenTheChartIsClosed(String reason) throws Exception {
        if ("record restricted".equals(reason)) when(rights.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(false);
        else when(rights.hasPrivilege(any(), eq("_eChart"), anyString(), eq("10"))).thenReturn(false);
        assertThat(list().getStatus()).isEqualTo(403);
        assertThat(edit(Map.of("demographicNo", "10")).getStatus()).isEqualTo(403);
        assertThat(save().getStatus()).isEqualTo(403);
        verifyNoInteractions(dao);
    }

    @Test void shouldDenySave_whenChartIsReadOnly() throws Exception {
        when(rights.hasPrivilege(any(), eq("_eChart"), eq("w"), eq("10"))).thenReturn(false);
        assertThat(save().getStatus()).isEqualTo(403);
        verifyNoInteractions(dao);
    }

    @ParameterizedTest @ValueSource(strings = {"_eChart", "_demographic", "record restricted", "no such episode"})
    void shouldHideTheEpisode_whenTheLinkNamesOnlyIt(String reason) throws Exception {
        if (!"no such episode".equals(reason)) stored(20);
        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("20"))).thenReturn(!"_eChart".equals(reason));
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), eq(20))).thenReturn(!"_demographic".equals(reason));
        when(rights.isAllowedAccessToPatientRecord(any(), eq(20))).thenReturn(!"record restricted".equals(reason));
        assertThat(edit(Map.of("id", "7")).getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("episode")).isNull();
        assertThat(request.getAttribute("demographicNo")).isNull();
    }

    @Test void shouldRejectRead_whenEpisodeBelongsToAnotherPatient() throws Exception {
        stored(20);
        assertThat(edit(Map.of("demographicNo", "10", "id", "7")).getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("episode")).isNull();
    }

    @Test void shouldShowEpisode_whenPatientMatches() throws Exception {
        Episode existing = stored(10);
        assertThat(edit(Map.of("demographicNo", "10", "id", "7")).getForwardedUrl()).isEqualTo(FORM);
        assertThat(request.getAttribute("episode")).isSameAs(existing);
    }

    @Test void shouldAuthorizeStoredPatient_whenLinkOmitsPatientParameter() throws Exception {
        Episode existing = stored(10);
        assertThat(edit(Map.of("id", "7")).getForwardedUrl()).isEqualTo(FORM);
        verify(rights).hasPrivilege(any(), eq("_demographic"), eq("r"), eq(10));
        assertThat(request.getAttribute("episode")).isSameAs(existing);
        assertThat(request.getAttribute("demographicNo")).isEqualTo("10");
    }

    @Test void shouldRejectEditor_whenPatientAndEpisodeMissing() throws Exception {
        assertThat(edit(Map.of()).getStatus()).isEqualTo(400);
        verifyNoInteractions(dao);
    }

    @Test void shouldPreserveStoredEpisode_whenPatientDoesNotMatch() throws Exception {
        Episode existing = stored(20);
        assertThat(save().getStatus()).isEqualTo(404);
        assertThat(existing.getDemographicNo()).isEqualTo(20);
        assertThat(existing.getDescription()).isEqualTo("Original description");
        verify(dao, never()).merge(any());
    }

    @Test void shouldPreserveStoredEpisode_whenWriteAccessDenied() throws Exception {
        Episode existing = stored(10);
        clearInvocations(dao);
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), eq(10))).thenReturn(false);
        assertThat(save().getStatus()).isEqualTo(403);
        assertThat(existing.getDescription()).isEqualTo("Original description");
        verifyNoInteractions(dao);
    }

    @Test void shouldPreserveIdentityAndNotes_whenUpdatingEpisode() throws Exception {
        Episode existing = stored(10);
        assertThat(save().getForwardedUrl()).isEqualTo(CLOSING_PAGE);
        assertThat(existing.getId()).isEqualTo(7);
        assertThat(existing.getDemographicNo()).isEqualTo(10);
        assertThat(existing.getDescription()).isEqualTo("Synthetic episode");
        assertThat(existing.getLastUpdateUser()).isEqualTo("999998");
        assertThat(existing.getNotes()).isEqualTo("Notes of a pregnancy");
        assertThat(request.getAttribute("parentAjaxId")).isEqualTo("episode");
        verify(dao).merge(existing);
    }

    @ParameterizedTest @ValueSource(strings = {"", "0"})
    void shouldCreateEpisode_whenSubmissionValid(String id) throws Exception {
        submitted.put("id", id);
        assertThat(save().getForwardedUrl()).isEqualTo(CLOSING_PAGE);
        verify(dao).persist(argThat((Episode e) -> e.getDemographicNo() == 10 && "Current".equals(e.getStatus())));
    }

    @Test void shouldRejectCompletion_whenEndDateMissing() throws Exception {
        Episode existing = stored(10);
        submitted.put("status", "Complete");
        assertThat(save().getStatus()).isEqualTo(400);
        assertThat(existing.getDescription()).isEqualTo("Original description");
        verify(dao, never()).merge(any());
    }

    @Test void shouldSaveCompletion_whenEndDatePresent() throws Exception {
        submitted.put("status", "Complete");
        submitted.put("endDate", "2026-02-03");
        assertThat(save().getForwardedUrl()).isEqualTo(CLOSING_PAGE);
        verify(dao).persist(argThat((Episode e) -> "2026-02-03".equals(e.getEndDateStr())));
    }

    @ParameterizedTest
    @CsvSource({"id,bad", "id,2147483648", "demographicNo,''", "demographicNo,0", "demographicNo,bad",
            "description,' '", "status,Unknown", "startDate,''", "startDate,2026-02-31", "startDate,2026-1-2",
            "endDate,2026-01-01", "endDate,bad"})
    void shouldRejectSave_whenAValueCannotBeStored(String field, String value) throws Exception {
        submitted.put(field, value);
        assertThat(save().getStatus()).isEqualTo(400);
        verifyNoInteractions(dao);
    }

    @ParameterizedTest @ValueSource(strings = {"-1", "8"})
    void shouldStoreNothing_whenNoEpisodeHasTheNumber(String id) throws Exception {
        submitted.put("id", id);
        assertThat(save().getStatus()).isEqualTo(404);
        verify(dao, never()).persist(any());
        verify(dao, never()).merge(any());
    }

    @ParameterizedTest @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectSave_whenTheRequestOnlyReads(String method) throws Exception {
        assertThat(send(method, "/EpisodeSave", submitted).getStatus()).isEqualTo(405);
        verifyNoInteractions(dao, rights);
    }

    @ParameterizedTest @ValueSource(strings = {"edit", "save", "list"})
    void shouldRejectTheParameter_whenItNamesAnOperation(String operation) throws Exception {
        Map<String, String> values = Map.of("demographicNo", "10", "method", operation);
        assertThat(send("GET", "/Episode", values).getStatus()).isEqualTo(400);
        assertThat(send("POST", "/Episode", values).getStatus()).isEqualTo(405);
        verifyNoInteractions(dao, rights);
    }
}
