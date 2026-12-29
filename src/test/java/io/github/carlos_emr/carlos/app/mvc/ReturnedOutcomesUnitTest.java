/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The names that the page controllers return, read from their compiled code, against the outcomes they declare.
 *
 * <p>A controller that returns a name without an outcome has usually done its work already: the user gets an error
 * page for something that was saved. The servlet can only notice it when it happens; this test does so before.</p>
 *
 * <p>Both lists below must be exact, so a row also has to go when its controller no longer needs it.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Names that the page controllers return")
class ReturnedOutcomesUnitTest {

    private static final String PACKAGE = "io.github.carlos_emr.carlos.";

    /** Names that have no outcome where they are returned. The answer is the error page with status 500. */
    private static final String WITHOUT_OUTCOME = """
            # A page of CARLOS can lead here: a cancelled e-mail whose window did not close.
            email.action.EmailSendController#execute CONSULTATION, DIRECT, TICKLER

            # "error.html" is never returned, because there is always a patient object.
            prescript.pageUtil.RxChoosePatientController#choosePatient error.html
            prescript.pageUtil.RxChoosePatientController#prescribe error.html

            # The page offers "Add to Study" when it is opened with a study, and no page of CARLOS does that.
            report.pageUtil.RptDemographicReportController#execute addToStudy

            # Only a request made by hand asks this address for something that belongs to another one.
            documentManager.actions.DmsInboxManageController#execute doclabPreview
            encounter.oscarMeasurements.pageUtil.EctAddMeasurementMapController#newMeasurementMap continue
            encounter.oscarMeasurements.pageUtil.EctRemoveMeasurementMapController#removeMeasurementMap failedcheck
            fax.admin.ManageFaxesController#execute eFormError, eFormMissingContent, error, faxUncertain, preview, renderBusy
            integration.mcedt.mailbox.DownloadController#mcedtDownload cancel
            integration.mcedt.mailbox.ResourceController#openAutoUpload successUserDownload, successUserSent
            integration.mcedt.mailbox.UploadController#autoUpload addNew
            integration.mcedt.mailbox.UploadController#mcedtAddUpload addNew
            integration.mcedt.mailbox.UploadController#upload addNew
            prescript.pageUtil.RxAddFavoriteController#addFavorite2 success
            prescript.pageUtil.RxRePrescribeController#rePrescribe repcbLongTerm, represcribe
            prescript.pageUtil.RxRePrescribeController#rePrescribe2 reprint
            prescript.pageUtil.RxRePrescribeController#rxRePrescribe repcbLongTerm, represcribe
            prescript.pageUtil.RxRePrescribeController#rxRePrescribe2 reprint
            prescript.pageUtil.RxWriteScriptController#carlosrxWriteScript newRx
            prescript.pageUtil.RxWriteScriptController#rxWriteScriptPage newRx
            prescript.pageUtil.RxWriteScriptController#updateScript addAnother, newRx, refresh, viewScript
            provider.web.ProviderPropertyController#setProviderStaleDate complete, error, genHideOldEchartLinkInAppt
            provider.web.ProviderPropertyController#setTicklerPreferences gen, genAckCommentLab, genAppointmentCardPrefs, \
            genCppSingleLine, genDashboardPrefs, genDefaultDocQueue, genDisplayDocumentAs, genEDocBrowserInDocumentReport, \
            genEDocBrowserInMasterFile, genEncounterWindowSize, genHideOldEchartLinkInAppt, genHl7LabResultPrefs, \
            genLabMacroPrefs, genLabRecallPrefs, genPatientNameLength, genPreventionPrefs, genQuickChartSize, \
            genRxDefaultQuantity, genRxPageSize, genRxProfileView, genShowPatientDOB, phoneError
            report.oscarMeasurements.pageUtil.RptSelectCDMReportController#execute medicationsPrescribed
            security.MfaController#execute success

            # Never returned: the code before it has already left with another answer.
            appointment.gate.ViewAppointmentSelfPostController#appointmentaddrecordprint groupSaved, submissionRefused
            appointment.gate.ViewAppointmentSelfPostController#appointmenteditrepeatbooking groupSaved, submissionRefused
            appointment.gate.ViewAppointmentSelfPostController#appointmentrepeatbooking groupSaved, submissionRefused
            integration.oneid.web.OneIdDirectChallengeController#execute provider
            integration.oneid.web.OneIdUaoSelectController#execute provider
            prescript.pageUtil.RxAddAllergyController#addAllergy success
            prescript.pageUtil.RxAddAllergyController#addCarlosRxAllergy success
            providers.gate.ViewStoreApptInSessionController#viewStoreApptInSession success
            tickler.pageUtil.EditTicklerTextSuggestController#editTicklerTextSuggest attachmentsRefused, staleRefused
            """;

    /** Names that the code of a controller does not show, by where they come from. */
    private static final String COMPUTED_NAMES = """
            # The request parameter "chain", but only list, view and issueList_ajax: ALLOWED_CHAIN_RESULT_NAMES.
            casemgmt.web.CaseManagementEntryController#execute StringUtils.trimToNull
            # The button that was pressed on a form, or the asked print (isReadOnlySubmit): FormPrintForwardUnitTest
            # compares every one with the outcomes.
            form.FrmController#execute FrmRecord.findActionValue, HttpServletRequest.getParameter
            # Always "provider"; no other page after the sign-in is set anywhere.
            integration.oneid.web.OneIdDirectChallengeController#execute PrimarySessionCompletionOutcome.landingTarget
            integration.oneid.web.OneIdUaoSelectController#execute PrimarySessionCompletionOutcome.landingTarget
            login.Login2Action#execute PrimarySessionCompletionOutcome.landingTarget
            """;

    private static final Map<String, Set<String>> UNDECLARED = new TreeMap<>();
    private static final Map<String, Set<String>> COMPUTED = new TreeMap<>();
    private static final Map<String, Set<String>> UNUSED = new TreeMap<>();

    @BeforeAll
    static void readTheControllers() {
        ReturnedNames code = new ReturnedNames();
        for (PageRoutes.Route route : PageRoutes.all()) {
            String handler = route.controller().substring(PACKAGE.length()) + "#" + route.handler();
            if (UNDECLARED.containsKey(handler)) {
                continue;
            }
            Set<String> declared = route.outcomes().keySet();
            ReturnedNames.Found found = code.of(route.controllerType(), handler(route));
            // What a standard controller returns is the page itself, see PageRouteTableUnitTest.
            boolean standard = route.controllerType().isAnnotationPresent(Controller.class);
            Set<String> undeclared = new TreeSet<>(standard ? Set.of() : found.names());
            undeclared.removeAll(declared);
            undeclared.removeIf(name -> name.equals(PageRoute.HANDLED) || name.startsWith(PageRoute.REDIRECT));
            UNDECLARED.put(handler, undeclared);
            COMPUTED.put(handler, found.computed());
            Set<String> unused = new TreeSet<>(found.computed().isEmpty() ? declared : Set.of());
            unused.removeAll(found.names());
            unused.removeIf(name -> name.equals(PageSupport.INPUT) || route.flags().contains("on-failure:" + name));
            UNUSED.put(handler, unused);
        }
    }

    private static Method handler(PageRoutes.Route route) {
        List<Method> found = Arrays.stream(route.controllerType().getMethods())
                .filter(method -> method.getName().equals(route.handler()) && !method.isBridge()
                        && AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)).toList();
        assertThat(found).as(route.toString()).hasSize(1);
        return found.getFirst();
    }

    @Test
    void shouldHaveAnOutcome_forEveryNameAControllerReturns() {
        assertThat(rows(UNDECLARED)).containsExactlyInAnyOrderElementsOf(rows(WITHOUT_OUTCOME));
    }

    @Test
    void shouldShowInTheCode_whichNamesAControllerReturns() {
        assertThat(rows(COMPUTED)).containsExactlyInAnyOrderElementsOf(rows(COMPUTED_NAMES));
    }

    /** Except {@code input}, which the servlet itself uses for a value that cannot be read. */
    @Test
    void shouldReturnEveryName_thatAControllerDeclares() {
        assertThat(rows(UNUSED)).isEmpty();
    }

    @Test
    void shouldFindEveryName_whateverWayItTakes() throws Exception {
        ReturnedNames.Found found = new ReturnedNames().of(Ways.class,
                Ways.class.getDeclaredMethod("go", int.class, String.class, String.class));

        assertThat(found.names()).containsExactlyInAnyOrder("changed", "constant", "left", "right", "one", "two", "given",
                "of the class itself", "in a lambda", "in a table", "SMALL", "LARGE", "redirect:/x?id=*", "none",
                "redirect:/first", "redirect:/second?a=b", "redirect:/third", "redirect:*", "/fourth");
        assertThat(found.computed()).containsExactly("String.trim");
    }

    private static List<String> rows(Map<String, Set<String>> found) {
        return found.entrySet().stream().filter(row -> !row.getValue().isEmpty())
                .map(row -> row.getKey() + " " + String.join(", ", row.getValue())).toList();
    }

    private static List<String> rows(String written) {
        return written.lines().filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
    }

    private enum Size { SMALL, LARGE }

    private abstract static class Way {

        abstract String own();

        String through(String name) {
            return name == null ? own() : name;
        }
    }

    /** The ways in which a controller arrives at a name: a variable, another method, a lambda, a table and so on. */
    private static final class Ways extends Way {

        private static final String CONSTANT = "constant";
        private static final Map<Integer, Supplier<String>> TABLE = Map.of(1, () -> "in a table");

        String go(int way, String parameter, String request) {
            if (request == null) {
                request = "changed";
                return request;
            }
            String name = CONSTANT;
            if (way > 10) {
                name = way > 11 ? "left" : "right";
            }
            return switch (way) {
                case 1 -> way > request.length() ? "one" : "two";
                case 2 -> through("given");
                case 3 -> Objects.requireNonNullElseGet(null, () -> "in a lambda");
                case 4 -> TABLE.get(way).get();
                case 5 -> Size.values()[way].name();
                case 6 -> "redirect:/x?id=" + parameter;
                case 7 -> null;
                case 8 -> request.trim();
                case 9 -> "redirect:" + LocalAddress.of("/first").with("id", parameter).withOptional("more", request);
                case 10 -> "redirect:" + LocalAddress.of(way > 11 ? "/first" : "/second?a=b");
                case 11 -> "redirect:" + address(way);
                case 12 -> LocalAddress.of("/fourth").with("id", way).toString();
                default -> name;
            };
        }

        private static LocalAddress address(int way) {
            return LocalAddress.of(way > 11 ? "/third" : String.valueOf(way)).with("id", way);
        }

        @Override
        String own() {
            return "of the class itself";
        }
    }
}
