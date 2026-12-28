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
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Per-patient Rx state (#3875): links into Rx pages must name their patient, because a request that
 * names none falls back to the most recently opened Rx patient. The static-script page lists a
 * patient's saved drugs and offers to re-prescribe them, so it must never use that fallback.
 *
 * @since 2026-09-24
 */
@DisplayName("Rx patient-link JSP regressions")
@Tag("unit")
@Tag("prescript")
@Tag("security")
class RxPatientLinkJspRegressionUnitTest {

    private static final Path JSP_ROOT = Path.of("src/main/webapp/WEB-INF/jsp");
    private static final Pattern STATIC_SCRIPT_LINK = Pattern.compile("/ViewStaticScript2\\?[^\"']*");

    private static final String DIRECT_BEAN_GUARD =
            "if (bean == null || !bean.isValid()) { response.sendRedirect(\"error.html\"); return; }";

    private static String read(String relative) throws IOException {
        return Files.readString(JSP_ROOT.resolve(relative), StandardCharsets.UTF_8);
    }

    @Test
    void shouldKeepSearchOnThePrescribingPage_afterFollowingGenericOrClassLinks() throws IOException {
        assertThat(read("rx/SearchDrug3.jsp")).contains("/rx/searchDrug?rx2=true&demographicNo=", "encodeURIComponent(RxPatientContext.demographicNo)");
        String chooser = read("rx/ChooseDrug.jsp");
        assertThat(chooser.lines().filter(line -> line.contains("/rx/searchDrug?")).toList())
                .hasSize(3).allSatisfy(link -> assertThat(link)
                        .contains("demographicNo=<carlos:encode", "context=\"uriComponent\"", "rx2=${rxPopup}"));
        assertThat(chooser).contains("name=\"rx2\" value=\"true\"", "matchesDrugEditor(editor)", "editor.setSearchedDrug(");
    }

    @Test
    void shouldRouteEveryFormerEditorResult_toThePrescribingPage() throws IOException {
        String mappings = Files.readString(JSP_ROOT.resolve("../classes/struts-prescription.xml"));
        assertThat(mappings).doesNotContain("/rx/WriteScript.jsp");
        for (String route : new String[]{"chooseDrug", "WriteScript", "writeScript", "stash", "useFavorite",
                "addFavoriteWriteScript", "rePrescribe"}) {
            int start = mappings.indexOf("<action name=\"rx/" + route + "\"");
            assertThat(start).as(route).isNotNegative();
            String result = route.equalsIgnoreCase("writeScript") ? "refresh" : "success";
            assertThat(mappings.substring(start, mappings.indexOf("</action>", start))).as(route)
                    .contains("<result name=\"" + result + "\">/WEB-INF/jsp/rx/SearchDrug3.jsp</result>");
        }
    }

    @Test
    @DisplayName("should name the patient on every static-script link")
    void shouldNamePatient_onEveryStaticScriptLink() throws IOException {
        for (String jsp : new String[] {"casemgmt/prescriptions.jsp", "rx/PrintDrugProfile2.jsp", "rx/ListDrugs.jsp",
                "casemgmt/ChartNotesAjax.jsp"}) {
            Matcher links = STATIC_SCRIPT_LINK.matcher(read(jsp));
            int found = 0;
            while (links.find()) {
                found++;
                assertThat(links.group()).as(jsp).contains("demographicNo=");
            }
            assertThat(found).as(jsp).isPositive();
        }
    }

    @Test
    void shouldKeepSavedPrescriptionFilters_whenSwitchingTheChartRxModule() throws IOException {
        assertThat(read("casemgmt/ChartNotesAjax.jsp")).contains(
                "rxModulePath = RxPageResolver.modulePath(loggedInInfo)",
                "ChartProgramContext.token(request)",
                "chartPatientNo.equals(String.valueOf(rx.getDemographicNo()))",
                "url += \"&chartContext=\" + SafeEncode.forUriComponent(rxChartContext)",
                "rxModulePath + \"/ViewStaticScript2?demographicNo=\" + SafeEncode.forUriComponent(String.valueOf(rx.getDemographicNo()))",
                "&regionalIdentifier=\" + SafeEncode.forUriComponent(StringUtils.noNull(rx.getRegionalIdentifier()))",
                "&cn=\" + SafeEncode.forUriComponent(StringUtils.noNull(rx.getCustomName()))");
        assertThat(read("casemgmt/prescriptions.jsp")).contains(
                "rxModulePath = RxPageResolver.modulePath(prescriber)",
                "ChartProgramContext.token(request)",
                "\"&chartContext=\" + SafeEncode.forUriComponent(rxChartContext)",
                "SafeEncode.forHtmlAttribute(request.getContextPath() + rxModulePath) %>/ViewStaticScript2?demographicNo=${carlos:forUriComponent(prescription.demographicId)}"
                        + "&regionalIdentifier=${carlos:forUriComponent(prescription.regionalIdentifier)}"
                        + "&cn=${carlos:forUriComponent(prescription.customName)}<c:if test=\"${prescription.demographicId eq requestScope.demographicNo}\"><%= SafeEncode.forHtmlAttribute(rxChartQuery) %></c:if>");
    }

    @Test
    void shouldPreserveOriginatingChart_whenUsingCarlosRxFavorites() throws IOException {
        String groups = read("carlosrx/FavoriteGroups.jsp");
        assertThat(groups).contains("request.getAttribute(\"favoriteGroupChartContext\")",
                "action += \"?\" + chartParam", "prescribe += \"&\" + chartParam");
        assertThat(groups.lines().filter(line -> line.contains("<a href=")))
                .hasSize(3).allMatch(line -> line.contains("SafeEncode.forHtmlAttribute(prescribe)"));
        assertThat(groups.lines().filter(line -> line.contains("<form action=")))
                .hasSize(3).allMatch(line -> line.contains("<%= action %>"));
        for (String name : new String[]{"EditFavorites2.jsp", "CopyFavorites2.jsp"}) {
            String page = read("carlosrx/" + name);
            assertThat(page).contains("/carlosrx/searchDrug?demographicNo=").doesNotContain("window.location.href=");
            String scripts = page.contains("include file=\"TopLinks.jsp\"") ? read("carlosrx/TopLinks.jsp") : page;
            assertThat(scripts).contains("rx-patient-context.js", "data-chart-context=", "ChartProgramContext.token(request)");
        }
    }

    @Test
    void shouldBindTheProfileAndPrescriptionsToTheAuthorizedChart_whenPrinting() throws IOException {
        String page = read("rx/PrintDrugProfile2.jsp");
        assertThat(page).contains("RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo())",
                "pageContext.setAttribute(\"profilePatient\", patient)",
                "not empty pageScope.profilePatient.DOB",
                "RxMedicationReview.complete(",
                "lookup.apply(bean.getDemographicNo()), lookup",
                "drugDao.getPrescriptions(Integer.toString(chart), true)",
                "drugDao.findByDemographicIdOrderByPosition(chart, false)");
        assertThat(page.substring(page.indexOf("if (patient == null)"), page.indexOf("pageContext.setAttribute")))
                .contains("response.sendRedirect(\"error.html\");", "return;");
    }

    @Test
    @DisplayName("should keep the drug-profile Show All / Show Current toggles on the page's patient")
    void shouldNamePatient_onDrugProfileToggleLinks() throws IOException {
        int found = 0;
        for (String line : read("rx/PrintDrugProfile2.jsp").split("\\R")) {
            if (!line.contains(">Show All</a>") && !line.contains(">Show Current</a>")) {
                continue;
            }
            found++;
            assertThat(line).contains("/rx/ViewPrintDrugProfile2?").contains(
                    "demographicNo=<carlos:encode value='<%= profileDemographicNo %>' context=\"uriComponent\"/>");
        }
        // Show All and Show Current, above and below the drug list.
        assertThat(found).isEqualTo(4);
    }

    @Test
    @DisplayName("should post the add-allergy form for its patient and redirect back to that patient")
    void shouldNamePatient_onAddAllergyFormAndRedirect() throws IOException {
        String jsp = read("rx/AddReaction2.jsp");
        assertThat(jsp).contains("name=\"formDemographicNo\"")
                .contains("<input type=\"hidden\" name=\"demographicNo\"");

        String struts = Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-prescription.xml"),
                StandardCharsets.UTF_8);
        // The shared "Patient" session attribute is gone (#3875); the action exposes the patient.
        assertThat(struts).doesNotContain("#session.Patient");
        for (String action : new String[]{"rx/addAllergy", "rx/addAllergy2"}) {
            int start = struts.indexOf("<action name=\"" + action + "\"");
            assertThat(struts.substring(start, struts.indexOf("</action>", start))).as(action)
                    .contains("<param name=\"location\">/rx/showAllergy</param>",
                            "<param name=\"demographicNo\">${demographicNo}</param>",
                            "<param name=\"identifiersUnresolved\">${identifiersUnresolved}</param>",
                            "<param name=\"chartContext\">${chartContext}</param>",
                            "<param name=\"suppressEmptyParameters\">true</param>");
        }
    }

    @Test
    @DisplayName("should stop every Rx page that resolves its bean before using a missing one")
    void shouldStopRendering_whenRxBeanDoesNotResolve() throws IOException {
        // A patient whose Rx is not open, or a malformed/conflicting demographicNo, resolves no
        // bean. The pages redirected but kept executing and dereferenced the null bean (a 500).
        String unguarded = "if (rxResolvedBean != null) { pageContext.setAttribute(\"RxSessionBean\", rxResolvedBean); } }";
        String guarded = "if (rxResolvedBean != null) { pageContext.setAttribute(\"RxSessionBean\", rxResolvedBean); }"
                + " else { response.sendRedirect(\"error.html\"); return; } }";
        int pages = 0;
        try (java.util.stream.Stream<Path> files = Files.list(JSP_ROOT.resolve("rx"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".jsp")).toList()) {
                String jsp = Files.readString(file, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
                assertThat(jsp).as(file.toString()).doesNotContain(unguarded);
                if (jsp.contains(guarded) || jsp.contains(DIRECT_BEAN_GUARD)) {
                    pages++;
                }
                if (jsp.contains("RxSessionBean bean2 = ")) {
                    assertThat(jsp).as(file.toString()).contains("if (bean2 == null) {");
                }
                // Every Rx page authorises the patient it renders, whatever route forwarded to it:
                // the plain resolver is never used to pick the page's bean (#3908).
                assertThat(jsp).as(file.toString()).doesNotContain("RxSessionBeanResolver.resolve(request)");
                // A page that opens a patient's bean itself authorises that patient first; the
                // addFavoriteStaticScript result forwards here having checked only the drug's patient.
                assertThat(jsp).as(file.toString()).doesNotContain("RxSessionBeanResolver.activate(request");
                // Choosing a drug stages a card: no GET link may reach rx/chooseDrug.
                assertThat(jsp).as(file.toString()).doesNotContain("/rx/chooseDrug?");
                // Reprint state is per patient; the old session-wide reprint attributes rendered one
                // patient's reprinted script in another patient's window (#3908).
                assertThat(jsp).as(file.toString())
                        .doesNotContain("\"tmpBeanRX\"")
                        .doesNotContain("getAttribute(\"rePrint\")")
                        .doesNotContain("getAttribute(\"comment\")");
                // Rx pages set <base href=".../carlos/">, so a relative styles.css resolves to the
                // missing /carlos/styles.css (an HTML 404 the browser refuses as a stylesheet).
                assertThat(jsp).as(file.toString()).doesNotContain("href=\"styles.css\"");
            }
        }
        assertThat(pages).isGreaterThanOrEqualTo(16);
    }

    @Test
    @DisplayName("should authorize the patient's record before loading clinical data in Rx pages")
    void shouldAuthorizeBeforePatientLoad_whenRenderingRxPages() throws IOException {
        int patientLoadingPages = 0;
        try (java.util.stream.Stream<Path> files = Files.list(JSP_ROOT.resolve("rx"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".jsp")).toList()) {
                String jsp = Files.readString(file, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
                int load = jsp.indexOf("RxSessionBeanResolver.resolvePatient(request");
                if (load < 0) {
                    continue;
                }
                patientLoadingPages++;
                int authorize = jsp.indexOf("RxRequestedPatientAccess.resolveAuthorised(request,");
                int refusal = jsp.indexOf("else { response.sendRedirect(\"error.html\"); return; }", authorize);
                if (refusal < 0) {
                    refusal = jsp.indexOf(DIRECT_BEAN_GUARD, authorize);
                }
                // An existing session workspace is not authorization: access may have been
                // revoked since it opened. A refusal must return before loading patient data.
                assertThat(authorize).as(file + " authorization").isGreaterThanOrEqualTo(0).isLessThan(load);
                assertThat(refusal).as(file + " refusal before clinical read").isGreaterThan(authorize).isLessThan(load);
            }
        }
        assertThat(patientLoadingPages).isGreaterThanOrEqualTo(7);
    }

    @Test
    @DisplayName("should answer a refused Rx request with the security-error page instead of a 500")
    void shouldMapRxSecurityExceptions_toSecurityErrorPage() throws IOException {
        String struts = Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-prescription.xml"),
                StandardCharsets.UTF_8);
        assertThat(struts)
                .contains("<result name=\"securityError\">/WEB-INF/jsp/error/securityError.jsp</result>")
                .contains("<exception-mapping exception=\"java.lang.SecurityException\" result=\"securityError\"/>");
    }

    @Test
    @DisplayName("should preserve this page's patient and chart context on every pharmacy modal URL")
    void shouldNamePatient_onPharmacyModalUrls() throws IOException {
        String jsp = read("rx/SelectPharmacy2.jsp");
        int start = jsp.indexOf("function openPharmacyModal(url) {");
        assertThat(start).as("pharmacy modal function exists").isGreaterThanOrEqualTo(0);
        Matcher nextFunction = Pattern.compile("\\bfunction\\s+\\w+\\s*\\(").matcher(jsp);
        assertThat(nextFunction.find(start + "function openPharmacyModal".length()))
                .as("pharmacy modal function has a bounded source section").isTrue();
        int end = nextFunction.start();
        assertThat(end).isGreaterThan(start);
        assertThat(jsp.substring(start, end))
                .contains("\"demographicNo=\" + encodeURIComponent(demo)")
                .contains("RxPatientContext.withPatient(url)");
        assertThat(jsp).contains("data-chart-context=", "ChartProgramContext.token(request)");
    }

    @Test
    void shouldKeepTheFullHistory_butOfferWritesOnlyInTheOwningChart() throws IOException {
        for (String workspace : new String[]{"rx", "carlosrx"}) {
            String jsp = read(workspace + "/StaticScript2.jsp");
            assertThat(jsp).contains("window.location.reload();")
                    .doesNotContain("/ViewStaticScript2?regionalIdentifier=")
                    .containsSubsequence("if (drug.isLocal && !drug.belongsTo(currentDemographicNo) && drug.ownerDemographicNo != null)",
                            "String.valueOf(drug.ownerDemographicNo)", "carlosrx.reviewOwner",
                            "if (hasRxWriteAccess)", "if (drug.isLocal)", "if (drug.belongsTo(currentDemographicNo)",
                            "reRxDrugSearch3(", "addFavorite2(")
                    .contains("drug.cdsCurrentness == null || \"CURRENT\".equals(drug.cdsCurrentness)");
        }
    }

    @Test
    @DisplayName("should open the static-script page only for an explicitly named patient")
    void shouldRefuseFallbackPatient_onStaticScriptPage() throws IOException {
        String jsp = read("rx/StaticScript2.jsp");

        // Its re-prescribe calls stage for the page's patient only.
        // Staging records the ReRx source itself; no separate, un-awaited list update (#3908).
        assertThat(jsp).contains("RxSessionBeanResolver.requestedDemographicNo(request)")
                .doesNotContain("RxSessionBeanResolver.resolve(request)")
                .doesNotContain("parameterValue=updateReRxDrug")
                .contains("/rx/rePrescribe2?method=saveReRxDrugIdToStash")
                .contains("\"&demographicNo=\" + staticScriptDemographicNo")
                .contains("/rx/choosePatient?demographicNo=\" + staticScriptDemographicNo")
                // A refused stage reports the refusal instead of opening the search.
                .contains("if (!response || !response.ok || response.redirected) {")
                // The token is read when the POST is sent; reading it in <head> always got '' (#3908).
                .contains("var csrfToken = await staticScriptCsrfToken();")
                .contains("<%@ include file=\"/WEB-INF/jspf/csrf-token.jspf\" %>")
                .doesNotContain("var csrfEl = document.querySelector")
                .contains("<fmt:message key=\"StaticScript.js.reRxRefused\" var=\"msg_reRxRefused\"/>");
    }

    @Test
    @DisplayName("should encode stored provider names and reprint dates in print history")
    void shouldEncodeText_whenRenderingPrintHistory() throws IOException {
        String jsp = read("rx/ShowPreviousPrints.jsp");
        for (String value : new String[] {"providerDao.getProvider(originalProviderNo).getFormattedName()",
                "drp", "providerName"}) {
            assertThat(jsp).contains("<carlos:encode value='<%= " + value + " %>' context=\"html\"/>");
        }
        assertThat(jsp).doesNotContain("<%=drp%>", "<%=providerName %>",
                "<%=providerDao.getProvider(originalProviderNo).getFormattedName() %>");
    }

    @Test
    @DisplayName("should encode stored allergy and favourite text for each sidebar output context")
    void shouldEncodeStoredText_whenRenderingSidebar() throws IOException {
        String fragment = read("rx/activeAllergies.jspf");
        assertThat(read("rx/AddReaction2.jsp")).contains("Allergy[] reviewEntries = allergies;",
                "CarlosRxAllergyStatus.from(reviewEntries)", "java.util.Arrays.stream(allergies)");
        assertThat(fragment).contains("CarlosRxAllergyWrite.summary(allergies)", "for (Allergy entry : sidebarAllergies)",
                "<carlos:encode value='<%= entry.getDescription() %>' context=\"html\"/>",
                "<carlos:encode value='<%= entry.getSeverityOfReactionDesc() %>' context=\"html\"/>",
                "<carlos:encode value='<%= entry.getReaction()", "entry.getReaction() %>' context=\"html\"/>",
                "None recorded", "AllergyAlerts.isNoKnownDrugAllergies(entry)");
        for (String name : new String[] {"rx/SideLinksEditFavorites2.jsp", "rx/SideLinksNoEditFavorites.jsp",
                "rx/SideLinksNoEditFavorites2.jsp"}) {
            String jsp = read(name);
            assertThat(jsp).as(name).contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>");
            assertThat(jsp).contains("CarlosRxAllergyWrite.forSidebar(", "<%@ include file=\"activeAllergies.jspf\" %>").doesNotContain("getShortDesc(");
            String[] favoriteText = name.equals("rx/SideLinksEditFavorites2.jsp")
                    ? new String[] {"favorite.name() != null && favorite.name().length() > 13 ? favorite.name().substring(0, 10) + \"...\" : favorite.name()"}
                    : new String[] {"favorites[j].getFavoriteName()", "favorites[j].getFavoriteName().substring(0, 10) + \"...\""};
            String favoriteAttribute = name.equals("rx/SideLinksEditFavorites2.jsp") ? "favorite.name()" : "favorites[j].getFavoriteName()";
            assertThat(jsp).contains("<carlos:encode value='<%= " + favoriteAttribute + " %>' context=\"htmlAttribute\"/>");
            for (String value : favoriteText) {
                assertThat(jsp).as(name + " text " + value)
                        .contains("<carlos:encode value='<%= " + value + " %>'" + (name.equals("rx/SideLinksEditFavorites2.jsp") ? "/>" : " context=\"html\"/>"));
            }
            // A raw title lets persisted quotes create attributes; a raw text label permits markup.
            assertThat(jsp).doesNotContain("title=\"<%= allergies", "title=\"<%= favorites",
                    "<%=allergies[j].getShortDesc", "<%= favorites[j].getFavoriteName() %> <%}");
        }
    }

    @Test
    void shouldWarnWithoutOfferingAnAmendment_whenLinkedAllergiesCannotBeReviewed() throws IOException {
        for (String module : new String[]{"rx", "carlosrx"}) {
            assertThat(read(module + "/activeAllergies.jspf")).contains("if (!rxSidebarComplete)",
                    "WriteScript.allergyCheck.failed", "if (rxSidebarComplete && ");
            String form = read(module + "/AddReaction2.jsp");
            assertThat(form).containsSubsequence("if (!rxSidebarComplete)", "WriteScript.allergyCheck.failed",
                    "} else {", "Allergy[] reviewEntries", "id=\"RxAddAllergyForm\"", "</form>", "<% } %>");
            for (String name : new String[]{"SideLinksEditFavorites2.jsp", "SideLinksNoEditFavorites.jsp",
                    "SideLinksNoEditFavorites2.jsp"}) {
                assertThat(read(module + "/" + name)).contains("CarlosRxAllergyWrite.forSidebar(",
                        "rxSidebarReview.complete()", "rxSidebarReview.entries()");
            }
        }
    }

    @Test
    @DisplayName("should allow shared Rx sidebars with either permission and authorize clinical sections independently")
    void shouldCheckSeparatePermissions_whenRenderingPrescriptionAndAllergySidebars() throws IOException {
        for (String name : new String[] {"rx/SideLinksEditFavorites2.jsp", "rx/SideLinksNoEditFavorites.jsp",
                "rx/SideLinksNoEditFavorites2.jsp"}) {
            String jsp = read(name);
            assertThat(jsp).as(name)
                    .contains("RxSessionBean bean2 = RxRequestedPatientAccess.resolveAuthorised(request, \"_rx\", \"r\")")
                    .contains("RxSessionBean rxSidebarAllergyBean = RxRequestedPatientAccess.resolveAuthorised(request, \"_allergy\", \"r\")")
                    .contains("if (bean2 == null) bean2 = rxSidebarAllergyBean;")
                    .contains("io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite.Sidebar rxSidebarReview = rxSidebarAllergyBean == null ? null")
                    .contains("Allergy[] allergies = rxSidebarReview == null ? new Allergy[0] : rxSidebarReview.entries()")
                    .contains("<% if (rxSidebarAllergyBean != null) { %>")
                    .contains("rxSidebarAllergyBean.getDemographicNo()).getActiveAllergies()");
            // Missing or unauthorized patient still stops the fragment before any data access.
            assertThat(jsp.indexOf("if (bean2 == null) {"))
                    .isGreaterThan(jsp.indexOf("if (bean2 == null) bean2 = rxSidebarAllergyBean;"))
                    .isLessThan(jsp.indexOf("io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite.Sidebar rxSidebarReview"));
        }
        assertThat(read("rx/SideLinksEditFavorites2.jsp"))
                .contains("<% if (rxSidebarMayReadRx) { %>")
                .contains("<% if (RxRequestedPatientAccess.resolveAuthorised(request, \"_rxresearch\", \"r\") != null) { %>");
    }

    @Test
    @DisplayName("should keep favourite and add-favourite navigations on the window's patient")
    void shouldNamePatient_onStagingPageNavigations() throws IOException {
        for (String jsp : new String[] {"rx/SideLinksEditFavorites2.jsp", "rx/SideLinksNoEditFavorites.jsp",
                "rx/SideLinksNoEditFavorites2.jsp"}) {
            assertThat(read(jsp)).as(jsp)
                    .contains("/rx/choosePatient?demographicNo=<%= bean2.getDemographicNo() %>&usefav=true")
                    .contains("RxPatientContext.withPatient(target)");
        }
        assertThat(read("rx/SearchDrug3.jsp"))
                .contains("window.location.href = RxPatientContext.withPatient(ctx + \"/rx/choosePatient\");")
                .contains("<%@ include file=\"/WEB-INF/jspf/rx-card-save.jspf\" %>");
        assertThat(read("../jspf/rx-card-save.jspf")).contains("onFailure: reportRefusedSave");
    }

    @Test
    @DisplayName("should name the patient on every allergy-page link back to the allergy list")
    void shouldNamePatient_onAllergyBackLinks() throws IOException {
        String breadcrumb = "/rx/showAllergy?demographicNo=<carlos:encode value='<%= String.valueOf(bean.getDemographicNo()) %>'"
                + " context=\"uriComponent\"/>\">";
        for (String jsp : new String[] {"rx/AddReaction2.jsp", "rx/ChooseAllergy2.jsp"}) {
            String page = read(jsp);
            // showAllergy refuses a request that names no patient (#3908).
            assertThat(page).as(jsp).doesNotContain("/rx/showAllergy\">", "getContextPath() + \"/rx/showAllergy\";")
                    .contains(breadcrumb)
                    .contains("\"/rx/showAllergy?demographicNo=\" + bean.getDemographicNo();");
        }
        // submitAddReaction() calls form.submit(), which the patient-context submit listener never sees.
        assertThat(read("rx/ChooseAllergy2.jsp")).contains(
                "<input type=\"hidden\" name=\"demographicNo\" value=\"<%= bean == null ? \"\" : String.valueOf(bean.getDemographicNo()) %>\"/>");
    }

    @Test
    @DisplayName("should keep programmatic Rx navigations on the page's patient")
    void shouldNamePatient_onProgrammaticNavigations() throws IOException {
        assertThat(read("rx/WriteScript.jsp")).doesNotContain("<c:redirect url=\"/rx/searchDrug\"/>")
                .contains("<c:param name=\"demographicNo\" value=\"${bean.demographicNo}\"/>");
        String favourites = read("rx/SideLinksEditFavorites2.jsp");
        // "Edit" opens the read-only ViewEditFavorites2 gate, not the POST-only favourite write (#3908).
        for (String route : new String[] {"ViewEditFavorites2", "copyFavorite"}) {
            assertThat(favourites).contains("/rx/" + route + "?demographicNo=<carlos:encode value='<%= String.valueOf(bean2.getDemographicNo()) %>'");
        }
        // An iframe src assignment is not tagged by rx-patient-context.js (medication history modal).
        assertThat(read("rx/SearchDrug3.jsp")).contains(
                "this.waitifrm.setAttribute(\"src\",RxPatientContext.withPatient(displaySRC+\"?randomId=\"+encodeURIComponent(randomId)));");
    }

    @Test
    @DisplayName("legacy favorite forms submit the rendered card key instead of its movable position")
    void shouldSubmitStableKey_whenFavoritingLegacyStagedCard() throws IOException {
        assertThat(read("rx/WriteScript.jsp"))
                .contains("name=\"randomId\" value=\"\"")
                .contains("addFavorite('${rx2.randomId}'")
                .doesNotContain("addFavorite('${loopStatus.index}'");
    }

    @Test
    @DisplayName("should render the Rx Print patient chooser without any per-patient Rx state")
    void shouldRenderPrintChooser_withoutRxPatient() throws IOException {
        // The chooser runs before a patient is chosen; resolving a bean sent a session with no open
        // Rx patient to error.html before the search form (#3908).
        String jsp = read("rx/Print.jsp");
        assertThat(jsp).doesNotContain("RxSessionBeanResolver").doesNotContain("RxSessionBean")
                .doesNotContain("error.html")
                .contains("/rx/searchPatient\" method=\"post\"").contains("name=\"surname\"");
    }
}
