/**
 * File: AuthorizeResource.java
 *
 * Purpose:
 *   Implements the OAuth 1.0a "authorize" endpoint (Step 2 of the flow).
 *   Provides the consent page for resource owners and issues/verifies
 *   the oauth_verifier value required to exchange a request token
 *   for an access token.
 *
 * Responsibilities:
 *   • GET  /ws/oauth/authorize: Display consent UI (3rdpartyLogin.jsp),
 *     pre-populated with client and requested scopes, and stage a
 *     one-time server-side authorization nonce.
 *   • POST /ws/oauth/authorize: Handle approval, finalize authorization
 *     with the provider, and redirect the user agent back to the client
 *     with oauth_token and oauth_verifier.
 *   • Support "oob" (out-of-band) flows by returning the verifier in
 *     the response body instead of redirecting.
 *
 * Context / Why Added:
 *   Part of OAuth 1.0a implementation replacing CXF’s generic handlers.
 *   Explicit JAX-RS resource allows integration with OSCAR’s login/session
 *   model and JSP-based consent UI.
 *
 * Notes:
 *   • Requires an authenticated user session (via "user" attribute) before
 *     POST approval can bind the request token to a provider.
 *   • Does not log or expose verifier/token values beyond what’s required
 *     by the protocol.
 *   • Responds with 400/401 for missing tokens, invalid request tokens,
 *     or unauthenticated users.
 */

package io.github.carlos_emr.carlos.webserv.oauth;

import jakarta.inject.Inject;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.*;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.apache.cxf.jaxrs.utils.JAXRSUtils;
import org.apache.cxf.message.Message;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.Login2Action;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.login.OAuthData; // model used by 3rdpartyLogin.jsp
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.util.regex.Pattern;

@Produces(MediaType.TEXT_HTML)
public class AuthorizeResource {

    /**
     * The one provider status that means inactive. Sign-in, SOAP, REST and the liveness cache treat
     * every other value, NULL included, as active; consent must agree, or a provider who can sign
     * in would be refused here.
     */
    private static final String INACTIVE_PROVIDER_STATUS = "0";

    @Context private HttpServletRequest  request;
    @Context private HttpServletResponse response;

    @Inject  private OscarOAuthDataProvider provider;
    private ProviderDao providerDao;
    private SecurityDao securityDao;

    @Inject
    void setAccountDaos(ProviderDao providerDao, SecurityDao securityDao) {
        this.providerDao = providerDao;
        this.securityDao = securityDao;
    }

    /** The CXF message being served. A field so a unit test can supply one outside a CXF chain. */
    private Supplier<Message> currentMessage = JAXRSUtils::getCurrentMessage;

    private String getLoggedInProviderNo(HttpSession session) {
        Object u = session == null ? null : session.getAttribute("user");
        if (u == null) {
            return null;
        }
        String providerNo = u.toString();
        return providerNo.isBlank() ? null : providerNo;
    }

    /**
     * Re-verifies against persisted state that the authorizing session belongs to an active
     * provider (any status but {@code "0"}, as at sign-in) backed by an existing, unexpired,
     * matching {@link Security} record that does not have a mandatory forced password reset pending.
     */
    private boolean isAuthorizingAccountActive(HttpSession session, String providerNo) {
        if (providerDao == null || securityDao == null) {
            return false;
        }
        Object securityCodeAttr = session.getAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE);
        if (!(securityCodeAttr instanceof Integer securityNo) || securityNo <= 0) {
            return false;
        }
        Provider persistedProvider = providerDao.getProvider(providerNo);
        if (persistedProvider == null || INACTIVE_PROVIDER_STATUS.equals(persistedProvider.getStatus())) {
            return false;
        }
        Security persistedSecurity = securityDao.find(securityNo);
        if (!AccountLivenessResolver.isSecurityUnexpired(persistedSecurity)) {
            return false;
        }
        if (!providerNo.equals(persistedSecurity.getProviderNo())) {
            return false;
        }
        return !(Login2Action.isMandatoryPasswordResetEnabled()
                && Boolean.TRUE.equals(persistedSecurity.isForcePasswordReset()));
    }

    /** GET /ws/oauth/authorize?oauth_token=... — show consent UI */
    @GET
    @Path("/authorize")
    public void showConsent(@QueryParam("oauth_token") String tokenId) throws Exception {
        if (tokenId == null || tokenId.isEmpty()) {
            response.sendError(400, "Missing oauth_token");
            return;
        }

        RequestToken rt = provider.getRequestToken(tokenId);
        if (!canShowConsent(rt)) {
            return;
        }

        Client c = rt.getClient();
        OAuthData od = new OAuthData();
        od.setOauthToken(tokenId);
        od.setReplyTo(ContainerRequestPath.localPath(request, "/ws/oauth/authorize"));
        if (c != null) {
            od.setApplicationName(c.getName());
            od.setApplicationURI(c.getUri());
        }
        List<String> scopes = (rt.getScopes() == null)
                ? java.util.Collections.emptyList()
                : rt.getScopes().stream().map(OAuth1Permission::getPermission).collect(Collectors.toList());
        od.setPermissions(scopes);
        // Without enforcement the listed scopes limit nothing; the page must say what does (#4419):
        // the legacy endpoint list (the default), or nothing at all.
        OAuthScopeEnforcement.Mode mode = OAuthScopeEnforcement.mode();
        od.setScopesEnforced(mode == OAuthScopeEnforcement.Mode.SCOPED);
        od.setLegacyRestricted(mode == OAuthScopeEnforcement.Mode.LEGACY_RESTRICTED);

        // Chromium enforces CSP form-action across 303 redirects following a form POST.
        // Scope form-action to the request token's exact registered callback origin (scheme,
        // host, optional non-default port) when a web callback is configured; OOB flows keep 'self'.
        String callbackOrigin = callbackOriginForCsp(rt.getCallback());
        if (callbackOrigin != null) {
            response.setHeader(
                    ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                    ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                            + "; form-action 'self' " + callbackOrigin);
        }

        // Correct servlet forward. JSP now lives behind /WEB-INF/jsp/ since
        // the tail-interactive migration; RequestDispatcher can still reach
        // it via internal dispatch (see follow-up validation ticket #1731).
        RequestDispatcher rd = request.getRequestDispatcher("/WEB-INF/jsp/login/3rdpartyLogin.jsp");
        // Another tab may have completed consent while this page was being prepared.
        // Only stage a nonce for a still-pending request. The final write also checks under lock.
        if (!canShowConsent(provider.getRequestToken(tokenId))) {
            return;
        }
        od.setAuthenticityToken(OAuthAuthorizationSessionState.stageNonce(request.getSession(), tokenId));
        request.setAttribute("oauthData", od);
        rd.forward(request, response);
        markResponseWritten();
    }

    private boolean canShowConsent(RequestToken token) throws java.io.IOException {
        if (token == null) {
            response.sendError(400, "Invalid oauth_token");
            return false;
        }
        if (token.getVerifier() != null && !token.getVerifier().isBlank()) {
            response.sendError(409, "request_token_already_authorized");
            return false;
        }
        return true;
    }

    /**
     * Tells CXF that the forwarded consent page is the response.
     *
     * <p>The forward does not commit the page. Response wrappers in the filter chain
     * (PrivacyStatementAppendingFilter, LogoutBroadcastFilter, ResponseSanitizationFilter) hold the
     * output until the chain unwinds. CXF then finished this void method as 204 with
     * Content-Length 0, which discarded the page, and the browser showed nothing (issue #3446).
     * With {@link AbstractHTTPDestination#REQUEST_REDIRECTED} on the exchange,
     * {@code AbstractHTTPDestination.flushHeaders} leaves the status, headers and body alone. CXF
     * uses the same flag when a servlet redirect has already produced the response.
     */
    private void markResponseWritten() {
        Message message = currentMessage.get();
        if (message != null && message.getExchange() != null) {
            message.getExchange().put(AbstractHTTPDestination.REQUEST_REDIRECTED, Boolean.TRUE);
        }
    }

    /** POST /ws/oauth/authorize — approve and redirect (or OOB) */
    @POST
    @Path("/authorize")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response approve(@FormParam("oauth_token") String tokenId,
                            @FormParam("session_authenticity_token") String submittedNonce,
                            @FormParam("oauthDecision") String oauthDecision) {
        HttpSession session = request.getSession(false);
        String providerNo = getLoggedInProviderNo(session);
        if (session == null || providerNo == null) {
            return textResponse(401, "login_required");
        }

        if (tokenId == null || tokenId.isEmpty()) {
            return textResponse(400, "missing oauth_token");
        }

        RequestToken rt = provider.getRequestToken(tokenId);
        if (rt == null) {
            return textResponse(400, "invalid_request_token");
        }
        if (!"allow".equals(oauthDecision)) {
            return textResponse(403, "authorization_denied");
        }
        if (rt.getVerifier() != null && !rt.getVerifier().isBlank()) {
            return textResponse(409, "request_token_already_authorized");
        }
        if (!OAuthAuthorizationSessionState.consumeNonce(session, tokenId, submittedNonce)) {
            return textResponse(403, "invalid_authorization_nonce");
        }
        if (!isAuthorizingAccountActive(session, providerNo)) {
            return textResponse(403, "account_inactive");
        }

        // Durable OAuth 1.0a token guard (§7.1): Direct ONE ID primary sessions must supply
        // independent native local credential proof so link revocation cannot be outlived by a
        // durable third-party access token. Password-authenticated OAuth 1 flows stay unchanged.
        HttpSession activeSession = request.getSession(false);
        if (activeSession != null
                && activeSession.getAttribute(io.github.carlos_emr.carlos.utility.SessionConstants.ONEID_PRIMARY_GRANT_HANDLE) != null) {
            if (!verifyIndependentLocalProofForDirectOneId(request)) {
                return textResponse(403, "local_credential_proof_required");
            }
        }

        URI callbackUri;
        try {
            callbackUri = callbackRedirectUri(rt.getCallback());
        } catch (OAuth1Exception e) {
            return textResponse(e.getHttpCode(), e.getMessage());
        }

        String verifier;
        try {
            verifier = provider.finalizeAuthorization(rt, providerNo);
        } catch (OAuth1Exception e) {
            return textResponse(e.getHttpCode(), e.getMessage());
        }

        if (callbackUri != null) {
            return redirectToCallback(callbackUri, tokenId, verifier);
        }

        // OOB: show verifier
        return Response.ok("oauth_verifier=" + enc(verifier)).type(MediaType.TEXT_PLAIN).build();
    }

    /**
     * Verifies independent native CARLOS local password proof submitted with the OAuth 1.0a
     * approval POST when the current session is a Direct ONE ID primary session.
     */
    private boolean verifyIndependentLocalProofForDirectOneId(HttpServletRequest req) {
        String localPassword = req.getParameter("localPassword");
        if (localPassword == null || localPassword.isEmpty()) {
            return false;
        }
        io.github.carlos_emr.carlos.utility.LoggedInInfo info =
                io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(req);
        if (info == null || info.getLoggedInSecurity() == null || info.getLoggedInSecurity().getSecurityNo() == null) {
            return false;
        }
        try {
            io.github.carlos_emr.carlos.commn.dao.SecurityDao securityDao =
                    io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                            io.github.carlos_emr.carlos.commn.dao.SecurityDao.class);
            io.github.carlos_emr.carlos.managers.SecurityManager securityManager =
                    io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                            io.github.carlos_emr.carlos.managers.SecurityManager.class);
            io.github.carlos_emr.carlos.commn.model.Security security =
                    securityDao.find(info.getLoggedInSecurity().getSecurityNo().intValue());
            return io.github.carlos_emr.carlos.login.NativeLocalAuthBridge
                    .verifyLocalPassword(securityManager, security, localPassword);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static URI callbackRedirectUri(String callback) {
        if (callback == null || isOutOfBandCallback(callback)) {
            return null;
        }
        URI callbackUri;
        try {
            callbackUri = URI.create(callback);
        } catch (IllegalArgumentException e) {
            throw new OAuth1Exception(400, "invalid_callback");
        }
        String scheme = callbackUri.getScheme();
        if (!isHttpScheme(scheme)) {
            throw new OAuth1Exception(400, "invalid_callback_scheme");
        }
        String host = callbackUri.getHost();
        if (host == null || host.isBlank()) {
            throw new OAuth1Exception(400, "invalid_callback");
        }
        return callbackUri;
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    private static Response redirectToCallback(URI callbackUri, String tokenId, String verifier) {
        URI loc = UriBuilder.fromUri(callbackUri)
                .queryParam("oauth_token", tokenId)
                .queryParam("oauth_verifier", verifier)
                .build();
        if (callbackUri.getHost().startsWith("[")) {
            // CSP3 host-source grammar excludes bracketed IPv6 literals, so Chromium ignores
            // http://[::1]:port in form-action and would block a 303 redirect from the consent
            // form POST. Complete on a same-origin page (allowed by form-action 'self') and
            // perform top-level navigation via meta refresh with a fallback link.
            String attrUrl = SafeEncode.forHtmlAttribute(loc.toASCIIString());
            String html = "<!DOCTYPE html>\n"
                    + "<html><head>\n"
                    + "<meta charset=\"UTF-8\">\n"
                    + "<meta name=\"referrer\" content=\"no-referrer\">\n"
                    + "<meta http-equiv=\"refresh\" content=\"0; url=" + attrUrl + "\">\n"
                    + "<title>Authorization Complete</title>\n"
                    + "</head><body>\n"
                    + "<p>Authorization complete. <a href=\"" + attrUrl + "\" rel=\"noopener noreferrer\">Continue</a></p>\n"
                    + "</body></html>";
            return Response.ok(html)
                    .type(MediaType.TEXT_HTML + "; charset=UTF-8")
                    .header("Cache-Control", "no-store")
                    .build();
        }
        // nosemgrep: open-redirect -- callback comes from the server-persisted request token
        // (set during /initiate by OscarRequestTokenService), not from user input in this POST.
        return Response.seeOther(loc).build(); // 303 redirect
    }

    private static Response textResponse(int status, String entity) {
        return Response.status(status).entity(entity).type(MediaType.TEXT_PLAIN).build();
    }

    private static boolean isOutOfBandCallback(String callback) {
        return asciiEqualsIgnoreCase(callback, "oob");
    }

    private static boolean isHttpScheme(String scheme) {
        return asciiEqualsIgnoreCase(scheme, "http") || asciiEqualsIgnoreCase(scheme, "https");
    }

    private static boolean asciiEqualsIgnoreCase(String actual, String expected) {
        if (actual == null || actual.length() != expected.length()) {
            return false;
        }
        for (int i = 0; i < actual.length(); i++) {
            char c = actual.charAt(i);
            char lowered = c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
            if (lowered != expected.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static String asciiToLowerCase(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            sb.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return sb.toString();
    }

    private static final Pattern SAFE_CSP_HOST = Pattern.compile("^[A-Za-z0-9.-]+$");

    /**
     * Formats the exact CSP source origin ({@code scheme://host[:port]}) for a registered HTTP/HTTPS
     * OAuth callback URI, or {@code null} for OOB/invalid callbacks (which retain {@code form-action 'self'}).
     */
    static String callbackOriginForCsp(String callback) {
        URI callbackUri;
        try {
            callbackUri = callbackRedirectUri(callback);
        } catch (OAuth1Exception e) {
            return null;
        }
        if (callbackUri == null) {
            return null;
        }
        String scheme = asciiToLowerCase(callbackUri.getScheme());
        // callbackRedirectUri refuses a callback without a host, so host is never null here.
        String host = callbackUri.getHost();
        if (!SAFE_CSP_HOST.matcher(host).matches()) {
            return null;
        }
        host = asciiToLowerCase(host);
        int port = callbackUri.getPort();
        if (port == 0 || port > 65535) {
            return null;
        }
        boolean nonDefaultPort = port > 0
                && !(("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443));
        return nonDefaultPort ? scheme + "://" + host + ":" + port : scheme + "://" + host;
    }

    private static String enc(String v) { return URLEncoder.encode(v, StandardCharsets.UTF_8); }

}
