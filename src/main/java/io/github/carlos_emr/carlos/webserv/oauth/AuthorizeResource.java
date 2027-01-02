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
 *   Handles the consent step of OAuth 1.0a.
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

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.login.OAuthData; // model used by 3rdpartyLogin.jsp
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

public class AuthorizeResource {

    /**
     * The one provider status that means inactive. Sign-in, SOAP, REST and the liveness cache treat
     * every other value, NULL included, as active; consent must agree, or a provider who can sign
     * in would be refused here.
     */
    private static final String INACTIVE_PROVIDER_STATUS = "0";

    private HttpServletRequest request;
    private HttpServletResponse response;

    private final OscarOAuthDataProvider provider;
    private final ProviderDao providerDao;
    private final SecurityDao securityDao;
    private final io.github.carlos_emr.carlos.managers.SecurityManager securityManager;

    public AuthorizeResource(OscarOAuthDataProvider provider, ProviderDao providerDao, SecurityDao securityDao) {
        this(provider, providerDao, securityDao, null);
    }

    /**
     * Creates the OAuth consent resource with its required collaborators.
     *
     * @param provider OscarOAuthDataProvider OAuth request-token store
     * @param providerDao ProviderDao provider status lookup DAO
     * @param securityDao SecurityDao security account lookup DAO
     * @param securityManager SecurityManager local password verifier for Direct ONE ID sessions
     */
    public AuthorizeResource(OscarOAuthDataProvider provider, ProviderDao providerDao, SecurityDao securityDao,
                             io.github.carlos_emr.carlos.managers.SecurityManager securityManager) {
        this.provider = provider;
        this.providerDao = providerDao;
        this.securityDao = securityDao;
        this.securityManager = securityManager;
    }

    private HttpServletRequest activeRequest() {
        HttpServletRequest current = RestRequestContext.current();
        return current != null ? current : this.request;
    }

    private HttpServletResponse activeResponse() {
        HttpServletResponse current = RestRequestContext.response();
        return current != null ? current : this.response;
    }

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
        return !NativeLocalAuthBridge.requiresForcedPasswordReset(persistedSecurity);
    }

    /** GET /ws/oauth/authorize?oauth_token=... — show consent UI */
    @GetMapping(value = "/authorize", produces = MediaType.TEXT_HTML_VALUE)
    public void showConsent(@RequestParam(value = "oauth_token", required = false) String tokenId) throws Exception {
        HttpServletRequest req = activeRequest();
        HttpServletResponse resp = activeResponse();
        if (tokenId == null || tokenId.isEmpty()) {
            resp.sendError(400, "Missing oauth_token");
            return;
        }

        RequestToken rt = provider.getRequestToken(tokenId);
        if (!canShowConsent(rt, resp)) {
            return;
        }

        Client c = rt.getClient();
        OAuthData od = new OAuthData();
        od.setOauthToken(tokenId);
        od.setReplyTo(ContainerRequestPath.localPath(req, "/ws/oauth/authorize"));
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
            resp.setHeader(
                    ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                    ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                            + "; form-action 'self' " + callbackOrigin);
        }

        // Correct servlet forward. JSP now lives behind /WEB-INF/jsp/ since
        // the tail-interactive migration; RequestDispatcher can still reach
        // it via internal dispatch (see follow-up validation ticket #1731).
        RequestDispatcher rd = req.getRequestDispatcher("/WEB-INF/jsp/login/3rdpartyLogin.jsp");
        // Another tab may have completed consent while this page was being prepared.
        // Only stage a nonce for a still-pending request. The final write also checks under lock.
        if (!canShowConsent(provider.getRequestToken(tokenId), resp)) {
            return;
        }
        HttpSession existing = req.getSession(false);
        HttpSession session = existing != null ? existing : req.getSession(true);
        if (existing == null) {
            session.setMaxInactiveInterval(300);
        }
        od.setAuthenticityToken(OAuthAuthorizationSessionState.stageNonce(session, tokenId));
        req.setAttribute("oauthData", od);
        rd.forward(req, resp);
        io.github.carlos_emr.carlos.webserv.rest.RestServlet.markResponseWritten();
    }

    private boolean canShowConsent(RequestToken token, HttpServletResponse resp) throws java.io.IOException {
        if (token == null) {
            resp.sendError(400, "Invalid oauth_token");
            return false;
        }
        if (token.getVerifier() != null && !token.getVerifier().isBlank()) {
            resp.sendError(409, "request_token_already_authorized");
            return false;
        }
        return true;
    }

    /** POST /ws/oauth/authorize — approve and redirect (or OOB) */
    @PostMapping(value = "/authorize",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> approve(
            @RequestParam(value = "oauth_token", required = false) String tokenId,
            @RequestParam(value = "session_authenticity_token", required = false) String submittedNonce,
            @RequestParam(value = "oauthDecision", required = false) String oauthDecision) {
        HttpServletRequest req = activeRequest();
        HttpSession session = req.getSession(false);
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
        if (session.getAttribute(io.github.carlos_emr.carlos.utility.SessionConstants.ONEID_PRIMARY_GRANT_HANDLE) != null
                && !verifyIndependentLocalProofForDirectOneId(req, session)) {
            return textResponse(403, "local_credential_proof_required");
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
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body("oauth_verifier=" + enc(verifier));
    }

    /**
     * Verifies independent native CARLOS local password proof submitted with the OAuth 1.0a
     * approval POST when the current session is a Direct ONE ID primary session.
     */
    private boolean verifyIndependentLocalProofForDirectOneId(HttpServletRequest req, HttpSession session) {
        String localPassword = req.getParameter("localPassword");
        if (localPassword == null || localPassword.isEmpty()) {
            return false;
        }
        io.github.carlos_emr.carlos.utility.LoggedInInfo info =
                io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(session);
        if (info == null || info.getLoggedInSecurity() == null || info.getLoggedInSecurity().getSecurityNo() == null) {
            return false;
        }
        try {
            if (securityManager == null) {
                return false;
            }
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
        if (!StringUtils.hasText(callbackUri.getHost())) {
            throw new OAuth1Exception(400, "invalid_callback");
        }
        return callbackUri;
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    private static ResponseEntity<String> redirectToCallback(URI callbackUri, String tokenId, String verifier) {
        // Parsing the validated callback as query parameters can reject padded state or reorder
        // repeated keys. Insert only the new, encoded values before the raw fragment.
        String callback = callbackUri.toString();
        int fragment = callback.indexOf('#');
        int queryEnd = fragment < 0 ? callback.length() : fragment;
        String query = callbackUri.getRawQuery();
        String separator = query == null ? "?" : (query.isEmpty() ? "" : "&");
        URI loc = URI.create(callback.substring(0, queryEnd) + separator
                + "oauth_token=" + enc(tokenId) + "&oauth_verifier=" + enc(verifier)
                + callback.substring(queryEnd));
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
            return ResponseEntity.ok()
                    .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                    .header("Cache-Control", "no-store")
                    .body(html);
        }
        // nosemgrep: open-redirect -- callback comes from the server-persisted request token
        // (set during /initiate by OscarRequestTokenService), not from user input in this POST.
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(loc).build(); // 303 redirect
    }

    private static ResponseEntity<String> textResponse(int status, String entity) {
        return ResponseEntity.status(status).contentType(MediaType.TEXT_PLAIN).body(entity);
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
