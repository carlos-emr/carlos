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
            # A page of CARLOS can lead here: a cancelled e-mail whose window did not close, an incomplete form.
            email.action.EmailSend2Action#execute CONSULTATION, DIRECT, TICKLER
            encounter.immunization.config.pageUtil.EctImmCreateImmunizationSetInit2Action#execute input

            # The session ends while the request is being answered.
            billings.ca.bc.pageUtil.BillingAddCode2Action#execute Logout
            billings.ca.bc.pageUtil.BillingEditCode2Action#execute Logout
            billings.ca.bc.pageUtil.BillingReProcessBill2Action#execute Logout
            billings.ca.bc.pageUtil.WCBAction22Action#execute Logout
            billings.ca.bc.quickbilling.QuickBillingBC2Action#execute Logout
            billings.ca.bc.quickbilling.QuickBillingBCSave2Action#execute Logout
            prevention.pageUtil.AddPrevention2Action#execute Logout
            # The same. "error.html" is never returned, because there is always a patient object.
            prescript.pageUtil.RxChoosePatient2Action#choosePatient Logout, error.html
            prescript.pageUtil.RxChoosePatient2Action#prescribe Logout, error.html

            # The page offers "Add to Study" when it is opened with a study, and no page of CARLOS does that.
            report.pageUtil.RptDemographicReport2Action#execute addToStudy

            # Only a request made by hand asks this address for something that belongs to another one.
            documentManager.actions.DmsInboxManage2Action#execute doclabPreview
            encounter.oscarMeasurements.pageUtil.EctAddMeasurementMap2Action#newMeasurementMap continue
            encounter.oscarMeasurements.pageUtil.EctRemoveMeasurementMap2Action#removeMeasurementMap failedcheck
            fax.admin.ManageFaxes2Action#execute eFormError, eFormMissingContent, error, faxUncertain, preview, renderBusy
            integration.mcedt.mailbox.Download2Action#mcedtDownload cancel
            integration.mcedt.mailbox.Resource2Action#openAutoUpload successUserDownload, successUserSent
            integration.mcedt.mailbox.Upload2Action#autoUpload addNew
            integration.mcedt.mailbox.Upload2Action#mcedtAddUpload addNew
            integration.mcedt.mailbox.Upload2Action#upload addNew
            prescript.pageUtil.RxAddFavorite2Action#addFavorite2 success
            prescript.pageUtil.RxRePrescribe2Action#rePrescribe repcbLongTerm, represcribe
            prescript.pageUtil.RxRePrescribe2Action#rePrescribe2 reprint
            prescript.pageUtil.RxRePrescribe2Action#rxRePrescribe repcbLongTerm, represcribe
            prescript.pageUtil.RxRePrescribe2Action#rxRePrescribe2 reprint
            prescript.pageUtil.RxWriteScript2Action#carlosrxWriteScript newRx
            prescript.pageUtil.RxWriteScript2Action#rxWriteScriptPage newRx
            prescript.pageUtil.RxWriteScript2Action#updateScript addAnother, newRx, refresh, viewScript
            provider.web.ProviderProperty2Action#setProviderStaleDate complete, error, genHideOldEchartLinkInAppt
            provider.web.ProviderProperty2Action#setTicklerPreferences gen, genAckCommentLab, genAppointmentCardPrefs, \
            genCppSingleLine, genDashboardPrefs, genDefaultDocQueue, genDisplayDocumentAs, genEDocBrowserInDocumentReport, \
            genEDocBrowserInMasterFile, genEncounterWindowSize, genHideOldEchartLinkInAppt, genHl7LabResultPrefs, \
            genLabMacroPrefs, genLabRecallPrefs, genPatientNameLength, genPreventionPrefs, genQuickChartSize, \
            genRxDefaultQuantity, genRxPageSize, genRxProfileView, genShowPatientDOB, phoneError
            report.oscarMeasurements.pageUtil.RptSelectCDMReport2Action#execute medicationsPrescribed
            security.MfaActions2Action#execute success

            # Never returned: the code before it has already left with another answer.
            appointment.gate.ViewAppointmentSelfPost2Action#appointmentaddrecordprint groupSaved, submissionRefused
            appointment.gate.ViewAppointmentSelfPost2Action#appointmenteditrepeatbooking groupSaved, submissionRefused
            appointment.gate.ViewAppointmentSelfPost2Action#appointmentrepeatbooking groupSaved, submissionRefused
            integration.oneid.web.OneIdDirectChallenge2Action#execute provider
            integration.oneid.web.OneIdUaoSelect2Action#execute provider
            prescript.pageUtil.RxAddAllergy2Action#addAllergy success
            prescript.pageUtil.RxAddAllergy2Action#addCarlosRxAllergy success
            providers.gate.ViewStoreApptInSession2Action#viewStoreApptInSession success
            providers.pageUtil.ProEditSignature2Action#execute eject
            tickler.pageUtil.EditTicklerTextSuggest2Action#editTicklerTextSuggest attachmentsRefused, staleRefused
            """;

    /** Names that the code of a controller does not show, by where they come from. */
    private static final String COMPUTED_NAMES = """
            # The request parameter "chain", but only list, view and issueList_ajax: ALLOWED_CHAIN_RESULT_NAMES.
            casemgmt.web.CaseManagementEntry2Action#execute StringUtils.trimToNull
            # The button that was pressed on a form, or the asked print (isReadOnlySubmit): FormPrintForwardUnitTest
            # compares every one with the outcomes.
            form.Frm2Action#execute FrmRecord.findActionValue, HttpServletRequest.getParameter
            # Always "provider"; no other page after the sign-in is set anywhere.
            integration.oneid.web.OneIdDirectChallenge2Action#execute PrimarySessionCompletionOutcome.landingTarget
            integration.oneid.web.OneIdUaoSelect2Action#execute PrimarySessionCompletionOutcome.landingTarget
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
            Set<String> undeclared = new TreeSet<>(found.names());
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
        return Arrays.stream(route.controllerType().getMethods())
                .filter(method -> method.getName().equals(route.handler()) && !method.isBridge()).findFirst().orElseThrow();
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
                "of the class itself", "in a lambda", "in a table", "SMALL", "LARGE", "redirect:/x?id=*", "none");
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
                default -> name;
            };
        }

        @Override
        String own() {
            return "of the class itself";
        }
    }
}
