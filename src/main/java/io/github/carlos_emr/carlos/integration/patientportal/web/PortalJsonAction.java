/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalConfigurationException;
import io.github.carlos_emr.carlos.integration.patientportal.PortalRequestPreparationException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalSettings;
import io.github.carlos_emr.carlos.integration.patientportal.PortalInviteDeliveryService;
import io.github.carlos_emr.carlos.integration.patientportal.PortalInviteException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.BeanCreationException;

/**
 * Shared JSON plumbing for the portal staff actions.
 *
 * <p>Two things live here rather than in each action because getting them wrong is silent:
 *
 * <ul>
 *   <li><b>Every write returns {@link #NONE}.</b> A named result would resolve to a JSP forward and
 *       append HTML to a JSON body that the browser has already begun parsing.
 *   <li><b>Portal failures are translated once.</b> The portal's own message names an endpoint
 *       template and a status, which mean nothing to a receptionist, and the {@code 404} arm must
 *       not claim the patient is unknown — that status covers both an unknown record and a
 *       rejected service identity. Only a portal-confirmed absent account is reported as such.
 * </ul>
 *
 * @since 2026-08-19
 */
public abstract class PortalJsonAction extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private static final Logger logger = MiscUtils.getLogger();

    /** Non-null only when a test supplied the client directly. */
    private final transient PatientPortalService injectedService;

    /** Non-null only when a test supplied the invitation workflow directly. */
    private final transient PortalInviteDeliveryService injectedInviteService;

    PortalJsonAction() {
        this(null);
    }

    PortalJsonAction(PatientPortalService injectedService) {
        this(injectedService, null);
    }

    PortalJsonAction(PatientPortalService injectedService, PortalInviteDeliveryService injectedInviteService) {
        this.injectedService = injectedService;
        this.injectedInviteService = injectedInviteService;
    }

    /** All JSON actions translate only known access/configuration failures at the same boundary. */
    @Override
    public final String execute() throws IOException {
        try {
            return handleRequest();
        } catch (SecurityException exception) {
            return forbidden(ServletActionContext.getResponse(), exception);
        } catch (PatientPortalConfigurationException exception) {
            return configurationFailure(ServletActionContext.getResponse(), exception);
        } catch (BeanCreationException exception) {
            if (!exception.contains(PatientPortalConfigurationException.class)) {
                throw exception;
            }
            return configurationFailure(ServletActionContext.getResponse(), exception);
        } catch (PortalRequestPreparationException exception) {
            // CARLOS refused to build the request from its own data, e.g. a provider name the portal
            // cannot accept. Only this type is caught: any other IllegalArgumentException is a
            // programming error and still propagates as a 500 with its stack trace. The message is
            // kept out of the response; the refusing frame is logged so it can be traced.
            StackTraceElement origin = exception.getStackTrace().length == 0 ? null : exception.getStackTrace()[0];
            logger.warn("patient portal request could not be prepared: refused by {}",
                    origin == null ? "unknown" : origin.getClassName() + "." + origin.getMethodName());
            return failure(ServletActionContext.getResponse(), HttpServletResponse.SC_BAD_REQUEST,
                    "request_not_prepared", NOT_PREPARED);
        }
    }

    protected abstract String handleRequest() throws IOException;

    /** Zero-width non-joiner, zero-width joiner and soft hyphen: the formatting characters the portal allows. */
    private static final Set<Integer> ALLOWED_FORMAT_CHARACTERS = Set.of(0x200C, 0x200D, 0x00AD);

    /**
     * Whether text has no control character, line or paragraph separator, or hidden formatting character.
     * Mirrors the portal's {@code StaffText} rule ({@code is_hidden_character} in its {@code identity.py}),
     * which keeps three formatting characters ordinary text needs: the zero-width non-joiner and joiner,
     * which shape Persian, Indic and other scripts and build emoji sequences, and the soft hyphen.
     */
    static boolean isPlainText(String text) {
        return text.codePoints().noneMatch(codePoint -> {
            int type = Character.getType(codePoint);
            return Character.isISOControl(codePoint)
                    || (type == Character.FORMAT && !ALLOWED_FORMAT_CHARACTERS.contains(codePoint))
                    || type == Character.LINE_SEPARATOR
                    || type == Character.PARAGRAPH_SEPARATOR;
        });
    }

    private String configurationFailure(HttpServletResponse response, Exception exception)
            throws IOException {
        // BeanCreationException may carry configured values in its own message or a nested cause,
        // and so could a configuration message, so neither is logged as it stands. The log names
        // only the patient_portal.* settings the configuration message mentions.
        String settings = settingsNamedBy(exception);
        logger.error("patient portal configuration is invalid; check deployment settings: {}", settings);
        return failure(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                "portal_configuration_invalid",
                "The patient portal connection is not configured correctly. Contact an administrator.");
    }

    /**
     * The {@code patient_portal.*} keys a configuration failure names. When it names none, "no
     * detail", followed by the class of its cause if it has one (a class name carries no configured
     * value), so a platform or crypto failure is not mistaken for a setting. Only key names are
     * kept, so a message that ever quoted a configured value still cannot log it.
     */
    static String settingsNamedBy(Throwable exception) {
        // Spring wraps the settings failure two or three levels deep. The bound stops a cause
        // cycle, which getCause() does not prevent once it spans more than one exception.
        Throwable cause = exception;
        for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (cause instanceof PatientPortalConfigurationException && cause.getMessage() != null) {
                Set<String> keys = new LinkedHashSet<>();
                Matcher matcher = SETTING_KEY.matcher(cause.getMessage());
                while (matcher.find()) {
                    keys.add(matcher.group());
                }
                if (!keys.isEmpty()) {
                    return String.join(", ", keys);
                }
                return cause.getCause() == null
                        ? NO_DETAIL
                        : NO_DETAIL + " (" + cause.getCause().getClass().getSimpleName() + ")";
            }
            cause = cause.getCause();
        }
        return NO_DETAIL;
    }

    /**
     * Records a portal change that the portal has confirmed. Best effort: the change is already
     * made, so a failed audit write must not report it as failed. Never pass staff free text.
     */
    void audit(LoggedInInfo session, String action, long portalRecordId, int patient, String data) {
        try {
            LogAction.addLog(session, action, "PatientPortal", String.valueOf(portalRecordId),
                    String.valueOf(patient), data);
        } catch (RuntimeException auditFailure) {
            logger.warn("patient portal audit entry was not written: action={}, causeType={}",
                    action, auditFailure.getClass().getSimpleName());
        }
    }

    /**
     * Records a portal change whose outcome is unknown: the portal may have applied it although
     * CARLOS could not read the answer. A definite refusal changed nothing and is not recorded.
     */
    void auditIfUnconfirmed(LoggedInInfo session, String action, int patient, PatientPortalException failure) {
        boolean unread = failure.kind() == PatientPortalException.Kind.MALFORMED_RESPONSE;
        boolean interrupted = failure.kind() == PatientPortalException.Kind.TRANSPORT_FAILURE
                && !failure.isRequestNotSent();
        if (unread || interrupted) {
            audit(session, action + ".unconfirmed", 0, patient, "outcome=unconfirmed");
        }
    }

    /**
     * Whether a portal answer is a server error to a request that left CARLOS: the portal's own 5xx,
     * or a 502/504 from a proxy in front of it. Neither says whether the portal committed the change
     * before failing, so for a change it is an unknown outcome, not a refusal.
     */
    static boolean isPortalServerError(PatientPortalException failure) {
        return failure.kind() == PatientPortalException.Kind.UNEXPECTED_STATUS
                && failure.statusCode() >= 500
                && !failure.isRequestNotSent();
    }

    /**
     * Answers a change whose outcome is unknown after a portal server error (see
     * {@link #isPortalServerError}): a 502 with reason {@code portal_unconfirmed}, so the screen tells
     * staff to check the current state rather than that nothing happened.
     */
    String unconfirmedPortalFailure(HttpServletResponse response, PatientPortalException failure)
            throws IOException {
        logger.log(Level.ERROR, FAILURE_LOG, failure.kind(), HttpServletResponse.SC_BAD_GATEWAY, failure);
        return failure(response, HttpServletResponse.SC_BAD_GATEWAY, "portal_unconfirmed", UNCONFIRMED_SERVER_ERROR);
    }

    static void requirePatientAccess(SecurityInfoManager security, LoggedInInfo session, int patient) {
        if (!security.hasPrivilege(
                        session, "_demographic", SecurityInfoManager.READ, String.valueOf(patient))
                || !security.isAllowedAccessToPatientRecord(session, patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    static void requirePatientPrivilege(SecurityInfoManager security, LoggedInInfo session,
            String object, String level, int patient) {
        if (!security.hasPrivilege(session, object, level, String.valueOf(patient))) {
            throw new SecurityException(String.format(Locale.ROOT, MISSING_PRIVILEGE, object));
        }
    }

    private static final String JSON = "application/json;charset=UTF-8";
    private static final String NO_CACHE = "no-store, no-cache, must-revalidate";

    /** Jakarta's HttpServletResponse predates RFC 6585 and has no constant for this. */
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int MAX_CAUSE_DEPTH = 16;
    /** A single character class, not a repeated group, so no input can recurse the matcher deeply. */
    private static final Pattern SETTING_KEY = Pattern.compile("patient_portal\\.[a-z_.]*[a-z_]");
    private static final String NO_DETAIL = "no detail";
    private static final String MISSING_PRIVILEGE = "missing required sec object (%s)";

    private static final String CONFLICT_DEFAULT =
            "The portal rejected this change because the account state has moved on.";
    private static final String PERMISSION_DENIED =
            "This account is not permitted to manage the patient portal.";
    private static final String NOT_FOUND =
            """
            The portal did not recognise this request. If this affects every patient, the portal \
            connection needs checking.""";
    private static final String NO_PORTAL_ACCOUNT =
            "This patient does not have a patient portal account.";
    private static final String THROTTLED =
            "The portal is rate limiting requests. Try again shortly.";
    private static final String UNREACHABLE =
            "The patient portal call could not complete. A requested change may have been applied; "
                    + "check the current state before retrying.";
    private static final String MALFORMED =
            """
            The portal replied in a form CARLOS could not read. The change may or may not have been \
            applied; check before retrying.""";
    private static final String UNCONFIRMED_SERVER_ERROR =
            "The patient portal answered with a server error, so a requested change may have been applied; "
                    + "check the current state before retrying.";
    private static final String REJECTED = "The portal rejected this request.";
    // Says only what the portal guarantees (it refused before acting), never "nothing was sent":
    // some callers, such as confirming an invitation did not arrive, ask about an email that went out.
    private static final String MODULE_DISABLED =
            """
            The clinic has turned this feature off in the patient portal. The portal made no change; \
            an administrator can turn it back on there.""";
    private static final String MODULE_SWITCHES_UNAVAILABLE =
            "The patient portal is briefly unavailable. Nothing was changed; try again in a minute.";
    private static final String NOT_SENT =
            "The patient portal connection is busy on this CARLOS server. Nothing was sent; try again.";
    private static final String NOT_PREPARED =
            """
            CARLOS could not prepare this portal request, so nothing was sent. If it keeps happening, an \
            administrator should check this provider's name and number.""";
    private static final String CREDENTIALS_REJECTED_LOG =
            "patient portal rejected CARLOS itself (service token, staff assertion or clinic id), or its "
                    + "internal API is disabled, or this portal version lacks the endpoint; check the "
                    + "portal connection settings: kind={}, "
                    + "answered {} to the browser";
    private static final String VALIDATION_REJECTED =
            """
            The portal rejected the details CARLOS sent. Check the patient record and try again; \
            the portal's response details are withheld to protect patient information.""";
    private static final String PORTAL_FAULT =
            """
            The patient portal returned an error. This is a fault at the portal rather than a \
            problem with this request; it needs checking before retrying.""";
    private static final String FAILURE_LOG =
            "patient portal call failed: kind={}, answered {} to the browser";
    private static final String WRONG_METHOD =
            "This action must be requested with POST.";
    private static final String NOT_CONFIGURED =
            """
            The patient portal is not switched on for this CARLOS server. An administrator can turn \
            it on with the patient_portal.enabled setting.""";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    ObjectNode newPayload() {
        return OBJECT_MAPPER.createObjectNode();
    }

    /**
     * Resolves the portal client, or {@code null} when this deployment has the portal switched off.
     *
     * <p>Resolved here rather than in a constructor so a switched-off portal is answerable. The
     * bean is lazy and its factory throws when the portal is off, so a constructor lookup
     * would blow up while Struts was still instantiating the action — producing a stack trace where
     * a sentence would do, and giving the action no chance to say what is actually wrong.
     *
     * <p>The switch is checked before construction is attempted. "Portal off on this server" is the
     * normal state for most CARLOS deployments and must not be reported as a fault; a portal that
     * <em>is</em> switched on but misconfigured still throws, because a half-configured portal must
     * not look like an absent one.
     */
    PatientPortalService portalService() {
        if (injectedService != null) {
            return injectedService;
        }
        if (!PatientPortalSettings.isConfigured()) {
            return null;
        }
        return SpringUtils.getBean(PatientPortalService.class);
    }

    /**
     * Resolves the invitation workflow, or {@code null} when this deployment has the portal switched off. It holds the
     * portal client, so it follows the same rule as {@link #portalService()}.
     */
    PortalInviteDeliveryService inviteDeliveryService() {
        if (injectedInviteService != null) {
            return injectedInviteService;
        }
        if (!PatientPortalSettings.isConfigured()) {
            return null;
        }
        return SpringUtils.getBean(PortalInviteDeliveryService.class);
    }

    /** Answers an invitation the workflow refused, with the reason's code and fixed message. */
    String inviteRefused(HttpServletResponse response, PortalInviteException exception) throws IOException {
        return failure(response, InviteDeliveryJson.statusFor(exception.reason()), exception.reason().code(),
                exception.getMessage());
    }

    /** Answers a request made against a CARLOS server that has no portal configured. */
    String portalNotConfigured(HttpServletResponse response) throws IOException {
        return failure(
                response,
                HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                "portal_not_configured",
                NOT_CONFIGURED);
    }

    // FindSecBugs XSS_SERVLET: the body is produced by Jackson, so a hostile value is a JSON
    // string that round-trips byte for byte rather than markup; the content type is
    // application/json; and ResponseDefaultsFilter -- mapped to /* and ordered ahead of Struts --
    // adds X-Content-Type-Options: nosniff, which removes the sniffing path this detector is
    // about. PortalFailureStatusUnitTest pins the first two. The pattern is excluded elsewhere
    // only for a narrowly scoped BC billing Match, so it is suppressed here at the site.
    @SuppressFBWarnings(
            value = "XSS_SERVLET",
            justification =
                    "Jackson-serialized JSON body with application/json content type; nosniff is"
                            + " set globally by ResponseDefaultsFilter")
    String write(HttpServletResponse response, int status, ObjectNode payload) throws IOException {
        response.setStatus(status);
        response.setContentType(JSON);
        // These routes are extensionless, so the global no-cache filter, which applies no-cache
        // only to the .jsp/.jsf/.json endings, never applies it to them. Set it explicitly so
        // patient-linked portal state and mutation outcomes do not remain in a browser or
        // intermediary cache.
        response.setHeader("Cache-Control", NO_CACHE);
        PrintWriter writer = response.getWriter();
        writer.write(OBJECT_MAPPER.writeValueAsString(payload));
        writer.flush();
        return NONE;
    }

    /**
     * Refuses a method this action does not support, in JSON like every other reply.
     *
     * <p>{@code sendError} was used here first, which hands the response to the container and
     * returns CARLOS's HTML error page. The status was right, so an AJAX caller reading only the
     * status saw correct behaviour — but it made these endpoints the one place whose failures are
     * sometimes JSON and sometimes a full HTML document, which any caller that reads the body has
     * to special-case.
     */
    String methodNotAllowed(HttpServletResponse response) throws IOException {
        response.setHeader("Allow", allowedMethods());
        return failure(
                response,
                HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                "method_not_allowed",
                WRONG_METHOD);
    }

    /** The methods a 405 must advertise, per RFC 9110. Read actions widen this. */
    String allowedMethods() {
        return "POST";
    }

    /**
     * Answers an authorization refusal in JSON instead of letting it become an HTML error page.
     *
     * <p>The patient privilege gate throws {@link SecurityException}, which CLAUDE.md requires and the
     * mutator contract test accepts, but an uncaught one leaves these endpoints answering with a
     * full HTML document — so the caller's {@code response.json()} throws on {@code <!DOCTYPE} and
     * the receptionist gets a spinner that never resolves, for what is a clean and explainable
     * refusal. This is the same defect {@link #methodNotAllowed(HttpServletResponse)} documents
     * having already fixed once; it was fixed for the method check and not for the authorization
     * check, which is by far the more frequent path.
     *
     * <p>The caught type is broad enough to include exceptions raised below the explicit privilege
     * checks. Its message is therefore not logged: an implementation detail or patient value in a
     * nested authorization failure must not cross the logging boundary.
     */
    String forbidden(HttpServletResponse response, SecurityException exception) throws IOException {
        logger.warn(
                "patient portal action forbidden by CARLOS access controls: {}",
                exception.getClass().getSimpleName());
        return failure(
                response, HttpServletResponse.SC_FORBIDDEN, "not_permitted", PERMISSION_DENIED);
    }

    String notFound(HttpServletResponse response, String reason, String message)
            throws IOException {
        return failure(response, HttpServletResponse.SC_NOT_FOUND, reason, message);
    }

    /** A refusal the staff member can act on, such as no bookable times in the chosen window. */
    String conflict(HttpServletResponse response, String reason, String message) throws IOException {
        return failure(response, HttpServletResponse.SC_CONFLICT, reason, message);
    }

    String badRequest(HttpServletResponse response, String message) throws IOException {
        return failure(response, HttpServletResponse.SC_BAD_REQUEST, "bad_request", message);
    }

    private String failure(
            HttpServletResponse response, int status, String reason, String message)
            throws IOException {
        ObjectNode payload = newPayload();
        payload.put("ok", false);
        payload.put("reason", reason);
        payload.put("message", message);
        return write(response, status, payload);
    }

    /**
     * The message for a 404 that carries no distinguishing detail, which may be an unknown record
     * or rejected service credentials. A confirmed absent account is handled before this.
     */
    String notFoundMessage() {
        return NOT_FOUND;
    }

    /**
     * Translates a portal failure into something a staff member can act on, and records it.
     *
     * <p>The status is per-kind rather than a blanket {@code 409}. Answering 409 to everything made
     * a total portal outage produce no 5xx anywhere in CARLOS, so nothing in an access log or an
     * uptime rule keyed on 5xx could see it, and a rate limit was indistinguishable from a
     * permanent business conflict to any retry layer. {@code PatientPortalException} argues at
     * length that these outcomes differ; the web layer has to carry that through.
     *
     * <p>The switch is exhaustive on purpose. A new {@link PatientPortalException.Kind} must not be
     * able to inherit "the portal rejected this request" from a {@code default} arm without anyone
     * deciding it should.
     *
     * <p>These failures reach a receptionist, not a developer, so their report is the only trigger
     * anyone gets and the log is the only evidence. The exception message names an endpoint
     * template and a status — never an interpolated path — so it is safe to record in full.
     */
    String portalFailure(HttpServletResponse response, PatientPortalException exception)
            throws IOException {
        if (exception.isAccountAbsent()) {
            // The portal authenticated CARLOS and answered for this patient, so this is neither a
            // connection fault nor worth a warning: it is the state of every patient who has not
            // activated yet.
            return notFound(response, "no_portal_account", NO_PORTAL_ACCOUNT);
        }
        if (exception.isRequestNotSent()) {
            // A local capacity limit, not a gateway fault: the portal saw nothing, so it is safe to retry.
            logger.warn("patient portal request not sent: the CARLOS transport is busy or closed ({})",
                    exception.getMessage());
            return failure(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "portal_busy", NOT_SENT);
        }
        if (exception.isModuleDisabled()) {
            // The clinic's own decision in the portal, not a fault and not a state conflict: say so,
            // so staff neither retry nor report it as broken. The portal refused before acting.
            logger.info("patient portal refused a call: the clinic turned its portal feature off ({})",
                    exception.getMessage());
            return failure(response, HttpServletResponse.SC_CONFLICT,
                    PatientPortalException.MODULE_DISABLED_DETAIL, MODULE_DISABLED);
        }
        if (exception.isModuleSwitchesUnavailable()) {
            // A passing portal fault: never tell staff the feature is off. The portal refused before acting.
            logger.warn("patient portal could not read its feature switches ({})", exception.getMessage());
            return failure(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    PatientPortalException.MODULE_SWITCHES_UNAVAILABLE_DETAIL, MODULE_SWITCHES_UNAVAILABLE);
        }
        String message =
                switch (exception.kind()) {
                    case CONFLICT -> exception.detail() == null
                            ? CONFLICT_DEFAULT
                            : exception.detail();
                    case PERMISSION_DENIED -> PERMISSION_DENIED;
                    case NOT_FOUND_OR_UNAUTHENTICATED -> notFoundMessage();
                    case THROTTLED -> THROTTLED;
                    case TRANSPORT_FAILURE -> UNREACHABLE;
                    case MALFORMED_RESPONSE -> MALFORMED;
                    case VALIDATION_FAILED -> VALIDATION_REJECTED;
                    case UNEXPECTED_STATUS -> PORTAL_FAULT;
                    case BAD_REQUEST -> REJECTED;
                };
        int status =
                switch (exception.kind()) {
                    case CONFLICT -> HttpServletResponse.SC_CONFLICT;
                    case PERMISSION_DENIED -> HttpServletResponse.SC_FORBIDDEN;
                    case NOT_FOUND_OR_UNAUTHENTICATED -> HttpServletResponse.SC_NOT_FOUND;
                    case THROTTLED -> TOO_MANY_REQUESTS;
                    case TRANSPORT_FAILURE -> HttpServletResponse.SC_GATEWAY_TIMEOUT;
                    case MALFORMED_RESPONSE, UNEXPECTED_STATUS ->
                            HttpServletResponse.SC_BAD_GATEWAY;
                    case VALIDATION_FAILED, BAD_REQUEST -> HttpServletResponse.SC_BAD_REQUEST;
                };
        logger.log(
                failureLogLevel(exception),
                rejectsCarlosItself(exception) ? CREDENTIALS_REJECTED_LOG : FAILURE_LOG,
                exception.kind(),
                status,
                exception);
        return failure(
                response, status, exception.kind().name().toLowerCase(Locale.ROOT), message);
    }

    /**
     * True when a 404 carries none of the specific details a real record miss has. The portal
     * answers a bad token, signature, key id, clinic id, replayed assertion or disabled internal
     * API this way, so every call fails the same way until the connection is fixed.
     */
    static boolean rejectsCarlosItself(PatientPortalException exception) {
        return exception.kind() == PatientPortalException.Kind.NOT_FOUND_OR_UNAUTHENTICATED
                && (exception.detail() == null || "not found".equals(exception.detail()));
    }

    /** Keeps expected portal rejections visible without making them indistinguishable from outages. */
    static Level failureLogLevel(PatientPortalException exception) {
        return switch (exception.kind()) {
            // A 404 with no specific detail means every call fails until the connection is fixed.
            case NOT_FOUND_OR_UNAUTHENTICATED -> rejectsCarlosItself(exception) ? Level.ERROR : Level.WARN;
            case BAD_REQUEST,
                    PERMISSION_DENIED,
                    CONFLICT,
                    VALIDATION_FAILED,
                    THROTTLED -> Level.WARN;
            case UNEXPECTED_STATUS, MALFORMED_RESPONSE, TRANSPORT_FAILURE -> Level.ERROR;
        };
    }

    static int positiveInt(String value) {
        try {
            int parsed = Integer.parseInt(value == null ? "" : value.strip());
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    /**
     * Parses an identifier the portal models as a {@code long}.
     *
     * <p>Separate from {@link #positiveInt(String)} because invite identifiers are {@code long} in
     * every DTO. Parsing them as {@code int} made any identifier above {@link Integer#MAX_VALUE}
     * unaddressable, and reported as "an invitation must be selected" rather than as anything a
     * caller could act on.
     */
    static long positiveLong(String value) {
        try {
            long parsed = Long.parseLong(value == null ? "" : value.strip());
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }
}
