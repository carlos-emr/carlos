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

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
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
    private static final Path JS_ROOT = Path.of("src/main/webapp/js");
    private static final Path PRESCRIPT_WEB = Path.of("src/main/java/io/github/carlos_emr/carlos/prescript/web");
    private static final Path PRESCRIPT_PAGE_UTIL = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil");
    private static final Path CLASSIC_CHART_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ClassicChartViewModelAssembler.java");
    private static final Path CHART_NOTES_AJAX_VIEW_MODEL = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ChartNotesAjaxViewModel.java");
    private static final Pattern STATIC_SCRIPT_LINK = Pattern.compile("/ViewStaticScript2\\?[^\"']*");
    private static final Pattern SEARCH_DRUG_URL_TAG = Pattern.compile(
            "<c:url\\b[^>]*value=\"/rx/searchDrug\"[^>]*>(.*?)</c:url>", Pattern.DOTALL);

    private static String read(String relative) throws IOException {
        return Files.readString(JSP_ROOT.resolve(relative), StandardCharsets.UTF_8);
    }

    private static String readJs(String relative) throws IOException {
        return Files.readString(JS_ROOT.resolve(relative), StandardCharsets.UTF_8);
    }

    private static String readFile(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    void shouldKeepSearchOnThePrescribingPage_afterFollowingGenericOrClassLinks() throws IOException {
        assertThat(read("rx/SearchDrug3.jsp")).contains("/js/rx/searchDrug.js");
        assertThat(readJs("rx/searchDrug.js")).contains(
                "'/rx/searchDrug?rx2=true&demographicNo='",
                "encodeURIComponent(window.RxPatientContext.demographicNo)");

        String chooser = read("rx/ChooseDrug.jsp");
        Matcher searchUrls = SEARCH_DRUG_URL_TAG.matcher(chooser);
        int found = 0;
        while (searchUrls.find()) {
            found++;
            assertThat(searchUrls.group(1))
                    .contains("<c:param name=\"rx2\" value=\"${chooseDrugView.rxPopup}\"/>")
                    .contains("<c:param name=\"demographicNo\"");
        }
        assertThat(found).isEqualTo(3);
        assertThat(chooser).contains("name=\"rx2\" value=\"true\"", "/js/rx/chooseDrug.js");
        assertThat(readJs("rx/chooseDrug.js")).contains("matchesDrugEditor(editor)", "editor.setSearchedDrug(");
    }

    @Test
    void shouldRouteEveryFormerEditorResult_toThePrescribingPage() throws IOException {
        assertThat(PageRoutes.all()).flatExtracting(PageRoutes.Route::pages)
                .doesNotContain("/WEB-INF/jsp/rx/WriteScript.jsp");
        for (String route : new String[]{"prescribing", "chooseDrug", "writeScript", "writeScriptSaveAllDrugs", "deleteStashCard"}) {
            assertThat(PageRoutes.all()).filteredOn(row -> row.address().equals("/rx/" + route)).as(route)
                    .flatExtracting(PageRoutes.Route::pages).contains("/WEB-INF/jsp/rx/SearchDrug3.jsp");
        }
    }

    @Test
    @DisplayName("should name the patient on every static-script link")
    void shouldNamePatient_onEveryStaticScriptLink() throws IOException {
        for (String jsp : new String[] {"rx/PrintDrugProfile2.jsp", "rx/ListDrugs.jsp"}) {
            assertEveryStaticScriptLinkNamesPatient(jsp, read(jsp));
        }
        String chartNotesJsp = read("casemgmt/ChartNotesAjax.jsp");
        assertThat(chartNotesJsp).as("casemgmt/ChartNotesAjax.jsp")
                .contains("data-url=\"${carlos:forHtmlAttribute(note.viewLinkUrl)}\"");
        assertNoUnboundStaticScriptLink("casemgmt/ChartNotesAjax.jsp", chartNotesJsp);
        assertEveryStaticScriptLinkNamesPatient(CHART_NOTES_AJAX_VIEW_MODEL.toString(),
                readFile(CHART_NOTES_AJAX_VIEW_MODEL));

        String prescriptionsJsp = read("casemgmt/prescriptions.jsp");
        assertThat(prescriptionsJsp).as("casemgmt/prescriptions.jsp")
                .contains("href=\"${carlos:forHtmlAttribute(prescription.linkUrl())}\"");
        assertNoUnboundStaticScriptLink("casemgmt/prescriptions.jsp", prescriptionsJsp);
        assertEveryStaticScriptLinkNamesPatient(CLASSIC_CHART_ASSEMBLER.toString(),
                readFile(CLASSIC_CHART_ASSEMBLER));
    }

    private static void assertEveryStaticScriptLinkNamesPatient(String sourceName, String content) {
        Matcher links = STATIC_SCRIPT_LINK.matcher(content);
        int found = 0;
        while (links.find()) {
            found++;
            assertThat(links.group()).as(sourceName).contains("demographicNo=");
        }
        assertThat(found).as(sourceName).isPositive();
    }

    private static void assertNoUnboundStaticScriptLink(String sourceName, String content) {
        Matcher links = STATIC_SCRIPT_LINK.matcher(content);
        while (links.find()) {
            assertThat(links.group()).as(sourceName).contains("demographicNo=");
        }
    }

    @Test
    void shouldKeepSavedPrescriptionFilters_whenSwitchingTheChartRxModule() throws IOException {
        assertThat(read("casemgmt/ChartNotesAjax.jsp"))
                .contains("data-url=\"${carlos:forHtmlAttribute(note.viewLinkUrl)}\"");
        assertThat(readFile(CHART_NOTES_AJAX_VIEW_MODEL)).contains(
                "String rxModulePath = RxPageResolver.modulePath(loggedInInfo);",
                "ChartProgramContext.token(request)",
                "chartPatientNo.equals(String.valueOf(rx.getDemographicNo()))",
                "url += \"&chartContext=\" + SafeEncode.forUriComponent(rxChartContext)",
                "rxModulePath + \"/ViewStaticScript2?demographicNo=\"",
                "SafeEncode.forUriComponent(String.valueOf(rx.getDemographicNo()))",
                "\"&regionalIdentifier=\" + SafeEncode.forUriComponent(StringUtils.noNull(rx.getRegionalIdentifier()))",
                "\"&cn=\" + SafeEncode.forUriComponent(StringUtils.noNull(rx.getCustomName()))");
        assertThat(read("casemgmt/prescriptions.jsp")).contains(
                "href=\"${carlos:forHtmlAttribute(prescription.linkUrl())}\"");
        assertThat(readFile(CLASSIC_CHART_ASSEMBLER)).contains(
                "String rxModulePath = RxPageResolver.modulePath(user);",
                "String chartContext = ChartProgramContext.token(request);",
                "\"&chartContext=\" + SafeEncode.forUriComponent(chartContext)",
                "patientNo.equals(String.valueOf(rx.getDemographicId())) ? rxChartQuery : \"\"",
                "ctx + rxModulePath + \"/ViewStaticScript2?demographicNo=\"",
                "+ SafeEncode.forUriComponent(String.valueOf(rx.getDemographicId()))",
                "+ \"&regionalIdentifier=\" + SafeEncode.forUriComponent(StringUtils.defaultString(rx.getRegionalIdentifier()))",
                "+ \"&cn=\" + SafeEncode.forUriComponent(StringUtils.defaultString(rx.getCustomName()))");
    }

    @Test
    void shouldPreserveOriginatingChart_whenUsingCarlosRxFavorites() throws IOException {
        String groupsController = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxFavoriteGroupsController.java"));
        String groupsAssembler = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxFavoriteGroupsViewModelAssembler.java"));
        String groups = read("carlosrx/FavoriteGroups.jsp");

        assertThat(groupsController).contains(
                "String chartContext = ChartProgramContext.token(request);",
                "model.addAttribute(\"favoriteGroupChartContext\", chartContext);",
                "RxFavoriteGroupsViewModelAssembler.assemble(");
        assertThat(groupsAssembler).contains(
                "String targetChart = carlosRx ? chartContext : null;",
                ".withOptional(\"chartContext\", targetChart)",
                "LocalAddress.of(path).withOptional(\"chartContext\", chartContext)");
        assertThat(groups.lines().filter(line -> line.contains("<a href=")))
                .hasSize(3).allMatch(line -> line.contains("${carlos:forHtmlAttribute(page.backUrl)}")
                        || line.contains("${carlos:forHtmlAttribute(favorite.useUrl)}"));
        assertThat(groups.lines().filter(line -> line.contains("<form action=")))
                .hasSize(3).allMatch(line -> line.contains("${carlos:forHtmlAttribute(page.createAction)}")
                        || line.contains("${carlos:forHtmlAttribute(page.renameAction)}")
                        || line.contains("${carlos:forHtmlAttribute(page.assignAction)}"));
        assertThat(groups.lines().filter(line -> line.contains("formaction=")))
                .hasSize(3).allMatch(line -> line.contains("${carlos:forHtmlAttribute(page.moveUpAction)}")
                        || line.contains("${carlos:forHtmlAttribute(page.moveDownAction)}")
                        || line.contains("${carlos:forHtmlAttribute(page.deleteAction)}"));

        String editAssembler = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxEditFavoritesViewModelAssembler.java"));
        String copyAssembler = readFile(PRESCRIPT_WEB.resolve("CopyFavoritesViewModelAssembler.java"));
        String topLinksAssembler = readFile(PRESCRIPT_WEB.resolve("RxTopLinksViewModelAssembler.java"));
        assertThat(editAssembler).contains(
                "LocalAddress.of(basePath + \"/searchDrug\")",
                ".with(\"demographicNo\", demographicNo)",
                "ChartProgramContext.token(request)");
        assertThat(copyAssembler).contains(
                "LocalAddress.of(basePath + \"/searchDrug\")",
                ".with(\"demographicNo\", demographicNo)");
        assertThat(topLinksAssembler).contains("ChartProgramContext.token(request)");

        for (String name : new String[]{"EditFavorites2.jsp", "CopyFavorites2.jsp"}) {
            String page = read("carlosrx/" + name);
            assertThat(page).contains("${carlos:forHtmlAttribute(page.searchDrugUrl)}")
                    .doesNotContain("window.location.href=");
            String scripts = page.contains("/carlosrx/TopLinksFragment") ? read("carlosrx/TopLinks.jsp") : page;
            assertThat(scripts).contains("rx-patient-context.js", "data-chart-context=");
        }
    }

    @Test
    void shouldBindTheProfileAndPrescriptionsToTheAuthorizedChart_whenPrinting() throws IOException {
        String assembler = readFile(PRESCRIPT_WEB.resolve("DrugProfilePrintViewModelAssembler.java"));
        String page = read("rx/PrintDrugProfile2.jsp");

        assertThat(assembler).contains(
                "RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo())",
                "dob != null",
                "RxMedicationReview.complete(",
                "lookup.apply(bean.getDemographicNo()), lookup",
                "drugDao.getPrescriptions(Integer.toString(chart), true)",
                "drugDao.findByDemographicIdOrderByPosition(chart, false)");
        int patientNullCheck = assembler.indexOf("if (patient == null");
        int drugLookup = assembler.indexOf("RxMedicationReview.complete(");
        assertThat(patientNullCheck).isGreaterThanOrEqualTo(0).isLessThan(drugLookup);
        assertThat(assembler.substring(patientNullCheck, drugLookup))
                .contains("return new DrugProfileOutcome.Redirect<>(errorTarget);");
        assertThat(page).contains("<c:if test=\"${page.dobPresent}\">");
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
                    "demographicNo=${carlos:forUriComponent(page.demographicNo)}");
        }
        // Show All and Show Current, above and below the drug list.
        assertThat(found).isEqualTo(4);
    }

    @Test
    @DisplayName("should post the add-allergy form for its patient")
    void shouldNamePatient_onAddAllergyForm() throws IOException {
        String jsp = read("rx/AddReaction2.jsp");
        assertThat(jsp).contains("name=\"formDemographicNo\"")
                .contains("<input type=\"hidden\" name=\"demographicNo\"");
    }

    @Test
    @DisplayName("should stop every Rx page that resolves its bean before using a missing one")
    void shouldStopRendering_whenRxBeanDoesNotResolve() throws IOException {
        // A patient whose Rx is not open, or a malformed/conflicting demographicNo, resolves no
        // bean. Pages and assemblers must stop before dereferencing a null or invalid bean.
        String unguarded = "if (rxResolvedBean != null) { pageContext.setAttribute(\"RxSessionBean\", rxResolvedBean); } }";
        try (java.util.stream.Stream<Path> files = Files.list(JSP_ROOT.resolve("rx"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".jsp")).toList()) {
                String jsp = Files.readString(file, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
                assertThat(jsp).as(file.toString()).doesNotContain(unguarded);
                // Every Rx page authorises the patient it renders through its controller/assembler:
                // the plain resolver is never called directly from JSPs (#3908).
                assertThat(jsp).as(file.toString()).doesNotContain("RxSessionBeanResolver.resolve(request)");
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

        int guardedAssemblers = 0;
        for (Path dir : new Path[] {PRESCRIPT_WEB, PRESCRIPT_PAGE_UTIL}) {
            try (java.util.stream.Stream<Path> files = Files.list(dir)) {
                for (Path file : files.filter(f -> f.toString().endsWith("Assembler.java")).toList()) {
                    String source = Files.readString(file, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
                    boolean resolvesBean = source.contains("RxSessionBeanResolver.resolve(request)")
                            || source.contains("RxRequestedPatientAccess.resolveAuthorised(request,");
                    if (!resolvesBean) {
                        continue;
                    }
                    guardedAssemblers++;
                    boolean hasGuard = source.contains("bean == null")
                            || source.contains("activeBean == null")
                            || source.contains("bean != null && bean.isValid()");
                    assertThat(hasGuard).as(file + " null/invalid RxSessionBean guard").isTrue();
                }
            }
        }
        assertThat(guardedAssemblers).isGreaterThanOrEqualTo(10);
    }

    @Test
    @DisplayName("should authorize the patient's record before loading clinical data in Rx pages")
    void shouldAuthorizeBeforePatientLoad_whenRenderingRxPages() throws IOException {
        int patientLoadingSources = 0;
        java.util.List<Path> candidates = new java.util.ArrayList<>();
        try (java.util.stream.Stream<Path> files = Files.list(JSP_ROOT.resolve("rx"))) {
            files.filter(f -> f.toString().endsWith(".jsp")).forEach(candidates::add);
        }
        for (Path dir : new Path[] {PRESCRIPT_WEB, PRESCRIPT_PAGE_UTIL}) {
            try (java.util.stream.Stream<Path> files = Files.list(dir)) {
                files.filter(f -> f.toString().endsWith("Assembler.java")).forEach(candidates::add);
            }
        }
        candidates.add(PRESCRIPT_PAGE_UTIL.resolve("RxAllergyController.java"));

        for (Path file : candidates) {
            String source = Files.readString(file, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
            int load = source.indexOf("RxSessionBeanResolver.resolvePatient(request");
            if (load < 0) {
                continue;
            }
            patientLoadingSources++;
            int authorize = firstIndexOf(source,
                    "RxRequestedPatientAccess.resolveAuthorised(request,",
                    "RxRequestedPatientAccess.mayAccessPatient(",
                    "RxRequestedPatientAccess.requirePatient(",
                    "RxRequestedPatientAccess.resolveForWrite(",
                    "securityInfoManager.hasPrivilege(user, \"_rx\", SecurityInfoManager.READ,");
            // An existing session workspace is not authorization: access may have been
            // revoked since it opened. Authorization and refusal must precede patient loading.
            assertThat(authorize).as(file + " authorization before resolvePatient")
                    .isGreaterThanOrEqualTo(0).isLessThan(load);
            int refusal = firstIndexOfFrom(source, authorize,
                    "return new DrugProfileOutcome.Redirect",
                    "return errorRedirect;",
                    "return \"redirect:",
                    "throw new ResponseStatusException(",
                    "if (sessionValid) {");
            if (refusal < 0) {
                // requirePatient throws directly on refusal before reaching resolvePatient.
                assertThat(source.substring(authorize, load))
                        .as(file + " failing authorization before resolvePatient")
                        .contains("RxRequestedPatientAccess.requirePatient(");
            } else {
                assertThat(refusal).as(file + " refusal before clinical read")
                        .isGreaterThan(authorize).isLessThan(load);
            }
        }
        assertThat(patientLoadingSources).isGreaterThanOrEqualTo(7);
    }

    private static int firstIndexOf(String text, String... tokens) {
        return firstIndexOfFrom(text, 0, tokens);
    }

    private static int firstIndexOfFrom(String text, int fromIndex, String... tokens) {
        int best = -1;
        for (String token : tokens) {
            int idx = text.indexOf(token, fromIndex);
            if (idx >= 0 && (best < 0 || idx < best)) {
                best = idx;
            }
        }
        return best;
    }

    @Test
    @DisplayName("should preserve this page's patient and chart context on every pharmacy modal URL")
    void shouldNamePatient_onPharmacyModalUrls() throws IOException {
        String jsp = read("rx/SelectPharmacy2.jsp");
        String js = readJs("rx/selectPharmacy.js");
        String assembler = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxPharmacyViewModelAssembler.java"));

        assertThat(jsp).contains("/js/rx/selectPharmacy.js", "data-chart-context=");
        assertThat(assembler).contains("ChartProgramContext.token(request)");
        assertThat(js).contains("window.RxPatientContext.withPatient(url)");

        int start = js.indexOf("function openPharmacyModal(url) {");
        assertThat(start).as("pharmacy modal function exists").isGreaterThanOrEqualTo(0);
        Matcher nextFunction = Pattern.compile("\\bfunction\\s+\\w+\\s*\\(").matcher(js);
        assertThat(nextFunction.find(start + "function openPharmacyModal".length()))
                .as("pharmacy modal function has a bounded source section").isTrue();
        int end = nextFunction.start();
        assertThat(end).isGreaterThan(start);
        assertThat(js.substring(start, end))
                .contains("'demographicNo=' + encodeURIComponent(currentDemo)")
                .contains("withPatient(target)");
    }

    @Test
    void shouldKeepTheFullHistory_butOfferWritesOnlyInTheOwningChart() throws IOException {
        String assembler = readFile(PRESCRIPT_WEB.resolve("StaticScriptViewModelAssembler.java"));
        String js = readJs("staticScript.js");

        assertThat(js).contains("window.location.reload();");
        assertThat(assembler).containsSubsequence(
                "boolean belongs = drug.belongsTo(currentDemographicNo);",
                "boolean showOwnerLink = drug.isLocal && !belongs && drug.ownerDemographicNo != null;",
                "boolean canReprescribe = hasRxWriteAccess && drug.isLocal && belongs && !drug.voidedOrSuperseded",
                "drug.cdsCurrentness == null || \"CURRENT\".equals(drug.cdsCurrentness)",
                "boolean canAddFavorite = canReprescribe && !drug.customNote;");

        for (String workspace : new String[]{"rx", "carlosrx"}) {
            String jsp = read(workspace + "/StaticScript2.jsp");
            assertThat(jsp)
                    .contains("/js/staticScript.js")
                    .doesNotContain("/ViewStaticScript2?regionalIdentifier=")
                    .containsSubsequence(
                            "<c:if test=\"${drug.showOwnerLink}\">",
                            "carlos:forUriComponent(drug.ownerDemographicNo)",
                            "carlosrx.reviewOwner",
                            "<c:if test=\"${page.canWriteRx}\">",
                            "<c:if test=\"${drug.canReprescribe}\">",
                            "static-script.represcribe",
                            "<c:if test=\"${drug.canAddFavorite}\">",
                            "static-script.add-favorite");
        }
    }

    @Test
    @DisplayName("should open the static-script page only for an explicitly named patient")
    void shouldRefuseFallbackPatient_onStaticScriptPage() throws IOException {
        String assembler = readFile(PRESCRIPT_WEB.resolve("StaticScriptViewModelAssembler.java"));
        String jsp = read("rx/StaticScript2.jsp");
        String js = readJs("staticScript.js");

        // Its re-prescribe calls stage for the page's patient only.
        // Staging records the ReRx source itself; no separate, un-awaited list update (#3908).
        assertThat(assembler)
                .contains("RxSessionBeanResolver.requestedDemographicNo(request)")
                .doesNotContain("RxSessionBeanResolver.resolve(request)")
                .contains("ctx + workspacePrefix + \"/rePrescribeDrugToStash\"")
                .contains("ctx + \"/rx/choosePatient\"")
                .contains("LocaleUtils.getMessage(locale, \"StaticScript.js.reRxRefused\")");
        assertThat(jsp)
                .doesNotContain("RxSessionBeanResolver.resolve(request)")
                .doesNotContain("parameterValue=updateReRxDrug")
                .contains("/share/javascript/carlosCsrfForm.js", "/js/staticScript.js");
        assertThat(js)
                .doesNotContain("parameterValue=updateReRxDrug")
                .contains("'&demographicNo=' + demoParam")
                .contains("settings.redirectAfterStageUrl + '?demographicNo=' + demoParam")
                // A refused stage reports the refusal instead of opening the search.
                .contains("if (!response || !response.ok || response.redirected) {")
                // The token is read when the POST is sent; reading it at parse time gets '' (#3908).
                .contains("const token = await csrfToken();")
                .contains("settings.msgReRxRefused");
    }

    @Test
    @DisplayName("should encode stored provider names and reprint dates in print history")
    void shouldEncodeText_whenRenderingPrintHistory() throws IOException {
        String assembler = readFile(PRESCRIPT_WEB.resolve("PreviousPrintsViewModelAssembler.java"));
        String jsp = read("rx/ShowPreviousPrints.jsp");

        for (String expr : new String[] {
                "${page.originalPrintDate}", "${page.originalProviderName}",
                "${reprint.printDate}", "${reprint.providerName}"}) {
            assertThat(jsp).contains("<carlos:encode value=\"" + expr + "\"/>");
        }
        assertThat(jsp).doesNotContain("<%=drp%>", "<%=providerName %>",
                "<%=providerDao.getProvider(originalProviderNo).getFormattedName() %>");
        assertThat(assembler).contains("if (prescription == null)", "return new DrugProfileOutcome.Error<>(404);");
        assertThat(assembler.indexOf("if (prescription == null)"))
                .isLessThan(assembler.indexOf("new PreviousPrintsViewModel("));
    }

    @Test
    @DisplayName("should encode stored allergy and favourite text for each sidebar output context")
    void shouldEncodeStoredText_whenRenderingSidebar() throws IOException {
        String fragment = read("rx/activeAllergies.jspf");
        String allergyAssembler = readFile(PRESCRIPT_WEB.resolve("RxAllergyPageViewModelAssembler.java"));
        String sideMenuAssembler = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxSideMenuViewModelAssembler.java"));

        assertThat(allergyAssembler).contains("Allergy[] reviewEntries = sidebar.entries();",
                "CarlosRxAllergyStatus.from(reviewEntries)", "Arrays.stream(reviewEntries)");
        assertThat(sideMenuAssembler).contains("CarlosRxAllergyWrite.forSidebar(",
                "CarlosRxAllergyWrite.sidebarView(entries, complete)",
                "name.length() > SHORT_NAME_THRESHOLD",
                "name.substring(0, SHORT_NAME_PREFIX) + \"...\"");
        assertThat(fragment).contains("items=\"${rxSidebarAllergies.summaryEntries}\"",
                "<carlos:encode value=\"${entry.description}\" context=\"html\"/>",
                "<carlos:encode value=\"${entry.severity}\" context=\"html\"/>",
                "entry.reaction", "<carlos:encode value=\"${entry.reaction}\" context=\"html\"/>",
                "None recorded", "not entry.nkda");
        for (String name : new String[] {"rx/SideLinksEditFavorites2.jsp", "rx/SideLinksNoEditFavorites.jsp",
                "rx/SideLinksNoEditFavorites2.jsp"}) {
            String jsp = read(name);
            assertThat(jsp).as(name).contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>");
            assertThat(jsp).contains("<%@ include file=\"activeAllergies.jspf\" %>").doesNotContain("getShortDesc(");
            assertThat(jsp).contains("title=\"${carlos:forHtmlAttribute(favorite.name)}\"");
            assertThat(jsp).contains("<carlos:encode value=\"${favorite.shortName}\"");
            // A raw title lets persisted quotes create attributes; a raw text label permits markup.
            assertThat(jsp).doesNotContain("title=\"<%= allergies", "title=\"<%= favorites",
                    "<%=allergies[j].getShortDesc", "<%= favorites[j].getFavoriteName() %> <%}");
        }
    }

    @Test
    void shouldWarnWithoutOfferingAnAmendment_whenLinkedAllergiesCannotBeReviewed() throws IOException {
        String allergyAssembler = readFile(PRESCRIPT_WEB.resolve("RxAllergyPageViewModelAssembler.java"));
        String sideMenuAssembler = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxSideMenuViewModelAssembler.java"));
        assertThat(allergyAssembler).contains("CarlosRxAllergyWrite.forSidebar(",
                "sidebar.complete()", "sidebar.entries()");
        assertThat(sideMenuAssembler).contains("CarlosRxAllergyWrite.forSidebar(",
                "review.complete()", "review.entries()",
                "CarlosRxAllergyWrite.sidebarView(entries, complete)");

        for (String module : new String[]{"rx", "carlosrx"}) {
            assertThat(read(module + "/activeAllergies.jspf")).contains("${not rxSidebarAllergies.complete}",
                    "WriteScript.allergyCheck.failed", "rxSidebarAllergies.complete and empty ");
            String form = read(module + "/AddReaction2.jsp");
            assertThat(form).containsSubsequence(
                    "<c:when test=\"${not page.sidebarComplete}\">",
                    "WriteScript.allergyCheck.failed",
                    "<c:otherwise>",
                    "id=\"RxAddAllergyForm\"",
                    "</form>",
                    "</c:otherwise>");
            for (String name : new String[]{"SideLinksEditFavorites2.jsp", "SideLinksNoEditFavorites.jsp",
                    "SideLinksNoEditFavorites2.jsp"}) {
                assertThat(read(module + "/" + name)).contains(
                        "<c:set var=\"rxSidebarAllergies\" value=\"${rxSideMenu.allergies}\"/>",
                        "<%@ include file=\"activeAllergies.jspf\" %>");
            }
        }
    }

    @Test
    @DisplayName("should allow shared Rx sidebars with either permission and authorize clinical sections independently")
    void shouldCheckSeparatePermissions_whenRenderingPrescriptionAndAllergySidebars() throws IOException {
        String sideMenuAssembler = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxSideMenuViewModelAssembler.java"));
        assertThat(sideMenuAssembler)
                .contains("RxSessionBean rxBean = RxRequestedPatientAccess.resolveAuthorised(request, \"_rx\", \"r\");")
                .contains("RxSessionBean allergyBean = RxRequestedPatientAccess.resolveAuthorised(request, \"_allergy\", \"r\");")
                .contains("RxSessionBean activeBean = rxBean != null ? rxBean : allergyBean;")
                .contains("if (canReadAllergy)")
                .contains("allergyBean.getDemographicNo()).getActiveAllergies()")
                .contains("canReadResearch = RxRequestedPatientAccess.resolveAuthorised(request, \"_rxresearch\", \"r\") != null;");
        // Missing or unauthorized patient still stops assembly before any data access.
        assertThat(sideMenuAssembler.indexOf("if (activeBean == null) {"))
                .isGreaterThan(sideMenuAssembler.indexOf("RxSessionBean activeBean = rxBean != null ? rxBean : allergyBean;"))
                .isLessThan(sideMenuAssembler.indexOf("CarlosRxAllergyWrite.forSidebar("));

        for (String name : new String[] {"rx/SideLinksEditFavorites2.jsp", "rx/SideLinksNoEditFavorites.jsp",
                "rx/SideLinksNoEditFavorites2.jsp"}) {
            String jsp = read(name);
            assertThat(jsp).as(name)
                    .contains("<c:if test=\"${rxSideMenu.authorized}\">")
                    .contains("<c:if test=\"${rxSideMenu.canReadAllergy}\">");
        }
        assertThat(read("rx/SideLinksEditFavorites2.jsp"))
                .contains("<c:if test=\"${rxSideMenu.canReadRx}\">")
                .contains("<c:if test=\"${rxSideMenu.canReadResearch}\">");
    }

    @Test
    @DisplayName("should keep favourite and add-favourite navigations on the window's patient")
    void shouldNamePatient_onStagingPageNavigations() throws IOException {
        String sideMenuAssembler = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxSideMenuViewModelAssembler.java"));
        assertThat(sideMenuAssembler)
                .contains("LocalAddress.of(carlosRx ? \"/carlosrx/prescribe\" : \"/rx/choosePatient\")")
                .contains(".with(\"demographicNo\", demographicNo)")
                .contains(".with(\"usefav\", true)");
        assertThat(readJs("rx/sideMenu.js")).contains("window.RxPatientContext.withPatient(target)");
        for (String jsp : new String[] {"rx/SideLinksEditFavorites2.jsp", "rx/SideLinksNoEditFavorites.jsp",
                "rx/SideLinksNoEditFavorites2.jsp"}) {
            assertThat(read(jsp)).as(jsp)
                    .contains("data-choose-favorite-base-url=\"${carlos:forHtmlAttribute(rxSideMenu.chooseFavoriteBaseUrl)}\"")
                    .contains("/js/rx/sideMenu.js");
        }
        assertThat(read("rx/SearchDrug3.jsp"))
                .contains("<carlos:script src=\"/share/javascript/rx-card-runtime.js\"")
                .contains("<carlos:script src=\"/js/rx/searchDrug.js\"");
        assertThat(readJs("rx/searchDrug.js"))
                .contains("window.location.href = window.RxPatientContext.withPatient(ctx + '/rx/choosePatient');");
        assertThat(read("../../share/javascript/rx-card-runtime.js")).contains("onFailure: reportRefusedSave");
    }

    @Test
    @DisplayName("should name the patient on every allergy-page link back to the allergy list")
    void shouldNamePatient_onAllergyBackLinks() throws IOException {
        String allergyAssembler = readFile(PRESCRIPT_WEB.resolve("RxAllergyPageViewModelAssembler.java"));
        assertThat(allergyAssembler)
                .contains("String listRoute = carlosRx ? \"/carlosrx/allergies\" : \"/rx/showAllergy\";")
                .contains("contextPath + listRoute + \"?demographicNo=\" + SafeEncode.forUriComponent(demoNo)")
                .contains("contextPath + listRoute + \"?demographicNo=\" + demoNo");

        String addReaction = read("rx/AddReaction2.jsp");
        assertThat(addReaction).as("rx/AddReaction2.jsp")
                .doesNotContain("/rx/showAllergy\">", "getContextPath() + \"/rx/showAllergy\";")
                .contains("href=\"${carlos:forHtmlAttribute(page.breadcrumbListUrl)}\"")
                .contains("data-cancel-url=\"${carlos:forHtmlAttribute(page.breadcrumbListUrl)}\"")
                .contains("data-url=\"${carlos:forHtmlAttribute(page.breadcrumbListUrl)}\"");

        String chooseAllergy = read("rx/ChooseAllergy2.jsp");
        assertThat(chooseAllergy).as("rx/ChooseAllergy2.jsp")
                .doesNotContain("/rx/showAllergy\">", "getContextPath() + \"/rx/showAllergy\";")
                .contains("href=\"${carlos:forHtmlAttribute(page.backUrl)}\"")
                .contains("data-url=\"${carlos:forHtmlAttribute(page.backUrl)}\"")
                // submitAddReaction() calls form.submit(), which the patient-context submit listener never sees.
                .contains("<input type=\"hidden\" name=\"demographicNo\" value=\"${carlos:forHtmlAttribute(page.demoNo)}\"/>");
    }

    @Test
    @DisplayName("should keep programmatic Rx navigations on the page's patient")
    void shouldNamePatient_onProgrammaticNavigations() throws IOException {
        assertThat(read("rx/WriteScript.jsp"))
                .doesNotContain("<c:redirect url=\"/rx/searchDrug\"/>")
                .contains("/rx/searchDrug?demographicNo=${carlos:forUriComponent(writeScriptView.demographicNo)}");
        String sideMenuAssembler = readFile(PRESCRIPT_PAGE_UTIL.resolve("RxSideMenuViewModelAssembler.java"));
        String favourites = read("rx/SideLinksEditFavorites2.jsp");
        // "Edit" opens the read-only ViewEditFavorites2 gate, not the POST-only favourite write (#3908).
        for (String route : new String[] {"ViewEditFavorites2", "copyFavorite"}) {
            assertThat(sideMenuAssembler).contains("LocalAddress.of(basePath + \"/" + route + "\")\n"
                    + "                .with(\"demographicNo\", demographicNo)");
        }
        assertThat(favourites).contains(
                "href=\"${carlos:forHtmlAttribute(rxSideMenu.editFavoritesUrl)}\"",
                "href=\"${carlos:forHtmlAttribute(rxSideMenu.copyFavoritesUrl)}\"");
        // An iframe src assignment is not tagged by rx-patient-context.js (medication history modal).
        assertThat(readJs("rx/searchDrug.js")).contains(
                "this.waitifrm.setAttribute('src', window.RxPatientContext.withPatient(displaySRC + '?randomId=' + encodeURIComponent(randomId)));");
    }

    @Test
    @DisplayName("legacy favorite forms submit the rendered card key instead of its movable position")
    void shouldSubmitStableKey_whenFavoritingLegacyStagedCard() throws IOException {
        assertThat(read("rx/WriteScript.jsp"))
                .contains("name=\"randomId\" value=\"\"")
                .contains("data-row-id=\"${carlos:forHtmlAttribute(rx.randomId)}\"")
                .contains("data-on-click=\"rx-write.add-favorite\"")
                .doesNotContain("addFavorite('${loopStatus.index}'");
        assertThat(readJs("rx/writeScript.js"))
                .contains("addFavorite(control.dataset.rowId, control.dataset.drugName || '');")
                .contains("values.set('randomId', randomId);");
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
