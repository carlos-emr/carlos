/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.utility;

import java.io.Serializable;
import java.util.Locale;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;

/**
 * The Provider fields should only be used if this is a user based thread, i.e. a thread handling a user request.
 * If this is an internal system thread, those fields should be ignored and left null.
 * The initiatingCode field can be used for both internal threads as well as user requests.
 * It should signify where the code started for the most part, i.e. the thread class name,
 * or the jsp name, or www service name and method.
 */
public final class LoggedInInfo implements Serializable {


    public final String LOGGED_IN_INFO_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";

    private HttpSession session = null;
    private Facility currentFacility = null;
    private Provider loggedInProvider = null;
    private String initiatingCode = null;
    private Security loggedInSecurity = null;
    private Locale locale = null;
    private String ip = null;

    public LoggedInInfo() {
        // do nothing
    }

    public LoggedInInfo(HttpSession session, Facility currentFacility, Provider loggedInProvider, Security loggedInSecurity, Locale locale) {
        this.session = session;
        this.currentFacility = currentFacility;
        this.loggedInProvider = loggedInProvider;
        this.loggedInSecurity = loggedInSecurity;
        this.locale = locale;
    }

    /** Reports a sanitized provider number and numeric facility ID, never session or security state. */
    @Override
    public String toString() {
        return "LoggedInInfo[providerNo=" + LogSafe.sanitize(getLoggedInProviderNo())
                + ", facilityId=" + (currentFacility == null ? null : currentFacility.getId()) + "]";
    }

    /**
     * This method is intended to be used by timer task or background threads to
     * setup the thread local loggedInInfo. It should do basic checks to see if
     * there's lingering data, then set the thread local internalThreadDescription
     * to the name of the class that called this method, i.e. your thread class name.
     */
    public static LoggedInInfo getLoggedInInfoAsCurrentClassAndMethod() {
        // get caller
        StackTraceElement[] ste = Thread.currentThread().getStackTrace();

        // create and set new thread local
        LoggedInInfo x = new LoggedInInfo();
        x.initiatingCode = ste[2].getClassName() + '.' + ste[2].getMethodName();
        return (x);
    }

    /**
     * This method should be used for browser requests / end user requests.
     */
    public static void setLoggedInInfoIntoSession(HttpSession session, LoggedInInfo loggedInInfo) {

        // nosemgrep: tainted-session-from-http-request -- loggedInInfo is an internally constructed LoggedInInfo object, not user input
        session.setAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY, loggedInInfo);
    }

    /**
     * This method should be used for browser requests / end user requests.
     */
    public static LoggedInInfo getLoggedInInfoFromSession(HttpSession session) {
        return ((LoggedInInfo) session.getAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY));
    }

    /**
     * This method should be used for browser requests / end user requests.
     * This will pick out the session from the request object. It doesn't attempt
     * to get it from the requestAttributes.
     *
     * <p>Never creates a session: a request without one has nobody signed in, so the answer is
     * {@code null}. Asking who is signed in used to call {@code request.getSession()}, which let any
     * anonymous request that reached such a check (the {@code /ws/rs} authentication interceptor among
     * them) allocate a session held for the full session timeout.
     *
     * <p>Callers pass the request they are serving. A {@code null} request is a programming error and
     * fails at once, naming the argument; answering {@code null} would let it pass as an anonymous
     * caller. A caller that may genuinely hold no request (the {@code /ws/rs} interceptor reading a
     * CXF message) checks before it calls.
     *
     * @return the signed-in user held by the request's existing session, or {@code null} when there is
     *         no session or it holds no signed-in user
     * @throws NullPointerException if {@code request} is {@code null}
     */
    public static LoggedInInfo getLoggedInInfoFromSession(HttpServletRequest request) {
        Objects.requireNonNull(request, "request");
        HttpSession session = request.getSession(false);
        return session == null ? null : getLoggedInInfoFromSession(session);
    }

    /**
     * Retrieves the browser-request {@link LoggedInInfo} from the current HTTP session.
     *
     * @param request non-null current HTTP request used to access the session
     * @return non-null {@link LoggedInInfo} stored in the session
     * @throws SecurityException when session {@link LoggedInInfo} is missing
     */
    public static LoggedInInfo requireLoggedInInfoFromSession(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing required session");
        }
        return loggedInInfo;
    }

    /** Returns the existing browser session for an operation that needs its state. */
    public static HttpSession requireHttpSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new SecurityException("missing required session");
        }
        return session;
    }

    /**
     * This method should be used for www services.
     * This will be stored in the requestAttributes, not the session.
     */
    public static void setLoggedInInfoIntoRequest(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        request.setAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY, loggedInInfo);
    }

    /**
     * This method should be used for www services.
     * This will be retrieved from the requestAttributes, not the session.
     */
    public static LoggedInInfo getLoggedInInfoFromRequest(HttpServletRequest request) {
        return ((LoggedInInfo) request.getAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY));
    }

    public Facility getCurrentFacility() {
        return (currentFacility);
    }

    public Provider getLoggedInProvider() {
        return (loggedInProvider);
    }

    public String getInitiatingCode() {
        return (initiatingCode);
    }

    public Security getLoggedInSecurity() {
        return (loggedInSecurity);
    }

    public Locale getLocale() {
        return (locale);
    }

    public HttpSession getSession() {
        return (session);
    }

    public void setSession(HttpSession session) {
        this.session = session;
    }

    public void setCurrentFacility(Facility currentFacility) {
        this.currentFacility = currentFacility;
    }

    public void setLoggedInProvider(Provider loggedInProvider) {
        this.loggedInProvider = loggedInProvider;
    }

    public void setInitiatingCode(String initiatingCode) {
        this.initiatingCode = initiatingCode;
    }

    public void setLoggedInSecurity(Security loggedInSecurity) {
        this.loggedInSecurity = loggedInSecurity;
    }

    public void setLocale(Locale locale) {
        this.locale = locale;
    }

    public String getLoggedInProviderNo() {
        Provider p = getLoggedInProvider();
        if (p != null) {
            return (p.getProviderNo());
        }

        return null;
    }

    public String getIp() {
        return ip;
    }

    public void setIp(String ip) {
        this.ip = ip;
    }

    public String getLoggedInInfoKey() {
         return LOGGED_IN_INFO_KEY; 
    }
}
