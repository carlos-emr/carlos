/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.GeneralSecurityException;
import java.security.cert.CertificateExpiredException;
import java.util.Map;
import java.util.Set;
import javax.net.ssl.SSLException;
import org.apache.cxf.transport.http.HTTPException;

/**
 * Why an exchange with OLIS over HL7 did not succeed, in the fixed categories that the transaction log keeps and in
 * words for the administrator. No category, code or text contains anything from a message.
 *
 * @since 2026-12-25
 */
public final class OlisFailureCause {

    /** CARLOS lacks something that OLIS requires in the query, so nothing was sent and nothing is in the log. */
    public static final String QUERY_INCOMPLETE = "QUERY_INCOMPLETE";
    /** The clinic's or OLIS's certificate is past its last day. */
    static final String CERTIFICATE_EXPIRED = "CERTIFICATE_EXPIRED";
    /** One side did not accept the other's certificate. */
    static final String CERTIFICATE_REFUSED = "CERTIFICATE_REFUSED";
    /** No secured connection could be made, or the query could not be signed, for another reason. */
    static final String TLS_OR_SIGNATURE_ERROR = "TLS_OR_SIGNATURE_ERROR";
    static final String HOST_UNKNOWN = "HOST_UNKNOWN";
    static final String TIMEOUT = "TIMEOUT";
    static final String CONNECTION_CLOSED = "CONNECTION_CLOSED";
    static final String TRANSPORT_ERROR = "TRANSPORT_ERROR";
    /** A server answered with an HTTP status and without a SOAP message. */
    static final String HTTP_ERROR = "HTTP_ERROR";
    static final String SOAP_FAULT = "SOAP_FAULT";
    static final String RESPONSE_TOO_LARGE = "SOAP_RESPONSE_TOO_LARGE";
    /** OLIS answered with an entry in the error list of the signed message; the code holds its number. */
    static final String OLIS_ERROR = "OLIS_ERROR";
    static final String REPLY_NOT_SIGNED = "REPLY_NOT_SIGNED";
    static final String REPLY_ALTERED = "REPLY_ALTERED";
    static final String REPLY_SIGNER_UNKNOWN = "REPLY_SIGNER_UNKNOWN";
    static final String REPLY_SIGNER_EXPIRED = "REPLY_SIGNER_EXPIRED";
    static final String REPLY_TRANSACTION_MISMATCH = "REPLY_TRANSACTION_MISMATCH";

    static final String NO_ANSWER_IN_TIME = "NO_ANSWER_IN_TIME";

    /** For the outage alert: what an administrator can act on. Which side's certificate it is stands in the log. */
    private static final Map<String, String> WORDS = Map.ofEntries(
            Map.entry(QUERY_INCOMPLETE, "CARLOS could not write the query; check the system and conformance identifiers"
                    + " in the settings, and the polling target: provider number, licence type,"
                    + " licence or facility number"),
            Map.entry(CERTIFICATE_EXPIRED, "a certificate has expired; the transaction log says whose"),
            Map.entry(CERTIFICATE_REFUSED, "a certificate was refused; the transaction log says whose"),
            Map.entry(TLS_OR_SIGNATURE_ERROR, "no secured connection, or the query could not be signed;"
                    + " one possible reason is that OLIS does not accept the clinic's certificate"),
            Map.entry(HOST_UNKNOWN, "the host name of the OLIS address is unknown"),
            Map.entry(TIMEOUT, "OLIS did not answer in time"),
            Map.entry(CONNECTION_CLOSED, "the connection was closed without an answer;"
                    + " one possible reason is that OLIS does not accept the clinic's certificate"),
            Map.entry(TRANSPORT_ERROR, "the connection to OLIS could not be made"),
            Map.entry(HTTP_ERROR, "a server answered with an HTTP error"),
            Map.entry(SOAP_FAULT, "OLIS answered with a SOAP fault"),
            Map.entry(RESPONSE_TOO_LARGE, "the answer is larger than the limit in the OLIS settings"),
            Map.entry(OLIS_ERROR, "OLIS reported an error with the message; the transaction log has its number"),
            Map.entry(REPLY_NOT_SIGNED, "the answer has no signature that CARLOS can read"),
            Map.entry(REPLY_ALTERED, "the answer was changed after it was signed"),
            Map.entry(REPLY_SIGNER_UNKNOWN,
                    "the answer is signed by someone whom the trusted certificates in the OLIS settings do not cover"),
            Map.entry(REPLY_TRANSACTION_MISMATCH, "the answer belongs to another query"),
            Map.entry(REPLY_SIGNER_EXPIRED, "the certificate that signed the answer has expired or is not valid yet"));

    private static final Set<String> CERTIFICATE_PROBLEMS = Set.of(CERTIFICATE_EXPIRED, CERTIFICATE_REFUSED,
            TLS_OR_SIGNATURE_ERROR, REPLY_NOT_SIGNED, REPLY_ALTERED, REPLY_SIGNER_UNKNOWN, REPLY_SIGNER_EXPIRED);

    private OlisFailureCause() {
    }

    /**
     * Names the cause of an exception that sending the query ended with.
     *
     * @param failure Throwable what the HTTP or SOAP library threw, or {@code null} when it ended without an answer
     * @param secured boolean whether the TLS handshake with OLIS was complete
     * @return OlisTransportException with category and diagnostic code; the given failure is its cause
     */
    static OlisTransportException of(Throwable failure, boolean secured) {
        OlisTransportException named = find(failure, OlisTransportException.class);
        if (named != null) {
            return named;
        }
        if (find(failure, SocketTimeoutException.class) != null) {
            return named(TIMEOUT, secured ? NO_ANSWER_IN_TIME : "CONNECT_TIMED_OUT", failure);
        }
        if (find(failure, UnknownHostException.class) != null) {
            return named(HOST_UNKNOWN, "DNS_RESOLUTION_FAILED", failure);
        }
        if (find(failure, CertificateExpiredException.class) != null) {
            return named(CERTIFICATE_EXPIRED, "SERVER_CERTIFICATE_EXPIRED", failure);
        }
        if (find(failure, GeneralSecurityException.class) != null) {
            return named(CERTIFICATE_REFUSED, "SERVER_CERTIFICATE_REFUSED", failure);
        }
        if (find(failure, ConnectException.class) != null || find(failure, NoRouteToHostException.class) != null) {
            return named(TRANSPORT_ERROR, "CONNECTION_REFUSED", failure);
        }
        SSLException tls = find(failure, SSLException.class);
        OlisTransportException refusal = tls == null ? null : refusalOf(tls, failure);
        if (refusal != null) {
            return refusal;
        }
        if (secured) {
            return named(CONNECTION_CLOSED, "CLOSED_WITHOUT_ANSWER", failure);
        }
        if (tls != null) {
            return named(TLS_OR_SIGNATURE_ERROR, "TLS_HANDSHAKE_FAILED", failure);
        }
        return find(failure, SocketException.class) != null
                ? named(TLS_OR_SIGNATURE_ERROR, "CLOSED_DURING_HANDSHAKE", failure)
                : named(TRANSPORT_ERROR, "SOAP_DISPATCH_FAILED", failure);
    }

    /**
     * Names the text for a clinician whose search failed. The administrator gets more words and the code in the log.
     *
     * @param category String category of a failed exchange or of an answer that could not be used
     * @return String key of the message resources
     */
    public static String messageKey(String category) {
        return switch (category == null ? "" : category) {
            case TIMEOUT, CONNECTION_CLOSED -> "olis.search.failure.noAnswer";
            case HOST_UNKNOWN, TRANSPORT_ERROR, HTTP_ERROR -> "olis.search.failure.noConnection";
            case CERTIFICATE_EXPIRED, CERTIFICATE_REFUSED, TLS_OR_SIGNATURE_ERROR -> "olis.search.failure.certificate";
            case REPLY_NOT_SIGNED, REPLY_ALTERED, REPLY_SIGNER_UNKNOWN, REPLY_SIGNER_EXPIRED,
                    REPLY_TRANSACTION_MISMATCH -> "olis.search.failure.notTrusted";
            case RESPONSE_TOO_LARGE -> "olis.search.failure.tooLarge";
            default -> "olis.search.failure.unusable";
        };
    }

    /** The status of an answer that the SOAP library did not hand on, or {@code null} when no server answered. */
    static Integer httpStatusOf(Throwable failure) {
        HTTPException http = find(failure, HTTPException.class);
        return http == null ? null : http.getResponseCode();
    }

    /**
     * Whether the connection to OLIS may have stood when the exchange failed, so that OLIS may have acted on the query.
     *
     * @param failure OlisTransportException from the transport
     * @return boolean {@code false} when the query certainly never left the clinic
     */
    public static boolean mayHaveReachedOlis(OlisTransportException failure) {
        return NO_ANSWER_IN_TIME.equals(failure.getDiagnosticCode())
                || CONNECTION_CLOSED.equals(failure.getErrorCategory());
    }

    /**
     * Whether a certificate or signature is the matter, which waiting does not repair.
     *
     * @param category String error category, or {@code null}
     * @return boolean {@code true} for the categories about certificates and signatures
     */
    public static boolean isCertificateProblem(String category) {
        return category != null && CERTIFICATE_PROBLEMS.contains(category);
    }

    /**
     * Says a category in words.
     *
     * @param category String error category, or {@code null}
     * @return String the explanation, or an empty text for a category of another part of CARLOS
     */
    public static String inWords(String category) {
        return category == null ? "" : WORDS.getOrDefault(category, "");
    }

    /** The server's TLS alert is only in the message text; the JDK has no field for it. */
    private static OlisTransportException refusalOf(SSLException tls, Throwable failure) {
        String text = String.valueOf(tls.getMessage());
        if (!text.contains("Received fatal alert")) {
            return null;
        }
        if (text.contains("certificate_expired")) {
            return named(CERTIFICATE_EXPIRED, "CLIENT_CERTIFICATE_EXPIRED", failure);
        }
        return text.contains("certificate") || text.contains("unknown_ca") || text.contains("access_denied")
                ? named(CERTIFICATE_REFUSED, "CLIENT_CERTIFICATE_REFUSED", failure)
                : null;
    }

    private static <T extends Throwable> T find(Throwable failure, Class<T> type) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return type.cast(cause);
            }
        }
        return null;
    }

    private static OlisTransportException named(String category, String code, Throwable failure) {
        String words = inWords(category);
        return new OlisTransportException(category, code, "OLIS query over HL7 failed: " + words, failure);
    }
}
