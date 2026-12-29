/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.eform.actions.DisplayImageController;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.Cookie;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** An imported eForm may keep its files in folders of its own below the eForm image folder. */
@Tag("unit")
@Tag("eform")
@Isolated("Sets the eForm image folder of the shared CarlosProperties")
@DisplayName("eForm files in a subfolder of the image folder")
class EFormSubfolderAssetUnitTest extends CarlosUnitTestBase {
    private static final String IMAGE_FOLDER = "EFORM_IMAGES_DIR";
    private static final String PROVIDER = "900001";
    private static final String CONTEXT = "/carlos";

    @TempDir
    Path outside;
    @TempDir
    Path images;
    private SecurityInfoManager security;
    private String previousFolder;

    @BeforeEach
    void useOwnImageFolder() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_eform"), eq("r"), isNull())).thenReturn(true);
        previousFolder = CarlosProperties.getInstance().getProperty(IMAGE_FOLDER);
        CarlosProperties.getInstance().setProperty(IMAGE_FOLDER, images.toString());
    }

    @AfterEach
    void restoreImageFolder() {
        if (previousFolder == null) {
            CarlosProperties.getInstance().remove(IMAGE_FOLDER);
        } else {
            CarlosProperties.getInstance().setProperty(IMAGE_FOLDER, previousFolder);
        }
    }

    @Nested
    @DisplayName("on screen and by a signed-in request of the PDF page")
    class Reading {

        @ParameterizedTest
        @CsvSource({"clinic/visit.png,image/png", "clinic/deep er/calc.js,text/javascript",
            "clinic/a+b.css,text/css", "clinic/names.json,application/json", "v1.2/visit.PNG,image/png"})
        void shouldServeTheExactFile_fromSubfolder(String name, String type) throws Exception {
            put(name, "FAKE " + name);

            for (MockHttpServletResponse response : List.of(view(name), print(name))) {
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getContentType()).startsWith(type);
                assertThat(response.getContentAsString()).isEqualTo("FAKE " + name);
                assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
                assertThat(response.getHeader("Content-Security-Policy")).isNull();
                assertThat(response.getHeader("Content-Disposition"))
                        .isEqualTo("inline; filename=\"" + name.substring(name.lastIndexOf('/') + 1) + "\"");
            }
        }

        @Test
        void shouldSandboxDrawing_fromSubfolder() throws Exception {
            put("clinic/logo.svg", "<svg/>");

            assertThat(view("clinic/logo.svg").getHeader("Content-Security-Policy")).isEqualTo("sandbox");
            assertThat(print("clinic/logo.svg").getHeader("Content-Security-Policy")).isEqualTo("sandbox");
        }

        @Test
        void shouldAnswerNotFound_whenOnlyAnotherFolderHasTheName() throws Exception {
            put("visit.png", "FAKE top");
            put("other/visit.png", "FAKE other");
            Files.createDirectory(images.resolve("clinic"));

            for (String name : List.of("clinic/visit.png", "missing/visit.png", "visit.png/visit.png")) {
                assertThat(view(name).getStatus()).as(name).isEqualTo(404);
                assertThat(print(name).getStatus()).as(name).isEqualTo(404);
            }
        }

        @Test
        void shouldAnswerNotFound_forLinksAndFolders() throws Exception {
            Files.writeString(outside.resolve("secret.png"), "FAKE secret");
            Files.createDirectories(images.resolve("clinic/folder.png"));
            Files.createSymbolicLink(images.resolve("clinic/linked.png"), outside.resolve("secret.png"));
            Files.createSymbolicLink(images.resolve("linked"), outside);
            Files.createSymbolicLink(images.resolve("clinic/linked"), outside);

            for (String name : List.of("clinic/folder.png", "clinic/linked.png", "linked/secret.png",
                    "clinic/linked/secret.png")) {
                assertThat(view(name).getStatus()).as(name).isEqualTo(404);
                assertThat(print(name).getStatus()).as(name).isEqualTo(404);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"../secret.png", "clinic/../secret.png", "/clinic/visit.png", "clinic//visit.png",
            "clinic\\visit.png", "clinic/", "./visit.png", ".hidden/visit.png", "clinic/.visit.png", "clinic/..",
            "clinic/ /visit.png"})
        void shouldRefuse_unsafeName(String name) throws Exception {
            put("clinic/visit.png", "FAKE");
            put("secret.png", "FAKE");

            assertThatThrownBy(() -> view(name)).isInstanceOf(SecurityException.class);
            assertThat(print(name).getStatus()).isEqualTo(400);
        }

        @Test
        void shouldServeUpTo32NameParts_andNoMore() throws Exception {
            String deepest = "d/".repeat(31) + "visit.png";
            put(deepest, "FAKE deep");

            assertThat(view(deepest).getContentAsString()).isEqualTo("FAKE deep");
            assertThat(print(deepest).getContentAsString()).isEqualTo("FAKE deep");
            assertThatThrownBy(() -> view("d/" + deepest)).isInstanceOf(SecurityException.class);
            assertThat(print("d/" + deepest).getStatus()).isEqualTo(400);
        }

        @ParameterizedTest
        @ValueSource(strings = {"clinic/letter.rtl", "clinic/help.html", "clinic/notes.txt", "clinic/visit"})
        void shouldKeepEditorDocumentsAndOtherTypes_outOfSubfolders(String name) throws Exception {
            put(name, "FAKE");

            assertThat(view(name).getStatus()).isEqualTo(400);
            assertThat(print(name).getStatus()).isEqualTo(400);
        }

        @Test
        void shouldRequireEformRead_forVaccineListInSubfolder() throws Exception {
            put("clinic/vaccine-brands.json", "[]");
            when(security.hasPrivilege(any(), eq("_eform"), eq("r"), isNull())).thenReturn(false);
            when(security.hasPrivilege(any(), eq("_prevention"), eq("r"), isNull())).thenReturn(true);

            assertThatThrownBy(() -> view("clinic/vaccine-brands.json")).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_eform)");
            assertThat(print("clinic/vaccine-brands.json").getStatus()).isEqualTo(403);
        }
    }

    @Nested
    @DisplayName("in the PDF")
    class Printing {

        @Test
        void shouldAllowOnlyTheFilesTheFormNames_fromSubfolders() throws Exception {
            for (String name : List.of("clinic/visit.png", "clinic/my calc.js", "clinic/a+b.css", "clinic/back.png",
                    "clinic/run.png", "clinic/unnamed.png", "visit.png")) {
                put(name, "FAKE");
            }

            assertThat(allowed("<html><head><link rel='stylesheet' href='${oscar_image_path}clinic/a%2Bb.css'>"
                            + "<style>body { background: url(${oscar_image_path}clinic/back.png) }</style></head>"
                            + "<body><img src='${oscar_image_path}clinic/visit.png'>"
                            + "<script src='${oscar_image_path}clinic/my+calc.js'></script>"
                            + "<script>pic.src = '${oscar_image_path}clinic/run.png';</script></body></html>",
                    "clinic/visit.png", "clinic/my calc.js", "clinic/a+b.css", "clinic/back.png", "clinic/run.png",
                    "clinic/unnamed.png", "visit.png"))
                    .containsExactly("clinic/visit.png", "clinic/my calc.js", "clinic/a+b.css", "clinic/back.png",
                            "clinic/run.png");
        }

        /** The name may come from a list; the folder stands in the address or before the name. */
        @Test
        void shouldAllowPicturesNamedAtRunTime_fromLiteralFolder() throws Exception {
            for (String name : List.of("clinic/left.png", "clinic/more/right.png", "left.png")) {
                put(name, "FAKE");
            }

            assertThat(allowed("<html><body><script>var sides = ['left.png'];"
                            + "pic.src = '${oscar_image_path}clinic/' + sides[i];</script></body></html>",
                    "clinic/left.png", "clinic/more/right.png")).containsExactly("clinic/left.png");
            assertThat(allowed("<html><body><script>var sides = ['clinic/more/right.png'];"
                            + "pic.src = '${oscar_image_path}' + sides[i];</script></body></html>",
                    "clinic/left.png", "clinic/more/right.png", "left.png")).containsExactly("clinic/more/right.png");
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "pic.src = '${oscar_image_path}stamps/consult_sig_' + n + '.png';",
            "pic.src = \"${oscar_image_path}stamps/consult_sig_\".concat(n, \".png\");",
            "var f = 'consult_sig_' + n + '.png'; pic.src = '${oscar_image_path}stamps/' + f;",
            "var f = 'consult_sig_' + n + '.png'; pic.src = '${oscar_image_path}stamps/'.concat(f);",
            "pic.src = '${oscar_image_path}stamps/'.concat('consult_sig_', n, '.png');",
            "var folder = '${oscar_image_path}stamps/'; pic.src = folder + 'consult_sig_' + n + '.png';",
            "pic.src = '${oscar_image_path}' + 'stamps/consult_sig_' + n + '.png';"})
        void shouldAllowTheProvidersStamp_fromLiteralFolder(String script) throws Exception {
            String stamp = "stamps/consult_sig_" + PROVIDER + ".png";
            put(stamp, "FAKE stamp");
            put("stamps/consult_sig_900002.png", "FAKE stamp of somebody else");
            String form = "<html><body><img id='StampSignature'><script>" + script + "</script></body></html>";

            assertThat(allowed(form, stamp, "stamps/consult_sig_900002.png")).containsExactly(stamp);
            assertThat(composed(form)).contains("id=\"StampSignature\"")
                    .doesNotContain("carlos-provider-stamp-missing");
        }

        /** A stamp of the same provider elsewhere is not the one that the form shows. */
        @ParameterizedTest
        @ValueSource(strings = {"none", "empty", "folder", "link"})
        void shouldReportTheStampMissing_whenLiteralFolderHasNone(String instead) throws Exception {
            String stamp = "consult_sig_" + PROVIDER + ".png";
            put(stamp, "FAKE stamp at the top");
            Path nested = Files.createDirectory(images.resolve("stamps")).resolve(stamp);
            switch (instead) {
                case "empty" -> Files.createFile(nested);
                case "folder" -> Files.createDirectory(nested);
                case "link" -> Files.createSymbolicLink(nested, images.resolve(stamp));
                default -> { }
            }

            assertThat(composed("<html><body><img id='StampSignature'><script>"
                    + "pic.src = '${oscar_image_path}stamps/consult_sig_' + n + '.png';</script></body></html>"))
                    .contains("carlos-provider-stamp-missing").doesNotContain("id=\"StampSignature\"");
        }

        @Test
        void shouldAllowTheDatabaseKeys_ofScriptInSubfolder() throws Exception {
            put("clinic/calc.js", "cache.lookup('fakeKey');");
            EFormRenderTokenService tokens = EFormRenderTokenService.getInstance();
            EFormRenderTokenService.RenderToken token = tokens.issue(77, PROVIDER);
            try {
                grants("<html><body><script src='${oscar_image_path}clinic/calc.js'></script></body></html>", token);

                assertThat(tokens.peek(token).allowsApKey("fakeKey")).isTrue();
            } finally {
                tokens.invalidate(token);
            }
        }

        @Test
        void shouldLeaveOutInteractiveControls_fromSubfolderToo() {
            Document form = EFormRichTextLetterSanitizer.parseHtmlPreservingStructure(
                    "<html><body><script src='${oscar_image_path}clinic/printControl.js'></script>"
                            + "<script src='${oscar_image_path}clinic/calc.js'></script></body></html>");
            EFormPdfAssetUrlRewriter.rewriteDocument(form, CONTEXT);
            assertThat(EFormPdfPassiveViewProfile.extractScriptNameLowercase(form.select("script").get(0).attr("src")))
                    .isEqualTo("printcontrol.js");
        }

        private List<String> allowed(String html, String... candidates) throws Exception {
            EFormRenderTokenService tokens = EFormRenderTokenService.getInstance();
            try (EFormRenderTokenService.RenderLease lease = tokens.lease(77, PROVIDER)) {
                grants(html, lease.token());
                String cookie = tokens.exchange(lease.token(), null).cookieValue();
                List<String> served = new java.util.ArrayList<>();
                for (String name : candidates) {
                    MockHttpServletRequest request = printRequest(name);
                    request.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, cookie));
                    if (respond(request).getStatus() == 200) {
                        served.add(name);
                    }
                }
                return served;
            }
        }

        private String composed(String html) {
            return grants(html, null);
        }

        private String grants(String html, EFormRenderTokenService.RenderToken token) {
            Document document = EFormRichTextLetterSanitizer.parseHtmlPreservingStructure(html);
            EFormPdfAssetUrlRewriter.rewriteDocument(document, CONTEXT);
            EForm form = mock(EForm.class);
            when(form.getProviderNo()).thenReturn(PROVIDER);
            return EFormPdfRenderGrantScanner.populateRenderGrants(document.outerHtml(), form, List.of(), token);
        }
    }

    private void put(String name, String content) throws Exception {
        Path file = images.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private MockHttpServletResponse view(String name) throws Exception {
        MockHttpServletRequest request = signedIn(new MockHttpServletRequest("GET", "/carlos/eform/displayImage"));
        request.setParameter("imagefile", name);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(DisplayImageController.class).execute()).isEqualTo("none");
        }
        return response;
    }

    private static MockHttpServletResponse print(String name) throws Exception {
        return respond(signedIn(printRequest(name)));
    }

    private static MockHttpServletRequest printRequest(String name) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("imagefile", name);
        return request;
    }

    private static MockHttpServletResponse respond(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new EFormRenderAssetServlet().doGet(request, response);
        return response;
    }

    private static MockHttpServletRequest signedIn(MockHttpServletRequest request) {
        LoggedInInfo user = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn(PROVIDER);
        user.setLoggedInProvider(provider);
        user.setLoggedInSecurity(mock(Security.class));
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        request.setSession(session);
        return request;
    }
}
