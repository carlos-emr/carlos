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

package io.github.carlos_emr.carlos.util;

import java.util.Timer;
import java.util.TimerTask;

import io.github.carlos_emr.carlos.billings.ca.bc.MSP.CDMReminderHlp;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.DbConnectionFilter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ShutdownException;
import org.springframework.stereotype.Service;

/**
 * <p>Title:AlertTimer </p>
 *
 * <p>Description: </p>
 * AlertTimer is responsible for managing the execution Schedule of the CDM Reminders(or any other future alerts)
 * at regular intervals.
 *
 * @author not Joel Legris
 * @version 1.0
 */
@Service
public class AlertTimer {
    private static final Logger logger = MiscUtils.getLogger();

    private final ProviderDao providerDao;
    private final CDMReminderHlp hlp;
    private Timer timer;
    volatile String[] alertCodes;

    /**
     * Creates an alert timer service with its required collaborators. The background daemon timer
     * is not started until {@link #startIfNeeded(String[], long)} is called.
     *
     * @param providerDao ProviderDao DAO for resolving the system provider account
     * @param hlp CDMReminderHlp helper that manages chronic-disease billing reminders
     */
    public AlertTimer(ProviderDao providerDao, CDMReminderHlp hlp) {
        this.providerDao = providerDao;
        this.hlp = hlp;
    }

    /**
     * Starts the daemon reminder timer on first invocation using the supplied diagnostic codes
     * and polling interval. Subsequent calls are no-ops once the timer is running.
     *
     * @param codes String[] diagnostic codes configured in {@code CDM_ALERTS}
     * @param interval long polling interval in milliseconds
     */
    public synchronized void startIfNeeded(String[] codes, long interval) {
        if (timer != null) {
            return;
        }
        if (interval <= 0) {
            throw new IllegalArgumentException("AlertTimer interval must be positive");
        }
        alertCodes = codes == null ? null : codes.clone();
        Timer created = new Timer("AlertTimer", true);
        try {
            //triggers alerts 5 seconds after startup
            created.scheduleAtFixedRate(new ReminderClass(), 5000, interval);
            timer = created;
        } catch (RuntimeException e) {
            created.cancel();
            throw e;
        }
    }

    /**
     * The helper class which is responsible for triggering the alerts
     */
    class ReminderClass extends TimerTask {
        public void run() {
            // LoggedInInfo loggedInInfo=LoggedInInfo.getLoggedInInfoAsCurrentClassAndMethod();
            // work around for the sec object.
            String providerNo = "-1";
            // Everything that can fail belongs inside the try: java.util.Timer ends for good when a task throws.
            try {
                LoggedInInfo loggedInInfo = new LoggedInInfo();
                Security security = new Security();
                security.setSecurityNo(0);
                Provider provider = providerDao.getProvider(providerNo);
                loggedInInfo.setLoggedInSecurity(security);
                loggedInInfo.setLoggedInProvider(provider);
                hlp.manageCDMTicklers(loggedInInfo, providerNo, alertCodes);
            } catch (ShutdownException e) {
                logger.debug("AlertTimer noticed shutdown signaled.");
            } catch (Exception e) {
                logger.error("unexpected error", e);
            } finally {
                DbConnectionFilter.releaseAllThreadDbResources();
            }
        }
    }

}
