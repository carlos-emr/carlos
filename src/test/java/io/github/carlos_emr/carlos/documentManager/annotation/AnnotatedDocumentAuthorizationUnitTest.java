// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.documentManager.annotation;

import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("document")
class AnnotatedDocumentAuthorizationUnitTest {
    @Test
    void shouldDenyBeforeCompositionOrFiling_whenASecondLinkedPatientIsRestricted() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        AnnotatedDocumentComposer composer = mock(AnnotatedDocumentComposer.class);
        CtlDocumentDao links = mock(CtlDocumentDao.class);
        CtlDocument first = new CtlDocument();
        first.setId(new CtlDocumentPK("demographic", 10, 42));
        CtlDocument second = new CtlDocument();
        second.setId(new CtlDocumentPK("demographic", 20, 42));
        when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of(first, second));
        when(security.hasPrivilege(eq(info), eq("_edoc"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(info, 10)).thenReturn(true);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            AnnotatedDocumentPersister persister = mock(AnnotatedDocumentPersister.class);
            AnnotatedDocumentService service = new AnnotatedDocumentService(
                    security, composer, persister, links,
                    mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class),
                    mock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class),
                    mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class),
                    mock(io.github.carlos_emr.carlos.managers.ProgramManager2.class),
                    mock(NioFileManager.class), "/unused");
            assertThatThrownBy(() -> service.save(info, 42, List.of(), "unused"))
                    .isInstanceOf(SecurityException.class);
            documents.verifyNoInteractions();
            verifyNoInteractions(composer);
            verifyNoInteractions(persister);
        }
    }
}
