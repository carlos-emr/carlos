/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.UploadController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The older upload page submits once. Leaving it must not send the selected file. */
@Tag("unit")
class McedtAddUploadFormUnitTest {
    private static final String CONTEXT = "${carlos:forHtmlAttribute(pageContext.request.contextPath)}";
    private String source;
    private Element form;

    @BeforeEach
    void readForm() throws IOException {
        source = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/mcedt/addUpload.jsp"));
        form = Jsoup.parse(source).selectFirst("form#form");
        assertThat(form).isNotNull();
    }

    @Test
    void shouldPostTheFileAndTheAddOperation_fromTheOlderForm() {
        assertThat(form.attr("action")).isEqualTo(CONTEXT + "/mcedt/addUpload");
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.attr("enctype")).isEqualTo("multipart/form-data");
        assertThat(form.select("input[type=file]")).singleElement()
                .satisfies(field -> assertThat(field.attr("name")).isEqualTo("content"));
        assertThat(form.select("[name=method]")).singleElement()
                .satisfies(field -> assertThat(field.val()).isEqualTo("addUpload"));
    }

    @Test
    void shouldSubmitOnlyOnce_whenCreateIsPressed() {
        assertThat(form.select("button, input[type=submit], input[type=image]")).singleElement().satisfies(button -> {
            assertThat(button.attr("type")).isEqualTo("submit");
            assertThat(button.text()).isEqualTo("Create");
        });
        assertThat(form.select("[onsubmit], [onclick], [formaction]")).isEmpty();
        assertThat(form.hasAttr("onsubmit")).isFalse();
        assertThat(source).doesNotContain(".submit(", ".requestSubmit(", "function create(");
    }

    @Test
    void shouldAskForTheRightToWrite_beforeTheFileIsLookedAt() throws Exception {
        SecurityInfoManager readOnly = mock(SecurityInfoManager.class);
        when(readOnly.hasPrivilege(any(), eq("_admin.billing"), eq("r"), any())).thenReturn(true);
        try (PageServletFixture pages =
                     PageServletFixture.with(readOnly, UploadController.class, UploadController::new)) {
            MockHttpServletRequest request = pages.signedIn("POST", "/mcedt/addUpload");
            request.setContentType(PostedForm.TYPE);
            request.setContent(PostedForm.body(PostedForm.text("method", "addUpload"),
                    PostedForm.file("content", "HF123456.001", null, "")));

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        }
    }

    @Test
    void shouldReturnToUploadsWithoutSubmitting_whenCancelled() {
        assertThat(form.select("a[href]")).singleElement().satisfies(link -> {
            assertThat(link.text()).isEqualTo("Cancel");
            assertThat(link.attr("href")).isEqualTo(CONTEXT + "/mcedt/uploads");
            assertThat(link.hasAttr("onclick")).isFalse();
        });
        assertThat(source).doesNotContain("function cancel(");
    }
}
