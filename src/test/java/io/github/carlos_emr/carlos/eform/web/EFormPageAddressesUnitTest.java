/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormAttachmentsViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The eForm pages that only need a right: each with its address, its right and its file. */
@Tag("unit")
@Tag("eform")
class EFormPageAddressesUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EFormLibraryViewModelAssembler libraryAssembler = mock(EFormLibraryViewModelAssembler.class);
    private final EFormListViewModelAssembler listAssembler = mock(EFormListViewModelAssembler.class);

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
    }

    private static MockHttpServletResponse send(PageServletFixture pages, String method, String address) throws Exception {
        return pages.send(pages.signedIn(method, address));
    }

    private static void assertShows(MockHttpServletResponse response, String file) {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/eform/" + file);
        assertThat(Path.of("src/main/webapp/WEB-INF/jsp/eform", file)).isRegularFile();
    }

    private static void assertRefusesPost(PageServletFixture pages, String address) throws Exception {
        MockHttpServletResponse response = send(pages, "POST", address);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(List.of(response.getHeader("Allow").split(", ?"))).containsExactlyInAnyOrder("GET", "HEAD");
    }

    @ParameterizedTest
    @CsvSource({
        "efmformmanager, efmformmanager.jsp", "efmformmanagerdeleted, efmformmanagerdeleted.jsp",
        "efmformmanageredit, efmformmanageredit.jsp", "efmimagemanager, efmimagemanager.jsp",
        "efmmanageformgroups, efmmanageformgroups.jsp", "eformGenerator, eformGenerator.jsp",
        "Eform_dbtags, Eform_dbtags.html", "partials/upload, partials/upload.jsp", "partials/import, partials/import.jsp",
        "partials/upload_image, partials/upload_image.jsp"})
    void shouldShowThePageOfTheLibrary_withTheRightToChangeIt(String page, String file) throws Exception {
        String address = "/eform/" + page;
        try (PageServletFixture pages = PageServletFixture.with(rights, EFormLibraryPageController.class,
                () -> new EFormLibraryPageController(libraryAssembler, null))) {
            // The right to fill in eForms does not open the library.
            grant("_eform", "w");
            grant("_admin.eform", "r");
            assertThat(send(pages, "GET", address).getStatus()).isEqualTo(403);
            grant("_admin", "w");
            assertShows(send(pages, "GET", address), file);
            when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(false);
            grant("_admin.eform", "w");
            assertShows(send(pages, "GET", address), file);
            if (!"efmformmanageredit".equals(page)) {
                assertRefusesPost(pages, address);
            }
        }
    }

    /** The generator posts a form that is too long for an address. */
    @Test
    void shouldShowTheEditor_forAPostedForm() throws Exception {
        grant("_admin.eform", "w");
        try (PageServletFixture pages = PageServletFixture.with(rights, EFormLibraryPageController.class,
                () -> new EFormLibraryPageController(libraryAssembler, null))) {
            MockHttpServletRequest request = pages.signedIn("POST", "/eform/efmformmanageredit");
            request.setParameter("formHtmlG", "<html></html>");
            assertShows(pages.send(request), "efmformmanageredit.jsp");
        }
    }

    @ParameterizedTest
    @CsvSource({
        "efmformslistadd, w, efmformslistadd.jsp", "efmmanageindependent, w, efmmanageindependent.jsp",
        "efmmanageindependentdeleted, w, efmmanageindependentdeleted.jsp",
        "efmpatientformlist, r, efmpatientformlist.jsp", "efmpatientformlistsingle, r, efmpatientformlistsingle.jsp",
        "efmpatientformlistdeleted, r, efmpatientformlistdeleted.jsp", "attachEform, r, attachEform.jsp",
        "displayAttachedFiles, r, displayAttachedFiles.jsp", "efmformrtl_templates, r, efmformrtl_templates.jsp",
        "efmformrtl_templates.jsp, r, efmformrtl_templates.jsp",
        "eformFloatingToolbar/eform_floating_toolbar, r, eformFloatingToolbar/eform_floating_toolbar.jspf"})
    void shouldShowTheList_withTheRightForEForms(String page, String level, String file) throws Exception {
        when(listAssembler.assembleAttachmentPicker(any(), any())).thenReturn(
                new EFormAttachmentsViewModel.Picker("OK", "en", "1", 1, "", List.of(), List.of(),
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of()));
        when(listAssembler.assembleAttachedFilesPanel(any(), any())).thenReturn(
                new EFormAttachmentsViewModel.Panel(false, true, List.of(), List.of(), List.of(),
                        List.of(), List.of()));
        String address = "/eform/" + page;
        try (PageServletFixture pages = PageServletFixture.with(rights, EFormListController.class,
                () -> new EFormListController(listAssembler))) {
            grant("_admin.eform", "w");
            grant("_eform", "w".equals(level) ? "r" : "u");
            assertThat(send(pages, "GET", address).getStatus()).isEqualTo(403);
            grant("_eform", level);
            assertShows(send(pages, "GET", address), file);
            assertRefusesPost(pages, address);
        }
    }

    @Test
    void shouldOpenTheFormAtItsWholeAddress_inTheChoiceOfFieldNotes() throws Exception {
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/fieldNoteReport/fieldnoteselect.jsp")))
                .contains("${carlos:forHtmlAttribute(pageContext.request.contextPath)}/eform/efmshowform_data?fid=")
                .doesNotContain("\"efmshowform_data?fid=");
    }
}
