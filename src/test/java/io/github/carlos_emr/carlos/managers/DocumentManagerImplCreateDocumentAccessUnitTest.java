/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifies patient document authorization before the first persistent side effect.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("manager")
@Tag("security")
class DocumentManagerImplCreateDocumentAccessUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 123;
    private static final byte[] CONTENT = "FAKE-document".getBytes(StandardCharsets.UTF_8);

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DocumentDao documentDao = mock(DocumentDao.class);
    private final CtlDocumentDao ctlDocumentDao = mock(CtlDocumentDao.class);
    private final PatientLabRoutingDao patientLabRoutingDao = mock(PatientLabRoutingDao.class);
    private final ProviderLabRoutingDao providerLabRoutingDao = mock(ProviderLabRoutingDao.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);

    @TempDir
    Path documentDirectory;

    private DocumentManagerImpl manager;

    @BeforeEach
    void setUp() {
        manager = new DocumentManagerImpl();
        injectDependency(manager, "securityInfoManager", security);
        injectDependency(manager, "documentDao", documentDao);
        injectDependency(manager, "outboundEmailArchiveDao",
                mock(io.github.carlos_emr.carlos.commn.dao.OutboundEmailArchiveDao.class));
        injectDependency(manager, "ctlDocumentDao", ctlDocumentDao);
        injectDependency(manager, "patientLabRoutingDao", patientLabRoutingDao);
        injectDependency(manager, "providerLabRoutingDao", providerLabRoutingDao);
        when(actor.getLoggedInProviderNo()).thenReturn("101");
        when(security.hasPrivilege(actor, "_edoc", "w", "")).thenReturn(true);
        doAnswer(invocation -> {
            Document document = invocation.getArgument(0);
            document.setDocumentNo(321);
            return null;
        }).when(documentDao).persist(any(Document.class));
    }

    @Test
    void shouldRefuseBeforeWriting_whenChartAccessIsDenied() {
        when(security.hasPrivilege(actor, "_edoc", "w", Integer.toString(PATIENT))).thenReturn(true);

        assertDeniedWithoutWrites();
    }

    @Test
    void shouldRefuseBeforeWriting_whenPatientDocumentWriteIsDenied() {
        when(security.isAllowedAccessToPatientRecord(actor, PATIENT)).thenReturn(true);

        assertDeniedWithoutWrites();
    }

    @Test
    void shouldFileDocument_whenChartAndDocumentWriteAreGranted() throws Exception {
        when(security.isAllowedAccessToPatientRecord(actor, PATIENT)).thenReturn(true);
        when(security.hasPrivilege(actor, "_edoc", "w", Integer.toString(PATIENT))).thenReturn(true);

        Document saved = createDocument(PATIENT);

        assertThat(documentDirectory.resolve(saved.getDocfilename())).hasBinaryContent(CONTENT);
        verify(documentDao).persist(saved);
        verify(ctlDocumentDao).persist(any());
        verify(patientLabRoutingDao).persist(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void shouldKeepUnassignedUpload_whenNoPatientIsNamed(Integer demographicNo) throws Exception {
        Document saved = createDocument(demographicNo);

        assertThat(documentDirectory.resolve(saved.getDocfilename())).hasBinaryContent(CONTENT);
        verify(security).hasPrivilege(actor, "_edoc", "w", "");
        verifyNoMoreInteractions(security);
        verify(ctlDocumentDao).persist(any());
        verifyNoInteractions(patientLabRoutingDao);
    }

    private void assertDeniedWithoutWrites() {
        assertThatThrownBy(() -> createDocument(PATIENT))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient document write access denied");
        assertThat(documentDirectory).isEmptyDirectory();
        verifyNoInteractions(documentDao, ctlDocumentDao, patientLabRoutingDao, providerLabRoutingDao);
    }

    private Document createDocument(Integer demographicNo) throws Exception {
        try (var propertiesMock = mockStatic(CarlosProperties.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDirectory.toString());
            Document document = new Document();
            document.setDocfilename("FAKE-scan.txt");
            return manager.createDocument(actor, document, demographicNo, null, CONTENT);
        }
    }
}
