/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.util.Date;

import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link OceanEReferralAttachmentUtil}: removing a document from the pending Ocean
 * eReferral queue is scoped to the consultation's patient (issue #3867).
 *
 * @since 2026-09-24
 */
@DisplayName("OceanEReferralAttachmentUtil")
@Tag("unit")
@Tag("security")
class OceanEReferralAttachmentUtilUnitTest extends CarlosUnitTestBase {

    private EReferAttachmentDataDaoImpl dataDao;
    private EReferAttachmentDao attachmentDao;

    @BeforeEach
    void setUp() {
        dataDao = mock(EReferAttachmentDataDaoImpl.class);
        attachmentDao = mock(EReferAttachmentDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao.class, dataDao);
        registerMock(EReferAttachmentDataDaoImpl.class, dataDao);
        registerMock(EReferAttachmentDao.class, attachmentDao);
    }

    @Test
    @DisplayName("should clear only the consultation patient's Ocean batches and leave another patient's alone")
    void shouldScopeQueueRemovalToPatient_whenDetaching() {
        OceanEReferralAttachmentUtil.detachOceanEReferralConsult("555", 123, "D", dataDao);

        verify(dataDao).removeRecentByDocumentId(eq(555), eq("D"), eq(123), any(Date.class));
        verifyNoMoreInteractions(dataDao, attachmentDao);
    }

    @ParameterizedTest
    @CsvSource({"0, 123", "555, 0", "555,"})
    void shouldLeaveTheQueueAlone_whenTheRecordNeverWaitedForOcean(String docId, Integer demographicNo) {
        OceanEReferralAttachmentUtil.detachOceanEReferralConsult(docId, demographicNo, "D", dataDao);

        verifyNoMoreInteractions(dataDao, attachmentDao);
    }

    @Test
    void shouldAppendUnderTheParentLock_whenQueuingADocument() {
        OceanEReferralAttachmentUtil.attachOceanEReferralConsult("555", 123, "D", attachmentDao);
        org.mockito.Mockito.verify(attachmentDao).appendRecent(org.mockito.ArgumentMatchers.eq(123),
                org.mockito.ArgumentMatchers.any(java.util.Date.class), org.mockito.ArgumentMatchers.eq(555),
                org.mockito.ArgumentMatchers.eq("D"));
    }
}
