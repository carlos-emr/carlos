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
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.lab.service.RequisitionLinkService;
import io.github.carlos_emr.carlos.lab.service.RequisitionLinkService.Requisition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
@DisplayName("The window that links a report with its requisition")
class RequisitionLinkControllerUnitTest {

    private static final String SAVE = "/lab/SaveRequisitionLink";
    private static final String CLOSE = "/WEB-INF/jsp/oscarMDS/Close.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RequisitionLinkService requisitions = mock(RequisitionLinkService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, RequisitionLinkController.class,
            () -> new RequisitionLinkController(mock(LabRequestReportLinkDao.class), requisitions));

    @BeforeEach
    void mayWriteLabs() {
        when(rights.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(true);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletRequest choose(String requisition) {
        MockHttpServletRequest request = pages.signedIn("POST", SAVE);
        request.setParameter("table", "hl7TextMessage");
        request.setParameter("rptid", "42");
        request.setParameter("linkReqId", requisition);
        return request;
    }

    @Test
    void shouldCloseTheWindow_afterLinking() throws Exception {
        when(requisitions.link("hl7TextMessage", 42, "eform_data:7")).thenReturn(true);

        assertThat(pages.send(choose("eform_data:7")).getForwardedUrl()).isEqualTo(CLOSE);
    }

    @Test
    void shouldTakeTheLinkAway_whenTheEmptyEntryIsChosen() throws Exception {
        when(requisitions.unlink("hl7TextMessage", 42)).thenReturn(true);

        assertThat(pages.send(choose("-1")).getForwardedUrl()).isEqualTo(CLOSE);

        verify(requisitions).unlink("hl7TextMessage", 42);
        verifyNoMoreInteractions(requisitions);
    }

    @Test
    void shouldSayThatNothingWasSaved_whenTheRequisitionIsGone() throws Exception {
        MockHttpServletRequest request = choose("eform_data:7");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/LinkReq.jsp");

        assertThat(((LinkReqViewModel) request.getAttribute("page")).requisitionGone()).isTrue();
    }

    @Test
    void shouldOfferTheRequisitions_ofTheReport() throws Exception {
        List<Requisition> offered = List.of(new Requisition("eform_data", 7, "FAKE blood tests", "2026-03-04", "FAKE"));
        when(requisitions.findRequisitionsFor("hl7TextMessage", 42, "4410")).thenReturn(offered);
        MockHttpServletRequest request = pages.signedIn("GET", "/lab/ViewLinkReq");
        request.setParameter("table", "hl7TextMessage");
        request.setParameter("rptid", "42");
        request.setParameter("demographicNo", "4410");
        request.setParameter("reqid", "");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/LinkReq.jsp");

        assertThat(((LinkReqViewModel) request.getAttribute("page")).requisitions())
                .containsExactly(new LinkReqViewModel.Option(
                        "eform_data:7", "FAKE blood tests : 2026-03-04 : FAKE", false));
    }

    @Test
    void shouldRefuse_withoutTheNumberOfTheReport() throws Exception {
        MockHttpServletRequest request = choose("eform_data:7");
        request.setParameter("rptid", "FAKE");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(requisitions);
    }
}
