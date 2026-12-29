/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.casemgmt.common;

import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.web.util.WebUtils;

/**
 * Keeps each chart window's CAISI program bound to its explicitly named patient.
 * Server-issued contexts survive other charts and PMM program selections. Existing callers
 * without a context retain their per-patient program, never another patient's selection.
 *
 * @since 2026-10-24
 */
public final class ChartProgramContext {
    public static final String PARAMETER = "chartContext";
    private static final String PREFIX = ChartProgramContext.class.getName() + ".";
    private static final String SIGNING_KEY = PREFIX + "signingKey";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();
    private static final String REQUEST_CONTEXT = PREFIX + "requestContext";
    /**
     * patient_program_nonce_signature, in digits, a to f and underscores only. The web firewall reads
     * every chart address: random letters or a dot now and then spell a file name or a command on its
     * lists (".nsr", "mSDB"), and that chart then answers 403. No rule can match these characters.
     */
    private static final Pattern TOKEN =
            Pattern.compile("[1-9][0-9]{0,9}_[0-9]{0,10}_[0-9a-f]{32}_[0-9a-f]{64}");
    /** The Base64url form of a chart left open across an upgrade; it is still read, never issued. */
    private static final Pattern FORMER_TOKEN = Pattern.compile("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]{43}");
    private ChartProgramContext() { }

    /**
     * Selects a new chart's program before either the CAISI or ordinary chart redirect.
     * An explicit PMM program must be among the authenticated provider's available programs;
     * an ordinary entry uses the provider's default instead of the last PMM window's selection.
     * A reload carrying an existing window context retains that context's program.
     *
     * @param request HttpServletRequest naming the chart patient and optional PMM program
     * @param programs EctProgram supplying the provider's available and default programs
     * @param providerNo String authenticated provider identifier
     * @throws SecurityException if the selected program is invalid or unavailable to the provider
     */
    public static void initialize(HttpServletRequest request, EctProgram programs, String providerNo) {
        initialize(request, programs, providerNo, providerNo);
    }

    /**
     * Initializes a chart opened on another provider's schedule, preserving that provider's
     * default while checking membership against the authenticated caller.
     *
     * @param request HttpServletRequest naming the chart patient and optional PMM program
     * @param programs EctProgram supplying available and default programs
     * @param providerNo String authenticated provider identifier for membership checks
     * @param defaultProviderNo String chart entry provider whose program default is preserved
     * @throws SecurityException if the selected/default program is unavailable to the caller
     */
    public static void initialize(HttpServletRequest request, EctProgram programs, String providerNo,
                                  String defaultProviderNo) {
        if (request.getParameterValues(PARAMETER) != null) {
            token(request);
            return;
        }
        if (!io.github.carlos_emr.CarlosProperties.getInstance().isProgramsEnabled()) {
            remember(request, "0");
            return;
        }
        String selected = null;
        for (String alias : new String[]{"programId", "case_program_id"}) {
            String[] values = request.getParameterValues(alias);
            if (values == null) continue;
            for (String value : values) {
                if (!validProgram(value) || (selected != null && !selected.equals(value))) {
                    throw new SecurityException("Invalid chart program selection");
                }
                selected = value;
            }
        }
        if (selected == null) {
            selected = programs.getProgram(defaultProviderNo);
        }
        if (!validProgram(selected)) throw new SecurityException("Invalid chart program selection");
        var availablePrograms = programs.getEctProgramManager().getProgramBeans(providerNo, null);
        String chosen = selected;
        // Zero means this caller has no available program. Letting a configured
        // reader select it would disable the chart's reporter-role filtering.
        boolean available = "0".equals(chosen) ? availablePrograms.isEmpty()
                : availablePrograms.stream().anyMatch(program -> chosen.equals(program.getValue()));
        if (!available) throw new SecurityException("Unavailable chart program selection");
        remember(request, selected);
    }

    /**
     * Remembers a server-selected program for the named patient and the current chart context.
     * Invalid selections clear the program. Zero retains the existing no-program sentinel.
     * Tokens are authenticated with one session key, without retaining per-window session entries.
     * They stay valid for the login because another window may still contain an unsaved note.
     *
     * @param request HttpServletRequest naming the chart patient
     * @param program String containing a non-negative Integer program identifier, or null
     * @throws IllegalArgumentException if the request does not identify a valid patient
     * @throws SecurityException if a supplied context is invalid or belongs to another patient
     */
    public static void remember(HttpServletRequest request, String program) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        HttpSession session = request.getSession();
        token(request); // Never replace a supplied forged or patient-mismatched context.
        String chosen = validProgram(program) ? program : null;
        // A clinic has one program (0), but can have several editors open for the
        // same patient. Sign a per-window nonce with the selection. Reloads retain
        // the issued token, and neither the nonce nor the token is a program ID.
        byte[] nonce = new byte[16];
        RANDOM.nextBytes(nonce);
        String payload = patient + "_" + (chosen == null ? "" : chosen) + "_" + HEX.formatHex(nonce);
        String current;
        synchronized (WebUtils.getSessionMutex(session)) {
            Object existing = session.getAttribute(SIGNING_KEY);
            byte[] key;
            if (existing instanceof byte[] bytes) key = bytes;
            else {
                key = new byte[32];
                RANDOM.nextBytes(key);
                session.setAttribute(SIGNING_KEY, key);
            }
            current = payload + "_" + HEX.formatHex(sign(payload.getBytes(StandardCharsets.US_ASCII), key));
            if (chosen == null) session.removeAttribute(PREFIX + patient);
            else BoundedSessionAttributes.put(session, "chartPrograms", PREFIX + patient, chosen);
        }
        request.setAttribute(REQUEST_CONTEXT, current);
        request.setAttribute("case_program_id", chosen);
    }

    /**
     * Returns this chart window's program, or the per-patient legacy capture without a token.
     *
     * @param request HttpServletRequest naming the chart patient
     * @return String captured program identifier, or null for absent patient/program context
     * @throws SecurityException if a supplied context is invalid or belongs to another patient
     */
    public static String resolve(HttpServletRequest request) {
        String current = token(request);
        String patient;
        try {
            patient = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException missingPatient) {
            if (current != null) throw new SecurityException("Invalid chart patient context");
            return null;
        }
        return capturedProgram(request, patient, current);
    }

    /**
     * Resolves the chart program after a server-side lookup has already authorized the patient.
     *
     * @param request request with an optional patient and chart token
     * @param patientId positive patient identifier from the authorized record
     * @return the captured program, or null when the patient has no capture
     * @throws SecurityException if a supplied patient or chart token names another chart
     */
    public static String resolveForPatient(HttpServletRequest request, int patientId) {
        if (patientId <= 0) throw new IllegalArgumentException("Invalid chart patient");
        String patient = Integer.toString(patientId);
        if (request.getParameterValues("demographicNo") != null || request.getParameterValues("demographic_no") != null) {
            try {
                if (!patient.equals(EncounterPatientContext.requireDemographicNo(request))) {
                    throw new SecurityException("Chart patient context mismatch");
                }
            } catch (IllegalArgumentException _) {
                throw new SecurityException("Invalid chart patient context");
            }
        }
        return capturedProgram(request, patient, token(request));
    }

    private static String capturedProgram(HttpServletRequest request, String patient, String current) {
        HttpSession session = request.getSession(false);
        if (current != null) {
            CapturedProgram capture = captured(session, current);
            if (!patient.equals(capture.patient())) throw new SecurityException("Chart patient context mismatch");
            return capture.program();
        }
        Object value = session == null ? null : session.getAttribute(PREFIX + patient);
        return value instanceof String program ? program : null;
    }

    /**
     * Resolves print policy without treating an omitted chart context as unrestricted access.
     * Existing authenticated window contexts, including issued legacy null/zero contexts, keep
     * their meaning. A caller without any capture uses the authenticated provider's available
     * default program; posted program aliases and other windows' global selections are ignored.
     * This read does not issue a context or change the session's captured program.
     *
     * @param request HttpServletRequest naming the explicitly authorized printed patient
     * @param login LoggedInInfo authenticated print reader
     * @return String captured/default program, or null only for a signed legacy null context
     * @throws SecurityException if a supplied context is invalid or the reader is missing
     */
    public static String resolveForPrint(HttpServletRequest request, LoggedInInfo login) {
        String program = resolve(request);
        if (program != null || token(request) != null) return program;
        if (login == null || login.getLoggedInProviderNo() == null || login.getLoggedInProviderNo().isBlank()) {
            throw new SecurityException("Missing chart print reader");
        }
        return new EctProgram(request.getSession()).getProgram(login.getLoggedInProviderNo());
    }

    /**
     * Names the unsaved editor form for this patient's authenticated program context.
     * The legacy patient-only key remains available to callers without a window token.
     *
     * @param request HttpServletRequest carrying the chart's optional authenticated context
     * @param patient String containing the explicitly authorized patient identifier
     * @return String session key independent of another program window for the same patient
     * @throws SecurityException if the context or supplied patient is invalid or mismatched
     */
    public static String formKey(HttpServletRequest request, String patient) {
        String canonical;
        try {
            if (patient == null || !patient.matches("[0-9]+") || Integer.parseInt(patient) <= 0) {
                throw new IllegalArgumentException("Invalid patient");
            }
            canonical = Integer.toString(Integer.parseInt(patient));
        } catch (IllegalArgumentException invalidPatient) {
            throw new SecurityException("Invalid chart patient context");
        }
        String current = token(request);
        if (current != null && !captured(request.getSession(false), current).patient().equals(canonical)) {
            throw new SecurityException("Chart patient context mismatch");
        }
        return "caseManagementEntryForm" + canonical + (current == null ? "" : "." + current);
    }

    /**
     * Returns the current window's authenticated context for forms, AJAX, redirects and Rx handoffs.
     * Supplied tokens are validated against the login and any explicitly named patient.
     *
     * @param request HttpServletRequest carrying an optional context
     * @return String session-authenticated context token, or null for a legacy request
     * @throws SecurityException if a supplied context is unknown, ambiguous or patient-mismatched
     */
    public static String token(HttpServletRequest request) {
        String[] values = request.getParameterValues(PARAMETER);
        String current = null;
        if (values != null) {
            if (values.length == 0) throw new SecurityException("Missing chart context");
            for (String value : values) {
                if (value == null || value.length() > 128
                        || !(TOKEN.matcher(value).matches() || FORMER_TOKEN.matcher(value).matches())
                        || (current != null && !current.equals(value))) {
                    throw new SecurityException("Invalid chart context");
                }
                current = value;
            }
        } else {
            Object saved = request.getAttribute(REQUEST_CONTEXT);
            if (saved instanceof String context) current = context;
        }
        if (current == null) return null;
        CapturedProgram captured = captured(request.getSession(false), current);
        if (request.getParameterValues("demographicNo") != null
                || request.getParameterValues("demographic_no") != null) {
            String patient;
            try {
                patient = EncounterPatientContext.requireDemographicNo(request);
            } catch (IllegalArgumentException invalidPatient) {
                throw new SecurityException("Invalid chart patient context");
            }
            if (!captured.patient().equals(patient)) throw new SecurityException("Chart patient context mismatch");
        }
        return current;
    }

    private static CapturedProgram captured(HttpSession session, String token) {
        if (session == null) throw new SecurityException("Unknown chart context");
        Object existing = session.getAttribute(SIGNING_KEY);
        if (!(existing instanceof byte[] key)) throw new SecurityException("Unknown chart context");
        try {
            boolean former = !TOKEN.matcher(token).matches();
            int signature = token.lastIndexOf(former ? '.' : '_') + 1;
            String signed = token.substring(0, signature - 1);
            byte[] payload = former ? Base64.getUrlDecoder().decode(signed) : signed.getBytes(StandardCharsets.US_ASCII);
            byte[] supplied = former ? Base64.getUrlDecoder().decode(token.substring(signature))
                    : HEX.parseHex(token.substring(signature));
            if (!MessageDigest.isEqual(sign(payload, key), supplied)) {
                throw new SecurityException("Invalid chart context");
            }
            String[] fields = new String(payload, StandardCharsets.US_ASCII).split(former ? ":" : "_", -1);
            // Patient, program and nonce. A former token may have no nonce, or one of 22 characters; the
            // pattern has checked the nonce of the others.
            if (fields.length < 2 || fields.length > 3
                    || (former && fields.length == 3 && !fields[2].matches("[A-Za-z0-9_-]{22}"))
                    || !fields[0].matches("[1-9][0-9]{0,9}")
                    || Integer.parseInt(fields[0]) <= 0
                    || (!fields[1].isEmpty() && !validProgram(fields[1]))) {
                throw new SecurityException("Invalid chart context");
            }
            return new CapturedProgram(fields[0], fields[1].isEmpty() ? null : fields[1]);
        } catch (IllegalArgumentException invalidEncoding) {
            throw new SecurityException("Invalid chart context");
        }
    }

    private static byte[] sign(byte[] payload, byte[] key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(payload);
        } catch (GeneralSecurityException unavailableAlgorithm) {
            throw new IllegalStateException("Chart context authentication unavailable", unavailableAlgorithm);
        }
    }

    private record CapturedProgram(String patient, String program) { }

    private static boolean validProgram(String program) {
        if (program == null || !program.matches("0|[1-9][0-9]*")) return false;
        try {
            Integer.parseInt(program);
            return true;
        } catch (NumberFormatException invalidProgram) {
            return false;
        }
    }
}
