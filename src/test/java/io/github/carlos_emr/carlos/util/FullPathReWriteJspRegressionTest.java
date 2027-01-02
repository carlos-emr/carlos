/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("security")
@DisplayName("FullPathReWrite JSP regressions")
class FullPathReWriteJspRegressionTest {

    private static final Path ADJUST_BILL_JSP = Path.of(
            "src/main/webapp/WEB-INF/jsp/billing/CA/BC/adjustBill.jsp");
    private static final Path ADJUST_BILL_JS = Path.of(
            "src/main/webapp/js/billing/CA/BC/adjustBill.js");
    private static final Path BILLING_BC_JSP = Path.of(
            "src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingBC.jsp");
    private static final Path BILLING_BC_JS = Path.of(
            "src/main/webapp/js/billing/CA/BC/billingBC.js");
    private static final Path BILLING_SVC_TRAY_ASSOC_JSP = Path.of(
            "src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingSVCTrayAssoc.jsp");
    private static final Path BILLING_SVC_TRAY_ASSOC_JS = Path.of(
            "src/main/webapp/js/billing/CA/BC/billingSVCTrayAssoc.js");
    private static final Path DXCODE_SVCCODE_ASSOC_JSP = Path.of(
            "src/main/webapp/WEB-INF/jsp/billing/CA/BC/dxcode_svccode_assoc.jsp");
    private static final Path DXCODE_SVCCODE_ASSOC_JS = Path.of(
            "src/main/webapp/js/billing/CA/BC/dxcodeSvcCodeAssoc.js");
    private static final Path FORMWCB_JSP = Path.of(
            "src/main/webapp/WEB-INF/jsp/billing/CA/BC/formwcb.jsp");
    private static final Path FORMWCB_JS = Path.of(
            "src/main/webapp/js/billing/CA/BC/formwcb.js");
    private static final Path WEBAPP = Path.of("src/main/webapp");

    /** Whole start tag, so {@code jspPage} is found whatever its attribute position. */
    private static final Pattern REWRITE_TAG = Pattern.compile("<rewrite:reWrite\\b([^>]*)>");
    private static final Pattern JSP_PAGE_ATTRIBUTE = Pattern.compile(
            "\\bjspPage\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);

    /**
     * Issue #4132: page-relative rewrite targets resolved against the internal
     * {@code /WEB-INF/jsp/...} path after a gate forward, so Prevention Print and eDoc
     * Combine PDF answered 404. Every live call site must name a context-relative
     * address that actually exists, so the link no longer depends on the URL that rendered
     * the page.
     */
    @Test
    @DisplayName("should target existing context-relative addresses from every rewrite call site")
    void shouldTargetMappedContextRelativeRoutes_fromEveryRewriteCallSite() throws IOException {
        List<String> targets = new ArrayList<>();
        List<String> problems = new ArrayList<>();

        try (Stream<Path> files = Files.walk(WEBAPP)) {
            for (Path jsp : files.filter(f -> f.toString().endsWith(".jsp")
                    || f.toString().endsWith(".jspf")).toList()) {
                String source = JSP_COMMENT.matcher(read(jsp)).replaceAll("");
                Matcher matcher = REWRITE_TAG.matcher(source);
                while (matcher.find()) {
                    Matcher attribute = JSP_PAGE_ATTRIBUTE.matcher(matcher.group(1));
                    if (!attribute.find()) {
                        problems.add(jsp + ": rewrite tag without a literal jspPage: " + matcher.group());
                        continue;
                    }
                    String target = attribute.group(attribute.group(1) != null ? 1 : 2);
                    targets.add(target);
                    if (!target.startsWith("/")) {
                        problems.add(jsp + ": page-relative target '" + target + "'");
                    } else if (!PageRoutes.has(target)) {
                        problems.add(jsp + ": unmapped route '" + target + "'");
                    }
                }
            }
        }

        assertThat(targets)
                .as("any remaining rewrite call sites target mapped context-relative routes")
                .allSatisfy(target -> {
                    assertThat(target).startsWith("/");
                    assertThat(PageRoutes.has(target)).isTrue();
                });
        String preventionIndex = JSP_COMMENT.matcher(
                read(WEBAPP.resolve("WEB-INF/jsp/prevention/index.jsp"))).replaceAll("");
        String documentReport = JSP_COMMENT.matcher(
                read(WEBAPP.resolve("WEB-INF/jsp/documentManager/documentReport.jsp"))).replaceAll("");
        assertThat(PageRoutes.has("/prevention/printPrevention")).isTrue();
        assertThat(PageRoutes.has("/documentManager/combinePDFs")).isTrue();
        assertThat(preventionIndex)
                .contains("action=\"${pageContext.request.contextPath}/prevention/printPrevention\"")
                .doesNotContain("<rewrite:reWrite");
        assertThat(documentReport)
                .contains("action=\"${pageContext.request.contextPath}/documentManager/combinePDFs\"")
                .contains("data-action=\"${pageContext.request.contextPath}/documentManager/combinePDFs?ContentDisposition=inline\"")
                .doesNotContain("<rewrite:reWrite");
        assertThat(problems).isEmpty();
    }

    @Test
    @DisplayName("should encode runtime query values in rewrite popup URLs")
    void shouldEncodeRuntimeQueryValues_inRewritePopupUrls() throws IOException {
        String adjustBill = read(ADJUST_BILL_JSP);
        String adjustBillJs = read(ADJUST_BILL_JS);
        String billingBC = read(BILLING_BC_JSP);
        String billingBCJs = read(BILLING_BC_JS);
        String billingSvcTrayAssoc = read(BILLING_SVC_TRAY_ASSOC_JSP);
        String billingSvcTrayAssocJs = read(BILLING_SVC_TRAY_ASSOC_JS);
        String dxcodeSvcCodeAssoc = read(DXCODE_SVCCODE_ASSOC_JSP);
        String dxcodeSvcCodeAssocJs = read(DXCODE_SVCCODE_ASSOC_JS);
        String formwcb = read(FORMWCB_JSP);
        String formwcbJs = read(FORMWCB_JS);

        assertThat(adjustBill)
                .contains("<carlos:script src=\"/js/billing/CA/BC/adjustBill.js\" defer=\"defer\"/>");
        assertThat(adjustBillJs)
                .contains("const t0 = encodeURIComponent(form.elements[elementName].value);")
                .contains("encodeURIComponent(elementName)")
                .contains("encodeURIComponent(formName)")
                .contains("encodeURIComponent(field)")
                .contains("encodeURIComponent(searchStr)")
                .contains("encodeURIComponent(serviceDate)")
                .contains("encodeURIComponent(providerNo)");
        assertThat(adjustBill + "\n" + adjustBillJs)
                .doesNotContain("&formElement=' + d")
                .doesNotContain("&formName=' + form")
                .doesNotContain("&formElementPrice=' + price")
                .doesNotContain("&searchStr=' + str")
                .doesNotContain("&serviceDate=' + serviceDate")
                .doesNotContain("&providerNo=' + providerNo");

        assertThat(billingBC)
                .contains("<carlos:script src=\"/js/billing/CA/BC/billingBC.js\" defer=\"defer\"/>");
        assertThat(billingBCJs)
                .contains("const t0 = encodeURIComponent(form.xml_other1.value);")
                .contains("const t0 = encodeURIComponent(form.elements[elementName].value);")
                .contains("encodeURIComponent(elementName)");
        assertThat(billingBC + "\n" + billingBCJs)
                .doesNotContain("escape(document.BillingCreateBillingForm")
                .doesNotContain("escape(document.serviceform")
                .doesNotContain("&formElement=' + d");

        assertThat(billingSvcTrayAssoc)
                .contains("<carlos:script src=\"/js/billing/CA/BC/billingSVCTrayAssoc.js\" defer=\"defer\"/>");
        assertThat(billingSvcTrayAssocJs)
                .contains("encodeURIComponent(form)")
                .contains("encodeURIComponent(field)")
                .contains("encodeURIComponent(str)");
        assertThat(billingSvcTrayAssoc + "\n" + billingSvcTrayAssocJs)
                .doesNotContain("+ '?form=' + form + '&field=' + field + '&searchStr=' + str");

        assertThat(dxcodeSvcCodeAssoc)
                .contains("<carlos:script src=\"/js/billing/CA/BC/dxcodeSvcCodeAssoc.js\" defer=\"defer\"/>");
        assertThat(dxcodeSvcCodeAssocJs)
                .contains("const t0 = encodeURIComponent(form ? form.xml_other1.value : '');");
        assertThat(dxcodeSvcCodeAssoc + "\n" + dxcodeSvcCodeAssocJs)
                .doesNotContain("escape(document.forms[0].xml_other1.value)");

        // Inline script blocks were replaced with external JS and HTML-attribute encoded data-* attributes.
        assertThat(formwcb)
                .contains("<carlos:script src=\"/js/billing/CA/BC/formwcb.js\" defer=\"defer\"/>")
                .contains("data-context-path=\"${carlos:forHtmlAttribute(pageContext.request.contextPath)}\"")
                .contains("data-wcb-no=\"${carlos:forHtmlAttribute(claim.claimNumber())}\"")
                .contains("data-emp-name=\"${carlos:forHtmlAttribute(emp.empName())}\"")
                .doesNotContain("<script");
        assertThat(formwcbJs)
                .contains("encodeURIComponent('WCBForm')")
                .contains("encodeURIComponent(field)")
                .contains("encodeURIComponent(searchStr)");
        assertThat(formwcb + "\n" + formwcbJs)
                .doesNotContain("&searchStr=' + str");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
