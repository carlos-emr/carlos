/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.service.ReferralLabelPdfService;
import io.github.carlos_emr.carlos.commn.web.ReferralLabelChecklist.Label;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import net.sf.jasperreports.engine.JRException;

/** The user has the doctors 7 and 8 on the list, which has the revision 2. */
@DisplayName("ReferralLabelController")
@Tag("unit")
class ReferralLabelControllerUnitTest {

    private static final String LABEL = "/printReferralLabelAction";
    private static final byte[] PDF = "%PDF FAKE".getBytes(StandardCharsets.UTF_8);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReferralLabelPdfService pdfs = mock(ReferralLabelPdfService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ReferralLabelController.class,
            () -> new ReferralLabelController(pdfs));
    private final MockHttpServletRequest request = pages.signedIn("GET", LABEL);
    private final ReferralLabelChecklist checklist = ReferralLabelChecklist.of(request.getSession());

    @BeforeEach
    void setUp() throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        checklist.add(0, new Label(7, "FAKE-Seven"));
        checklist.add(1, new Label(8, "FAKE-Eight"));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldPrintOneLabel_andLeaveTheListAlone() throws Exception {
        when(pdfs.labels(List.of(9))).thenReturn(PDF);

        MockHttpServletResponse response = send("billingreferralNo", "9");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/pdf");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("inline; filename=label_.pdf");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(checklist.selection().doctors()).containsExactly(7, 8);
    }

    @Test
    void shouldPrintTheListAndEmptyIt_whenTheUserAsksForAll() throws Exception {
        when(pdfs.labels(List.of(7, 8))).thenReturn(PDF);

        MockHttpServletResponse response = printList("2");

        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(checklist.selection().labels()).isEmpty();
        assertThat(checklist.selection().revision()).isEqualTo(3);
    }

    @Test
    void shouldKeepTheNewList_whenItWasChangedDuringThePrint() throws Exception {
        when(pdfs.labels(List.of(7, 8))).thenAnswer(_ -> {
            checklist.add(2, new Label(9, "FAKE-Nine"));
            return PDF;
        });

        assertThat(printList("2").getContentAsByteArray()).isEqualTo(PDF);

        assertThat(checklist.selection().doctors()).containsExactly(7, 8, 9);
    }

    @Test
    void shouldPrintNothing_whenTheWindowShowsAnOlderList() throws Exception {
        MockHttpServletResponse response = printList("1");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader(ReferralLabelChecklist.REVISION_HEADER)).isEqualTo("2");
        assertThat(checklist.selection().doctors()).containsExactly(7, 8);
        verifyNoInteractions(pdfs);
    }

    @Test
    void shouldPrintNothing_whenTheListIsEmpty() throws Exception {
        checklist.clear(2);

        assertThat(printList("3").getStatus()).isEqualTo(400);

        verifyNoInteractions(pdfs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678901", "invalid", "", "0", "-1"})
    void shouldPrintNothing_whenTheNumberCannotBeRead(String number) throws Exception {
        assertThat(send("billingreferralNo", number).getStatus()).isEqualTo(400);

        verifyNoInteractions(pdfs);
    }

    @Test
    void shouldKeepTheList_whenALabelCannotBeMade() throws Exception {
        when(pdfs.labels(List.of(7, 8))).thenThrow(new JRException("FAKE detail"));

        MockHttpServletResponse response = printList("2");

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(String.valueOf(response.getErrorMessage())).doesNotContain("FAKE detail");
        assertThat(checklist.selection().doctors()).containsExactly(7, 8);
    }

    @Test
    void shouldSayThatTheServerIsBusy_whenAllReportSessionsAreInUse() throws Exception {
        when(pdfs.labels(List.of(7, 8))).thenThrow(new ReportCapacityException());

        assertThat(printList("2").getStatus()).isEqualTo(503);

        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
        assertThat(checklist.selection().doctors()).containsExactly(7, 8);
    }

    @Test
    void shouldSaySo_whenTheDoctorIsGone() throws Exception {
        when(pdfs.labels(List.of(9))).thenThrow(new ReferralLabelPdfService.UnknownDoctorException());

        assertThat(send("billingreferralNo", "9").getStatus()).isEqualTo(404);
    }

    @Test
    void shouldRefuse_whenTheRightIsMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(false);

        assertThat(send("billingreferralNo", "9").getStatus()).isEqualTo(403);

        verifyNoInteractions(pdfs);
    }

    private MockHttpServletResponse printList(String revision) throws Exception {
        request.setRequestURI("/carlos/printReferralLabelChecklist");
        request.setServletPath("/printReferralLabelChecklist");
        return send("revision", revision);
    }

    private MockHttpServletResponse send(String... parameters) throws Exception {
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }
}
