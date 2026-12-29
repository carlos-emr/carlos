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


/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.prescript.pageUtil;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class RxUpdateDrugrefController extends PageSupport {
    private static final Logger logger = MiscUtils.getLogger();

    /** RFC 8259 JSON content type. Replaces the legacy non-standard {@code text/x-json}. */
    private static final String JSON_CONTENT_TYPE = "application/json;charset=UTF-8";
    private static final String LAST_UPDATE = "lastUpdate";

    /**
     * Short TTL for successful {@code verify()} metadata probes fired by {@code TopLinks2.jspf}
     * on every Rx page load. The header rechecks a cache hit once after this interval so
     * a cached success cannot mask an existing outage until the page is reloaded.
     */
    private static final long VERIFY_CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(60);

    // Ordinary probes share a generation until a failure, rebuild or explicit refresh.
    // A late failure may invalidate a sibling's success, never a later admin refresh.
    private record VerifyCacheEntry(Map<String, String> payload, long expiresAtNanos,
                                    int pendingRefreshes, Object generation) {
        private VerifyCacheEntry(int pendingRefreshes) {
            this(null, 0L, pendingRefreshes, new Object());
        }

        private VerifyCacheEntry verified(Map<String, String> result, long now) {
            // A healthy never-updated DrugRef returns a null lastUpdate.
            Map<String, String> snapshot = Collections.unmodifiableMap(new HashMap<>(result));
            return new VerifyCacheEntry(snapshot, now + VERIFY_CACHE_TTL_NANOS, 0, generation);
        }
    }

    private static final AtomicReference<VerifyCacheEntry> VERIFY_CACHE =
            new AtomicReference<>(new VerifyCacheEntry(0));

    private final SecurityInfoManager securityInfoManager;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    public RxUpdateDrugrefController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /** A new entry invalidates outstanding probes. The count tracks overlapping admin calls. */
    private static VerifyCacheEntry beginRefresh() {
        return VERIFY_CACHE.updateAndGet(current -> new VerifyCacheEntry(current.pendingRefreshes() + 1));
    }

    private static void endRefresh(VerifyCacheEntry started, VerifyCacheEntry completed) {
        // Only a refresh that ran alone can safely publish. Otherwise leave the next
        // ordinary request to probe once every overlapping refresh has finished.
        VERIFY_CACHE.updateAndGet(current -> current == started && current.pendingRefreshes() == 1
                ? completed : new VerifyCacheEntry(current.pendingRefreshes() - 1));
    }

    static void resetVerifyCacheForTesting() {
        VERIFY_CACHE.set(new VerifyCacheEntry(0));
    }

    /** Monotonic clock for the verify cache, overridable for deterministic expiry tests. */
    long verifyTimeNanos() {
        return System.nanoTime();
    }

    /**
     * Creates the {@link RxDrugRef} client used by action methods. Package-private so unit tests
     * can stub DrugRef responses without opening network sockets.
     *
     * @return RxDrugRef a new DrugRef client
     */
    RxDrugRef createDrugRefClient() {
        return new RxDrugRef();
    }

    @RequestMapping(path = {"/carlosrx/updateDrugrefDB", "/rx/updateDrugrefDB"},
            method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String method = request.getParameter("method");

        // The privilege follows the method rather than gating the whole action on write.
        // updateDB rebuilds the DrugRef database and is a genuine mutation, so it keeps `w`.
        // verify and getLastUpdate only report status, and TopLinks2.jspf fires verify on every
        // Rx page load: gating those on `w` meant a prescriber with read-only _rx got a
        // SecurityException, the HTML 500 page in place of JSON, and therefore the permanent
        // "Drugref database is unavailable. Contact support." banner from that page's .catch --
        // on every visit, with DrugRef perfectly healthy.
        boolean mutating = "updateDB".equals(method);

        // updateDB rebuilds the DrugRef database, so it is a mutation and must not be reachable
        // by GET: a plain link or an <img src> would trigger a full rebuild, and CSRFGuard's
        // token check does not cover GET. Rejected before the privilege check so no side effect
        // — and no privilege probe — can hang off the wrong method. See the GET/HEAD rejection
        // contract in CLAUDE.md.
        if (mutating && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }


        // The gate follows the AUDIENCE of each method, not whether it mutates.
        //
        //  - `updateDB` and `status` belong to Administration > Update Drugref, which
        //    ViewUpdateDrugrefController gates on `_admin` / `_admin.misc` read. A rebuild degrades
        //    prescribing for the thirty-odd minutes it takes, and `status` relays DrugRef's
        //    root-cause failure text -- a JDBC URL, a database host and user, a filesystem path.
        //    Both are administrative acts, so administration rights are what they require.
        //  - `verify` and `getLastUpdate` belong to prescribing: TopLinks2.jspf fires verify on
        //    every Rx page load. They carry only a date, a version and a database name.
        //
        // Requiring `_rx` on top of `_admin` for the first pair looked harmless and was not: an
        // administrator who is not a prescriber could open the page and then every call from it
        // failed with an HTML 500, which is the state this action exists to stop the page being
        // in. The admin page also fires `verify`, so administration rights satisfy that too.
        //
        // Evaluated lazily and cheapest-first, which matters here specifically: every
        // hasPrivilege call re-runs secUserRoleDao.findActiveByProviderNo (there is no role
        // cache), and TopLinks2.jspf fires `verify` on every Rx page load. Computing the
        // administration rights up front cost ordinary prescribers two extra role queries per
        // page load to answer a question `_rx` alone settles. The `||` order carries the
        // authorization, not just the performance: it is the same predicate either way, so
        // this stays a pure short-circuit and never widens who is allowed through.
        // Read is not enough to START one, though. updateDB rebuilds the drug database: it runs
        // for half an hour, degrades drug lookups clinic-wide while it does, and can end with
        // the dataset replaced. That is a mutation, and CARLOS gates mutating administration on
        // WRITE -- ManageFlowsheetsController, LookupListManagerController and the admin gate actions
        // all take "w" on _admin / _admin.misc. Accepting read here let a view-only
        // administrator trigger the rebuild. `status` stays at read: it only reports.
        if (mutating) {
            if (!canTriggerUpdate(loggedInInfo)) {
                throw new SecurityException("missing required sec object (_admin or _admin.misc)");
            }
        } else if ("status".equals(method)) {
            if (!hasAdministrationRights(loggedInInfo)) {
                throw new SecurityException("missing required sec object (_admin or _admin.misc)");
            }
        } else if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)
                && !hasAdministrationRights(loggedInInfo)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        if (mutating) {
            return updateDB(response);
        } else if ("verify".equals(method)) {
            return verify(request, response);
        } else if ("status".equals(method)) {
            return status(response);
        }
        return getLastUpdate(response);
    }

    /**
     * @return whether the caller may perform the administrative operations of this action, which
     *         either administration security object grants. Not cached: each call re-reads the
     *         caller's active roles, so call it only on the branch that needs it.
     */
    private boolean hasAdministrationRights(LoggedInInfo loggedInInfo) {
        return securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null);
    }

    /**
     * @return whether the caller may START a database rebuild, which needs write on either
     *         administration object. Kept public and static-free so
     *         {@link io.github.carlos_emr.carlos.admin.gate.ViewUpdateDrugrefController} can ask the
     *         same question when deciding whether to render the trigger: a page that offers a
     *         button this action then refuses is the failure this split exists to avoid.
     */
    public static boolean canTriggerUpdate(SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo) {
        return securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "w", null);
    }

    private boolean canTriggerUpdate(LoggedInInfo loggedInInfo) {
        return canTriggerUpdate(securityInfoManager, loggedInInfo);
    }

    public String updateDB(HttpServletResponse response) throws IOException, ServletException {
        Map<String, Object> d = new HashMap<>();
        // A null result means the call itself failed (DrugRef down, unreachable, or a fault):
        // the page shows that as an error rather than the silent nothing it used to render.
        d.put("result", runAndInvalidate("updateDB", () -> createDrugRefClient().updateDB(), null));
        writeJson(response, d);
        return NONE;
    }

    /**
     * Relays DrugRef's {@code getUpdateStatus}: whether the last update attempt is running,
     * succeeded or failed, and why. The admin page polls this after starting an update.
     *
     * <p>Falls back to {@code state=UNAVAILABLE} when DrugRef cannot answer, which is also what
     * a DrugRef build older than the method returns (an XML-RPC fault). The page then degrades
     * to the {@code verify} probe, whose {@code lastUpdate} still flips away from
     * {@code "updating"} when the run ends.</p>
     *
     * <p>The fallback comes from {@link RxDrugRef#unavailableStatus()} rather than being
     * hand-assembled, so it carries every key a successful answer carries and the two shapes
     * cannot drift apart. A client would otherwise see the documented keys on the success path
     * and {@code undefined} for the same keys on the outage path — the one path where it is
     * least able to cope with a surprise.</p>
     */
    private String status(HttpServletResponse response) throws IOException, ServletException {
        Map<String, String> fallback = RxDrugRef.unavailableStatus();
        writeJson(response,
                runAndInvalidate("getUpdateStatus", () -> createDrugRefClient().getUpdateStatus(), fallback));
        return NONE;
    }

    private <T> T runAndInvalidate(String operation, Callable<T> call, T fallback) {
        VerifyCacheEntry started = beginRefresh();
        try {
            return runOrFallback(operation, call, fallback);
        } finally {
            endRefresh(started, new VerifyCacheEntry(0));
        }
    }

    private String verify(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String freshParam = request.getParameter("fresh");
        boolean bypassCache = "1".equals(freshParam) || "true".equals(freshParam) || "TRUE".equals(freshParam);
        VerifyCacheEntry cached = bypassCache ? beginRefresh() : VERIFY_CACHE.get();
        if (cached.payload() != null && verifyTimeNanos() - cached.expiresAtNanos() < 0L) {
            response.setHeader("X-DrugRef-Verify-Cache", "HIT");
            writeJson(response, cached.payload());
            return NONE;
        }

        // On failure, supply a payload with null fields — existing clients
        // (TopLinks2.jspf, updateDrugref.jsp) treat a null lastUpdate as
        // "DrugRef unavailable" and render a friendly banner instead of
        // the HTTP 500 errorpage.jsp painted into the Rx print-preview iframe.
        Map<String, String> fallback = new HashMap<>();
        fallback.put(LAST_UPDATE, null);
        fallback.put("drugDatabase", null);
        fallback.put("version", null);
        Map<String, String> result;
        VerifyCacheEntry completed = new VerifyCacheEntry(0);
        try {
            result = runOrFallback("verify", () -> createDrugRefClient().verify(), null);
            if (result != null && !"updating".equals(result.get(LAST_UPDATE))) {
                completed = cached.verified(result, verifyTimeNanos());
            }
        } finally {
            if (bypassCache) {
                endRefresh(cached, completed);
            } else {
                finishOrdinaryProbe(cached, completed);
            }
        }
        writeJson(response, result == null ? fallback : result);
        return NONE;
    }

    private static void finishOrdinaryProbe(VerifyCacheEntry started, VerifyCacheEntry completed) {
        if (completed.payload() == null) {
            // A prescriber may have started during an admin refresh. Invalidate that
            // generation whether or not the refresh has finished, keeping its count.
            VERIFY_CACHE.updateAndGet(current -> current.generation() == started.generation()
                    ? new VerifyCacheEntry(current.pendingRefreshes()) : current);
        } else if (started.pendingRefreshes() == 0) {
            VERIFY_CACHE.compareAndSet(started, completed);
        }
    }

    private String getLastUpdate(HttpServletResponse response) throws IOException, ServletException {
        Map<String, String> d = new HashMap<>();
        d.put(LAST_UPDATE, runOrFallback("getLastUpdateTime", () -> createDrugRefClient().getLastUpdateTime(), null));
        writeJson(response, d);
        return NONE;
    }

    /**
     * Invokes a DrugRef call and returns its result, substituting {@code fallback}
     * (and logging) when the call throws. Fixed operation names and exception classes
     * preserve outage diagnostics without exposing endpoints or secret-bearing causes.
     */
    private <T> T runOrFallback(String operation, Callable<T> call, T fallback) {
        try {
            return call.call();
        } catch (Exception e) {
            logger.warn("DrugRef {} failed; treating service as unavailable ({})", operation, e.getClass().getSimpleName());
            return fallback;
        }
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private void writeJson(HttpServletResponse response, Object payload) throws IOException {
        response.setContentType(JSON_CONTENT_TYPE);
        ObjectNode json = (ObjectNode) objectMapper.valueToTree(payload);
        response.getWriter().write(json.toString());
    }
}
