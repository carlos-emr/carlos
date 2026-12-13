/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicQueryFavouritesDao;
import io.github.carlos_emr.carlos.commn.model.DemographicQueryFavourite;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * "Delete Selected" on the saved demographic-report queries (route {@code report/DeleteDemographicReport}).
 *
 * <p>The action needs {@code _report} write, then archives each posted {@code queryFavourite} row:
 * the saved-query list reads rows whose {@code archived} is {@code "1"}, and a delete sets it to
 * {@code "0"} and merges the row. A browser script covers the whole page; these cases read the
 * action alone, with the data access mocked (FAKE rows only).
 *
 * <p>Not here: the refusal of a GET, which {@code HttpMethodGuardFilter} gives this route by its
 * {@code Delete} name.
 */
@Tag("unit")
@Tag("report")
class RptDemographQueryFavouriteDelete2ActionUnitTest extends CarlosUnitTestBase {

    private static final String PARAMETER = "queryFavourite";

    private MockHttpServletRequest request;
    private LoggedInInfo login;
    private SecurityInfoManager security;
    private DemographicQueryFavouritesDao favourites;
    private MockedStatic<ServletActionContext> servlet;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/report/DeleteDemographicReport");
        login = mock(LoggedInInfo.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        favourites = createAndRegisterMock(DemographicQueryFavouritesDao.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
    }

    @AfterEach
    void tearDown() {
        servlet.close();
    }

    private void grantReportWrite() {
        when(security.hasPrivilege(login, "_report", "w", null)).thenReturn(true);
    }

    private DemographicQueryFavourite liveFavourite(int id) {
        DemographicQueryFavourite favourite = new DemographicQueryFavourite();
        favourite.setQueryName("FAKE saved query " + id);
        favourite.setArchived("1");
        when(favourites.find(id)).thenReturn(favourite);
        return favourite;
    }

    @Test
    void shouldRefuseAndTouchNothing_whenReportWriteIsMissing() {
        request.setParameter(PARAMETER, "5");
        DemographicQueryFavourite favourite = liveFavourite(5);

        assertThatThrownBy(() -> new RptDemographQueryFavouriteDelete2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");

        verify(security).hasPrivilege(login, "_report", "w", null);
        verify(favourites, never()).merge(any());
        assertThat(favourite.getArchived()).isEqualTo("1");
    }

    @Test
    void shouldDeleteNothing_whenNoQueryIsPosted() {
        grantReportWrite();

        assertThat(new RptDemographQueryFavouriteDelete2Action().execute())
                .isEqualTo(ActionSupport.SUCCESS);

        verifyNoInteractions(favourites);
    }

    @Test
    void shouldArchiveTheRowAndMergeIt_whenOneQueryIsPosted() {
        grantReportWrite();
        request.setParameter(PARAMETER, "5");
        DemographicQueryFavourite favourite = liveFavourite(5);

        assertThat(new RptDemographQueryFavouriteDelete2Action().execute())
                .isEqualTo(ActionSupport.SUCCESS);

        // "0" is archived: the list asks for "1".
        assertThat(favourite.getArchived()).isEqualTo("0");
        // Only the flag changes: the row keeps its name.
        assertThat(favourite.getQueryName()).isEqualTo("FAKE saved query 5");
        verify(favourites).merge(favourite);
    }

    @Test
    void shouldArchiveEachPostedRowInTheOrderPosted_whenSeveralQueriesArePosted() {
        grantReportWrite();
        request.setParameter(PARAMETER, new String[] {"3", "9", "4"});
        DemographicQueryFavourite first = liveFavourite(3);
        DemographicQueryFavourite second = liveFavourite(9);
        DemographicQueryFavourite third = liveFavourite(4);

        assertThat(new RptDemographQueryFavouriteDelete2Action().execute())
                .isEqualTo(ActionSupport.SUCCESS);

        InOrder order = inOrder(favourites);
        order.verify(favourites).merge(first);
        order.verify(favourites).merge(second);
        order.verify(favourites).merge(third);
        assertThat(new String[] {first.getArchived(), second.getArchived(), third.getArchived()})
                .containsOnly("0");
    }

    @Test
    void shouldSkipAnIdWithNoRowAndStillArchiveTheNext_whenARowIsGone() {
        grantReportWrite();
        request.setParameter(PARAMETER, new String[] {"7", "8"});
        // No row 7 (the mock answers null for it).
        DemographicQueryFavourite eighth = liveFavourite(8);

        assertThat(new RptDemographQueryFavouriteDelete2Action().execute())
                .isEqualTo(ActionSupport.SUCCESS);

        verify(favourites, times(1)).merge(any());
        verify(favourites).merge(eighth);
        assertThat(eighth.getArchived()).isEqualTo("0");
    }

    @Test
    void shouldLeaveAnUnpostedRowAlone_whenOtherQueriesArePosted() {
        grantReportWrite();
        request.setParameter(PARAMETER, "3");
        DemographicQueryFavourite posted = liveFavourite(3);
        DemographicQueryFavourite unposted = liveFavourite(4);

        new RptDemographQueryFavouriteDelete2Action().execute();

        verify(favourites).merge(posted);
        verify(favourites, never()).find(4);
        verify(favourites, never()).merge(unposted);
        assertThat(unposted.getArchived()).isEqualTo("1");
    }

    @Test
    void shouldFailWithNumberFormatException_whenAPostedIdIsNotANumber() {
        grantReportWrite();
        request.setParameter(PARAMETER, "not-a-number");

        // Current behaviour: the id is parsed with Integer.parseInt and nothing catches it, so a
        // value that is not a number is an unhandled exception (a 500), and no row is touched.
        assertThatThrownBy(() -> new RptDemographQueryFavouriteDelete2Action().execute())
                .isInstanceOf(NumberFormatException.class);

        verifyNoInteractions(favourites);
    }
}
