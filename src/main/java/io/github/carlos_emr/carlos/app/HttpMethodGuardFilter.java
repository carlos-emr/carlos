/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.github.carlos_emr.carlos.utility.LogSafe;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import io.github.carlos_emr.carlos.flowsheet.Flowsheet2Action;
import org.apache.tomcat.util.http.InvalidParameterException;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Blocks HTTP GET requests on mutator endpoints (actions and JSPs that perform state changes).
 *
 * <p>This filter enforces the principle that state-changing operations must use POST (or other
 * non-GET methods). Combined with CSRFGuard 4.5 (which validates tokens on POST/PUT/DELETE/PATCH),
 * this prevents attackers from triggering mutations via crafted GET URLs that bypass CSRF
 * protection.</p>
 *
 * <h3>Detection Strategy</h3>
 * <ul>
 *   <li><strong>Action URLs</strong>: Action name is extracted from the URL and checked against
 *       mutator prefixes (Add, Delete, Save, Submit, Create, etc.). The {@code method} request
 *       parameter is also checked for mutator values (save, delete, update, etc.) to catch
 *       mixed-method actions that route via parameter. A compound value counts as the verb it
 *       starts with ({@code saveRxPageSize}, {@code delete_team}, {@code updateCategory}).</li>
 *   <li><strong>Other dispatch parameters</strong>: a few routes choose their write from a
 *       parameter other than {@code method} ({@code buttonUpdate}, {@code delete},
 *       {@code forward}); {@link #MUTATION_INTENT_PARAMS_BY_ROUTE} lists them per route.</li>
 *   <li><strong>.jsp pages</strong>: The JSP filename is checked against an explicit set of
 *       known mutator JSPs identified by auditing form POST targets in the codebase.</li>
 * </ul>
 *
 * <h3>Configuration</h3>
 * <p>Supports an {@code allowList} init-param (comma-separated) for action names or JSP paths
 * that have mutator-sounding names but legitimately need GET access.</p>
 *
 * <p>Must be mapped <strong>after CSRFGuard but before Struts</strong> in the filter chain.</p>
 *
 * <p>This filter is defence in depth. It cannot see a write that a route takes from a parameter it
 * does not know, so every mutator {@code *2Action} must also refuse GET and HEAD itself, as
 * {@code MutatorActionGetRejectionContractUnitTest} requires.</p>
 *
 * @since 2026-03-13
 */
public class HttpMethodGuardFilter implements Filter {

    private static final Logger LOGGER = LoggerFactory.getLogger(HttpMethodGuardFilter.class);
    private static final Pattern PATH_PARAM_PATTERN = Pattern.compile(";[^/]*");
    private static final Pattern REPEATED_SLASH_PATTERN = Pattern.compile("/+");

    /**
     * Action name prefixes that indicate mutator operations (case-insensitive).
     * "Edit" and "Update" are intentionally excluded — they commonly load forms via GET,
     * and their actual save operations go through separate Save/Add actions or use
     * {@code ?method=save} (which IS caught by {@link #MUTATOR_METHOD_PARAMS}).
     *
     * <p>Includes abbreviated forms: "del" (for delGroup, DelService) and
     * "rem" (for remFromGroup) which are used in some struts action names.</p>
     */
    private static final Set<String> MUTATOR_ACTION_PREFIXES = Set.of(
            "add", "delete", "del",
            "remove", "rem",
            "save", "submit", "create",
            "assign", "complete", "process", "archive",
            "merge", "transfer", "approve", "reject", "toggle",
            "cancel", "close", "resubmit"
    );

    /**
     * Specific action names (lowercased) that are known mutators but whose URL names
     * do not match any prefix in {@link #MUTATOR_ACTION_PREFIXES}. These are struts
     * action mappings where the URL name differs significantly from the class name.
     *
     * <p>Identified by auditing struts.xml for class names like Save*, Delete*, Add*
     * mapped to non-matching URL action names.</p>
     */
    private static final Set<String> MUTATOR_ACTION_NAMES = Set.of(
            "editform",               // HtmlEdit2Action saves eForm templates; its view is efmformmanageredit.
            "billingaddcode",         // BillingAddCode2Action (starts with "billing", not "add")
            // reprocessBill (BC) is dual-purpose too: GET opens Bill Status or a bill's adjust page,
            // which is how every menu, list and Edit link reaches them. BillingReProcessBill2Action
            // answers 405 to any non-POST request that carries a save parameter (billCheck or billingmasterNo),
            // so a filter-level block would only break those links (#4343).
            // moveMOHFiles is dual-purpose: GET renders the file listing,
            // POST archives selected files. The action self-gates POST when
            // the `mohFile` mutation-intent parameter is present, so we don't
            // need the filter-level block; including it here would 405 the
            // legitimate render path.
            "documenterrorreportupload", // MOH report upload/import/apply endpoint; action also gates mutating prefixes
            "newmeasurementmap",      // EctAddMeasurementMap2Action
            "remapmeasurementmap",    // EctRemoveMeasurementMap2Action
            // The SetupAddMeasurement{Type,Group} and SetupAddMeasuringInstruction routes are NOT
            // listed: they only load lists and render the Add form, and the Customize Measurements
            // links (and the group-definition continuation) open them by GET. Listing them made
            // every one of those forms answer 405 (#3335). Their writes go to AddMeasurementType,
            // AddMeasuringInstruction and AddMeasurementGroup, which the "add" prefix still blocks.
            "rbtaddtogroup",          // RBTAddToGroup2Action (starts with "rbt", not "add")
            "reportreassign",         // ReportReassign2Action (reassigns lab reports to other providers)
            "forward",                // ReportReassign2Action (lab/MDS forwarding — same mutator class, 4 URLs)
            "rxinteractionwarninglevel",
            "demographicextservice",
            "redisplaymessages",
            "enableconrequestresponse",
            "updateservicespecialists",
            "updateinstitutiondepartment",
            "uploadhtml",
            "imageupload",
            "restoreeform",
            "unremoveeform",
            "mergerecords",
            "unlinkdemographic",
            "clientimage",
            "seteligibility",
            // Ontario invoice prints (#7154 F8): every print appends a "Printed" note to the bill's
            // comment, so a link, prefetch or crawler GET must not reach them. BillingInvoice2Action
            // refuses non-POST itself as well.
            "billinginvoiceprint",
            "billinginvoicelistprint",
            "billinginvoice",
            // OntarioMD HRM v4.3 POST-only mutators whose names do not start with a generic verb prefix.
            "fetchreports",
            "triggerhrmpoll",
            "acknowledgehrmalert"
    );

    /**
     * Values of the {@code method} request parameter that indicate mutator operations.
     * This catches mixed-method actions (e.g., SystemMessage2Action) where
     * {@code ?method=save} routes to a save method within a read/write action. A value that
     * starts with one of these counts too ({@code saveRxPageSize}); see {@link #isMutatorMethod}.
     *
     * <p>Note: "add" is intentionally excluded. Many actions use {@code method=add} to
     * load an "add new" form (e.g., FacilityManager?method=add), not to perform a
     * mutation. The actual save goes through a separate POST. Actions named "Add*"
     * are still caught by {@link #MUTATOR_ACTION_PREFIXES}.</p>
     */
    private static final Set<String> MUTATOR_METHOD_PARAMS = Set.of(
            "save", "delete", "update", "create", "remove",
            "submit", "merge", "archive", "assign", "transfer",
            "approve", "reject", "toggle", "complete", "process",
            "cancel", "close",
            // report/DxresearchReport?method=editDesc rewrites a coding system's shared code
            // description; "edit" itself cannot be listed, since method=edit opens many forms (#3394).
            "editdesc",
            // MfaActions2Action dispatches its privileged MFA-secret reset via ?method=resetMfa;
            // classify it as a mutation so GET/HEAD are rejected before the action runs.
            "makeissue", "issueadd", "issuedelete", "issuechange",
            "submitchangediagnosis", "ajaxchangediagnosis",
            "resetmfa",
            // Clinic Messages & Clinical Programs write dispatches whose names do not match a general mutation verb.
            "expire",
            "enroll", "hold", "resume", "decline", "withdraw",
            "deactivate", "activate", "addstaff", "removestaff", "refer"
    );

    /**
     * Routes that pick their write from a request parameter other than {@code method}: the route path
     * (context path stripped) mapped to the parameters whose presence, with any value, means the
     * request writes (issue #3394). Both are spelled as the action and its JSP spell them; the filter
     * matches them case-insensitively.
     *
     * <p>Neither the route name nor {@code method} gives these writes away, so without this table the
     * filter passed a GET straight through. Each action also refuses such a GET itself, and
     * {@code MutatorActionGetRejectionContractUnitTest} drives every entry here against its action to
     * prove it; this table is the backstop.</p>
     *
     * <p>A route belongs here only when its read paths never carry one of the listed parameters, so a
     * bare GET (opening the page, filtering a list) still passes.</p>
     */
    public static final Map<String, Set<String>> MUTATION_INTENT_PARAMS_BY_ROUTE = Map.ofEntries(
            Map.entry("/rx/favoriteGroups", Set.of("command")),
            Map.entry("/carlosrx/favoriteGroups", Set.of("command")),
            // providerPrivilege.jsp: submit=Add|Delete writes a privilege row, buttonUpdate merges one.
            Map.entry("/admin/ProviderPrivilege", Set.of("submit", "buttonUpdate")),
            // providerRole.jsp: submit (a localized Add or Delete), buttonUpdate and
            // buttonSetPrimaryRole each change a provider's role.
            Map.entry("/admin/ProviderRole", Set.of("submit", "buttonUpdate", "buttonSetPrimaryRole")),
            // ViewMessage.jsp's Delete button; reply, replyAll and forward only open the compose page.
            Map.entry("/messenger/HandleMessages", Set.of("delete")),
            Map.entry("/messenger/DisplayMessages", Set.of("btnDelete", "btnRead", "btnUnread")),
            // Select Forms: forward=add|delete|up|down reorders the encounter form list (#3377).
            Map.entry("/form/select", Set.of("forward")),
            // Generate Teleplan File: providers (the Create Report form's physician) writes an MSP batch; the menu
            // item and the year archive links open the page without it (#4439 D3).
            Map.entry("/billing/CA/BC/GenerateTeleplanFile", Set.of("providers")),
            // Key Manager Create Key: createKey.jsp creates a key pair for any request that names a
            // service; the Create New Key button opens the form without it (#6321).
            Map.entry("/admin/ViewKeygenCreateKey", Set.of("name")),
            // Ontario ONE ID dual-method GET/POST flows: bare GET renders the read-only form, while
            // write-intent submission parameters MUST be refused on GET/HEAD at both filter and action.
            Map.entry("/oneId/linkConfirm", Set.of("decision")),
            Map.entry("/oneId/directChallenge", Set.of("localPassword", "newPassword", "pin", "mfaCode", "auaAccepted")),
            Map.entry("/oneId/uaoSelect", Set.of("selectedUaoUpi")),
            // Dashboard administration renders on GET; operation is present only on its mutation forms.
            Map.entry("/web/dashboard/admin/DashboardManager", Set.of("operation")),
            Map.entry("/RunClinicalReport", Set.of("numerator", "denominator",
                    "numerator0", "numerator1", "numerator2", "numerator3", "numerator4", "numerator5",
                    "numerator6", "numerator7", "numerator8", "numerator9", "numerator10")),
            Map.entry("/oscarMDS/ForwardingRules", Set.of("operation")),
            Map.entry("/admin/ForwardingRules", Set.of("operation")),
            Map.entry("/EditAddress", Set.of("address", "city", "province", "postal")),
            // Provider preference editors: a bare GET opens the editor, the value saves it (#7110).
            Map.entry("/EditFaxNum", Set.of("faxNumber")),
            Map.entry("/setProviderColour", Set.of("colour")),
            Map.entry("/admin/UpdateDemographicProvider", Set.of("update")),
            Map.entry("/encounter/EditSpecialists", Set.of("delete")),
            Map.entry("/encounter/EditInstitutions", Set.of("delete")),
            Map.entry("/encounter/EditDepartments", Set.of("delete")),
            Map.entry("/report/ViewReportFormConfig", Set.of("submit")),
            Map.entry("/report/ViewReportFormDemoConfig", Set.of("submit")),
            Map.entry("/report/ViewReportFormCaption", Set.of("submit")),
            Map.entry("/report/ViewReportFormOrder", Set.of("submit")),
            Map.entry("/report/ViewReportFormRecord", Set.of("submit"))
    );

    /** Action routes whose write methods are identified by their exact dispatch values. */
    public static final Map<String, Set<String>> MUTATOR_METHOD_VALUES_BY_ROUTE = Map.of(
            "/admin/Flowsheet", Flowsheet2Action.MUTATING_METHODS,
            "/lookupListManagerAction", Set.of("order", "add", "remove"),
            "/eform/manageEForm", Set.of("importEForm")
    );

    private static final Map<String, Set<String>> MUTATOR_METHOD_LOOKUP =
            lowerCaseRouteLookup(MUTATOR_METHOD_VALUES_BY_ROUTE);

    /** {@link #MUTATION_INTENT_PARAMS_BY_ROUTE} with every path and name lowercased, for lookup. */
    private static final Map<String, Set<String>> MUTATION_INTENT_LOOKUP =
            lowerCaseRouteLookup(MUTATION_INTENT_PARAMS_BY_ROUTE);

    private static Map<String, Set<String>> lowerCaseRouteLookup(Map<String, Set<String>> routes) {
        return routes.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(
                        entry -> entry.getKey().toLowerCase(Locale.ROOT),
                        entry -> entry.getValue().stream()
                                .map(value -> value.toLowerCase(Locale.ROOT))
                                .collect(Collectors.toUnmodifiableSet())));
    }

    /**
     * Action names (lowercased) that match mutator prefixes but are actually read-only
     * operations that legitimately use GET. For example, {@code createBillingReportAction}
     * generates PDF/CSV file downloads (read-only) despite starting with "create".
     */
    private static final Set<String> READ_ONLY_ACTION_NAMES = Set.of(
            "createbillingreportaction",  // PDF/CSV download — GET is correct for file downloads
            "createdate",                 // ScheduleCreateDate2Action (schedule bulk-date editor):
                                          // GET serves month-navigation reloads (bFirstDisp=0);
                                          // ScheduleCreateDate2Action.execute() enforces POST for
                                          // real mutations (bFirstDisp null or "1") internally.
                                          // Pre-migration, the JSP form (schedulecreatedate.jsp)
                                          // was handled under DUAL_PURPOSE_JSP_NAMES where GET was
                                          // permitted because nav links omit the mutator parameters
                                          // (dboperation/submit/submitFrm/formAction). The
                                          // action name 'createdate' matches the unconditional
                                          // "create" mutator prefix, so we exempt it here and rely
                                          // on the action's own POST check for mutations.
            "addappointment",            // ViewAppointmentWrite2Action — view gate that loads the
                                          // add-appointment form. The name starts with "add" so it
                                          // matches MUTATOR_ACTION_PREFIXES, but the action itself
                                          // only renders a JSP — the actual write goes through
                                          // appointment/AddRecord (which IS a POST-only mutator).
            "addmeasurementmap",         // EctAddMeasurementMap2Action (Customize Measurements ▸ Add
                                          // Measurement Mapping, #3335): GET with no code to map
                                          // renders the mapping form and its Search; the action
                                          // answers 405 to any non-POST that names both an
                                          // identifier and a loinc_code (a write). NewMeasurementMap,
                                          // the same class's POST-only route, stays listed above.
            "removemeasurementmap",      // EctRemoveMeasurementMap2Action (Remove/Remap Measurement
                                          // Mapping, #3335): GET with no row id renders the table
                                          // and its Search; the action answers 405 to any non-POST
                                          // that names an id (a removal or remap).
            "addrhinjection",            // form/addRhInjection, the RH form's injection editor
                                          // (#4992): a ViewForm2Action wildcard view that only
                                          // renders addRhInjection.jsp. The injection itself is
                                          // stored by its form's POST to prevention/AddPrevention.
            "addrelation"                // AddDemographicRelationship2Action (demographic "Add
                                          // Relation" popup, edit-view.jsp): GET with only `demo`
                                          // renders the contact-search form (AddAlternateContact.jsp).
                                          // The actual relationship persist only fires when
                                          // linkingDemo+relation are present, and the action itself
                                          // rejects that case with 405 unless the request is POST —
                                          // see AddDemographicRelationship2Action.execute().
    );

    /**
     * JSP filenames (without path, lowercased) that are POST-only mutator targets.
     * GET requests to these JSPs are always blocked — they have no form display
     * function and should never be accessed directly via GET.
     *
     * <p>Some entries are retained for defense-in-depth even though the
     * underlying JSPs have been migrated behind {@code /WEB-INF/jsp/}: filename
     * matching still protects against any future misconfiguration that exposes
     * a JSP with one of these names at a public path. Schedule-specific
     * entries that the reviewer flagged as WEB-INF-gated have been removed.</p>
     */
    private static final Set<String> PURE_MUTATOR_JSP_NAMES = Set.of(
            // Admin mutators (POST-only handlers)
            "securityaddsecurity.jsp",
            "securitydelete.jsp",
            "securityupdate.jsp",
            "provideraddarecord.jsp",
            "providerupdate.jsp",
            "providerupdatepreference.jsp",
            "fixrolesonnotes.jsp",
            "lotnraddrecord.jsp",
            "lotnrdeleterecord.jsp",
            "manageflowsheetsupload.jsp",
            "dbmanageprovider.jsp",
            "adminsavemygroup.jsp",
            // Demographic mutators
            "demographicaddarecord.jsp",
            // Billing mutators (POST-only)
            "billingonsave.jsp",
            "billingshortcutpg2.jsp",
            "billingreportcontrol.jsp",
            "gensimulation.jsp",
            "deleteprivatecode.jsp",
            "deleteservices.jsp",
            "ongenreport.jsp",
            // Messenger mutators
            "postitems.jsp",
            "adjustattachments.jsp",
            // Encounter mutators
            "measurementgroupdscomplete.jsp",
            // Tickler mutators (POST-only)
            "dbticklerdemomain.jsp",
            "dbticklermain.jsp",
            "dbtickleradd.jsp",
            // Lab mutators (POST-only)
            "createlabtest.jsp",
            // Other POST-only mutators
            "groupnoteselectaction.jsp",
            "preference_action.jsp",
            "providersavedemographicaccessory.jsp",
            "formsaveandexit.jsp",
            "add2waitinglist.jsp",
            "removefromwaitinglist.jsp",
            "adddemotopatientset.jsp",
            "providerpreferencequicklinksaction.jsp",
            "dbmanagebillingform_add.jsp"
    );

    /**
     * JSP filenames (without path, lowercased) that are dual-purpose: they display a form
     * on GET and process mutations on POST. GET is only blocked when a mutator parameter
     * (dboperation, submit, submitFrm, formAction) is present — which indicates an attempt
     * to trigger a mutation via GET instead of POST.
     *
     * <p>Common mutator parameter patterns in these JSPs:</p>
     * <ul>
     *   <li>{@code dboperation=Save|Delete} — schedule, admin template, billing settings</li>
     *   <li>{@code submit=Add|Delete|Save} — provider privilege/role, billing, antenatal</li>
     *   <li>{@code submitFrm=Save|Add Service Code} — billing service codes</li>
     *   <li>{@code formAction=update|custom} — prevention manager</li>
     * </ul>
     *
     * <p>Schedule-specific entries that the reviewer flagged as WEB-INF-gated
     * have been removed; other entries are retained for defense-in-depth.</p>
     */
    private static final Set<String> DUAL_PURPOSE_JSP_NAMES = Set.of(
            // Admin forms (GET loads form, POST saves)
            "provideraddrole.jsp",
            "resourcebaseurl.jsp",
            "unlock.jsp",
            "providerprivilege.jsp",
            "providerrole.jsp",
            "providertemplate.jsp",
            "billingsettings.jsp",
            "demographicmergerecord.jsp",
            // Billing forms
            "billingcorrection.jsp",
            "billingcorrectionsubmit.jsp",
            "billingonfavourite.jsp",
            "addeditservicecode.jsp",
            "onaddedit3rdaddr.jsp",
            "settlebg.jsp",
            "billingdeletenoappt.jsp",
            "billingdeletewithbillno.jsp",
            "billingdeletewithoutno.jsp",
            "billingondisplay.jsp",
            "billingoneditprivatecode.jsp",
            // Prevention forms
            "preventionmanager.jsp",
            "preventionlistmanager.jsp",
            // Lab forms
            "createlab.jsp",
            // Decision support forms
            "checklistedit.jsp",
            "riskedit.jsp",
            // Other dual-purpose forms
            "patientlettermanager.jsp",
            "managepharmacy.jsp",
            "uploadmultidocument.jsp",
            "antenatalplanner.jsp",
            "setprovideravailability.jsp"
    );

    /**
     * Non-Struts extensionless endpoints that are served by servlets or other infrastructure.
     * These paths must not be treated as Struts action names when the filter is mapped to
     * {@code /*} for extensionless action support.
     */
    static final Set<String> NON_STRUTS_PREFIXES = Set.of(
            "/ws/",
            "/servlet/",
            "/csrfguard",
            "/monitoring",
            "/loginResource/",
            "/patientlistbyappt",
            "/imageRenderingServlet",
            "/contentRenderingServlet/",
            "/download",
            "/report/reportDownload",
            "/form/createpdf",
            "/form/createcustomedpdf",
            "/carlosrx/createcustomedpdf",
            "/eform/createpdf",
            "/EFormViewForPdfGenerationServlet",
            "/EFormSignatureViewForPdfGenerationServlet",
            "/EFormImageViewForPdfGenerationServlet",
            "/EFormApCacheForPdfGenerationServlet"
    );

    private static final Set<String> NON_STRUTS_PREFIXES_LOWER = NON_STRUTS_PREFIXES.stream()
            .map(prefix -> prefix.toLowerCase(Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());

    /**
     * Normalized lowercased paths for dedicated POST-only slash-named mutators whose names
     * do not carry a standard mutator prefix.
     */
    private static final Set<String> POST_ONLY_MUTATOR_PATHS = Set.of(
            "/oneid/login",
            "/oneid/connect",
            "/oneid/linkstart",
            "/oneid/disconnect",
            "/oneid/unlink",
            "/oneid/backchannellogout",
            // Answer read methods consistently before the optional CARLOS Rx
            // workspace checks the provider's preference and wraps the session.
            "/carlosrx/clearpending",
            "/carlosrx/usefavorite",
            "/carlosrx/updatefavorite",
            "/carlosrx/updatefavorite2",
            "/carlosrx/hidecpp",
            "/carlosrx/reorderdrug",
            "/carlosrx/choosedrug",
            "/carlosrx/writetoencounter",
            // DHDR (issue #3983): each logs a transaction, prints a patient's history or
            // saves a preference, and none of their names starts with a mutator prefix.
            "/dhdr/search",
            "/dhdr/print",
            "/dhdr/searchdefault",
            // DHDR consent override: the first four record a decision, an attempt or an
            // outcome and may send context messages to the province; the session check
            // writes nothing but is POST only so that all five share one request form.
            "/dhdr/consentdecision",
            "/dhdr/consentcontext",
            "/dhdr/viewletattempt",
            "/dhdr/viewletoutcome",
            "/dhdr/consentsession",
            // DHDR administration: saving the settings.
            "/admin/dhdr/settings/save",
            // OntarioMD OLIS v4.4 POST-only clinician and admin mutators.
            "/olis/query",
            "/olis/import",
            "/olis/consentdecision",
            "/olis/consentcontext",
            "/olis/viewletattempt",
            "/olis/viewletoutcome",
            "/admin/olis/settings/save",
            "/admin/olis/pollnow",
            "/admin/olis/nomenclature/upload",
            // Ontario SMART-on-FHIR & eReferral/eConsult POST-only clinician and admin mutators.
            "/ereferral/sendmessage",
            "/ereferral/revokerequest",
            "/ereferral/reconcilecorrection",
            "/ereferral/converttoreferral",
            "/admin/ereferral/savesettings",
            "/admin/ereferral/requeuemessage",
            "/admin/smart/saveclient",
            "/admin/smart/rotatekey",
            "/admin/olis/alert/acknowledge",
            "/smart/launch",
            "/admin/smart/saveconfig",
            "/admin/smart/withdrawkey",
            "/admin/smart/setclientenabled",
            "/admin/smart/revokegrants"
    );

    /**
     * Request parameter names that indicate a mutation action in dual-purpose JSPs.
     * If any of these parameters are present on a GET request to a dual-purpose JSP,
     * the request is blocked. These parameters are only sent by form POST submissions,
     * so their presence on GET indicates a CSRF or manipulation attempt.
     */
    private static final Set<String> JSP_MUTATOR_PARAMS = Set.of(
            "dboperation", "submit", "submitfrm", "formaction"
    );

    private Set<String> allowList = Collections.emptySet();

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        String allowListParam = filterConfig.getInitParameter("allowList");
        if (allowListParam != null && !allowListParam.isBlank()) {
            allowList = Arrays.stream(allowListParam.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(s -> s.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toUnmodifiableSet());
            LOGGER.info("HttpMethodGuardFilter initialized with allow-list: {}", allowList);
        } else {
            LOGGER.info("HttpMethodGuardFilter initialized (no allow-list configured)");
        }
    }

    /**
     * Checks GET requests against mutator detection rules and blocks with 405 if matched.
     *
     * @param request  the servlet request
     * @param response the servlet response
     * @param chain    the filter chain
     * @throws IOException      if an I/O error occurs
     * @throws ServletException if a servlet error occurs
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        // Only inspect GET and HEAD requests — all other methods pass through.
        // HEAD is semantically identical to GET (RFC 7231 §4.3.2) and must be blocked
        // on mutator endpoints for the same reason as GET.
        String method = httpRequest.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            chain.doFilter(request, response);
            return;
        }

        // Judge the path the container mapped and Struts dispatches, not the raw URI.
        // getRequestURI() is NOT decoded: Tomcat keeps %61ddTickler, %2e%2e and ;params as sent,
        // while it maps, and Struts (7.4 and 7.5 alike) selects the action from, the decoded,
        // normalised servlet path. Matching the raw URI let GET /tickler/%61ddTickler pass as an unknown
        // path and run addTickler. ContainerRequestPath gives the path that will actually run.
        // - Reject null bytes (path traversal attack vector) in either form
        // - normalizePath stays as defence in depth (dot segments, repeated slashes, ;params)
        String uri = httpRequest.getRequestURI();
        String path = ContainerRequestPath.of(httpRequest);
        if ((uri != null && uri.indexOf('\0') >= 0) || path.indexOf('\0') >= 0) {
            LOGGER.warn("Blocked request with null byte in URI: {} (remote: {})",
                    LogSafe.sanitize(String.valueOf(uri).replace('\0', '?')), LogSafe.sanitize(httpRequest.getRemoteAddr()));
            ((HttpServletResponse) response).sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid request URI");
            return;
        }
        path = normalizePath(path);

        boolean mutator;
        try {
            mutator = path.endsWith(".jsp")
                    ? isMutatorJsp(path, httpRequest)
                    : isActionPath(path) && isMutatorAction(path, httpRequest);
        } catch (InvalidParameterException malformed) {
            // Judging the route reads the request's parameters, and the container refuses to
            // decode a stray "%". The request is answered here; nothing downstream runs (#6991).
            MalformedRequestParameters.refuse(malformed, httpRequest, httpResponse);
            return;
        }
        if (mutator) {
            blockRequest(httpRequest, httpResponse, path);
            return;
        }

        chain.doFilter(request, response);
    }

    /**
     * Determines if an action URL targets a mutator action.
     *
     * <p>Checks the action name against mutator prefixes and the {@code method}
     * request parameter against mutator method values.</p>
     *
     * @param path    the request path (without context path), e.g. {@code /tickler/addTickler}
     * @param request the HTTP request (for parameter access)
     * @return {@code true} if this is a mutator action on GET
     */
    private boolean isMutatorAction(String path, HttpServletRequest request) {
        String actionName = extractActionName(path);
        if (actionName == null || actionName.isEmpty()) {
            return false;
        }

        String actionNameLower = actionName.toLowerCase(Locale.ROOT);

        // Check allow-list first
        if (allowList.contains(actionNameLower)) {
            return false;
        }

        // Check read-only actions that match mutator prefixes but are safe for GET
        if (READ_ONLY_ACTION_NAMES.contains(actionNameLower)) {
            return false;
        }

        // Check exact normalized route paths for dedicated POST-only slash-named mutators
        String normalizedPathLower = path.toLowerCase(Locale.ROOT);
        if (POST_ONLY_MUTATOR_PATHS.contains(normalizedPathLower)) {
            return true;
        }

        // Check action name against explicit mutator action names
        if (MUTATOR_ACTION_NAMES.contains(actionNameLower)) {
            return true;
        }

        // Check action name against mutator prefixes
        for (String prefix : MUTATOR_ACTION_PREFIXES) {
            if (actionNameLower.startsWith(prefix)) {
                return true;
            }
        }

        // Check the 'method' request parameter for mixed-method actions
        String methodParam = request.getParameter("method");
        if (methodParam != null && !methodParam.isEmpty()) {
            Set<String> routeMethods = MUTATOR_METHOD_LOOKUP.getOrDefault(normalizedPathLower, Set.of());
            if (isMutatorMethod(methodParam) || routeMethods.contains(methodParam.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }

        // Routes that dispatch their writes on another parameter name
        return findMutationIntentParamNormalized(normalizedPathLower, request) != null;
    }

    /**
     * The first request parameter that names a write on this route, per
     * {@link #MUTATION_INTENT_PARAMS_BY_ROUTE}, as the request spelled it.
     *
     * @param path    the normalized request path without the context path
     * @param request the HTTP request (for parameter access)
     * @return the parameter name, or {@code null} when the route is not listed or carries none
     */
    // FindSecBugs IMPROPER_UNICODE: folds a route path and parameter names to match a fixed ASCII block-list; folding can only widen what is refused, never let a request through.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "folds a route path and parameter names to match a fixed ASCII block-list; folding can only widen what is refused, never let a request through")
    static String findMutationIntentParam(String path, HttpServletRequest request) {
        if (path == null) {
            return null;
        }
        return findMutationIntentParamNormalized(path.toLowerCase(Locale.ROOT), request);
    }

    private static String findMutationIntentParamNormalized(String normalizedPathLower, HttpServletRequest request) {
        Set<String> intentParams = MUTATION_INTENT_LOOKUP.get(normalizedPathLower);
        if (intentParams == null) {
            return null;
        }
        java.util.Enumeration<String> paramNames = request.getParameterNames();
        while (paramNames.hasMoreElements()) {
            String paramName = paramNames.nextElement();
            if (intentParams.contains(paramName.toLowerCase(Locale.ROOT).trim())) {
                return paramName;
            }
        }
        return null;
    }

    /**
     * Whether a {@code method} parameter value names a mutation: one of {@link #MUTATOR_METHOD_PARAMS},
     * or a compound value that starts with one ({@code saveRxPageSize}, {@code delete_team},
     * {@code updateCategory}). Mixed-method actions name most of their writes this way, so an exact
     * match alone let those writes run on GET. Case-insensitive.
     *
     * @param methodParam the {@code method} request parameter, non-null
     * @return {@code true} if a GET or HEAD carrying it must be refused
     */
    static boolean isMutatorMethod(String methodParam) {
        String methodLower = methodParam.toLowerCase(Locale.ROOT);
        for (String mutator : MUTATOR_METHOD_PARAMS) {
            if (methodLower.startsWith(mutator)) {
                return true;
            }
        }
        return false;
    }

    /** A mutator {@code method} value that is not one of the exact names, e.g. {@code saveRxPageSize}. */
    static boolean isCompoundMutatorMethod(String methodParam) {
        return isMutatorMethod(methodParam)
                && !MUTATOR_METHOD_PARAMS.contains(methodParam.toLowerCase(Locale.ROOT));
    }

    /**
     * Determines if a {@code .jsp} URL targets a mutator JSP.
     *
     * <p>Uses a two-tier approach:</p>
     * <ul>
     *   <li><strong>Pure mutators</strong>: Always blocked on GET — these JSPs are POST-only
     *       handlers with no form display function.</li>
     *   <li><strong>Dual-purpose JSPs</strong>: Only blocked on GET when a mutator parameter
     *       ({@code dboperation}, {@code submit}, {@code submitFrm}, {@code formAction}) is
     *       present. This allows the form to load via GET while blocking GET-based mutation
     *       attempts (CSRF attacks).</li>
     * </ul>
     *
     * @param path    the request path (without context path)
     * @param request the HTTP request (for parameter access)
     * @return {@code true} if this is a mutator JSP on GET
     */
    private boolean isMutatorJsp(String path, HttpServletRequest request) {
        String jspName = extractFilename(path);
        if (jspName == null || jspName.isEmpty()) {
            return false;
        }

        String jspNameLower = jspName.toLowerCase(Locale.ROOT);

        // Check allow-list first
        if (allowList.contains(jspNameLower)) {
            return false;
        }

        // Pure mutators: always block GET
        if (PURE_MUTATOR_JSP_NAMES.contains(jspNameLower)) {
            return true;
        }

        // Dual-purpose JSPs: only block GET when a mutator parameter is present.
        // These pages load forms via GET and process mutations via POST.
        // A mutator parameter on GET indicates a CSRF or manipulation attempt.
        if (DUAL_PURPOSE_JSP_NAMES.contains(jspNameLower)) {
            return hasMutatorParam(request);
        }

        return false;
    }

    /**
     * Checks whether the request contains any mutator parameter that indicates
     * a state-changing operation. Performs case-insensitive matching on both
     * parameter names and values to prevent encoding-based bypasses.
     *
     * @param request the HTTP request
     * @return {@code true} if a mutator parameter is present
     */
    private boolean hasMutatorParam(HttpServletRequest request) {
        java.util.Enumeration<String> paramNames = request.getParameterNames();
        while (paramNames.hasMoreElements()) {
            String paramName = paramNames.nextElement().toLowerCase(Locale.ROOT).trim();
            if (JSP_MUTATOR_PARAMS.contains(paramName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Extracts the simple action name from an action URL path.
     *
     * <p>For example, {@code /tickler/addTickler} returns {@code addTickler},
     * and {@code /web/dashboard/display/AssignTickler} returns {@code AssignTickler}.</p>
     *
     * @param path the request path
     * @return the action name, or {@code null} if not extractable
     */
    static String extractActionName(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        int lastSlash = path.lastIndexOf('/');
        String actionName = lastSlash >= 0 ? path.substring(lastSlash + 1) : path;
        int pathParameterIndex = actionName.indexOf(';');
        if (pathParameterIndex >= 0) {
            actionName = actionName.substring(0, pathParameterIndex);
        }
        if (actionName.isEmpty() || actionName.contains(".")) {
            return null;
        }
        return actionName;
    }

    static boolean isActionPath(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String normalized = path.toLowerCase(Locale.ROOT);
        for (String prefix : NON_STRUTS_PREFIXES_LOWER) {
            if (normalized.startsWith(prefix)) {
                return false;
            }
        }
        return extractActionName(path) != null;
    }

    /**
     * Extracts the filename from a URL path.
     *
     * @param path the request path
     * @return the filename, or {@code null} if not extractable
     */
    static String extractFilename(String path) {
        if (path == null) {
            return null;
        }
        int lastSlash = path.lastIndexOf('/');
        return lastSlash >= 0 ? path.substring(lastSlash + 1) : path;
    }

    /**
     * Sends a 405 Method Not Allowed response and logs the blocked request.
     */
    private void blockRequest(HttpServletRequest request, HttpServletResponse response, String path)
            throws IOException {
        String methodParam = request.getParameter("method");
        String detail = methodParam != null ? path + "?method=" + methodParam : path;
        // Compound method names are refused since the guard matched them by their verb; the label lets a
        // page that still sends one by GET be found in the log.
        String kind = methodParam != null && isCompoundMutatorMethod(methodParam) ? " (compound method name)" : "";
        if (kind.isEmpty()) {
            // Name only, never the value: a value could be anything the link carried.
            String intentParam = findMutationIntentParam(path, request);
            if (intentParam != null) {
                kind = " (write parameter " + LogSafe.sanitize(intentParam) + ")";
            }
        }

        LOGGER.warn("Blocked {} request on mutator endpoint: {}{} (remote: {}, session: {})", // NOSONAR javasecurity:S5145 — all user-controlled args sanitized below
                LogSafe.sanitize(request.getMethod()),
                LogSafe.sanitize(detail),
                kind,
                LogSafe.sanitize(request.getRemoteAddr()),
                request.getRequestedSessionId() != null ? "present" : "none"); // NOSONAR java:S2254 — session ID value is never exposed; only null/non-null checked for logging

        response.setHeader("Allow", "POST");
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                "GET requests are not allowed on this endpoint. Use POST.");
    }

    /**
     * Normalizes a URL path by resolving {@code ..} and {@code .} segments,
     * collapsing consecutive slashes, and stripping trailing path parameters.
     * This prevents bypass attempts such as {@code /safe/../admin/mutator.jsp}
     * or {@code /admin/mutator.jsp;jsessionid=...}.
     *
     * @param path the raw request path
     * @return the normalized path
     */
    static String normalizePath(String path) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        if (path.charAt(0) == '/'
                && (path.length() == 1 || path.charAt(path.length() - 1) != '/')
                && path.indexOf(';') < 0
                && path.indexOf("//") < 0
                && path.indexOf("/.") < 0) {
            return path;
        }

        // Strip path parameters segment-by-segment; truncating at the first semicolon can hide
        // later mutator action names from the guard while Tomcat still routes the full path.
        String normalizedPath = PATH_PARAM_PATTERN.matcher(path).replaceAll("");

        // Collapse consecutive slashes (e.g., //admin///mutator.jsp)
        normalizedPath = REPEATED_SLASH_PATTERN.matcher(normalizedPath).replaceAll("/");

        // Resolve . and .. segments
        String[] segments = normalizedPath.split("/");
        java.util.Deque<String> stack = new java.util.ArrayDeque<>();
        for (String seg : segments) {
            if (seg.isEmpty() || ".".equals(seg)) {
                continue;
            } else if ("..".equals(seg)) {
                if (!stack.isEmpty()) {
                    stack.removeLast();
                }
            } else {
                stack.addLast(seg);
            }
        }

        return "/" + String.join("/", stack);
    }

    @Override
    public void destroy() {
        // No cleanup required
    }
}
