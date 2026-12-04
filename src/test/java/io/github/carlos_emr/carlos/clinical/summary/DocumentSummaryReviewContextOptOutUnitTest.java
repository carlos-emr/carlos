/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The reviewed summary route refuses an opted-out patient before it reads the patient record, the document or its
 * file (review of #6504, M1: the opt-out covers every summary, whatever {@code clinical_summary.saved.enabled} says).
 *
 * @since 2026-12-03
 */
@Tag("unit")
class DocumentSummaryReviewContextOptOutUnitTest {
    private static final int DOCUMENT = 42;
    private static final int PATIENT = 3001;
    private final DocumentManager documents = mock(DocumentManager.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicManager demographics = mock(DemographicManager.class);
    private final SavedDocumentSummaryService optOut = mock(SavedDocumentSummaryService.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private DocumentSummaryReviewContext context;

    @BeforeEach
    void setUp() throws Exception {
        context = new DocumentSummaryReviewContext(documents, security, demographics, optOut);
        Field manager = DocumentSummaryReviewContext.class.getDeclaredField("entityManager");
        manager.setAccessible(true);
        manager.set(context, mock(EntityManager.class));
        Provider doctor = new Provider();
        doctor.setProviderType("doctor");
        when(actor.getLoggedInProvider()).thenReturn(doctor);
        when(security.hasPrivilege(actor, "_edoc", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_edoc", "r", PATIENT)).thenReturn(true);
        when(security.hasPrivilege(actor, "_eChart", "w", PATIENT)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, PATIENT)).thenReturn(true);
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", PATIENT, DOCUMENT));
        when(documents.getCtlDocumentByDocumentId(actor, DOCUMENT)).thenReturn(link);
    }

    @Test
    void shouldRefuseEveryOperation_beforeReadingThePatientOrDocument_whenThePatientOptedOut() {
        when(optOut.summariesRefused(PATIENT)).thenReturn(true);
        assertThatThrownBy(() -> context.load(actor, DOCUMENT))
                .isInstanceOf(SavedDocumentSummaryService.SummariesRefusedException.class)
                .hasMessage(SavedDocumentSummaryService.OPTED_OUT_MESSAGE);
        verifyNoInteractions(demographics);
        verify(documents, never()).getDocument(any(), anyInt());
    }

    @Test
    void shouldGoOnToThePatientRecord_whenThePatientHasNotOptedOut() {
        // Not opted out: the next check (the synthetic-fixture gate) is reached and refuses this FAKE non-fixture.
        assertThatThrownBy(() -> context.load(actor, DOCUMENT)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("synthetic");
        verify(optOut).summariesRefused(PATIENT);
        verify(demographics).getDemographic(actor, Integer.valueOf(PATIENT));
    }
}
