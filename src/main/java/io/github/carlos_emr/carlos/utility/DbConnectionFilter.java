/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.utility;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;

/**
 * Request-end safety net for legacy JDBC: after the request finishes, successfully or not, it
 * releases any {@link LegacyJdbcQuery} resources a caller left open and every connection still tracked by
 * {@link CarlosDataSource} for the thread.
 *
 * <p>The cleanup only works where the filter is mapped (issue #5305). {@code web.xml} maps it as
 * the first application filter, for the REQUEST dispatcher only, so it encloses every other
 * application filter, the Struts action, the JSP the action forwards to and any servlet, and
 * runs exactly once per request after all of them return. Struts executes an action without
 * calling the rest of the chain, so a mapping after {@code struts2-execute} never runs for
 * actions. A FORWARD, INCLUDE or ERROR mapping would run the cleanup inside a forward, while the
 * code that forwarded can still be using its resources.</p>
 *
 * <p>The tracked-connection cleanup closes connections outright, so it must run after any
 * transaction on the thread has finished: no filter inside this one may hold a transaction open
 * around {@code chain.doFilter}. {@link LegacyJdbcQuery} connections are released through
 * Spring's {@code DataSourceUtils}, which leaves a connection that an active transaction owns
 * to that transaction.</p>
 */
public class DbConnectionFilter implements jakarta.servlet.Filter {
    private static final Logger logger = MiscUtils.getLogger();

    public void init(FilterConfig filterConfig) throws ServletException {
        logger.info("Starting Filter : " + getClass().getSimpleName());
    }

    public void doFilter(ServletRequest tmpRequest, ServletResponse tmpResponse, FilterChain chain) throws IOException, ServletException {
        try (var _ = DaoCacheSupport.openRequestScope()) {
            chain.doFilter(tmpRequest, tmpResponse);
        } catch (Exception e) {
            if (ClientAbort.isClientAbort(e)) {
                // The browser went away mid-response (#4438). Not a server error: rethrow it unwrapped
                // and unlogged. ResponseSanitizationFilter, outermost in web.xml, handles it and logs it
                // once (DEBUG after commit, WARN before). With response.sanitization.enabled=false that
                // filter passes it through, and Tomcat logs the abort itself as before #4438.
                if (e instanceof IOException ioe) {
                    throw ioe;
                }
                if (e instanceof ServletException se) {
                    throw se;
                }
                if (e instanceof RuntimeException re) {
                    throw re;
                }
            }
            logger.error("Unexpected error.", e);
            throw (new ServletException(e));
        } finally {
            releaseAllThreadDbResources();
        }
    }

    /** Releases legacy resources for this request or background worker after its transactions finish. */
    public static void releaseAllThreadDbResources() {
        releaseThreadResource("legacy JDBC query resources", LegacyJdbcQuery::releaseThreadResources);
        releaseThreadResource("tracking data source connections", CarlosDataSource::releaseThreadConnections);
    }

    private static void releaseThreadResource(String resourceName, Runnable cleanup) {
        try {
            cleanup.run();
        } catch (RuntimeException e) {
            logger.error("Error releasing {}", resourceName, e);
        }
    }

    public void destroy() {
        // can't think of anything to do right now.
    }
}
