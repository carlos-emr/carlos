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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.util.Set;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.data.EForm;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormDataUriCarrier;
import io.github.carlos_emr.carlos.eform.EFormProseCarrier;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The eForm save puts carried signature data URIs back into their fields before anything is stored
 * (#3552).
 *
 * <p>The page moves a signature pad's data URI out of its author-named field into
 * {@link EFormDataUriCarrier#PARAMETER} and leaves {@code carlos-data-uri:<nonce>:<n>} in the field, so the
 * WAF can exclude one known argument. The stored eForm values and the template's chart writes must
 * see the signature itself, never the reference, and never the carrier argument as a field. A
 * carried value that is not an image refuses the save before storage starts with a plain-text 400,
 * which keeps the submission token retryable.</p>
 *
 * <p>Each test ends on the save-as-eDoc path with a refused render ({@code missingContent}): it
 * returns right after storage and the template write, without the patient-matching step that needs
 * real program data.</p>
 *
 * @since 2026-10-22
 */
@DisplayName("AddEFormController carried signature data URIs")
@Tag("unit")
@Tag("eform")
@Tag("security")
class AddEFormControllerDataUriCarrierUnitTest extends CarlosUnitTestBase {

    private static final String PNG = "data:image/png;base64,"
            + "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl5n2QAAAAASUVORK5CYII=";
    private static final String JSIGNATURE = "data:image/jsignature;base30,3E13Z5Y5_1O24Z66";
    private static final String NONCE = "00112233445566778899aabbccddeeff";

    private static String ref(int index) {
        return EFormDataUriCarrier.REFERENCE_PREFIX + NONCE + ":" + index;
    }

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<EFormUtil> eFormUtilMock;
    private MockedStatic<EFormLoader> eFormLoaderMock;
    private MockedStatic<WebApplicationContextUtils> webApplicationContextUtilsMock;
    private AutoCloseable mockitoMocks;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private EformDataManager mockEformDataManager;
    @Mock private DocumentAttachmentManager mockDocumentAttachmentManager;
    @Mock private EmailManager mockEmailManager;    @Mock private EFormRenderApprovalService mockRenderApprovalService;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() throws Exception {
        mockitoMocks = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(EformDataManager.class, mockEformDataManager);
        registerMock(org.springframework.transaction.PlatformTransactionManager.class,
                spy(new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager()));
        registerMock(DocumentAttachmentManager.class, mockDocumentAttachmentManager);
        registerMock(EmailManager.class, mockEmailManager);        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(EFormRenderApprovalService.class, mockRenderApprovalService);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("doc1");

        eFormUtilMock = mockStatic(EFormUtil.class);
        HashMap<String, Object> eformData = new HashMap<>();
        eformData.put("formName", "TestForm");
        eformData.put("formHtml", "");
        eformData.put("formSubject", "");
        eformData.put("formDate", "");
        eformData.put("formFileName", "test.html");
        eformData.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(eformData);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
                .then(invocation -> null);

        eFormLoaderMock = mockStatic(EFormLoader.class);
        EFormLoader loader = mock(EFormLoader.class);
        eFormLoaderMock.when(EFormLoader::getInstance).thenReturn(loader);
        eFormLoaderMock.when(EFormLoader::getOpener).thenReturn("oscarOPEN=");

        // EctProgram resolves its manager from the servlet context, not SpringUtils.
        EctProgramManager programManager = mock(EctProgramManager.class);
        when(programManager.getProgramBeans(anyString(), isNull())).thenReturn(List.of());
        WebApplicationContext applicationContext = mock(WebApplicationContext.class);
        when(applicationContext.getBean("ectProgramManager")).thenReturn(programManager);
        webApplicationContextUtilsMock = mockStatic(WebApplicationContextUtils.class);
        webApplicationContextUtilsMock
                .when(() -> WebApplicationContextUtils.getWebApplicationContext(any()))
                .thenReturn(applicationContext);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockEformDataManager.saveEformData(any(LoggedInInfo.class), any())).thenReturn(42);
        Demographic client = new Demographic();
        client.setDemographicNo(123);
        when(mockDemographicManager.getDemographic(any(LoggedInInfo.class), anyString())).thenReturn(client);
        // End on the refused eDoc render, right after storage and the template write.
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new EformContentUnavailableException("incomplete", 42,
                new EFormRenderCompletenessReport(1, 0, 0, 0, false, false, false, false, false)))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());

        mockRequest.setParameter("efmfid", "1");
        mockRequest.setParameter("efmdemographic_no", "123");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(Integer.valueOf("123")))).thenReturn(true);
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER,
                EFormSubmissionGuard.issue(mockRequest.getSession(), "1", "123"));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (webApplicationContextUtilsMock != null) webApplicationContextUtilsMock.close();
        if (eFormLoaderMock != null) eFormLoaderMock.close();
        if (eFormUtilMock != null) eFormUtilMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoMocks != null) mockitoMocks.close();
    }

    private static final String REFUSAL = "The eForm was not saved because a signature or drawing on it could not be"
            + " read. Go back, sign it again and save.";

    @SuppressWarnings("unchecked")
    private List<List<String>> storedFields() {
        ArgumentCaptor<ArrayList<String>> names = ArgumentCaptor.forClass(ArrayList.class);
        ArgumentCaptor<ArrayList<String>> values = ArgumentCaptor.forClass(ArrayList.class);
        eFormUtilMock.verify(() -> EFormUtil.addEFormValues(names.capture(), values.capture(), eq(42), eq(1), eq(123)));
        return List.of(names.getValue(), values.getValue());
    }

    private String storedValue(String field) {
        List<List<String>> stored = storedFields();
        int index = stored.get(0).indexOf(field);
        assertThat(index).as("field %s is stored", field).isGreaterThanOrEqualTo(0);
        return stored.get(1).get(index);
    }

    @Test
    void shouldRefuseForeignPadUrl_beforeSavingAnyFields() {
        mockRequest.setParameter("signatureValue", "https://example.invalid/imageRenderingServlet?digitalSignatureId=7");
        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockEformDataManager, never()).saveEformData(any(), any());
    }

    @Test
    void shouldKeepLocalPadUrl_whenSavingSignedForm() {
        String url = "/imageRenderingServlet?source=signature_stored&digitalSignatureId=7";
        mockRequest.setParameter("signatureValue", url);
        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());
        assertThat(storedValue("signatureValue")).isEqualTo(url);
    }

    @Test
    void shouldKeepImportedPadUrl_whenSignedUnderAnotherContextPath() {
        String url = "/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=7";
        mockRequest.setParameter("signatureValue", url);
        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());
        assertThat(mockResponse.getStatus()).isNotEqualTo(400);
        assertThat(storedValue("signatureValue")).isEqualTo(url);
    }

    /** A browser that pastes a picture of the letter writes its address in full, with the server. */
    private void postFrom(String scheme, String host, int port) {
        mockRequest.setScheme(scheme);
        mockRequest.setServerName(host);
        mockRequest.setServerPort(port);
        mockRequest.setContextPath("/carlos");
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.CsvSource({
            "https, clinic.example, 443, https://clinic.example",
            "https, clinic.example, 443, https://CLINIC.example:443",
            "http, localhost, 8080, http://localhost:8080",
            "https, '[fd00::1]', 8443, https://[fd00::1]:8443"})
    void shouldStoreRelativeAddress_forPicturesPastedInTheLetter(String scheme, String host, int port, String origin) {
        postFrom(scheme, host, port);
        mockRequest.setParameter("Letter", "&lt;p&gt;Dear &amp;quot;FAKE&amp;quot; colleague&lt;/p&gt;"
                + "&lt;img src=&quot;" + origin
                + "/carlos/imageRenderingServlet?source=signature_stored&amp;amp;digitalSignatureId=7&quot;&gt;"
                + "&lt;img width=&quot;90&quot; src=&#39;" + origin + "/carlos/eform/displayImage?imagefile=stamp.png&#39;&gt;"
                + "&lt;img src=&quot;" + origin + "/carlos/eform/displayImage.do?imagefile=logo.png&quot;&gt;");

        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());

        assertThat(storedValue("Letter")).isEqualTo("&lt;p&gt;Dear &amp;quot;FAKE&amp;quot; colleague&lt;/p&gt;"
                + "&lt;img src=&quot;/carlos/imageRenderingServlet?source=signature_stored&amp;amp;digitalSignatureId=7&quot;&gt;"
                + "&lt;img width=&quot;90&quot; src=&#39;/carlos/eform/displayImage?imagefile=stamp.png&#39;&gt;"
                + "&lt;img src=&quot;/carlos/eform/displayImage.do?imagefile=logo.png&quot;&gt;");
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "&lt;img src=&quot;https://other.example/carlos/imageRenderingServlet?digitalSignatureId=7&quot;&gt;",
            "&lt;img src=&quot;https://clinic.example:8443/carlos/imageRenderingServlet?digitalSignatureId=7&quot;&gt;",
            "&lt;img src=&quot;https://clinic.example/training/imageRenderingServlet?digitalSignatureId=7&quot;&gt;",
            "&lt;img src=&quot;https://clinicXexample/carlos/imageRenderingServlet?digitalSignatureId=7&quot;&gt;",
            "&lt;img src=&quot;https://clinic.example/carlos/images/logo.png&quot;&gt;",
            "&lt;p&gt;See https://clinic.example/carlos/eform/displayImage?imagefile=stamp.png&lt;/p&gt;"})
    void shouldStoreLetterAsWritten_whenAddressIsNotAnOwnPicture(String letter) {
        postFrom("https", "clinic.example", 443);
        mockRequest.setParameter("Letter", letter);

        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());

        assertThat(storedValue("Letter")).isEqualTo(letter);
    }

    @Test
    void shouldLeaveOtherFieldsAlone_whenTheyHoldAPictureAddress() {
        postFrom("https", "clinic.example", 443);
        String text = "src=\"https://clinic.example/carlos/eform/displayImage?imagefile=stamp.png\"";
        mockRequest.setParameter("clinicalNote", text);

        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());

        assertThat(storedValue("clinicalNote")).isEqualTo(text);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=7&r=1",
            "/imageRenderingServlet?digitalSignatureId=7",
            "/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=12",
            " /oscar_19/imageRenderingServlet?digitalSignatureId=12 "})
    void shouldAcceptLocalPadReference_forThisOrAnotherContextPath(String value) {
        assertThat(AddEFormController.isLocalSignatureReference(value, "/carlos")).isTrue();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "https://example.invalid/oscar/imageRenderingServlet?digitalSignatureId=7",
            "//example.invalid/imageRenderingServlet?digitalSignatureId=7",
            "/a/b/imageRenderingServlet?digitalSignatureId=7",
            "/oscar/imageRenderingServlet?digitalSignatureId=seven",
            "/oscar/imageRenderingServlet?digitalSignatureId=7#top",
            "/oscar/imageRenderingServlet?digitalSignatureId=7\"onerror=\"x",
            "/oscar/otherServlet?digitalSignatureId=7",
            "data:image/png;base64,iVBORw0KGgo="})
    void shouldRefuseSignatureValue_whenNotALocalPadReference(String value) {
        assertThat(AddEFormController.isLocalSignatureReference(value, "/carlos")).isFalse();
    }

    @Test
    void shouldStoreSignatureItself_whenFieldCarriesReference() {
        mockRequest.setParameter("SignatureBox", ref(0));
        mockRequest.setParameter("StoreSignature1", ref(1));
        mockRequest.setParameter("MirrorSignature", ref(0));
        mockRequest.setParameter("clinicalNote", "Routine follow up.");
        // Typed text that only reads like a reference is stored as typed.
        mockRequest.setParameter("typedNote", "carlos-data-uri:0");
        mockRequest.setParameter(EFormDataUriCarrier.PARAMETER, PNG, JSIGNATURE);
        mockRequest.setParameter(EFormDataUriCarrier.NONCE_PARAMETER, NONCE);

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("missingContent");

        assertThat(storedValue("SignatureBox")).isEqualTo(PNG);
        assertThat(storedValue("StoreSignature1")).isEqualTo(JSIGNATURE);
        assertThat(storedValue("MirrorSignature")).isEqualTo(PNG);
        assertThat(storedValue("clinicalNote")).isEqualTo("Routine follow up.");
        assertThat(storedValue("typedNote")).isEqualTo("carlos-data-uri:0");
        assertThat(storedFields().get(0))
                .doesNotContain(EFormDataUriCarrier.PARAMETER, EFormDataUriCarrier.NONCE_PARAMETER);
        assertThat(storedFields().get(1)).noneMatch(value -> value.contains(NONCE));
    }

    @SuppressWarnings("unchecked")
    @Test
    void shouldHandTemplateWriteRestoredValues_forChartEntries() {
        // The template's chart writes (notes, ticklers, consults) read the same lists.
        mockRequest.setParameter("SignatureBox", ref(0));
        mockRequest.setParameter(EFormDataUriCarrier.PARAMETER, PNG);
        mockRequest.setParameter(EFormDataUriCarrier.NONCE_PARAMETER, NONCE);

        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());

        ArgumentCaptor<ArrayList<String>> values = ArgumentCaptor.forClass(ArrayList.class);
        eFormUtilMock.verify(() -> EFormUtil.writeEformTemplate(any(), any(), values.capture(), any(),
                anyString(), anyString(), anyString()));
        assertThat(values.getValue()).contains(PNG).doesNotContain(ref(0));
    }

    @Test
    void shouldNotStoreTheCsrfToken_asAnEFormValue() {
        // CSRFGuard's script adds its token to every posted eForm; it is not a field of the form.
        mockRequest.setParameter("CSRF-TOKEN", "SYNTHETIC-CSRF-TOKEN-VALUE");
        mockRequest.setParameter("clinicalNote", "Routine follow up.");

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("missingContent");

        assertThat(storedValue("clinicalNote")).isEqualTo("Routine follow up.");
        assertThat(storedFields().get(0)).doesNotContain("CSRF-TOKEN");
        assertThat(storedFields().get(1)).doesNotContain("SYNTHETIC-CSRF-TOKEN-VALUE");
    }

    @Test
    void shouldStoreFieldUnchanged_whenRequestCarriesNothing() {
        // An older page, or a form without a signature: nothing is rewritten.
        mockRequest.setParameter("SignatureBox", PNG);
        mockRequest.setParameter("clinicalNote", ref(0));

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("missingContent");

        assertThat(storedValue("SignatureBox")).isEqualTo(PNG);
        assertThat(storedValue("clinicalNote")).isEqualTo(ref(0));
    }

    @Test
    void shouldRefuseSaveBeforeStorage_whenCarriedValueIsNotAnImage() throws Exception {
        mockRequest.setParameter("SignatureBox", ref(0));
        mockRequest.setParameter(EFormDataUriCarrier.PARAMETER,
                "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==");
        mockRequest.setParameter(EFormDataUriCarrier.NONCE_PARAMETER, NONCE);

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        // Answered directly: the error result renders a SAVED eForm and fails without an fdid.
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getContentType()).startsWith("text/plain");
        assertThat(mockResponse.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(mockResponse.getContentAsString()).isEqualTo(REFUSAL);
        verify(mockEformDataManager, never()).saveEformData(any(), any());
        eFormUtilMock.verify(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()), never());
    }

    @Test
    void shouldAllowRetry_afterRefusedCarriedValue() {
        // Nothing was stored, so the same rendering's token must still save once corrected.
        mockRequest.setParameter("SignatureBox", ref(3));
        mockRequest.setParameter(EFormDataUriCarrier.PARAMETER, PNG);
        mockRequest.setParameter(EFormDataUriCarrier.NONCE_PARAMETER, NONCE);
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);

        mockRequest.setParameter("SignatureBox", ref(0));
        mockResponse = new MockHttpServletResponse();
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("missingContent");

        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
        assertThat(storedValue("SignatureBox")).isEqualTo(PNG);
    }

    @Test
    void shouldRestoreCarriedProseAndExcludeCarrierParameters_whenValid() {
        String prose = "Wound clean, day 3 post op\nPt <?>; find attached";
        mockRequest.setParameter("ClinicalNotes", EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":0");
        mockRequest.setParameter(EFormProseCarrier.PARAMETER, prose);
        mockRequest.setParameter(EFormProseCarrier.NONCE_PARAMETER, NONCE);

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("missingContent");

        assertThat(storedValue("ClinicalNotes")).isEqualTo(prose);
        assertThat(storedFields().get(0))
                .doesNotContain(EFormProseCarrier.PARAMETER, EFormProseCarrier.NONCE_PARAMETER);
    }

    @Test
    void shouldRefuseSaveBeforeStorage_whenCarriedProseReferenceIsInvalid() throws Exception {
        mockRequest.setParameter("ClinicalNotes", EFormProseCarrier.REFERENCE_PREFIX + NONCE + ":5");
        mockRequest.setParameter(EFormProseCarrier.PARAMETER, "Wound clean, day 3 post op");
        mockRequest.setParameter(EFormProseCarrier.NONCE_PARAMETER, NONCE);

        AddEFormController action = newController(AddEFormController.class);

        assertThat(action.execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getContentAsString()).isEqualTo("The eForm was not saved because text submitted on it could not"
                + " be read. Go back, check your entries and save again.");
        verify(mockEformDataManager, never()).saveEformData(any(), any());
        eFormUtilMock.verify(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()), never());
    }

    @Test
    void shouldRejectForgedStamp_beforeSavingForm() {
        mockRequest.setParameter("current_user_id", "900003");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(AddEFormController.class)
                .execute(mockRequest, mockResponse, PageRequests.messages()))
                .isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(mockEformDataManager);
    }

    @Test
    void shouldKeepVerifiedStamp_whenStaffResaveAnotherAuthorsRevision() throws Exception {
        openCopyWithStampOf900003("900003");
        mockRequest.setParameter("current_user_id", "900003");

        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());

        assertThat(savedForm().getStampSigner()).isEqualTo("900003");
        assertThat(storedValue("current_user_id")).isEqualTo("900003");
    }

    @Test
    void shouldSaveWithoutSigner_whenTheCopyPredatesRecordedSigners() throws Exception {
        openCopyWithStampOf900003(null);
        // A form may show the field twice.
        mockRequest.setParameter("current_user_id", "900003", "900003");

        newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages());

        assertThat(savedForm().getStampSigner()).isNull();
        assertThat(storedValue("current_user_id")).isEqualTo("900003");
    }

    @Test
    void shouldRefuseTheStamp_whenItsFieldsNameTwoProviders() {
        openCopyWithStampOf900003("900003");
        mockRequest.setParameter("current_user_id", "900003", "900004");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(AddEFormController.class)
                .execute(mockRequest, mockResponse, PageRequests.messages()))
                .isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(mockEformDataManager);
    }

    private EForm savedForm() {
        var saved = ArgumentCaptor.forClass(EForm.class);
        verify(mockEformDataManager).saveEformData(eq(mockLoggedInInfo), saved.capture());
        return saved.getValue();
    }

    /** The page was opened from a copy that staff saved last and that carries the stamp of provider 900003. */
    private void openCopyWithStampOf900003(String recordedSigner) {
        var data = mock(EFormDataDao.class);
        var values = mock(EFormValueDao.class);
        registerMock(EFormDataDao.class, data);
        registerMock(EFormValueDao.class, values);
        EFormData prior = new EFormData();
        prior.setFormId(1);
        prior.setDemographicId(123);
        prior.setProviderNo("staff2");
        prior.setStampSigner(recordedSigner);
        when(data.find(41)).thenReturn(prior);
        EFormValue field = new EFormValue();
        field.setVarName("current_user_id");
        field.setVarValue("900003");
        when(values.findByFormDataIdAndKey(41, "current_user_id")).thenReturn(field);
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER, EFormSubmissionGuard.issue(
                mockRequest.getSession(), "1", "123", new EFormSubmissionGuard.CopySource(41, Set.of())));
    }
}
