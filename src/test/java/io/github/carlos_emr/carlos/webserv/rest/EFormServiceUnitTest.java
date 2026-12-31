/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EFormInstanceTo1;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.GenericRestResponse.ResponseStatus;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EFormTo1;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.file.Path;
import java.nio.file.Files;
import java.awt.image.BufferedImage;
import java.util.Base64;
import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.io.TempDir;
import io.github.carlos_emr.carlos.eform.EFormEditorResolver;
import java.lang.reflect.Field;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EFormService}.
 *
 * <p>Tests eForm load, save, and update business logic using a testable subclass
 * that overrides {@code getLoggedInInfo()} to avoid requiring the servlet request
 * context at test time. Dependencies are injected via reflection.</p>
 *
 * @since 2026-03-14
 * @see EFormService
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("EFormService Unit Tests")
@Tag("unit")
@Tag("fast")
class EFormServiceUnitTest extends CarlosUnitTestBase {

    @Mock
    private EFormDao mockEFormDao;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    private LoggedInInfo loggedInInfo;
    private MockedStatic<CarlosProperties> oscarPropertiesMock;

    /**
     * Testable subclass that overrides getLoggedInInfo() to bypass the servlet request context.
     */
    private EFormService service;

    @BeforeEach
    void setUp() throws Exception {
        // Stub CarlosProperties static calls (used in RestResponseHeaders constructor)
        oscarPropertiesMock = mockStatic(CarlosProperties.class);
        oscarPropertiesMock.when(CarlosProperties::getBuildDate).thenReturn("2026-01-01");
        oscarPropertiesMock.when(CarlosProperties::getBuildTag).thenReturn("test");

        // LogAction is already silenced by CarlosUnitTestBase.setUpSpringUtilsMocking()

        // Build a minimal LoggedInInfo
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("101");
        loggedInInfo = new LoggedInInfo();
        Field providerField = LoggedInInfo.class.getDeclaredField("loggedInProvider");
        providerField.setAccessible(true);
        providerField.set(loggedInInfo, provider);
        loggedInInfo.setIp("127.0.0.1");

        // Create a testable subclass
        service = new EFormService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };

        // Inject the mocked DAO and SecurityInfoManager
        Field eFormDaoField = EFormService.class.getDeclaredField("eFormDao");
        eFormDaoField.setAccessible(true);
        eFormDaoField.set(service, mockEFormDao);

        Field secField = EFormService.class.getDeclaredField("securityInfoManager");
        secField.setAccessible(true);
        secField.set(service, mockSecurityInfoManager);

        // Default: grant all privileges
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (oscarPropertiesMock != null) oscarPropertiesMock.close();
    }

    @Test
    void shouldFailClosed_whenPdfPagesOrConfigurationMissing(@TempDir Path dir) throws Exception {
        CarlosProperties props = mock(CarlosProperties.class);
        oscarPropertiesMock.when(CarlosProperties::getInstance).thenReturn(props);
        String html = "{\"formName\":\"test\",\"formHtml\":\"html\"}";
        String batch = "{\"formName\":\"test\",\"formHtml\":\"html\",\"pdfPages\":{}}";
        assertThat(service.saveWithPdfPages(html).getStatus()).isEqualTo(ResponseStatus.ERROR);
        assertThat(service.saveEForm(batch).getStatus()).isEqualTo(ResponseStatus.ERROR);
        assertThat(service.updateWithPdfPages(7, batch.replace("test", "")).getStatus()).isEqualTo(ResponseStatus.ERROR);
        assertThat(service.updateWithPdfPages(7, batch.replace("html", "")).getStatus()).isEqualTo(ResponseStatus.ERROR);
        assertThat(service.updateWithPdfPages(7, html).getStatus()).isEqualTo(ResponseStatus.ERROR);
        assertThat(service.updateEFormJson(7, batch).getStatus()).isEqualTo(ResponseStatus.ERROR);
        when(props.getProperty("eform.pdf_import.enabled", "true")).thenReturn("false", "true");
        assertThat(service.saveWithPdfPages(batch).getStatus()).isEqualTo(ResponseStatus.ERROR);
        when(props.getEformImageDirectory()).thenReturn(Files.createFile(dir.resolve("file")).toString());
        assertThat(service.saveWithPdfPages(batch).getStatus()).isEqualTo(ResponseStatus.ERROR);
        verify(mockEFormDao, never()).persist(any());
    }

    @Test
    void shouldRecheckStoredTemplate_whenUpdatingWithPdfPages(@TempDir Path dir) throws Exception {
        CarlosProperties props = mock(CarlosProperties.class);
        oscarPropertiesMock.when(CarlosProperties::getInstance).thenReturn(props);
        when(props.getProperty("eform.pdf_import.enabled", "true")).thenReturn("true");
        when(props.getEformImageDirectory()).thenReturn(dir.toString());
        String name = "pdf-" + "3".repeat(32) + ".png";
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", png);
        var json = JsonNodeFactory.instance.objectNode()
                .put("formName", "test").put("formHtml", "${oscar_image_path}" + name)
                .put("baseFormName", "original name")
                .put("baseFingerprint", EFormEditorResolver.fingerprint("old"));
        var pdfPages = json.putObject("pdfPages");
        pdfPages.putArray("names").add(name);
        pdfPages.put("pngs", Base64.getEncoder().encodeToString(png.toByteArray()));
        when(mockEFormDao.updateActiveTemplate(7, "original name", EFormEditorResolver.fingerprint("old"), "test",
                json.get("formHtml").asText())).thenReturn(false, true, true);
        assertThat(service.updateWithPdfPages(7, json.toString()).getStatus()).isEqualTo(ResponseStatus.ERROR);
        assertThat(dir.resolve(name)).doesNotExist();
        assertThat(service.updateWithPdfPages(7, json.toString()).getStatus()).isEqualTo(ResponseStatus.SUCCESS);
        assertThat(dir.resolve(name)).isRegularFile();
        assertThat(service.updateWithPdfPages(7, json.toString()).getStatus()).isEqualTo(ResponseStatus.SUCCESS);
        verify(mockEFormDao, never()).merge(any());
        EForm created = buildValidEForm(41, "test", json.get("formHtml").asText());
        when(mockEFormDao.createActiveTemplate(any(EForm.class), org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(created, created);
        RestResponse<EFormTo1> firstCreate = service.saveWithPdfPages(json.toString());
        assertThat(firstCreate.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
        assertThat(firstCreate.getBody().getId()).isEqualTo(41);
        RestResponse<EFormTo1> retryCreate = service.saveWithPdfPages(json.toString());
        assertThat(retryCreate.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
        assertThat(retryCreate.getBody().getId()).isEqualTo(41);
        verify(mockEFormDao, never()).persist(any(EForm.class));
        json.remove("pdfPages");
        json.put("baseFormName", "renamed elsewhere");
        assertThat(service.updateEFormJson(7, json.toString()).getStatus()).isEqualTo(ResponseStatus.ERROR);
        when(mockEFormDao.updateActiveTemplate(7, "renamed elsewhere", EFormEditorResolver.fingerprint("old"), "test",
                json.get("formHtml").asText())).thenReturn(true);
        assertThat(service.updateEFormJson(7, json.toString()).getStatus()).isEqualTo(ResponseStatus.SUCCESS);
        verify(mockEFormDao, never()).merge(any());
    }

    @Test
    void shouldRollbackPdfPagesAndReportDuplicateName_whenCreateActiveTemplateConflicts(@TempDir Path dir) throws Exception {
        CarlosProperties props = mock(CarlosProperties.class);
        oscarPropertiesMock.when(CarlosProperties::getInstance).thenReturn(props);
        when(props.getProperty("eform.pdf_import.enabled", "true")).thenReturn("true");
        when(props.getEformImageDirectory()).thenReturn(dir.toString());
        String name = "pdf-20261213-" + "5".repeat(32) + ".png";
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", png);
        var json = JsonNodeFactory.instance.objectNode()
                .put("formName", "test").put("formHtml", "${oscar_image_path}" + name);
        var pdfPages = json.putObject("pdfPages");
        pdfPages.putArray("names").add(name);
        pdfPages.put("pngs", Base64.getEncoder().encodeToString(png.toByteArray()));
        when(mockEFormDao.createActiveTemplate(any(EForm.class), org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(null);

        RestResponse<EFormTo1> response = service.saveWithPdfPages(json.toString());

        assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
        assertThat(response.getError().getMessage()).isEqualTo("EForm Name Already in Use");
        assertThat(dir.resolve(name)).doesNotExist();
    }

    @Test
    void shouldRollbackPdfPagesAndReturnError_whenPersistThrowsDataAccessException(@TempDir Path dir) throws Exception {
        CarlosProperties props = mock(CarlosProperties.class);
        oscarPropertiesMock.when(CarlosProperties::getInstance).thenReturn(props);
        when(props.getProperty("eform.pdf_import.enabled", "true")).thenReturn("true");
        when(props.getEformImageDirectory()).thenReturn(dir.toString());
        String name = "pdf-" + "4".repeat(32) + ".png";
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", png);
        var json = JsonNodeFactory.instance.objectNode()
                .put("formName", "test").put("formHtml", "${oscar_image_path}" + name);
        var pdfPages = json.putObject("pdfPages");
        pdfPages.putArray("names").add(name);
        pdfPages.put("pngs", Base64.getEncoder().encodeToString(png.toByteArray()));
        org.mockito.Mockito.doThrow(new org.springframework.dao.DataIntegrityViolationException("duplicate"))
                .when(mockEFormDao).createActiveTemplate(any(EForm.class), org.mockito.ArgumentMatchers.eq(true));

        RestResponse<EFormTo1> response = service.saveWithPdfPages(json.toString());

        assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
        assertThat(response.getError().getMessage()).isEqualTo("Failed to save EForm");
        assertThat(dir.resolve(name)).doesNotExist();
    }

    @Test
    void shouldRefuseMissingBodies_beforeStartingAnInstanceSave() {
        EFormInstanceService instances = mock(EFormInstanceService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "eFormInstanceService", instances);

        assertThat(service.createEFormInstance(null).getError().getMessage()).isEqualTo("fid and demographicNo are required");
        assertThat(service.reviseEFormInstance(7, null).getError().getMessage()).isEqualTo("Request body is required");
        org.mockito.Mockito.verifyNoInteractions(instances);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldUseAnEmptyContextAndPreserveOmittedValues_whenNoServletRequestExists(boolean hasMessage) {
        EFormInstanceService instances = mock(EFormInstanceService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "eFormInstanceService", instances);
        EFormInstanceTo1 input = new EFormInstanceTo1();
        input.setFid(7);
        input.setDemographicNo(123);
        EFormData saved = new EFormData();
        saved.setId(81);
        saved.setFormId(7);
        saved.setDemographicId(123);
        saved.setCurrent(true);
        when(instances.create(loggedInInfo, 7, 123, null, null, "", (java.util.Set<String>) null)).thenReturn(saved);

        try (var chain = mockStatic(RestRequestContext.class)) {
            if (hasMessage) {
                chain.when(RestRequestContext::current)
                        .thenReturn(new org.springframework.mock.web.MockHttpServletRequest());
            }
            EFormInstanceTo1 result = service.createEFormInstance(input).getBody();

            assertThat(result.getFdid()).isEqualTo(81);
            assertThat(result.getValues()).isNull();
            verify(instances).create(loggedInInfo, 7, 123, null, null, "", (java.util.Set<String>) null);
        }
    }

    @Test
    void shouldPassExplicitConsultationRestriction_whenCreatingAnInstance() {
        EFormInstanceService instances = mock(EFormInstanceService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "eFormInstanceService", instances);
        EFormInstanceTo1 input = new EFormInstanceTo1();
        input.setFid(7);
        input.setDemographicNo(123);
        var request = new org.springframework.mock.web.MockHttpServletRequest("POST", "/carlos/ws/rs/eform/instance");
        request.setContextPath("/carlos");
        request.setAttribute(io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.CONSULTATION_WRITE_GRANTED, false);
        var grantedScopes = new java.util.HashSet<>(
                io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.EFORM_CHART_WRITE_SCOPES);
        grantedScopes.remove("consultation.write");
        when(instances.create(loggedInInfo, 7, 123, null, null, "/carlos", grantedScopes))
                .thenThrow(new EFormInstanceService.ConsultationScopeRequiredException());

        try (var chain = mockStatic(RestRequestContext.class)) {
            chain.when(RestRequestContext::current).thenReturn(request);
            RestHttpException denied = assertThrows(RestHttpException.class, () -> service.createEFormInstance(input));
            assertThat(denied.getStatus()).isEqualTo(403);
        }
    }

    @Nested
    class LibraryWriteAuthorization {

        @BeforeEach
        void grantClinicalWriteOnly() {
            org.mockito.Mockito.reset(mockSecurityInfoManager);
            when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", null)).thenReturn(true);
        }

        @Test
        void shouldDenyTemplateWrites_whenOnlyClinicalWriteHeld() {
            EFormTo1 dto = new EFormTo1();
            assertDenied(service.saveEForm(dto));
            assertDenied(service.saveEForm("{}"));
            assertDenied(service.saveWithPdfPages("{}"));
            assertDenied(service.updateWithPdfPages(1, "{}"));
            assertDenied(service.updateEForm(1, dto));
            assertDenied(service.updateEFormJson(1, "{}"));
            org.mockito.Mockito.verifyNoInteractions(mockEFormDao);
        }

        @Test
        void shouldDenyTemplateWrite_whenLoginIsMissing() {
            loggedInInfo = null;
            assertDenied(service.saveEForm(new EFormTo1()));
            org.mockito.Mockito.verifyNoInteractions(mockEFormDao, mockSecurityInfoManager);
        }

        @Test
        void shouldSaveTemplate_whenOnlyBroadAdminWriteHeld() {
            when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
            EFormTo1 dto = buildValidEFormTo1("Library authorization test", "<html><body>Test form</body></html>");

            assertThat(service.saveEForm(dto).getStatus()).isEqualTo(ResponseStatus.SUCCESS);
            verify(mockEFormDao).persist(any(EForm.class));
        }

        private void assertDenied(RestResponse<EFormTo1> response) {
            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Access Denied");
        }
    }

    // ─── loadEForm ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("loadEForm")
    @Tag("read")
    class LoadEForm {

        @Test
        @DisplayName("should return success response when eForm exists for given id")
        void shouldReturnSuccessResponse_whenEFormExistsForGivenId() {
            EForm eForm = buildValidEForm(1, "Intake Form", "<html>body</html>");
            when(mockEFormDao.findById(1)).thenReturn(eForm);

            RestResponse<EFormTo1> response = service.loadEForm(1);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().getFormName()).isEqualTo("Intake Form");
        }

        @Test
        @DisplayName("should return 404 with error response when eForm id does not exist")
        void shouldReturn404WithError_whenEFormIdDoesNotExist() {
            when(mockEFormDao.findById(999)).thenReturn(null);

            RestHttpException failure = assertThrows(RestHttpException.class,
                    () -> service.loadEForm(999));
            assertThat(failure.getStatus()).isEqualTo(404);
            RestResponse<?> response = (RestResponse<?>) failure.getResponse().getBody();

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Failed to find EForm");
        }
    }

    // ─── saveEForm (typed object) ───────────────────────────────────────────────

    @Nested
    @DisplayName("saveEForm (EFormTo1)")
    @Tag("create")
    class SaveEFormTyped {

        @Test
        @DisplayName("should persist and return success when name is unique and data is valid")
        void shouldPersistAndReturnSuccess_whenNameIsUniqueAndDataIsValid() {
            EFormTo1 to = buildValidEFormTo1("Consent Form", "<html>valid</html>");
            when(mockEFormDao.findByName("Consent Form")).thenReturn(null);

            RestResponse<EFormTo1> response = service.saveEForm(to);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
            verify(mockEFormDao).persist(any(EForm.class));
        }

        @Test
        @DisplayName("should return error when form name is already in use")
        void shouldReturnError_whenFormNameAlreadyInUse() {
            EFormTo1 to = buildValidEFormTo1("Existing Form", "<html>x</html>");
            when(mockEFormDao.findByName("Existing Form")).thenReturn(new EForm());

            RestResponse<EFormTo1> response = service.saveEForm(to);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("EForm Name Already in Use");
            verify(mockEFormDao, never()).persist(any());
        }

        @Test
        @DisplayName("should return error when form HTML is blank")
        void shouldReturnError_whenFormHtmlIsBlank() {
            EFormTo1 to = buildValidEFormTo1("My Form", "   ");
            when(mockEFormDao.findByName("My Form")).thenReturn(null);

            RestResponse<EFormTo1> response = service.saveEForm(to);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Invalid Eform Data");
        }
    }

    // ─── saveEForm (JSON string) ────────────────────────────────────────────────

    @Nested
    @DisplayName("saveEForm (JSON string)")
    @Tag("create")
    class SaveEFormJson {

        @Test
        @DisplayName("should return error when JSON string is null")
        void shouldReturnError_whenJsonStringIsNull() {
            RestResponse<EFormTo1> response = service.saveEForm((String) null);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Invalid JSON");
        }

        @Test
        @DisplayName("should return error when JSON string is blank")
        void shouldReturnError_whenJsonStringIsBlank() {
            RestResponse<EFormTo1> response = service.saveEForm("   ");

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Invalid JSON");
        }

        @Test
        @DisplayName("should return error when JSON string is malformed")
        void shouldReturnError_whenJsonStringIsMalformed() {
            RestResponse<EFormTo1> response = service.saveEForm("{not-valid-json");

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Invalid JSON");
        }

        @Test
        void shouldPreserveTokenFreeTemplate_whenSavingAgain() {
            String markup = "<form>\n<INPUT NAME='notes' value='A &amp; B'></form>";
            EForm form = new EForm();
            form.setFormHtml(markup);
            assertThat(form.getFormHtml()).isEqualTo(markup);
            form.setFormHtml(null);
            assertThat(form.getFormHtml()).isNull();
        }

        @Test
        void shouldStripSessionTokensAndPreserveOtherTemplateBytes() {
            String markup = "<form><input type=hidden name=CSRF-TOKEN value=FAKE>"
                    + "<INPUT value='FAKE' NAME='csrf&#45;token'><input name='C\u017fRF-TOKEN'><input name='keep'></form>";
            String json = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode()
                    .put("formName", "Safe").put("formHtml", markup).toString();
            assertThat(service.saveEForm(json).getStatus()).isEqualTo(ResponseStatus.SUCCESS);
            var saved = org.mockito.ArgumentCaptor.forClass(EForm.class);
            verify(mockEFormDao).persist(saved.capture());
            assertThat(saved.getValue().getFormHtml()).isEqualTo("<form><input name='C\u017fRF-TOKEN'><input name='keep'></form>");
        }

        @Test
        @DisplayName("should persist and return success for valid JSON with required fields")
        void shouldPersistAndReturnSuccess_forValidJsonWithRequiredFields() {
            String json = "{\"formName\":\"JSON Form\",\"formHtml\":\"<html>ok</html>\"}";
            when(mockEFormDao.findByName("JSON Form")).thenReturn(null);

            RestResponse<EFormTo1> response = service.saveEForm(json);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
            verify(mockEFormDao).persist(any(EForm.class));
        }

        @Test
        @DisplayName("should return error for JSON when form name is already in use")
        void shouldReturnError_whenFormNameAlreadyInUseForJson() {
            String json = "{\"formName\":\"Duplicate\",\"formHtml\":\"<html>x</html>\"}";
            when(mockEFormDao.findByName("Duplicate")).thenReturn(new EForm());

            RestResponse<EFormTo1> response = service.saveEForm(json);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("EForm Name Already in Use");
        }

        @Test
        @DisplayName("should handle optional roleType field in JSON")
        void shouldHandleOptionalRoleType_inJson() {
            String json = "{\"formName\":\"Role Form\",\"formHtml\":\"<html>r</html>\",\"roleType\":\"nurse\"}";
            when(mockEFormDao.findByName("Role Form")).thenReturn(null);

            RestResponse<EFormTo1> response = service.saveEForm(json);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
        }
    }

    // ─── updateEForm (typed object) ─────────────────────────────────────────────

    @Nested
    @DisplayName("updateEForm (EFormTo1)")
    @Tag("update")
    class UpdateEFormTyped {

        @Test
        @DisplayName("should return error when eformTo1 is null")
        void shouldReturnError_whenEformTo1IsNull() {
            RestResponse<EFormTo1> response = service.updateEForm(1, null);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Path id does not match payload id");
        }

        @Test
        @DisplayName("should return error when path id does not match body id")
        void shouldReturnError_whenPathIdDoesNotMatchBodyId() {
            EFormTo1 to = buildValidEFormTo1("My Form", "<html>x</html>");
            to.setId(2);

            RestResponse<EFormTo1> response = service.updateEForm(1, to);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Path id does not match payload id");
            verify(mockEFormDao, never()).merge(any());
        }

        @Test
        @DisplayName("should return error when body id is null")
        void shouldReturnError_whenBodyIdIsNull() {
            EFormTo1 to = buildValidEFormTo1("My Form", "<html>x</html>");
            // id is null by default

            RestResponse<EFormTo1> response = service.updateEForm(1, to);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
        }

        @Test
        void shouldReportUpdateFailure_whenTypedMergeFails() {
            EFormTo1 to = buildValidEFormTo1("Updated Form", "<html>updated</html>");
            to.setId(5);
            org.mockito.Mockito.doThrow(new jakarta.persistence.PersistenceException())
                    .when(mockEFormDao).merge(any(EForm.class));

            assertThat(service.updateEForm(5, to).getError().getMessage()).isEqualTo("Failed to update EForm");
        }

        @Test
        @DisplayName("should merge and return success when path and body ids match and data is valid")
        void shouldMergeAndReturnSuccess_whenPathAndBodyIdsMatchAndDataIsValid() {
            EFormTo1 to = buildValidEFormTo1("Updated Form", "<html>updated</html>");
            to.setId(5);

            RestResponse<EFormTo1> response = service.updateEForm(5, to);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
            verify(mockEFormDao).merge(any(EForm.class));
        }
    }

    // ─── updateEFormJson ────────────────────────────────────────────────────────

    @Nested
    @DisplayName("updateEFormJson")
    @Tag("update")
    class UpdateEFormJson {

        @Test
        @DisplayName("should return error when JSON string is null")
        void shouldReturnError_whenJsonStringIsNull() {
            RestResponse<EFormTo1> response = service.updateEFormJson(1, null);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            assertThat(response.getError().getMessage()).isEqualTo("Invalid JSON");
        }

        @Test
        @DisplayName("should return error when JSON string is blank")
        void shouldReturnError_whenJsonStringIsBlank() {
            RestResponse<EFormTo1> response = service.updateEFormJson(1, "");

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
        }

        @Test
        @DisplayName("should return error when JSON is malformed")
        void shouldReturnError_whenJsonIsMalformed() {
            RestResponse<EFormTo1> response = service.updateEFormJson(1, "{{bad json");

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
        }

        @Test
        @DisplayName("should return error when eForm does not exist for given dataId")
        void shouldReturnError_whenEFormDoesNotExistForGivenDataId() {
            String json = "{\"formName\":\"Updated\",\"formHtml\":\"<html>u</html>\"}";
            when(mockEFormDao.findById(99)).thenReturn(null);

            RestResponse<EFormTo1> response = service.updateEFormJson(99, json);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.ERROR);
            verify(mockEFormDao, never()).merge(any());
        }

        @Test
        void shouldReportUpdateFailure_whenJsonMergeFails() {
            EForm existing = buildValidEForm(7, "Old Name", "<html>old</html>");
            when(mockEFormDao.findById(7)).thenReturn(existing);
            org.mockito.Mockito.doThrow(new jakarta.persistence.PersistenceException()).when(mockEFormDao).merge(existing);
            String json = """
                    {"formName":"New Name","formHtml":"<html>new</html>"}
                    """;

            assertThat(service.updateEFormJson(7, json).getError().getMessage()).isEqualTo("Failed to update EForm");
        }

        @Test
        @DisplayName("should merge and return success when eForm exists and JSON is valid")
        void shouldMergeAndReturnSuccess_whenEFormExistsAndJsonIsValid() {
            EForm existing = buildValidEForm(7, "Old Name", "<html>old</html>");
            when(mockEFormDao.findById(7)).thenReturn(existing);
            String json = "{\"formName\":\"New Name\",\"formHtml\":\"<html>new</html>\"}";

            RestResponse<EFormTo1> response = service.updateEFormJson(7, json);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
            verify(mockEFormDao).merge(any(EForm.class));
        }

        @Test
        @DisplayName("should ignore JSON body id and use path dataId for update")
        void shouldIgnoreJsonBodyId_whenUpdatingEForm() {
            EForm existing = buildValidEForm(10, "Original", "<html>original</html>");
            when(mockEFormDao.findById(10)).thenReturn(existing);
            // JSON body contains id=999 which should be ignored; path dataId=10 is authoritative
            String json = "{\"id\":999,\"formName\":\"Updated\",\"formHtml\":\"<html>new</html>\"}";

            RestResponse<EFormTo1> response = service.updateEFormJson(10, json);

            assertThat(response.getStatus()).isEqualTo(ResponseStatus.SUCCESS);
            verify(mockEFormDao).merge(existing);
            assertThat(existing.getFormName()).isEqualTo("Updated");
        }

        @Test
        @DisplayName("should preserve existing subject when formSubject is absent from JSON")
        void shouldPreserveExistingSubject_whenFormSubjectAbsentFromJson() {
            EForm existing = buildValidEForm(8, "My Form", "<html>x</html>");
            existing.setSubject("Original Subject");
            when(mockEFormDao.findById(8)).thenReturn(existing);
            String json = "{\"formName\":\"My Form\",\"formHtml\":\"<html>x</html>\"}";

            service.updateEFormJson(8, json);

            // The existing subject is preserved — verify merge was called with the eForm still having original subject
            verify(mockEFormDao).merge(existing);
            assertThat(existing.getSubject()).isEqualTo("Original Subject");
        }
    }

    // ─── Helpers ───────────────────────────────────────────────────────────────

    private EForm buildValidEForm(Integer id, String formName, String formHtml) {
        EForm eForm = new EForm();
        try {
            Field idField = EForm.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(eForm, id);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        eForm.setFormName(formName);
        eForm.setFormHtml(formHtml);
        eForm.setCurrent(true);
        return eForm;
    }

    private EFormTo1 buildValidEFormTo1(String formName, String formHtml) {
        EFormTo1 to = new EFormTo1();
        to.setFormName(formName);
        to.setFormHtml(formHtml);
        return to;
    }
}
