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
package io.github.carlos_emr.carlos.clinical.summary;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * What makes one saved summary "the same summary": the exact document bytes, and everything about the pipeline that
 * could change what the model writes. A row is current only for an equal key; any difference (a new version of the
 * document, a new prompt, schema, contract or model) makes the older row stale.
 *
 * <p>Build it only with {@link #of}: the interactive button and the scheduled planner (S3) both use that one factory,
 * so they can never compute the key differently and miss each other's rows.</p>
 *
 * @param documentNo the document
 * @param sourceSha256 lower-case hex SHA-256 of the document's ORIGINAL bytes (not the extracted text), the value the
 *     reviewed-summary binding already binds an approval to
 * @param pipelineVersion the host's summary contract version
 * @param promptVersion SHA-256 of the prompt and output schema the request carries
 * @param modelIdentity the agent's cache identity (for Ollama, the model tag and its digest)
 * @param noticeLanguage the BCP 47 tag of the language the summary's fixed notices are in
 * @since 2026-12-03
 */
public record DocumentSummaryKey(int documentNo, String sourceSha256, String pipelineVersion, String promptVersion,
        String modelIdentity, String noticeLanguage) {
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern LANGUAGE = Pattern.compile("[a-z]{2,3}(-[A-Za-z0-9]{1,8}){0,3}");
    /** Longest model identity the table stores. */
    public static final int MAX_MODEL_IDENTITY = 255;

    /** Validates every field, so a malformed key never reaches the database or the sealing AAD. */
    public DocumentSummaryKey {
        if (documentNo <= 0) throw new IllegalArgumentException("A document number is not positive");
        if (sourceSha256 == null || !SHA256.matcher(sourceSha256).matches()) {
            throw new IllegalArgumentException("A source SHA-256 is not 64 lower-case hex digits");
        }
        if (pipelineVersion == null || pipelineVersion.isBlank() || pipelineVersion.length() > 64) {
            throw new IllegalArgumentException("A pipeline version is required (at most 64 characters)");
        }
        if (promptVersion == null || !SHA256.matcher(promptVersion).matches()) {
            throw new IllegalArgumentException("A prompt version is not 64 lower-case hex digits");
        }
        if (modelIdentity == null || modelIdentity.isBlank() || modelIdentity.length() > MAX_MODEL_IDENTITY) {
            throw new IllegalArgumentException("A model identity is required (at most " + MAX_MODEL_IDENTITY + " characters)");
        }
        if (noticeLanguage == null || !LANGUAGE.matcher(noticeLanguage).matches()) {
            throw new IllegalArgumentException("A notice language is not a language tag");
        }
    }

    /**
     * The one way to build a key.
     *
     * @param documentNo the document
     * @param originalBytesSha256 SHA-256 of the document's original bytes, as read for the summary
     * @param agent the configured document agent
     * @param patientNoticeLanguage the PATIENT's notice language, from
     *     {@link DocumentSummaryReviewBinding#noticeLanguage(String, String)} (never the viewer's locale: the background
     *     planner has no viewer, and both paths must compute the same key); anything not in
     *     {@link DocumentSummaryReviewBinding#NOTICE_LANGUAGES} counts as {@code en}
     * @return the key, or empty when the agent cannot name the model it runs (no cache identity): such a summary is
     *     shown but never saved, since a later model could not be told apart from it
     * @throws IOException when the agent cannot be asked for its identity, or the prompt resources cannot be read
     */
    public static Optional<DocumentSummaryKey> of(int documentNo, String originalBytesSha256, ClinicalSummaryAgent agent,
            String patientNoticeLanguage) throws IOException {
        String model = agent.cacheIdentity();
        if (model == null || model.isBlank() || model.length() > MAX_MODEL_IDENTITY) return Optional.empty();
        String language = patientNoticeLanguage != null
                && DocumentSummaryReviewBinding.NOTICE_LANGUAGES.contains(patientNoticeLanguage) ? patientNoticeLanguage : "en";
        return Optional.of(new DocumentSummaryKey(documentNo, originalBytesSha256, currentPipelineVersion(),
                currentPromptVersion(), model, language));
    }

    /** The contract version, with the workflow name so another workflow's rows can never match. */
    static String currentPipelineVersion() {
        return "single-document-summary/" + ClinicalSummaryAgentProtocol.VERSION;
    }

    /** SHA-256 over the prompt and the output schema, the two resources every request carries. */
    static String currentPromptVersion() throws IOException {
        MessageDigest digest = sha256();
        for (String resource : new String[] {"document-summary-prompt.txt", "document-summary-schema.json"}) {
            byte[] content = ClinicalSummaryAgentProtocol.resource(resource).getBytes(StandardCharsets.UTF_8);
            // Length-prefixed, so moving a byte from one resource to the other changes the hash.
            digest.update(Integer.toString(content.length).getBytes(StandardCharsets.US_ASCII));
            digest.update((byte) ':');
            digest.update(content);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** @return the lower-case hex SHA-256 of {@code bytes}, the form {@link #sourceSha256()} takes */
    public static String sha256Hex(byte[] bytes) {
        return HexFormat.of().formatHex(sha256().digest(bytes));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
