/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.invocation.Invocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

/**
 * The audit rows of {@link DocumentManagerImpl} name the patient whose documents were read or filed.
 * A question such as "who opened this patient's chart" is answered from the patient column of the
 * audit log, so a patient named only in a row's free text is not found.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("manager")
@Tag("document")
@Tag("security")
class DocumentManagerImplAuditPatientUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 4711;
    private static final int DOCUMENT = 321;

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DocumentDao documentDao = mock(DocumentDao.class);
    private final CtlDocumentDao ctlDocumentDao = mock(CtlDocumentDao.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final DocumentManagerImpl manager = new DocumentManagerImpl();

    @TempDir
    Path documentDirectory;

    @BeforeEach
    void setUp() {
        injectDependency(manager, "securityInfoManager", security);
        injectDependency(manager, "documentDao", documentDao);
        injectDependency(manager, "ctlDocumentDao", ctlDocumentDao);
        injectDependency(manager, "patientLabRoutingDao", mock(PatientLabRoutingDao.class));
        injectDependency(manager, "providerLabRoutingDao", mock(ProviderLabRoutingDao.class));
        when(actor.getLoggedInProviderNo()).thenReturn("101");
        when(security.hasPrivilege(eq(actor), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, PATIENT)).thenReturn(true);
        doAnswer(invocation -> {
            invocation.<Document>getArgument(0).setDocumentNo(DOCUMENT);
            return null;
        }).when(documentDao).persist(any(Document.class));
    }

    /** Every path that is told, or finds, whose documents it handles. */
    enum PatientAccess {
        LIST(manager -> manager.manager.getDocumentsByDemographicNo(manager.actor, PATIENT)),
        LIST_ITEMS(manager -> manager.manager.getDocumentDTOs(manager.actor, PATIENT)),
        CHANGED_SINCE(manager -> manager.manager.getDocumentsByDemographicIdUpdateAfterDate(
                manager.actor, PATIENT, new Date(1_000))),
        BY_TYPE(manager -> manager.manager.getDemographicDocumentsByDocumentType(
                manager.actor, PATIENT, DocumentDao.DocumentType.ECONSULT)),
        BY_FILE_NAME(manager -> manager.manager.getDocumentByDemographicAndFilename(
                manager.actor, PATIENT, "FAKE-scan.pdf")),
        LINK(manager -> {
            when(manager.ctlDocumentDao.getCtrlDocument(DOCUMENT)).thenReturn(link("demographic"));
            manager.manager.getCtlDocumentByDocumentId(manager.actor, DOCUMENT);
        }),
        SAVE_NEW(manager -> manager.manager.saveDocument(manager.actor, new Document(), link("demographic"))),
        SAVE_CHANGED(manager -> {
            when(manager.documentDao.find((Object) DOCUMENT)).thenReturn(new Document(DOCUMENT));
            manager.manager.saveDocument(manager.actor, new Document(DOCUMENT), link("demographic"));
        }),
        IMPORT(manager -> manager.manager.addDocument(manager.actor, newFile(), link("demographic"))),
        CREATE(manager -> manager.manager.createDocument(manager.actor, newFile(), PATIENT, null,
                "FAKE".getBytes(StandardCharsets.UTF_8)));

        private final Access access;

        PatientAccess(Access access) {
            this.access = access;
        }
    }

    @FunctionalInterface
    private interface Access {
        void run(DocumentManagerImplAuditPatientUnitTest test) throws Exception;
    }

    @ParameterizedTest
    @EnumSource(PatientAccess.class)
    void shouldNameThePatientInEveryAuditRow_whenAPatientsDocumentsAreHandled(PatientAccess path) throws Exception {
        assertThat(patientsOfAuditRows(path.access)).isNotEmpty().containsOnly(Integer.toString(PATIENT));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {-1, 0})
    void shouldNameNoPatient_whenADocumentIsFiledUnattached(Integer unattached) throws Exception {
        assertThat(patientsOfAuditRows(test -> test.manager.createDocument(test.actor, newFile(), unattached, null,
                "FAKE".getBytes(StandardCharsets.UTF_8)))).isNotEmpty().containsOnly("");
    }

    /** The number beside a provider's document is the provider's, not a patient's. */
    @Test
    void shouldNameNoPatient_whenTheDocumentBelongsToAProvider() throws Exception {
        assertThat(patientsOfAuditRows(test -> test.manager.saveDocument(test.actor, new Document(), link("provider"))))
                .isNotEmpty().containsOnly("");
    }

    /**
     * The patient column of every audit row the access writes. The three-argument audit call has no
     * patient column at all.
     */
    private List<String> patientsOfAuditRows(Access access) throws Exception {
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDirectory.toString());

            access.run(this);

            return mockingDetails(LogAction.class).getInvocations().stream()
                    .filter(call -> call.getMethod().getName().startsWith("addLog"))
                    .map(DocumentManagerImplAuditPatientUnitTest::patientColumn).toList();
        }
    }

    private static String patientColumn(Invocation call) {
        Object[] arguments = call.getArguments();
        assertThat(Arrays.asList(arguments)).as("the audited user").first().isInstanceOf(LoggedInInfo.class);
        return arguments.length == 6 && arguments[4] != null ? arguments[4].toString() : "";
    }

    private static Document newFile() {
        Document document = new Document();
        document.setDocfilename("FAKE-scan.txt");
        document.setBase64Binary("FAKE".getBytes(StandardCharsets.UTF_8));
        return document;
    }

    private static CtlDocument link(String module) {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK(module, PATIENT, null));
        return link;
    }
}
