/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.TicklerLinkDao;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Regression coverage for rejected tickler saves and validation before entity mutation. */
@Tag("integration")
@Tag("tickler")
class TicklerFormSaveIntegrationTest extends CarlosWebTestBase {
    @Mock
    private TicklerManager manager;
    @Mock
    private TicklerLinkDao linkDao;

    @BeforeEach
    void setUpForm() {
        replaceSpringUtilsBean(TicklerManager.class, manager);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService.class,
                mock(io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService.class));
        replaceSpringUtilsBean(TicklerLinkDao.class, linkDao);
        var providers = mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
        var recipient = new io.github.carlos_emr.carlos.commn.model.Provider();
        recipient.setProviderNo("999998");
        recipient.setStatus("1");
        when(providers.getProvider("999998")).thenReturn(recipient);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class, providers);
        mockRequest.setMethod("POST");
        mockRequest.setParameter("demographic_no", "123");
        mockRequest.setParameter("user_no", "999998");
        mockRequest.setParameter("task_assigned_to", "999998");
        mockRequest.setParameter("xml_appointment_date", "2026-03-04");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(true);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "2026-02-29", "2026-13-01", "2026-03-04junk", "2026-3-4", "0000-01-01"})
    void shouldRejectInvalidDate_withoutAddingTickler(String date) throws Exception {
        setDate(date);
        assertThat(newController(DbTicklerAddController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(manager, never()).addTickler(any(), any());
        verifyNoInteractions(linkDao);
        assertThat(mockRequest.getAttribute("rowsAffected")).isNull();
    }

    @ParameterizedTest
    @CsvSource(value = {"demographic_no|0", "demographic_no|-1", "task_assigned_to|"}, delimiter = '|')
    void shouldRejectInvalidAddFields_withoutCallingManager(String field, String value) throws Exception {
        mockRequest.setParameter(field, value == null ? "" : value);
        assertThat(newController(DbTicklerAddController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(manager, never()).addTickler(any(), any());
    }

    @Test
    void shouldReportRejectedAdd_withoutUnboxingMissingIdOrLinking() throws Exception {
        mockRequest.setParameter("docType", "document");
        mockRequest.setParameter("docId", "12");
        when(manager.addTickler(any(), any())).thenReturn(false);
        assertThat(newController(DbTicklerAddController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(linkDao);
        assertThat(mockRequest.getAttribute("rowsAffected")).isNull();
    }

    @Test
    void shouldReportMissingSavedId_asServerFailure() throws Exception {
        when(manager.addTickler(any(), any())).thenReturn(true);
        assertThat(newController(DbTicklerAddController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(500);
        assertThat(mockRequest.getAttribute("rowsAffected")).isNull();
    }

    @Test
    void shouldSaveLeapDay_andReturnSuccessSentinel() throws Exception {
        mockRequest.setParameter("xml_appointment_date", "2028-02-29");
        when(manager.addTickler(any(), any())).thenAnswer(call -> {
            Tickler saved = call.getArgument(1);
            assertThat(saved.getServiceDate()).isEqualTo(TicklerFormDate.parse("2028-02-29"));
            saved.setId(789);
            return true;
        });
        assertThat(newController(DbTicklerAddController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("rowsAffected")).isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "post", "Post", "PO\u017fT"})
    void shouldRejectNonPostAdd_withoutChangingTicklers(String method) throws Exception {
        mockRequest.setMethod(method);
        DeclaredMethods.refuse(newController(DbTicklerAddController.class), "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(manager, linkDao);
    }

    private void setDate(String date) {
        if (date == null) {
            mockRequest.removeParameter("xml_appointment_date");
        } else {
            mockRequest.setParameter("xml_appointment_date", date);
        }
    }
}
