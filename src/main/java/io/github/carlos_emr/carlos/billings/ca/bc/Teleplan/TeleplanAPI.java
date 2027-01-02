/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.io.File;
import java.io.IOException;
import java.io.FileNotFoundException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.cookie.BasicCookieStore;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.client5.http.impl.cookie.BasicClientCookie;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.util.Timeout;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.CarlosProperties;

/**
 * @author jay
 */
public class TeleplanAPI {
    static Logger log = MiscUtils.getLogger();

    public static String ExternalActionLogon = "AsignOn";
    public static String ExternalActionLogoff = "AsignOff";
    public static String ExternalActionChangePW = "AchangePW";
    public static String ExternalActionGetLog = "AgetLog";
    public static String ExternalActionGetLogList = "AgetLogList";
    public static String ExternalActionGetRemit = "AgetRemit";
    public static String ExternalActionGetAscii = "AgetAscii";
    public static String ExternalActionGetAsciiMF = "AgetAsciiMF";
    public static String ExternalActionPutAscii = "AputAscii";
    /** The broker action that uploads a claim file (both upload calls below send it). */
    private static final String PUT_REMIT_ACTION = "AputRemit";
    public static String ExternalActionPutRemit = PUT_REMIT_ACTION;
    public static String ExternalActionCheckE45 = "AcheckE45";


    //public String CONTACT_URL = "https://tlpt2.moh.hnet.bc.ca/TeleplanBroker";
    public String CONTACT_URL = "https://teleplan.hnet.bc.ca/TeleplanBroker";

    /**
     * How long each request of a Send (its log on, then its upload) may take, from asking for a connection to the last
     * byte of the reply, before it is cancelled. The client's own timeouts bound only each wait (30 seconds to connect,
     * 30 seconds between bytes of the reply), so a reply that trickles in, or a slow upload, could otherwise run on
     * indefinitely. A Send makes two requests, so its upload is over at most four minutes after the upload's record
     * was made: {@code TeleplanBatchSendService} takes a record as over fifteen minutes after it was made and then
     * offers Send again, which must never happen while the first upload could still reach Teleplan. A cancelled
     * upload has an unknown outcome, like any other failure after the request was written.
     *
     * <p>The two requests must also end in time for the page to reach the browser. The Send's page is written only
     * once both are over, and the packaged nginx gives up waiting for it after {@code proxy_read_timeout} (300
     * seconds, {@code debian/assets/nginx/proxy-params.conf}), so a Send that took longer showed a gateway timeout
     * instead of its outcome. Two minutes each leaves a minute to record the outcome and render the page.</p>
     */
    public static final Duration SEND_EXCHANGE_DEADLINE = Duration.ofMinutes(2);

    private CloseableHttpClient httpclient = null;
    private HttpClientContext httpContext = null;
    /** How long a request may take before it is cancelled, or {@code null} for no limit beyond the client's timeouts. */
    private final Duration exchangeDeadline;
    private final TeleplanResponseLogDao responseLogDao;

    /**
     * Creates a new instance of TeleplanAPI backed by the supplied response log DAO.
     *
     * @param responseLogDao TeleplanResponseLogDao used to record Teleplan broker replies
     */
    public TeleplanAPI(TeleplanResponseLogDao responseLogDao) {
        this.exchangeDeadline = null;
        this.responseLogDao = responseLogDao;
        getClient();
    }

    /**
     * A client each of whose requests is cancelled once {@code exchangeDeadline} has passed; a Send's client takes
     * {@link #SEND_EXCHANGE_DEADLINE} ({@link TeleplanService#getTeleplanAPIForSend}).
     *
     * @param exchangeDeadline Duration per-request deadline
     * @param responseLogDao TeleplanResponseLogDao used to record Teleplan broker replies
     */
    TeleplanAPI(Duration exchangeDeadline, TeleplanResponseLogDao responseLogDao) {
        this.exchangeDeadline = Objects.requireNonNull(exchangeDeadline, "exchangeDeadline");
        this.responseLogDao = responseLogDao;
        getClient();
    }

    private void getClient() {
        CONTACT_URL = CarlosProperties.getInstance().getProperty("TELEPLAN_URL", CONTACT_URL);

        BasicCookieStore cookieStore = new BasicCookieStore();
        // nosemgrep: cookie-missing-secure-flag, cookie-missing-httponly, cookie-missing-samesite -- outbound HttpClient cookie, not a browser Set-Cookie; Secure/HttpOnly/SameSite do not apply
        BasicClientCookie cookie = new BasicClientCookie("mycookie", "stuff");
        cookie.setDomain("moh.hnet.bc.ca");
        cookie.setPath("/");
        cookieStore.addCookie(cookie);

        httpContext = HttpClientContext.create();
        httpContext.setCookieStore(cookieStore);

        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofSeconds(30))
                .setResponseTimeout(Timeout.ofSeconds(30))
                .build();

        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofSeconds(30))
                .build();

        PoolingHttpClientConnectionManager connManager = new PoolingHttpClientConnectionManager();
        connManager.setDefaultConnectionConfig(connectionConfig);

        // No automatic retries. HttpClient 5's default strategy sends a request again when the reply is 503 or 429,
        // POST included when the body can be replayed, as a claim file can: one Send could then upload the claims
        // twice, or report "nothing sent" for a retry that failed to connect after the first attempt reached
        // Teleplan. Every Teleplan request is made once; a user sends again from the page.
        // No redirects either, as with the HttpClient 3 client of OSCAR 19, which never followed one for a POST.
        // HttpClient 5 follows them by default: a 307 or 308 would post the claim file a second time, and a failure
        // to connect to a 302's target would read as "nothing sent" although the claim file had reached Teleplan.
        // A redirect is answered as a reply without a result, which the Send reports as an unknown outcome.
        httpclient = HttpClients.custom()
                .setConnectionManager(connManager)
                .setDefaultCookieStore(cookieStore)
                .setDefaultRequestConfig(requestConfig)
                .setUserAgent("TeleplanPerl 1.0")
                .disableAutomaticRetries()
                .disableRedirectHandling()
                .build();
    }

    private TeleplanResponse processRequest(String url, List<NameValuePair> data) {
        TeleplanResponse tr = null;
        try {
            HttpPost post = new HttpPost(url);
            post.setEntity(new UrlEncodedFormEntity(data));
            Runnable exchangeOver = cancelAtDeadline(post);
            try (CloseableHttpResponse response = httpclient.execute(post)) {
                tr = readReply(response);
            } finally {
                exchangeOver.run();
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }
        return tr;
    }

    /**
     * Teleplan's answer to a request, or {@code null} when it gave none: a redirect, or a reply without a result (an
     * empty reply, one cut short, an error page, a trailer with a blank result). Every caller takes {@code null} as
     * "Teleplan did not answer", so none goes on as if Teleplan had answered: a reply without a result once reached a
     * password change as a refusal with no message, and a code-list download as a file with no name. The reply is
     * returned only once it has been read through: a failure while it is read leaves the request unanswered, never
     * answered by what was read before it. Every reply read is logged ({@link TeleplanResponseDAO}), with or without a
     * result; a failure to log it is logged and does not change the answer.
     */
    private TeleplanResponse readReply(CloseableHttpResponse response) throws IOException {
        if (isRedirect(response)) {
            return null;
        }
        TeleplanResponse reply = new TeleplanResponse();
        reply.processResponseStream(response.getEntity().getContent());
        try {
            new TeleplanResponseDAO(responseLogDao).save(reply);
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Teleplan's reply could not be logged", e);
        }
        String result = reply.getResult();
        if (result == null || result.isBlank()) {
            log.warn("Teleplan's reply carried no result; the request is treated as unanswered");
            return null;
        }
        return reply;
    }

    private TeleplanResponse processRequest(String url, Map<String, Object> parts) {
        try {
            return processRequest(url, parts, false);
        } catch (TeleplanNotSentException _) {
            // Not thrown when reportNotSent is false.
            return null;
        }
    }

    /**
     * Posts a multipart request. Any failure is logged and answered with {@code null}, except that, when
     * {@code reportNotSent} is set, a failure before the request was written is thrown as
     * {@link TeleplanNotSentException}.
     */
    private TeleplanResponse processRequest(String url, Map<String, Object> parts, boolean reportNotSent)
            throws TeleplanNotSentException {
        TeleplanResponse tr = null;
        try {
            HttpPost post = new HttpPost(url);

            MultipartEntityBuilder builder = MultipartEntityBuilder.create();
            for (Map.Entry<String, Object> entry : parts.entrySet()) {
                String name = entry.getKey();
                Object value = entry.getValue();

                if (value instanceof File) {
                    builder.addBinaryBody(name, (File) value, ContentType.APPLICATION_OCTET_STREAM, ((File) value).getName());
                } else if (value instanceof String) {
                    builder.addTextBody(name, (String) value, ContentType.TEXT_PLAIN);
                }
            }

            post.setEntity(builder.build());

            Runnable exchangeOver = cancelAtDeadline(post);
            // A redirect or a reply without a result leaves tr null, never "not sent": the request reached the
            // server that answered.
            try (CloseableHttpResponse response = httpclient.execute(post)) {
                tr = readReply(response);
            } finally {
                exchangeOver.run();
            }
        } catch (Exception e) {
            if (reportNotSent && failedBeforeSending(e)) {
                throw new TeleplanNotSentException(e);
            }
            MiscUtils.getLogger().error("Error", e);
        }
        return tr;
    }

    /**
     * Cancels {@code request} once this client's exchange deadline has passed, unless the returned task, run when the
     * exchange is over, comes first. Cancelling closes the connection, so the request, or the read of its reply,
     * fails: an upload's outcome is then unknown, never "not sent" ({@link #failedBeforeSending}). Without a deadline
     * nothing is scheduled.
     */
    private Runnable cancelAtDeadline(HttpUriRequestBase request) {
        if (exchangeDeadline == null) {
            return () -> { };
        }
        CompletableFuture<Void> cancel = CompletableFuture.runAsync(() -> {
            log.warn("A Teleplan request was still running after {} seconds and was cancelled",
                    exchangeDeadline.toSeconds());
            request.cancel();
        }, CompletableFuture.delayedExecutor(exchangeDeadline.toMillis(), TimeUnit.MILLISECONDS));
        return () -> cancel.cancel(false);
    }

    /**
     * Whether Teleplan answered with a redirect, which the client does not follow ({@link #getClient()}). It is logged
     * and answered like a reply without a result: an upload's outcome is then unknown.
     */
    private static boolean isRedirect(CloseableHttpResponse response) {
        int code = response.getCode();
        if (code >= 300 && code < 400) {
            log.warn("Teleplan answered HTTP {}, a redirect, which is not followed; the request is treated as unanswered",
                    code);
            return true;
        }
        return false;
    }

    /**
     * Whether {@code failure}, thrown by the HTTP client's {@code execute}, happened before any of the request was
     * written: resolving the host, leasing or opening the connection, or the TLS handshake (no request bytes go out
     * before the handshake completes). The client is built with automatic retries disabled ({@link #getClient()}), so
     * this is the only attempt's failure.
     * Anything else, including a timeout waiting for the reply or a connection closed after the request was
     * written, may have reached Teleplan and is not one of these.
     */
    static boolean failedBeforeSending(Throwable failure) {
        return failure instanceof java.net.UnknownHostException
                || failure instanceof java.net.ConnectException
                || failure instanceof java.net.NoRouteToHostException
                || failure instanceof org.apache.hc.client5.http.ConnectTimeoutException
                || failure instanceof org.apache.hc.client5.http.UnsupportedSchemeException
                || failure instanceof org.apache.hc.core5.http.ConnectionRequestTimeoutException
                || failure instanceof javax.net.ssl.SSLHandshakeException;
    }

    //////////
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: userid, password, new password, new password
     * Parameters to TeleplanBroker are
     * ExternalAction = "AchangePW"
     * username         = $uid
     * password         = $pw
     * new.password     = $chgpw1
     * confirm.password = $chgpw2
     * Results from TeleplanBroker are:
     * "SUCCESS" Password was changed successfully
     * "FAILURE" Password was not changed
     */
    public TeleplanResponse changePassword(String username, String password, String newPassword, String confirmPassword) {
        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("username", username));
        data.add(new BasicNameValuePair("password", password));
        data.add(new BasicNameValuePair("new.password", newPassword));
        data.add(new BasicNameValuePair("confirm.password", confirmPassword));
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionChangePW));

        return processRequest(CONTACT_URL, data);
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: userid, password
     * Parameters to TeleplanBroker are
     * ExternalAction = "AsignOn"
     * Username = $uid
     * password = $pw
     * Results from TeleplanBroker are:
     * "SUCCESS" for valid logon
     * "FAILURE" for invalid logon
     * "EXPIRED.PASSWORD" for valid username/password, user must change PW
     * before the application will return a SUCCESS
     */
    public TeleplanResponse login(String username, String password) {
        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("username", username));
        data.add(new BasicNameValuePair("password", password));
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionLogon));

        return processRequest(CONTACT_URL, data);
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters:none
     * Parameters to TeleplanBroker are
     * ExternalAction = "AsignOff"
     * Results from TeleplanBroker are: "SUCCESS" for valid logoff
     */
    public TeleplanResponse logoff() {
        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionLogoff));

        return processRequest(CONTACT_URL, data);
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: LogType which can be "T" or "L" or "S"
     */
    public TeleplanResponse getCurrentLog(String logtype) {
        return getLog(logtype, "CURRENT");
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: LogType, LogName
     * Parameters to TeleplanBroker are
     * LOGNAME = Name representing an actual log file (from getLogList) or "CURRENT"
     * ExternalAction = "AgetLog"
     * LOGTYPE = "T" or "L" or "S"
     * MODE = "DOWNLOAD"
     * Results from TeleplanBroker are:
     * "SUCCESS" for valid download
     * "FAILURE" for problem
     */
    public TeleplanResponse getLog(String logname, String logtype) {
        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("LOGNAME", logname));
        data.add(new BasicNameValuePair("LOGTYPE", logtype));
        data.add(new BasicNameValuePair("MODE", "DOWNLOAD")); 
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionGetLog));
        return processRequest(CONTACT_URL, data);
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: None
     * Parameters to TeleplanBroker are
     * ExternalAction = "AgetLogList"
     * Results from TeleplanBroker are:
     * "SUCCESS"
     * "FAILURE"
     * This will return a file contain a list (1 logname/line) of logs
     * the user can download
     * The format of the logname is: 001E2805.LOG
     * To convert this to the same style as the www download name you must
     * extract the century from the first character (0..Z 0=20, Z=56)
     * extract the Month which is the 4th character (A (Jan)..L(Dec))
     * Then you would create the filename CCYY_MM_DD_Gdd.LOG
     * The filename 001E2805.LOG would convert to 2001_5_28_G05.LOG
     */
    public TeleplanResponse getLogList() {
        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionGetLogList));
        return processRequest(CONTACT_URL, data);
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: include remittance which can be either "true" or "false"
     * Parameters to TeleplanBroker are
     * remittance = $includeRemit which can be "true" or "false"
     * ExternalAction = "AgetRemit"
     * Results from TeleplanBroker are:
     * "SUCCESS"
     * "FAILURE"
     */
    public TeleplanResponse getRemittance(boolean includeRemittance) {
        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("remittance", Boolean.toString(includeRemittance)));
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionGetRemit));
        return processRequest(CONTACT_URL, data);
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: File Type, which is outlined below
     * Vendors use this section and command to obtain Other Processing files
     * Parameters to TeleplanBroker are
     * filechar = $filetype which can be:
     * V = VENDORS TEST SELECTION ONLY
     * I = MSP ICD9 Codes (4 and 3 some 5)
     * D = Diagnostic Facility's Codes
     * G = Geographic Differential Payment Codes
     * R = Rural Retention Premium Codes
     * ? = List of Services Available
     * 9 = MSP Technical Use ONLY
     * 3 = MSP Fee Schedule Costs
     * 2 = MSP ICD9 Codes (3 char)
     * 1 = MSP Explanatory Codes List
     * 0 = Get list of valid codes
     * ExternalAction = "AgetAscii"
     * Results from TeleplanBroker are:
     * "SUCCESS"
     * "FAILURE"
     */
    public TeleplanResponse getAsciiFile(String filetype) {
        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("filechar", filetype));
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionGetAscii));
        return processRequest(CONTACT_URL, data);
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: File Type which is outlined below
     * #Parameters to TeleplanBroker are
     * This section and command restricted to MoH Internal staff access
     * filechar = $filetype which can be:
     * V = VENDORS TEST SELECTION ONLY
     * I = MSP ICD9 Codes (4 and 3 some 5)
     * D = Diagnostic Facility's Codes
     * G = Geographic Differential Payment Codes
     * R = Rural Retention Premium Codes
     * ? = List of Services Available
     * 9 = MSP Technical Use ONLY
     * 3 = MSP Fee Schedule Costs
     * 2 = MSP ICD9 Codes (3 char)
     * 1 = MSP Explanatory Codes List
     * ExternalAction = "AgetAsciiMF"
     * Results from TeleplanBroker are:
     * "SUCCESS"
     * "FAILURE"
     */
    public TeleplanResponse getAsciiFileMF(String filetype) {
        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("filechar", filetype));
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionGetAsciiMF));
        return processRequest(CONTACT_URL, data);
    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: Filename which is a string representing a file on the local system
     * Parameters to TeleplanBroker are
     * ExternalAction = "AputAscii"
     * This is a RFC1867 Multi-part post
     * Results from TeleplanBroker are:
     * "SUCCESS"
     * "FAILURE"
     */
    public TeleplanResponse putAsciiFile(File f) throws FileNotFoundException {
        Map<String, Object> parts = new HashMap<>();
        parts.put("ExternalAction", "AputAscii");
        parts.put("submitASCII", f);
        return processRequest(CONTACT_URL, parts);

//    my ($filename) = @_;
//    my $request = POST $WEBBASE, Content_type => 'form-data',
//                                 Content      => ['submitASCII'    => [ $filename ], 
//                                                  'ExternalAction' => 'AputAscii'
//                                                 ];
//    my $retVal = processRequest($request);	
//    if ($retVal == $SUCCESS)
//    {#valid response
//       if ($Result ne "SUCCESS")
//       {
//           $retVal = $VALID;
//       }
//    }
//    else
//    {
//       $retVal = $ERROR;
//    }
//    return $retVal;

    }
    //-------------------------------------------------------------------------

    /**
     * Procedure parameters: Filename which is a string representing a file on the local system
     * Parameters to TeleplanBroker are
     * ExternalAction = "AputRemit"
     * This is a RFC1867 Multi-part post
     * Results from TeleplanBroker are:
     * "SUCCESS"
     * "FAILURE"
     */
    public TeleplanResponse putMSPFile(File f) throws FileNotFoundException {
        Map<String, Object> parts = new HashMap<>();
        parts.put("ExternalAction", PUT_REMIT_ACTION);
        parts.put("submitFile", f);
        return processRequest(CONTACT_URL, parts);
//
//    my ($filename) = @_;
//    my $request = POST $WEBBASE, Content_Type => 'form-data',
//                                 Content      => ['submitFile'    => [ $filename ], 
//                                                  'ExternalAction' => 'AputRemit'
//                                                 ];
//    my $retVal = processRequest($request);	
//    if ($retVal == $SUCCESS)
//    {#valid response
//       if ($Result ne "SUCCESS")
//       {
//           $retVal = $VALID;
//       }
//    }
//    else
//    {
//       $retVal = $ERROR;
//    }
//    return $retVal;
//            return null;
    }

    /**
     * Uploads a claim file as {@link #putMSPFile} does, for a Send that must tell the user whether anything left
     * this server. Only a failure known to come before the request was written to Teleplan is thrown. Every other
     * failure is answered with {@code null}, whose outcome is unknown: the upload may or may not have reached
     * Teleplan, so a caller must not treat it as written, nor as safe to send again.
     *
     * @param f File the claim file
     * @return TeleplanResponse Teleplan's reply; {@code null} when the outcome is unknown: the exchange failed after
     *         the request was written, failed in a way not known to come before it, was cancelled at its deadline, or
     *         was redirected (never followed)
     * @throws TeleplanNotSentException when the failure is known to come before the request was written, so nothing
     *         reached Teleplan
     * @since 2026-12-08
     */
    public TeleplanResponse putMSPFileForSend(File f) throws TeleplanNotSentException {
        Map<String, Object> parts = new HashMap<>();
        parts.put("ExternalAction", PUT_REMIT_ACTION);
        parts.put("submitFile", f);
        return processRequest(CONTACT_URL, parts, true);
    }
    //-------------------------------------------------------------------------

    /**
     * Note: Internal field names(Patient Visit Charge) reflect Subsidy Insured Service
     * We cannot change Internal modules but you may reflect externally, see Browser screens
     * <p>
     * Procedure parameters and TeleplanBroker inputs:
     * PHN	  	       	= $phn			(string representing valid PHN Number)
     * dateOfBirthyyyy	= $dateofbirthyyyy	(string denoting numeric year)
     * dateOfBirthmm		= $dateofbirthmm	(string denoting numeric month)
     * dateOfBirthdd		= $dateofbirthdd	(string denoting numeric day)
     * dateOfServiceyyyy	= $dateofserviceyyyy	(string denoting year)
     * dateOfServicemm	= $dateofservicemm	(string denoting numeric month)
     * dateOfServicedd	= $dateofservicedd	(string denoting numeric day)
     * PatientVisitCharge	= $patientvisitcharge	(string representing a boolean true/false)
     * LastEyeExam		= $lasteyeexam		(string representing a boolean true/false)
     * PatientRestriction 	= $patientrestriction	(string representing a boolean true/false)
     * ExternalAction 	= "AcheckE45"
     * Results from TeleplanBroker are:
     * Still to be determined but "SUCCESS" and "FAILURE" will be returned
     */
    public TeleplanResponse checkElig(String phn, String dateofbirthyyyy, String dateofbirthmm, String dateofbirthdd,
                                      String dateofserviceyyyy, String dateofservicemm, String dateofservicedd,
                                      boolean patientvisitcharge, boolean lasteyeexam, boolean patientrestriction) {

        List<NameValuePair> data = new ArrayList<>();
        data.add(new BasicNameValuePair("PHN", phn));
        data.add(new BasicNameValuePair("dateOfBirthyyyy", dateofbirthyyyy));
        data.add(new BasicNameValuePair("dateOfBirthmm", dateofbirthmm));
        data.add(new BasicNameValuePair("dateOfBirthdd", dateofbirthdd));
        data.add(new BasicNameValuePair("dateOfServiceyyyy", dateofserviceyyyy));
        data.add(new BasicNameValuePair("dateOfServicemm", dateofservicemm));
        data.add(new BasicNameValuePair("dateOfServicedd", dateofservicedd));
        data.add(new BasicNameValuePair("PatientVisitCharge", Boolean.toString(patientvisitcharge)));
        data.add(new BasicNameValuePair("LastEyeExam", Boolean.toString(lasteyeexam)));
        data.add(new BasicNameValuePair("PatientRestriction", Boolean.toString(patientrestriction)));
        data.add(new BasicNameValuePair("ExternalAction", ExternalActionCheckE45));
        return processRequest(CONTACT_URL, data);
    }
//-------------------------------------------------------------------------

    ///////////
}
