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
package io.github.carlos_emr.carlos.fax.provider;

import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.apache.hc.core5.util.Timeout;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Fax provider client implementation for direct SRFax API integration.
 *
 * <p>This implementation uses the SRFax HTTP form-based API. The endpoint URL defaults to
 * {@link #DEFAULT_SRFAX_API_URL} but can be overridden via the {@code srfax.api.url} property
 * in carlos.properties. Credentials are mapped from fax config fields as follows:</p>
 * <ul>
 *   <li><strong>access_id</strong>: {@link FaxConfig#getFaxUser()} (SRFax account number)</li>
 *   <li><strong>access_pwd</strong>: {@link FaxConfig#getFaxPasswd()} (SRFax account password)</li>
 * </ul>
 *
 * <p><strong>SRFax API Reference:</strong>
 * <a href="https://www.srfax.com/developers/internet-fax-api/getting-started/">
 * https://www.srfax.com/developers/internet-fax-api/getting-started/</a></p>
 *
 * @since 2026-02-11
 */
@Component
public class SRFaxProviderClient implements FaxProviderClient {

    /** Default SRFax API endpoint, used when srfax.api.url is not configured in properties. */
    public static final String DEFAULT_SRFAX_API_URL = "https://www.srfax.com/SRF_SecWebSvc.php";

    private static final String ACTION_QUEUE_FAX = "Queue_Fax";
    private static final String ACTION_GET_INBOX = "Get_Fax_Inbox";
    private static final String ACTION_RETRIEVE_FAX = "Retrieve_Fax";
    private static final String ACTION_GET_STATUS = "Get_FaxStatus";
    private static final String ACTION_UPDATE_VIEWED = "Update_Viewed_Status";
    private static final String ACTION_STOP_FAX = "Stop_Fax";

    /** How SRFax writes the arrival of a received fax. */
    private static final DateTimeFormatter ARRIVAL_TIME = new DateTimeFormatterBuilder().parseCaseInsensitive()
            .appendPattern("MMM d/[uuuu][uu] h:mm a").toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT);

    private static final Logger logger = MiscUtils.getLogger();

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Test-only endpoint override. Production resolution stays in {@link #getSrfaxApiUrl()},
     * which enforces the srfax.com HTTPS allow-list; this field bypasses that only for
     * transport tests against a local mock server and is never set in the Spring-managed bean.
     */
    private final String apiUrlOverrideForTest;

    public SRFaxProviderClient() {
        this.apiUrlOverrideForTest = null;
    }

    /** Package-private test constructor: points the client at a local mock HTTP endpoint. */
    SRFaxProviderClient(String apiUrlOverrideForTest) {
        this.apiUrlOverrideForTest = apiUrlOverrideForTest;
    }

    /**
     * Returns the SRFax API endpoint URL. Defaults to {@link #DEFAULT_SRFAX_API_URL} and
     * can only be overridden via {@code srfax.api.url} in carlos.properties.
     *
     * <p>The override must point to an official srfax.com domain. Any other value is rejected
     * with a warning log and the default is used instead. This prevents SSRF or credential
     * theft via admin-configured URLs.</p>
     */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    private String getSrfaxApiUrl() {
        if (apiUrlOverrideForTest != null) {
            return apiUrlOverrideForTest;
        }
        String configured = CarlosProperties.getInstance().getProperty("srfax.api.url");
        if (configured != null && !configured.trim().isEmpty()) {
            String trimmed = configured.trim();
            try {
                java.net.URI uri = new java.net.URI(trimmed);
                String host = uri.getHost();
                if (host != null
                        && (host.equalsIgnoreCase("srfax.com") || host.toLowerCase().endsWith(".srfax.com"))
                        && "https".equalsIgnoreCase(uri.getScheme())) {
                    return trimmed;
                }
            } catch (java.net.URISyntaxException e) {
                logger.warn("Configured SRFax API URL is invalid; using default: {}", LogSafe.exceptionTrace(e));
                return DEFAULT_SRFAX_API_URL;
            }
            logger.warn("Configured srfax.api.url '{}' is not a valid srfax.com HTTPS endpoint - using default", trimmed);
        }
        return DEFAULT_SRFAX_API_URL;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public FaxConfig.ProviderType getProviderType() {
        return FaxConfig.ProviderType.SRFAX;
    }

    /**
     * Sends an outbound fax through SRFax.
     *
     * <p>The document is sent as base64 content with the resolved queue destination.</p>
     */
    @Override
    public FaxJob sendFax(FaxConfig faxConfig, FaxJob faxJob, Path filePath, PhoneNumber destination) throws FaxProviderException {
        requireMatchingProviderType(faxConfig);
        validateCredentials(faxConfig);

        try {
            // Validate required fields before expensive file I/O
            if (destination.isEmpty()) {
                throw new FaxProviderException("Fax destination number is required but was not provided");
            }
            if (faxConfig.getFaxNumber() == null || faxConfig.getFaxNumber().trim().isEmpty()) {
                throw new FaxProviderException("Caller ID (fax number) is required but was not configured");
            }

            // Log at DEBUG level with masked destination to avoid PHI exposure
            if (logger.isDebugEnabled()) {
                String digits = destination.digits();
                String maskedDestination = digits.length() > 4
                        ? "***" + digits.substring(digits.length() - 4) : "****";
                logger.debug("SRFax send requested destination={}", maskedDestination);
            }

            List<NameValuePair> params = createAuthParams(faxConfig);
            params.add(new BasicNameValuePair("action", ACTION_QUEUE_FAX));
            // SRFax requires a 10-digit caller ID; destinations are normalized to the documented
            // 11-digit North American form, with longer international numbers passed through.
            params.add(new BasicNameValuePair("sCallerID", toCallerId10(faxConfig.getFaxNumber())));
            params.add(new BasicNameValuePair("sSenderEmail", faxConfig.getSenderEmail()));
            params.add(new BasicNameValuePair("sFaxType", "SINGLE"));
            params.add(new BasicNameValuePair("sToFaxNumber", dialDestination(destination)));
            params.add(new BasicNameValuePair("sFileName_1", faxJob.getFile_name()));
            JsonNode root = postDocument(getSrfaxApiUrl(), params, filePath, faxJob.getDocument());
            ensureSuccess(root, "Failed to queue fax with SRFax", true);

            // SRFax returns the FaxDetailsID directly as a flat string in the Result field.
            // Example success response: {"Status":"Success","Result":"12345678"}
            String jobId = textAt(root, "Result");

            FaxJob result = new FaxJob();
            if (jobId == null || jobId.trim().isEmpty()) {
                throw FaxProviderException.unconfirmedSend("SRFax accepted the fax but returned no job id", null);
            }
            try {
                result.setJobId(Long.parseLong(jobId.trim()));
            } catch (NumberFormatException e) {
                throw FaxProviderException.unconfirmedSend("SRFax accepted the fax but returned a non-numeric job id", e);
            }

            result.setStatus(FaxJob.STATUS.SENT);
            if (logger.isInfoEnabled()) {
                logger.info("SRFax send queued providerJobId={}", result.getJobId());
            }
            if (result.getStatusString() == null || result.getStatusString().isEmpty()) {
                result.setStatusString("Queued with SRFax");
            }
            return result;
        } finally {
            faxJob.setDocument(null);
        }
    }

    /**
     * Lists inbound fax headers available in SRFax inbox.
     *
     * <p><strong>Duplicate Prevention Strategy:</strong> This method pulls only unread faxes
     * (sViewedStatus=UNREAD per SRFax API spec) to avoid re-importing documents. Faxes are marked
     * as read after successful local import via {@link #markFaxAsRead(FaxConfig, FaxJob)}.
     * This three-phase approach prevents both duplicates and fax loss: if import fails, the fax
     * remains unread and will be re-fetched on the next poll.</p>
     *
     * @param faxConfig SRFax account configuration with authentication credentials
     * @return list of unread fax jobs available for import
     * @throws FaxProviderException if authentication fails or API request fails
     */
    @Override
    public List<FaxJob> listInboundFaxes(FaxConfig faxConfig) throws FaxProviderException {
        requireMatchingProviderType(faxConfig);
        validateCredentials(faxConfig);

        List<NameValuePair> params = createAuthParams(faxConfig);
        params.add(new BasicNameValuePair("action", ACTION_GET_INBOX));
        // Pull only unread faxes to avoid duplicates (per SRFax API spec: sViewedStatus).
        params.add(new BasicNameValuePair("sViewedStatus", "UNREAD"));

        JsonNode root = postForm(getSrfaxApiUrl(), params);
        ensureSuccess(root, "Failed to fetch SRFax inbox");

        List<FaxJob> result = new ArrayList<>();
        // Per SRFax spec, Result is directly an array of fax property objects.
        JsonNode rows = nodeAt(root, "Result");

        if (rows != null && rows.isArray()) {
            for (JsonNode row : rows) {
                FaxJob faxJob = new FaxJob();
                // An unnamed fax gets the same name at every listing: a failed download is recognized by it.
                String fileName = textOrDefault(row, "FileName", "FaxFileName", "FaxName",
                        "unnamed-" + textOrDefault(row, "EpochTime", "Date", "").replaceAll("\\W+", "-"));
                faxJob.setFile_name(fileName);
                faxJob.setRecipient(textOrDefault(row, "CallerID", "FromFaxNumber", "Unknown"));
                faxJob.setStatus(FaxJob.STATUS.RECEIVED);
                faxJob.setStatusString("Ready for SRFax download");
                faxJob.setStamp(arrivalTime(textAt(row, "Date")));

                // Per SRFax spec, the FaxDetailsID is embedded in the FileName after a pipe character.
                // Example: "20260219124500-1234-1_1|12345678"
                if (fileName.contains("|")) {
                    String faxDetailsId = fileName.substring(fileName.lastIndexOf('|') + 1).trim();
                    if (!faxDetailsId.isEmpty()) {
                        try {
                            faxJob.setJobId(Long.parseLong(faxDetailsId));
                        } catch (NumberFormatException e) {
                            logger.debug("SRFax FileName pipe segment is non-numeric");
                        }
                    }
                }

                result.add(faxJob);
            }
        }

        if (logger.isInfoEnabled()) {
            logger.info("SRFax inbox listed unreadCount={}", result.size());
        }
        return result;
    }

    /**
     * SRFax lists when a fax arrived as, for example, "Apr 30/15 02:45 PM", in the time zone set for
     * the account. Its {@code EpochTime} is shifted by that zone too, so it is not a real epoch time.
     *
     * @return the arrival time, or the time now when SRFax gives none that can be true
     */
    private static Date arrivalTime(String listed) {
        Date now = new Date();
        if (listed == null) {
            return now;
        }
        try {
            Date arrived = Date.from(LocalDateTime.parse(listed.trim(), ARRIVAL_TIME)
                    .atZone(ZoneId.systemDefault()).toInstant());
            return arrived.after(now) ? now : arrived;
        } catch (DateTimeParseException _) {
            return now;
        }
    }

    /**
     * Verifies the SRFax account number / password pair with a read-only inbox probe.
     *
     * <p>Issues the same {@code Get_Fax_Inbox} (unread-only) call the scheduler poll uses, which
     * SRFax rejects with a failed {@code Status} when {@code access_id}/{@code access_pwd} are
     * wrong. Nothing is downloaded or marked read, so the probe is safe to repeat from the
     * admin page. Credentials are never logged.</p>
     */
    @Override
    public void verifyConnection(FaxConfig faxConfig) throws FaxProviderException {
        requireMatchingProviderType(faxConfig);
        validateCredentials(faxConfig);

        List<NameValuePair> params = createAuthParams(faxConfig);
        params.add(new BasicNameValuePair("action", ACTION_GET_INBOX));
        params.add(new BasicNameValuePair("sViewedStatus", "UNREAD"));

        JsonNode root;
        try {
            root = postForm(getSrfaxApiUrl(), params);
        } catch (FaxProviderException e) {
            // SRFax answers a wrong access_id/access_pwd pair with a bare HTTP 401/403 rather
            // than a JSON "Failed" body. Branch on the status carried by postForm(), not on the
            // message text. A 403 is also what an egress proxy, an SRFax-side IP block, or a
            // wrong API URL produce, so say so rather than sending the admin back to the
            // credentials alone.
            if (e.getHttpStatus() == 401) {
                throw new FaxProviderException(
                        "SRFax rejected the account number or password (" + e.getMessage()
                                + "). Check both values in your SRFax portal.", e, 401);
            }
            if (e.getHttpStatus() == 403) {
                throw new FaxProviderException(
                        "SRFax rejected the account number or password (" + e.getMessage()
                                + "). Check both values in your SRFax portal; a proxy or firewall blocking"
                                + " the SRFax API produces the same response.", e, 403);
            }
            throw e;
        }
        // A JSON "Failed" body carries SRFax's own reason (an invalid access code/password,
        // but also account-state or request problems), so keep the prefix neutral and let the
        // provider text say what went wrong. Only the bare 401/403 above is a credential verdict.
        ensureSuccess(root, "SRFax connection test failed");
        logger.info("SRFax connection test succeeded");
    }

    /**
     * Downloads a specific fax document from SRFax without marking it as read.
     *
     * <p>This is the first phase of the three-phase import strategy: download the fax content
     * without side-effects. The fax remains unread on the SRFax server until
     * {@link #markFaxAsRead(FaxConfig, FaxJob)} is called after successful local import.
     * This prevents fax loss if the import fails after download.</p>
     */
    @Override
    public FaxJob downloadFax(FaxConfig faxConfig, FaxJob fax) throws FaxProviderException {
        requireMatchingProviderType(faxConfig);
        validateCredentials(faxConfig);

        logger.debug("SRFax download requested for fax id={}", fax.getId());
        List<NameValuePair> params = createAuthParams(faxConfig);
        params.add(new BasicNameValuePair("action", ACTION_RETRIEVE_FAX));
        params.add(new BasicNameValuePair("sFaxFileName", fax.getFile_name()));
        params.add(new BasicNameValuePair("sDirection", "IN"));  // Required: "IN" for received faxes, "OUT" for sent
        params.add(new BasicNameValuePair("sFaxFormat", "PDF")); // Explicit format request (API defaults to PDF)
        // Mark-as-read is deferred to markFaxAsRead() after successful local import (three-phase strategy).

        try (FaxDownload download = downloadDocument(getSrfaxApiUrl(), params)) {
            ensureSuccess(download.metadata(), "Failed to download SRFax document");
            FaxJob downloaded = new FaxJob(fax);
            downloaded.setDocument(null);
            downloaded.setDocumentPath(download.release());
            downloaded.setStatus(FaxJob.STATUS.RECEIVED);
            downloaded.setStatusString("Downloaded from SRFax");
            logger.info("SRFax download completed");
            return downloaded;
        } catch (IOException e) {
            throw new FaxProviderException("SRFax document download failed", e,
                    FaxProviderException.isTransientNetworkCause(e));
        }
    }

    /**
     * Marks a remote inbound fax as read on the SRFax server after successful local import.
     *
     * <p>This is the second phase of the three-phase import strategy. The {@link #downloadFax}
     * method downloads content without marking as read. This method is called only after the
     * fax has been successfully persisted locally, preventing fax loss if import fails.</p>
     *
     * <p>Uses the dedicated {@code Update_Viewed_Status} action with {@code sMarkasViewed=Y},
     * which flips the read flag without re-transferring the document (the previous
     * {@code Retrieve_Fax}-based approach re-downloaded the full base64 PDF just to set
     * the flag — extra PHI over the wire for no benefit).</p>
     *
     * @param faxConfig SRFax account configuration with authentication credentials
     * @param fax FaxJob fax metadata identifying which fax to mark as read (uses file_name)
     * @throws FaxProviderException when the mark-as-read API call fails
     * @since 2026-02-13
     */
    @Override
    public void markFaxAsRead(FaxConfig faxConfig, FaxJob fax) throws FaxProviderException {
        requireMatchingProviderType(faxConfig);
        validateCredentials(faxConfig);

        List<NameValuePair> params = createAuthParams(faxConfig);
        params.add(new BasicNameValuePair("action", ACTION_UPDATE_VIEWED));
        params.add(new BasicNameValuePair("sFaxFileName", fax.getFile_name()));
        params.add(new BasicNameValuePair("sDirection", "IN"));
        params.add(new BasicNameValuePair("sMarkasViewed", "Y"));

        JsonNode root = postForm(getSrfaxApiUrl(), params);
        ensureSuccess(root, "Failed to mark fax as read on SRFax");

        logger.info("SRFax fax marked as read: id={}", fax.getId());
    }

    /**
     * Fetches delivery status for outbound fax jobs.
     */
    @Override
    public FaxJob fetchFaxStatus(FaxConfig faxConfig, FaxJob faxJob) throws FaxProviderException {
        requireMatchingProviderType(faxConfig);
        validateCredentials(faxConfig);

        logger.debug("SRFax status requested for providerJobId={}", faxJob.getJobId());
        List<NameValuePair> params = createAuthParams(faxConfig);
        params.add(new BasicNameValuePair("action", ACTION_GET_STATUS));
        params.add(new BasicNameValuePair("sFaxDetailsID", String.valueOf(faxJob.getJobId()))); // Correct parameter name from Queue_Fax response

        JsonNode root = postForm(getSrfaxApiUrl(), params);
        ensureSuccess(root, "Failed to fetch SRFax fax status");

        // SRFax returns delivery status in the SentStatus field within the Result object.
        // Possible values: "In Progress", "Sent", "Failed", "Sending Email"
        String providerStatus = textAt(root, "Result", "SentStatus");

        FaxJob updated = new FaxJob(faxJob);
        updated.setStatus(mapStatus(providerStatus));
        updated.setStatusString(providerStatus == null ? "Unknown SRFax status" : providerStatus);
        if (logger.isDebugEnabled()) {
            logger.debug("SRFax status response providerJobId={} status={}", faxJob.getJobId(), updated.getStatusString());
        }
        return updated;
    }

    /**
     * Cancels a queued or in-progress outbound fax via the SRFax {@code Stop_Fax} action.
     *
     * <p>Per the SRFax API, {@code Status=Success} covers three distinct outcomes reported in
     * {@code Result}: "Fax Cancelled", "Fax cancelled but partially sent" (both mapped to
     * {@link FaxJob.STATUS#CANCELLED}), and "Fax transmission completed" — the fax was already
     * fully sent and could NOT be cancelled, mapped to {@link FaxJob.STATUS#SENT} so the job is
     * not falsely recorded as cancelled. {@code Status=Failed} ("Unable to Cancel Fax" — fax mid
     * conversion, retryable in ~10s per the API doc) raises a {@link FaxProviderException}.
     * The raw {@code Result} text is carried into statusString so admins can see which case
     * occurred.</p>
     *
     * @param faxConfig SRFax account configuration with authentication credentials
     * @param faxJob outbound job carrying the provider jobId (FaxDetailsID) to stop
     * @return FaxJob copy with provider-confirmed status and Result text in statusString
     * @throws FaxProviderException when the job has no provider id or SRFax rejects the cancel
     * @since 2026-08-21
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public FaxJob cancelFax(FaxConfig faxConfig, FaxJob faxJob) throws FaxProviderException {
        requireMatchingProviderType(faxConfig);
        validateCredentials(faxConfig);

        if (faxJob.getJobId() == null) {
            throw new FaxProviderException("Cannot cancel fax: job has no provider job id (never queued with SRFax)");
        }

        logger.debug("SRFax cancel requested for providerJobId={}", faxJob.getJobId());
        List<NameValuePair> params = createAuthParams(faxConfig);
        params.add(new BasicNameValuePair("action", ACTION_STOP_FAX));
        params.add(new BasicNameValuePair("sFaxDetailsID", String.valueOf(faxJob.getJobId())));

        JsonNode root = postForm(getSrfaxApiUrl(), params);
        ensureSuccess(root, "Failed to cancel fax with SRFax");

        String resultText = textAt(root, "Result");
        FaxJob cancelled = new FaxJob(faxJob);
        // "Fax transmission completed" = already sent, NOT cancelled; both "Fax Cancelled" and
        // "Fax cancelled but partially sent" contain "cancel".
        if (resultText != null && resultText.trim().toLowerCase().contains("completed")) {
            cancelled.setStatus(FaxJob.STATUS.SENT);
        } else {
            cancelled.setStatus(FaxJob.STATUS.CANCELLED);
        }
        cancelled.setStatusString(resultText == null || resultText.trim().isEmpty()
                ? "Cancelled with SRFax" : resultText.trim());
        logger.info("SRFax cancel result providerJobId={} status={}", faxJob.getJobId(), cancelled.getStatus());
        return cancelled;
    }

    /**
     * Normalizes a configured sender fax number to the 10-digit caller ID SRFax requires.
     * Strips non-digits and drops a leading North American country code from an 11-digit value.
     *
     * @throws FaxProviderException when the value cannot be normalized to exactly 10 digits
     */
    String toCallerId10(String rawNumber) throws FaxProviderException {
        String digits = FaxDestination.accountNumber(rawNumber);
        if (digits == null) {
            throw new FaxProviderException("Sender fax number must normalize to 10 digits for SRFax caller ID");
        }
        return digits;
    }

    /**
     * Normalizes a destination fax number to a dialable digit string for SRFax.
     *
     * <p>North American numbers are normalized to the 11-digit form the API documents
     * (a 10-digit value gets the country code prepended). SRFax expects international
     * destinations dialed as from a land line: {@code 011} + country code + number —
     * a bare {@code +CC} E.164 form is not a valid API value. A leading {@code '+'} is
     * therefore the internationality signal: {@code +1...} is treated as NANP, and any
     * other {@code +CC} number gets the {@code 011} prefix prepended (stripping the
     * {@code '+'} alone would silently emit a format the provider rejects). Digit
     * strings without a {@code '+'} that are 11-15 digits long are passed through
     * unchanged so destinations already stored in dialed form — which the legacy send
     * path always forwarded — still reach the provider, where account-level
     * international enablement decides the outcome. Anything under 10 digits cannot be
     * a dialable fax number and is rejected before transmission.</p>
     *
     * @throws FaxProviderException when the value cannot be normalized to a dialable number
     */
    String toDialableNumber(String rawNumber) throws FaxProviderException {
        return normalizeDestinationNumber(rawNumber);
    }

    /**
     * Validates and normalizes a destination using the same rules as transmission.
     * @param rawNumber formatted domestic or explicit international destination
     * @return provider-ready dial string
     * @throws FaxProviderException if the destination cannot be dialed by SRFax
     */
    public static String normalizeDestinationNumber(String rawNumber) throws FaxProviderException {
        return dialDestination(FaxDestination.storedContact(rawNumber));
    }

    static String dialDestination(PhoneNumber number) throws FaxProviderException {
        if (number.isNumber()) {
            if (!number.areaCode().isEmpty()) return "1" + number.dialDigits();
            if (number.dialDigits().startsWith("011") && number.e164().length() >= 9) return number.dialDigits();
            throw new FaxProviderException("Destination fax number must contain 10-15 digits for SRFax "
                    + "or 8-15 digits after '+' for an international line");
        }
        String trimmed = number.stored() == null ? "" : number.stored().trim();
        boolean explicitInternational = trimmed.startsWith("+");
        String digits = trimmed.replaceAll("\\D", "");
        if (explicitInternational) {
            if (digits.length() == 11 && digits.startsWith("1")) {
                return digits;
            }
            if (digits.length() >= 8 && digits.length() <= 15) {
                return "011" + digits;
            }
            throw new FaxProviderException(
                    "International destination fax number must contain 8-15 digits after '+' for SRFax (got "
                            + digits.length() + " digits)");
        }
        if (digits.length() == 10) {
            return "1" + digits;
        }
        if (digits.length() >= 11 && digits.length() <= 15) {
            return digits;
        }
        throw new FaxProviderException(
                "Destination fax number must contain 10-15 digits for SRFax (got " + digits.length() + " digits)");
    }

    /**
     * Maps SRFax provider status strings to internal {@link FaxJob.STATUS} enumeration values.
     *
     * <p><strong>Status Mapping Tolerance:</strong> This method uses fuzzy matching (contains checks)
     * because SRFax status text varies across API versions and account configurations. Status strings
     * are normalized to lowercase for case-insensitive matching. This defensive approach prevents
     * status mapping failures when the SRFax API returns status strings in different formats.</p>
     *
     * <p><strong>SRFax SentStatus values</strong> (per API spec):
     * "In Progress", "Sent", "Failed", "Sending Email".</p>
     *
     * <p>Mapping rules (fuzzy matching for forward-compatibility). Order matters -- in-progress
     * statuses are checked first because "Sending Email" contains "sent":</p>
     * <ul>
     *   <li>QUEUE/PROCESSING/PROGRESS/RETRY/SENDING → {@code SENT} (in-progress, checked first)</li>
     *   <li>SUCCESS/COMPLETE/SENT → {@code COMPLETE} (delivery confirmed)</li>
     *   <li>CANCEL → {@code CANCELLED}</li>
     *   <li>ERROR/FAIL/BUSY/NO ANSWER → {@code ERROR}</li>
     *   <li>null or unrecognized → {@code UNKNOWN}</li>
     * </ul>
     *
     * @param providerStatus raw status text from SRFax API response (may be null)
     * @return normalized FaxJob.STATUS value, defaulting to UNKNOWN for null/unrecognized values
     */
    FaxJob.STATUS mapStatus(String providerStatus) {
        if (providerStatus == null) {
            return FaxJob.STATUS.UNKNOWN;
        }

        String normalized = providerStatus.trim().toLowerCase(java.util.Locale.ROOT);

        // Queue/in-progress statuses MUST be checked before terminal statuses because
        // "Sending Email" contains "sent" which would otherwise match COMPLETE.
        if (normalized.contains("queue") || normalized.contains("processing") || normalized.contains("progress")
                || normalized.contains("retry") || normalized.contains("sending")) {
            return FaxJob.STATUS.SENT;
        }

        // Completed/terminal success statuses (SRFax "Sent" = delivery confirmed)
        // Match whole responses. "Not sent", "incomplete" and "unsuccessful" are not confirmations.
        if (java.util.Set.of("sent", "successfully sent", "success", "complete", "completed").contains(normalized)) {
            return FaxJob.STATUS.COMPLETE;
        }

        // Explicit cancel/failed statuses
        if (normalized.contains("cancel")) {
            return FaxJob.STATUS.CANCELLED;
        }
        if (normalized.contains("error") || normalized.contains("fail") || normalized.contains("busy") || normalized.contains("no answer")) {
            return FaxJob.STATUS.ERROR;
        }

        return FaxJob.STATUS.UNKNOWN;
    }

    /**
     * Posts a URL-encoded form request and parses a JSON response body.
     * 
     * <p>Configures explicit timeouts to prevent hung sockets from stalling fax processing:
     * <ul>
     *   <li>Connection timeout: 30 seconds</li>
     *   <li>Socket timeout: 60 seconds</li>
     *   <li>Connection request timeout: 30 seconds</li>
     * </ul>
     *
     * <p>Protected as a test seam so request construction and response parsing can be exercised
     * without sockets; production callers stay within this class.</p>
     */
    protected JsonNode postForm(String endpoint, List<NameValuePair> params) throws FaxProviderException {
        return execute(endpoint, new UrlEncodedFormEntity(params),
                this::readMetadata);
    }

    protected JsonNode postDocument(String endpoint, List<NameValuePair> params, Path file, String legacyDocument)
            throws FaxProviderException {
        String prefix = org.apache.hc.core5.net.WWWFormCodec.format(params, java.nio.charset.StandardCharsets.UTF_8)
                + "&sFileContent_1=";
        HttpEntity request = new FaxDocumentEntity(prefix, file, legacyDocument);
        return execute(endpoint, request, this::readMetadata);
    }

    protected FaxDownload downloadDocument(String endpoint, List<NameValuePair> params) throws FaxProviderException {
        return execute(endpoint, new UrlEncodedFormEntity(params),
                entity -> FaxDownload.read(entity, objectMapper, "Result"));
    }

    private JsonNode readMetadata(HttpEntity entity) throws IOException {
        try (FaxResponseStream input = FaxResponseStream.open(entity)) {
            return objectMapper.readTree(input);
        }
    }

    @FunctionalInterface
    private interface ResponseParser<T> {
        T read(HttpEntity entity) throws IOException, FaxProviderException;
    }

    private <T> T execute(String endpoint, HttpEntity request, ResponseParser<T> parser) throws FaxProviderException {
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofSeconds(30))
                .setResponseTimeout(Timeout.ofSeconds(60))
                .setRedirectsEnabled(false)
                .build();

        // RequestConfig no longer carries the TCP connect timeout (httpclient5 >= 5.2); without
        // this the connect phase falls back to the 3-minute default, which would pin a scheduler
        // thread or an admin's connection test on an unreachable host far longer than the
        // 30s/60s budget above suggests.
        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofSeconds(30))
                .build();

        HttpPost httpPost = new HttpPost(endpoint);
        httpPost.setConfig(requestConfig);

        try (CloseableHttpClient client = HttpClients.custom()
                // Fax jobs own retries; internal 503 retries drain uncapped bodies before returning.
                .disableAutomaticRetries()
                .disableRedirectHandling()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDefaultConnectionConfig(connectionConfig)
                        .build())
                .setDefaultRequestConfig(requestConfig)
                .build()) {
            httpPost.setEntity(request);

            try (CloseableHttpResponse response = client.execute(httpPost)) {
                FaxResponseStream.abortOnClose(response);
                int statusCode = response.getCode();
                if (statusCode != HttpStatus.SC_OK) {
                    String message = "SRFax API returned HTTP " + statusCode + ": " + response.getReasonPhrase();
                    // A gateway can time out after the service has queued the document. Even
                    // HTTP 202 without a trackable job must go through delivery verification.
                    if (request instanceof FaxDocumentEntity document && document.hasStartedWriting()
                            && !isDefiniteRejection(statusCode)) {
                        throw FaxProviderException.unconfirmedSend(message, statusCode);
                    }
                    throw new FaxProviderException(message, statusCode);
                }

                HttpEntity entity = response.getEntity();
                if (entity == null) {
                    if (request instanceof FaxDocumentEntity) {
                        throw FaxProviderException.unconfirmedSend("SRFax queue response was empty", null);
                    }
                    throw new FaxProviderException("SRFax API returned null response entity");
                }

                return parser.read(entity);
            }
        } catch (IOException e) {
            // execute() can fail before returning any response headers, even after
            // the server received the whole fax. Only retry pre-upload failures.
            if (request instanceof FaxDocumentEntity document && document.hasStartedWriting()) {
                throw FaxProviderException.unconfirmedSend("SRFax queue response could not be read", e);
            }
            throw new FaxProviderException("SRFax API communication failure", e, FaxProviderException.isTransientNetworkCause(e));
        }
    }

    private static boolean isDefiniteRejection(int status) {
        return status >= HttpStatus.SC_BAD_REQUEST && status < HttpStatus.SC_INTERNAL_SERVER_ERROR
                && status != HttpStatus.SC_REQUEST_TIMEOUT;
    }

    /**
     * Validates that SRFax credentials are configured and non-empty.
     * Called before any API operation to fail fast with a clear message.
     */
    private void validateCredentials(FaxConfig faxConfig) throws FaxProviderException {
        if (faxConfig.getFaxUser() == null || faxConfig.getFaxUser().trim().isEmpty()) {
            throw new FaxProviderException("SRFax account number (faxUser) is not configured for this fax account");
        }
        if (faxConfig.getFaxPasswd() == null || faxConfig.getFaxPasswd().trim().isEmpty()) {
            throw new FaxProviderException("SRFax password is not configured for this fax account");
        }
    }

    /**
     * Creates the standard SRFax authentication parameters (access_id, access_pwd) from fax configuration.
     */
    private List<NameValuePair> createAuthParams(FaxConfig faxConfig) {
        List<NameValuePair> params = new ArrayList<>();
        params.add(new BasicNameValuePair("access_id", faxConfig.getFaxUser()));
        params.add(new BasicNameValuePair("access_pwd", faxConfig.getFaxPasswd()));
        params.add(new BasicNameValuePair("sResponseFormat", "JSON"));
        return params;
    }

    /**
     * Ensures provider response indicates success.
     */
    private void ensureSuccess(JsonNode root, String errorMessage) throws FaxProviderException {
        ensureSuccess(root, errorMessage, false);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void ensureSuccess(JsonNode root, String errorMessage, boolean sending) throws FaxProviderException {
        // Per SRFax spec, Status is always at the top level of the JSON response.
        String status = textAt(root, "Status");

        if (status == null) {
            if (sending) throw FaxProviderException.unconfirmedSend("SRFax queue response missing Status", null);
            // Check if Result contains data despite missing Status
            JsonNode result = nodeAt(root, "Result");
            if (result == null || result.isMissingNode() || result.isNull()) {
                throw new FaxProviderException(errorMessage +
                        ": SRFax response missing both Status and Result fields - " +
                        "response may be malformed or indicate API version mismatch");
            }
            // Fail closed: Status field is expected in all SRFax responses.
            // If the API changes shape, we should detect it immediately rather than
            // silently processing potentially malformed data.
            throw new FaxProviderException(errorMessage +
                    ": SRFax response missing expected Status field. " +
                    "Result data is present but cannot be validated without Status. " +
                    "This may indicate an SRFax API version change.");
        }

        String normalized = status.trim().toLowerCase(java.util.Locale.ROOT);
        if (normalized.contains("fail") || normalized.contains("error") || "0".equals(normalized)) {
            // Per SRFax spec, on failure the Result field is a flat string with the error reason.
            String message = textAt(root, "Result");
            throw new FaxProviderException(errorMessage + (message == null ? "" : (": " + message)));
        }

        // Fail closed on any status we do not positively recognize as success. Treating an
        // unknown status as success previously let an API shape change silently corrupt the
        // pipeline (e.g. importing garbage or recording a send that never happened).
        if (!"success".equals(normalized) && !"1".equals(normalized)) {
            if (sending) throw FaxProviderException.unconfirmedSend("Unrecognized SRFax queue status", null);
            throw new FaxProviderException(errorMessage
                    + ": SRFax returned unrecognized status '" + status
                    + "' - refusing to treat as success (possible API change)");
        }
    }

    /**
     * Reads a nested text value from a JSON object path.
     */
    private String textAt(JsonNode root, String... path) {
        JsonNode node = nodeAt(root, path);
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        return node.asText();
    }

    /**
     * Reads a nested JSON node from a path.
     */
    private JsonNode nodeAt(JsonNode root, String... path) {
        JsonNode cursor = root;
        for (String key : path) {
            if (cursor == null || cursor.isMissingNode()) {
                return null;
            }
            cursor = cursor.path(key);
        }
        return cursor;
    }

    /**
     * Returns first available text value from a list of candidate keys.
     */
    private String textOrDefault(JsonNode root, String key1, String key2, String fallback) {
        String v1 = textAt(root, key1);
        if (v1 != null && !v1.isEmpty()) {
            return v1;
        }
        String v2 = textAt(root, key2);
        if (v2 != null && !v2.isEmpty()) {
            return v2;
        }
        return fallback;
    }

    private String textOrDefault(JsonNode root, String key1, String key2, String key3, String fallback) {
        String v1 = textAt(root, key1);
        if (v1 != null && !v1.isEmpty()) {
            return v1;
        }
        String v2 = textAt(root, key2);
        if (v2 != null && !v2.isEmpty()) {
            return v2;
        }
        String v3 = textAt(root, key3);
        if (v3 != null && !v3.isEmpty()) {
            return v3;
        }
        return fallback;
    }
}
