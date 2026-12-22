/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.eform.actions;

import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.eform.upload.ImageUpload2Action;
import org.junit.jupiter.api.Test;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class DelImage2ActionUnitTest {
    @Test
    void shouldProtectImportedImage_whenInUseAndAllowOrphanCleanup(@TempDir Path images) throws Exception {
        String name = "pdf-20261213-" + "a".repeat(32) + ".png";
        java.time.LocalDate pageDate = java.time.LocalDate.of(2026, 12, 13);
        Path original = Files.writeString(images.resolve(name), "reviewed");
        Path upload = Files.writeString(images.resolve("upload.png"), "replacement");
        var request = new MockHttpServletRequest("POST", "/eform/deleteImage");
        var response = new MockHttpServletResponse();
        request.addParameter("filename", name);
        LoggedInInfo login = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_admin.eform", SecurityInfoManager.WRITE, null)).thenReturn(true);
        var properties = mock(CarlosProperties.class);
        when(properties.getEformImageDirectory()).thenReturn(images.toString());
        var dao = mock(EFormDao.class);
        when(dao.checkImageReferences(name, pageDate, EFormDao.DEFAULT_MAX_SYNC_IMAGE_SCAN_ROWS)).thenReturn(
                EFormDao.ImageReferenceStatus.REFERENCED,
                EFormDao.ImageReferenceStatus.SCAN_LIMIT_EXCEEDED,
                EFormDao.ImageReferenceStatus.UNUSED,
                EFormDao.ImageReferenceStatus.UNUSED);
        when(dao.referencesTemplateImage(name)).thenReturn(true, false);
        try (var spring = mockStatic(SpringUtils.class);
             var servlet = mockStatic(ServletActionContext.class);
             var config = mockStatic(CarlosProperties.class);
             var folders = mockStatic(ImageUpload2Action.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(EFormDao.class)).thenReturn(dao);
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            folders.when(ImageUpload2Action::getImageFolder).thenReturn(images.toFile());
            // Reject outside the publication lock when an existing template or filed form references the page.
            assertThat(new DelImage2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(images.resolve("extractFolder")).doesNotExist();
            assertThat(original).hasContent("reviewed");
            // Reject outside the publication lock when synchronous eform_data verification exceeds the row cap.
            var capResponse = new MockHttpServletResponse();
            servlet.when(ServletActionContext::getResponse).thenReturn(capResponse);
            assertThat(new DelImage2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(capResponse.getStatus()).isEqualTo(409);
            assertThat(original).hasContent("reviewed");
            // Reject replacement via Image Library upload.
            var action = new ImageUpload2Action();
            action.setImage(upload.toFile());
            action.setImageFileName(name);
            assertThat(action.execute()).isEqualTo(ActionSupport.ERROR);
            assertThat(action.getActionErrors()).anyMatch(error -> error.contains("generated PDF page"));
            // Reject under the publication lock if a concurrent template save committed after the initial scan.
            var concurrentResponse = new MockHttpServletResponse();
            servlet.when(ServletActionContext::getResponse).thenReturn(concurrentResponse);
            assertThat(new DelImage2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(concurrentResponse.getStatus()).isEqualTo(409);
            assertThat(original).hasContent("reviewed");
            // Delete confirmed orphan once both checks pass.
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            assertThat(new DelImage2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(original).doesNotExist();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1", "0", "true", "1&other=value"})
    void shouldRestoreScheduleShellOnly_whenFlagIsExactlyEnabled(String flag) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/deleteImage");
        if (flag != null) request.addParameter("scheduleNav", flag);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class))
                    .thenReturn(security);
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            String target = new DelImage2Action().getRedirectTarget();
            assertThat(target).isEqualTo("1".equals(flag)
                    ? "/administration?show=ImageUpload&scheduleNav=1"
                    : "/eform/efmimagemanager");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldDeleteOnlyRequestedImage_whenLibraryWriteHeld(String grant, @TempDir Path images) throws Exception {
        Path requested = Files.writeString(images.resolve("fixture.png"), "requested");
        Path other = Files.writeString(images.resolve("keep.png"), "keep");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/deleteImage");
        request.addParameter("filename", requested.getFileName().toString());
        LoggedInInfo login = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, grant, SecurityInfoManager.WRITE, null)).thenReturn(true);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getEformImageDirectory()).thenReturn(images.toString());
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class);
                MockedStatic<CarlosProperties> config = mockStatic(CarlosProperties.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            config.when(CarlosProperties::getInstance).thenReturn(properties);

            assertThat(new DelImage2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(requested).doesNotExist();
            assertThat(other).hasContent("keep");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"post", "Post", "pOsT"})
    void shouldRejectNonstandardMethodCase_beforeAnyMutation(String method) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/eform/deleteImage");
        request.addParameter("filename", "fixture.png");
        MockHttpServletResponse response = new MockHttpServletResponse();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new DelImage2Action().execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(security);
        }
    }

}
