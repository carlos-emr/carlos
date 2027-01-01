/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler.Criteria;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link DocumentReportViewModelAssembler} covering DEF-074 (other providers' private
 * documents), DEF-079 (retry form preservation), and DEF-085 (write-gated Add Document panel).
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("documentManager")
@DisplayName("DocumentReportViewModelAssembler")
class DocumentReportViewModelAssemblerUnitTest {

    private static final String SELF = "999998";
    private static final String OTHER = "101";

    private SecurityInfoManager rights;
    private UserPropertyDAO userPropertyDao;
    private CtlDocClassDao docClassDao;
    private LoggedInInfo user;
    private DocumentReportViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        rights = mock(SecurityInfoManager.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        docClassDao = mock(CtlDocClassDao.class);
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(SELF);
        when(docClassDao.findUniqueReportClasses()).thenReturn(List.of("FAKE Report Class"));
        when(docClassDao.findSubClassesByReportClass("FAKE Report Class")).thenReturn(List.of("FAKE SubClass"));
        assembler = new DocumentReportViewModelAssembler(rights, userPropertyDao, docClassDao);
    }

    @Test
    @DisplayName("should omit another provider's private documents when document-management right is absent")
    void shouldOmitOtherProvidersPrivateDocuments_whenNoDocumentManagementRight() {
        try (MockedStatic<EDocUtil> docs = mockStatic(EDocUtil.class)) {
            stubCommonEDocUtil(docs, "provider");
            docs.when(() -> EDocUtil.listDocs(eq(user), eq("provider"), eq(OTHER), eq("all"),
                    eq(EDocUtil.PUBLIC), any(), eq("active"))).thenReturn(new ArrayList<>());

            DocumentReportViewModel model = assembler.assemble(user, Locale.ENGLISH,
                    criteria("provider", OTHER, null, Map.of(), Map.of()));

            assertThat(model.categories())
                    .extracting(DocumentReportViewModel.DocumentCategory::scope)
                    .containsExactly("public");
            docs.verify(() -> EDocUtil.listDocs(eq(user), eq("provider"), eq(OTHER), eq("all"),
                    eq(EDocUtil.PRIVATE), any(), eq("active")), never());
        }
    }

    @Test
    @DisplayName("should include own private documents without document-management right")
    void shouldIncludeOwnPrivateDocuments_whenViewingOwnProvider() {
        try (MockedStatic<EDocUtil> docs = mockStatic(EDocUtil.class)) {
            stubCommonEDocUtil(docs, "provider");
            docs.when(() -> EDocUtil.listDocs(eq(user), eq("provider"), eq(SELF), eq("all"),
                    anyString(), any(), eq("active"))).thenReturn(new ArrayList<>());

            DocumentReportViewModel model = assembler.assemble(user, Locale.ENGLISH,
                    criteria("provider", SELF, null, Map.of(), Map.of()));

            assertThat(model.categories())
                    .extracting(DocumentReportViewModel.DocumentCategory::scope)
                    .containsExactly("private", "public");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.document", "_admin"})
    @DisplayName("should include another provider's private documents when document-management right is granted")
    void shouldIncludeOtherProvidersPrivateDocuments_whenManagementRightGranted(String right) {
        when(rights.hasPrivilege(user, right, SecurityInfoManager.READ, null)).thenReturn(true);
        try (MockedStatic<EDocUtil> docs = mockStatic(EDocUtil.class)) {
            stubCommonEDocUtil(docs, "provider");
            docs.when(() -> EDocUtil.listDocs(eq(user), eq("provider"), eq(OTHER), eq("all"),
                    anyString(), any(), eq("active"))).thenReturn(new ArrayList<>());

            DocumentReportViewModel model = assembler.assemble(user, Locale.ENGLISH,
                    criteria("provider", OTHER, null, Map.of(), Map.of()));

            assertThat(model.categories())
                    .extracting(DocumentReportViewModel.DocumentCategory::scope)
                    .containsExactly("private", "public");
        }
    }

    @Test
    @DisplayName("should omit addDocument panel when user lacks _edoc write privilege")
    void shouldOmitAddDocumentPanel_whenEdocWriteDenied() {
        when(rights.hasPrivilege(user, "_edoc", SecurityInfoManager.WRITE, null)).thenReturn(false);
        try (MockedStatic<EDocUtil> docs = mockStatic(EDocUtil.class)) {
            stubCommonEDocUtil(docs, "provider");
            docs.when(() -> EDocUtil.listDocs(eq(user), eq("provider"), eq(SELF), eq("all"),
                    anyString(), any(), eq("active"))).thenReturn(new ArrayList<>());

            DocumentReportViewModel model = assembler.assemble(user, Locale.ENGLISH,
                    criteria("provider", SELF, null, Map.of(), Map.of()));

            assertThat(model.canWriteEdoc()).isFalse();
            assertThat(model.addDocument()).isNull();
        }
    }

    @Test
    @DisplayName("should preserve custom docType and submitted fields when retrying refused form")
    void shouldPreserveSubmittedFields_whenCompletedFormProvided() {
        when(rights.hasPrivilege(user, "_edoc", SecurityInfoManager.WRITE, null)).thenReturn(true);
        AddEditDocument2Form completed = new AddEditDocument2Form();
        completed.setFunction("provider");
        completed.setFunctionId(SELF);
        completed.setDocType("FAKE Custom Type");
        completed.setDocDesc("FAKE Preserved Description");
        completed.setDocClass("FAKE Report Class");
        completed.setDocSubClass("FAKE SubClass");
        completed.setObservationDate("2026-05-01");
        completed.setRestrictToProgram(true);
        try (MockedStatic<EDocUtil> docs = mockStatic(EDocUtil.class)) {
            stubCommonEDocUtil(docs, "provider");
            docs.when(() -> EDocUtil.listDocs(eq(user), eq("provider"), eq(SELF), eq("all"),
                    anyString(), any(), eq("active"))).thenReturn(new ArrayList<>());

            DocumentReportViewModel model = assembler.assemble(user, Locale.ENGLISH,
                    criteria("provider", SELF, completed,
                            Map.of("desctoolong", "dms.error.descriptionTooLong"), Map.of()));

            assertThat(model.addDocument()).isNotNull();
            assertThat(model.addDocument().docTypes()).startsWith("FAKE Custom Type");
            assertThat(model.addDocument().docDesc()).isEqualTo("FAKE Preserved Description");
            assertThat(model.addDocument().restrictToProgram()).isTrue();
            assertThat(model.addDocument().settings().openDocPanel()).isTrue();
        }
    }

    private static void stubCommonEDocUtil(MockedStatic<EDocUtil> docs, String module) {
        docs.when(() -> EDocUtil.isProviderModule(module)).thenReturn(true);
        docs.when(() -> EDocUtil.getProviderName(anyString())).thenReturn("FAKE Provider");
        docs.when(() -> EDocUtil.getActiveDocTypes(anyString())).thenReturn(new ArrayList<>(List.of("consult")));
        docs.when(() -> EDocUtil.getDocumentProviderNames(any())).thenReturn(Map.of());
    }

    private static Criteria criteria(String module, String moduleId, AddEditDocument2Form completedForm,
            Map<String, String> docErrors, Map<String, String> linkErrors) {
        return new Criteria("/carlos", module, moduleId, "all", "active", "0", null, null,
                "", "false", false, completedForm, docErrors, linkErrors);
    }
}
