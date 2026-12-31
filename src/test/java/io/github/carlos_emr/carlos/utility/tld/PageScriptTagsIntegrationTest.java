/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;


import org.apache.commons.codec.digest.DigestUtils;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.BuildInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What a finished page uses for its scripts, in a real page: the links, the policy and the values. */
@Tag("integration")
@Tag("web")
@DisplayName("Tags for the scripts of a page")
class PageScriptTagsIntegrationTest {

    private static final String SCRIPT = "/js/fixture/list.js";
    private static final String SOURCE = "carlosPage.start('list', () => {}); // é\n";
    private static final String STYLE = "/library/fixture/1.2.3/x.css";
    private static final String TAGLIB = "<%@ page contentType=\"text/html; charset=UTF-8\" pageEncoding=\"UTF-8\" %>"
            + "<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    /** A part of a page model. */
    public record Settings(String name, List<Integer> sizes, java.time.LocalDate day, Object none) {
    }

    @BeforeAll
    static void start() throws Exception {
        server = JspRenderServer.builder(directory)
                .file(SCRIPT, SOURCE)
                .file(STYLE, "a { color: red }")
                .file("/WEB-INF/jsp/fixture/linked.jsp", TAGLIB + """
                        <carlos:scriptPolicy/><!DOCTYPE html><html><head>
                        <carlos:script src="/js/fixture/list.js" defer="defer" data-name="${requestScope.name}"/>
                        <carlos:stylesheet href="/library/fixture/1.2.3/x.css" media="print"/>
                        </head><body data-src="${carlos:fileAddress(pageContext, '/js/fixture/list.js')}"
                            data-integrity="${carlos:fileIntegrity(pageContext, '/js/fixture/list.js')}"
                            data-settings="${carlos:forJsonAttribute(requestScope.settings)}"></body></html>""")
                .file("/WEB-INF/jsp/fixture/late.jsp", TAGLIB + "<%@ taglib uri=\"jakarta.tags.core\" prefix=\"c\" %><p>out</p><% out.flush(); %>"
                        + "<c:catch var=\"refusal\"><carlos:scriptPolicy/></c:catch>${refusal.message}")
                .file("/WEB-INF/jsp/fixture/missing.jsp", TAGLIB + "<carlos:script src=\"${param.src}\"/>")
                .file("/WEB-INF/jsp/fixture/handler.jsp", TAGLIB + "<carlos:script src=\"/js/fixture/list.js\" onload=\"x()\"/>")
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldLinkFilesWithTheirIntegrity_forTheBytesThatAreServed() throws Exception {
        Document page = page(Map.of("name", "FAKE \"<b>\""));

        Element script = page.selectFirst("script");
        String integrity = "sha384-" + Base64.getEncoder().encodeToString(DigestUtils.sha384(SOURCE));
        assertThat(script.attr("src")).isEqualTo("/carlos/js/fixture/list.js?v=" + BuildInfo.assetVersion());
        assertThat(script.attr("integrity")).isEqualTo(integrity);
        assertThat(script.attr("data-name")).isEqualTo("FAKE \"<b>\"");
        assertThat(script.hasAttr("defer")).isTrue();
        assertThat(script.hasAttr("nonce")).isFalse();
        Element style = page.selectFirst("link");
        assertThat(style.attr("href")).isEqualTo("/carlos/library/fixture/1.2.3/x.css");
        assertThat(style.attr("rel") + " " + style.attr("media")).isEqualTo("stylesheet print");
        assertThat(style.attr("integrity")).startsWith("sha384-").isNotEqualTo(integrity);
        assertThat(page.body().attr("data-src")).isEqualTo(script.attr("src"));
        assertThat(page.body().attr("data-integrity")).isEqualTo(integrity);
    }

    @Test
    void shouldGiveItsScriptsTheNonce_whenThePageHasPublishedOne() throws Exception {
        assertThat(page(Map.of("cspNonce", "abc")).selectFirst("script").attr("nonce")).isEqualTo("abc");
    }

    @Test
    void shouldAllowOnlyScriptFiles_whenThePageDeclaresThePolicy() throws Exception {
        JspRenderServer.RenderedPage page = server.render("/WEB-INF/jsp/fixture/linked.jsp", request -> { }).assertOk();

        assertThat(page.headers().allValues("Content-Security-Policy"))
                .containsExactly("script-src 'self'; script-src-attr 'none'");
    }

    @Test
    void shouldFail_whenThePolicyComesAfterTheFirstOutput() throws Exception {
        // Without c:catch the answer would end here, in the middle of the page.
        assertThat(server.render("/WEB-INF/jsp/fixture/late.jsp", request -> { }).body()).contains("after the first output");
    }

    @Test
    void shouldFail_whenTheFileIsNoScriptOfTheApplication() throws Exception {
        for (String src : List.of("/js/none.js", "https://elsewhere.invalid/x.js", "//elsewhere.invalid/x.js", "/WEB-INF/x.js",
                "/js/../js/fixture/list.js", "/js/fixture/list.js?x=1", "/js/checkPassword.js.jsp", "js/fixture/list.js")) {
            assertThat(server.request("/WEB-INF/jsp/fixture/missing.jsp").parameter("src", src).render(request -> { }).failure())
                    .as(src).isPresent();
        }
        assertThat(server.render("/WEB-INF/jsp/fixture/handler.jsp", request -> { }).failure().orElseThrow())
                .hasStackTraceContaining("cannot have the attribute onload");
    }

    @Test
    void shouldHandValuesToAScript_asJsonInAnAttribute() throws Exception {
        Settings settings = new Settings("FAKE \"</script>\" & 'é'\n", List.of(1, 2), java.time.LocalDate.of(2026, 1, 2), null);

        assertThat(page(Map.of("settings", settings)).body().attr("data-settings")).isEqualTo(
                "{\"name\":\"FAKE \\\"</script>\\\" & 'é'\\n\",\"sizes\":[1,2],\"day\":\"2026-01-02\",\"none\":null}");
        assertThat(page(Map.of()).body().attr("data-settings")).isEqualTo("null");
    }

    @Test
    void shouldRefuseAnEntity_whereverItIsInTheValue() {
        for (Object value : List.of(new Security(), List.of(new Security()), Map.of("a", new Security() { }), new Settings("", null, null, new Security()))) {
            assertThatThrownBy(() -> JsonAttribute.of(value)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("A database entity does not go into a page: " + Security.class.getName());
        }
    }

    private static Document page(Map<String, Object> values) throws Exception {
        return server.render("/WEB-INF/jsp/fixture/linked.jsp", request -> values.forEach(request::setAttribute))
                .assertOk().document();
    }
}
