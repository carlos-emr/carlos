/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.ResponseResult;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.mcedt.ResourceFilterForm;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.io.File;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Renders the pages of the MCEDT mailbox with what their controllers give them. */
@Tag("integration")
@Tag("mcedt")
class MailboxPagesIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/mcedt/mailbox/";
    private static final String NOTHING_NEW = "No new documents to download.";
    private static final String FAULT = "FAKE the ministry <b>refused</b> the sign-in";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Object billingNumber;

    @BeforeAll
    static void startServer() throws Exception {
        billingNumber = CarlosProperties.getInstance().put("mcedt.service.id", "000123");
        server = JspRenderServer.builder(directory).jsp(PAGES + "index.jsp", PAGES + "upload.jsp",
                PAGES + "sent.jsp", PAGES + "download.jsp", PAGES + "addUpload.jsp", PAGES + "changepass.jsp",
                PAGES + "autoUpload.jsp", PAGES + "autoDownload.jsp").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (billingNumber == null) {
            CarlosProperties.getInstance().remove("mcedt.service.id");
        } else {
            CarlosProperties.getInstance().put("mcedt.service.id", billingNumber);
        }
        if (server != null) {
            server.close();
        }
    }

    private static Document page(String name, Map<String, Object> model, Map<String, Object> session) throws Exception {
        return server.render(PAGES + name, request -> {
            model.forEach(request::setAttribute);
            session.forEach(request.getSession()::setAttribute);
        }).assertOk().document();
    }

    private static Document tab(String name, Map<String, Object> model) throws Exception {
        Document page = page("index.jsp", model, Map.of());
        assertThat(page.select("ul.tabNavigation a").eachText()).containsExactly("Menu", "Upload", "Sent", "Download");
        assertThat(page.select("ul.tabNavigation a.selected").eachText()).containsExactly(name);
        return page;
    }

    @Test
    void shouldOpenAtTheMenu_whenNoTabIsNamed() throws Exception {
        Document page = tab("Menu", Map.of("page", MailboxViewModel.menu()));

        assertThat(page.select("h1").eachText()).containsExactly("Welcome To MCEDT");
        assertThat(page.select("ul.tabNavigation a").eachAttr("href"))
                .containsExactly("/carlos/mcedt/kaimcedt", "/carlos/mcedt/upload", "#sent", "#download");
    }

    @Test
    void shouldListTheFilesOfTheOutbox_onTheUploadTab() throws Exception {
        File claim = file("HA123456.001");
        File other = file("FAKE & other.txt");

        Document page = tab("Upload", Map.of("page", MailboxViewModel.upload(List.of(claim, other, file("OBECE123.TXT")))));

        assertThat(page.select("input.fileNames").eachAttr("value"))
                .containsExactly("HA123456.001", "FAKE & other.txt", "OBECE123.TXT");
        assertThat(page.select("tr:has(option[selected])").eachText()).singleElement().asString()
                .startsWith("OBECE123.TXT");
        assertThat(page.select("tr:has(input.fileNames)").first().text())
                .contains(new Date(claim.lastModified()).toString());
        assertThat(page.getElementById("formUpload").attr("action")).isEqualTo("/carlos/mcedt/uploadAndSubmitToMcedt");
        assertThat(page.getElementById("deleteUpload").attr("formaction")).isEqualTo("/carlos/mcedt/uploadDelete");
        assertThat(page.select("button.needsFile:not([disabled])")).as("nothing is ticked yet").isEmpty();
    }

    @Test
    void shouldLetTheUserDeleteAndSubmitUploadedFilesOnly_onTheSentTab() throws Exception {
        MailboxPage shown = list(new ResourceFilterForm("000123", "CL", null, 2),
                sent(1, ResourceStatus.UPLOADED), sent(2, ResourceStatus.APPROVED));

        Document page = tab("Sent", Map.of("page", MailboxViewModel.sent(shown, null, null)));

        assertThat(page.select("input[type=checkbox][form=formDelete]").eachAttr("value")).containsExactly("1");
        assertThat(page.select("button[form=formSubmit]").eachAttr("value")).containsExactly("1");
        assertThat(page.select("button[form=formInfo]").eachAttr("value")).containsExactly("1", "2");
        for (String form : List.of("formDelete", "formSubmit")) {
            assertThat(page.select("#" + form + " input").eachAttr("value")).as("the shown list").containsExactly("000123", "CL", "", "2");
        }
        assertThat(page.select("select[name=pageNo] option[selected]").eachAttr("value")).containsExactly("2");
        assertThat(page.getElementById("dialog")).isNull();
    }

    @Test
    void shouldShowTheDetailsOverTheList_whenAFileIsAskedFor() throws Exception {
        var file = new DetailData();
        file.setResourceID(BigInteger.valueOf(57));
        file.setDescription("FAKE <claim>");
        var details = new Detail();
        details.getData().add(file);
        MailboxPage shown = list(new ResourceFilterForm(null, null, null, 1), sent(57, ResourceStatus.UPLOADED));

        Document page = tab("Sent", Map.of("page", MailboxViewModel.sent(shown, null, details)));

        assertThat(page.getElementById("dialog").text()).contains("57", "FAKE <claim>");
        assertThat(page.select("tbody tr:has(button[form=formInfo])")).hasSize(1);
    }

    @Test
    void shouldAskForTheFilesOfTheShownBillingNumber_onTheDownloadTab() throws Exception {
        MailboxPage shown = list(new ResourceFilterForm("000456", null, ResourceStatus.DOWNLOADABLE, 1),
                sent(8, ResourceStatus.DOWNLOADABLE));

        Document page = tab("Download", Map.of("page", MailboxViewModel.download(shown)));

        Element form = page.selectFirst("form[action=/carlos/mcedt/downloadSelected]");
        assertThat(form.select("input[name=serviceId]").eachAttr("value")).containsExactly("000456");
        assertThat(form.select("input[name=resourceId]").eachAttr("value")).containsExactly("8");
    }

    @Test
    void shouldSendTheFileToTheAddressThatStoresIt_onTheAddPage() throws Exception {
        Element form = page("addUpload.jsp", Map.of("actionErrors", List.of(FAULT)), Map.of()).selectFirst("form");

        assertThat(form.attr("action")).isEqualTo("/carlos/mcedt/addUploadFile");
        assertThat(form.attr("enctype")).isEqualTo("multipart/form-data");
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.select("input[type=file]").eachAttr("name")).containsExactly("addUploadFile");
        assertThat(form.select("button[type=submit]:not([onclick]):not([data-on-click]):not([formaction])").eachText())
                .as("nothing but this button sends the file").containsExactly("Create");
        assertThat(form.select("[onsubmit], button:not([type]), input[type=submit]")).isEmpty();
        assertThat(form.select("button[type=button]")).singleElement().satisfies(cancel -> {
            assertThat(cancel.text()).isEqualTo("Cancel");
            assertThat(cancel.attr("data-on-click")).isEqualTo("mcedt.addUpload.cancel");
            assertThat(cancel.attr("data-href")).isEqualTo("/carlos/mcedt/upload");
        });
        assertThat(form.ownerDocument().select(".alert-danger").eachText()).containsExactly(FAULT);
    }

    @Test
    void shouldNameEveryField_forAScreenReader() throws Exception {
        MailboxPage shown = list(new ResourceFilterForm("000123", null, null, 1), sent(1, ResourceStatus.UPLOADED));

        assertThat(spokenNames(tab("Upload", Map.of("page", MailboxViewModel.upload(List.of(file("FAKE & <1>.txt")))))))
                .containsExactly("Select file FAKE & <1>.txt", "Type of file FAKE & <1>.txt");
        assertThat(spokenNames(tab("Sent", Map.of("page", MailboxViewModel.sent(shown, null, null))))).containsExactly(
                "Billing Number:", "Resource Type:", "Status:", "Page #:", "Select file FAKE-1.txt");
        assertThat(spokenNames(tab("Download", Map.of("page", MailboxViewModel.download(shown)))))
                .containsExactly("Billing Number:", "Page #:", "Select file FAKE-1.txt");
        assertThat(spokenNames(page("changepass.jsp", Map.of("page", new PasswordViewModel(null, false)), Map.of())))
                .containsExactly("User Name:", "New Password:", "Confirm Password:");
    }

    /** Verifies Enter suppression is wired on the container wrapping every file selection checkbox. */
    @Test
    void shouldCatchTheEnterKeyOnEveryBox_beforeItPressesAButton() throws Exception {
        MailboxPage shown = list(new ResourceFilterForm("000123", null, null, 1), sent(1, ResourceStatus.UPLOADED));

        assertThat(tab("Upload", Map.of("page", MailboxViewModel.upload(List.of(file("FAKE-1.txt"))))).select("[type=checkbox]"))
                .isNotEmpty().allMatch(box -> box.closest("[data-on-keydown='mcedt.mailbox.blockEnter']") != null);
        assertThat(tab("Sent", Map.of("page", MailboxViewModel.sent(shown, null, null))).select("[type=checkbox]"))
                .isNotEmpty().allMatch(box -> box.closest("[data-on-keydown='mcedt.mailbox.blockEnter']") != null);
    }

    @Test
    void shouldNameTheFiles_inTheLanguageOfTheBrowser() throws Exception {
        MailboxPage shown = list(new ResourceFilterForm("000123", null, null, 1), sent(1, ResourceStatus.DOWNLOADABLE));

        Document page = server.request(PAGES + "index.jsp").header("Accept-Language", "fr").render(request -> {
            request.setAttribute("page", MailboxViewModel.download(shown));
        }).assertOk().document();

        assertThat(page.select("input[name=resourceId]").eachAttr("aria-label"))
                .containsExactly("S\u00e9lectionner le fichier FAKE-1.txt");
    }

    /** What a screen reader says for each field: the text of its label, or else the name that the field has itself. */
    private static List<String> spokenNames(Document page) {
        return page.select("input:not([type=hidden]), select").stream().map(field -> {
            Element label = field.id().isEmpty() ? null : page.selectFirst("label[for=" + field.id() + "]");
            return label == null ? field.attr("aria-label") : label.text();
        }).toList();
    }

    @Test
    void shouldMarkTheHeadingsOfTheColumns_inTheListsOfTheOutbox() throws Exception {
        assertThat(tab("Upload", Map.of("page", MailboxViewModel.upload(List.of()))).select("th[scope=col]").eachText())
                .containsExactly("Select", "File Name", "Type", "Created on");
        assertThat(automaticUpload(new AutomaticUpload(List.of(), true)).select("th[scope=col]").eachText())
                .containsExactly("File Name", "Created on", "Progress", "Status");
    }

    @Test
    void shouldGoBackToTheMenu_onlyAfterThePasswordWasChanged() throws Exception {
        Document page = page("changepass.jsp", Map.of("page", new PasswordViewModel("FAKE-user", false)), Map.of());
        Element root = page.expectFirst("[data-start='mcedt.changepass']");

        assertThat(page.select("input.readonly").eachAttr("value")).containsExactly("FAKE-user");
        assertThat(page.selectFirst("form").attr("action")).isEqualTo("/carlos/mcedt/kaichpassChangePassword");
        assertThat(root.attr("data-password-changed")).isEqualTo("false");
        assertThat(root.attr("data-password-mismatch")).as("the server refuses it with the same text")
                .isEqualTo("Your new password does not match the confirmed password. Please try again.");

        Document changed = page("changepass.jsp", Map.of("page", new PasswordViewModel("FAKE-user", true)), Map.of());
        Element changedRoot = changed.expectFirst("[data-start='mcedt.changepass']");
        assertThat(changedRoot.attr("data-password-changed")).isEqualTo("true");
        assertThat(changedRoot.attr("data-password-changed-message")).contains("changed successfully");
    }

    @Test
    void shouldAskForTheNextStep_untilTheAutomaticUploadHasEnded() throws Exception {
        var upload = new AutomaticUpload(List.of(file("HA123456.001"), file("OBECE123.TXT")), true);
        assertThat(nextStep(upload)).isEqualTo("/carlos/mcedt/autoUploadToMcedt");
        upload.getCurrent().uploaded(answer("IEDTS0001"));
        assertThat(nextStep(upload)).isEqualTo("/carlos/mcedt/autoUploadSubmitToMcedt");
        upload.getCurrent().submitted(answer("IEDTS0001"));
        assertThat(nextStep(upload)).isEqualTo("/carlos/mcedt/autoUploadToMcedt");
        upload.getCurrent().uploaded(answer("EEDTS0056"));

        Document page = automaticUpload(upload);

        assertThat(page.getElementById("next")).isNull();
        assertThat(page.select(".alert-info").text()).contains("Files done uploading.");
        assertThat(page.select("table tr").eachText()).element(1).asString()
                .contains("HA123456.001", "Successful Submit", "FAKE answer");
        assertThat(page.select("table tr").eachText()).element(2).asString()
                .contains("OBECE123.TXT", "Failed Upload", "FAKE answer");
    }

    @Test
    void shouldShowTheResultsWithoutANextStep_whenTheAutomaticUploadWasStopped() throws Exception {
        var upload = new AutomaticUpload(List.of(file("HA123456.001")), true);
        upload.stop();

        Document page = automaticUpload(upload);

        assertThat(page.getElementById("next")).isNull();
        assertThat(page.select("table").text()).contains("HA123456.001");
        assertThat(page.select(".alert-info")).isEmpty();
        assertThat(page.select("button").eachText()).containsExactly("Return");
    }

    private static Document automaticUpload(AutomaticUpload upload) throws Exception {
        return page("autoUpload.jsp", Map.of("page", AutomaticUploadViewModel.of(upload)), Map.of());
    }

    private static String nextStep(AutomaticUpload upload) throws Exception {
        return automaticUpload(upload).getElementById("next").attr("action");
    }

    private static Document automaticDownload(AutomaticDownload download, String... errors) throws Exception {
        return page("autoDownload.jsp",
                Map.of("actionErrors", List.of(errors), "page", AutomaticDownloadViewModel.of(download)),
                Map.of());
    }

    @Test
    void shouldShowTheErrorAndNotClaimAnEmptyMailbox_whenTheListCouldNotBeRead() throws Exception {
        Document page = automaticDownload(new AutomaticDownload(List.of(), List.of()), FAULT);

        assertThat(page.select(".alert-danger").eachText()).containsExactly(FAULT);
        assertThat(page.text()).doesNotContain(NOTHING_NEW);
        assertThat(page.getElementById("backedthome")).isNotNull();
    }

    @Test
    void shouldSayThatNothingIsNew_whenTheMailboxIsEmpty() throws Exception {
        Document page = automaticDownload(new AutomaticDownload(List.of(), List.of()));

        assertThat(page.select("h3").eachText()).containsExactly(NOTHING_NEW);
        assertThat(page.select(".alert-danger")).isEmpty();
        assertThat(page.getElementById("next")).isNull();
    }

    @Test
    void shouldShowHowFarTheDownloadIs_whileItAsksForTheNextFile() throws Exception {
        var download = new AutomaticDownload(List.of(sent(1, ResourceStatus.DOWNLOADABLE),
                sent(2, ResourceStatus.DOWNLOADABLE), sent(3, ResourceStatus.DOWNLOADABLE)), List.of());
        download.currentFetched();

        Document page = automaticDownload(download, FAULT);

        assertThat(page.select("tbody td:last-child").eachText())
                .containsExactly("Download Completed", "Downloading", "Waiting");
        assertThat(page.select("h3")).as("the numbers of files come with the last page").isEmpty();
        assertThat(page.getElementById("next").attr("action")).isEqualTo("/carlos/mcedt/kaiautodlDownload");
        assertThat(page.getElementById("backedthome")).isNull();
        assertThat(page.select(".alert-danger").eachText()).containsExactly(FAULT);
    }

    @ParameterizedTest
    @CsvSource({"1, 0, 1 document saved.", "2, 0, 2 documents saved.",
            "1, 1, 1 document saved. 1 document remaining.", "0, 2, 0 documents saved. 2 documents remaining."})
    void shouldTellHowManyFilesAreSaved_whenTheDownloadHasEnded(int saved, int remaining, String summary) throws Exception {
        var download = new AutomaticDownload(IntStream.rangeClosed(1, saved + remaining)
                .mapToObj(id -> sent(id, ResourceStatus.DOWNLOADABLE)).toList(), List.of());
        IntStream.range(0, saved).forEach(_ -> download.currentFetched());
        if (remaining > 0) {
            download.stop(FAULT);
        }

        Document page = automaticDownload(download);

        assertThat(page.select("h3").eachText()).containsExactly(summary);
        assertThat(page.getElementById("backedthome")).isNotNull();
    }

    @Test
    void shouldKeepTheListOnThePage_whenEveryFileIsFetched() throws Exception {
        var download = new AutomaticDownload(List.of(sent(1, ResourceStatus.DOWNLOADABLE)), List.of());
        download.currentFetched();

        Document page = automaticDownload(download);

        assertThat(page.select("tbody td:last-child").eachText()).containsExactly("Download Completed");
        assertThat(page.getElementById("next")).isNull();
        assertThat(page.getElementById("backedthome")).isNotNull();
        assertThat(page.text()).doesNotContain(NOTHING_NEW);
    }

    private static File file(String name) throws Exception {
        return Files.writeString(directory.resolve(name), "FAKE").toFile();
    }

    private static MailboxPage list(ResourceFilterForm filter, MailboxFile... files) {
        return new MailboxPage(filter, List.of(files), BigInteger.valueOf(3));
    }

    private static MailboxFile sent(long id, ResourceStatus status) {
        return new MailboxFile(BigInteger.valueOf(id), "000123", "FAKE-" + id + ".txt", "Claims", status,
                Date.from(Instant.parse("2026-08-07T16:34:56Z")));
    }

    private static ResponseResult answer(String code) {
        var result = new CommonResult();
        result.setCode(code);
        result.setMsg("FAKE answer");
        var answer = new ResponseResult();
        answer.setResourceID(BigInteger.ONE);
        answer.setResult(result);
        return answer;
    }
}
