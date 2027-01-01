/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.fax.action;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FaxSourceService#requireSendable(LoggedInInfo, FaxPreviewClaim)}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("fax")
class FaxSourceServiceUnitTest {

    private static final int EFORM_ID = 77;
    private static final int PATIENT_ID = 10;

    private SecurityInfoManager rights;
    private EFormDataDao eforms;
    private LoggedInInfo user;
    private FaxPreviewClaim claim;
    private FaxSourceService service;

    @BeforeEach
    void setUp() {
        rights = mock(SecurityInfoManager.class);
        eforms = mock(EFormDataDao.class);
        user = mock(LoggedInInfo.class);
        claim = new FaxPreviewClaim(TransactionType.EFORM, EFORM_ID, PATIENT_ID, "999998", false);
        service = new FaxSourceService(rights, eforms, mock(CtlDocumentDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class),
                mock(io.github.carlos_emr.carlos.managers.ProgramManager2.class),
                mock(NioFileManager.class));

        EFormData eform = new EFormData();
        eform.setDemographicId(PATIENT_ID);
        when(eforms.find(EFORM_ID)).thenReturn(eform);
        when(rights.hasPrivilege(user, "_eform", SecurityInfoManager.READ, String.valueOf(PATIENT_ID)))
                .thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(user, PATIENT_ID)).thenReturn(true);
    }

    @Test
    void shouldAllowSend_whenEFormBelongsToPatientAndRightsAreHeld() {
        assertThatCode(() -> service.requireSendable(user, claim)).doesNotThrowAnyException();
    }

    @Test
    void shouldRefuseSend_whenEFormMovedToAnotherPatient() {
        EFormData moved = new EFormData();
        moved.setDemographicId(PATIENT_ID + 1);
        when(eforms.find(EFORM_ID)).thenReturn(moved);

        assertThatThrownBy(() -> service.requireSendable(user, claim))
                .isInstanceOf(FaxRefusedException.class)
                .hasMessage("The eForm no longer belongs to this patient");
    }

    @Test
    void shouldRefuseSend_whenEFormReadPrivilegeIsRevoked() {
        when(rights.hasPrivilege(user, "_eform", SecurityInfoManager.READ, String.valueOf(PATIENT_ID)))
                .thenReturn(false);

        assertThatThrownBy(() -> service.requireSendable(user, claim))
                .isInstanceOf(FaxRefusedException.class)
                .hasMessage("You are not permitted to send this document.");
    }

    @Test
    void shouldRefuseSend_whenPatientRecordAccessIsRevoked() {
        when(rights.isAllowedAccessToPatientRecord(user, PATIENT_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.requireSendable(user, claim))
                .isInstanceOf(FaxRefusedException.class)
                .hasMessage("You are not permitted to send this document.");
    }
}
