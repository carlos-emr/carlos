/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The page and the tests that {@code docs/web-pages.md} begins with. Copy them for a page of your own: the logic is
 * tested by calling the handler, and the address, the right and the form by sending a request.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Notices of the clinic")
class PageControllerExampleTest {

    /** Shows the notices, with a form to add one. */
    @Controller
    public static class ClinicNoticesController {

        private final ClinicNoticeService notices;

        public ClinicNoticesController(ClinicNoticeService notices) {
            this.notices = notices;
        }

        @GetMapping("/admin/ClinicNotices")
        @RequiresPrivilege("_admin")
        public String show(Model model) {
            return page(model);
        }

        @PostMapping("/admin/ClinicNoticesSave")
        @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
        public String save(@ModelAttribute ClinicNoticeForm form, LoggedInInfo user, PageMessages messages, Model model) {
            if (StringUtils.isBlank(form.title())) {
                messages.addFieldError("title", "admin.clinicNotices.msgTitleMissing");
                return page(model);
            }
            notices.save(user, form.title(), form.urgent());
            return "redirect:/admin/ClinicNotices";
        }

        private String page(Model model) {
            model.addAttribute("titles", notices.titles());
            return "admin/clinicNotices";
        }
    }

    /** What the form sends. */
    public record ClinicNoticeForm(String title, boolean urgent) {
    }

    /** Keeps the notices. In the application this is a class with {@code @Service}. */
    interface ClinicNoticeService {

        List<String> titles();

        void save(LoggedInInfo user, String title, boolean urgent);
    }

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ClinicNoticeService notices = mock(ClinicNoticeService.class);
    private final ClinicNoticesController controller = new ClinicNoticesController(notices);

    @Test
    void shouldShowTheFormAgain_whenTheTitleIsMissing() {
        PageMessages messages = PageRequests.messageKeys();

        String answer = controller.save(new ClinicNoticeForm(" ", true), new LoggedInInfo(), messages, new ConcurrentModel());

        assertThat(answer).isEqualTo("admin/clinicNotices");
        assertThat(messages.fieldErrors()).containsEntry("title", List.of("admin.clinicNotices.msgTitleMissing"));
        verify(notices, never()).save(any(), any(), anyBoolean());
    }

    @Test
    void shouldSaveWhatTheFormSends_whenTheUserMayWrite() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);

        assertThat(sendForm().getRedirectedUrl()).isEqualTo("/carlos/admin/ClinicNotices");

        verify(notices).save(any(), eq("FAKE Closed on Friday"), eq(true));
    }

    @Test
    void shouldSaveNothing_whenTheUserMayOnlyRead() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);

        assertThat(sendForm().getStatus()).isEqualTo(403);

        verifyNoInteractions(notices);
    }

    private MockHttpServletResponse sendForm() throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(rights, ClinicNoticesController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("POST", "/admin/ClinicNoticesSave");
            request.setParameter("title", "FAKE Closed on Friday");
            request.setParameter("urgent", "true");
            return pages.send(request);
        }
    }
}
