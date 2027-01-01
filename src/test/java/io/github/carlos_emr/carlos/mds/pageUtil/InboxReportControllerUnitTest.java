/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3
 * or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.lab.service.MrpDeliveryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.web.LabSearchViewModel;
import io.github.carlos_emr.carlos.mds.web.SelectProviderAltViewModel;
import io.github.carlos_emr.carlos.mds.web.SelectProviderAltViewModelAssembler;
import io.github.carlos_emr.carlos.mds.web.SplitViewerViewModelAssembler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The windows beside the Inbox: their rights, and which documents the one for splitting opens. "Send to MRP" is in
 * {@code MrpDeliveryServiceUnitTest}.
 */
@Tag("unit")
class InboxReportControllerUnitTest extends CarlosUnitTestBase {
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final CtlDocumentDao links = mock(CtlDocumentDao.class);
    private final MrpDeliveryService delivery = mock(MrpDeliveryService.class);
    private final SelectProviderAltViewModelAssembler providerPicker = mock(SelectProviderAltViewModelAssembler.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private InboxReportController action;

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, security);
        var documents = mock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class, documents);
        when(documents.find(42)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document());
        registerMock(CtlDocumentDao.class, links);
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        request.setParameter("document", "42");
        when(security.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_edoc"), eq("r"), org.mockito.ArgumentMatchers.nullable(String.class))).thenReturn(true);
        action = new InboxReportController(security, new SplitViewerViewModelAssembler(documents), delivery,
                providerPicker);
    }

    private String split() throws Exception {
        return PageRequests.answer(action, "showSplit", security, request, response);
    }

    @ParameterizedTest
    @CsvSource({"showSearch, r", "chooseProviderInReport, r", "showSplit, r", "sendToMostResponsibleProvider, w"})
    void shouldNeedTheRightForLabs_forEachOperation(String handler, String level) {
        DeclaredRights.assertNeeds(action, handler, level, "_lab");
    }

    @Test
    void shouldOpenTheSearchAndTheChoiceOfAProvider_forAReaderOfLabs() {
        ExtendedModelMap searchModel = new ExtendedModelMap();
        assertThat(action.showSearch("999998", searchModel)).isEqualTo("oscarMDS/Search");
        assertThat(searchModel.getAttribute("page")).isEqualTo(new LabSearchViewModel("999998"));

        SelectProviderAltViewModel pickerModelData = new SelectProviderAltViewModel("42", "101", List.of());
        when(providerPicker.assemble("42", "101")).thenReturn(pickerModelData);
        ExtendedModelMap pickerModel = new ExtendedModelMap();
        assertThat(action.chooseProviderInReport("42", "101", pickerModel)).isEqualTo("oscarMDS/SelectProviderAltView");
        assertThat(pickerModel.getAttribute("page")).isSameAs(pickerModelData);
    }

    @Test
    void shouldRefuseSplitViewBeforeJspMetadata_whenSecondaryPatientLinkIsRestricted() throws Exception {
        when(links.findByDocumentNoAndModule(42, "demographic"))
                .thenReturn(List.of(link(10), link(20)));
        when(security.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);

        IntegrationPages pages = IntegrationPages.around(action, security);
        MockHttpServletResponse refusal = pages.get("/oscarMDS/ViewSplit", "document", "42", "demoNo", "10");

        assertThat(refusal.getStatus()).isEqualTo(403);
        assertThat(refusal.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(pages.page()).isEqualTo("error/securityError");
        assertThat(pages.attribute("splitViewModel")).isNull();
        verify(security).isAllowedAccessToPatientRecord(any(), eq(20));
    }

    @Test
    void shouldOpenSplitView_whenEveryLinkedPatientIsAllowed() throws Exception {
        when(links.findByDocumentNoAndModule(42, "demographic"))
                .thenReturn(List.of(link(10), link(20)));
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);

        assertThat(split()).isEqualTo("oscarMDS/Split");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(security).isAllowedAccessToPatientRecord(any(), eq(10));
        verify(security).isAllowedAccessToPatientRecord(any(), eq(20));
    }

    @Test
    void shouldPreserveUnfiledProviderAccess_whenNoPatientIsLinked() throws Exception {
        when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(link(-1), link(0)));
        assertThat(split()).isEqualTo("oscarMDS/Split");
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @Test
    void shouldRetainLabPrivilegeGate_beforeLookingUpPatientLinks() {
        when(security.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(false);
        assertThatThrownBy(this::split).isInstanceOf(SecurityException.class);
        verifyNoInteractions(links);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "0", "-1", "42\r\n", "abc", "2147483648" })
    void shouldRejectMalformedDocumentBeforeJspDispatch(String id) {
        if (id == null) request.removeParameter("document");
        else request.setParameter("document", id);
        assertThatThrownBy(this::split).isInstanceOfSatisfying(ResponseStatusException.class,
                refusal -> assertThat(refusal.getStatusCode().value()).isEqualTo(400));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verifyNoInteractions(links);
    }

    private CtlDocument link(int patient) {
        CtlDocument row = new CtlDocument();
        row.setId(new CtlDocumentPK("demographic", patient, 42));
        return row;
    }
}
