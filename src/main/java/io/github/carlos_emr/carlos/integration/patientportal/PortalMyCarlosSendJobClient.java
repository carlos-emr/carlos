/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The upload-sync job's five portal routes (issue #282 slices 1e and 2a): claim the patients' sealed sends,
 * fetch each one's envelope and chunks under the claim's lease, report a signed result, and read the upload
 * requests that closed without a send (declined by the patient, or expired).
 *
 * <p>Every request field, limit and answer is the portal's pinned route file
 * ({@code send-job-routes-v2.json}, copied byte for byte into the test resources), and the unit test
 * drives this class through every answer in it. This class is the parsing and checking only: the
 * {@link Exchange} signs and sends, so nothing here holds a key, a URL or a database transaction.
 *
 * <p>Two "not found" answers mean different things and are kept apart. {@code {"detail":"not_found"}}
 * (underscore) is about one send: its lease lapsed, its token is wrong, or it is gone, so the job moves on
 * to the next one. {@code {"detail":"not found"}} (a space) and {@code 403 {"detail":"permission denied"}}
 * are the portal refusing the caller: the route is not open or the key is not upload-sync's. That is
 * configuration, never one send's fault, so it throws {@link JobRefused} and the whole run stops.
 *
 * <p>Anything the route file does not list (another status, an extra field, a wrong type, a body over its
 * bound) throws {@link ContractBroken}. Exception messages never carry a send id, a token or a body.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendJobClient {

    static final String ROOT = "/internal/carlos/mycarlos/sends";
    static final String CLOSED_PATH = "/internal/carlos/mycarlos/upload-requests/closed";
    static final String LEASE_HEADER = "X-MyCarlos-Lease-Token";
    static final int CLAIM_LIMIT_MAX = 20;
    static final int CLOSED_LIMIT_MAX = 100;
    static final int LEASE_SECONDS_MIN = 30;
    static final int LEASE_SECONDS_MAX = 3600;
    static final int ACK_TEXT_MAX = 6144;
    /** A sealed chunk is at most one plain chunk plus its tag. */
    static final long CHUNK_SEALED_MAX = PortalMyCarlosSendEnvelope.CHUNK_PLAIN_MAX + PortalMyCarlosSendEnvelope.AEAD_TAG;
    private static final int JSON_ANSWER_MAX = 1024 * 1024;
    private static final Pattern LEASE_TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern COMPACT = Pattern.compile("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final Pattern BASE64URL = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern REQUEST_REF = Pattern.compile(PortalMyCarlosSendContract.OPAQUE_REF_REGEX);
    /** The route field carrying a claimed send's lease. */
    private static final String LEASE_TOKEN_FIELD = "lease_token";
    /** The route field carrying a send's or a closed request's state. */
    private static final String STATE = "state";
    private static final Set<String> CLAIMED_FIELDS = Set.of("id", STATE, "outer", LEASE_TOKEN_FIELD, "lease_expires_at");
    private static final Set<String> CLOSED_FIELDS = Set.of("request_ref", STATE, "closed_at", "seq");
    private static final Set<String> CLOSED_STATES = Set.of("declined", "expired");
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    /** One HTTP exchange, signed by the upload-sync job. Returns whatever status the portal answered. */
    @FunctionalInterface
    interface Exchange {
        /**
         * @param leaseToken the lease header's value, or {@code null} for the claim and result routes,
         *                   which carry no header (the result's token is in its body)
         * @param body the exact request bytes; empty for a GET
         */
        Answer call(String method, String path, String leaseToken, byte[] body) throws IOException;
    }

    /** A portal answer as it came: status, content type (may be null) and bytes. */
    record Answer(int status, String contentType, byte[] body) {
        Answer {
            body = body == null ? new byte[0] : body.clone();
        }

        @Override
        public byte[] body() {
            return body.clone();
        }

        /** Two answers are equal when status, content type and the body's bytes are. */
        @Override
        public boolean equals(Object other) {
            return other instanceof Answer that && status == that.status
                    && Objects.equals(contentType, that.contentType) && Arrays.equals(body, that.body);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(status, contentType) + Arrays.hashCode(body);
        }

        @Override
        public String toString() {
            return "SendJobAnswer[" + status + ", REDACTED]";
        }
    }

    /** One claimed send. {@code outer} is the outer record's exact signed bytes. */
    record Claimed(long id, String state, byte[] outer, String leaseToken, long leaseExpiresAt) {
        Claimed {
            outer = outer.clone();
        }

        @Override
        public byte[] outer() {
            return outer.clone();
        }

        /** Compares the outer record by its bytes. */
        @Override
        public boolean equals(Object other) {
            return other instanceof Claimed that && id == that.id && leaseExpiresAt == that.leaseExpiresAt
                    && Objects.equals(state, that.state) && Objects.equals(leaseToken, that.leaseToken)
                    && Arrays.equals(outer, that.outer);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(id, state, leaseToken, leaseExpiresAt) + Arrays.hashCode(outer);
        }

        @Override
        public String toString() {
            return "ClaimedSend[REDACTED]";
        }
    }

    /**
     * One upload request that closed at the portal without a send. {@code closedAt} is the decline's time, or
     * the request's own expiry; {@code seq} is the portal's number for it, unique in the clinic.
     */
    record Closed(String requestRef, String state, long closedAt, long seq) {
        @Override
        public String toString() {
            return "ClosedRequest[" + state + ", REDACTED]";
        }
    }

    /** One page of closed requests, in {@code seq} order, and the cursor for the next call. */
    record ClosedPage(List<Closed> requests, long after) {
        ClosedPage {
            requests = List.copyOf(requests);
        }
    }

    /** What the portal said to a result. */
    enum ResultAnswer {
        /** Stored now. */
        RECORDED,
        /** The same outcome and ack bytes were already stored (a repeat after a lost answer). */
        ALREADY_RECORDED,
        /** Unknown id, another clinic's send, or a wrong token. */
        NOT_FOUND,
        /** An outcome the send's state does not allow, or another result after filed or refused. */
        CONFLICT,
        /** The lease ran out first; the send can be claimed again. */
        LEASE_EXPIRED,
        /** The portal could not match the ack to this send and outcome. */
        BAD_ACK
    }

    /** The portal refused the caller itself (403 permission denied, or 404 "not found" with a space). */
    static final class JobRefused extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        JobRefused() {
            super("the portal refused the upload-sync job");
        }
    }

    /** The portal answered something its pinned route file does not list. */
    static final class ContractBroken extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        ContractBroken(String what) {
            super("upload-sync answer breaks the route contract: " + what);
        }
    }

    private final Exchange exchange;

    PortalMyCarlosSendJobClient(Exchange exchange) {
        this.exchange = Objects.requireNonNull(exchange);
    }

    /** Claims up to {@code limit} sends for {@code leaseSeconds}; an empty list when there is nothing. */
    List<Claimed> claim(int limit, int leaseSeconds) throws IOException {
        if (limit < 1 || limit > CLAIM_LIMIT_MAX || leaseSeconds < LEASE_SECONDS_MIN || leaseSeconds > LEASE_SECONDS_MAX) {
            throw new IllegalArgumentException("claim limits");
        }
        ObjectNode body = JSON.createObjectNode().put("limit", limit).put("lease_seconds", leaseSeconds);
        Answer answer = exchange.call("POST", ROOT + "/claim", null, bytes(body));
        refusedCaller(answer);
        if (answer.status() != 200) throw new ContractBroken("claim status");
        return claimed(answer.body(), limit);
    }

    /** The sealed envelope's stored bytes, or empty when this send is not held under {@code leaseToken}. */
    Optional<byte[]> envelope(long id, String leaseToken) throws IOException {
        return sealed(ROOT + "/" + id(id) + "/envelope", leaseToken, PortalMyCarlosSendOuter.ENVELOPE_SEALED_MAX);
    }

    /** One sealed chunk's stored bytes, or empty when this send is not held under {@code leaseToken}. */
    Optional<byte[]> chunk(long id, int attachment, int index, String leaseToken) throws IOException {
        if (attachment < 0 || attachment >= PortalMyCarlosSendContract.ATTACHMENTS_MAX
                || index < 0 || index >= PortalMyCarlosSendOuter.CHUNKS_PER_ATTACHMENT_MAX) {
            throw new IllegalArgumentException("chunk position");
        }
        return sealed(ROOT + "/" + id(id) + "/attachments/" + attachment + "/chunks/" + index, leaseToken,
                CHUNK_SEALED_MAX);
    }

    /**
     * Reports {@code outcome} with its signed compact {@code ack}. The caller sends the ack bytes it stored,
     * never a fresh signature, so a repeat after a lost answer is {@link ResultAnswer#ALREADY_RECORDED}.
     */
    ResultAnswer result(long id, String leaseToken, String outcome, String ack) throws IOException {
        token(leaseToken);
        if (!Set.of("collected", "filed", "refused").contains(outcome)) throw new IllegalArgumentException("outcome");
        if (ack == null || ack.length() < 3 || ack.length() > ACK_TEXT_MAX || !COMPACT.matcher(ack).matches()) {
            throw new IllegalArgumentException("ack");
        }
        ObjectNode body = JSON.createObjectNode().put(LEASE_TOKEN_FIELD, leaseToken).put("outcome", outcome).put("ack", ack);
        Answer answer = exchange.call("POST", ROOT + "/" + id(id) + "/result", null, bytes(body));
        refusedCaller(answer);
        switch (answer.status()) {
            case 200 -> {
                JsonNode root = object(answer.body());
                fields(root, Set.of(STATE, "recorded"));
                JsonNode state = root.get(STATE);
                JsonNode recorded = root.get("recorded");
                if (!state.isTextual() || !outcome.equals(state.textValue()) || !recorded.isBoolean()) {
                    throw new ContractBroken("result body");
                }
                return recorded.booleanValue() ? ResultAnswer.RECORDED : ResultAnswer.ALREADY_RECORDED;
            }
            case 404 -> {
                detail(answer, "not_found");
                return ResultAnswer.NOT_FOUND;
            }
            case 409 -> {
                String detail = detail(answer, "conflict", "lease_expired");
                return "conflict".equals(detail) ? ResultAnswer.CONFLICT : ResultAnswer.LEASE_EXPIRED;
            }
            case 422 -> {
                detail(answer, "bad_ack");
                return ResultAnswer.BAD_ACK;
            }
            default -> throw new ContractBroken("result status");
        }
    }

    /**
     * Up to {@code limit} requests that closed without a send after the cursor {@code after} (0 to start). The
     * same call is the portal's expiry sweep, so a request whose time ran out is listed by it too.
     */
    ClosedPage closed(long after, int limit) throws IOException {
        if (after < 0 || limit < 1 || limit > CLOSED_LIMIT_MAX) throw new IllegalArgumentException("closed page");
        ObjectNode body = JSON.createObjectNode().put("after", after).put("limit", limit);
        Answer answer = exchange.call("POST", CLOSED_PATH, null, bytes(body));
        refusedCaller(answer);
        if (answer.status() != 200) throw new ContractBroken("closed status");
        return closedPage(answer.body(), after, limit);
    }

    /**
     * The page as the route file pins it: each request's {@code seq} above the cursor and above the one before,
     * no reference twice, and the answer's {@code after} the last {@code seq} (the cursor unchanged when the
     * page is empty), so a cursor stored from it never skips or repeats a request.
     */
    static ClosedPage closedPage(byte[] answer, long after, int limit) {
        JsonNode root = object(answer);
        fields(root, Set.of("requests", "after"));
        JsonNode requests = root.get("requests");
        JsonNode next = root.get("after");
        if (!requests.isArray() || requests.size() > limit) throw new ContractBroken("closed list");
        List<Closed> result = new ArrayList<>();
        Set<String> refs = new HashSet<>();
        long last = after;
        for (JsonNode request : requests) {
            if (!request.isObject()) throw new ContractBroken("closed request");
            fields(request, CLOSED_FIELDS);
            JsonNode ref = request.get("request_ref");
            if (!ref.isTextual() || !REQUEST_REF.matcher(ref.textValue()).matches() || !refs.add(ref.textValue())) {
                throw new ContractBroken("closed request ref");
            }
            JsonNode state = request.get(STATE);
            if (!state.isTextual() || !CLOSED_STATES.contains(state.textValue())) throw new ContractBroken("closed state");
            JsonNode closedAt = request.get("closed_at");
            if (!closedAt.isIntegralNumber() || !closedAt.canConvertToLong() || closedAt.longValue() < 1) {
                throw new ContractBroken("closed time");
            }
            JsonNode seq = request.get("seq");
            if (!seq.isIntegralNumber() || !seq.canConvertToLong() || seq.longValue() <= last) {
                throw new ContractBroken("closed seq");
            }
            last = seq.longValue();
            result.add(new Closed(ref.textValue(), state.textValue(), closedAt.longValue(), last));
        }
        if (!next.isIntegralNumber() || !next.canConvertToLong() || next.longValue() != last) {
            throw new ContractBroken("closed cursor");
        }
        return new ClosedPage(result, last);
    }

    private Optional<byte[]> sealed(String path, String leaseToken, long max) throws IOException {
        token(leaseToken);
        Answer answer = exchange.call("GET", path, leaseToken, new byte[0]);
        refusedCaller(answer);
        if (answer.status() == 404) {
            detail(answer, "not_found");
            return Optional.empty();
        }
        if (answer.status() != 200) throw new ContractBroken("sealed part status");
        if (!"application/octet-stream".equals(mediaType(answer.contentType()))) {
            throw new ContractBroken("sealed part content type");
        }
        byte[] body = answer.body();
        if (body.length == 0 || body.length > max) throw new ContractBroken("sealed part size");
        return Optional.of(body);
    }

    static List<Claimed> claimed(byte[] answer, int limit) {
        JsonNode root = object(answer);
        fields(root, Set.of("sends"));
        JsonNode sends = root.get("sends");
        if (!sends.isArray() || sends.size() > limit) throw new ContractBroken("claim list");
        List<Claimed> result = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        for (JsonNode send : sends) {
            if (!send.isObject()) throw new ContractBroken("claimed send");
            fields(send, CLAIMED_FIELDS);
            JsonNode id = send.get("id");
            if (!id.isIntegralNumber() || !id.canConvertToLong() || id.longValue() < 1 || id.longValue() > Integer.MAX_VALUE
                    || !ids.add(id.longValue())) {
                throw new ContractBroken("claimed id");
            }
            JsonNode state = send.get(STATE);
            if (!state.isTextual() || !Set.of("received", "collected").contains(state.textValue())) {
                throw new ContractBroken("claimed state");
            }
            JsonNode token = send.get(LEASE_TOKEN_FIELD);
            if (!token.isTextual() || !LEASE_TOKEN.matcher(token.textValue()).matches()) {
                throw new ContractBroken("claimed lease token");
            }
            JsonNode expires = send.get("lease_expires_at");
            if (!expires.isIntegralNumber() || !expires.canConvertToLong() || expires.longValue() < 1) {
                throw new ContractBroken("claimed lease expiry");
            }
            result.add(new Claimed(id.longValue(), state.textValue(), outer(send.get("outer")), token.textValue(),
                    expires.longValue()));
        }
        return List.copyOf(result);
    }

    private static byte[] outer(JsonNode outer) {
        // Unpadded base64url of at most the outer record's bound: 4 characters carry 3 bytes.
        if (!outer.isTextual() || outer.textValue().isEmpty()
                || outer.textValue().length() > (PortalMyCarlosSendOuter.MAX_BYTES * 4 + 2) / 3
                || !BASE64URL.matcher(outer.textValue()).matches() || outer.textValue().length() % 4 == 1) {
            throw new ContractBroken("claimed outer");
        }
        byte[] bytes = Base64.getUrlDecoder().decode(outer.textValue());
        // The decoder accepts non-zero trailing bits, so a re-encode must give the same text back.
        if (bytes.length > PortalMyCarlosSendOuter.MAX_BYTES
                || !Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(outer.textValue())) {
            throw new ContractBroken("claimed outer");
        }
        return bytes;
    }

    /** 403 permission denied, or 404 "not found" with a space: the caller, not the send. */
    private static void refusedCaller(Answer answer) {
        if (answer.status() == 403 && "permission denied".equals(detailOrNull(answer))) throw new JobRefused();
        if (answer.status() == 404 && "not found".equals(detailOrNull(answer))) throw new JobRefused();
        if (answer.status() == 403) throw new ContractBroken("forbidden body");
    }

    private static String detail(Answer answer, String... allowed) {
        String detail = detailOrNull(answer);
        if (detail == null || !List.of(allowed).contains(detail)) throw new ContractBroken("detail");
        return detail;
    }

    private static String detailOrNull(Answer answer) {
        try {
            JsonNode root = object(answer.body());
            fields(root, Set.of("detail"));
            return root.get("detail").isTextual() ? root.get("detail").textValue() : null;
        } catch (ContractBroken notADetail) {
            return null;
        }
    }

    private static JsonNode object(byte[] body) {
        if (body.length == 0 || body.length > JSON_ANSWER_MAX) throw new ContractBroken("body size");
        try {
            JsonNode root = JSON.readTree(body);
            if (root == null || !root.isObject()) throw new ContractBroken("body shape");
            return root;
        } catch (IOException notJson) {
            throw new ContractBroken("body is not JSON");
        }
    }

    private static void fields(JsonNode node, Set<String> names) {
        Set<String> seen = new HashSet<>();
        for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) seen.add(it.next());
        if (!seen.equals(names)) throw new ContractBroken("fields");
    }

    /** The media type before any parameter, as sent: the portal sends it in lower case, so no case folding. */
    private static String mediaType(String contentType) {
        if (contentType == null) return null;
        int semicolon = contentType.indexOf(';');
        return (semicolon < 0 ? contentType : contentType.substring(0, semicolon)).trim();
    }

    private static String id(long id) {
        if (id < 1 || id > Integer.MAX_VALUE) throw new IllegalArgumentException("send id");
        return Long.toString(id);
    }

    private static void token(String leaseToken) {
        if (leaseToken == null || !LEASE_TOKEN.matcher(leaseToken).matches()) throw new IllegalArgumentException("lease token");
    }

    private static byte[] bytes(ObjectNode body) {
        try {
            return JSON.writeValueAsBytes(body);
        } catch (IOException impossible) {
            throw new IllegalStateException("request body", impossible);
        }
    }
}
